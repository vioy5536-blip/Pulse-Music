package com.pulse.music.ui.common

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared silhouettes for the loading morph and the mini-player cover. Every
 * polar shape is star-shaped around its centre, so it is described by one
 * radius per angle; that keeps a morphed outline free of self-intersections
 * and lets the same geometry feed both a clip [Shape] and the loader canvas.
 */
enum class ExpressiveSilhouette {
    OVAL,
    SQUIRCLE,
    PENTAGON,
    HEXAGON,
    COOKIE,
    CLOVER,
    SUN,
    HEART,
}

/** Angular samples per silhouette. 120 divides evenly by 4, 5, 6, 8, 10 and 12. */
private const val SILHOUETTE_SAMPLES = 120
private const val TAU = 2f * PI.toFloat()

/**
 * Unit-radius tables for every polar silhouette, built once per process and
 * shared by the loader and the mini-player shapes.
 */
private val SilhouetteRadiusTables: Map<ExpressiveSilhouette, FloatArray> by lazy {
    ExpressiveSilhouette.entries
        .filter { it != ExpressiveSilhouette.HEART }
        .associateWith { shape ->
            val raw = FloatArray(SILHOUETTE_SAMPLES) { index ->
                silhouetteRadius(shape, index * TAU / SILHOUETTE_SAMPLES)
            }
            val peak = raw.max().coerceAtLeast(0.0001f)
            FloatArray(SILHOUETTE_SAMPLES) { index -> raw[index] / peak }
        }
}

internal fun silhouetteRadiusTable(shape: ExpressiveSilhouette): FloatArray =
    SilhouetteRadiusTables[shape] ?: error("$shape has no polar radius table")

/** Regular polygon pointing up, with optionally convex (bulging) edges. */
private fun polygonRadius(sides: Int, angle: Float, edgeBulge: Float = 0f): Float {
    val period = TAU / sides
    val normal = PI.toFloat() / 2f + PI.toFloat() / sides
    var delta = (angle - normal) % period
    if (delta < -period / 2f) delta += period
    if (delta > period / 2f) delta -= period
    val base = cos(PI.toFloat() / sides) / cos(delta).coerceAtLeast(0.01f)
    if (edgeBulge <= 0f) return base
    // 0 at a vertex, 1 at the middle of an edge: bow each side outward.
    val fromEdgeMiddle = abs(delta) / (period / 2f)
    return base * (1f + edgeBulge * (1f - fromEdgeMiddle * fromEdgeMiddle))
}

private fun superellipse(cosine: Float, sine: Float, exponent: Float): Float {
    val value = abs(cosine).pow(exponent) + abs(sine).pow(exponent)
    return if (value < 0.0001f) 1f else value.pow(-1f / exponent)
}

private fun silhouetteRadius(shape: ExpressiveSilhouette, angle: Float): Float {
    return when (shape) {
        // Vertical elongated oval with a slight permanent lean.
        ExpressiveSilhouette.OVAL -> {
            val a = angle - 0.12f
            val ca = cos(a)
            val sa = sin(a)
            1f / sqrt(ca * ca / (0.66f * 0.66f) + sa * sa)
        }
        // Squircle: square with ~32% corner rounding, leaning a few degrees.
        ExpressiveSilhouette.SQUIRCLE -> {
            val a = angle - 0.14f
            superellipse(cos(a), sin(a), 4f)
        }
        // Puffy pentagon with large vertex rounding and gently convex sides.
        ExpressiveSilhouette.PENTAGON -> polygonRadius(5, angle, edgeBulge = 0.06f)
        ExpressiveSilhouette.HEXAGON -> polygonRadius(6, angle, edgeBulge = 0.04f)
        // Cookie: a round disc with very shallow scalloped bites.
        ExpressiveSilhouette.COOKIE -> 0.90f + 0.05f * cos(10f * angle)
        // Puffy Material 3 clover rotated into an "×": four broad, round lobes
        // on the diagonals (45/135/225/315°) with soft concave dips on the axes
        // (0/90/180/270°). |cos 2θ|^2.5 keeps each lobe wide and gently domed —
        // no thin rays — while the dip bottoms out at 66% of the lobe radius,
        // so the centre stays one dense, chubby mass instead of a thin plus.
        ExpressiveSilhouette.CLOVER -> {
            val lobe = abs(cos(2f * angle))
            1f - 0.34f * lobe.pow(2.5f)
        }
        // Sun / gear: ten soft, rounded waves around a disc.
        ExpressiveSilhouette.SUN -> 0.78f + 0.18f * cos(10f * angle)
        // Heart is not a polar silhouette: it is built from cubic segments.
        ExpressiveSilhouette.HEART -> error("Heart has no polar radius")
    }.coerceIn(0.1f, 1.3f)
}

/** Builds a smoothed, filled outline that fits inside [size]. */
internal fun buildSilhouettePath(
    shape: ExpressiveSilhouette,
    size: Size,
): Path {
    if (size.width <= 0f || size.height <= 0f) return Path()
    return if (shape == ExpressiveSilhouette.HEART) {
        buildHeartPath(size)
    } else {
        buildPolarPath(shape, size)
    }
}

private fun buildPolarPath(shape: ExpressiveSilhouette, size: Size): Path {
    val table = silhouetteRadiusTable(shape)
    val cx = size.width / 2f
    val cy = size.height / 2f
    // The clover's lobes reach the unit radius like every other silhouette, so
    // the same 4% margin keeps it inside the box (0.92 * 0.5 = 0.46).
    val radius = min(size.width, size.height) / 2f *
        if (shape == ExpressiveSilhouette.CLOVER) 0.92f else 1f
    val xs = FloatArray(SILHOUETTE_SAMPLES)
    val ys = FloatArray(SILHOUETTE_SAMPLES)
    for (i in 0 until SILHOUETTE_SAMPLES) {
        val angle = i * TAU / SILHOUETTE_SAMPLES
        val r = table[i] * radius
        xs[i] = cx + cos(angle) * r
        ys[i] = cy + sin(angle) * r
    }
    val path = Path()
    path.moveTo(
        (xs[SILHOUETTE_SAMPLES - 1] + xs[0]) / 2f,
        (ys[SILHOUETTE_SAMPLES - 1] + ys[0]) / 2f,
    )
    for (i in 0 until SILHOUETTE_SAMPLES) {
        val j = (i + 1) % SILHOUETTE_SAMPLES
        path.quadraticBezierTo(
            xs[i],
            ys[i],
            (xs[i] + xs[j]) / 2f,
            (ys[i] + ys[j]) / 2f,
        )
    }
    path.close()
    return path
}

private fun buildHeartPath(size: Size): Path {
    val w = size.width
    val h = size.height
    return Path().apply {
        moveTo(0.50f * w, 0.93f * h)
        cubicTo(0.10f * w, 0.60f * h, 0.04f * w, 0.34f * h, 0.16f * w, 0.20f * h)
        cubicTo(0.30f * w, 0.02f * h, 0.46f * w, 0.08f * h, 0.50f * w, 0.24f * h)
        cubicTo(0.54f * w, 0.08f * h, 0.70f * w, 0.02f * h, 0.84f * w, 0.20f * h)
        cubicTo(0.96f * w, 0.34f * h, 0.90f * w, 0.60f * h, 0.50f * w, 0.93f * h)
        close()
    }
}

/** Clip outline for a mini-player cover, using the shared silhouette geometry. */
class SilhouetteShape(
    private val silhouette: ExpressiveSilhouette,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Generic(buildSilhouettePath(silhouette, size))
}
