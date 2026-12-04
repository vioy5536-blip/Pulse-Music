package com.pulse.music.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Small dot-matrix status badge. [progress] lights dots left-to-right,
 * top-to-bottom; [force] lets a preview show it before it is active. Dots
 * default to the Material You accent, so Nothing never overrides the palette.
 */
@Composable
internal fun NothingDotMatrix(
    progress: Float = 1f,
    active: Boolean = true,
    force: Boolean = false,
    columns: Int = 3,
    rows: Int = 4,
    dotSize: Dp = 3.dp,
    gap: Dp = 5.dp,
    color: Color? = null,
    modifier: Modifier = Modifier,
) {
    if ((!LocalNothingUi.current && !force) || !active) return
    val dotColor = color ?: MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val radius = dotSize.toPx()
        val step = radius * 2f + gap.toPx()
        val totalWidth = columns * radius * 2f + (columns - 1) * gap.toPx()
        val totalHeight = rows * radius * 2f + (rows - 1) * gap.toPx()
        val startX = (size.width - totalWidth) / 2f
        val startY = (size.height - totalHeight) / 2f
        val lit = (progress.coerceIn(0f, 1f) * columns * rows).roundToInt()

        for (i in 0 until columns * rows) {
            val column = i % columns
            val row = i / columns
            drawCircle(
                color = if (i < lit) dotColor else dotColor.copy(alpha = 0.22f),
                radius = radius,
                center = Offset(
                    startX + radius + column * step,
                    startY + radius + row * step,
                ),
            )
        }
    }
}

/** Dots per side of the icon grid; matches the Nothing glyph proportions. */
private const val ICON_DOTS = 7

/** Raster resolution per icon; eight samples per dot keeps thin strokes lit. */
private const val ICON_SAMPLES = ICON_DOTS * 8

/**
 * Material icon in the Nothing preset: the same vector rasterised into a 7x7
 * dot matrix, so every glyph reads as the Nothing dot-matrix system while the
 * Material You palette still supplies [tint]. Outside Nothing it is the plain
 * Material icon, so call sites stay style-agnostic.
 */
@Composable
fun NothingIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    if (!LocalNothingUi.current) {
        Icon(imageVector, contentDescription, modifier, tint)
        return
    }
    val painter = rememberVectorPainter(imageVector)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val dots = remember(imageVector, density.density, layoutDirection) {
        rasteriseDotMask(painter, density, layoutDirection)
    }
    // A mask with no lit cells would erase the control entirely; fall back to
    // the plain glyph instead of shipping an invisible button.
    if (dots.none { it }) {
        Icon(imageVector, contentDescription, modifier, tint)
        return
    }
    Canvas(
        modifier = modifier
            .defaultMinSize(24.dp, 24.dp)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
            },
    ) {
        if (size.minDimension <= 0f) return@Canvas
        val cell = size.minDimension / ICON_DOTS
        val radius = cell * 0.30f
        val left = (size.width - cell * ICON_DOTS) / 2f
        val top = (size.height - cell * ICON_DOTS) / 2f
        dots.forEachIndexed { index, lit ->
            if (!lit) return@forEachIndexed
            val column = index % ICON_DOTS
            val row = index / ICON_DOTS
            drawCircle(
                color = tint,
                radius = radius,
                center = Offset(
                    left + (column + 0.5f) * cell,
                    top + (row + 0.5f) * cell,
                ),
            )
        }
    }
}

/**
 * Renders the vector once into a small alpha mask and averages it into cells.
 * Per-cell coverage (not a single sample) keeps outline glyphs recognisable
 * after they are reduced to seven dots per side.
 */
private fun rasteriseDotMask(
    painter: Painter,
    density: Density,
    layoutDirection: LayoutDirection,
): BooleanArray {
    val image = ImageBitmap(ICON_SAMPLES, ICON_SAMPLES)
    CanvasDrawScope().draw(
        density = density,
        layoutDirection = layoutDirection,
        canvas = androidx.compose.ui.graphics.Canvas(image),
        size = Size(ICON_SAMPLES.toFloat(), ICON_SAMPLES.toFloat()),
    ) {
        with(painter) { draw(Size(ICON_SAMPLES.toFloat(), ICON_SAMPLES.toFloat())) }
    }
    val pixels = image.toPixelMap()
    val cellPx = ICON_SAMPLES / ICON_DOTS
    val mask = BooleanArray(ICON_DOTS * ICON_DOTS)
    for (row in 0 until ICON_DOTS) {
        for (column in 0 until ICON_DOTS) {
            var alpha = 0f
            for (y in 0 until cellPx) {
                for (x in 0 until cellPx) {
                    alpha += pixels[column * cellPx + x, row * cellPx + y].alpha
                }
            }
            mask[row * ICON_DOTS + column] = alpha / (cellPx * cellPx) > 0.18f
        }
    }
    return mask
}
