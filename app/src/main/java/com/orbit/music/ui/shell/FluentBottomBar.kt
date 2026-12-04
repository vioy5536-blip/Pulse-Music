package com.orbit.music.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.music.data.local.NavBarStyle
import com.orbit.music.ui.common.ExpressiveMotion
import com.orbit.music.ui.player.collapsingBottomBarContent
import com.orbit.music.ui.theme.Backdrop
import com.orbit.music.ui.theme.Fluent
import com.orbit.music.ui.theme.LocalNavBarStyle
import com.orbit.music.ui.theme.NothingIcon
import com.orbit.music.ui.theme.bottomPanelGlass
import com.orbit.music.ui.theme.fluentTopHairline
import io.github.fletchmckee.liquid.LiquidState

internal enum class MainTab(val labelRes: Int) {
    FEED(com.orbit.music.R.string.nav_feed),
    VIBE(com.orbit.music.R.string.nav_vibe),
    STATS(com.orbit.music.R.string.nav_stats),
    PLAYLISTS(com.orbit.music.R.string.nav_playlists),
    SETTINGS(com.orbit.music.R.string.settings),
}

internal fun MainTab.icon(): ImageVector = when (this) {
    MainTab.FEED -> Icons.Filled.Home
    MainTab.VIBE -> Icons.Filled.AutoAwesome
    MainTab.STATS -> Icons.Filled.Leaderboard
    MainTab.PLAYLISTS -> Icons.AutoMirrored.Filled.QueueMusic
    MainTab.SETTINGS -> Icons.Filled.Settings
}

/**
 * One of the three navigation materials, dispatched from the single
 * [NavBarStyle] preference so no mode can override another.
 */
@Composable
internal fun BottomBar(
    backdrop: Backdrop?,
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    collapseProgress: () -> Float,
    glass: Boolean,
    liquidState: LiquidState?,
    modifier: Modifier = Modifier,
) {
    // One navigation material is dispatched from the saved style; Nothing is
    // the Material You capsule with dot-matrix icons, not a separate theme.
    when (LocalNavBarStyle.current) {
        NavBarStyle.LIQUID_GLASS -> {
            // The refractive rail needs the pager's fletchmckee capture, created
            // by the shell. A null state means this device falls back to the
            // kyant capsule, so glass never turns into a flat bar.
            if (liquidState != null) {
                RefractiveBottomBar(
                    liquidState = liquidState,
                    tabs = tabs,
                    selectedIndex = selectedIndex,
                    onSelect = onSelect,
                    modifier = modifier,
                )
            } else {
                CapsuleBottomBar(
                    backdrop = backdrop,
                    tabs = tabs,
                    selectedIndex = selectedIndex,
                    onSelect = onSelect,
                    glass = glass,
                    modifier = modifier,
                )
            }
        }

        NavBarStyle.RECTANGULAR, NavBarStyle.NOTHING -> CapsuleBottomBar(
            backdrop = backdrop,
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            glass = false,
            materialYou = true,
            modifier = modifier,
        )

        NavBarStyle.FLUENT -> PanelBottomBar(
            backdrop = backdrop,
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            collapseProgress = collapseProgress,
            glass = glass,
            modifier = modifier,
        )
    }
}

/**
 * Full-width pane (Fluent / rectangular): edge to edge, closed by a 1 dp hairline,
 * with the gesture inset painted inside it. The active tab is the only violet mark.
 */
