package com.pulse.music.ui.playlist

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulse.music.data.artwork.ArtworkRepository
import com.pulse.music.data.generate.GenerateRepository
import com.pulse.music.data.generate.GeneratedTrack
import com.pulse.music.data.generate.RECOMMENDATION_TRACK_COUNT
import com.pulse.music.data.generate.isSoundCloudTrack
import com.pulse.music.data.naming.PlaylistNamer
import com.pulse.music.data.playlist.PlaylistRepository
import com.pulse.music.data.playlist.PlaylistExportEvents
import com.pulse.music.data.playlist.SavedPlaylist
import com.pulse.music.data.playlist.LIKED_SONGS_MODE
import com.pulse.music.data.playlist.LOCAL_SONGS_MODE
import com.pulse.music.data.playlist.isYouTubeOnly
import com.pulse.music.data.repository.AuthRepository
import com.pulse.music.data.soundcloud.SoundCloudAuthManager
import com.pulse.music.data.soundcloud.SoundCloudLibraryManager
import com.pulse.music.data.soundcloud.SoundCloudPlaylist
import com.pulse.music.util.FileExportHelper
import com.pulse.music.util.PlaylistExportFormat
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.catch
import com.pulse.music.data.playlist.SpotifyUserPlaylist
import com.pulse.music.data.playlist.SpotifyPlaylistImporter
import com.pulse.music.data.spotify.SpotifyPreferences
import com.pulse.music.data.local.SettingsPreferences

enum class ExportFormat { CSV, M3U }
enum class PlaylistSortMode { DATE_DESC, DATE_ASC, NAME, TRACK_COUNT }

enum class LibraryProvider(val label: String) {
    LOCAL("Local"),
    YOUTUBE_MUSIC("YouTube Music"),
    SOUNDCLOUD("SoundCloud"),
    SPOTIFY("Spotify"),
}

enum class LibraryFilter(val label: String) {
    ALL("Все"),
    YOUTUBE_MUSIC("YouTube Music"),
    SOUNDCLOUD("SoundCloud"),
    SPOTIFY("Spotify"),
}

@Immutable
data class ProviderLibraryState(
    val connected: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
)

/** One library row with its real provider and that provider's original id.
 * The wrapped models are kept so play/open/like actions still go through the
 * client that owns the item instead of a lossy copy. */
@Immutable
data class UnifiedLibraryEntry(
    val key: String,
    val provider: LibraryProvider,
    val sourceId: String,
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val trackCount: Int?,
    val savedPlaylist: SavedPlaylist? = null,
    val spotifyPlaylist: SpotifyUserPlaylist? = null,
    val soundCloudPlaylist: SoundCloudPlaylist? = null,
)

private const val PROVIDER_TIMEOUT_MS = 12_000L

private fun defaultProviderStates(): Map<LibraryProvider, ProviderLibraryState> = mapOf(
    LibraryProvider.LOCAL to ProviderLibraryState(connected = true),
    LibraryProvider.YOUTUBE_MUSIC to ProviderLibraryState(),
    LibraryProvider.SOUNDCLOUD to ProviderLibraryState(),
    LibraryProvider.SPOTIFY to ProviderLibraryState(),
)

private fun Map<LibraryProvider, ProviderLibraryState>.withProvider(
    provider: LibraryProvider,
    update: ProviderLibraryState.() -> ProviderLibraryState,
): Map<LibraryProvider, ProviderLibraryState> = toMutableMap().also {
    it[provider] = update(it[provider] ?: ProviderLibraryState())
}

private fun LibraryFilter.matches(provider: LibraryProvider): Boolean = when (this) {
    LibraryFilter.ALL -> true
    LibraryFilter.YOUTUBE_MUSIC -> provider == LibraryProvider.YOUTUBE_MUSIC
    LibraryFilter.SOUNDCLOUD -> provider == LibraryProvider.SOUNDCLOUD
    LibraryFilter.SPOTIFY -> provider == LibraryProvider.SPOTIFY
}

fun PlaylistUiState.visibleLibraryEntries(): List<UnifiedLibraryEntry> = buildList {
    playlists.filterNot { it.mode == LOCAL_SONGS_MODE }.forEach { playlist ->
        val provider = if (playlist.isYouTubeOnly) LibraryProvider.YOUTUBE_MUSIC else LibraryProvider.LOCAL
        add(
            UnifiedLibraryEntry(
                key = "${provider.name}:${playlist.remotePlaylistId ?: playlist.id}",
                provider = provider,
                sourceId = playlist.remotePlaylistId ?: playlist.id.toString(),
                title = playlist.title,
                subtitle = playlist.subtitle,
                artworkUrl = playlist.remoteArtworkUrl,
                trackCount = playlist.remoteTrackCount ?: playlist.tracks.size.takeIf { it > 0 },
                savedPlaylist = playlist,
            ),
        )
    }
    spotifyPlaylists.forEach { playlist ->
        add(
            UnifiedLibraryEntry(
                key = "${LibraryProvider.SPOTIFY.name}:${playlist.id}",
                provider = LibraryProvider.SPOTIFY,
                sourceId = playlist.id,
                title = playlist.name,
                subtitle = playlist.description,
                artworkUrl = playlist.artworkUrl,
                trackCount = playlist.trackCount,
                spotifyPlaylist = playlist,
            ),
        )
    }
    soundCloudPlaylists.forEach { playlist ->
        add(
            UnifiedLibraryEntry(
                key = "${LibraryProvider.SOUNDCLOUD.name}:${playlist.id}",
                provider = LibraryProvider.SOUNDCLOUD,
                sourceId = playlist.id,
                title = playlist.title,
                subtitle = playlist.description,
                artworkUrl = playlist.artworkUrl,
                trackCount = playlist.trackCount ?: playlist.tracks.size.takeIf { it > 0 },
                soundCloudPlaylist = playlist,
            ),
        )
    }
    // SoundCloud no longer needs an OAuth session: Pulse-account playlists that
    // hold SoundCloud rows (synced from Firestore or liked on this device) are
    // listed here too, so the filter is useful right after a Pulse sign-in.
    if (libraryFilter == LibraryFilter.SOUNDCLOUD) {
        playlists.forEach { playlist ->
            if (playlist.mode == LOCAL_SONGS_MODE) return@forEach
            val soundCloudTracks = playlist.tracks.filter { it.isSoundCloudTrack() }
            if (soundCloudTracks.isEmpty()) return@forEach
            add(
                UnifiedLibraryEntry(
                    key = "soundcloud-local:${playlist.id}",
                    provider = LibraryProvider.SOUNDCLOUD,
                    sourceId = playlist.id.toString(),
                    title = playlist.title,
                    subtitle = "Pulse Music • ${soundCloudTracks.size} SoundCloud tracks",
                    artworkUrl = soundCloudTracks.firstOrNull()?.artworkUrl,
                    trackCount = soundCloudTracks.size,
                    savedPlaylist = playlist.copy(tracks = soundCloudTracks),
                ),
            )
        }
    }
}.filter { libraryFilter.matches(it.provider) }

