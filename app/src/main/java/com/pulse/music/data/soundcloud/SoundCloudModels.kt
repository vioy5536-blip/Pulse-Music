package com.pulse.music.data.soundcloud

import androidx.compose.runtime.Immutable
import com.pulse.music.data.generate.GeneratedTrack

/** One SoundCloud track as returned by api-v2. The id is the real provider id. */
@Immutable
data class SoundCloudTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val artworkUrl: String? = null,
    val durationMs: Long? = null,
    val permalinkUrl: String? = null,
    val media: SoundCloudMedia? = null,
) {
    /** Keeps the provider id and source in the existing track model without
     * claiming to be a local file or a YouTube video. */
    fun toGeneratedTrack(): GeneratedTrack = GeneratedTrack(
        name = title,
        artist = artist,
        artworkUrl = artworkUrl,
        url = "soundcloud://track/$id",
        durationMs = durationMs,
    )
}

@Immutable
data class SoundCloudMedia(
    val transcodings: List<SoundCloudTranscoding> = emptyList(),
)

@Immutable
data class SoundCloudTranscoding(
    val url: String,
    val protocol: String? = null,
    val mimeType: String? = null,
    val quality: String? = null,
)

/** [id] is a provider id, or "liked" for the virtual Liked collection. */
@Immutable
data class SoundCloudPlaylist(
    val id: String,
    val title: String,
    val description: String? = null,
    val artworkUrl: String? = null,
    val trackCount: Int? = null,
    val tracks: List<SoundCloudTrack> = emptyList(),
    val isLiked: Boolean = false,
)

@Immutable
data class SoundCloudAccount(
    val username: String = "",
    val avatarUrl: String? = null,
) {
    val isConnected: Boolean get() = username.isNotBlank()
}

/** A playable Media3 source; HLS streams keep their m3u8 url. */
@Immutable
data class SoundCloudStream(
    val url: String,
    val mimeType: String,
    val isHls: Boolean = false,
)
