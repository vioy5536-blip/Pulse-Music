package com.pulse.music.data.style

import android.content.Context
import android.net.Uri
import com.pulse.music.data.local.SettingsPreferences
import com.pulse.music.data.local.ThemePreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface StyleImportResult {
    data class Success(val name: String) : StyleImportResult
    data class Failure(val reason: String) : StyleImportResult
}

/**
 * Reads a style file from a SAF [Uri], validates it through [StylePresetCodec]
 * and applies only the fields the preset carries.
 *
 * Import is deliberately one-way and additive: it never deletes playlists,
 * accounts or downloads, and a partial preset cannot reset unrelated theme
 * preferences. The actual write is a single DataStore edit in
 * [ThemePreferences.applyImportedStyle] plus the mini-player artwork keys.
 */
@Singleton
class StylePresetRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val themePreferences: ThemePreferences,
    private val settingsPreferences: SettingsPreferences,
) {
    suspend fun import(uri: Uri): StyleImportResult = withContext(Dispatchers.IO) {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream -> readCapped(stream) }
        }.getOrNull() ?: return@withContext StyleImportResult.Failure(
            "Can't open that file, or it is larger than 64 KB. Pick a small JSON style file.",
        )

        when (val decoded = StylePresetCodec.decode(text)) {
            is StyleDecodeResult.Failure -> StyleImportResult.Failure(decoded.reason)
            is StyleDecodeResult.Success -> {
                apply(decoded.preset)
                StyleImportResult.Success(decoded.preset.name)
            }
        }
    }

    /** Applies an already validated preset (file import or a plugin preset). */
    suspend fun apply(preset: StylePreset) {
        themePreferences.applyImportedStyle(
            themeMode = preset.themeMode,
            accentColor = preset.accentColor,
            accentLight = preset.accentLight,
            accentMode = preset.accentMode,
            amoled = preset.amoled,
            navBarStyle = preset.navBarStyle,
        )
        preset.artworkShape?.let { settingsPreferences.setMiniPlayerArtworkShape(it) }
        preset.artworkCornerDp?.let { settingsPreferences.setMiniPlayerArtworkCornerDp(it) }
    }

    /** Reads at most [StylePresetCodec.MAX_BYTES]; null means the file was too large. */
    private fun readCapped(stream: java.io.InputStream): String? {
        val limit = StylePresetCodec.MAX_BYTES
        val buffer = ByteArray(limit + 1)
        var total = 0
        while (total < buffer.size) {
            val read = stream.read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
        }
        if (total > limit) return null
        return String(buffer, 0, total, Charsets.UTF_8)
    }
}
