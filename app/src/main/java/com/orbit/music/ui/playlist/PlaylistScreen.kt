package com.orbit.music.ui.playlist

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.orbit.music.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.music.data.generate.GeneratedTrack
import com.orbit.music.data.playlist.SavedPlaylist
import com.orbit.music.data.playlist.LOCAL_SONGS_MODE
import com.orbit.music.playback.toPlayableTrack
import com.orbit.music.ui.common.ArtworkImage
import com.orbit.music.ui.common.ExpressiveHeader
import com.orbit.music.ui.common.PlaylistCover
import com.orbit.music.ui.common.TopCurvedSectionClipShape
import com.orbit.music.ui.common.TrackContextMenuSheet
import com.orbit.music.ui.common.TrackMenuCapabilities
import com.orbit.music.ui.common.TrackMenuTarget
import com.orbit.music.ui.common.adaptiveContentWidth
import com.orbit.music.ui.shell.BottomPanelDefaults
import com.orbit.music.ui.theme.ExpressivePillShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Faithful port of playlist.js's saved-playlists screen (§4): card list
 * backed by Room via PlaylistViewModel, expand/collapse with lazy track
 * rendering, the "just generated" regenerate bar, export bottom sheet
 * (CSV/M3U), Generate Similar, and delete — plus the shared track context
 * menu (§1.7) with Copy + Delete Scrobble enabled (this screen's full
 * capability set, matching the original's playlist.js menu exactly).
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistScreen(
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenFeedPlaylist: (String) -> Unit = {},
    onOpenGenerator: () -> Unit = {},
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val musicPlayer = com.orbit.music.ui.player.LocalMusicPlayer.current
    val playbackState by musicPlayer.listPlaybackState.collectAsStateWithLifecycle()
    val addToPlaylist = com.orbit.music.ui.player.LocalAddToPlaylist.current
    var searchQuery by remember { mutableStateOf("") }
    var coverEditorPlaylistId by remember { mutableStateOf<Long?>(null) }
    var coverPickerPlaylistId by remember { mutableStateOf<Long?>(null) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val playlistId = coverPickerPlaylistId
        if (uri != null && playlistId != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.setCustomCover(playlistId, uri.toString())
        }
        coverPickerPlaylistId = null
    }

    // Re-reads from Room whenever this tab regains visibility — this is how
    // a playlist just saved by Generate shows up here without polling.
    LifecycleResumeEffect(Unit) {
        viewModel.load()
        onPauseOrDispose { }
    }

    var menuTarget by remember { mutableStateOf<Pair<Long, GeneratedTrack>?>(null) }
    var selectedPlaylists by remember { mutableStateOf(setOf<Long>()) }
    var showMultipleDeleteConfirm by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .adaptiveContentWidth(maxWidth = 860.dp)
                .align(Alignment.TopCenter),
        ) {
            var sortMenuExpanded by remember { mutableStateOf(false) }
            ExpressiveHeader(
                title = if (selectedPlaylists.isNotEmpty()) stringResource(R.string.pl_selected_count, selectedPlaylists.size) else stringResource(R.string.pl_title),
                subtitle = if (selectedPlaylists.isNotEmpty()) {
                    stringResource(R.string.pl_select_more_hint)
                } else {
                    val entries = state.visibleLibraryEntries()
                    val localSongsCount = if (state.libraryFilter == LibraryFilter.ALL) {
                        state.playlists.count { it.mode == LOCAL_SONGS_MODE }
                    } else 0
                    // A playlist whose remote count is still unknown adds 0 rather than hiding the whole total.
                    val totalTracks = entries.sumOf { it.trackCount ?: 0 } +
                        state.playlists.filter { it.mode == LOCAL_SONGS_MODE }
                            .sumOf { it.remoteTrackCount ?: it.tracks.size }
                    stringResource(R.string.pl_count_tracks, entries.size + localSongsCount, totalTracks)
                },
                actions = {
                    if (selectedPlaylists.isNotEmpty()) {
                        IconButton(
                            onClick = { showMultipleDeleteConfirm = true },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.pl_delete_selected_cd), tint = MaterialTheme.colorScheme.error)
                        }
                        IconButton(
                            onClick = { selectedPlaylists = setOf() },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.pl_clear_selection_cd))
                        }
                    } else {
                        IconButton(
                            onClick = viewModel::openCreateDialog,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.pl_create_cd))
                        }
                        Box {
                            Surface(
                                onClick = { sortMenuExpanded = true },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                tonalElevation = 1.dp,
                                modifier = Modifier.heightIn(min = 34.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Sort,
                                        contentDescription = stringResource(R.string.pl_sort_cd),
                                        modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        stringResource(R.string.pl_sort_label),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                shape = RoundedCornerShape(22.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                tonalElevation = 4.dp,
                                shadowElevation = 10.dp,
                                modifier = Modifier.padding(vertical = 4.dp),
                            ) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.pl_sort_newest)) }, onClick = { viewModel.setSortMode(PlaylistSortMode.DATE_DESC); sortMenuExpanded = false })
                                DropdownMenuItem(text = { Text(stringResource(R.string.pl_sort_oldest)) }, onClick = { viewModel.setSortMode(PlaylistSortMode.DATE_ASC); sortMenuExpanded = false })
                                DropdownMenuItem(text = { Text(stringResource(R.string.pl_sort_name)) }, onClick = { viewModel.setSortMode(PlaylistSortMode.NAME); sortMenuExpanded = false })
                                DropdownMenuItem(text = { Text(stringResource(R.string.pl_sort_track_count)) }, onClick = { viewModel.setSortMode(PlaylistSortMode.TRACK_COUNT); sortMenuExpanded = false })
                            }
                        }
                    }
                },
            )

            // Search Bar + Generator button matching Downloads tab design
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            "Search playlists...",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = "Search", modifier = Modifier.size(20.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                )

                FilledTonalButton(
                    onClick = onOpenGenerator,
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.height(52.dp),
                ) {
                    Icon(
                        Icons.Filled.AutoAwesome,
                        contentDescription = "Generator",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Generator",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Provider chips are always visible: "Все" keeps the old mixed
            // library, the rest narrow it to one connected service.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LibraryFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.libraryFilter == filter,
                        onClick = { viewModel.setLibraryFilter(filter) },
                        label = { Text(filter.label, style = MaterialTheme.typography.labelLarge) },
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            }

            val providerFailures = remember(state.providerStates) {
                state.providerStates.filter { (provider, status) ->
                    provider != LibraryProvider.LOCAL && status.error != null
                }
            }
            if (providerFailures.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    providerFailures.forEach { (_, status) ->
                        AssistChip(
                            onClick = { viewModel.load() },
                            label = {
                                Text(
                                    status.error.orEmpty(),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                            },
                        )
                    }
                }
            }

            val localSongsPlaylist = remember(state.playlists, searchQuery, state.libraryFilter) {
                if (state.libraryFilter == LibraryFilter.ALL) {
                    state.playlists.firstOrNull {
                        it.mode == LOCAL_SONGS_MODE && it.matchesPlaylistSearch(searchQuery)
                    }
                } else null
            }

            val filteredEntries = remember(
                state.playlists,
                state.spotifyPlaylists,
                state.soundCloudPlaylists,
                state.libraryFilter,
                searchQuery,
            ) {
                state.visibleLibraryEntries().filter { entry ->
                    searchQuery.isBlank() ||
                        entry.title.contains(searchQuery, ignoreCase = true) ||
                        entry.subtitle?.contains(searchQuery, ignoreCase = true) == true ||
                        entry.savedPlaylist?.tracks?.any { track ->
                            track.name.contains(searchQuery, ignoreCase = true) ||
                                track.artist.contains(searchQuery, ignoreCase = true)
                        } == true ||
                        entry.soundCloudPlaylist?.tracks?.any { track ->
                            track.title.contains(searchQuery, ignoreCase = true) ||
                                track.artist.contains(searchQuery, ignoreCase = true)
                        } == true
                }
            }

            val downloadedCount by viewModel.downloadedCount.collectAsStateWithLifecycle()
            // Downloads lives here now (it left the Home/Stats headers): always
            // shown, except while a search for something else is typed.
            // SoundCloud sign-in stays reachable even when YouTube Music or
            // Spotify is already connected: losing the button made SoundCloud
            // playback look impossible after connecting another provider.
            val showConnectCard = searchQuery.isBlank() &&
                state.providerStates[LibraryProvider.SOUNDCLOUD]?.connected != true
            val hasConnectedProvider = state.hasConnectedExternalProvider()
            val showDownloadsCard = state.libraryFilter == LibraryFilter.ALL &&
                (searchQuery.isBlank() || "downloads".contains(searchQuery.trim(), ignoreCase = true))

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            ) {
                when {
                    state.isLoading && state.playlists.isEmpty() && !state.isGenerating -> LoadingState()
                    localSongsPlaylist == null && filteredEntries.isEmpty() && !state.isGenerating &&
                        !showConnectCard && (downloadedCount == 0 || !showDownloadsCard) -> EmptyState()
                    else -> LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = BottomPanelDefaults.contentBottomPadding()),
                        verticalArrangement = Arrangement.spacedBy(com.orbit.music.ui.common.GroupGap),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(TopCurvedSectionClipShape(horizontalInset = 16.dp, cornerRadius = 28.dp)),
                    ) {
                        if (showConnectCard) {
                            item(key = "connect_services", contentType = "connect_services") {
                                ConnectServicesCard(
                                    onYouTube = viewModel::openYouTubeLogin,
                                    onSoundCloud = viewModel::openSoundCloudLogin,
                                    onSpotify = viewModel::openSpotifyLogin,
                                    hasConnectedProvider = hasConnectedProvider,
                                )
                            }
                        }

                        if (localSongsPlaylist != null) {
                            val hasPlaylistsBelow = showConnectCard || showDownloadsCard ||
                                state.isGenerating || state.justSavedBannerVisible || filteredEntries.isNotEmpty()
                            item(key = "local_songs_hero", contentType = "local_songs_hero") {
                                Box(
                                    modifier = Modifier
                                        .animateItem()
                                        .then(if (hasPlaylistsBelow) Modifier.padding(bottom = 13.dp) else Modifier),
                                ) {
                                    LocalSongsHeroCard(
                                        playlist = localSongsPlaylist,
                                        isPlaying = playbackState.isPlaying,
                                        playbackSource = playbackState.sourceLabel,
                                        onClick = { onOpenPlaylist(localSongsPlaylist.id) },
                                        onEditCover = { coverEditorPlaylistId = localSongsPlaylist.id },
                                        onPlay = {
                                            musicPlayer.playQueue(
                                                localSongsPlaylist.tracks.map(GeneratedTrack::toPlayableTrack),
                                                startIndex = 0,
                                                sourceLabel = localSongsPlaylist.title,
                                                enableRadioContinuation = false,
                                            )
                                        },
                                    )
                                    SourceBadge(
                                        provider = LibraryProvider.LOCAL,
                                        modifier = Modifier.align(Alignment.TopStart).padding(top = 8.dp, start = 8.dp),
                                    )
                                }
                            }
                        }

                        if (showDownloadsCard) {
                            val hasPlaylistsBelow = showConnectCard || state.isGenerating ||
                                state.justSavedBannerVisible || filteredEntries.isNotEmpty()
                            item(key = "downloads_hero", contentType = "downloads_hero") {
                                Box(
                                    modifier = Modifier
                                        .animateItem()
                                        .then(if (hasPlaylistsBelow) Modifier.padding(bottom = 13.dp) else Modifier),
                                ) {
                                    DownloadsHeroCard(
                                        downloadedCount = downloadedCount,
                                        onClick = viewModel::openDownloads,
                                    )
                                }
                            }
                        }

                        if (state.isGenerating) {
                            item(key = "generationProgress", contentType = "generationProgress") {
                                com.orbit.music.ui.common.GenerationProgressCard(message = state.generatingMessage)
                            }
                        }

                        if (state.justSavedBannerVisible) {
                            item(key = "banner") {
                                LaunchedEffect(state.justSavedBannerVisible) {
                                    kotlinx.coroutines.delay(3000)
                                    viewModel.dismissJustSavedBanner()
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        "Playlist saved!",
                                        modifier = Modifier.padding(14.dp),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }

                        itemsIndexed(
                            items = filteredEntries,
                            key = { _, entry -> entry.key },
                        ) { index, entry ->
                            val position = com.orbit.music.ui.common.groupPositionFor(index, filteredEntries.size)
                            Box(Modifier.animateItem().fillMaxWidth()) {
                                val saved = entry.savedPlaylist
                                val spotify = entry.spotifyPlaylist
                                val soundCloud = entry.soundCloudPlaylist
                                when {
                                    saved != null -> PlaylistCard(
                                        playlist = saved,
                                        isNewest = saved.id == state.newestId,
                                        position = position,
                                        isRegenerating = state.regeneratingId == saved.id,
                                        currentTrack = playbackState.current,
                                        isPlaying = playbackState.isPlaying,
                                        playbackSource = playbackState.sourceLabel,
                                        onClick = {
                                            if (selectedPlaylists.isNotEmpty()) {
                                                selectedPlaylists = if (selectedPlaylists.contains(saved.id)) {
                                                    selectedPlaylists - saved.id
                                                } else selectedPlaylists + saved.id
                                            } else {
                                                onOpenPlaylist(saved.id)
                                            }
                                        },
                                        onExport = { viewModel.openExportSheet(saved.id) },
                                        onRename = { viewModel.requestRename(saved.id) },
                                        onEditCover = { coverEditorPlaylistId = saved.id },
                                        onTogglePin = { viewModel.togglePinned(saved.id) },
                                        onDownload = { viewModel.downloadPlaylist(saved.id) },
                                        onRegenerate = {
                                            viewModel.regenerate(saved.id) { newId -> onOpenPlaylist(newId) }
                                        },
                                        onDelete = { viewModel.requestDelete(saved.id) },
                                        onMakeLocal = { viewModel.makeLocal(saved.id) },
                                        onPlay = {
                                            musicPlayer.playQueue(
                                                saved.tracks.map(GeneratedTrack::toPlayableTrack),
                                                startIndex = 0,
                                                sourceLabel = saved.title,
                                            )
                                        },
                                        isSelected = selectedPlaylists.contains(saved.id),
                                        onLongClick = {
                                            selectedPlaylists = if (selectedPlaylists.contains(saved.id)) {
                                                selectedPlaylists - saved.id
                                            } else selectedPlaylists + saved.id
                                        },
                                    )
                                    spotify != null -> SpotifyPlaylistCard(
                                        playlist = spotify,
                                        position = position,
                                        onClick = {
                                            val routeId = if (entry.sourceId == "liked") {
                                                "sp_liked"
                                            } else "sp_${entry.sourceId}"
                                            onOpenFeedPlaylist(routeId)
                                        },
                                    )
                                    soundCloud != null -> SoundCloudPlaylistCard(
                                        playlist = soundCloud,
                                        position = position,
                                        onClick = { viewModel.openSoundCloudPlaylist(entry.sourceId) },
                                        onPlay = {
                                            musicPlayer.playQueue(
                                                soundCloud.tracks.map { it.toGeneratedTrack().toPlayableTrack() },
                                                startIndex = 0,
                                                sourceLabel = soundCloud.title,
                                                enableRadioContinuation = false,
                                            )
                                        },
                                    )
                                }
                                SourceBadge(
                                    provider = entry.provider,
                                    modifier = Modifier.align(Alignment.TopStart).padding(top = 8.dp, start = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showMultipleDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showMultipleDeleteConfirm = false },
                title = { Text(stringResource(R.string.pl_delete_multi_title)) },
                text = { Text(stringResource(R.string.pl_delete_multi_text, selectedPlaylists.size)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.deleteMultiple(selectedPlaylists)
                            selectedPlaylists = setOf()
                            showMultipleDeleteConfirm = false
                        }
                    ) {
                        Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showMultipleDeleteConfirm = false }) { Text(stringResource(R.string.common_cancel)) }
                },
            )
        }

        state.toastMessage?.let { msg ->
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(3000)
                viewModel.dismissToast()
            }
            Surface(
                shape = ExpressivePillShape,
                color = MaterialTheme.colorScheme.inverseSurface,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = BottomPanelDefaults.contentBottomPadding() + 12.dp),
            ) {
                Text(msg, color = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
    }

    // ── Export bottom sheet (§4.6) ──
    state.exportSheetForPlaylistId?.let { id ->
        ExportBottomSheet(
            onDismiss = viewModel::dismissExportSheet,
            onSaveCsv = { viewModel.exportSave(id, ExportFormat.CSV) },
            onSaveM3u = { viewModel.exportSave(id, ExportFormat.M3U) },
            onShareCsv = { viewModel.exportShare(id, ExportFormat.CSV) },
            onShareM3u = { viewModel.exportShare(id, ExportFormat.M3U) },
        )
    }

    // ── Delete confirm dialog ──
    if (state.deleteConfirmForPlaylistId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteConfirm,
            title = { Text(stringResource(R.string.pl_delete_single_title)) },
            text = { Text(stringResource(R.string.pl_delete_undone)) },
            confirmButton = { TextButton(onClick = viewModel::confirmDelete) { Text(stringResource(R.string.common_delete)) } },
            dismissButton = { TextButton(onClick = viewModel::dismissDeleteConfirm) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    // ── Delete-scrobble authorization-required dialog ──
    if (state.createDialogVisible) {
        var title by remember(state.createDialogVisible) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = viewModel::dismissCreateDialog,
            title = { Text(stringResource(R.string.pl_create_title)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.pl_name_label)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.createCustomPlaylist(title) }, enabled = title.isNotBlank()) { Text(stringResource(R.string.common_create)) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissCreateDialog) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    state.renamePlaylistId?.let { playlistId ->
        val playlist = state.playlists.firstOrNull { it.id == playlistId }
        var title by remember(playlistId) { mutableStateOf(playlist?.title.orEmpty()) }
        AlertDialog(
            onDismissRequest = viewModel::dismissRename,
            title = { Text(stringResource(R.string.pl_rename_title)) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.pl_name_label)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.renamePlaylist(title) }, enabled = title.isNotBlank()) { Text(stringResource(R.string.common_rename)) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissRename) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    coverEditorPlaylistId?.let { playlistId ->
        state.playlists.firstOrNull { it.id == playlistId }?.let { playlist ->
            AlertDialog(
                onDismissRequest = { coverEditorPlaylistId = null },
                title = { Text(stringResource(R.string.pl_cover_title)) },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PlaylistCover(playlist = playlist, modifier = Modifier.size(132.dp), cornerRadius = 26.dp)
                        Spacer(Modifier.height(16.dp))
                        Text(
                            if (playlist.customCoverUri.isNullOrBlank()) {
                                stringResource(R.string.pl_cover_auto_desc)
                            } else {
                                stringResource(R.string.pl_cover_custom_desc)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            coverPickerPlaylistId = playlist.id
                            coverEditorPlaylistId = null
                            coverPicker.launch(arrayOf("image/*"))
                        },
                    ) {
                        Text(if (playlist.customCoverUri.isNullOrBlank()) stringResource(R.string.pl_choose_image) else stringResource(R.string.pl_change_image))
                    }
                },
                dismissButton = {
                    Row {
                        if (!playlist.customCoverUri.isNullOrBlank()) {
                            TextButton(
                                onClick = {
                                    viewModel.setCustomCover(playlist.id, null)
                                    coverEditorPlaylistId = null
                                },
                            ) { Text(stringResource(R.string.pl_use_automatic)) }
                        }
                        TextButton(onClick = { coverEditorPlaylistId = null }) { Text(stringResource(R.string.common_done)) }
                    }
                },
            )
        }
    }

    if (state.deleteScrobbleAuthRequired) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteScrobbleAuthRequired,
            title = { Text(stringResource(R.string.pl_scrobble_auth_title)) },
            text = { Text(stringResource(R.string.pl_scrobble_auth_text)) },
            confirmButton = { TextButton(onClick = viewModel::dismissDeleteScrobbleAuthRequired) { Text(stringResource(R.string.pl_scrobble_auth_ok)) } },
        )
    }

    // ── Shared track context menu (§1.7) ──
    menuTarget?.let { (playlistId, track) ->
        TrackContextMenuSheet(
            target = TrackMenuTarget.Track(track.name, track.artist, track.url),
            capabilities = TrackMenuCapabilities(showCopyActions = true, showDeleteScrobble = true),
            playbackSourceLabel = state.playlists.firstOrNull { it.id == playlistId }?.title ?: "Playlists",
            onDismiss = { menuTarget = null },
            onDeleteScrobble = { name, artist -> viewModel.deleteScrobble(name, artist) },
            onRefreshArtwork = { viewModel.refreshArtwork(track.name, track.artist) },
        )
    }
}

