package com.orbit.music.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

enum class AccentMode(val storageValue: String) {
    MANUAL("manual"),
    DYNAMIC("dynamic"),
    MONOCHROME("monochrome");

    companion object {
        fun fromStorage(value: String?): AccentMode =
            entries.firstOrNull { it.storageValue == value } ?: MANUAL
    }
}

enum class ThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

/**
 * Visual style of the app chrome. Material You ([RECTANGULAR]) is the colour
 * base for every entry; [NOTHING] only swaps icons and the display typeface on
 * top of that same palette, cards and contrasts.
 */
enum class NavBarStyle(val storageValue: String) {
    /** Dense opaque Material You capsule, no blur. */
    RECTANGULAR("rectangular"),

    /** Full-width acrylic panel; blurs what is behind it when the GPU allows. */
    FLUENT("fluent"),

    /** Floating capsule with side margins, glass blur and Material You accent. */
    LIQUID_GLASS("liquid_glass"),

    /** Material You chrome with dot-matrix icons and a matrix display face. */
    NOTHING("nothing");

    companion object {
        fun fromStorage(value: String?): NavBarStyle =
            entries.firstOrNull { it.storageValue == value } ?: LIQUID_GLASS

        /** Maps the pre-5.2 `ak_md3NavBar` switch onto the single-style model. */
        fun fromLegacyMd3(enabled: Boolean?): NavBarStyle? = when (enabled) {
            true -> FLUENT
            false -> LIQUID_GLASS
            null -> null
        }
    }
}

data class ThemePrefs(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Default app accent: soft lavender (readable on both themes, no neon). */
    val accentColor: String = "#C9B8F5",
    val accentLight: String = "#6E5CA8",
    val accentMode: AccentMode = AccentMode.MANUAL,
    val amoled: Boolean = false,
    /** Bottom navigation shape/material; see [NavBarStyle]. */
    val navBarStyle: NavBarStyle = NavBarStyle.LIQUID_GLASS,
    /** Whether bottom navigation tabs are completely hidden. */
    val hideNavTabs: Boolean = false,
    /** Haptic feedback on taps, buttons, toggles and gestures across the app. */
    val uiHaptics: Boolean = true,
    /** Dedicated Pulse Signature Theme: soft lavender accents (#C9B8F5 family). */
    val orbitTheme: Boolean = false,
    val appIcon: AppIcon = AppIcon.DEFAULT,
)

