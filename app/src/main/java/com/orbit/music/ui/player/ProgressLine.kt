package com.orbit.music.ui.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.orbit.music.data.local.SeekbarStyle
import com.orbit.music.ui.common.LocalAmbientAnimationsActive
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/**
 * Draw-only progress line shared by the player and the style previews.
 * [fraction] and [bufferedFraction] are read in the draw phase so the 60 ms
 * ticker invalidates only drawing. Gestures, semantics and time labels remain
 * with the caller's transparent Slider.
 */
@Composable
internal fun ProgressLine(
    style: SeekbarStyle,
    fraction: () -> Float,
    modifier: Modifier = Modifier,
    bufferedFraction: () -> Float = { 0f },
    isPlaying: Boolean = false,
    dragging: Boolean = false,
    enabled: Boolean = true,
    isTranslucent: Boolean = false,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.secondary,
    tertiaryColor: Color = MaterialTheme.colorScheme.tertiary,
    thumbColor: Color = primaryColor,
    inactiveColor: Color = Color.White.copy(alpha = if (enabled) 0.24f else 0.14f),
) {
    if (style == SeekbarStyle.WAVY) {
        WavyProgressTrack(
            fraction = fraction,
            isPlaying = isPlaying,
            dragging = dragging,
            isTranslucent = isTranslucent,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            tertiaryColor = tertiaryColor,
            modifier = modifier,
        )
        return
    }
    if (style == SeekbarStyle.MATERIAL_YOU_WAVY) {
        MaterialYouProgressLine(
            fraction = fraction,
            bufferedFraction = bufferedFraction,
            isPlaying = isPlaying,
            dragging = dragging,
            enabled = enabled,
            primaryColor = primaryColor,
            thumbColor = thumbColor,
            inactiveColor = inactiveColor,
            modifier = modifier,
        )
        return
    }

    Canvas(modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val progress = fraction().coerceIn(0f, 1f)
        val buffered = bufferedFraction().coerceIn(0f, 1f)
        val centerY = height / 2f

        drawBuffered(buffered, progress, width, centerY, primaryColor.copy(alpha = 0.22f))

        when (style) {
            SeekbarStyle.DOT_MATRIX -> drawDotMatrix(width, centerY, progress, inactiveColor, primaryColor, thumbColor)
            SeekbarStyle.SEGMENTED -> drawSegmented(width, centerY, progress, inactiveColor, primaryColor)
            SeekbarStyle.MINIMAL -> drawMinimal(width, centerY, progress, inactiveColor, primaryColor)
            else -> drawClassic(width, centerY, progress, inactiveColor, primaryColor, tertiaryColor, thumbColor)
        }
    }
}

