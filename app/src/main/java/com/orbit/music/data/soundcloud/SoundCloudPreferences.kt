package com.orbit.music.data.soundcloud

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SoundCloudPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    data class CachedClientId(
        val value: String,
        val savedAtMillis: Long,
    )

    val oauthToken: Flow<String?> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { it[TOKEN_KEY]?.takeIf(String::isNotBlank) }
        .distinctUntilChanged()

    val isConnected: Flow<Boolean> = oauthToken.map { it != null }.distinctUntilChanged()

    val account: Flow<SoundCloudAccount> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            SoundCloudAccount(
                username = prefs[USERNAME_KEY].orEmpty(),
                avatarUrl = prefs[AVATAR_KEY],
            )
        }
        .distinctUntilChanged()

    val clientId: Flow<CachedClientId?> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            val value = prefs[CLIENT_ID_KEY]?.takeIf(String::isNotBlank)
            value?.let { CachedClientId(it, prefs[CLIENT_ID_AT_KEY] ?: 0L) }
        }
        .distinctUntilChanged()

    suspend fun tokenSnapshot(): String? = oauthToken.first()

    suspend fun clientIdSnapshot(): CachedClientId? = clientId.first()

    suspend fun saveSession(token: String, username: String, avatarUrl: String?) {
        dataStore.edit { prefs ->
            prefs[TOKEN_KEY] = token
            prefs[USERNAME_KEY] = username.ifBlank { "SoundCloud" }
            if (avatarUrl.isNullOrBlank()) prefs.remove(AVATAR_KEY) else prefs[AVATAR_KEY] = avatarUrl
        }
    }

    suspend fun saveClientId(value: String, savedAtMillis: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[CLIENT_ID_KEY] = value
            prefs[CLIENT_ID_AT_KEY] = savedAtMillis
        }
    }

    suspend fun invalidateClientId() {
        dataStore.edit { prefs ->
            prefs.remove(CLIENT_ID_KEY)
            prefs.remove(CLIENT_ID_AT_KEY)
        }
    }

    suspend fun clearSession() {
        dataStore.edit { prefs ->
            prefs.remove(TOKEN_KEY)
            prefs.remove(USERNAME_KEY)
            prefs.remove(AVATAR_KEY)
        }
    }

    private companion object {
        val TOKEN_KEY = stringPreferencesKey("soundcloud_oauth_token")
        val USERNAME_KEY = stringPreferencesKey("soundcloud_username")
        val AVATAR_KEY = stringPreferencesKey("soundcloud_avatar_url")
        val CLIENT_ID_KEY = stringPreferencesKey("soundcloud_client_id")
        val CLIENT_ID_AT_KEY = longPreferencesKey("soundcloud_client_id_at")
    }
}
