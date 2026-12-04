package com.orbit.music.data.plugins

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single read-only registry of the plugins this build can see. It owns
 * discovery and id validation; enablement stays in DataStore
 * (`MiscSettings.disabledPluginIds`) so the UI and playback survive a restart
 * without the registry writing user state itself.
 */
@Singleton
class PluginRegistry @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val loaded: List<PulsePlugin> = PluginLoader.load(context.classLoader)

    /** Plugins as Settings should render them, given the persisted opt-outs. */
    fun describe(disabledIds: Set<String>): List<PluginInfo> = loaded.map { plugin ->
        PluginInfo(
            id = plugin.id,
            name = plugin.name,
            description = plugin.description,
            version = plugin.version,
            hooks = plugin.hooks,
            presets = plugin.stylePresets().takeIf { PluginHook.STYLE_PRESETS in plugin.hooks }.orEmpty(),
            enabled = plugin.id !in disabledIds,
        )
    }

    /** Enabled plugins that contribute to [hook], in registration order. */
    fun pluginsFor(hook: PluginHook, disabledIds: Set<String>): List<PulsePlugin> =
        loaded.filter { hook in it.hooks && it.id !in disabledIds }

    fun preset(pluginId: String, presetId: String, disabledIds: Set<String>): PluginStylePreset? =
        loaded.firstOrNull { it.id == pluginId && it.id !in disabledIds }
            ?.takeIf { PluginHook.STYLE_PRESETS in it.hooks }
            ?.stylePresets()
            ?.firstOrNull { it.id == presetId }
}
