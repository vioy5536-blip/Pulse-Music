package com.pulse.music.data.spotify

import android.util.Log
import com.pulse.music.data.canvas.SpotifyCanvas
import com.pulse.music.data.search.ProviderCredentialException
import com.pulse.music.data.search.ProviderFailure
import com.pulse.music.data.search.ProviderFailureKind
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

private const val TAG = "SpotifyRecs"
private const val RADIO_APOLLO_URL = "https://spclient.wg.spotify.com/radio-apollo/v3/stations"
private const val RECOMMENDATIONS_URL = "https://api.spotify.com/v1/recommendations"
private const val SEARCH_URL = "https://api.spotify.com/v1/search"
private const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

private fun ProviderFailure.isAuthFailure(): Boolean = when (kind) {
    ProviderFailureKind.HTTP_401,
    ProviderFailureKind.HTTP_403,
    ProviderFailureKind.INVALID_CREDENTIALS,
    ProviderFailureKind.NO_CREDENTIALS -> true
    else -> false
}

private val QUERY_WHITESPACE = Regex("\\s+")

/** Case, edge spaces and repeated spaces must not create a new API request. */
internal fun normalizeSpotifyQuery(query: String): String =
    QUERY_WHITESPACE.replace(query.trim().lowercase(Locale.ROOT), " ")

private fun rateLimitDetail(seconds: Long): String =
    "Spotify API rate limit (HTTP 429); retry in ${seconds}s"

data class SpotifyTrackSearch(
    val tracks: List<SpotifyWebSearchResponse.TracksContainer.TrackItem> = emptyList(),
    val hasPersonalToken: Boolean = false,
    val hasClientToken: Boolean = false,
)

