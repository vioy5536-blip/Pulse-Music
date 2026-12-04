package com.orbit.music.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.orbit.music.data.local.MiniPlayerArtworkShape
import com.orbit.music.ui.common.ExpressiveSilhouette
import com.orbit.music.ui.common.SilhouetteShape

/** Stateless clip outlines, created once and shared by every preview/player. */
private val miniPlayerSilhouetteShapes: Map<ExpressiveSilhouette, Shape> by lazy {
    ExpressiveSilhouette.entries.associateWith { SilhouetteShape(it) }
}

/**
 * Single mapping from the saved mini-player artwork setting to a Compose
 * [Shape]. Used by the live player and by the Settings preview so the two can
 * never disagree about what "soft", "cookie" or "custom" means.
 */
fun miniPlayerArtworkShape(shape: MiniPlayerArtworkShape, cornerDp: Int): Shape = when (shape) {
    MiniPlayerArtworkShape.ROUNDED_SQUARE -> RoundedCornerShape(14.dp)
    MiniPlayerArtworkShape.CIRCLE -> CircleShape
    MiniPlayerArtworkShape.SQUARE -> RoundedCornerShape(0.dp)
    MiniPlayerArtworkShape.SOFT -> RoundedCornerShape(percent = 38)
    MiniPlayerArtworkShape.CUSTOM -> RoundedCornerShape(cornerDp.coerceIn(0, 24).dp)
    MiniPlayerArtworkShape.COOKIE -> miniPlayerSilhouetteShapes.getValue(ExpressiveSilhouette.COOKIE)
    MiniPlayerArtworkShape.CLOVER -> miniPlayerSilhouetteShapes.getValue(ExpressiveSilhouette.CLOVER)
    MiniPlayerArtworkShape.SUN -> miniPlayerSilhouetteShapes.getValue(ExpressiveSilhouette.SUN)
    MiniPlayerArtworkShape.PENTAGON -> miniPlayerSilhouetteShapes.getValue(ExpressiveSilhouette.PENTAGON)
    MiniPlayerArtworkShape.HEXAGON -> miniPlayerSilhouetteShapes.getValue(ExpressiveSilhouette.HEXAGON)
    MiniPlayerArtworkShape.HEART -> miniPlayerSilhouetteShapes.getValue(ExpressiveSilhouette.HEART)
}


/** app.css: --radius: 20px; --radius-sm: 12px; --radius-xs: 8px */
val OrbitShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Beyond Material3's standard 5-step Shapes() scale — for hero-style
 *  containers (the Home stats card) that should read as a single, large,
 *  continuous surface rather than a boxy web-style card. */
val ExpressiveHeroShape = RoundedCornerShape(32.dp)
val ExpressivePillShape = RoundedCornerShape(percent = 50)
val HeroInnerShape = RoundedCornerShape(24.dp)
val StatPillShape = RoundedCornerShape(16.dp)
val ListContainerShape = RoundedCornerShape(28.dp)
val BadgePillShape = RoundedCornerShape(percent = 50)
val NowPlayingCardShape = RoundedCornerShape(18.dp)
val TrackRowShape = RoundedCornerShape(16.dp)
val ArtworkShape = RoundedCornerShape(12.dp)

/**
 * Material 3 Expressive 10-step corner scale primitives.
 */
object M3ExpressiveShape {
    val None = RoundedCornerShape(0.dp)
    val ExtraSmall = RoundedCornerShape(4.dp)
    val Small = RoundedCornerShape(8.dp)
    val Medium = RoundedCornerShape(12.dp)
    val Large = RoundedCornerShape(16.dp)
    val LargeIncreased = RoundedCornerShape(20.dp)
    val ExtraLarge = RoundedCornerShape(28.dp)
    val ExtraLargeIncreased = RoundedCornerShape(32.dp)
    val ExtraExtraLarge = RoundedCornerShape(48.dp)
    val Full = RoundedCornerShape(percent = 50)

    // Asymmetric shapes for connected components (e.g. ConnectedButtonGroup)
    val GroupLeft = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 4.dp, bottomEnd = 4.dp)
    val GroupMiddle = RoundedCornerShape(4.dp)
    val GroupRight = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 20.dp, bottomEnd = 20.dp)
    val GroupSingle = RoundedCornerShape(20.dp)
}
