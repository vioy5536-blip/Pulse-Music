package com.pulse.music.data.cloud

import androidx.compose.runtime.Immutable

/** Firestore rows use exactly these source names. */
object CloudSource {
    const val YOUTUBE = "YOUTUBE"
    const val SOUNDCLOUD = "SOUNDCLOUD"
}

/**
 * One row of `users/{uid}/liked_tracks`.
 *
 * [id] is the provider identity (YouTube videoId or SoundCloud id/permalink),
 * never a title. [addedAt] keeps the original like order across devices.
 */
@Immutable
data class CloudTrack(
    val id: String,
    val source: String,
    val title: String,
    val artist: String,
    val artworkUrl: String? = null,
    val durationMs: Long? = null,
    val addedAt: Long = System.currentTimeMillis(),
)

/** One row of `users/{uid}/playlists`; SoundCloud/YouTube tracks keep their source. */
@Immutable
data class CloudPlaylist(
    val id: Long,
    val title: String,
    val subtitle: String,
    val mode: String,
    val tracks: List<CloudTrack>,
    val createdAtMillis: Long,
    val isPinned: Boolean = false,
)
