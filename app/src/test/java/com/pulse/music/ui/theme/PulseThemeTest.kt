package com.pulse.music.ui.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PulseThemeTest {

    @Test
    fun pulseDarkScheme_usesSoftVioletBrandColors() {
        val scheme = Md3SchemeBuilder.buildPulseDarkScheme(amoled = false)

        assertThat(Md3SchemeBuilder.hueOf(scheme.primary.toHex())).isIn(250..284)
        assertThat(scheme.surface).isEqualTo(Color(0xFF13111C))
        assertThat(scheme.background).isEqualTo(Color(0xFF0F0D16))
        assertThat(Md3SchemeBuilder.contrast(scheme.primary, scheme.onPrimary)).isAtLeast(4.5)
    }

    @Test
    fun pulseDarkScheme_amoled_pureBlackSurfaces() {
        val scheme = Md3SchemeBuilder.buildPulseDarkScheme(amoled = true)

        assertThat(scheme.background).isEqualTo(Color.Black)
        assertThat(scheme.surface).isEqualTo(Color.Black)
        assertThat(scheme.surfaceContainerLowest).isEqualTo(Color.Black)
    }

    @Test
    fun pulseLightScheme_keepsTheSameLavenderFamily() {
        val scheme = Md3SchemeBuilder.buildPulseLightScheme()

        assertThat(Md3SchemeBuilder.hueOf(scheme.primary.toHex())).isIn(250..284)
        assertThat(scheme.inversePrimary).isEqualTo(Color(0xFFC9B8F5))
        assertThat(Md3SchemeBuilder.contrast(scheme.primary, scheme.onPrimary)).isAtLeast(4.5)
    }

    private fun Color.toHex(): String = "#%02X%02X%02X".format(
        (red * 255).toInt(),
        (green * 255).toInt(),
        (blue * 255).toInt(),
    )
}
