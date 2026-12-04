package com.pulse.music.data.search

import com.pulse.music.data.soundcloud.SoundCloudApiClient
import com.pulse.music.data.soundcloud.SoundCloudAuthManager
import com.pulse.music.data.soundcloud.SoundCloudNewPipeRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/**
 * SoundCloud search.
 *
 * Signed-in users go through api-v2 so private/owned catalogs and the OAuth
 * session are used. Anonymous users go through NewPipeExtractor: it needs no
 * session, and its public permalinks are also the identity playback resolves,
 * so a search hit can play without the user ever connecting SoundCloud.
 * Each path falls back to the other instead of returning an empty tab.
 */
@Singleton
class SoundCloudProvider @Inject constructor(
    private val api: SoundCloudApiClient,
    private val newPipe: SoundCloudNewPipeRepository,
    private val auth: SoundCloudAuthManager,
) : MusicProvider {
    override val id: MusicProviderId = MusicProviderId.SOUNDCLOUD

    override suspend fun search(query: String): ProviderSearchOutcome<SearchResultItem> {
        val items = if (auth.token().isNullOrBlank()) {
            fallback(first = { searchViaNewPipe(query) }, second = { searchViaApi(query) })
        } else {
            fallback(first = { searchViaApi(query) }, second = { searchViaNewPipe(query) })
        }
        return ProviderSearchOutcome(items = items)
    }

    private suspend fun searchViaApi(query: String): List<SearchResultItem> =
        api.searchTracks(query).map { track ->
            SearchResultItem(
                name = track.title,
                artist = track.artist,
                artworkUrl = track.artworkUrl,
                subtitle = "SoundCloud",
                url = track.permalinkUrl.orEmpty(),
                durationMs = track.durationMs,
                source = SearchSource.SOUNDCLOUD,
                trackId = track.id.toString(),
            )
        }

    /** Permalinks double as the provider id, so playback needs no extra lookup. */
    private suspend fun searchViaNewPipe(query: String): List<SearchResultItem> =
        newPipe.search(query).map { track ->
            SearchResultItem(
                name = track.title,
                artist = track.artist,
                artworkUrl = track.artworkUrl,
                subtitle = "SoundCloud",
                url = track.url,
                durationMs = track.durationMs,
                source = SearchSource.SOUNDCLOUD,
                trackId = track.url,
            )
        }

    private suspend fun <T> fallback(
        first: suspend () -> T,
        second: suspend () -> T,
    ): T = try {
        first()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        second()
    }

    override suspend fun resolvePlayback(item: SearchResultItem): PlaybackRoute? =
        item.trackId?.takeIf(String::isNotBlank)?.let(PlaybackRoute::SoundCloud)

    override suspend fun searchPlaylists(query: String): ProviderSearchOutcome<SearchResultItem> =
        ProviderSearchOutcome(
            items = api.searchPlaylists(query).map { playlist ->
                SearchResultItem(
                    name = playlist.title,
                    artist = playlist.description?.takeIf(String::isNotBlank),
                    artworkUrl = playlist.artworkUrl,
                    subtitle = playlist.trackCount
                        ?.let { "SoundCloud • $it tracks" }
                        ?: "SoundCloud",
                    entityId = playlist.id,
                    source = SearchSource.SOUNDCLOUD,
                )
            },
        )
}
