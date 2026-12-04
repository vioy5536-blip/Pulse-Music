package com.orbit.music.ui.player

import androidx.compose.material3.Icon
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbit.music.ui.common.ExpressiveMotion
import com.orbit.music.ui.theme.LiquidGlassPreset
import com.orbit.music.ui.theme.LiquidGlassSurface
import com.orbit.music.ui.theme.LocalLiquidGlass
import com.orbit.music.ui.theme.isMaterialYouNav
import com.orbit.music.ui.theme.liquidGlassChrome
import com.orbit.music.ui.theme.liquidGlassContainerColor

private val LikedColor = Color(0xFFE91E63) // Vibrant pink-red
private val UnlikedColor = Color.White.copy(alpha = 0.85f)
private val LikedBg = Color.White.copy(alpha = 0.92f)
private val UnlikedBg = Color.White.copy(alpha = 0.14f)

@Composable
internal fun PlayerLikeButton(
    liked: Boolean,
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = ExpressiveMotion.spatialFast(),
        label = "heartPress",
    )

    // Spring pop on like transition:
    val heartPopScale = remember { Animatable(1f) }
    LaunchedEffect(liked) {
        if (liked) {
            heartPopScale.snapTo(0.35f)
            heartPopScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.45f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        } else {
            heartPopScale.snapTo(1f)
        }
    }

    val fillProgress by animateFloatAsState(
        targetValue = if (liked) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "heartFill",
    )
    // Show/hide flip at the ends of the 220 ms fill. Reading the animated
    // float itself in composition recomposed both icons every frame.
    val showUnlikedHeart by remember { derivedStateOf { fillProgress < 1f } }
    val showLikedHeart by remember { derivedStateOf { fillProgress > 0f } }

    // Material You paints the heart as one opaque tonal fill whose on* role
    // carries the icon; the glass player keeps the white veil + pink accent.
    val material = isMaterialYouNav()
    val likedBg = if (material) MaterialTheme.colorScheme.primary else LikedBg
    val likedFg = if (material) MaterialTheme.colorScheme.onPrimary else LikedColor
    val unlikedBg = if (material) MaterialTheme.colorScheme.surfaceContainerHigh else UnlikedBg
    val unlikedFg = if (material) MaterialTheme.colorScheme.onSurfaceVariant else UnlikedColor

    val background by animateColorAsState(
        targetValue = if (liked) likedBg else unlikedBg,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "heartBackground",
    )

    val foreground by animateColorAsState(
        targetValue = if (liked) likedFg else unlikedFg,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "heartForeground",
    )

    LiquidGlassSurface(
        glassModifier = Modifier.liquidGlassChrome(
            CircleShape,
            LocalLiquidGlass.current,
            LiquidGlassPreset.PlayerControls,
            interactionSource = interaction,
        ),
        onClick = onClick,
        interactionSource = interaction,
        shape = CircleShape,
        color = liquidGlassContainerColor(background),
        contentColor = foreground,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .size(size)
            .semantics {
                selected = liked
                contentDescription = if (liked) "Unlike song" else "Like song"
            }
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
    ) {
        val iconSize = size * 0.52f
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (showUnlikedHeart) {
                Icon(
                    imageVector = Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = unlikedFg,
                    modifier = Modifier
                        .size(iconSize)
                        .graphicsLayer {
                            alpha = (1f - fillProgress).coerceIn(0f, 1f)
                            val s = (1f - 0.2f * fillProgress).coerceIn(0.8f, 1f)
                            scaleX = s
                            scaleY = s
                        },
                )
            }
            if (showLikedHeart) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = likedFg,
                    modifier = Modifier
                        .size(iconSize)
                        .graphicsLayer {
                            alpha = fillProgress.coerceIn(0f, 1f)
                            val s = if (liked) heartPopScale.value else (0.8f + 0.2f * fillProgress)
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        }
    }
}
