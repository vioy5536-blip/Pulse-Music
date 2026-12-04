package com.pulse.music.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Synchronous snapshot of the last resolved theme background. DataStore is
 * async, so the window would otherwise inherit the platform's default
 * Light/Dark background and flash grey before Compose paints. The repository
 * refreshes this cache on every theme emission; MainActivity reads it before
 * the first content frame.
 */
@Singleton
class StartupThemeCache @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun write(darkBackground: Int, lightBackground: Int, themeMode: ThemeMode) {
        prefs.edit()
            .putInt(KEY_DARK_BG, darkBackground)
            .putInt(KEY_LIGHT_BG, lightBackground)
            .putString(KEY_MODE, themeMode.storageValue)
            .apply()
    }

    /** Effective resolved background for the current system light/dark state. */
    fun backgroundForSystem(systemDark: Boolean): Int {
        val mode = ThemeMode.fromStorage(prefs.getString(KEY_MODE, null))
        val dark = when (mode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> systemDark
        }
        return prefs.getInt(
            if (dark) KEY_DARK_BG else KEY_LIGHT_BG,
            if (dark) DEFAULT_DARK else DEFAULT_LIGHT,
        )
    }

    private companion object {
        const val FILE = "ak_startup_theme"
        const val KEY_DARK_BG = "dark_background"
        const val KEY_LIGHT_BG = "light_background"
        const val KEY_MODE = "theme_mode"

        /** Md3SchemeBuilder.DarkBackground / the M3 light surface default. */
        val DEFAULT_DARK = 0xFF0C0C0E.toInt()
        val DEFAULT_LIGHT = 0xFFFEF7FF.toInt()
    }
}
