package com.orbit.music.ui.navigation

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.toMutablePreferences
import com.orbit.music.data.local.NavBarStyle
import com.orbit.music.data.local.ThemeMode
import com.orbit.music.data.local.ThemePreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationAppearancePreferencesTest {
    @Test
    fun navigationStyleDefaultsToLiquidGlassAndPersistsEachMode() = runTest {
        val store = MemoryPreferences()
        val preferences = ThemePreferences(store)
        assertEquals(NavBarStyle.LIQUID_GLASS, preferences.prefs.first().navBarStyle)

        preferences.setNavBarStyle(NavBarStyle.LIQUID_GLASS)

        assertEquals(
            "liquid_glass",
            store.data.first()[stringPreferencesKey("ak_navBarStyle")],
        )
        // A fresh consumer must read the saved mode, not a local switch state.
        assertEquals(NavBarStyle.LIQUID_GLASS, ThemePreferences(store).prefs.first().navBarStyle)

        preferences.setNavBarStyle(NavBarStyle.RECTANGULAR)
        assertEquals(NavBarStyle.RECTANGULAR, ThemePreferences(store).prefs.first().navBarStyle)
    }

    @Test
    fun legacyMaterial3SwitchStillSelectsTheFullWidthBar() = runTest {
        val store = MemoryPreferences()
        store.updateData {
            it.toMutablePreferences().apply {
                this[androidx.datastore.preferences.core.booleanPreferencesKey("ak_md3NavBar")] = true
            }
        }

        assertEquals(NavBarStyle.FLUENT, ThemePreferences(store).prefs.first().navBarStyle)
    }

    @Test
    fun paletteChangesDoNotResetTheNavigationStyle() = runTest {
        val preferences = ThemePreferences(MemoryPreferences())
        preferences.setNavBarStyle(NavBarStyle.LIQUID_GLASS)
        preferences.setThemeMode(ThemeMode.DARK)
        preferences.setManualAccent("#2196C6", "#60C6FF")

        val saved = preferences.prefs.first()
        assertEquals(NavBarStyle.LIQUID_GLASS, saved.navBarStyle)
        assertEquals(ThemeMode.DARK, saved.themeMode)
    }

    @Test
    fun hidingNavigationPreservesItsSelectedStyle() = runTest {
        val preferences = ThemePreferences(MemoryPreferences())
        preferences.setNavBarStyle(NavBarStyle.LIQUID_GLASS)
        preferences.setHideNavTabs(true)
        assertEquals(NavBarStyle.LIQUID_GLASS, preferences.prefs.first().navBarStyle)
        assertTrue(preferences.prefs.first().hideNavTabs)

        preferences.setHideNavTabs(false)
        assertEquals(NavBarStyle.LIQUID_GLASS, preferences.prefs.first().navBarStyle)
        assertFalse(preferences.prefs.first().hideNavTabs)
    }

    /** Exercises the real ThemePreferences mapping/edit code without Android I/O. */
    private class MemoryPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }
}