@Singleton
class ThemePreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("ak_themeMode")
        val ACCENT_COLOR = stringPreferencesKey("ak_accent")
        val ACCENT_LIGHT = stringPreferencesKey("ak_accentLight")
        val ACCENT_MODE = stringPreferencesKey("ak_accentMode")
        val AMOLED = booleanPreferencesKey("ak_amoled")
        val NAV_BAR_STYLE = stringPreferencesKey("ak_navBarStyle")
        /** Retired boolean; still read once so upgrading users keep their bar. */
        val LEGACY_MD3_NAV_BAR = booleanPreferencesKey("ak_md3NavBar")
        val HIDE_NAV_TABS = booleanPreferencesKey("ak_hideNavTabs")
        val UI_HAPTICS = booleanPreferencesKey("ak_ui_haptics")
        val ORBIT_THEME = booleanPreferencesKey("ak_orbit_theme")
        /** Retired split off [NavBarStyle]; read once so an old Nothing pick survives. */
        val LEGACY_VISUAL_THEME = stringPreferencesKey("ak_visual_theme")
        val APP_ICON = stringPreferencesKey("ak_app_icon")
    }

    val prefs: Flow<ThemePrefs> = dataStore.data
        .recoverPreferences("ThemePreferences")
        .map { p ->
            ThemePrefs(
                themeMode = ThemeMode.fromStorage(p.readSafely(Keys.THEME_MODE)),
                accentColor = p.readSafely(Keys.ACCENT_COLOR) ?: "#C9B8F5",
                accentLight = p.readSafely(Keys.ACCENT_LIGHT) ?: "#6E5CA8",
                accentMode = AccentMode.fromStorage(p.readSafely(Keys.ACCENT_MODE)),
                amoled = p.readSafely(Keys.AMOLED) ?: false,
                navBarStyle = if (p.readSafely(Keys.LEGACY_VISUAL_THEME) == NavBarStyle.NOTHING.storageValue) {
                    NavBarStyle.NOTHING
                } else {
                    p.readSafely(Keys.NAV_BAR_STYLE)
                        ?.let(NavBarStyle::fromStorage)
                        ?: NavBarStyle.fromLegacyMd3(p.readSafely(Keys.LEGACY_MD3_NAV_BAR))
                        ?: NavBarStyle.LIQUID_GLASS
                },
                hideNavTabs = p.readSafely(Keys.HIDE_NAV_TABS) ?: false,
                uiHaptics = p.readSafely(Keys.UI_HAPTICS) ?: true,
                orbitTheme = p.readSafely(Keys.ORBIT_THEME) ?: false,
                appIcon = AppIcon.fromId(p.readSafely(Keys.APP_ICON)),
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.storageValue }
    }

    suspend fun setManualAccent(color: String, light: String) {
        dataStore.edit {
            it[Keys.ACCENT_COLOR] = color
            it[Keys.ACCENT_LIGHT] = light
            it[Keys.ACCENT_MODE] = AccentMode.MANUAL.storageValue
            it[Keys.ORBIT_THEME] = false
        }
    }

    suspend fun setMode(mode: AccentMode) {
        dataStore.edit {
            it[Keys.ACCENT_MODE] = mode.storageValue
            if (mode == AccentMode.DYNAMIC || mode == AccentMode.MONOCHROME) {
                it[Keys.ORBIT_THEME] = false
            }
        }
    }

    suspend fun setAmoled(enabled: Boolean) {
        dataStore.edit { it[Keys.AMOLED] = enabled }
    }

    suspend fun setNavBarStyle(style: NavBarStyle) {
        dataStore.edit {
            it[Keys.NAV_BAR_STYLE] = style.storageValue
            // Clear the retired split preference so it cannot override this pick
            // when the app is next opened.
            it.remove(Keys.LEGACY_VISUAL_THEME)
        }
    }

    suspend fun setHideNavTabs(enabled: Boolean) {
        dataStore.edit { it[Keys.HIDE_NAV_TABS] = enabled }
    }

    suspend fun setUiHaptics(enabled: Boolean) {
        dataStore.edit { it[Keys.UI_HAPTICS] = enabled }
    }

    suspend fun setOrbitTheme(enabled: Boolean) {
        dataStore.edit {
            it[Keys.ORBIT_THEME] = enabled
            if (enabled) {
                it[Keys.ACCENT_COLOR] = "#C9B8F5"
                it[Keys.ACCENT_LIGHT] = "#C9B8F5"
                it[Keys.ACCENT_MODE] = AccentMode.MANUAL.storageValue
            }
        }
    }

    suspend fun setAppIcon(icon: AppIcon) {
        dataStore.edit { it[Keys.APP_ICON] = icon.id }
    }

    /**
     * One atomic write for an imported visual style. Only the fields the
     * preset actually carries are touched, so a partial preset can never
     * reset unrelated preferences to their defaults.
     */
    suspend fun applyImportedStyle(
        themeMode: ThemeMode?,
        accentColor: String?,
        accentLight: String?,
        accentMode: AccentMode?,
        amoled: Boolean?,
        navBarStyle: NavBarStyle?,
    ) {
        dataStore.edit { p ->
            themeMode?.let { p[Keys.THEME_MODE] = it.storageValue }
            amoled?.let { p[Keys.AMOLED] = it }
            navBarStyle?.let {
                p[Keys.NAV_BAR_STYLE] = it.storageValue
                p.remove(Keys.LEGACY_VISUAL_THEME)
            }
            if (accentColor != null) {
                p[Keys.ACCENT_COLOR] = accentColor
                p[Keys.ACCENT_LIGHT] = accentLight ?: accentColor
                p[Keys.ACCENT_MODE] = (accentMode ?: AccentMode.MANUAL).storageValue
                // A preset that names a concrete accent must win over the
                // signature palette, otherwise the import looks like a no-op.
                p[Keys.ORBIT_THEME] = false
            } else {
                accentMode?.let {
                    p[Keys.ACCENT_MODE] = it.storageValue
                    if (it != AccentMode.MANUAL) p[Keys.ORBIT_THEME] = false
                }
            }
        }
    }
}
