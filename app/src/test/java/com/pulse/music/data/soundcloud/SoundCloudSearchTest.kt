package com.pulse.music.data.soundcloud

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

class SoundCloudSearchTest {
    private val fixture = javaClass.classLoader!!
        .getResourceAsStream("soundcloud_search_tracks.json")!!
        .bufferedReader()
        .use { it.readText() }

    @Test
    fun parsesLiveClientIdButSkipsGoogleOAuthId() {
        val bundle = """
            var CONFIG = {
              api_host: "https://api-v2.soundcloud.com",
              client_id: "zQBXL76oebJv6L1OhUMMtNEmdG6Th0wF",
              google_client_id: "984739005367.apps.googleusercontent.com"
            };
        """.trimIndent()

        assertThat(parseSoundCloudClientId(bundle))
            .isEqualTo("zQBXL76oebJv6L1OhUMMtNEmdG6Th0wF")
    }

    @Test
    fun findsDesktopJsBundlesIncludingLateOnes() {
        // The live client id is in the ninth bundle; stopping at a fixed prefix
        // made search report "no API key" although the session was connected.
        val bundles = (1..9).map { "https://a-v2.sndcdn.com/assets/$it-ac0a49ce.js" }
        val html = bundles.joinToString("\n") { """<script src="$it"></script>""" }

        assertThat(soundCloudAssetUrls(html)).containsExactlyElementsIn(bundles).inOrder()
    }

    @Test
    fun parsesRealSearchResponseWithRequiredParams() = runTest {
        val auth = mockk<SoundCloudAuthManager>(relaxed = true)
        coEvery { auth.clientId(false) } returns FRESH_ID
        val seen = mutableListOf<String>()
        val api = apiReturning(fixture, seen)

        val tracks = api.searchTracks("у батарей")

        assertThat(tracks.map { it.id.toString() }).containsExactly("1990215387")
        val track = tracks.single()
        assertThat(track.title).isEqualTo("У батарей")
        assertThat(track.artist).isEqualTo("Рифмы и Панчи")
        assertThat(track.durationMs).isEqualTo(107_418L)
        assertThat(track.permalinkUrl).isEqualTo("https://soundcloud.com/llrhymes/u-batarey")
        assertThat(track.media?.transcodings).hasSize(2)
        assertThat(seen.single()).contains("q=%D1%83+%D0%B1%D0%B0%D1%82%D0%B0%D1%80%D0%B5%D0%B9")
        assertThat(seen.single()).contains("client_id=$FRESH_ID")
        assertThat(seen.single()).contains("limit=20")
        assertThat(seen.single()).contains("offset=0")
        assertThat(seen.single()).contains("linked_partitioning=1")
    }

    @Test
    fun refreshesClientIdOn401AndReplaysSearch() = runTest {
        val auth = mockk<SoundCloudAuthManager>(relaxed = true)
        coEvery { auth.clientId(false) } returns STALE_ID
        coEvery { auth.clientId(true) } returns FRESH_ID
        coEvery { auth.invalidateClientId() } returns Unit
        coEvery { auth.markClientIdWorking(any()) } returns Unit
        val seen = mutableListOf<String>()
        val api = apiWith(auth, fixture, seen, rejectId = STALE_ID)

        val tracks = api.searchTracks("у батарей")

        assertThat(tracks).hasSize(1)
        assertThat(seen).hasSize(2)
        assertThat(seen[0]).contains("client_id=$STALE_ID")
        assertThat(seen[1]).contains("client_id=$FRESH_ID")
        coVerify(exactly = 1) { auth.invalidateClientId() }
        coVerify(exactly = 1) { auth.markClientIdWorking(FRESH_ID) }
    }

    @Test
    fun refreshesClientIdOn403AndReplaysSearch() = runTest {
        val auth = mockk<SoundCloudAuthManager>(relaxed = true)
        coEvery { auth.clientId(false) } returns STALE_ID
        coEvery { auth.clientId(true) } returns FRESH_ID
        coEvery { auth.invalidateClientId() } returns Unit
        coEvery { auth.markClientIdWorking(any()) } returns Unit
        val seen = mutableListOf<String>()
        val api = apiWith(auth, fixture, seen, rejectId = STALE_ID, rejectCode = 403)

        val tracks = api.searchTracks("у батарей")

        assertThat(tracks).hasSize(1)
        assertThat(seen).hasSize(2)
        assertThat(seen[1]).contains("client_id=$FRESH_ID")
        coVerify(exactly = 1) { auth.invalidateClientId() }
        coVerify(exactly = 1) { auth.markClientIdWorking(FRESH_ID) }
    }

    private fun apiReturning(
        body: String,
        seen: MutableList<String>,
        rejectId: String? = null,
    ): SoundCloudApiClient {
        val auth = mockk<SoundCloudAuthManager>(relaxed = true)
        coEvery { auth.clientId(false) } returns FRESH_ID
        coEvery { auth.clientId(true) } returns FRESH_ID
        coEvery { auth.invalidateClientId() } returns Unit
        coEvery { auth.markClientIdWorking(any()) } returns Unit
        return apiWith(auth, body, seen, rejectId)
    }

    private fun apiWith(
        auth: SoundCloudAuthManager,
        body: String,
        seen: MutableList<String>,
        rejectId: String?,
        rejectCode: Int = 401,
    ): SoundCloudApiClient {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            seen += request.url.toString()
            val rejected = rejectId != null &&
                request.url.queryParameter("client_id") == rejectId
            if (rejected) {
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(rejectCode)
                    .message(if (rejectCode == 403) "Forbidden" else "Unauthorized")
                    .body("".toResponseBody("application/json".toMediaType()))
                    .build()
            } else {
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
        }
        return SoundCloudApiClient(
            OkHttpClient.Builder().addInterceptor(interceptor).build(),
            auth,
        )
    }

    private companion object {
        const val STALE_ID = "a3e059563d7fd3372d49b37f26a00b31f"
        const val FRESH_ID = "zQBXL76oebJv6L1OhUMMtNEmdG6Th0wF"
    }
}
