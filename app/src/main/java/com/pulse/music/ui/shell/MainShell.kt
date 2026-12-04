package com.pulse.music.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pulse.music.ui.settings.SettingsScreen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulse.music.ui.common.AmbientAnimationsGate
import com.pulse.music.ui.common.ExpressiveMotion
import com.pulse.music.ui.common.PredictiveBackScreen
import com.pulse.music.ui.feed.FeedScreen
import com.pulse.music.ui.home.HomeScreen
import com.pulse.music.ui.player.LocalChromeCollapse
import com.pulse.music.ui.player.LocalMiniPlayerScrollClearance
import com.pulse.music.ui.playlist.PlaylistScreen
import com.pulse.music.ui.vibe.VibeScreen
import com.pulse.music.ui.theme.Fluent
import com.pulse.music.ui.theme.LocalLiquidGlass
import com.pulse.music.ui.theme.LocalNavBarStyle
import com.pulse.music.ui.theme.rememberLayerBackdrop
import com.pulse.music.ui.theme.isNavGlassEnabled
import com.pulse.music.ui.theme.isRefractiveNavEnabled
import com.pulse.music.ui.theme.panelGlassSource
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.rememberLiquidState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainShellViewModel @Inject constructor(
    val ytAuthManager: com.pulse.music.data.ytmusic.YtMusicAuthManager,
    val settingsPreferences: com.pulse.music.data.local.SettingsPreferences,
) : ViewModel() {
    val ytConnection = ytAuthManager.connection
    val settings = settingsPreferences.settings

    fun setSuppressYouTubeLoginPrompt(suppress: Boolean) {
        viewModelScope.launch {
            settingsPreferences.setSuppressYouTubeLoginPrompt(suppress)
        }
    }
}

/** Destinations reopened from the in-shell Settings tab. Keeping them in one
 *  object avoids growing MainShell's parameter list with one lambda per link. */
data class MainShellSettingsActions(
    val onLoggedOut: () -> Unit,
    val onOpenPulseAccount: () -> Unit,
    val onOpenDownloads: () -> Unit,
    val onOpenStorage: () -> Unit,
    val onOpenModules: () -> Unit,
    val onOpenHomeSections: () -> Unit,
    val onOpenExcludedSongs: () -> Unit,
    val onOpenYouTubeImport: () -> Unit,
    val onOpenYouTubeLogin: () -> Unit,
    val onOpenSoundCloudLogin: () -> Unit,
    val onOpenExternalImport: () -> Unit,
    val onOpenJam: () -> Unit,
)

/** Shared with any screen hosted inside [MainShell] so their scrolling
 *  lists know how much bottom content padding to reserve — the bottom panel
 *  overlays content (it's not a Scaffold bottomBar reserving space), so
 *  each screen leaves this much room for its last item to clear it. */
object BottomPanelDefaults {
    @Composable
    fun contentBottomPadding(): Dp {
        val hideNav = com.pulse.music.ui.theme.LocalHideNavTabs.current
        val inset = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
        // With the bar visible the pane already reserves the gesture inset; with it
        // hidden the edge-to-edge mini player pads the inset itself.
        return if (hideNav) {
            16.dp + LocalMiniPlayerScrollClearance.current + inset
        } else {
            Fluent.navPaneHeight(true) + LocalMiniPlayerScrollClearance.current
        }
    }
}

