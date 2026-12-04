package com.pulse.music.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.highlight.Highlight
import com.pulse.music.data.local.NavBarStyle

/**
 * Fluent Design tokens for the persistent chrome (bottom panel, mini player).
 *
 * The pane stays a neutral acrylic/Mica surface; the Pulse violet
 * ([MaterialTheme.colorScheme.primary]) is spent only on meaning: the active
 * tab, playback progress and the play control.
 */
object Fluent {
    val Hairline: Dp = 1.dp

    val PanelContentHeight: Dp = 64.dp
    val MiniPlayerHeight: Dp = 68.dp
    val MiniPlayerCompactHeight: Dp = 56.dp
    val MiniPlayerArtwork: Dp = 44.dp
    val MiniPlayerArtworkCompact: Dp = 34.dp
    val MiniPlayerArtworkCorner: Dp = 8.dp
    val ControlSize: Dp = 40.dp

    /** Air between the floating capsule and the gesture area. */
    val CapsuleBottomMargin: Dp = 10.dp
    /** Air between the floating Material You capsule and the mini player. */
    val CapsuleTopMargin: Dp = 8.dp
    /** Side inset of the floating capsule and of the card above it. */
    val CapsuleSideMargin: Dp = 16.dp

    val IndicatorShape = RoundedCornerShape(10.dp)
    val ItemShape = RoundedCornerShape(8.dp)

    /** Acrylic fill: a translucent neutral pane over the content behind it. */
    @Composable
    fun acrylicColor(): Color =
        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f)

    /** Dense fill for [NavBarStyle.RECTANGULAR]: no show-through at all. */
    @Composable
    fun densePaneColor(): Color = MaterialTheme.colorScheme.surfaceContainer

    /** 1 dp separator; low contrast so it reads as a hairline, not a border. */
    @Composable
    fun hairlineColor(): Color =
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)

    /** Mica-style violet wash that ties the pane to the Pulse accent. */
    @Composable
    fun accentWash(): Brush = Brush.verticalGradient(
        listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.07f), Color.Transparent),
    )

    /**
     * Height of the navigation pane below the mini player, including the gesture
     * inset and, for the floating capsule, the air underneath it.
     */
    @Composable
    fun navPaneHeight(visible: Boolean): Dp {
        if (!visible) return 0.dp
        val inset = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
        // Material You floats a capsule with air above and below it. The
        // refractive rail adds 8 dp above and below its 64 dp content. Fluent
        // is an edge-to-edge panel. Nothing reuses the Material You capsule.
        val lift = when (LocalNavBarStyle.current) {
            NavBarStyle.RECTANGULAR, NavBarStyle.NOTHING ->
                CapsuleTopMargin + CapsuleBottomMargin
            NavBarStyle.LIQUID_GLASS -> 16.dp
            NavBarStyle.FLUENT -> 0.dp
        }
        return PanelContentHeight + inset + lift
    }
}

/**
 * True when the Liquid style renders the fletchmckee refractive rail instead of
 * the kyant capsule: Android 13+ (runtime shaders) on a GPU-backed device.
 * Single source of truth for the bar renderer, its pager capture and the height
 * reserved above it, so a style switch cannot leave a mismatched rail.
 */
@Composable
fun isRefractiveNavEnabled(): Boolean =
    LocalNavBarStyle.current == NavBarStyle.LIQUID_GLASS &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        isDeviceGlassCapable()

/**
 * Glass is a property of the chosen navigation material: Liquid and Fluent
 * always blur, the dense Material You bar never does. There is no second
 * switch that can contradict the selected style.
 */
@Composable
fun isNavGlassEnabled(): Boolean =
    LocalNavBarStyle.current != NavBarStyle.RECTANGULAR &&
        LocalNavBarStyle.current != NavBarStyle.NOTHING &&
        isDeviceGlassCapable()

/**
 * True for the dense Material You navigation material. Controls paint one
 * opaque theme fill there instead of a translucent veil, so the wallpaper
 * palette keeps deciding the colour and the text/icon contrast with it.
 * Nothing is the same material with dot-matrix icons.
 */
@Composable
fun isMaterialYouNav(): Boolean =
    LocalNavBarStyle.current == NavBarStyle.RECTANGULAR ||
        LocalNavBarStyle.current == NavBarStyle.NOTHING

/** Captures content for [bottomPanelGlass] without the app-wide glass toggle. */
@Composable
fun Modifier.panelGlassSource(backdrop: LayerBackdrop?): Modifier {
    if (backdrop == null || !isDeviceGlassCapable()) return this
    return this.layerBackdropCompat(backdrop)
}

/**
 * Glass material for the bottom panel. Unlike [liquidGlass] it does not consult
 * a separate app-wide switch: the selected [NavBarStyle] is the source of truth.
 */
@Composable
fun Modifier.bottomPanelGlass(
    backdrop: Backdrop,
    shape: Shape,
    interactive: Boolean = false,
): Modifier {
    if (!isDeviceGlassCapable()) {
        return this
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f))
    }
    val interaction = rememberGlassInteraction()
    return this.drawInteractiveGlass(
        isDark = LocalIsDarkTheme.current,
        backdrop = backdrop,
        luminanceAnimation = 0.5f,
        shape = shape,
        interaction = if (interactive) interaction else null,
        highlight = Highlight.Default,
        // Panels carry labels, so the frost has to win over busy content behind
        // it: a heavier scrim than the small floating controls use.
        minScrim = 0.50f,
        maxScrim = 0.74f,
    )
}

/** Draws a [height]-tall hairline along the top edge, over the pane's content. */
fun Modifier.fluentTopHairline(
    color: Color,
    height: Dp = Fluent.Hairline,
): Modifier = drawWithContent {
    drawContent()
    drawRect(color, size = Size(size.width, height.toPx()))
}