/** Single running sine over the played part, flattened on pause or while scrubbing. */
@Composable
private fun MaterialYouProgressLine(
    fraction: () -> Float,
    bufferedFraction: () -> Float,
    isPlaying: Boolean,
    dragging: Boolean,
    enabled: Boolean,
    primaryColor: Color,
    thumbColor: Color,
    inactiveColor: Color,
    modifier: Modifier,
) {
    val waveClockSeconds = remember { mutableFloatStateOf(0f) }
    val waveActive = enabled && isPlaying && !dragging &&
        LocalAmbientAnimationsActive.current && rememberPlayerWindowActive()

    LaunchedEffect(waveActive) {
        if (!waveActive) return@LaunchedEffect
        waveClockSeconds.floatValue = 0f
        var startNanos = -1L
        while (true) {
            withFrameNanos { now ->
                if (startNanos < 0L) startNanos = now
                waveClockSeconds.floatValue =
                    ((now - startNanos) % MATERIAL_WAVE_CLOCK_WRAP_NANOS) / 1_000_000_000f
            }
            delay(MATERIAL_WAVE_FRAME_MS)
        }
    }
    val amplitude by animateFloatAsState(
        targetValue = if (waveActive) 1f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "MaterialWaveAmplitude",
    )
    // The wave runs at 16 ms; a fresh Path/Stroke per frame was pure GC churn.
    val density = LocalDensity.current
    val wavePath = remember { Path() }
    val waveStroke = remember(density) {
        Stroke(width = with(density) { 3.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }

    Canvas(modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val progress = fraction().coerceIn(0f, 1f)
        val buffered = bufferedFraction().coerceIn(0f, 1f)
        val centerY = height / 2f

        drawBuffered(buffered, progress, width, centerY, primaryColor.copy(alpha = 0.22f))
        drawMaterialYouWave(
            width = width,
            centerY = centerY,
            progress = progress,
            clockSeconds = waveClockSeconds.floatValue,
            amplitude = amplitude,
            primary = primaryColor,
            inactive = inactiveColor,
            thumbColor = thumbColor,
            scratchPath = wavePath,
            waveStroke = waveStroke,
        )
    }
}

private fun DrawScope.drawBuffered(
    buffered: Float,
    progress: Float,
    width: Float,
    centerY: Float,
    color: Color,
) {
    if (buffered <= progress + 0.001f) return
    val bufferHeight = 2.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(0f, centerY - bufferHeight / 2f),
        size = Size(buffered * width, bufferHeight),
        cornerRadius = CornerRadius(bufferHeight / 2f, bufferHeight / 2f),
    )
}

private fun DrawScope.drawMaterialYouWave(
    width: Float,
    centerY: Float,
    progress: Float,
    clockSeconds: Float,
    amplitude: Float,
    primary: Color,
    inactive: Color,
    thumbColor: Color,
    scratchPath: Path,
    waveStroke: Stroke,
) {
    val progressX = (progress * width).coerceIn(0f, width)
    if (progressX < width) {
        drawLine(
            color = inactive,
            start = Offset(progressX, centerY),
            end = Offset(width, centerY),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }

    if (progressX > 0f) {
        val phase = (clockSeconds / (MATERIAL_WAVE_CLOCK_WRAP_NANOS / 1_000_000_000f)) * 2f * PI
        val amplitudePx = 4.dp.toPx() * amplitude
        fun yAt(x: Float): Float {
            val t = (x / progressX).coerceIn(0f, 1f)
            return centerY + sin((t * 4f * PI - phase).toDouble()).toFloat() * amplitudePx
        }

        val path = scratchPath
        path.rewind()
        path.moveTo(0f, yAt(0f))
        val step = 2.dp.toPx()
        var x = step
        while (x < progressX) {
            path.lineTo(x, yAt(x))
            x += step
        }
        path.lineTo(progressX, yAt(progressX))
        drawPath(
            path = path,
            color = primary,
            style = waveStroke,
        )
    }

    val indicatorWidth = 3.dp.toPx()
    val indicatorHeight = 26.dp.toPx()
    val indicatorX = progressX.coerceIn(
        indicatorWidth / 2f,
        (width - indicatorWidth / 2f).coerceAtLeast(indicatorWidth / 2f),
    )
    drawRoundRect(
        color = thumbColor,
        topLeft = Offset(indicatorX - indicatorWidth / 2f, centerY - indicatorHeight / 2f),
        size = Size(indicatorWidth, indicatorHeight),
        cornerRadius = CornerRadius(indicatorWidth / 2f, indicatorWidth / 2f),
    )
}

private fun DrawScope.drawClassic(
    width: Float,
    centerY: Float,
    fraction: Float,
    inactive: Color,
    primary: Color,
    tertiary: Color,
    thumbColor: Color,
) {
    val trackHeightPx = 14.dp.toPx()
    val cornerRadius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)
    val thumbWidthPx = 5.dp.toPx()
    val thumbHeightPx = 38.dp.toPx()
    val thumbClearancePx = 9.dp.toPx()

    val rawThumbCenterX = fraction * width
    val thumbCenterX = if (width > thumbWidthPx) {
        rawThumbCenterX.coerceIn(thumbWidthPx / 2f, width - thumbWidthPx / 2f)
    } else {
        width / 2f
    }
    val activeEndX = (thumbCenterX - thumbClearancePx).coerceIn(0f, width)
    val inactiveStartX = (thumbCenterX + thumbClearancePx).coerceIn(0f, width)

    if (activeEndX > 0f) {
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(primary, tertiary),
                startX = 0f,
                endX = activeEndX,
            ),
            topLeft = Offset(0f, centerY - trackHeightPx / 2f),
            size = Size(activeEndX, trackHeightPx),
            cornerRadius = cornerRadius,
        )
    }
    if (inactiveStartX < width) {
        drawRoundRect(
            color = inactive,
            topLeft = Offset(inactiveStartX, centerY - trackHeightPx / 2f),
            size = Size(width - inactiveStartX, trackHeightPx),
            cornerRadius = cornerRadius,
        )
    }

    val endpointX = width - trackHeightPx / 2f
    if (inactiveStartX < endpointX) {
        drawCircle(
            color = thumbColor.copy(alpha = 0.90f),
            radius = 2.dp.toPx(),
            center = Offset(endpointX, centerY),
        )
    }

    val thumbX = thumbCenterX - thumbWidthPx / 2f
    val shadowExtra = 2.dp.toPx()
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.35f),
        topLeft = Offset(thumbX - shadowExtra / 2f, centerY - thumbHeightPx / 2f - shadowExtra / 2f),
        size = Size(thumbWidthPx + shadowExtra, thumbHeightPx + shadowExtra),
        cornerRadius = CornerRadius((thumbWidthPx + shadowExtra) / 2f, (thumbHeightPx + shadowExtra) / 2f),
    )
    drawRoundRect(
        color = thumbColor,
        topLeft = Offset(thumbX, centerY - thumbHeightPx / 2f),
        size = Size(thumbWidthPx, thumbHeightPx),
        cornerRadius = CornerRadius(thumbWidthPx / 2f, thumbWidthPx / 2f),
    )
}

