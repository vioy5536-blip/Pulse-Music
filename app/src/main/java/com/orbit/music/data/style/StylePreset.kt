package com.orbit.music.data.style

import com.orbit.music.data.local.AccentMode
import com.orbit.music.data.local.MiniPlayerArtworkShape
import com.orbit.music.data.local.NavBarStyle
import com.orbit.music.data.local.ThemeMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A validated, importable visual style. Every field is optional so a preset
 * can change only the corner radius without silently resetting colors or the
 * navigation material. Values are already decoded into the same enums the
 * Settings screen uses; nothing downstream has to trust raw JSON strings.
 */
data class StylePreset(
    val name: String,
    val themeMode: ThemeMode? = null,
    val accentColor: String? = null,
    val accentLight: String? = null,
    val accentMode: AccentMode? = null,
    val amoled: Boolean? = null,
    val navBarStyle: NavBarStyle? = null,
    val artworkShape: MiniPlayerArtworkShape? = null,
    /** Artwork corner radius in dp, already clamped to the safe UI range. */
    val artworkCornerDp: Int? = null,
) {
    val hasSettings: Boolean
        get() = themeMode != null || accentColor != null || accentLight != null ||
            accentMode != null || amoled != null || navBarStyle != null ||
            artworkShape != null || artworkCornerDp != null
}

sealed interface StyleDecodeResult {
    data class Success(val preset: StylePreset) : StyleDecodeResult
    data class Failure(val reason: String) : StyleDecodeResult
}

/**
 * Strict but forward-compatible JSON reader for style files.
 *
 * Unknown fields are ignored so a newer preset can still be imported, while an
 * unknown schema version is rejected instead of being half-applied. Colors are
 * limited to #RRGGBB, radii are clamped to 0–24 dp and every enum string is
 * mapped explicitly, so a hand-edited file can never inject an invalid shape
 * or an out-of-range value into the theme.
 */
object StylePresetCodec {
    const val SCHEMA_VERSION = 1
    const val MAX_BYTES = 64 * 1024

    private const val MAX_NAME_LENGTH = 60
    private const val MIN_CORNER_DP = 0
    private const val MAX_CORNER_DP = 24
    private val HEX_COLOR = Regex("^#[0-9A-Fa-f]{6}$")
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        explicitNulls = false
    }

    @Serializable
    private data class ArtworkDto(
        val shape: String? = null,
        val cornerRadiusDp: Int? = null,
    )

    @Serializable
    private data class StyleDto(
        val schemaVersion: Int? = null,
        val name: String? = null,
        val themeMode: String? = null,
        val accentColor: String? = null,
        val accentLight: String? = null,
        val accentMode: String? = null,
        val amoled: Boolean? = null,
        val navBarStyle: String? = null,
        /** Flat spelling; the nested `miniPlayerArtwork` form wins when both exist. */
        val artworkShape: String? = null,
        val artworkCornerRadiusDp: Int? = null,
        val miniPlayerArtwork: ArtworkDto? = null,
    )

    fun decode(text: String): StyleDecodeResult {
        if (text.isBlank()) return StyleDecodeResult.Failure("The style file is empty.")
        if (text.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return StyleDecodeResult.Failure("The style file is larger than 64 KB.")
        }

        val dto = try {
            json.decodeFromString<StyleDto>(text)
        } catch (error: Exception) {
            return StyleDecodeResult.Failure("This is not valid style JSON: ${error.shortMessage()}")
        }

        val version = dto.schemaVersion ?: SCHEMA_VERSION
        if (version !in 1..SCHEMA_VERSION) {
            return StyleDecodeResult.Failure(
                "Unsupported style schema version $version. This build reads version $SCHEMA_VERSION.",
            )
        }

        val themeMode = dto.themeMode?.let {
            enumByStorage(it, ThemeMode.entries, ThemeMode::storageValue)
                ?: return StyleDecodeResult.Failure(
                    "themeMode must be one of ${ThemeMode.entries.joinToString { e -> e.storageValue }}.",
                )
        }
        val accentMode = dto.accentMode?.let {
            enumByStorage(it, AccentMode.entries, AccentMode::storageValue)
                ?: return StyleDecodeResult.Failure(
                    "accentMode must be one of ${AccentMode.entries.joinToString { e -> e.storageValue }}.",
                )
        }
        val navBarStyle = dto.navBarStyle?.let {
            enumByStorage(it, NavBarStyle.entries, NavBarStyle::storageValue)
                ?: return StyleDecodeResult.Failure(
                    "navBarStyle must be one of ${NavBarStyle.entries.joinToString { e -> e.storageValue }}.",
                )
        }
        val auth = dto.miniPlayerArtwork
        val artworkShape = (auth?.shape ?: dto.artworkShape)?.let {
            enumByStorage(it, MiniPlayerArtworkShape.entries, MiniPlayerArtworkShape::id)
                ?: return StyleDecodeResult.Failure(
                    "artwork shape must be one of ${MiniPlayerArtworkShape.entries.joinToString { e -> e.id }}.",
                )
        }
        val rawCorner = auth?.cornerRadiusDp ?: dto.artworkCornerRadiusDp
        val artworkCornerDp = rawCorner?.coerceIn(MIN_CORNER_DP, MAX_CORNER_DP)

        val accentColor = dto.accentColor?.trim()
        if (accentColor != null && !HEX_COLOR.matches(accentColor)) {
            return StyleDecodeResult.Failure("accentColor must be a #RRGGBB hex color.")
        }
        val accentLight = dto.accentLight?.trim()
        if (accentLight != null && !HEX_COLOR.matches(accentLight)) {
            return StyleDecodeResult.Failure("accentLight must be a #RRGGBB hex color.")
        }
        if (accentMode == AccentMode.MANUAL && accentColor == null) {
            return StyleDecodeResult.Failure("accentMode \"manual\" also needs an accentColor.")
        }

        val preset = StylePreset(
            name = dto.name?.trim()?.take(MAX_NAME_LENGTH)?.takeIf { it.isNotEmpty() } ?: "Imported style",
            themeMode = themeMode,
            accentColor = accentColor,
            accentLight = accentLight,
            accentMode = accentMode,
            amoled = dto.amoled,
            navBarStyle = navBarStyle,
            artworkShape = artworkShape,
            artworkCornerDp = artworkCornerDp,
        )
        if (!preset.hasSettings) {
            return StyleDecodeResult.Failure(
                "The file has no supported settings. Add accentColor, navBarStyle, " +
                    "miniPlayerArtwork or themeMode.",
            )
        }
        return StyleDecodeResult.Success(preset)
    }

    private fun <T> enumByStorage(raw: String, values: List<T>, storage: (T) -> String): T? {
        val normalized = raw.trim().lowercase()
        return values.firstOrNull { storage(it) == normalized }
    }

    private fun Exception.shortMessage(): String =
        message?.lineSequence()?.firstOrNull()?.take(140) ?: "unreadable JSON"
}
