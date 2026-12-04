@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.orbit.music.ui.player

import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import com.orbit.music.data.playlist.isLikedIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.combinedClickable
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.orbit.music.ui.common.PredictiveBackScreen
import com.orbit.music.playback.haptics.MusicHapticsConfig
import com.orbit.music.playback.haptics.MusicHapticsEngineMode
import com.orbit.music.playback.haptics.MusicHapticsIntensity
import com.orbit.music.playback.haptics.MusicHapticsMode
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import com.orbit.music.ui.common.playingMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import com.orbit.music.ui.common.adaptiveContentWidth
import com.orbit.music.ui.common.isTabletOrWideScreen
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.media3.common.Player
import com.orbit.music.data.generate.GeneratedTrack
import com.orbit.music.data.lyrics.LyricsRepository
import com.orbit.music.data.lyrics.LyricsResult
import com.orbit.music.data.lyrics.LyricsSyncType
import kotlinx.coroutines.flow.update
import com.orbit.music.data.playlist.PlaylistRepository
import com.orbit.music.data.playlist.SavedPlaylist
import com.orbit.music.data.playlist.LIKED_SONGS_MODE
import com.orbit.music.playback.MusicPlayer
import com.orbit.music.playback.MusicPlayerState
import com.orbit.music.playback.PlaybackChromeState
import com.orbit.music.playback.formatSampleRateKHz
import com.orbit.music.playback.withoutProgress
import com.orbit.music.playback.isSpatialAudioCodec
import com.orbit.music.playback.qualityBadgeLabel
import com.orbit.music.playback.SignalPathReport
import com.orbit.music.playback.PlaybackProgressState
import androidx.hilt.navigation.compose.hiltViewModel
import com.orbit.music.data.artwork.ArtworkNormalizer
import com.orbit.music.playback.PlayableTrack
import com.orbit.music.playback.toGeneratedTrack
import com.orbit.music.playback.resolve.MetadataLog
import com.orbit.music.ui.common.ArtworkImage
import com.orbit.music.ui.common.ArtworkViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import androidx.compose.material.icons.filled.Timer
import com.orbit.music.ui.common.ExpressiveInlineLoadingIndicator
import com.orbit.music.ui.common.ExpressiveMotion
import com.orbit.music.ui.common.rememberAmbientFloat
import com.orbit.music.ui.common.PlaylistCover
import com.orbit.music.ui.common.TrackContextMenuSheet
import com.orbit.music.ui.common.TrackMenuCapabilities
import com.orbit.music.ui.common.TrackMenuTarget
import com.orbit.music.ui.common.GroupGap
import com.orbit.music.ui.common.TopCurvedSectionClipShape
import com.orbit.music.ui.common.groupPositionFor
import com.orbit.music.ui.common.groupShape
import com.orbit.music.ui.theme.Fluent
import com.orbit.music.data.local.MiniPlayerStyle
import com.orbit.music.ui.theme.bottomPanelGlass
import com.orbit.music.ui.theme.isDeviceGlassCapable
import com.orbit.music.ui.theme.LocalLiquidGlass
import com.orbit.music.ui.theme.LocalIsDarkTheme
import com.orbit.music.ui.theme.LiquidGlassSurface
import com.orbit.music.ui.theme.liquidGlass
import com.orbit.music.ui.theme.liquidGlassChrome
import com.orbit.music.ui.theme.liquidGlassContainerColor
import com.orbit.music.ui.theme.liquidGlassSource
import com.orbit.music.ui.theme.isLiquidGlassBackdropSupported
import com.orbit.music.ui.theme.isMaterialYouNav
import com.orbit.music.ui.theme.LocalLiquidGlassBackdrop
import com.orbit.music.ui.theme.LocalLiquidGlassOverlayBackdrop
import com.orbit.music.ui.theme.LiquidGlassPreset
import com.orbit.music.ui.theme.Backdrop
import com.orbit.music.ui.theme.rememberLayerBackdrop
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.scale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.nio.IntBuffer
import kotlin.time.Duration.Companion.seconds
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt


/**
 * Outline of the mini-player artwork tile, provided by PlayerHost from the
 * saved Appearance setting. Only the clip changes — the 44 dp tile, its row
 * padding and the reserved bar height stay identical for every shape.
 */
val LocalMiniPlayerArtworkShape = staticCompositionLocalOf<Shape> { RoundedCornerShape(14.dp) }

