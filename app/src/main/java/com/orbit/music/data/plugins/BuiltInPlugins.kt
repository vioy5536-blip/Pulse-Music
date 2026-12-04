package com.orbit.music.data.plugins

import com.orbit.music.data.local.AccentMode
import com.orbit.music.data.local.MiniPlayerArtworkShape
import com.orbit.music.data.local.NavBarStyle
import com.orbit.music.data.local.ThemeMode
import com.orbit.music.data.style.StylePreset

/**
 * Shipped reference plugins. They use only the public plugin contract, so a
 * third-party plugin can be added through the same registry and ServiceLoader
 * without modifying these classes or the base app.
 */
class PulseSignaturePlugin : PulsePlugin {
    override val id = "pulse.signature"
    override val name = "Pulse Signature"
    override val description = "Lavender signature palette with soft mini-player artwork."
    override val version = "1.0.0"

    override fun stylePresets(): List<PluginStylePreset> = listOf(
        PluginStylePreset(
            id = "signature-lavender",
            name = "Pulse Lavender",
            style = StylePreset(
                name = "Pulse Lavender",
                accentColor = "#C9B8F5",
                accentLight = "#6E5CA8",
                accentMode = AccentMode.MANUAL,
                navBarStyle = NavBarStyle.LIQUID_GLASS,
                artworkShape = MiniPlayerArtworkShape.SOFT,
                artworkCornerDp = 12,
            ),
        ),
    )
}

class MidnightAmoledPlugin : PulsePlugin {
    override val id = "pulse.midnight"
    override val name = "Midnight AMOLED"
    override val description = "True-black surfaces, ice-blue accent and circular artwork."
    override val version = "1.0.0"

    override fun stylePresets(): List<PluginStylePreset> = listOf(
        PluginStylePreset(
            id = "midnight-ice",
            name = "Midnight Ice",
            style = StylePreset(
                name = "Midnight Ice",
                themeMode = ThemeMode.DARK,
                accentColor = "#8AB4F8",
                accentLight = "#3B5B92",
                accentMode = AccentMode.MANUAL,
                amoled = true,
                navBarStyle = NavBarStyle.FLUENT,
                artworkShape = MiniPlayerArtworkShape.CIRCLE,
            ),
        ),
    )
}