@Composable
private fun SourceBadge(provider: LibraryProvider, modifier: Modifier = Modifier) {
    val label = when (provider) {
        LibraryProvider.LOCAL -> "LOCAL"
        LibraryProvider.YOUTUBE_MUSIC -> "YT"
        LibraryProvider.SOUNDCLOUD -> "SC"
        LibraryProvider.SPOTIFY -> "SP"
    }
    Surface(
        shape = ExpressivePillShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        modifier = modifier,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ConnectServicesCard(
    onYouTube: () -> Unit,
    onSoundCloud: () -> Unit,
    onSpotify: () -> Unit,
    hasConnectedProvider: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                if (hasConnectedProvider) {
                    "Connect another music service"
                } else {
                    "Connect your music services"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (hasConnectedProvider) {
                    "Link SoundCloud to play its tracks from search even without a YouTube Music account."
                } else {
                    "No streaming service is connected. Your local playlists stay available."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onYouTube) { Text("YouTube Music") }
                FilledTonalButton(onClick = onSoundCloud) { Text("SoundCloud") }
                FilledTonalButton(onClick = onSpotify) { Text("Spotify") }
            }
        }
    }
}

private fun SavedPlaylist.matchesPlaylistSearch(query: String): Boolean =
    query.isBlank() ||
        title.contains(query, ignoreCase = true) ||
        tracks.any { t ->
            t.name.contains(query, ignoreCase = true) ||
                t.artist.contains(query, ignoreCase = true)
        }