@Composable
private fun PanelBottomBar(
    backdrop: Backdrop?,
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    collapseProgress: () -> Float,
    glass: Boolean,
    modifier: Modifier = Modifier,
) {
    val paneShape = RoundedCornerShape(0.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (glass && backdrop != null) {
                    // Zero-radius CornerBasedShape keeps the glass lens SDF valid.
                    Modifier.bottomPanelGlass(backdrop, paneShape)
                } else {
                    Modifier
                },
            )
            .fluentTopHairline(Fluent.hairlineColor()),
        shape = paneShape,
        color = if (glass) Color.Transparent else Fluent.acrylicColor(),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = 0.dp,
    ) {
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.matchParentSize().background(Fluent.accentWash()))
            Box(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Cutout/landscape insets move the tabs, never the pane edge.
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .height(Fluent.PanelContentHeight)
                        .collapsingBottomBarContent(collapseProgress)
                        .selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        PanelNavItem(
                            label = stringResource(tab.labelRes),
                            icon = tab.icon(),
                            selected = selectedIndex == index,
                            glass = glass,
                            onClick = remember(index) { { onSelect(index) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.PanelNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    glass: Boolean,
    onClick: () -> Unit,
) {
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
        },
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "panelNavContent",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        },
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "panelNavLabel",
    )
    val indicatorColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (glass) 0.35f else 1f)
        } else {
            Color.Transparent
        },
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "panelNavIndicator",
    )
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = androidx.compose.material3.ripple(bounded = true),
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .height(30.dp)
                .width(48.dp)
                .clip(Fluent.IndicatorShape)
                .background(indicatorColor),
            contentAlignment = Alignment.Center,
        ) {
            NothingIcon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The 5.2.0 signature rail: a refractive Liquid Glass lens that follows the
 * finger and snaps between tabs. Restored from the pre-Fluent build so the
 * "Liquid Glass" toggle actually selects glass navigation again.
 */
@Composable
private fun RefractiveBottomBar(
    liquidState: LiquidState,
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = tabs.map { tab ->
        LiquidNavigationItem(stringResource(tab.labelRes), tab.icon())
    }
    LiquidNavigationBar(
        liquidState = liquidState,
        items = items,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        onScrubSelect = onSelect,
        modifier = modifier,
        style = LiquidNavigationStyle.Tabs,
    )
}

/**
 * Floating capsule: side margins, air above and below it, and a compact
 * icon row where only the active tab expands into its label. Material You uses
 * the wallpaper-owned dense surface with Material roles; Liquid uses the same
 * capsule as the pre-Android-13 glass fallback.
 */
@Composable
private fun CapsuleBottomBar(
    backdrop: Backdrop?,
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    glass: Boolean,
    materialYou: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val capsuleShape: Shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            )
            .padding(
                start = Fluent.CapsuleSideMargin,
                end = Fluent.CapsuleSideMargin,
                top = if (materialYou) Fluent.CapsuleTopMargin else 0.dp,
                bottom = Fluent.CapsuleBottomMargin,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = capsuleShape,
            color = when {
                glass -> Color.Transparent
                materialYou -> Fluent.densePaneColor()
                else -> Fluent.acrylicColor()
            },
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            tonalElevation = 0.dp,
            shadowElevation = if (glass) 0.dp else 10.dp,
            border = if (glass) null else BorderStroke(Fluent.Hairline, Fluent.hairlineColor()),
            modifier = Modifier
                .fillMaxWidth()
                .height(Fluent.PanelContentHeight)
                .then(
                    if (glass && backdrop != null) {
                        Modifier.bottomPanelGlass(backdrop, capsuleShape)
                    } else {
                        Modifier
                    },
                ),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    // Material You is one flat fill: the violet accent wash was a
                    // second gradient layer over the dense pane and made the
                    // capsule two-toned. Liquid keeps the wash under its glass.
                    .then(if (materialYou) Modifier else Modifier.background(Fluent.accentWash())),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp)
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        CapsuleNavItem(
                            label = stringResource(tab.labelRes),
                            icon = tab.icon(),
                            selected = selectedIndex == index,
                            materialYou = materialYou,
                            onClick = remember(index) { { onSelect(index) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CapsuleNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    materialYou: Boolean,
    onClick: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            if (materialYou) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f)
            }
        } else {
            Color.Transparent
        },
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "capsuleNavContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            if (materialYou) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            }
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "capsuleNavContent",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected && materialYou) {
            MaterialTheme.colorScheme.onSurface
        } else {
            contentColor
        },
        animationSpec = ExpressiveMotion.effectsDefault(),
        label = "capsuleNavLabel",
    )
    val pillShape: Shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(pillShape)
            .background(containerColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = androidx.compose.material3.ripple(bounded = true),
                onClick = onClick,
            )
            .padding(horizontal = if (selected) 14.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        NothingIcon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(22.dp))
        AnimatedVisibility(
            visible = selected,
            enter = fadeIn(animationSpec = ExpressiveMotion.effectsDefault()) +
                expandHorizontally(animationSpec = ExpressiveMotion.spatialDefault(), expandFrom = Alignment.Start),
            exit = fadeOut(animationSpec = ExpressiveMotion.effectsDefault()) +
                shrinkHorizontally(animationSpec = ExpressiveMotion.spatialDefault(), shrinkTowards = Alignment.Start),
        ) {
            Text(
                text = label,
                modifier = Modifier.padding(start = 7.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = labelColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
