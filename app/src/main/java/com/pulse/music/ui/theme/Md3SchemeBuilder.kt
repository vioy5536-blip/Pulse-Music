package com.pulse.music.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.SchemeNeutral
import com.google.android.material.color.utilities.TonalPalette
import com.google.android.material.color.utilities.Variant
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Builds Material Design 3 color schemes using the SchemeNeutral (reduced-chroma)
 * dynamic theming architecture from SleepTracker, tuned to deeply muted, dark obsidian
 * tones while preserving 100% cover art direction and contrast accessibility.
 */
object Md3SchemeBuilder {

    private val mdc = MaterialDynamicColors()

    /** Soft lavender→violet band every signature accent is mapped into. */
    private const val ACCENT_BAND_START = 250f
    private const val ACCENT_BAND_WIDTH = 34f

    // Deep obsidian dark surfaces (standard dark mode)
    private val DarkBackground = Color(0xFF0C0C0E)
    private val DarkSurface = Color(0xFF0C0C0E)
    private val DarkSurfaceDim = Color(0xFF0C0C0E)
    private val DarkSurfaceContainerLowest = Color(0xFF070709)
    private val DarkSurfaceContainerLow = Color(0xFF111113)
    private val DarkSurfaceContainer = Color(0xFF161619)
    private val DarkSurfaceContainerHigh = Color(0xFF1C1C20)
    private val DarkSurfaceContainerHighest = Color(0xFF232328)
    private val DarkSurfaceVariant = Color(0xFF1E1E23)
    private val DarkSurfaceBright = Color(0xFF2A2A30)

    // AMOLED tokens matching SleepTracker (deep true black)
    private val AmoledBlack = Color(0xFF000000)
    private val AmoledSurfaceContainerLow = Color(0xFF070707)
    private val AmoledSurfaceContainer = Color(0xFF0D0D0D)
    private val AmoledSurfaceContainerHigh = Color(0xFF141414)
    private val AmoledSurfaceContainerHighest = Color(0xFF1A1A1A)
    private val AmoledSurfaceVariant = Color(0xFF141414)
    private val AmoledSurfaceBright = Color(0xFF222222)

    private fun parseColor(hex: String, fallback: Int = 0xFFC9B8F5.toInt()): Int {
        val clean = hex.trim()
        val formatted = if (clean.startsWith("#")) clean else "#$clean"
        return runCatching { android.graphics.Color.parseColor(formatted) }.getOrDefault(fallback)
    }