@Composable
fun MainShell(
    onOpenSearch: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenGenres: () -> Unit,
    onOpenFriends: () -> Unit,
    onOpenFriendProfile: (username: String, displayName: String?, avatarUrl: String?) -> Unit = { _, _, _ -> },
    onOpenFeedPlaylist: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit = {},
    onOpenGenerator: () -> Unit = {},
    onOpenNewReleases: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenPodcasts: () -> Unit = {},
    onOpenPodcastShow: (String) -> Unit = {},
    onOpenYouTubeLogin: () -> Unit = {},
    onReturnToHome: () -> Boolean = { false },
    settingsActions: MainShellSettingsActions,
    mainShellViewModel: MainShellViewModel = hiltViewModel(),
) {
    val tabs = MainTab.entries
    val pagerState = rememberPagerState(pageCount = { tabs.size })
    val feedIndex = tabs.indexOf(MainTab.FEED)
    val settingsIndex = tabs.indexOf(MainTab.SETTINGS)
    val feedTapEvents = remember { kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Drive the dock selection from an explicit tab index instead of
    // pagerState.currentPage. currentPage flips mid-scroll (halfway through
    // animateScrollToPage), which re-triggers the pill width animation + the
    // generator FAB enter/exit while the pager is still moving — the two
    // competing size animations clip the dock (rectangular, limited) and let
    // the FAB draw over the pill. Updating immediately on tap and syncing from
    // settledPage on swipe keeps one clean transition.
    var selectedTabIndex by remember { mutableIntStateOf(pagerState.currentPage) }
    val openSettingsTab: () -> Unit = {
        selectedTabIndex = settingsIndex
        scope.launch { pagerState.animateScrollToPage(settingsIndex) }
    }
    LaunchedEffect(pagerState.settledPage, pagerState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress && selectedTabIndex != pagerState.settledPage) {
            selectedTabIndex = pagerState.settledPage
        }
    }
    val ytConnection by mainShellViewModel.ytConnection.collectAsStateWithLifecycle()
    val settings by mainShellViewModel.settings.collectAsStateWithLifecycle(initialValue = null)
    var promptDismissedThisSession by rememberSaveable { mutableStateOf(false) }

    val currentSettings = settings

    val shouldShowLoginPrompt = currentSettings != null &&
        !ytConnection.isConnected &&
        !currentSettings.suppressYouTubeLoginPrompt &&
        !promptDismissedThisSession

    if (shouldShowLoginPrompt) {
        var dontShowAgain by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = {
                if (dontShowAgain) mainShellViewModel.setSuppressYouTubeLoginPrompt(true)
                promptDismissedThisSession = true
            },
            shape = RoundedCornerShape(28.dp),
            containerColor = if (LocalLiquidGlass.current) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            title = {
                Text(
                    text = "Get better recommendations",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = "Log in to YouTube Music, or create a free account, to get personalized songs and queues.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { dontShowAgain = !dontShowAgain }
                            .padding(vertical = 4.dp),
                    ) {
                        Checkbox(
                            checked = dontShowAgain,
                            onCheckedChange = { dontShowAgain = it },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Don't show again",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (dontShowAgain) mainShellViewModel.setSuppressYouTubeLoginPrompt(true)
                        promptDismissedThisSession = true
                        onOpenYouTubeLogin()
                    },
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Text("Take me to YT Music login")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (dontShowAgain) mainShellViewModel.setSuppressYouTubeLoginPrompt(true)
                        promptDismissedThisSession = true
                    },
                ) {
                    Text("OK, thanks")
                }
            },
        )
    }

    val backgroundColor = MaterialTheme.colorScheme.background
    val hideNavTabs = com.pulse.music.ui.theme.LocalHideNavTabs.current
    // The whole pager is recorded once for the bottom panel's glass; the bar is
    // hosted by PlayerHost as a sibling, never below its own backdrop source.
    val navigationBackdrop = rememberLayerBackdrop {
        drawRect(backgroundColor)
        drawContent()
    }
    val navGlass = isNavGlassEnabled()
    // The refractive rail is the only renderer that samples the pager through
    // fletchmckee's own capture instead of the kyant backdrop. Hoisting its
    // state here keeps the source (pager) and the sibling bar on one capture,
    // and lets a live style switch tear both down together.
    val refractiveNav = isRefractiveNavEnabled()
    val navLiquidState = if (refractiveNav) rememberLiquidState() else null
    val chromeCollapse = LocalChromeCollapse.current
    // Each tab keeps its own scroll offset: a compact bar carried onto a tab
    // resting at its top would have nothing to scroll back up to expand it.
    LaunchedEffect(chromeCollapse, pagerState.settledPage) { chromeCollapse?.expand() }

    // Every tab must stay composed (a rebuild on a far jump re-created the
    // whole Feed), but they must not all compose on the launch frame: Settings
    // alone accounted for ~82% of the shell's first-composition time, and the
    // remaining tabs add their own ViewModels, collectors and trees. Start with
    // the visible tab plus its neighbour, then widen one page at a time and
    // only while the pager is at rest — spaced out, so a single frame never
    // carries several screens at once (that stalled the main thread for
    // seconds on a debug/JIT device).
    var composedRadius by remember { mutableIntStateOf(1) }
    val maxRadius = tabs.size - 1
    LaunchedEffect(pagerState.settledPage, pagerState.isScrollInProgress, maxRadius) {
        while (composedRadius < maxRadius) {
            if (pagerState.isScrollInProgress) return@LaunchedEffect
            delay(2_500)
            composedRadius += 1
        }
    }

    Box(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            // Keep every tab composed once warmed (see composedRadius above):
            // disposing a far tab and rebuilding the whole Feed (sections,
            // shelves, covers) on a jump janked visibly. Off-screen pages are
            // not drawn, so keeping them composed is cheap.
            beyondViewportPageCount = composedRadius,
            modifier = Modifier.fillMaxSize()
                .then(if (chromeCollapse != null) Modifier.nestedScroll(chromeCollapse.connection) else Modifier)
                // The refractive rail draws its lens from this capture; every
                // other style reads the kyant layer backdrop below.
                .then(if (navLiquidState != null) Modifier.liquefiable(navLiquidState) else Modifier)
                .background(backgroundColor)
                .panelGlassSource(if (navGlass && navLiquidState == null) navigationBackdrop else null),
        ) { page ->
            // derivedStateOf: reading currentPage directly recomposed every
            // page's whole tab each time it flipped halfway through a swipe.
            val isCurrent by remember(page) { derivedStateOf { page == pagerState.currentPage } }
            val pageShown by remember(page) {
                derivedStateOf { page == pagerState.currentPage || pagerState.isScrollInProgress }
            }
            AmbientAnimationsGate(visible = { pageShown }) {
                PredictiveBackScreen(
                    enabled = isCurrent && tabs[page] != MainTab.FEED,
                    onBack = { scope.launch { pagerState.animateScrollToPage(feedIndex) } },
                ) {
                    when (tabs[page]) {
                        MainTab.FEED -> FeedScreen(
                            onOpenSearch = onOpenSearch,
                            onOpenDiscover = onOpenDiscover,
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenFeedPlaylist = onOpenFeedPlaylist,
                            onOpenGenerator = onOpenGenerator,
                            onOpenFriends = onOpenFriends,
                            onOpenFriendProfile = onOpenFriendProfile,
                            onOpenNewReleases = onOpenNewReleases,
                            onOpenDownloads = onOpenDownloads,
                            onOpenPodcasts = onOpenPodcasts,
                            onOpenPodcastShow = onOpenPodcastShow,
                            onOpenYouTubeLogin = onOpenYouTubeLogin,
                            feedTapEvents = feedTapEvents,
                        )
                        MainTab.VIBE -> VibeScreen(
                            onOpenSearch = onOpenSearch,
                        )
                        MainTab.STATS -> HomeScreen(
                            onOpenSettings = openSettingsTab,
                            onOpenSearch = onOpenSearch,
                            onOpenDiscover = onOpenDiscover,
                            onOpenGenres = onOpenGenres,
                            onOpenFriends = onOpenFriends,
                            onOpenDownloads = onOpenDownloads,
                        )
                        MainTab.PLAYLISTS -> PlaylistScreen(
                            onOpenPlaylist = onOpenPlaylist,
                            onOpenFeedPlaylist = onOpenFeedPlaylist,
                            onOpenGenerator = onOpenGenerator,
                        )
                        MainTab.SETTINGS -> SettingsScreen(
                            onBack = { scope.launch { pagerState.animateScrollToPage(feedIndex) } },
                            onLoggedOut = settingsActions.onLoggedOut,
                            onOpenPulseAccount = settingsActions.onOpenPulseAccount,
                            onOpenDownloads = settingsActions.onOpenDownloads,
                            onOpenStorage = settingsActions.onOpenStorage,
                            onOpenModules = settingsActions.onOpenModules,
                            onOpenHomeSections = settingsActions.onOpenHomeSections,
                            onOpenExcludedSongs = settingsActions.onOpenExcludedSongs,
                            onOpenYouTubeImport = settingsActions.onOpenYouTubeImport,
                            onOpenYouTubeLogin = settingsActions.onOpenYouTubeLogin,
                            onOpenSoundCloudLogin = settingsActions.onOpenSoundCloudLogin,
                            onOpenExternalImport = settingsActions.onOpenExternalImport,
                            onOpenJam = settingsActions.onOpenJam,
                        )
                    }
                }
            }
        }


        val bottomNavSlot = com.pulse.music.ui.player.LocalBottomNavSlot.current

        val currentSelectedIndex by androidx.compose.runtime.rememberUpdatedState(selectedTabIndex)
        val navHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        val currentOnSelect by androidx.compose.runtime.rememberUpdatedState { index: Int ->
            navHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
            if (tabs[index] == MainTab.FEED) {
                val wasOnDetail = onReturnToHome()
                if (wasOnDetail) {
                    if (selectedTabIndex != feedIndex) selectedTabIndex = feedIndex
                    scope.launch { pagerState.scrollToPage(feedIndex) }
                    return@rememberUpdatedState
                }
                if (pagerState.currentPage != feedIndex) {
                    if (selectedTabIndex != feedIndex) selectedTabIndex = feedIndex
                    scope.launch { pagerState.scrollToPage(feedIndex) }
                    return@rememberUpdatedState
                }
                feedTapEvents.tryEmit(Unit)
            } else {
                if (index != selectedTabIndex) selectedTabIndex = index
                scope.launch { pagerState.animateScrollToPage(index) }
            }
            Unit
        }

        // Re-register on material changes: the refractive rail builds its liquid
        // capture once, so a live style switch must compose a fresh slot instead
        // of leaving an empty rail where the previous panel was.
        val navStyle = LocalNavBarStyle.current
        androidx.compose.runtime.DisposableEffect(
            navigationBackdrop,
            navLiquidState,
            tabs,
            hideNavTabs,
            navStyle,
        ) {
            if (!hideNavTabs) {
                bottomNavSlot.value = {
                    BottomBar(
                        backdrop = navigationBackdrop,
                        tabs = tabs,
                        selectedIndex = currentSelectedIndex,
                        onSelect = currentOnSelect,
                        collapseProgress = LocalChromeCollapse.current?.progress ?: { 0f },
                        // Read here, not captured: the slot outlives this composition and
                        // must follow a style change without re-registering.
                        glass = isNavGlassEnabled(),
                        liquidState = navLiquidState,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            } else {
                bottomNavSlot.value = {}
            }
            onDispose { bottomNavSlot.value = {} }
        }
    }
}