fun PlaylistUiState.hasConnectedExternalProvider(): Boolean =
    listOf(LibraryProvider.YOUTUBE_MUSIC, LibraryProvider.SOUNDCLOUD, LibraryProvider.SPOTIFY)
        .any { providerStates[it]?.connected == true }

@Immutable
data class PlaylistUiState(
    val isLoading: Boolean = true,
    val playlists: List<SavedPlaylist> = emptyList(),
    val spotifyPlaylists: List<SpotifyUserPlaylist> = emptyList(),
    val soundCloudPlaylists: List<SoundCloudPlaylist> = emptyList(),
    val isSpotifySyncEnabled: Boolean = false,
    val isSpotifyLoading: Boolean = false,
    val providerStates: Map<LibraryProvider, ProviderLibraryState> = defaultProviderStates(),
    val libraryFilter: LibraryFilter = LibraryFilter.ALL,
    val sortMode: PlaylistSortMode = PlaylistSortMode.DATE_DESC,
    val expandedIds: Set<Long> = emptySet(),
    val newestId: Long? = null,
    val justSavedBannerVisible: Boolean = false,
    val exportSheetForPlaylistId: Long? = null,
    val deleteConfirmForPlaylistId: Long? = null,
    val regeneratingId: Long? = null,
    val toastMessage: String? = null,
    val deleteScrobbleAuthRequired: Boolean = false,
    val isGenerating: Boolean = false,
    val generatingMessage: String = "",
    val createDialogVisible: Boolean = false,
    val renamePlaylistId: Long? = null,
    val detailPlaylist: SavedPlaylist? = null,
    val isDetailLoading: Boolean = false,
)

/**
 * Full port of playlist.js's saved-playlist screen state: list + expand/
 * collapse + the "just generated" regenerate bar (§4.2) + export (§4.6) +
 * Generate Similar (§4.7) + delete. Reads/writes through PlaylistRepository
 * (Room), so anything GenerateViewModel saves shows up here automatically
 * on next load() — this ViewModel calls load() from init and whenever the
 * screen becomes visible again (the Composable re-triggers it via a
 * lifecycle-aware LaunchedEffect key, not polling).
 */
