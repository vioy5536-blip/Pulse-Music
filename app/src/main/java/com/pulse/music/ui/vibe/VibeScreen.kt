package com.pulse.music.ui.vibe

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.pulse.music.R
import com.pulse.music.data.generate.GeneratedTrack
import com.pulse.music.ui.shell.BottomPanelDefaults
import com.pulse.music.ui.theme.LocalIsDarkTheme
import kotlin.math.PI
import kotlin.math.sin

/**
 * "Your Vibe": a soft, animated pulse that follows the current palette, plus a
 * short recommendation strip that starts on the existing player.
 *
 * Nothing here resolves streams or touches the network on the UI thread: the
 * pulse is a Canvas animation on the Compose frame clock and the tracks come
 * from DiscoverRepository's own coroutines.
 */
@Composable
fun VibeScreen(
    onOpenSearch: () -> Unit,
    viewModel: VibeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val bottomPadding = BottomPanelDefaults.contentBottomPadding()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 28.dp,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            VibeHeader(
                onOpenSearch = onOpenSearch,
                onRefresh = viewModel::refresh,
                refreshing = state.loading,
            )
        }
        item {
            VibePulseBar(mood = state.mood, modifier = Modifier.fillMaxWidth())
        }
        item {
            VibeMoodRow(
                selected = state.mood,
                onSelect = viewModel::selectMood,
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.vibe_section_tracks),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FilledTonalButton(
                    onClick = { viewModel.playFrom(0) },
                    enabled = state.tracks.isNotEmpty(),
                    shape = CircleShape,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = stringResource(R.string.vibe_play_all))
                }
            }
        }
        if (state.loading && state.tracks.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                }
            }
        } else if (state.tracks.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.vibe_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            itemsIndexed(
                items = state.tracks,
                key = { index, track -> "${index}:${track.key}" },
            ) { index, track ->
                VibeTrackRow(
                    track = track,
                    onClick = { viewModel.playFrom(index) },
                )
            }
        }
    }
}

