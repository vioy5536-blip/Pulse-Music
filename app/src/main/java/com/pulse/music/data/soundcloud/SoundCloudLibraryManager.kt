package com.pulse.music.data.soundcloud

import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/** Holds the last successful SoundCloud library snapshot across refreshes. */
@Singleton
class SoundCloudLibraryManager @Inject constructor(
    private val api: SoundCloudApiClient,
    private val auth: SoundCloudAuthManager,
) {
    private val _playlists = MutableStateFlow<List<SoundCloudPlaylist>>(emptyList())
    val playlists: StateFlow<List<SoundCloudPlaylist>> = _playlists.asStateFlow()

    private val _likedTracks = MutableStateFlow<List<SoundCloudTrack>>(emptyList())
    val likedTracks: StateFlow<List<SoundCloudTrack>> = _likedTracks.asStateFlow()

    val likedPlaylist: SoundCloudPlaylist
        get() = SoundCloudPlaylist(
            id = LIKED_ID,
            title = "SoundCloud Liked",
            description = "Tracks you liked on SoundCloud",
            trackCount = _likedTracks.value.size,
            tracks = _likedTracks.value,
            isLiked = true,
        )

    fun entries(): List<SoundCloudPlaylist> = buildList {
        add(likedPlaylist)
        addAll(_playlists.value)
    }

    /** Returns null on success, the failure otherwise, keeping cached rows. */
    suspend fun refreshStrict(): Throwable? = try {
        if (!auth.isConnected.first()) {
            // SoundCloud is optional now: playback/search use NewPipe without a
            // token. Keep the last account snapshot instead of clearing it, so
            // the library and its SoundCloud filter stay populated.
            null
        } else {
            val (liked, playlists) = coroutineScope {
                val liked = async { api.fetchLikedTracks() }
                val playlists = async { api.fetchUserPlaylists() }
                liked.await() to playlists.await()
            }
            _likedTracks.value = liked
            _playlists.value = playlists
            null
        }
    } catch (cancellation: CancellationException) {
        currentCoroutineContext().ensureActive()
        cancellation
    } catch (e: Exception) {
        e
    }

    suspend fun loadPlaylist(id: String): SoundCloudPlaylist = when (id) {
        LIKED_ID -> likedPlaylist
        else -> api.fetchPlaylist(id)
    }

    suspend fun loadTrack(id: Long): SoundCloudTrack =
        _likedTracks.value.firstOrNull { it.id == id }
            ?: _playlists.value.asSequence().flatMap { it.tracks.asSequence() }
                .firstOrNull { it.id == id }
            ?: throw IOException("SoundCloud track $id is no longer in the library")

    companion object {
        const val LIKED_ID = "liked"
    }
}
