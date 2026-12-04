package com.pulse.music.data.search

import com.pulse.music.data.music.InnerTubeMusicApi
import com.pulse.music.data.soundcloud.SoundCloudApiClient
import com.pulse.music.data.soundcloud.SoundCloudTrack
import com.pulse.music.data.spotify.SpotifyRecommendationApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import javax.inject.Inject
import javax.inject.Singleton

/** Spotify metadata provider. Playback resolves to YT Music, then SoundCloud. */
@Singleton
class SpotifyProvider @Inject constructor(
    private val api: SpotifyRecommendationApi,
    private val innerTube: InnerTubeMusicApi,
    private val soundCloudApi: SoundCloudApiClient,
) : MusicProvider {
    override val id: MusicProviderId = MusicProviderId.SPOTIFY

    override suspend fun search(query: String): ProviderSearchOutcome<SearchResultItem> {
        val search = api.searchTracks(query)
        val items = search.tracks.mapNotNull { track ->
            val name = track.name?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val id = track.id?.takeIf(String::isNotBlank)
                ?: track.uri?.removePrefix("spotify:track:")?.takeIf(String::isNotBlank)
                ?: return@mapNotNull null
            SearchResultItem(
                name = name,
                artist = track.artists.firstNotNullOfOrNull { it.name?.takeIf(String::isNotBlank) },
                durationMs = track.duration_ms ?: track.durationMs,
                subtitle = "Spotify",
                source = SearchSource.SPOTIFY,
                trackId = id,
            )
        }
        return ProviderSearchOutcome(
            items = items,
            detail = "token=${yesNo(search.hasPersonalToken)} client=${yesNo(search.hasClientToken)}",
        )
    }

    override suspend fun resolvePlayback(item: SearchResultItem): PlaybackRoute? {
        val title = item.name.trim()
        if (title.isBlank()) return null
        val artist = item.artist.orEmpty().trim()

        val videoId = safely {
            innerTube.findBestMatchOrNull(
                title = title,
                artist = artist,
                expectedDurationMs = item.durationMs,
            )?.videoId
        }
        if (!videoId.isNullOrBlank()) return PlaybackRoute.YouTube(videoId)

        val query = listOf(title, artist).filter(String::isNotBlank).joinToString(" ")
        val soundCloudMatch = safely {
            soundCloudApi.searchTracks(query, limit = 12)
                .map { track -> track to matchScore(track, title, artist) }
                .filter { (_, score) -> score >= if (artist.isBlank()) 3 else 4 }
                .maxByOrNull { (_, score) -> score }
                ?.first
        }
        return soundCloudMatch?.let { PlaybackRoute.SoundCloud(it.id.toString()) }
    }

    private suspend fun <T> safely(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        null
    } catch (_: Exception) {
        null
    }

    private fun matchScore(track: SoundCloudTrack, title: String, artist: String): Int {
        val candidateTitle = normalize(track.title)
        val wantedTitle = normalize(title)
        val titleScore = when {
            candidateTitle == wantedTitle -> 3
            candidateTitle.contains(wantedTitle) || wantedTitle.contains(candidateTitle) -> 2
            else -> return 0
        }
        val candidateArtist = normalize(track.artist)
        val wantedArtist = normalize(artist)
        val artistScore = when {
            wantedArtist.isBlank() -> 1
            candidateArtist == wantedArtist -> 2
            candidateArtist.contains(wantedArtist) || wantedArtist.contains(candidateArtist) -> 1
            else -> 0
        }
        return titleScore + artistScore
    }

    private fun normalize(value: String): String = value.lowercase()
        .replace(NON_WORD, " ")
        .trim()
        .replace(WHITESPACE, " ")

    private fun yesNo(value: Boolean): String = if (value) "yes" else "no"

    private companion object {
        val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
        val WHITESPACE = Regex("\\s+")
    }
}
