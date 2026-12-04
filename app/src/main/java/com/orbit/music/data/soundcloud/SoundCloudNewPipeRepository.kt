package com.orbit.music.data.soundcloud

import androidx.compose.runtime.Immutable
import com.orbit.music.data.music.NewPipeHttpDownloader
import com.orbit.music.data.music.SOUNDCLOUD_WEB_USER_AGENT
import com.orbit.music.data.music.TextMatch
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/** A SoundCloud search hit keyed by its public permalink, which is what NewPipe can resolve. */
@Immutable
data class SoundCloudNewPipeTrack(
    val url: String,
    val title: String,
    val artist: String,
    val artworkUrl: String? = null,
    val durationMs: Long? = null,
)

/**
 * A freshly extracted, playable SoundCloud URL.
 *
 * SoundCloud CDN links are signed and short-lived, so [expiresAtEpochMs] caps
 * the cache at two minutes even when the provider does not expose an expiry.
 */
@Immutable
data class SoundCloudNewPipeStream(
    val url: String,
    val mimeType: String,
    val isHls: Boolean,
    val bitrateKbps: Int?,
    val trackUrl: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val durationMs: Long?,
    val userAgent: String,
    val requestHeaders: Map<String, String>,
    val resolvedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
)

/** A SoundCloud author's profile and uploads, resolved without OAuth. */
@Immutable
data class SoundCloudNewPipeArtist(
    val name: String,
    val artworkUrl: String? = null,
    val tracks: List<SoundCloudNewPipeTrack> = emptyList(),
)

/**
 * Isolated SoundCloud backend built on NewPipeExtractor.
 *
 * Search uses [org.schabi.newpipe.extractor.search.SearchExtractor] and playback
 * uses [org.schabi.newpipe.extractor.stream.StreamExtractor.getAudioStreams],
 * so it does not touch the existing api-v2 client or any UI state.
 */