    /** Extracts just the hue (0-360) from a hex color. */
    fun hueOf(hex: String): Int {
        val clean = hex.removePrefix("#")
        if (clean.length < 6) return 0
        val rgb = clean.take(6).toIntOrNull(16) ?: return 0
        val r = ((rgb ushr 16) and 0xFF) / 255f
        val g = ((rgb ushr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        if (max == min) return 0
        val d = max - min
        val h = when (max) {
            r -> ((g - b) / d + (if (g < b) 6f else 0f))
            g -> ((b - r) / d + 2f)
            else -> ((r - g) / d + 4f)
        } / 6f
        return (h * 360f).roundToInt().let { ((it % 360) + 360) % 360 }
    }

    /** HSL saturation (0-1) of a hex colour; 0 for anything unparseable. */
    private fun saturationOf(hex: String): Float {
        val rgb = hex.removePrefix("#").take(6).toIntOrNull(16) ?: return 0f
        val r = ((rgb ushr 16) and 0xFF) / 255f
        val g = ((rgb ushr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val span = 1f - abs(max + min - 1f)
        return if (span <= 0f) 0f else (max - min) / span
    }

    /** True for grey/black/white seeds: their hue is meaningless ([hueOf] gives 0, red). */
    fun isAchromatic(hex: String): Boolean = saturationOf(hex) < 0.1f

    private fun DynamicScheme.toComposeColorScheme(): ColorScheme {
        return if (this.isDark) {
            ColorScheme(
                primary = Color(primaryPalette.tone(72)),
                onPrimary = Color(primaryPalette.tone(10)),
                primaryContainer = Color(primaryPalette.tone(22)),
                onPrimaryContainer = Color(primaryPalette.tone(85)),
                inversePrimary = Color(primaryPalette.tone(40)),
                secondary = Color(secondaryPalette.tone(72)),
                onSecondary = Color(secondaryPalette.tone(10)),
                secondaryContainer = Color(secondaryPalette.tone(22)),
                onSecondaryContainer = Color(secondaryPalette.tone(85)),
                tertiary = Color(tertiaryPalette.tone(72)),
                onTertiary = Color(tertiaryPalette.tone(10)),
                tertiaryContainer = Color(tertiaryPalette.tone(22)),
                onTertiaryContainer = Color(tertiaryPalette.tone(85)),
                background = DarkBackground,
                onBackground = Color(neutralPalette.tone(90)),
                surface = DarkSurface,
                onSurface = Color(neutralPalette.tone(90)),
                surfaceVariant = DarkSurfaceVariant,
                onSurfaceVariant = Color(neutralVariantPalette.tone(75)),
                surfaceTint = Color(primaryPalette.tone(72)),
                inverseSurface = Color(neutralPalette.tone(90)),
                inverseOnSurface = Color(neutralPalette.tone(20)),
                error = Color(errorPalette.tone(70)),
                onError = Color(errorPalette.tone(10)),
                errorContainer = Color(errorPalette.tone(20)),
                onErrorContainer = Color(errorPalette.tone(85)),
                outline = Color(neutralVariantPalette.tone(45)),
                outlineVariant = Color(neutralVariantPalette.tone(25)),
                scrim = Color.Black,
                surfaceBright = DarkSurfaceBright,
                surfaceContainer = DarkSurfaceContainer,
                surfaceContainerHigh = DarkSurfaceContainerHigh,
                surfaceContainerHighest = DarkSurfaceContainerHighest,
                surfaceContainerLow = DarkSurfaceContainerLow,
                surfaceContainerLowest = DarkSurfaceContainerLowest,
                surfaceDim = DarkSurfaceDim,
            )
        } else {
            ColorScheme(
                primary = Color(mdc.primary().getArgb(this)),
                onPrimary = Color(mdc.onPrimary().getArgb(this)),
                primaryContainer = Color(mdc.primaryContainer().getArgb(this)),
                onPrimaryContainer = Color(mdc.onPrimaryContainer().getArgb(this)),
                inversePrimary = Color(mdc.inversePrimary().getArgb(this)),
                secondary = Color(mdc.secondary().getArgb(this)),
                onSecondary = Color(mdc.onSecondary().getArgb(this)),
                secondaryContainer = Color(mdc.secondaryContainer().getArgb(this)),
                onSecondaryContainer = Color(mdc.onSecondaryContainer().getArgb(this)),
                tertiary = Color(mdc.tertiary().getArgb(this)),
                onTertiary = Color(mdc.onTertiary().getArgb(this)),
                tertiaryContainer = Color(mdc.tertiaryContainer().getArgb(this)),
                onTertiaryContainer = Color(mdc.onTertiaryContainer().getArgb(this)),
                background = Color(mdc.background().getArgb(this)),
                onBackground = Color(mdc.onBackground().getArgb(this)),
                surface = Color(mdc.surface().getArgb(this)),
                onSurface = Color(mdc.onSurface().getArgb(this)),
                surfaceVariant = Color(mdc.surfaceVariant().getArgb(this)),
                onSurfaceVariant = Color(mdc.onSurfaceVariant().getArgb(this)),
                surfaceTint = Color(mdc.primary().getArgb(this)),
                inverseSurface = Color(mdc.inverseSurface().getArgb(this)),
                inverseOnSurface = Color(mdc.inverseOnSurface().getArgb(this)),
                error = Color(mdc.error().getArgb(this)),
                onError = Color(mdc.onError().getArgb(this)),
                errorContainer = Color(mdc.errorContainer().getArgb(this)),
                onErrorContainer = Color(mdc.onErrorContainer().getArgb(this)),
                outline = Color(mdc.outline().getArgb(this)),
                outlineVariant = Color(mdc.outlineVariant().getArgb(this)),
                scrim = Color.Black,
                surfaceBright = Color(mdc.surfaceBright().getArgb(this)),
                surfaceContainer = Color(mdc.surfaceContainer().getArgb(this)),
                surfaceContainerHigh = Color(mdc.surfaceContainerHigh().getArgb(this)),
                surfaceContainerHighest = Color(mdc.surfaceContainerHighest().getArgb(this)),
                surfaceContainerLow = Color(mdc.surfaceContainerLow().getArgb(this)),
                surfaceContainerLowest = Color(mdc.surfaceContainerLowest().getArgb(this)),
                surfaceDim = Color(mdc.surfaceDim().getArgb(this)),
            )
        }
    }

    private fun generateDynamicScheme(
        seedHex: String,
        isDark: Boolean,
    ): DynamicScheme {
        val argb = parseColor(seedHex)
        if (isAchromatic(seedHex)) {
            val greyHct = Hct.fromInt(argb)
            return DynamicScheme(
                greyHct, Variant.NEUTRAL, isDark, 0.0,
                TonalPalette.fromHueAndChroma(greyHct.hue, 0.0),
                TonalPalette.fromHueAndChroma(greyHct.hue, 0.0),
                TonalPalette.fromHueAndChroma(greyHct.hue, 0.0),
                TonalPalette.fromHueAndChroma(greyHct.hue, 0.0),
                TonalPalette.fromHueAndChroma(greyHct.hue, 0.0),
            )
        }
        val hct = Hct.fromInt(argb)
        val baseScheme = SchemeNeutral(hct, isDark, 0.0)
        // Allow vivid covers to slightly influence primary chroma (8..16) while keeping it deeply muted
        val priChroma = hct.chroma.coerceIn(8.0, 16.0)
        val priPalette = TonalPalette.fromHueAndChroma(hct.hue, priChroma)

        return DynamicScheme(
            baseScheme.sourceColorHct,
            baseScheme.variant,
            baseScheme.isDark,
            baseScheme.contrastLevel,
            priPalette,
            baseScheme.secondaryPalette,
            baseScheme.tertiaryPalette,
            baseScheme.neutralPalette,
            baseScheme.neutralVariantPalette,
        )
    }

    fun applyAmoledTheme(scheme: ColorScheme): ColorScheme = scheme.copy(
        background = AmoledBlack,
        surface = AmoledBlack,
        surfaceDim = AmoledBlack,
        surfaceContainerLowest = AmoledBlack,
        surfaceContainerLow = AmoledSurfaceContainerLow,
        surfaceContainer = AmoledSurfaceContainer,
        surfaceContainerHigh = AmoledSurfaceContainerHigh,
        surfaceContainerHighest = AmoledSurfaceContainerHighest,
        surfaceVariant = AmoledSurfaceVariant,
        surfaceBright = AmoledSurfaceBright,
        inverseSurface = AmoledSurfaceContainerHighest,
        inverseOnSurface = Color.White,
    )

    /**
     * (dark, light) schemes for now-playing artwork using a single major dominant color.
     */
    fun buildArtworkSchemes(seed: String, @Suppress("UNUSED_PARAMETER") second: String? = null, amoled: Boolean): Pair<ColorScheme, ColorScheme> {
        val darkScheme = generateDynamicScheme(seed, isDark = true).toComposeColorScheme().let {
            if (amoled) applyAmoledTheme(it) else it
        }
        val lightScheme = generateDynamicScheme(seed, isDark = false).toComposeColorScheme()
        return darkScheme to lightScheme
    }

    /** Full dynamic dark scheme, seeded from [hex]. */
    @Suppress("UNUSED_PARAMETER")
    fun buildScheme(hex: String, amoled: Boolean, liquidGlass: Boolean = false): ColorScheme =
        buildDarkScheme(hex, amoled, liquidGlass)

    /** Dark scheme, seeded from [hex]. */
    @Suppress("UNUSED_PARAMETER")
    fun buildDarkScheme(hex: String, amoled: Boolean, liquidGlass: Boolean = false): ColorScheme {
        val darkScheme = generateDynamicScheme(hex, isDark = true).toComposeColorScheme()
        return if (amoled) applyAmoledTheme(darkScheme) else darkScheme
    }

    /** Full dynamic light scheme, seeded from [hex]. */
    @Suppress("UNUSED_PARAMETER")
    fun buildLightScheme(hex: String, liquidGlass: Boolean = false): ColorScheme =
        generateDynamicScheme(hex, isDark = false).toComposeColorScheme()

    /** Pure grayscale dark scheme. */
    @Suppress("UNUSED_PARAMETER")
    fun buildMonochromeScheme(amoled: Boolean, liquidGlass: Boolean = false): ColorScheme =
        buildMonochromeDarkScheme(amoled, liquidGlass)

    /** Pure grayscale dark scheme. */
    @Suppress("UNUSED_PARAMETER")
    fun buildMonochromeDarkScheme(amoled: Boolean, liquidGlass: Boolean = false): ColorScheme =
        buildDarkScheme("#777777", amoled, liquidGlass)

    /** Pure grayscale light scheme. */
    @Suppress("UNUSED_PARAMETER")
    fun buildMonochromeLightScheme(liquidGlass: Boolean = false): ColorScheme =
        buildLightScheme("#777777", liquidGlass)

    /**
     * Pulse Signature Dark Scheme: a soft lavender→violet palette. When the
     * currently playing artwork has a colour, [artworkSeed] pulls the accents
     * toward its hue — still inside the lavender band, so the signature look
     * never turns into a different accent or a neon one.
     */
    fun buildPulseDarkScheme(
        amoled: Boolean,
        @Suppress("UNUSED_PARAMETER") liquidGlass: Boolean = false,
        artworkSeed: String? = null,
    ): ColorScheme {
        val primary = accentTone(artworkSeed, dark = true, hueOffset = 0f, fallbackHue = 262f)
        val secondary = accentTone(artworkSeed, dark = true, hueOffset = 12f, fallbackHue = 274f)
        val tertiary = accentTone(artworkSeed, dark = true, hueOffset = 22f, fallbackHue = 250f)

        val backgroundCol = if (amoled) Color.Black else Color(0xFF0F0D16)
        val surfaceCol = if (amoled) Color.Black else Color(0xFF13111C)
        val surfaceLowCol = if (amoled) Color.Black else Color(0xFF16131F)
        val surfaceLowestCol = if (amoled) Color.Black else Color(0xFF0A0910)

        return darkColorScheme(
            primary = primary,
            onPrimary = Color(0xFF241A3A),
            primaryContainer = Color(0xFF382B52),
            onPrimaryContainer = Color(0xFFE7DEFF),

            secondary = secondary,
            onSecondary = Color(0xFF2A1C3A),
            secondaryContainer = Color(0xFF3B2C4E),
            onSecondaryContainer = Color(0xFFE9DDF7),

            tertiary = tertiary,
            onTertiary = Color(0xFF1F1B3A),
            tertiaryContainer = Color(0xFF322B4E),
            onTertiaryContainer = Color(0xFFE3DEF7),

            error = Color(0xFFFFB4AB),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            onError = Color(0xFF690005),

            background = backgroundCol,
            onBackground = Color(0xFFE8E3F0),
            surface = surfaceCol,
            onSurface = Color(0xFFE8E3F0),
            surfaceContainer = if (amoled) AmoledSurfaceContainer else Color(0xFF1A1724),
            surfaceContainerHigh = if (amoled) AmoledSurfaceContainerHigh else Color(0xFF211D2C),
            surfaceContainerHighest = if (amoled) AmoledSurfaceContainerHighest else Color(0xFF282333),
            surfaceContainerLow = surfaceLowCol,
            surfaceContainerLowest = surfaceLowestCol,
            surfaceVariant = if (amoled) AmoledSurfaceVariant else Color(0xFF282434),
            onSurfaceVariant = Color(0xFFC3BBD4),

            outline = Color(0xFF6E6580),
            outlineVariant = Color(0xFF3C3550),

            inverseSurface = Color(0xFFE8E3F0),
            inverseOnSurface = Color(0xFF241A3A),
            inversePrimary = Color(0xFF6B55A0),
            scrim = Color.Black,
        )
    }

    /**
     * Pulse Signature Light Scheme: the same soft lavender→violet accents,
     * darkened enough to stay readable on the near-white surfaces.
     */
    fun buildPulseLightScheme(
        @Suppress("UNUSED_PARAMETER") liquidGlass: Boolean = false,
        artworkSeed: String? = null,
    ): ColorScheme {
        val primary = accentTone(artworkSeed, dark = false, hueOffset = 0f, fallbackHue = 262f)
        val secondary = accentTone(artworkSeed, dark = false, hueOffset = 12f, fallbackHue = 274f)
        val tertiary = accentTone(artworkSeed, dark = false, hueOffset = 22f, fallbackHue = 250f)

        return lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE2D8FF),
            onPrimaryContainer = Color(0xFF23184A),

            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE6DDF6),
            onSecondaryContainer = Color(0xFF261A3D),

            tertiary = tertiary,
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFE0DEF7),
            onTertiaryContainer = Color(0xFF1D1B3D),

            error = Color(0xFFBA1A1A),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            onError = Color.White,

            background = Color(0xFFFAF8FF),
            onBackground = Color(0xFF1B1725),
            surface = Color(0xFFFAF8FF),
            onSurface = Color(0xFF1B1725),
            surfaceContainer = Color(0xFFF2EEFB),
            surfaceContainerHigh = Color(0xFFECE7F9),
            surfaceContainerHighest = Color(0xFFE5DFF5),
            surfaceContainerLow = Color(0xFFF6F3FE),
            surfaceContainerLowest = Color.White,
            surfaceVariant = Color(0xFFE9E3F5),
            onSurfaceVariant = Color(0xFF4C4660),

            outline = Color(0xFF7A738C),
            outlineVariant = Color(0xFFCDC5DC),

            inverseSurface = Color(0xFF302A3E),
            inverseOnSurface = Color(0xFFF4F0FB),
            inversePrimary = Color(0xFFC9B8F5),
            scrim = Color.Black,
        )
    }