/** Nothing-inspired dot matrix: crisp monochrome dots with a square playhead. */
private fun DrawScope.drawDotMatrix(
    width: Float,
    centerY: Float,
    fraction: Float,
    inactive: Color,
    primary: Color,
    thumbColor: Color,
) {
    val pitch = 6.dp.toPx()
    val count = (width / pitch).toInt().coerceAtLeast(2)
    val step = width / count
    val activeRadius = 2.1.dp.toPx()
    val inactiveRadius = 1.5.dp.toPx()
    val progressX = fraction * width

    for (i in 0 until count) {
        val x = step * (i + 0.5f)
        val active = x <= progressX
        drawCircle(
            color = if (active) primary else inactive,
            radius = if (active) activeRadius else inactiveRadius,
            center = Offset(x, centerY),
        )
    }

    val marker = 8.dp.toPx()
    val markerX = progressX.coerceIn(marker / 2f, (width - marker / 2f).coerceAtLeast(marker / 2f))
    val radius = 2.dp.toPx()
    drawRoundRect(
        color = thumbColor,
        topLeft = Offset(markerX - marker / 2f, centerY - marker / 2f),
        size = Size(marker, marker),
        cornerRadius = CornerRadius(radius, radius),
    )
}

/** Stepped capsule with visible gaps; seeking stays continuous. */
private fun DrawScope.drawSegmented(
    width: Float,
    centerY: Float,
    fraction: Float,
    inactive: Color,
    primary: Color,
) {
    val gap = 3.dp.toPx()
    val preferredWidth = 12.dp.toPx()
    val count = ((width + gap) / (preferredWidth + gap)).toInt().coerceAtLeast(1)
    val segmentWidth = (width - gap * (count - 1)) / count
    val segmentHeight = 6.dp.toPx()
    val radius = 2.dp.toPx()
    val progressX = fraction * width

    for (i in 0 until count) {
        val x = i * (segmentWidth + gap)
        val active = x + segmentWidth / 2f <= progressX
        drawRoundRect(
            color = if (active) primary else inactive,
            topLeft = Offset(x, centerY - segmentHeight / 2f),
            size = Size(segmentWidth, segmentHeight),
            cornerRadius = CornerRadius(radius, radius),
        )
    }
}

/** Hairline track with a single position dot. */
private fun DrawScope.drawMinimal(
    width: Float,
    centerY: Float,
    fraction: Float,
    inactive: Color,
    primary: Color,
) {
    val lineHeight = 2.dp.toPx()
    val radius = lineHeight / 2f
    drawRoundRect(
        color = inactive,
        topLeft = Offset(0f, centerY - radius),
        size = Size(width, lineHeight),
        cornerRadius = CornerRadius(radius, radius),
    )
    val progressX = fraction * width
    if (progressX > 0f) {
        drawRoundRect(
            color = primary,
            topLeft = Offset(0f, centerY - radius),
            size = Size(progressX, lineHeight),
            cornerRadius = CornerRadius(radius, radius),
        )
    }
    drawCircle(
        color = primary,
        radius = 3.dp.toPx(),
        center = Offset(progressX.coerceIn(0f, width), centerY),
    )
}

private const val MATERIAL_WAVE_CLOCK_WRAP_NANOS = 2_400_000_000L
private const val MATERIAL_WAVE_FRAME_MS = 16L
