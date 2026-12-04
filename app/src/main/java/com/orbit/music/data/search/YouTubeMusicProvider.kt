package com.orbit.music.data.search

import com.orbit.music.data.music.InnerTubeMusicApi
import javax.inject.Inject
import javax.inject.Singleton

/** YouTube Music wrapper over the app's existing InnerTube song search. */
@Singleton
class YouTubeMusicProvider @Inject constructor(
    private val innerTube: InnerTubeMusicApi,
) : MusicProvider {
    override val id: MusicProviderId = MusicProviderId.YOUTUBE_MUSIC

    override suspend fun search(query: String): ProviderSearchOutcome<SearchResultItem> =
        ProviderSearchOutcome(
            items = innerTube.searchSongs(query).map { track ->
                SearchResultItem(
                    name = track.title,
                    artist = track.artist,
                    artworkUrl = track.artworkUrl,
                    subtitle = track.album,
                    videoId = track.videoId,
                    entityId = track.videoId,
                    durationMs = track.durationSeconds?.takeIf { it > 0 }?.times(1_000L),
                    source = SearchSource.YOUTUBE_MUSIC,
                    trackId = track.videoId,
                )
            },
        )

    override suspend fun resolvePlayback(item: SearchResultItem): PlaybackRoute? =
        item.videoId?.takeIf(String::isNotBlank)
            ?.let(PlaybackRoute::YouTube)
            ?: item.trackId?.takeIf(String::isNotBlank)
                ?.let(PlaybackRoute::YouTube)
}