@Composable
internal fun AnimatedPlayPauseIcon(isPlaying: Boolean, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = isPlaying,
        transitionSpec = {
            (fadeIn(tween(ExpressiveMotion.Quick)) +
                scaleIn(ExpressiveMotion.spatialSpring(), initialScale = 0.7f)) togetherWith
                (fadeOut(tween(ExpressiveMotion.Quick)) +
                    scaleOut(tween(ExpressiveMotion.Quick), targetScale = 0.7f))
        },
        label = "playPauseIcon",
        modifier = modifier,
    ) { playing ->
        Icon(
            if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = stringResource(com.orbit.music.R.string.player_play_pause_cd),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Fluent mini player: the top row of the bottom panel. A full-width acrylic pane closed
 * by the playback hairline, flush with the navigation bar below — and flush with the
 * gesture area when the bar is hidden. No floating capsule, no side margins, no shadow.
 */
@Composable
internal fun MiniPlayer(
    state: PlaybackChromeState,
    progressState: StateFlow<PlaybackProgressState>,
    onExpand: () -> Unit,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
    edgeToEdge: Boolean,
    /** Rounded pane, compact row or accent card; opt-in from Settings → Appearance. */
    style: MiniPlayerStyle = MiniPlayerStyle.STANDARD,
    /** Slowly spin the cover silhouette chosen in Settings → Appearance. */
    artworkRotate: Boolean = false,
    /** Floating card above the Liquid Glass capsule instead of a flush pane. */
    floating: Boolean = false,
    backdrop: Backdrop? = LocalLiquidGlassBackdrop.current,
    /** Root bounds of the visible card (after padding), for the open/close morph. */
    onCardBounds: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
    /** 0 = full row, 1 = slim row while the list scrolls. Read in layout/draw only. */
    compactProgress: () -> Float = { 0f },
    modifier: Modifier = Modifier,
) {
    val track = state.current ?: return
    val windowActive = rememberPlayerWindowActive()
    // Rotating the cover outline: the state is read only in graphicsLayer, so a
    // spin frame never recomposes the row beneath it.
    val artworkSpin = if (artworkRotate) {
        rememberAmbientFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "miniArtworkSpin",
        )
    } else {
        null
    }
    // Haptics for every mini-player control and swipe gesture.
    val miniHaptic = LocalHapticFeedback.current
    fun withHaptic(action: () -> Unit): () -> Unit = {
        miniHaptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        action()
    }
    val toggle = withHaptic(onToggle)
    val next = withHaptic(onNext)
    val previous = withHaptic(onPrevious)
    val expand = withHaptic(onExpand)
    val close = {
        miniHaptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
        onClose()
    }
    // A non-null backdrop means the caller asked for the glass panel material.
    val barInteraction = remember { MutableInteractionSource() }
    val material = isMaterialYouNav()
    val compactStyle = style == MiniPlayerStyle.COMPACT
    val accentCard = style == MiniPlayerStyle.ACCENT_CARD
    // The accent style is always a floating card, even over an edge-to-edge bar.
    val cardStyle = floating || accentCard
    // The accent card paints one solid tonal surface; glass would wash it out.
    val glass = backdrop != null && isDeviceGlassCapable() && !accentCard
    val shape = remember(cardStyle, accentCard) {
        when {
            accentCard -> RoundedCornerShape(24.dp)
            cardStyle -> RoundedCornerShape(26.dp)
            else -> RoundedCornerShape(0.dp)
        }
    }
    val positionedModifier = when {
        accentCard && edgeToEdge -> modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
        accentCard -> modifier
            .padding(start = 12.dp, end = 12.dp, bottom = bottomPadding)
            .widthIn(max = 680.dp)
            .fillMaxWidth()
        edgeToEdge -> modifier.fillMaxWidth()
        floating -> modifier
            .padding(
                start = Fluent.CapsuleSideMargin,
                end = Fluent.CapsuleSideMargin,
                bottom = bottomPadding,
            )
            .widthIn(max = 680.dp)
            .fillMaxWidth()
        else -> modifier
            // bottomPadding is the whole navigation pane (content + gesture inset), so
            // the card's acrylic meets the bar's hairline exactly.
            .fillMaxWidth()
            .padding(bottom = bottomPadding)
    }
    // Drag offsets live in Animatables read only in the graphicsLayer below, so a drag
    // moves the card without recomposing the whole mini player on every pointer event.
    val dragScope = rememberCoroutineScope()
    val dragX = remember(track.videoId, track.title) { Animatable(0f) }
    val dragY = remember(track.videoId, track.title) { Animatable(0f) }
    fun settleDrag() {
        dragScope.launch { dragX.animateTo(0f, ExpressiveMotion.spatialDefault()) }
        dragScope.launch { dragY.animateTo(0f, ExpressiveMotion.spatialDefault()) }
    }
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    Box(
        modifier = positionedModifier
            .then(
                if (onCardBounds != null) {
                    Modifier.onGloballyPositioned { onCardBounds(it.boundsInRoot()) }
                } else {
                    Modifier
                },
            )
            .graphicsLayer {
                translationX = dragX.value
                translationY = dragY.value.coerceAtLeast(0f)
                alpha = (1f - (abs(dragX.value) + dragY.value.coerceAtLeast(0f)) / (threshold * 4f)).coerceIn(0.55f, 1f)
            }
            .pointerInput(track.videoId, track.title) {
                detectDragGestures(
                    onDragCancel = { settleDrag() },
                    onDragEnd = {
                        when {
                            dragY.value > threshold -> close()
                            dragY.value < -threshold -> expand()
                            dragX.value < -threshold -> next()
                            dragX.value > threshold -> previous()
                        }
                        settleDrag()
                    },
                ) { change, amount ->
                    change.consume()
                    val x = dragX.value + amount.x
                    val y = dragY.value + amount.y
                    if (abs(x) > abs(y)) dragScope.launch(start = CoroutineStart.UNDISPATCHED) { dragX.snapTo(x) }
                    else dragScope.launch(start = CoroutineStart.UNDISPATCHED) { dragY.snapTo(y) }
                }
            },
    ) {
        val accentContent = MaterialTheme.colorScheme.onPrimaryContainer
        val titleColor = if (accentCard) accentContent else MaterialTheme.colorScheme.onSurface
        val subtitleColor = if (accentCard) {
            accentContent.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
        val artworkSize = if (compactStyle) Fluent.MiniPlayerArtworkCompact else Fluent.MiniPlayerArtwork
        val artworkCompactSize = if (compactStyle) 30.dp else Fluent.MiniPlayerArtworkCompact
        val controlSize = if (compactStyle) 34.dp else Fluent.ControlSize
        // Decode the 44 dp tile near its on-screen pixel size instead of asking
        // Coil for the full-size cover on every track change.
        val artworkDecodePx = with(LocalDensity.current) {
            artworkSize.toPx().roundToInt().coerceAtLeast(1)
        }
        Surface(
            shape = shape,
            // Material You card: one opaque tonal pane, no acrylic show-through.
            color = when {
                glass -> Color.Transparent
                accentCard -> MaterialTheme.colorScheme.primaryContainer
                material -> Fluent.densePaneColor()
                else -> Fluent.acrylicColor()
            },
            contentColor = if (accentCard) accentContent else MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = if (cardStyle && !glass) {
                if (accentCard) 6.dp else 8.dp
            } else {
                0.dp
            },
            border = when {
                !cardStyle || glass -> null
                accentCard -> BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                )
                else -> BorderStroke(Fluent.Hairline, Fluent.hairlineColor())
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (glass) {
                        Modifier.bottomPanelGlass(backdrop!!, shape)
                    } else {
                        Modifier
                    },
                )
                .clickable(interactionSource = barInteraction, indication = null, onClick = expand),
        ) {
            Column(
                modifier = if (edgeToEdge) {
                    Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                    )
                } else {
                    Modifier
                },
            ) {
                // The divider is the playback line: neutral when stopped, violet as it plays.
                MiniPlayerProgress(
                    progressState = progressState,
                    trackColor = if (accentCard) {
                        accentContent.copy(alpha = 0.16f)
                    } else {
                        Fluent.hairlineColor()
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .collapseHeight(Fluent.MiniPlayerHeight, Fluent.MiniPlayerCompactHeight, compactProgress)
                        .padding(horizontal = if (compactStyle) 8.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .collapseSquare(artworkSize, artworkCompactSize, compactProgress)
                            .then(
                                artworkSpin?.let { spin ->
                                    Modifier.graphicsLayer { rotationZ = spin.value }
                                } ?: Modifier,
                            ),
                    ) {
                        PlayerArtwork(
                            track = track,
                            modifier = Modifier.fillMaxSize(),
                            corner = Fluent.MiniPlayerArtworkCorner,
                            shape = LocalMiniPlayerArtworkShape.current,
                            decodeSizePx = artworkDecodePx,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = if (compactStyle) 10.dp else 12.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = track.title,
                            style = if (compactStyle) {
                                MaterialTheme.typography.bodyMedium
                            } else {
                                MaterialTheme.typography.titleSmall
                            },
                            fontWeight = FontWeight.SemiBold,
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().playingMarquee(state.isPlaying && windowActive),
                        )
                        Text(
                            text = track.artist,
                            style = if (compactStyle) {
                                MaterialTheme.typography.labelSmall
                            } else {
                                MaterialTheme.typography.bodySmall
                            },
                            color = subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().playingMarquee(state.isPlaying && windowActive),
                        )
                    }
                    Surface(
                        onClick = toggle,
                        shape = Fluent.IndicatorShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .size(controlSize)
                            .collapseScale(0.92f, compactProgress),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (state.isBuffering) {
                                ExpressiveInlineLoadingIndicator(
                                    size = if (compactStyle) 18.dp else 22.dp,
                                    color = androidx.compose.material3.LocalContentColor.current,
                                    strokeWidth = 2.5.dp,
                                )
                            } else {
                                AnimatedPlayPauseIcon(
                                    state.isPlaying,
                                    Modifier.size(if (compactStyle) 20.dp else 24.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(if (compactStyle) 4.dp else 8.dp))
                    IconButton(
                        onClick = next,
                        enabled = state.queueSize > 1,
                        modifier = Modifier
                            .size(controlSize)
                            .collapseScale(0.92f, compactProgress)
                            .then(
                                when {
                                    accentCard -> Modifier
                                        .background(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                                            Fluent.IndicatorShape,
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            shape = Fluent.IndicatorShape,
                                        )
                                        .clip(Fluent.IndicatorShape)
                                    material -> Modifier.background(
                                        MaterialTheme.colorScheme.surfaceContainerHigh,
                                        Fluent.IndicatorShape,
                                    )
                                    else -> Modifier
                                        .border(
                                            width = 1.dp,
                                            color = Fluent.hairlineColor(),
                                            shape = Fluent.IndicatorShape,
                                        )
                                        .clip(Fluent.IndicatorShape)
                                },
                            ),
                    ) {
                        Icon(
                            Icons.Filled.SkipNext,
                            contentDescription = "Next",
                            modifier = Modifier.size(if (compactStyle) 20.dp else 22.dp),
                            tint = if (state.queueSize > 1) {
                                subtitleColor
                            } else {
                                subtitleColor.copy(alpha = 0.38f)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The panel divider doubles as playback progress: a 2 dp violet line on a hairline. */
@Composable
internal fun MiniPlayerProgress(
    progressState: StateFlow<PlaybackProgressState>,
    trackColor: Color = Fluent.hairlineColor(),
) {
    val progressFractionState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(progressState) {
        progressState.collect { s ->
            val p = if (s.durationMs > 0) s.positionMs.toFloat() / s.durationMs else 0f
            progressFractionState.floatValue = p
        }
    }
    val fromStart = LocalLayoutDirection.current == LayoutDirection.Ltr
    Box(
        Modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(trackColor),
    ) {
        // Scale an already measured layer instead of changing its width and
        // forcing the mini-player through measure/layout on every ticker tick.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = progressFractionState.floatValue.coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(if (fromStart) 0f else 1f, 0.5f)
                }
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
fun PlayingWaveBars(
    modifier: Modifier = Modifier,
    waveColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    shape: Shape = CircleShape,
) {
    val active = com.orbit.music.ui.common.LocalAmbientAnimationsActive.current &&
        rememberPlayerWindowActive()
    val first: androidx.compose.runtime.State<Float>
    val second: androidx.compose.runtime.State<Float>
    val third: androidx.compose.runtime.State<Float>
    if (active) {
        val transition = rememberInfiniteTransition(label = "miniArtworkWave")
        first = transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "miniWaveFirst",
        )
        second = transition.animateFloat(
            initialValue = 0.95f,
            targetValue = 0.30f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 640, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "miniWaveSecond",
        )
        third = transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 530, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "miniWaveThird",
        )
    } else {
        first = remember { mutableFloatStateOf(0.25f) }
        second = remember { mutableFloatStateOf(0.95f) }
        third = remember { mutableFloatStateOf(0.35f) }
    }

    val content: @Composable () -> Unit = {
        // Fixed small badge content so it can never expand to fill the cover.
        // Outer Box is 26x22 (16+5+5, 12+5+5) â€” always tiny, bottom-end aligned by caller.
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .padding(horizontal = 5.dp, vertical = 5.dp)
                .size(16.dp, 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Canvas(
                Modifier.fillMaxSize(),
            ) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            val barCount = 3
            val barWidth = (size.width / 5.2f).coerceAtLeast(1.5f)
            val barGap = barWidth * 0.9f
            val totalContentWidth = barCount * barWidth + (barCount - 1) * barGap
            val startX = ((size.width - totalContentWidth) / 2f).coerceAtLeast(0f)

            repeat(barCount) { index ->
                val fraction = when (index) {
                    0 -> first.value
                    1 -> second.value
                    else -> third.value
                }
                val barHeight = (size.height * fraction).coerceIn(minOf(barWidth, size.height), size.height)
                drawRoundRect(
                    color = waveColor,
                    topLeft = androidx.compose.ui.geometry.Offset(
                        x = startX + index * (barWidth + barGap),
                        y = size.height - barHeight,
                    ),
                    size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f, barWidth / 2f),
                )
            }
            }
        }
    }

    if (containerColor == Color.Transparent) {
        Box(
            modifier = modifier.defaultMinSize(minWidth = 24.dp, minHeight = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    } else {
        Surface(
            shape = shape,
            color = containerColor,
            modifier = modifier.defaultMinSize(minWidth = 26.dp, minHeight = 22.dp),
        ) {
            content()
        }
    }
}
