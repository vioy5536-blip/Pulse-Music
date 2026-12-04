package com.pulse.music.data.local

import android.os.Build
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/** A local Pulse Music profile. No server account is implied or promised. */
data class PulseProfile(
    val name: String,
    val login: String,
)

/** Stores one local profile in the shared DataStore. The password is kept as a
 * salted PBKDF2 hash, never as plain text, and sign-out only clears the flag. */
@Singleton
class PulseProfilePreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val profile: Flow<PulseProfile?> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            val name = prefs[NAME_KEY]?.takeIf(String::isNotBlank) ?: return@map null
            val login = prefs[LOGIN_KEY]?.takeIf(String::isNotBlank) ?: return@map null
            PulseProfile(name, login)
        }
        .distinctUntilChanged()

    val isSignedIn: Flow<Boolean> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs -> prefs[SIGNED_IN_KEY] == true && !prefs[NAME_KEY].isNullOrBlank() }
        .distinctUntilChanged()

    suspend fun hasProfile(): Boolean = profile.first() != null

    suspend fun createProfile(name: String, login: String, password: String) {
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val algorithm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            "PBKDF2WithHmacSHA256"
        } else {
            "PBKDF2WithHmacSHA1"
        }
        val hash = withContext(Dispatchers.Default) { hashPassword(password, salt, algorithm) }
        dataStore.edit { prefs ->
            prefs[NAME_KEY] = name.trim()
            prefs[LOGIN_KEY] = login.trim()
            prefs[SALT_KEY] = Base64.encodeToString(salt, Base64.NO_WRAP)
            prefs[HASH_KEY] = hash
            prefs[ALGORITHM_KEY] = algorithm
            prefs[SIGNED_IN_KEY] = true
        }
    }

    /** Returns false for a missing profile or a wrong login/password pair. */
    suspend fun signIn(login: String, password: String): Boolean {
        val prefs = dataStore.data.catch { emit(emptyPreferences()) }.first()
        val storedLogin = prefs[LOGIN_KEY] ?: return false
        if (!storedLogin.equals(login.trim(), ignoreCase = true)) return false
        val salt = runCatching {
            Base64.decode(prefs[SALT_KEY] ?: return false, Base64.NO_WRAP)
        }.getOrNull() ?: return false
        val expected = prefs[HASH_KEY] ?: return false
        val algorithm = prefs[ALGORITHM_KEY] ?: return false
        val actual = withContext(Dispatchers.Default) {
            runCatching { hashPassword(password, salt, algorithm) }.getOrNull()
        } ?: return false
        if (!constantTimeEquals(actual, expected)) return false
        dataStore.edit { it[SIGNED_IN_KEY] = true }
        return true
    }

    suspend fun signOut() {
        dataStore.edit { it[SIGNED_IN_KEY] = false }
    }

    private fun hashPassword(password: String, salt: ByteArray, algorithm: String): String {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            Base64.encodeToString(
                SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded,
                Base64.NO_WRAP,
            )
        } finally {
            spec.clearPassword()
        }
    }

    private fun constantTimeEquals(left: String, right: String): Boolean {
        if (left.length != right.length) return false
        var diff = 0
        for (index in left.indices) diff = diff or (left[index].code xor right[index].code)
        return diff == 0
    }

    private companion object {
        val NAME_KEY = stringPreferencesKey("pulse_profile_name")
        val LOGIN_KEY = stringPreferencesKey("pulse_profile_login")
        val SALT_KEY = stringPreferencesKey("pulse_profile_salt")
        val HASH_KEY = stringPreferencesKey("pulse_profile_hash")
        val ALGORITHM_KEY = stringPreferencesKey("pulse_profile_hash_algorithm")
        val SIGNED_IN_KEY = booleanPreferencesKey("pulse_profile_signed_in")

        const val ITERATIONS = 100_000
        const val KEY_BITS = 256
        const val SALT_BYTES = 16
    }
}
