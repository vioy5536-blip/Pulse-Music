package com.orbit.music.data.search

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** Stable provider ids used by the fan-out, logs and playback routing. */
enum class MusicProviderId(val wire: String) {
    YOUTUBE_MUSIC("ytm"),
    SOUNDCLOUD("sc"),
    SPOTIFY("sp"),
}

val SearchSource.musicProviderId: MusicProviderId?
    get() = when (this) {
        SearchSource.YOUTUBE_MUSIC -> MusicProviderId.YOUTUBE_MUSIC
        SearchSource.SOUNDCLOUD -> MusicProviderId.SOUNDCLOUD
        SearchSource.SPOTIFY -> MusicProviderId.SPOTIFY
    }

enum class ProviderSearchStatus { OK, TIMEOUT, ERROR }

enum class ProviderFailureKind {
    TIMEOUT,
    NETWORK,
    HTTP_400,
    HTTP_401,
    HTTP_403,
    HTTP_OTHER,
    RATE_LIMITED,
    NO_CREDENTIALS,
    INVALID_CREDENTIALS,
    PARSE,
    UNKNOWN,
}

data class ProviderFailure(
    val kind: ProviderFailureKind,
    val detail: String? = null,
    val retryAfterSeconds: Long? = null,
)

/** Failures that carry a reason the UI can show instead of "no results". */
sealed class ProviderException(message: String, val failure: ProviderFailure) : IOException(message)

class ProviderHttpException(code: Int, detail: String? = null) : ProviderException(
    "HTTP $code${detail?.takeIf(String::isNotBlank)?.let { " ($it)" }.orEmpty()}",
    ProviderFailure(
        when (code) {
            400 -> ProviderFailureKind.HTTP_400
            401 -> ProviderFailureKind.HTTP_401
            403 -> ProviderFailureKind.HTTP_403
            429 -> ProviderFailureKind.RATE_LIMITED
            else -> ProviderFailureKind.HTTP_OTHER
        },
        detail ?: "HTTP $code",
    ),
)

class ProviderCredentialException(
    kind: ProviderFailureKind,
    detail: String? = null,
    retryAfterSeconds: Long? = null,
) : ProviderException(detail ?: kind.name, ProviderFailure(kind, detail, retryAfterSeconds))

class ProviderDataException(
    kind: ProviderFailureKind,
    detail: String? = null,
) : ProviderException(detail ?: kind.name, ProviderFailure(kind, detail))

data class ProviderSearchOutcome<T>(
    val items: List<T> = emptyList(),
    val status: ProviderSearchStatus = ProviderSearchStatus.OK,
    val detail: String? = null,
    val failure: ProviderFailure? = null,
)

data class SearchResultBundle(
    val items: List<SearchResultItem> = emptyList(),
)

/** How a search hit reaches audio without changing its visible metadata. */
sealed interface PlaybackRoute {
    data class YouTube(val videoId: String) : PlaybackRoute
    data class SoundCloud(val trackId: String) : PlaybackRoute
}

/**
 * One isolated search source. Search and playback resolution stay together so
 * the id assigned at search time is the id used to play the track.
 */
interface MusicProvider {
    val id: MusicProviderId

    suspend fun search(query: String): ProviderSearchOutcome<SearchResultItem>

    suspend fun resolvePlayback(item: SearchResultItem): PlaybackRoute?

    /**
     * Optional playlist search, so a provider can contribute playlist cards to
     * the PLAYLISTS tab. Providers without a playlist catalog keep the default.
     */
    suspend fun searchPlaylists(query: String): ProviderSearchOutcome<SearchResultItem> =
        ProviderSearchOutcome()
}

/** One provider's failure or timeout only empties its own group. */
internal suspend fun <T> searchProvider(
    timeoutMs: Long,
    block: suspend () -> ProviderSearchOutcome<T>,
): ProviderSearchOutcome<T> = try {
    withTimeoutOrNull(timeoutMs) { block() }
        ?: ProviderSearchOutcome(
            status = ProviderSearchStatus.TIMEOUT,
            detail = "timeout after ${timeoutMs}ms",
            failure = ProviderFailure(ProviderFailureKind.TIMEOUT, "timeout after ${timeoutMs}ms"),
        )
} catch (e: ProviderException) {
    ProviderSearchOutcome(
        status = ProviderSearchStatus.ERROR,
        detail = e.message,
        failure = e.failure,
    )
} catch (e: IOException) {
    val failure = ProviderFailure(ProviderFailureKind.NETWORK, e.message ?: "network error")
    ProviderSearchOutcome(
        status = ProviderSearchStatus.ERROR,
        detail = e.message,
        failure = failure,
    )
} catch (e: CancellationException) {
    // A cancelled search job must still cancel the whole fan-out.
    currentCoroutineContext().ensureActive()
    ProviderSearchOutcome(
        status = ProviderSearchStatus.ERROR,
        detail = e.message ?: "cancelled",
        failure = ProviderFailure(ProviderFailureKind.UNKNOWN, e.message ?: "cancelled"),
    )
} catch (e: Exception) {
    ProviderSearchOutcome(
        status = ProviderSearchStatus.ERROR,
        detail = e.message ?: e::class.java.simpleName,
        failure = ProviderFailure(ProviderFailureKind.UNKNOWN, e.message ?: e::class.java.simpleName),
    )
}

internal fun <T> describeProvider(outcome: ProviderSearchOutcome<T>): String {
    val reason = outcome.failure?.detail ?: outcome.detail
    return "${outcome.items.size}/${outcome.status.name}${reason?.let { " ($it)" }.orEmpty()}"
}