@Singleton
class SpotifyRecommendationApi @Inject constructor(
    okHttpClient: OkHttpClient,
    private val authRepository: SpotifyAuthRepository,
    private val spotifyCanvas: SpotifyCanvas,
) {
    private val client = okHttpClient.newBuilder()
        .callTimeout(15, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val searchCache = object : LinkedHashMap<String, CachedSearch>(CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearch>?): Boolean =
            size > CACHE_ENTRIES
    }
    @Volatile
    private var rateLimitedUntilMillis = 0L

    /**
     * Recommendations seeded by the Spotify twin of [title] / [artist].
     */
    suspend fun recommendationsFor(
        title: String,
        artist: String,
        durationMs: Long? = null,
        limit: Int = 20,
    ): List<SpotifyWebSearchResponse.TracksContainer.TrackItem> = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext emptyList()
        val personalToken = authRepository.getPersonalToken() ?: return@withContext emptyList()
        val clientToken = authRepository.getClientToken()
        val seedTrackId = clientToken?.let { token ->
            runCatching { spotifyCanvas.searchTrack(personalToken, token, title, artist, durationMs) }
                .getOrNull()
                ?.resolvedId
        } ?: spotifyCanvas.searchTrackFallback(personalToken, title, artist, durationMs)
        if (seedTrackId == null) {
            Log.d(TAG, "No Spotify match for '$title' - '$artist'")
            return@withContext emptyList()
        }

        val cleanSeedId = seedTrackId.removePrefix("spotify:track:")

        val apolloTracks = fetchApolloRadio(personalToken, clientToken, cleanSeedId, limit)
        if (apolloTracks.isNotEmpty()) {
            return@withContext apolloTracks
        }

        fetchWebRecommendations(personalToken, clientToken, cleanSeedId, limit)
    }

    /**
     * Plain Web API track search. A signed-in session is tried first; a stale
     * session falls back to the optional client-credentials token so search
     * still works without a Spotify account.
     */
    suspend fun searchTracks(
        query: String,
        limit: Int = 20,
    ): SpotifyTrackSearch = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext SpotifyTrackSearch()
        val cleanLimit = limit.coerceIn(1, 50)
        val cacheKey = "${normalizeSpotifyQuery(query)}|$cleanLimit"
        cachedSearch(cacheKey)?.let { return@withContext it }

        suspend fun finish(
            tracks: List<SpotifyWebSearchResponse.TracksContainer.TrackItem>,
            hasPersonalToken: Boolean,
            hasClientToken: Boolean,
        ): SpotifyTrackSearch {
            val result = SpotifyTrackSearch(tracks, hasPersonalToken, hasClientToken)
            rememberSearch(cacheKey, result)
            return result
        }

        fun ensureNotRateLimited() {
            val remaining = rateLimitRemainingSeconds()
            if (remaining > 0) {
                throw ProviderCredentialException(
                    ProviderFailureKind.RATE_LIMITED,
                    rateLimitDetail(remaining),
                    remaining,
                )
            }
        }

        fun fail(failure: ProviderFailure): Nothing = throw ProviderCredentialException(
            failure.kind,
            failure.detail,
            failure.retryAfterSeconds,
        )

        var authFailure: ProviderFailure? = null

        val personal = authRepository.getPersonalToken()
        if (!personal.isNullOrBlank()) {
            ensureNotRateLimited()
            val clientToken = authRepository.getClientToken()
            val attempt = searchAttempt(personal, clientToken, query, cleanLimit, appTokenSource = false)
            when {
                attempt.tracks != null -> return@withContext finish(
                    attempt.tracks,
                    hasPersonalToken = true,
                    hasClientToken = !clientToken.isNullOrBlank(),
                )
                attempt.failure?.kind == ProviderFailureKind.RATE_LIMITED -> fail(attempt.failure)
                attempt.failure?.isAuthFailure() == true -> authFailure = attempt.failure
                else -> fail(
                    ProviderFailure(
                        attempt.failure?.kind ?: ProviderFailureKind.UNKNOWN,
                        attempt.failure?.detail,
                    ),
                )
            }
        }

        ensureNotRateLimited()
        val appToken = try {
            authRepository.getAppToken()
        } catch (e: ProviderCredentialException) {
            if (personal.isNullOrBlank()) throw e
            val missingKey = e.failure.kind == ProviderFailureKind.NO_CREDENTIALS
            throw ProviderCredentialException(
                if (missingKey) ProviderFailureKind.INVALID_CREDENTIALS else e.failure.kind,
                if (missingKey) authFailure?.detail ?: e.failure.detail
                else e.failure.detail ?: authFailure?.detail,
            )
        }

        ensureNotRateLimited()
        val attempt = searchAttempt(appToken, clientToken = null, query, cleanLimit, appTokenSource = true)
        if (attempt.tracks != null) {
            return@withContext finish(
                attempt.tracks,
                hasPersonalToken = !personal.isNullOrBlank(),
                hasClientToken = false,
            )
        }
        val failure = attempt.failure
        if (failure?.kind == ProviderFailureKind.RATE_LIMITED) fail(failure)
        throw ProviderCredentialException(
            when {
                failure == null -> ProviderFailureKind.UNKNOWN
                failure.isAuthFailure() -> ProviderFailureKind.INVALID_CREDENTIALS
                else -> failure.kind
            },
            failure?.detail ?: authFailure?.detail ?: "Spotify token rejected",
            failure?.retryAfterSeconds,
        )
    }

    @Synchronized
    private fun cachedSearch(key: String): SpotifyTrackSearch? =
        searchCache[key]?.takeIf { System.currentTimeMillis() - it.savedAtMillis < SEARCH_CACHE_TTL_MS }?.result

    @Synchronized
    private fun rememberSearch(key: String, result: SpotifyTrackSearch) {
        searchCache[key] = CachedSearch(result, System.currentTimeMillis())
    }

    private data class CachedSearch(val result: SpotifyTrackSearch, val savedAtMillis: Long)

    /** A 429 closes the endpoint briefly; every caller sees the same deadline. */
    internal fun rateLimitRemainingSeconds(now: Long = System.currentTimeMillis()): Long =
        ((rateLimitedUntilMillis - now + 999L) / 1000L).coerceAtLeast(0L)

    private fun startRateLimit(retryAfterSeconds: Long?): Long {
        val seconds = retryAfterSeconds?.coerceIn(MIN_RATE_LIMIT_SEC, MAX_RATE_LIMIT_SEC)
            ?: DEFAULT_RATE_LIMIT_SEC
        rateLimitedUntilMillis = System.currentTimeMillis() + seconds * 1000L
        return seconds
    }

    private suspend fun searchAttempt(
        token: String,
        clientToken: String?,
        query: String,
        limit: Int,
        appTokenSource: Boolean,
    ): SpotifySearchAttempt {
        val url = SEARCH_URL.toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("type", "track")
            .addQueryParameter("limit", limit.toString())
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .apply {
                // Browser headers belong to the personal session token; a
                // client-credentials token is a plain server-to-server call.
                if (!appTokenSource) {
                    header("App-platform", "WebPlayer")
                    header("Origin", "https://open.spotify.com")
                    header("Referer", "https://open.spotify.com/")
                    if (!clientToken.isNullOrBlank()) header("Client-Token", clientToken)
                }
            }
            .build()

        val result = executeSearchCall(request)
        if (!result.isSuccessful) {
            if (result.code == 429) {
                val seconds = startRateLimit(result.retryAfterSeconds)
                return SpotifySearchAttempt(
                    failure = ProviderFailure(
                        ProviderFailureKind.RATE_LIMITED,
                        rateLimitDetail(seconds),
                        seconds,
                    ),
                )
            }
            val code = when (result.code) {
                400 -> ProviderFailureKind.HTTP_400
                401 -> ProviderFailureKind.HTTP_401
                403 -> ProviderFailureKind.HTTP_403
                else -> ProviderFailureKind.HTTP_OTHER
            }
            val detail = result.detail.takeIf(String::isNotBlank)?.let { "HTTP ${result.code}: $it" }
                ?: "HTTP ${result.code}"
            return SpotifySearchAttempt(failure = ProviderFailure(code, detail))
        }

        val tracks = runCatching {
            json.decodeFromString<SpotifyWebSearchResponse>(result.body.orEmpty()).tracks?.items.orEmpty()
        }.getOrNull() ?: return SpotifySearchAttempt(
            failure = ProviderFailure(ProviderFailureKind.PARSE, "search response unreadable"),
        )
        return SpotifySearchAttempt(tracks = tracks)
    }

    private suspend fun executeSearchCall(request: Request): SpotifySearchCallResult =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: java.io.IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWith(
                            Result.failure(
                                ProviderCredentialException(
                                    ProviderFailureKind.NETWORK,
                                    e.message ?: "network error",
                                ),
                            ),
                        )
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = response.use { res ->
                        val text = runCatching { res.body?.string() }.getOrNull()
                        SpotifySearchCallResult(
                            code = res.code,
                            body = if (res.isSuccessful) text else null,
                            detail = text?.take(160)?.takeIf(String::isNotBlank) ?: res.message,
                            retryAfterSeconds = res.header("Retry-After")?.trim()?.toLongOrNull(),
                        )
                    }
                    if (continuation.isActive) continuation.resumeWith(Result.success(result))
                }
            })
        }

    private data class SpotifySearchAttempt(
        val tracks: List<SpotifyWebSearchResponse.TracksContainer.TrackItem>? = null,
        val failure: ProviderFailure? = null,
    )

    private data class SpotifySearchCallResult(
        val code: Int,
        val body: String?,
        val detail: String,
        val retryAfterSeconds: Long? = null,
    ) {
        val isSuccessful: Boolean get() = code in 200..299
    }

    private fun fetchApolloRadio(
        token: String,
        clientToken: String?,
        seedTrackId: String,
        limit: Int,
    ): List<SpotifyWebSearchResponse.TracksContainer.TrackItem> {
        return try {
            val url = "$RADIO_APOLLO_URL/spotify:track:$seedTrackId".toHttpUrl().newBuilder()
                .addQueryParameter("count", limit.coerceIn(1, 100).toString())
                .addQueryParameter("autoplay", "true")
                .build()
            val body = get(token, clientToken, url) ?: return emptyList()
            val response = json.decodeFromString<SpotifyRecommendationsResponse>(body)
            val tracks = response.allTracks
            if (tracks.isNotEmpty()) {
                Log.i(TAG, "OK [Apollo Radio] seed=$seedTrackId limit=$limit -> ${tracks.size} tracks")
            }
            tracks
        } catch (e: Exception) {
            Log.d(TAG, "Apollo radio query failed: ${e.message}")
            emptyList()
        }
    }

    private fun fetchWebRecommendations(
        token: String,
        clientToken: String?,
        seedTrackId: String,
        limit: Int,
    ): List<SpotifyWebSearchResponse.TracksContainer.TrackItem> {
        return try {
            val url = RECOMMENDATIONS_URL.toHttpUrl().newBuilder()
                .addQueryParameter("seed_tracks", seedTrackId)
                .addQueryParameter("limit", limit.coerceIn(1, 100).toString())
                .build()
            val body = get(token, clientToken, url) ?: return emptyList()
            val tracks = json.decodeFromString<SpotifyRecommendationsResponse>(body).allTracks
            Log.i(TAG, "OK [Web API] seed=$seedTrackId limit=$limit -> ${tracks.size} tracks")
            tracks
        } catch (e: Exception) {
            Log.w(TAG, "Web recommendations query failed: ${e.message}")
            emptyList()
        }
    }

    private fun requestBuilder(token: String, clientToken: String?, url: HttpUrl): Request.Builder =
        Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("User-Agent", USER_AGENT)
            .header("App-platform", "WebPlayer")
            .header("Origin", "https://open.spotify.com")
            .header("Referer", "https://open.spotify.com/")
            .header("Accept", "application/json")
            .apply {
                if (!clientToken.isNullOrBlank()) {
                    header("Client-Token", clientToken)
                }
            }

    private fun get(token: String, clientToken: String?, url: HttpUrl): String? {
        val request = requestBuilder(token, clientToken, url).build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val retryAfter = response.header("Retry-After")
                Log.w(
                    TAG,
                    "HTTP ${response.code} from ${url.encodedPath}" +
                        (retryAfter?.let { " (retry after ${it}s)" } ?: ""),
                )
                return@use null
            }
            response.body?.string()
        }
    }

    private companion object {
        const val CACHE_ENTRIES = 64
        const val SEARCH_CACHE_TTL_MS = 10 * 60_000L
        const val DEFAULT_RATE_LIMIT_SEC = 45L
        const val MIN_RATE_LIMIT_SEC = 30L
        const val MAX_RATE_LIMIT_SEC = 60L
    }
}