@Composable
private fun VibeHeader(
    onOpenSearch: () -> Unit,
    onRefresh: () -> Unit,
    refreshing: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.vibe_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onRefresh, enabled = !refreshing) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.vibe_refresh),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onOpenSearch) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = stringResource(R.string.nav_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.vibe_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun VibeMoodRow(
    selected: VibeMood,
    onSelect: (VibeMood) -> Unit,
) {
    val labels = mapOf(
        VibeMood.SOFT to R.string.vibe_mood_soft,
        VibeMood.WARM to R.string.vibe_mood_warm,
        VibeMood.ELECTRIC to R.string.vibe_mood_electric,
        VibeMood.NIGHT to R.string.vibe_mood_night,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VibeMood.entries.forEach { mood ->
            FilterChip(
                selected = mood == selected,
                onClick = { onSelect(mood) },
                shape = CircleShape,
                label = { Text(stringResource(labels.getValue(mood))) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun VibeTrackRow(
    track: GeneratedTrack,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val artwork = track.artworkUrl?.takeIf { it.isNotBlank() }
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (artwork != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(artwork)
                        .crossfade(true)
                        .size(160)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * Adaptive pulse strip.
 *
 * Every colour is pulled into the soft mint→teal band, keeping a hint of
 * the source hue so the bar still follows the track's artwork palette (the app
 * colour scheme is seeded from it) and the light/dark variant. The animation is
 * a single frame-clock driven phase: no allocation per frame beyond the three
 * sampled paths, no coroutine on the main thread and no blocking work.
 */
@Composable
fun VibePulseBar(
    mood: VibeMood,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = LocalIsDarkTheme.current
    val hueShift by animateFloatAsState(
        targetValue = mood.hueShift,
        animationSpec = tween(durationMillis = 650),
        label = "vibeHueShift",
    )
    val energy by animateFloatAsState(
        targetValue = mood.energy,
        animationSpec = tween(durationMillis = 650),
        label = "vibeEnergy",
    )
    val mint by animateColorAsState(
        targetValue = vibeSoftMint(scheme.primary, dark, hueShift - 8f),
        animationSpec = tween(durationMillis = 650),
        label = "vibeMint",
    )
    val teal by animateColorAsState(
        targetValue = vibeSoftMint(scheme.secondary, dark, hueShift + 8f),
        animationSpec = tween(durationMillis = 650),
        label = "vibeTeal",
    )
    val aqua by animateColorAsState(
        targetValue = vibeSoftMint(scheme.tertiary, dark, hueShift + 18f),
        animationSpec = tween(durationMillis = 650),
        label = "vibeAqua",
    )

    val transition = rememberInfiniteTransition(label = "vibePulse")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (9_000f / energy.coerceIn(0.6f, 1.5f)).toInt(),
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "vibePhase",
    )

    val brush = remember(mint, teal, aqua) {
        Brush.horizontalGradient(listOf(mint, aqua, teal, aqua, mint))
    }
    val wash = remember(teal, dark) {
        Brush.verticalGradient(
            listOf(
                Color.Transparent,
                teal.copy(alpha = if (dark) 0.18f else 0.11f),
                teal.copy(alpha = if (dark) 0.05f else 0.03f),
                Color.Transparent,
            ),
        )
    }
    val base = scheme.surfaceContainerLow

    Canvas(modifier = modifier.height(132.dp)) {
        // Soft mint wash so the strip reads as one continuous pulse band.
        drawRect(brush = wash)
        val amplitude = size.height * 0.16f * energy
        val mid = size.height * 0.56f
        val step = (size.width / 160f).coerceAtLeast(2f)
        repeat(3) { layer ->
            val layerPhase = phase + layer * 0.11f
            val layerAmp = amplitude * (1f - layer * 0.2f)
            val path = Path()
            var x = 0f
            var first = true
            while (x <= size.width) {
                val t = if (size.width <= 0f) 0f else x / size.width
                // Fade the wave into the edges instead of clipping it.
                val envelope = sin((PI * t).toFloat())
                val y = mid +
                    sin((t * 2f * PI.toFloat() * 1.45f) + layerPhase * 2f * PI.toFloat()) *
                    layerAmp * envelope
                if (first) {
                    path.moveTo(x, y)
                    first = false
                } else {
                    path.lineTo(x, y)
                }
                x += step
            }
            drawPath(
                path = path,
                brush = brush,
                style = Stroke(
                    width = (2.6f - layer * 0.55f).dp.toPx(),
                    cap = StrokeCap.Round,
                ),
                alpha = 1f - layer * 0.28f,
            )
        }
        // A single soft dot riding the crest keeps the strip feeling alive.
        val twoPi = 2f * PI.toFloat()
        val crestT = (0.5f + 0.34f * sin(phase * twoPi)).coerceIn(0f, 1f)
        val crestX = size.width * crestT
        val crestY = mid +
            sin((crestT * twoPi * 1.45f) + phase * twoPi) *
            amplitude * sin((PI * crestT).toFloat() * 0.98f)
        drawCircle(
            color = base.copy(alpha = 0.35f),
            radius = 9.dp.toPx(),
            center = Offset(crestX, crestY),
        )
        drawCircle(
            color = teal,
            radius = 5.dp.toPx(),
            center = Offset(crestX, crestY),
            alpha = 0.85f,
        )
    }
}

/**
 * Pulls [source] into the soft mint→teal band while keeping a hint of the
 * original hue (the colour scheme is seeded from the playing artwork, so the
 * bar still tracks the track). Saturation and lightness are clamped so the
 * result never turns neon on either theme.
 */
internal fun vibeSoftMint(source: Color, dark: Boolean, hueShiftDegrees: Float = 0f): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(source.toArgb(), hsl)
    val bandStart = 146f
    val bandWidth = 30f
    val distance = ((hsl[0] - bandStart) % 360f + 360f) % 360f
    val hue = (bandStart + distance.coerceAtMost(bandWidth) + hueShiftDegrees + 360f) % 360f
    val saturation = hsl[1].coerceIn(0.30f, 0.46f)
    val lightness = if (dark) {
        hsl[2].coerceIn(0.70f, 0.80f)
    } else {
        hsl[2].coerceIn(0.36f, 0.48f)
    }
    return Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness)))
}
