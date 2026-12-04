package com.pulse.music.data.plugins

import android.util.Log
import java.util.ServiceLoader

/**
 * Discovers plugins in two independent ways:
 *
 * 1. `ServiceLoader` over `META-INF/services/...PulsePlugin`, which lets an
 *    APK variant or a future feature module add a plugin without editing this
 *    file.
 * 2. The compiled-in reference plugins, so discovery still works on builds
 *    where shrinkers strip service descriptors.
 *
 * Invalid ids, duplicate ids and plugins built against a newer API are
 * dropped with a log line instead of crashing the app.
 */
object PluginLoader {
    private const val TAG = "PulsePlugins"
    private val ID_PATTERN = Regex("^[a-z0-9](?:[a-z0-9._-]{1,62}[a-z0-9])$")

    fun load(classLoader: ClassLoader): List<PulsePlugin> {
        val discovered = runCatching {
            ServiceLoader.load(PulsePlugin::class.java, classLoader).toList()
        }.getOrElse { error ->
            Log.w(TAG, "ServiceLoader discovery unavailable", error)
            emptyList()
        }
        return sanitize(discovered + BuiltInPluginCatalog.all())
    }

    private fun sanitize(plugins: List<PulsePlugin>): List<PulsePlugin> {
        val seen = mutableSetOf<String>()
        return plugins.filter { plugin ->
            when {
                plugin.apiVersion != PulsePlugin.API_VERSION -> {
                    Log.w(TAG, "Skipping ${plugin.id}: API ${plugin.apiVersion} != ${PulsePlugin.API_VERSION}")
                    false
                }
                !ID_PATTERN.matches(plugin.id) -> {
                    Log.w(TAG, "Skipping plugin with invalid id '${plugin.id}'")
                    false
                }
                !seen.add(plugin.id) -> false
                else -> true
            }
        }
    }
}

internal object BuiltInPluginCatalog {
    fun all(): List<PulsePlugin> = listOf(PulseSignaturePlugin(), MidnightAmoledPlugin())
}