    /**
     * One accent of the signature palette. [artworkSeed] is mapped into the
     * lavender→violet band (so any cover colour still reads as the same soft
     * lavender family) and only then shifted by [hueOffset].
     */
    private fun accentTone(
        artworkSeed: String?,
        dark: Boolean,
        hueOffset: Float,
        fallbackHue: Float,
    ): Color {
        val seed = artworkSeed
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { android.graphics.Color.parseColor(it) }.getOrNull() }
        val hue = if (seed != null) {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(seed, hsl)
            val distance = ((hsl[0] - ACCENT_BAND_START) % 360f + 360f) % 360f
            ACCENT_BAND_START + distance.coerceAtMost(ACCENT_BAND_WIDTH)
        } else {
            fallbackHue
        }
        val saturation = if (dark) 0.38f else 0.44f
        val lightness = if (dark) 0.76f else 0.36f
        return Color(
            ColorUtils.HSLToColor(
                floatArrayOf((hue + hueOffset + 360f) % 360f, saturation, lightness),
            ),
        )
    }

    internal fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return maxOf(la, lb) / minOf(la, lb)
    }
}

/** Kept for readability at call sites that only care about hue distance. */
internal fun hueDelta(a: Int, b: Int): Int = abs(a - b).let { minOf(it, 360 - it) }
