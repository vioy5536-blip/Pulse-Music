package com.pulse.music.ui.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The five silhouettes from the reference, in order: a ten-wave cookie/sun,
 * a rounded pentagon with gently convex sides, a vertical oval, a four-lobed
 * M3 clover and a squircle. All of them are star-shaped polar silhouettes from
 * [ExpressiveSilhouette], so their radii can be interpolated directly.
 */
private val LoaderCycle = listOf(
    ExpressiveSilhouette.SUN,
    ExpressiveSilhouette.PENTAGON,
    ExpressiveSilhouette.OVAL,
    ExpressiveSilhouette.CLOVER,
    ExpressiveSilhouette.SQUIRCLE,
)

/** Unit-radius tables for the loader cycle, built once for the whole process. */
private val LoaderTables: List<FloatArray> by lazy {
    LoaderCycle.map(::silhouetteRadiusTable)
}

/** Start on the squircle so the launch screen does not open on a star-like sun. */
private val LoaderStartIndex: Float =
    LoaderCycle.indexOf(ExpressiveSilhouette.SQUIRCLE).toFloat()

/** Precomputed unit-circle samples: no trig inside the per-frame loop. */
private val LoaderUnitCircle: FloatArray by lazy {
    FloatArray(LOADER_SAMPLES * 2) { index ->
        val angle = (index / 2) * TAU / LOADER_SAMPLES
        if (index % 2 == 0) cos(angle) else sin(angle)
    }
}

private const val LOADER_SAMPLES = 120
private const val TAU = 2f * PI.toFloat()

/** 360 ms morph + 80 ms hold = a brisk 440 ms step. */
private const val LOADER_MORPH_MS = 360f
private const val LOADER_STEP_MS = 440f

/** Energetic lean while the shape changes, still short of a fast spin. */
private const val LOADER_MAX_TILT_DEGREES = 36f

/**
 * Compact Material 3 Expressive loader: a small tonal slot holding a filled
 * silhouette that morphs through the reference shapes with an energetic lean.
 * Each step is 360 ms of FastOutSlowIn morph plus an 80 ms rest, and the lean
 * eases back to zero at the end of every morph so the loop never snaps.
 *
 * The animation value is read only in the draw lambda, the shape tables and
 * unit circle are process-wide, and the outline [Path]/point buffers live in
 * `remember` — a frame never allocates or recomposes surrounding UI.
 */
@Composable
fun MorphingShapeLoader(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 2.dp,
) {
    val count = LoaderTables.size
    val morph = rememberAmbientFloat(
        initialValue = LoaderStartIndex,
        targetValue = LoaderStartIndex + count,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (count * LOADER_STEP_MS).toInt(),
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "loaderShapeMorph",
    )
    // Reused every frame: path, point buffer and the slot's ring stroke.
    val path = remember { Path() }
    val points = remember { FloatArray(LOADER_SAMPLES * 2) }
    val density = LocalDensity.current
    val diameterPx = with(density) { size.toPx() }
    val strokePx = with(density) { strokeWidth.toPx() }
    val ringWidth = strokePx.coerceIn(0.5f, (diameterPx * 0.25f).coerceAtLeast(0.5f))
    val ringStroke = remember(ringWidth) { Stroke(width = ringWidth) }

    Canvas(modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        if (radius <= 0.5f) return@Canvas

        val morphValue = morph.value
        val step = morphValue % count
        val index = step.toInt().coerceIn(0, count - 1)
        val next = (index + 1) % count
        val local = step - index
        // Morph for the first 360 ms, then hold the finished silhouette for 80 ms.
        val morphFraction = (local * LOADER_STEP_MS / LOADER_MORPH_MS).coerceIn(0f, 1f)
        val eased = FastOutSlowInEasing.transform(morphFraction)
        val from = LoaderTables[index]
        val to = LoaderTables[next]

        drawCircle(color = color.copy(alpha = 0.12f), radius = radius)
        drawCircle(
            color = color.copy(alpha = 0.20f),
            radius = radius - ringWidth / 2f,
            style = ringStroke,
        )

        val shapeScale = radius * 0.64f
        for (i in 0 until LOADER_SAMPLES) {
            val shapeRadius = (from[i] + (to[i] - from[i]) * eased) * shapeScale
            points[i * 2] = center.x + LoaderUnitCircle[i * 2] * shapeRadius
            points[i * 2 + 1] = center.y + LoaderUnitCircle[i * 2 + 1] * shapeRadius
        }
        // Quadratic smoothing through edge midpoints rounds every vertex,
        // dip and ray, so no sharp corner survives the morph.
        path.reset()
        path.moveTo(
            (points[(LOADER_SAMPLES - 1) * 2] + points[0]) / 2f,
            (points[(LOADER_SAMPLES - 1) * 2 + 1] + points[1]) / 2f,
        )
        for (i in 0 until LOADER_SAMPLES) {
            val j = (i + 1) % LOADER_SAMPLES
            val cx = points[i * 2]
            val cy = points[i * 2 + 1]
            path.quadraticBezierTo(
                cx,
                cy,
                (cx + points[j * 2]) / 2f,
                (cy + points[j * 2 + 1]) / 2f,
            )
        }
        path.close()
        // 0° → 36° → 0° inside each morph: a lively lean, never a fast spin.
        val tilt = LOADER_MAX_TILT_DEGREES * sin(PI.toFloat() * eased)
        rotate(degrees = tilt, pivot = center) {
            drawPath(path, color)
        }
    }
}