@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val generateRepository: GenerateRepository,
    private val artworkRepository: ArtworkRepository,
    private val authRepository: AuthRepository,
    private val fileExportHelper: FileExportHelper,
    private val generationStatus: com.pulse.music.data.generate.GenerationStatus,
    private val exportEvents: PlaylistExportEvents,
    private val ytMusicPreferences: com.pulse.music.data.ytmusic.YtMusicPreferences,
    private val ytMusicSyncManager: com.pulse.music.data.ytmusic.YtMusicSyncManager,
    private val ytMusicLibraryManager: com.pulse.music.data.ytmusic.YtMusicLibraryManager,
    private val trackDownloadManager: com.pulse.music.data.download.TrackDownloadManager,
    private val routeNavigator: com.pulse.music.ui.navigation.AppRouteNavigator,
    private val localMusicLibrary: com.pulse.music.data.localmusic.LocalMusicLibrary,
    private val spotifyPlaylistImporter: SpotifyPlaylistImporter,
    private val spotifyPreferences: SpotifyPreferences,
    private val settingsPreferences: SettingsPreferences,
    private val soundCloudAuth: SoundCloudAuthManager,
    private val soundCloudLibrary: SoundCloudLibraryManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlaylistUiState())
    val uiState: StateFlow<PlaylistUiState> = _uiState.asStateFlow()

    /** Songs saved for offline, for Library's Downloads card. */
    val downloadedCount: StateFlow<Int> = trackDownloadManager.downloadedTrackDao.getAll()
        .map { it.size }
        .catch { emit(0) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun openDownloads() {
        routeNavigator.navigateTo(com.pulse.music.ui.navigation.Screen.Downloads.route)
    }

    private val trackMoveVersions = mutableMapOf<Long, Long>()
    private val pendingTrackMoves = mutableMapOf<Long, Int>()

    private fun keepDraggedOrder(id: Long, readVersions: Map<Long, Long>): Boolean =
        (pendingTrackMoves[id] ?: 0) > 0 || trackMoveVersions[id] != readVersions[id]

    val syncedPlaylistIds: StateFlow<Set<Long>?> = ytMusicPreferences.syncedPlaylistIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun toggleYtSync(playlistId: Long) {
        viewModelScope.launch {
            // A failed read must abort the toggle: an empty fallback here
            // would rewrite the sync selection from a partial list.
            val allIds = try {
                playlistRepository.getAll().map { it.id }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (e: Exception) {
                android.util.Log.e("PlaylistViewModel", "Couldn't read playlists for sync toggle", e)
                _uiState.update { it.copy(toastMessage = "Couldn't read playlists. Try again.") }
                return@launch
            }
            val current = ytMusicPreferences.syncedPlaylistIds.first() ?: allIds.toSet()
            val isSynced = playlistId in current
            ytMusicPreferences.togglePlaylistSync(allIds, playlistId, !isSynced)
            if (ytMusicPreferences.syncEnabled.first()) {
                runCatching { ytMusicSyncManager.syncNow("selection_change") }
            }
            _uiState.update {
                it.copy(toastMessage = if (!isSynced) "Playlist added to YouTube Music sync" else "Playlist removed from YouTube Music sync")
            }
        }
    }

    init {
        viewModelScope.launch {
            combine(
                ytMusicPreferences.connection.map { it.isConnected },
                spotifyPreferences.isConnected,
                settingsPreferences.settings.map { it.spotifyPlaylistsSyncEnabled },
                soundCloudAuth.isConnected,
            ) { ytConnected, spotifyConnected, spotifySyncEnabled, soundCloudConnected ->
                ProviderConnections(
                    youtube = ytConnected,
                    spotify = spotifyConnected && spotifySyncEnabled,
                    spotifySyncEnabled = spotifySyncEnabled,
                    soundCloud = soundCloudConnected,
                )
            }.distinctUntilChanged().collect { connections ->
                _uiState.update { current ->
                    current.copy(
                        isSpotifySyncEnabled = connections.spotifySyncEnabled,
                        providerStates = current.providerStates
                            .withProvider(LibraryProvider.YOUTUBE_MUSIC) { copy(connected = connections.youtube) }
                            .withProvider(LibraryProvider.SOUNDCLOUD) { copy(connected = connections.soundCloud) }
                            .withProvider(LibraryProvider.SPOTIFY) { copy(connected = connections.spotify) },
                    )
                }
                load()
            }
        }
        viewModelScope.launch {
            var wasGenerating = false
            generationStatus.state.collect { progress ->
                _uiState.update { it.copy(isGenerating = progress.isGenerating, generatingMessage = progress.message) }
                if (wasGenerating && !progress.isGenerating) {
                    load()
                }
                wasGenerating = progress.isGenerating
            }
        }
        viewModelScope.launch {
            exportEvents.failures.collect { message ->
                _uiState.update { it.copy(toastMessage = message) }
            }
        }
        viewModelScope.launch {
            // Debounced: a single drag-reorder fires one change per crossed
            // row. Reloading on every one would yank the list mid-drag (full
            // re-read + YT refresh + sync pass per row) and race the
            // persists, so the order snaps back instead of sticking. The
            // optimistic detail update keeps the row under the finger; one
            // reload after the drag settles confirms the persisted order.
            playlistRepository.changes.debounce(750L).collect { load() }
        }
        viewModelScope.launch {
            ytMusicLibraryManager.playlists.collect { remote ->
                val openRemoteId = _uiState.value.detailPlaylist
                    ?.takeIf { it.isYouTubeOnly }
                    ?.id
                _uiState.update { current ->
                    val local = current.playlists.filterNot { it.isYouTubeOnly }
                    current.copy(playlists = mergeAndDeduplicatePlaylists(local, remote, current.sortMode))
                }
                if (openRemoteId != null && remote.any { it.id == openRemoteId }) {
                    ytMusicLibraryManager.loadDetail(openRemoteId)?.let { refreshed ->
                        _uiState.update { current ->
                            current.copy(
                                detailPlaylist = refreshed,
                                playlists = current.playlists.map { playlist ->
                                    if (playlist.id == refreshed.id) refreshed else playlist
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    private data class ProviderConnections(
        val youtube: Boolean,
        val spotify: Boolean,
        val spotifySyncEnabled: Boolean,
        val soundCloud: Boolean,
    )

    private data class ProviderSnapshot(
        val playlists: List<SavedPlaylist> = emptyList(),
        val spotify: List<SpotifyUserPlaylist> = emptyList(),
        val soundCloud: List<SoundCloudPlaylist> = emptyList(),
        val error: String? = null,
    )

    private data class LoadedLibrary(
        val local: List<SavedPlaylist>,
        val youtube: ProviderSnapshot,
        val spotify: ProviderSnapshot,
        val soundCloud: ProviderSnapshot,
    )

    private suspend fun readLocalPlaylists(): List<SavedPlaylist> = try {
        // The built-in "Local songs" playlist is always present.
        playlistRepository.getAll().let { all ->
            if (all.any { it.mode == LOCAL_SONGS_MODE }) all
            else runCatching { playlistRepository.ensureLocalSongs() }
                .map { playlistRepository.getAll() }
                .getOrDefault(all)
        }
    } catch (cancellation: CancellationException) {
        currentCoroutineContext().ensureActive()
        throw cancellation
    } catch (e: Exception) {
        android.util.Log.e("PlaylistViewModel", "Error reading local playlists", e)
        emptyList()
    }

    private suspend fun loadYouTubeSnapshot(): ProviderSnapshot {
        if (_uiState.value.providerStates[LibraryProvider.YOUTUBE_MUSIC]?.connected != true) {
            return ProviderSnapshot()
        }
        val cached = runCatching { ytMusicLibraryManager.playlists.first() }.getOrDefault(emptyList())
        return withTimeout(PROVIDER_TIMEOUT_MS) {
            try {
                val failure = ytMusicLibraryManager.refreshStrict()
                ProviderSnapshot(
                    playlists = cached,
                    error = failure?.let { providerError(LibraryProvider.YOUTUBE_MUSIC, it) },
                )
            } catch (e: TimeoutCancellationException) {
                ProviderSnapshot(playlists = cached, error = providerError(LibraryProvider.YOUTUBE_MUSIC, e))
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw e
            } catch (e: Exception) {
                ProviderSnapshot(playlists = cached, error = providerError(LibraryProvider.YOUTUBE_MUSIC, e))
            }
        }
    }

    private suspend fun loadSpotifySnapshot(): ProviderSnapshot {
        if (_uiState.value.providerStates[LibraryProvider.SPOTIFY]?.connected != true) {
            return ProviderSnapshot()
        }
        val cached = _uiState.value.spotifyPlaylists
        return withTimeout(PROVIDER_TIMEOUT_MS) {
            try {
                val (playlistsResult, likedCountResult) = coroutineScope {
                    val playlists = async { spotifyPlaylistImporter.fetchUserPlaylistsStrict() }
                    val likedCount = async { spotifyPlaylistImporter.fetchLikedSongsCountStrict() }
                    playlists.await() to likedCount.await()
                }
                val failure = playlistsResult.exceptionOrNull() ?: likedCountResult.exceptionOrNull()
                ProviderSnapshot(
                    spotify = listOf(
                        SpotifyUserPlaylist(
                            id = "liked",
                            name = "Liked Songs",
                            description = "Your Spotify likes",
                            artworkUrl = null,
                            trackCount = likedCountResult.getOrNull(),
                        ),
                    ) + playlistsResult.getOrDefault(emptyList()),
                    error = failure?.let { providerError(LibraryProvider.SPOTIFY, it) },
                )
            } catch (e: TimeoutCancellationException) {
                ProviderSnapshot(spotify = cached, error = providerError(LibraryProvider.SPOTIFY, e))
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw e
            } catch (e: Exception) {
                ProviderSnapshot(spotify = cached, error = providerError(LibraryProvider.SPOTIFY, e))
            }
        }
    }

    private suspend fun loadSoundCloudSnapshot(): ProviderSnapshot {
        // No OAuth gate: SoundCloud search/playback work anonymously through
        // NewPipe, and the SoundCloud filter also lists Pulse-account tracks
        // restored from Firestore. A missing session only means no account rows.
        return withTimeout(PROVIDER_TIMEOUT_MS) {
            try {
                val cached = soundCloudLibrary.entries()
                val failure = soundCloudLibrary.refreshStrict()
                ProviderSnapshot(
                    soundCloud = if (failure == null) soundCloudLibrary.entries() else cached,
                    error = failure?.let { providerError(LibraryProvider.SOUNDCLOUD, it) },
                )
            } catch (e: TimeoutCancellationException) {
                ProviderSnapshot(soundCloud = soundCloudLibrary.entries(), error = providerError(LibraryProvider.SOUNDCLOUD, e))
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw e
            } catch (e: Exception) {
                ProviderSnapshot(soundCloud = soundCloudLibrary.entries(), error = providerError(LibraryProvider.SOUNDCLOUD, e))
            }
        }
    }

    private fun providerError(provider: LibraryProvider, error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            error is TimeoutCancellationException -> "${provider.label} took too long. Showing what's available."
            message.contains("401", ignoreCase = true) ||
                message.contains("403", ignoreCase = true) ||
                message.contains("unauthorized", ignoreCase = true) ||
                message.contains("expired", ignoreCase = true) -> "${provider.label} session expired. Reconnect to refresh."
            message.contains("offline", ignoreCase = true) ||
                message.contains("failed to connect", ignoreCase = true) -> "${provider.label} is offline. Showing what's available."
            else -> "${provider.label} couldn't load. Showing what's available."
        }
    }

    /** Re-reads every connected provider in parallel; one provider's failure or
     * timeout is reported beside its rows instead of blocking the others. */
    fun load(justGeneratedId: Long? = null) {
        viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    isLoading = true,
                    isSpotifyLoading = current.providerStates[LibraryProvider.SPOTIFY]?.connected == true,
                    providerStates = current.providerStates
                        .withProvider(LibraryProvider.YOUTUBE_MUSIC) { copy(isLoading = connected) }
                        .withProvider(LibraryProvider.SOUNDCLOUD) { copy(isLoading = connected, error = null) }
                        .withProvider(LibraryProvider.SPOTIFY) { copy(isLoading = connected, error = null) },
                )
            }
            val readVersions = trackMoveVersions.toMap()
            val (local, youtube, spotify, soundCloud) = coroutineScope {
                val localDeferred = async { readLocalPlaylists() }
                val youtubeDeferred = async { loadYouTubeSnapshot() }
                val spotifyDeferred = async { loadSpotifySnapshot() }
                val soundCloudDeferred = async { loadSoundCloudSnapshot() }
                LoadedLibrary(
                    local = localDeferred.await(),
                    youtube = youtubeDeferred.await(),
                    spotify = spotifyDeferred.await(),
                    soundCloud = soundCloudDeferred.await(),
                )
            }
            val all = mergeAndDeduplicatePlaylists(local + youtube.playlists, emptyList(), _uiState.value.sortMode)
            val newest = justGeneratedId ?: all.maxByOrNull { it.createdAtMillis }?.id
            _uiState.update { current ->
                val currentById = current.playlists.associateBy { it.id }
                val refreshed = all.map { playlist ->
                    if (keepDraggedOrder(playlist.id, readVersions)) currentById[playlist.id] ?: playlist else playlist
                }
                val currentDetailId = current.detailPlaylist?.id
                val updatedDetail = if (currentDetailId != null && currentDetailId >= 0L) {
                    if (keepDraggedOrder(currentDetailId, readVersions)) current.detailPlaylist
                    else refreshed.firstOrNull { pl -> pl.id == currentDetailId }
                } else {
                    current.detailPlaylist
                }
                current.copy(
                    isLoading = false,
                    isSpotifyLoading = false,
                    playlists = refreshed,
                    spotifyPlaylists = spotify.spotify,
                    soundCloudPlaylists = soundCloud.soundCloud,
                    detailPlaylist = updatedDetail ?: current.detailPlaylist,
                    newestId = newest,
                    expandedIds = if (justGeneratedId != null) setOf(justGeneratedId) else current.expandedIds,
                    justSavedBannerVisible = justGeneratedId != null,
                    providerStates = current.providerStates
                        .withProvider(LibraryProvider.YOUTUBE_MUSIC) { copy(isLoading = false, error = youtube.error) }
                        .withProvider(LibraryProvider.SOUNDCLOUD) { copy(isLoading = false, error = soundCloud.error) }
                        .withProvider(LibraryProvider.SPOTIFY) { copy(isLoading = false, error = spotify.error) },
                )
            }
            if (justGeneratedId != null) {
                all.firstOrNull { it.id == justGeneratedId }?.let { pl ->
                    try {
                        artworkRepository.enrichBatch(pl.tracks.take(6).map { it.name to it.artist })
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (e: Exception) {
                        android.util.Log.e("PlaylistViewModel", "Error pre-warming artwork", e)
                    }
                }
            }
            runCatching { ytMusicSyncManager.syncNow("playlist_open") }
        }
    }

    fun setLibraryFilter(filter: LibraryFilter) {
        _uiState.update { it.copy(libraryFilter = filter) }
    }

    fun openYouTubeLogin() {
        routeNavigator.navigateTo(com.pulse.music.ui.navigation.Screen.YouTubeLogin.route)
    }

    fun openSpotifyLogin() {
        routeNavigator.navigateTo(com.pulse.music.ui.navigation.Screen.SpotifyLogin.route)
    }

    fun openSoundCloudLogin() {
        routeNavigator.navigateTo(com.pulse.music.ui.navigation.Screen.SoundCloudLogin.route)
    }

    fun openSoundCloudPlaylist(playlistId: String) {
        routeNavigator.navigateTo(
            com.pulse.music.ui.navigation.Screen.SoundCloudPlaylistDetail.createRoute(playlistId),
        )
    }

    /** Loads a specific playlist by ID directly from Room for the detail screen. */
    fun loadDetail(playlistId: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isDetailLoading = true) }
            val readVersions = trackMoveVersions.toMap()
            val pl = if (playlistId < 0L) {
                ytMusicLibraryManager.loadDetail(playlistId) { updated ->
                    _uiState.update { current ->
                        current.copy(
                            isDetailLoading = updated.tracks.isEmpty() && current.isDetailLoading,
                            detailPlaylist = updated,
                            playlists = current.playlists.map { existing ->
                                if (existing.id == updated.id) updated else existing
                            },
                        )
                    }
                    if (updated.tracks.isNotEmpty()) {
                        viewModelScope.launch {
                            try {
                                artworkRepository.enrichBatch(updated.tracks.take(10).map { t -> t.name to t.artist })
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (e: Exception) {
                                android.util.Log.e("PlaylistViewModel", "Error pre-warming artwork", e)
                            }
                        }
                    }
                }
            } else {
                playlistRepository.getById(playlistId)
            }
            _uiState.update {
                if (keepDraggedOrder(playlistId, readVersions)) return@update it.copy(isDetailLoading = false)
                it.copy(
                    isDetailLoading = false,
                    detailPlaylist = pl ?: it.detailPlaylist,
                    playlists = if (pl != null) {
                        if (it.playlists.any { existing -> existing.id == pl.id }) {
                            it.playlists.map { existing -> if (existing.id == pl.id) pl else existing }
                        } else it.playlists + pl
                    } else it.playlists,
                )
            }
            if (pl != null && pl.tracks.isNotEmpty()) {
                try {
                    artworkRepository.enrichBatch(pl.tracks.take(10).map { t -> t.name to t.artist })
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (e: Exception) {
                    android.util.Log.e("PlaylistViewModel", "Error pre-warming artwork", e)
                }
            }
        }
    }

    fun setSortMode(mode: PlaylistSortMode) {
        _uiState.update { s ->
            val sorted = sortPlaylists(s.playlists, mode)
            s.copy(sortMode = mode, playlists = sorted)
        }
    }

    private fun sortPlaylists(playlists: List<SavedPlaylist>, mode: PlaylistSortMode): List<SavedPlaylist> =
        playlists.sortedWith(
            when (mode) {
                PlaylistSortMode.DATE_DESC -> compareByDescending<SavedPlaylist> { it.mode == LIKED_SONGS_MODE && it.isPinned }
                    .thenByDescending { it.isPinned }
                    .thenByDescending { it.createdAtMillis }
                PlaylistSortMode.DATE_ASC -> compareByDescending<SavedPlaylist> { it.mode == LIKED_SONGS_MODE && it.isPinned }
                    .thenByDescending { it.isPinned }
                    .thenBy { it.createdAtMillis }
                PlaylistSortMode.NAME -> compareByDescending<SavedPlaylist> { it.mode == LIKED_SONGS_MODE && it.isPinned }
                    .thenByDescending { it.isPinned }
                    .thenBy { it.title.lowercase() }
                PlaylistSortMode.TRACK_COUNT -> compareByDescending<SavedPlaylist> { it.mode == LIKED_SONGS_MODE && it.isPinned }
                    .thenByDescending { it.isPinned }
                    .thenByDescending { it.remoteTrackCount ?: it.tracks.size }
            },
        )

    private fun mergeAndDeduplicatePlaylists(
        local: List<SavedPlaylist>,
        remote: List<SavedPlaylist>,
        mode: PlaylistSortMode,
    ): List<SavedPlaylist> {
        val dedupedRemote = remote.filterNot { r ->
            local.any { l ->
                (l.remotePlaylistId != null && l.remotePlaylistId == r.remotePlaylistId) ||
                l.title.equals(r.title, ignoreCase = true)
            }
        }
        return sortPlaylists(local + dedupedRemote, mode).distinctBy { it.id }
    }

    fun regenerateLatest() {
        val newest = _uiState.value.playlists.maxByOrNull { it.createdAtMillis } ?: return
        regenerate(newest.id)
    }

    fun dismissJustSavedBanner() = _uiState.update { it.copy(justSavedBannerVisible = false) }

    fun toggleExpanded(id: Long) {
        _uiState.update { s ->
            val next = s.expandedIds.toMutableSet()
            if (id in next) next.remove(id) else next.add(id)
            s.copy(expandedIds = next)
        }
    }

    fun openCreateDialog() = _uiState.update { it.copy(createDialogVisible = true) }
    fun dismissCreateDialog() = _uiState.update { it.copy(createDialogVisible = false) }

    fun createCustomPlaylist(title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val playlist = playlistRepository.createCustom(title)
            _uiState.update {
                it.copy(
                    createDialogVisible = false,
                    expandedIds = it.expandedIds + playlist.id,
                    toastMessage = "Created ${playlist.title}",
                )
            }
            load()
        }
    }

    fun requestRename(id: Long) = _uiState.update { it.copy(renamePlaylistId = id) }
    fun dismissRename() = _uiState.update { it.copy(renamePlaylistId = null) }

    fun renamePlaylist(title: String) {
        val id = _uiState.value.renamePlaylistId ?: return
        if (title.isBlank()) return
        viewModelScope.launch {
            playlistRepository.rename(id, title)
            _uiState.update { it.copy(renamePlaylistId = null, toastMessage = "Playlist renamed") }
            load()
        }
    }

    fun makeLocal(id: Long) {
        viewModelScope.launch {
            val saved = try {
                ytMusicLibraryManager.makeLocal(id)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (e: Exception) {
                android.util.Log.e("PlaylistViewModel", "Make-local failed for $id", e)
                null
            }
            _uiState.update {
                it.copy(
                    toastMessage = if (saved != null) "${saved.title} is now available locally" else "Couldn't make playlist local",
                    detailPlaylist = saved ?: it.detailPlaylist,
                )
            }
            if (saved != null) load(justGeneratedId = saved.id)
        }
    }

    fun setCustomCover(id: Long, uri: String?) {
        viewModelScope.launch {
            playlistRepository.setCustomCover(id, uri)
            _uiState.update {
                it.copy(toastMessage = if (uri.isNullOrBlank()) "Using automatic playlist cover" else "Playlist cover updated")
            }
            load()
        }
    }

    fun togglePinned(id: Long) {
        val playlist = _uiState.value.playlists.firstOrNull { it.id == id }
            ?: _uiState.value.detailPlaylist?.takeIf { it.id == id }
            ?: return
        viewModelScope.launch {
            val willBePinned = !playlist.isPinned
            if (id < 0L) {
                ytMusicLibraryManager.togglePinned(id, willBePinned)
            } else {
                playlistRepository.setPinned(id, willBePinned)
            }
            _uiState.update { current ->
                val updatedPlaylists = current.playlists.map { if (it.id == id) it.copy(isPinned = willBePinned) else it }
                val sorted = sortPlaylists(updatedPlaylists, current.sortMode)
                current.copy(
                    playlists = sorted,
                    detailPlaylist = if (current.detailPlaylist?.id == id) current.detailPlaylist?.copy(isPinned = willBePinned) else current.detailPlaylist,
                    toastMessage = if (willBePinned) "Playlist pinned to top" else "Playlist unpinned",
                )
            }
            if (id >= 0L) load()
        }
    }

    fun removeTrack(playlistId: Long, index: Int) {
        val before = _uiState.value.detailPlaylist?.takeIf { it.id == playlistId }
        if (playlistId < 0L && before != null && index in before.tracks.indices) {
            _uiState.update { current ->
                current.copy(
                    detailPlaylist = before.copy(
                        tracks = before.tracks.filterIndexed { trackIndex, _ -> trackIndex != index },
                        remoteTrackCount = before.remoteTrackCount?.let { maxOf(0, it - 1) },
                    ),
                )
            }
        }
        viewModelScope.launch {
            val updated = if (playlistId < 0L) {
                ytMusicLibraryManager.removeTrack(playlistId, index)
            } else {
                playlistRepository.removeTrack(playlistId, index)
            }
            _uiState.update { current ->
                val removed = before != null && updated != null && updated.tracks.size < before.tracks.size
                current.copy(
                    detailPlaylist = if (current.detailPlaylist?.id == playlistId) updated ?: before else current.detailPlaylist,
                    toastMessage = if (removed || playlistId >= 0L) "Song removed from playlist" else "Couldn't remove song",
                )
            }
            if (playlistId >= 0L) {
                load()
                localMusicLibrary.cleanupOrphansAsync()
            }
        }
    }

    /**
     * Permanent drag-reorder for local playlists. Updates the open detail
     * immediately (so the row stays under the finger) then persists the new
     * order to Room. YouTube-only playlists have no remote move API, so they
     * stay locked.
     */
    fun moveTrack(playlistId: Long, fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        if (playlistId < 0L) {
            _uiState.update { it.copy(toastMessage = "Reorder works for local playlists") }
            return
        }
        val current = _uiState.value.detailPlaylist?.takeIf { it.id == playlistId } ?: return
        if (fromIndex !in current.tracks.indices || toIndex !in current.tracks.indices) return
        val reordered = current.tracks.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }
        trackMoveVersions[playlistId] = (trackMoveVersions[playlistId] ?: 0L) + 1L
        pendingTrackMoves[playlistId] = (pendingTrackMoves[playlistId] ?: 0) + 1
        _uiState.update { state ->
            state.copy(
                detailPlaylist = current.copy(tracks = reordered),
                playlists = state.playlists.map { playlist ->
                    if (playlist.id == playlistId) playlist.copy(tracks = reordered) else playlist
                },
            )
        }
        viewModelScope.launch {
            withContext(NonCancellable) {
                var failed = false
                try {
                    val persisted = playlistRepository.moveTrack(playlistId, fromIndex, toIndex) ?: return@withContext
                    _uiState.update { state ->
                        state.copy(
                            // Earlier crossed-row writes must not roll back a newer drag position.
                            detailPlaylist = if (state.detailPlaylist?.id == playlistId && state.detailPlaylist.tracks == reordered) {
                                persisted
                            } else state.detailPlaylist,
                            playlists = state.playlists.map { playlist ->
                                if (playlist.id == playlistId && playlist.tracks == reordered) persisted else playlist
                            },
                        )
                    }
                } catch (error: Exception) {
                    currentCoroutineContext().ensureActive()
                    failed = true
                    _uiState.update { it.copy(toastMessage = "Couldn't save new order") }
                } finally {
                    val pending = (pendingTrackMoves[playlistId] ?: 1) - 1
                    if (pending == 0) pendingTrackMoves.remove(playlistId) else pendingTrackMoves[playlistId] = pending
                    if (failed && pending == 0) loadDetail(playlistId)
                }
            }
        }
    }

    fun requestDelete(id: Long) = _uiState.update { it.copy(deleteConfirmForPlaylistId = id) }
    fun dismissDeleteConfirm() = _uiState.update { it.copy(deleteConfirmForPlaylistId = null) }

    fun confirmDelete() {
        val id = _uiState.value.deleteConfirmForPlaylistId ?: return
        viewModelScope.launch {
            val deleted = withContext(NonCancellable) { deletePlaylist(id) }
            if (id >= 0L) localMusicLibrary.cleanupOrphansAsync()

            if (deleted) {
                _uiState.update { state ->
                    state.copy(
                        deleteConfirmForPlaylistId = null,
                        playlists = state.playlists.filterNot { it.id == id },
                        detailPlaylist = state.detailPlaylist?.takeUnless { it.id == id },
                        toastMessage = "Playlist deleted",
                    )
                }
                if (id >= 0L) load()
            } else {
                _uiState.update {
                    it.copy(
                        deleteConfirmForPlaylistId = null,
                        toastMessage = "Couldn't delete playlist. Try again.",
                    )
                }
            }
        }
    }

    /**
     * Local playlists are deleted from Room (their YouTube mirror follows via
     * the sync's orphan sweep); connected-account playlists (negative ids) via
     * the library manager. Returns whether it is gone.
     *
     * Callers run this under NonCancellable: the detail screen calls
     * confirmDelete() and pops itself at once, clearing this ViewModel, while
     * the delete still waits on the repository's startup sync and the network.
     */
    private suspend fun deletePlaylist(id: Long): Boolean = try {
        if (id < 0L) ytMusicLibraryManager.deleteLibraryPlaylist(id) else playlistRepository.delete(id).let { true }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        android.util.Log.e("PlaylistViewModel", "Couldn't delete playlist $id", error)
        false
    }

    fun deleteMultiple(ids: Set<Long>) {
        viewModelScope.launch {
            val deletedIds = withContext(NonCancellable) { ids.filterTo(mutableSetOf()) { deletePlaylist(it) } }
            val failed = ids.size - deletedIds.size
            localMusicLibrary.cleanupOrphansAsync()
            _uiState.update { state ->
                state.copy(
                    playlists = state.playlists.filterNot { it.id in deletedIds },
                    detailPlaylist = state.detailPlaylist?.takeUnless { it.id in deletedIds },
                    toastMessage = when {
                        failed > 0 -> "Couldn't delete $failed playlist${if (failed == 1) "" else "s"}. Try again."
                        deletedIds.isNotEmpty() -> "Deleted ${deletedIds.size} playlist${if (deletedIds.size == 1) "" else "s"}"
                        else -> state.toastMessage
                    },
                )
            }
            load()
        }
    }

    fun openExportSheet(id: Long) = _uiState.update { it.copy(exportSheetForPlaylistId = id) }
    fun dismissExportSheet() = _uiState.update { it.copy(exportSheetForPlaylistId = null) }

    fun exportSave(id: Long, format: ExportFormat) {
        val playlist = _uiState.value.playlists.firstOrNull { it.id == id } ?: return
        val filename = exportFilename(playlist, format)
        val content = exportContent(playlist, format)
        fileExportHelper.saveToDocuments(filename, content)
        _uiState.update { it.copy(exportSheetForPlaylistId = null, toastMessage = "Saved $filename") }
    }

    fun exportShare(id: Long, format: ExportFormat) {
        val playlist = _uiState.value.playlists.firstOrNull { it.id == id } ?: return
        val filename = exportFilename(playlist, format)
        val content = exportContent(playlist, format)
        val mime = if (format == ExportFormat.CSV) "text/csv" else "audio/x-mpegurl"
        fileExportHelper.shareFile(filename, content, mime)
        _uiState.update { it.copy(exportSheetForPlaylistId = null) }
    }

    private fun exportFilename(playlist: SavedPlaylist, format: ExportFormat): String {
        val safeTitle = fileExportHelper.sanitizeFilename(playlist.title)
        return when (format) {
            ExportFormat.CSV -> "$safeTitle.csv"
            ExportFormat.M3U -> "$safeTitle(${PlaylistExportFormat.templateLabelFor(playlist.mode)}).m3u"
        }
    }

    private fun exportContent(playlist: SavedPlaylist, format: ExportFormat): String = when (format) {
        ExportFormat.CSV -> PlaylistExportFormat.toCsv(playlist.tracks)
        ExportFormat.M3U -> PlaylistExportFormat.toM3u(playlist.title, playlist.tracks)
    }

    fun dismissToast() = _uiState.update { it.copy(toastMessage = null) }

    /** Queues a download for every playlist track that is not already on
     *  disk in Music/Pulse. Already-downloaded (or already-queued)
     *  tracks are skipped so tapping this twice never duplicates files. */
    fun downloadPlaylist(playlistId: Long) {
        viewModelScope.launch {
            var playlist = _uiState.value.playlists.firstOrNull { it.id == playlistId }
                ?: _uiState.value.detailPlaylist?.takeIf { it.id == playlistId }
                ?: runCatching { playlistRepository.getById(playlistId) }.getOrNull()
            if (playlist == null && playlistId < 0L) {
                playlist = runCatching { ytMusicLibraryManager.loadDetail(playlistId) }.getOrNull()
            }
            if (playlist == null) {
                _uiState.update { it.copy(toastMessage = "Playlist could not be loaded") }
                return@launch
            }
            var tracks = playlist.tracks
            if (tracks.isEmpty() && playlist.isYouTubeOnly) {
                val refreshed = runCatching { ytMusicLibraryManager.loadDetail(playlistId) }.getOrNull()
                if (refreshed != null && refreshed.tracks.isNotEmpty()) {
                    tracks = refreshed.tracks
                    _uiState.update { current ->
                        current.copy(
                            detailPlaylist = if (current.detailPlaylist?.id == playlistId) refreshed else current.detailPlaylist,
                            playlists = current.playlists.map { existing ->
                                if (existing.id == refreshed.id) refreshed else existing
                            },
                        )
                    }
                }
            }
            if (tracks.isEmpty()) {
                _uiState.update { it.copy(toastMessage = "No songs to download in this playlist") }
                return@launch
            }
            var queued = 0
            var skipped = 0
            for (track in tracks) {
                // Imported files are already on the device.
                if (track.name.isBlank() || com.pulse.music.data.generate.isLocalAudioPath(track.url)) {
                    skipped++
                    continue
                }
                if (trackDownloadManager.isDownloading(track.name, track.artist)) {
                    skipped++
                    continue
                }
                val alreadyDownloaded = runCatching {
                    trackDownloadManager.isTrackDownloaded(track.name, track.artist)
                }.getOrDefault(false)
                if (alreadyDownloaded) {
                    skipped++
                    continue
                }
                trackDownloadManager.downloadTrack(track.name, track.artist, track.album, track.artworkUrl)
                queued++
            }
            _uiState.update {
                it.copy(
                    toastMessage = when {
                        queued > 0 && skipped > 0 -> "Downloading $queued songs ($skipped already saved)"
                        queued > 0 -> if (queued == 1) "Downloading 1 song" else "Downloading $queued songs"
                        else -> "All songs already downloaded"
                    },
                )
            }
            if (queued > 0) {
                routeNavigator.navigateTo(com.pulse.music.ui.navigation.Screen.Downloads.route)
            }
        }
    }

    fun cancelPlaylistDownloads(playlistId: Long) {
        viewModelScope.launch {
            val playlist = _uiState.value.playlists.firstOrNull { it.id == playlistId }
                ?: _uiState.value.detailPlaylist?.takeIf { it.id == playlistId }
                ?: runCatching { playlistRepository.getById(playlistId) }.getOrNull()
            val tracks = playlist?.tracks.orEmpty()
            var cancelled = 0
            for (track in tracks) {
                if (trackDownloadManager.isDownloading(track.name, track.artist)) {
                    trackDownloadManager.cancelDownload(track.name, track.artist)
                    cancelled++
                }
            }
            _uiState.update {
                it.copy(
                    toastMessage = if (cancelled > 0) "Cancelled $cancelled downloads" else "No active downloads in playlist",
                )
            }
        }
    }

    /** Port of §4.2's "Generate Fresh" — re-runs the same mode with the
     *  same inputs and saves a brand-new playlist inspired from the original. */
    fun regenerate(id: Long, onRegenerated: ((Long) -> Unit)? = null) {
        if (_uiState.value.regeneratingId != null) return
        _uiState.update {
            it.copy(regeneratingId = id, toastMessage = "Regenerating inspired mix\u2026")
        }
        viewModelScope.launch {
            val playlist = _uiState.value.playlists.firstOrNull { it.id == id }
                ?: _uiState.value.detailPlaylist?.takeIf { it.id == id }
                ?: try { playlistRepository.getById(id) } catch (_: Exception) { null }
            if (playlist == null) {
                _uiState.update {
                    it.copy(regeneratingId = null, toastMessage = "Playlist could not be loaded")
                }
                return@launch
            }

            try {
                val targetCount = (30..35).random()
                val candidateCount = (targetCount + 15).coerceAtMost(50)
                val candidates = if (playlist.tracks.isNotEmpty()) {
                    // fetchTasteMixForPlaylist already dedupes, filters and
                    // caps artists itself (relaxing the cap to protect the
                    // 20+ floor) — re-prechecking here would re-shrink the
                    // result, so the mix is taken as-is.
                    generateRepository.fetchTasteMixForPlaylist(playlist.tracks, candidateCount)
                } else {
                    val raw = when (playlist.mode) {
                        "top", "library" -> generateRepository.fetchTopTracks(candidateCount, "overall")
                        "recent" -> generateRepository.fetchRecentTracks(candidateCount)
                        "recommendations" -> generateRepository.fetchRecommendations(targetCount)
                        else -> generateRepository.fetchMix(candidateCount)
                    }
                    generateRepository.precheck(raw).ifEmpty {
                        generateRepository.deduplicate(raw)
                    }
                }
                val finalTracks = generateRepository.preferPlaylistFreshness(
                    tracks = candidates,
                    limit = targetCount,
                    savedKeys = generateRepository.savedPlaylistTrackKeys(),
                )

                if (finalTracks.isEmpty()) {
                    throw IllegalStateException("No tracks found to mix for this playlist.")
                }

                val existingTitles = playlistRepository.titles().toSet()
                val baseTitle = if (playlist.title.endsWith(" Mix", ignoreCase = true) || playlist.title.contains("Inspired", ignoreCase = true)) {
                    playlist.title
                } else {
                    "${playlist.title} Mix"
                }
                var title = baseTitle
                var counter = 2
                while (title in existingTitles) {
                    title = "$baseTitle $counter"
                    counter++
                }

                val subtitle = "Inspired by ${playlist.title}"
                val saved = playlistRepository.save(title, subtitle, playlist.mode, finalTracks)
                _uiState.update { it.copy(toastMessage = "Created \"$title\" (${finalTracks.size} tracks)") }
                load(justGeneratedId = saved.id)
                onRegenerated?.invoke(saved.id)
            } catch (error: CancellationException) {
                throw error
            } catch (e: Exception) {
                _uiState.update { it.copy(toastMessage = e.message ?: "Couldn't regenerate playlist") }
            } finally {
                _uiState.update { current ->
                    if (current.regeneratingId == id) current.copy(regeneratingId = null) else current
                }
            }
        }
    }

    fun deleteScrobble(trackName: String, artistName: String) {
        viewModelScope.launch {
            when (val result = authRepository.deleteScrobble(trackName, artistName, timestampMillis = null)) {
                is AuthRepository.DeleteScrobbleResult.Success -> {
                    _uiState.update { it.copy(toastMessage = "Scrobble deleted") }
                }
                is AuthRepository.DeleteScrobbleResult.AuthorizationRequired -> {
                    _uiState.update { it.copy(deleteScrobbleAuthRequired = true) }
                }
                is AuthRepository.DeleteScrobbleResult.NoTimestamp -> {
                    _uiState.update { it.copy(toastMessage = "Cannot delete \u2014 scrobble has no timestamp") }
                }
                is AuthRepository.DeleteScrobbleResult.Failed -> {
                    _uiState.update { it.copy(toastMessage = result.message) }
                }
            }
        }
    }

    fun dismissDeleteScrobbleAuthRequired() = _uiState.update { it.copy(deleteScrobbleAuthRequired = false) }

    fun refreshArtwork(name: String, artist: String) {
        viewModelScope.launch {
            artworkRepository.forceRefresh(name, artist)
            load()
        }
    }
}
