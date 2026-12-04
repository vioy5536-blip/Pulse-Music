package com.orbit.music.playback

import com.orbit.music.data.generate.GeneratedTrack
import com.orbit.music.data.generate.LocalAudioFormats

internal fun PlayableTrack.toGeneratedTrack() = GeneratedTrack(
    name = title,
    artist = artist,
    artworkUrl = artworkUrl,
    album = album,
    trackNumber = trackNumber,
    durationMs = durationMs,
    url = when {
        // SoundCloud keeps its provider identity: a numeric id or, for anonymous
        // NewPipe hits, the public permalink. Otherwise every like would be
        // re-matched to a different YouTube recording.
        !soundCloudTrackId.isNullOrBlank() ->
            soundCloudTrackId.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: "soundcloud://track/$soundCloudTrackId"
        // Pure device-local files (no videoId) keep their storage path/URI so offline likes
        // and offline playlists operate on the file directly.
        videoId.isNullOrBlank() -> LocalAudioFormats.importedPathOrNull(playbackUrl).orEmpty()
        else -> LocalAudioFormats.importedPathOrNull(playbackUrl)
            ?: "https://music.youtube.com/watch?v=$videoId"
    },
)