@Singleton
class SoundCloudNewPipeRepository @Inject constructor(
    http: OkHttpClient,
) {
    private val downloader = NewPipeHttpDownloader(http)

    @Volatile
    private var initialized = false
    private val initLock = Any()

    private val streamCache = ConcurrentHashMap<String, SoundCloudNewPipeStream>()

    suspend fun search(query: String, limit: Int = DEFAULT_LIMIT): List<SoundCloudNewPipeTrack> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            ensureInitialized()
            try {
                rawSearch(query, limit.coerceIn(1, MAX_LIMIT))
                    .mapNotNull { it.toTrack() }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw IOException("SoundCloud search failed for \"$query\"", error)
            }
        }

    /**
     * Author profile + uploads without a SoundCloud session.
     *
     * NewPipe's SoundCloud search returns stream items whose uploader is the
     * author, so the name is matched against `uploaderName`. When a confident
     * uploader is found, its channel tab is opened for the full upload list.
     * If that direct path finds nothing (network, parse, private uploads), the
     * plain author-name search results are used as the fallback so the artist
     * screen still has playable SoundCloud rows.
     */
    suspend fun fetchArtist(
        artistName: String,
        limit: Int = DEFAULT_ARTIST_LIMIT,
    ): SoundCloudNewPipeArtist? = withContext(Dispatchers.IO) {
        val clean = artistName.trim()
        if (clean.isBlank()) return@withContext null
        ensureInitialized()
        try {
            val firstPage = rawSearch(clean, MAX_ARTIST_SEARCH)
            var matched = firstPage.filter { uploaderMatches(it.uploaderName, clean) }
            if (matched.isEmpty()) {
                // Names often differ by suffix ("- Topic", "Official"); a
                // second, slightly broader query is cheap and still name-bound.
                val secondPage = rawSearch("$clean music", MAX_ARTIST_SEARCH)
                matched = (firstPage + secondPage)
                    .distinctBy { it.url }
                    .filter { uploaderMatches(it.uploaderName, clean) }
            }

            var profileName = matched.firstOrNull()?.uploaderName?.takeIf(String::isNotBlank) ?: clean
            var artwork = matched.firstOrNull()?.uploaderAvatars?.bestImageUrl()
            var tracks = matched.mapNotNull { it.toTrack() }

            // Only trust a channel when the uploader name matched; otherwise
            // the first hit could belong to a cover/remix uploader.
            val uploaderUrl = matched.firstOrNull()?.uploaderUrl?.takeIf { it.startsWith("http") }
            if (uploaderUrl != null) {
                try {
                    val channel = ServiceList.SoundCloud.getChannelExtractor(uploaderUrl)
                    channel.fetchPage()
                    val tab = channel.tabs.firstOrNull()
                    val channelTracks = tab?.let { listHandler ->
                        ServiceList.SoundCloud.getChannelTabExtractor(listHandler)
                            .also { it.fetchPage() }
                            .initialPage.items
                            .filterIsInstance<StreamInfoItem>()
                            .mapNotNull { it.toTrack() }
                    }.orEmpty()
                    if (channel.name?.isNotBlank() == true) profileName = channel.name
                    artwork = channel.avatars.bestImageUrl() ?: artwork
                    tracks = (tracks + channelTracks).distinctBy { it.url }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // Search results above still provide the fallback rows.
                }
            }

            if (tracks.isEmpty()) {
                // Last resort: keep the name-matched search page itself.
                tracks = firstPage.mapNotNull { it.toTrack() }
                artwork = artwork ?: firstPage.firstOrNull()?.uploaderAvatars?.bestImageUrl()
            }
            if (tracks.isEmpty()) return@withContext null
            SoundCloudNewPipeArtist(
                name = profileName,
                artworkUrl = artwork,
                tracks = tracks.distinctBy { it.url }.take(limit),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // A failed profile load must not crash the artist screen; the
            // caller falls back to its generic artist data.
            null
        }
    }

    private suspend fun rawSearch(query: String, limit: Int): List<StreamInfoItem> {
        val extractor = ServiceList.SoundCloud.getSearchExtractor(query)
        extractor.fetchPage()
        return extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .take(limit)
    }

    private fun uploaderMatches(uploaderName: String?, artistName: String): Boolean {
        val uploader = uploaderName?.takeIf { it.isNotBlank() } ?: return false
        val upload = TextMatch.normalize(uploader)
        val artist = TextMatch.normalize(artistName)
        if (upload.isBlank() || artist.isBlank()) return false
        return upload == artist ||
            upload.contains(artist) ||
            artist.contains(upload)
    }

    suspend fun resolveAudioStream(track: SoundCloudNewPipeTrack): SoundCloudNewPipeStream =
        resolveAudioStream(track.url)

    /**
     * Returns the best progressive audio URL, or the HLS manifest when the
     * provider only exposes segmented audio. Expired entries are dropped from
     * the short cache before a new extraction starts.
     */
    suspend fun resolveAudioStream(trackUrl: String): SoundCloudNewPipeStream =
        withContext(Dispatchers.IO) {
            val url = trackUrl.trim()
            if (url.isBlank()) throw IOException("SoundCloud track URL is blank")

            val now = System.currentTimeMillis()
            cached(url, now)?.let { return@withContext it }

            ensureInitialized()
            val info = try {
                StreamInfo.getInfo(ServiceList.SoundCloud, url)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw IOException("SoundCloud stream extraction failed for $url", error)
            }

            val stream = info.toPlayableStream(url, now)
            cache(url, stream)
            stream
        }

    /** Call when playback rejects a cached URL, so the next attempt re-extracts. */
    fun invalidate(trackUrl: String) {
        streamCache.remove(trackUrl.trim())
    }

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(initLock) {
            if (initialized) return
            NewPipe.init(downloader)
            initialized = true
        }
    }

    private fun cached(trackUrl: String, now: Long): SoundCloudNewPipeStream? {
        val hit = streamCache[trackUrl] ?: return null
        if (hit.expiresAtEpochMs <= now) {
            streamCache.remove(trackUrl, hit)
            return null
        }
        return hit
    }

    private fun cache(trackUrl: String, stream: SoundCloudNewPipeStream) {
        streamCache[trackUrl] = stream
        if (streamCache.size <= MAX_CACHE_ENTRIES) return
        streamCache.entries
            .minByOrNull { it.value.resolvedAtEpochMs }
            ?.let { streamCache.remove(it.key, it.value) }
    }

    private fun StreamInfoItem.toTrack(): SoundCloudNewPipeTrack? {
        val trackUrl = url?.takeIf { it.startsWith("http") } ?: return null
        return SoundCloudNewPipeTrack(
            url = trackUrl,
            title = name?.takeIf { it.isNotBlank() } ?: "Untitled",
            artist = uploaderName?.takeIf { it.isNotBlank() } ?: "Unknown artist",
            artworkUrl = thumbnails.bestImageUrl(),
            durationMs = duration.takeIf { it > 0 }?.times(1_000L),
        )
    }

    private fun StreamInfo.toPlayableStream(trackUrl: String, now: Long): SoundCloudNewPipeStream {
        // SoundCloud HLS endpoints can answer 200 with a JSON redirect wrapper and
        // some tracks expose only HLS; keep progressive mp3 first (it is a plain
        // audio body for ExoPlayer) and use HLS only when progressive is absent.
        val audio = audioStreams
            .asSequence()
            .filter {
                it.content.orEmpty().startsWith("http") ||
                    it.manifestUrl.orEmpty().startsWith("http")
            }
            .sortedWith(
                compareByDescending<AudioStream> { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
                    .thenByDescending { it.deliveryMethod == DeliveryMethod.HLS }
                    .thenByDescending { maxOf(it.averageBitrate, it.bitrate) },
            )
            .firstOrNull()

        val sourceUrl: String
        val mimeType: String
        val isHls: Boolean
        if (audio != null) {
            isHls = audio.deliveryMethod == DeliveryMethod.HLS
            sourceUrl = if (isHls) {
                audio.manifestUrl?.takeIf { it.isNotBlank() } ?: audio.content
            } else {
                audio.content
            }
            mimeType = if (isHls) {
                HLS_MIME_TYPE
            } else {
                audio.format?.mimeType?.takeIf { it.isNotBlank() } ?: DEFAULT_MIME_TYPE
            }
        } else {
            val hls = hlsUrl?.takeIf { it.isNotBlank() }
                ?: throw IOException("SoundCloud returned no playable audio stream for $trackUrl")
            sourceUrl = hls
            mimeType = HLS_MIME_TYPE
            isHls = true
        }

        return SoundCloudNewPipeStream(
            url = sourceUrl,
            mimeType = mimeType,
            isHls = isHls,
            bitrateKbps = audio?.let { maxOf(it.averageBitrate, it.bitrate) }?.takeIf { it > 0 },
            trackUrl = url?.takeIf { it.isNotBlank() } ?: trackUrl,
            title = name?.takeIf { it.isNotBlank() } ?: "Untitled",
            artist = uploaderName?.takeIf { it.isNotBlank() } ?: "Unknown artist",
            artworkUrl = thumbnails.bestImageUrl(),
            durationMs = duration.takeIf { it > 0 }?.times(1_000L),
            userAgent = SOUNDCLOUD_WEB_USER_AGENT,
            requestHeaders = PLAYBACK_HEADERS,
            resolvedAtEpochMs = now,
            expiresAtEpochMs = now + CACHE_TTL_MS,
        )
    }

    private fun List<Image>.bestImageUrl(): String? =
        maxByOrNull { it.width.toLong() * it.height.toLong() }?.url

    private companion object {
        const val DEFAULT_LIMIT = 20
        const val MAX_LIMIT = 50
        const val DEFAULT_ARTIST_LIMIT = 30
        const val MAX_ARTIST_SEARCH = 50
        const val MAX_CACHE_ENTRIES = 32
        // Must stay above MusicPlayer's RESOLVED_URL_EXPIRY_MARGIN_MS (2 min),
        // otherwise a freshly extracted SoundCloud URL is already "expired".
        const val CACHE_TTL_MS = 3 * 60 * 1000L
        const val DEFAULT_MIME_TYPE = "audio/mpeg"
        const val HLS_MIME_TYPE = "application/x-mpegURL"
        val PLAYBACK_HEADERS = mapOf(
            "Origin" to "https://soundcloud.com",
            "Referer" to "https://soundcloud.com/",
        )
    }
}
