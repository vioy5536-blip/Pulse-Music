package com.orbit.music.data.plugins

import com.orbit.music.data.style.StylePreset

/**
 * Hooks a plugin can extend. The registry only exposes a hook's data when the
 * plugin is enabled, so an unknown third-party plugin can add UI customization
 * without touching the base app's theme pipeline.
 *
 * New hooks are additive: existing plugins that do not declare them keep
 * working, and the base app simply asks the registry for whatever it supports.
 */
enum class PluginHook {
    /** Contributes complete, validated style presets (colors, bar, artwork). */
    STYLE_PRESETS,
}

/** A style preset contributed by a plugin. */
data class PluginStylePreset(
    val id: String,
    val name: String,
    val style: StylePreset,
)

/**
 * Public plugin contract. Implementations must be side-effect free at
 * construction time; the registry calls [stylePresets] only when the user
 * applies a preset.
 */
interface PulsePlugin {
    /** Registry rejects plugins built against a newer contract. */
    val apiVersion: Int get() = API_VERSION

    /** Stable, lowercase id (`pulse.signature`). Used for persistence. */
    val id: String
    val name: String
    val description: String
    val version: String

    val hooks: Set<PluginHook> get() = setOf(PluginHook.STYLE_PRESETS)

    fun stylePresets(): List<PluginStylePreset> = emptyList()

    companion object {
        const val API_VERSION = 1
    }
}

/** What Settings renders for one registered plugin. */
data class PluginInfo(
    val id: String,
    val name: String,
    val description: String,
    val version: String,
    val hooks: Set<PluginHook>,
    val presets: List<PluginStylePreset>,
    val enabled: Boolean,
)
