package com.orbit.music.data.spotify

import com.orbit.music.data.canvas.SpotifyCanvas
import com.orbit.music.data.search.ProviderCredentialException
import com.orbit.music.data.search.ProviderFailureKind
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

class SpotifySearchTest {
    private val searchBody = """
        {
          "tracks": {
            "href": "https://api.spotify.com/v1/search?query=u+batarey&type=track",
            "items": [
              {
                "id": "4uLU6hMCjMI75M1A2tKUQC",
                "uri": "spotify:track:4uLU6hMCjMI75M1A2tKUQC",
                "name": "У батарей",
                "duration_ms": 107418,
                "artists": [{ "name": "nyan.mp3" }]
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun parsesAppTokenResponse() {
        val parsed = parseSpotifyAppToken(
            """{"access_token":"app-token","token_type":"Bearer","expires_in":"3600"}""",
        )
        assertThat(parsed?.first).isEqualTo("app-token")
        assertThat(parsed?.second).isEqualTo(3600L)
    }

    @Test
    fun missingBuildCredentialsAreAnExplicitFailure() = runTest {
        val repository = SpotifyAuthRepository(
            OkHttpClient.Builder().build(),
            mockk<SpotifyPreferences>(relaxed = true),
        )

        val failure = runCatching { repository.getAppToken() }.exceptionOrNull()
        assertThat(failure).isInstanceOf(ProviderCredentialException::class.java)
        assertThat((failure as ProviderCredentialException).failure.kind)
            .isEqualTo(ProviderFailureKind.NO_CREDENTIALS)
    }

    @Test
    fun searchesWithAppTokenWithoutSignedInAccount() = runTest {
        val auth = mockk<SpotifyAuthRepository>(relaxed = true)
        coEvery { auth.getPersonalToken() } returns null
        coEvery { auth.getAppToken() } returns APP_TOKEN
        val seen = mutableListOf<Request>()
        val api = apiWith(auth, seen)

        val result = api.searchTracks("у батарей")

        assertThat(result.tracks.map { it.id }).containsExactly("4uLU6hMCjMI75M1A2tKUQC")
        assertThat(seen).hasSize(1)
        assertThat(seen.single().header("Authorization")).isEqualTo("Bearer $APP_TOKEN")
        assertThat(seen.single().url.queryParameter("type")).isEqualTo("track")
        assertThat(seen.single().url.queryParameter("limit")).isEqualTo("20")
        assertThat(seen.single().header("Client-Token")).isNull()
        coVerify(exactly = 0) { auth.getClientToken() }
    }

    @Test
    fun stalePersonalTokenFallsBackToAppToken() = runTest {
        val auth = mockk<SpotifyAuthRepository>(relaxed = true)
        coEvery { auth.getPersonalToken() } returns "expired-personal"
        coEvery { auth.getClientToken() } returns "web-client-token"
        coEvery { auth.getAppToken() } returns APP_TOKEN
        val seen = mutableListOf<Request>()
        val api = apiWith(auth, seen)

        val result = api.searchTracks("у батарей")

        assertThat(result.tracks).hasSize(1)
        assertThat(seen).hasSize(2)
        assertThat(seen[0].header("Authorization")).isEqualTo("Bearer expired-personal")
        assertThat(seen[0].header("Client-Token")).isEqualTo("web-client-token")
        assertThat(seen[1].header("Authorization")).isEqualTo("Bearer $APP_TOKEN")
        assertThat(seen[1].header("Client-Token")).isNull()
    }

    @Test
    fun repeatedNormalizedQueriesUseOneRequest() = runTest {
        val auth = mockk<SpotifyAuthRepository>(relaxed = true)
        coEvery { auth.getPersonalToken() } returns null
        coEvery { auth.getAppToken() } returns APP_TOKEN
        val seen = mutableListOf<Request>()
        val api = apiWith(auth, seen)

        val first = api.searchTracks("  У   Батарей ")
        val second = api.searchTracks("у батарей")

        assertThat(first.tracks.map { it.id }).containsExactly("4uLU6hMCjMI75M1A2tKUQC")
        assertThat(second.tracks.map { it.id }).containsExactly("4uLU6hMCjMI75M1A2tKUQC")
        assertThat(seen).hasSize(1)
        coVerify(exactly = 1) { auth.getAppToken() }
    }

    @Test
    fun rateLimitStartsCooldownAndSkipsLaterRequests() = runTest {
        val auth = mockk<SpotifyAuthRepository>(relaxed = true)
        coEvery { auth.getPersonalToken() } returns null
        coEvery { auth.getAppToken() } returns APP_TOKEN
        val seen = mutableListOf<Request>()
        val api = rateLimitedApi(auth, seen, retryAfter = "7")

        val first = runCatching { api.searchTracks("у батарей") }.exceptionOrNull()
        val second = runCatching { api.searchTracks("another query") }.exceptionOrNull()

        val failure = (first as ProviderCredentialException).failure
        assertThat(failure.kind).isEqualTo(ProviderFailureKind.RATE_LIMITED)
        assertThat(failure.retryAfterSeconds).isEqualTo(30L)
        assertThat((second as ProviderCredentialException).failure.kind)
            .isEqualTo(ProviderFailureKind.RATE_LIMITED)
        assertThat(api.rateLimitRemainingSeconds()).isGreaterThan(0L)
        assertThat(seen).hasSize(1)
    }

    private fun rateLimitedApi(
        auth: SpotifyAuthRepository,
        seen: MutableList<Request>,
        retryAfter: String?,
    ): SpotifyRecommendationApi {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            seen += request
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(429)
                .message("Too Many Requests")
                .apply { if (retryAfter != null) header("Retry-After", retryAfter) }
                .body("""{"error":"API rate limit exceeded"}""".toResponseBody("application/json".toMediaType()))
                .build()
        }
        return SpotifyRecommendationApi(
            OkHttpClient.Builder().addInterceptor(interceptor).build(),
            auth,
            mockk<SpotifyCanvas>(relaxed = true),
        )
    }

    private fun apiWith(auth: SpotifyAuthRepository, seen: MutableList<Request>): SpotifyRecommendationApi {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            seen += request
            val authorized = request.header("Authorization") == "Bearer $APP_TOKEN"
            if (authorized) {
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(searchBody.toResponseBody("application/json".toMediaType()))
                    .build()
            } else {
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(401)
                    .message("Unauthorized")
                    .body("""{"error":"invalid token"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
        }
        return SpotifyRecommendationApi(
            OkHttpClient.Builder().addInterceptor(interceptor).build(),
            auth,
            mockk<SpotifyCanvas>(relaxed = true),
        )
    }

    private companion object {
        const val APP_TOKEN = "app-token"
    }
}
