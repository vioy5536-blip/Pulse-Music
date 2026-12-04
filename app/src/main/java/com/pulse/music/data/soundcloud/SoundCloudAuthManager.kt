package com.pulse.music.data.soundcloud

import com.pulse.music.data.search.ProviderCredentialException
import com.pulse.music.data.search.ProviderFailureKind
import com.pulse.music.data.search.ProviderHttpException
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class SoundCloudConnection(
    val token: String? = null,
    val account: SoundCloudAccount = SoundCloudAccount(),
) {
    val isConnected: Boolean get() = !token.isNullOrBlank()
}

internal fun normalizeSoundCloudText(value: String): String = value
    .replace("\\u002F", "/")
    .replace("\\/", "/")
    .replace("\\u0026", "&")
    .replace("&amp;", "&")

private val JS_BUNDLE_URL = Regex("""https?://[^"'\s<>]+?\.js(?:\?[^"'\s<>]*)?""")

private val CLIENT_ID = Regex(
    """(?:^|[^A-Za-z0-9_])(?:client_id|CLIENT_ID)["']?\s*[:=]\s*["']?([A-Za-z0-9]{32})["']?""",
    RegexOption.IGNORE_CASE,
)

internal fun soundCloudAssetUrls(html: String): List<String> =
    JS_BUNDLE_URL.findAll(normalizeSoundCloudText(html))
        .map { it.value }
        .filter { it.contains("sndcdn.com/assets/") && it.contains(".js") }
        .distinct()
        .toList()

/**
 * The live web client id is mixed-case base36. Numeric matches are Google's
 * OAuth id in the same bundle, not SoundCloud's api-v2 credential.
 */
internal fun parseSoundCloudClientId(source: String): String? =
    CLIENT_ID.findAll(normalizeSoundCloudText(source))
        .map { it.groupValues[1] }
        .firstOrNull { candidate -> candidate.any { it.isLetter() } }

/** Owns the SoundCloud session and the public web-client `client_id`. */
@Singleton
class SoundCloudAuthManager @Inject constructor(
    private val preferences: SoundCloudPreferences,
    okHttpClient: OkHttpClient,
    applicationScope: CoroutineScope,
) {
    private val client = okHttpClient.newBuilder()
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    private val clientIdMutex = Mutex()

    val connection = combine(preferences.oauthToken, preferences.account) { token, account ->
        SoundCloudConnection(token, account)
    }.stateIn(
        scope = applicationScope,
        started = SharingStarted.Eagerly,
        initialValue = SoundCloudConnection(),
    )

    val isConnected = connection.map { it.isConnected }.distinctUntilChanged()

    suspend fun token(): String? = preferences.tokenSnapshot()

    suspend fun requireToken(): String =
        token() ?: throw IOException("SoundCloud session expired")

    /**
     * Returns a usable web client id. A discovered id is saved immediately so
     * a failed first api-v2 call cannot lose it before the next search.
     */
    suspend fun clientId(force: Boolean = false): String = clientIdMutex.withLock {
        val cached = preferences.clientIdSnapshot()
        val freshEnough = cached != null &&
            cached.value.length >= 32 &&
            System.currentTimeMillis() - cached.savedAtMillis < CLIENT_ID_TTL_MS
        if (!force && freshEnough) return@withLock cached.value
        fetchClientId()
    }

    suspend fun markClientIdWorking(clientId: String) {
        if (clientId.isBlank()) return
        clientIdMutex.withLock { preferences.saveClientId(clientId) }
    }

    suspend fun invalidateClientId() {
        clientIdMutex.withLock { preferences.invalidateClientId() }
    }

    suspend fun saveSession(token: String, username: String, avatarUrl: String?) {
        preferences.saveSession(token, username, avatarUrl)
    }

    suspend fun signOut() {
        preferences.clearSession()
    }

    private suspend fun fetchClientId(): String = withContext(Dispatchers.IO) {
        suspend fun accept(candidate: String): String {
            preferences.saveClientId(candidate)
            return candidate
        }

        val html = fetchText("https://soundcloud.com")
        parseSoundCloudClientId(html)?.let { return@withContext accept(it) }

        // The id lives in a web-player bundle, not in the HTML; in the current
        // bundle list it is the ninth one, so no fixed prefix may be skipped.
        val bodies = coroutineScope {
            soundCloudAssetUrls(html).map { url ->
                async {
                    try {
                        fetchText(url)
                    } catch (e: CancellationException) {
                        currentCoroutineContext().ensureActive()
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            }.awaitAll()
        }
        val candidate = bodies.firstNotNullOfOrNull { body -> body?.let(::parseSoundCloudClientId) }
        if (candidate != null) return@withContext accept(candidate)
        throw ProviderCredentialException(
            ProviderFailureKind.NO_CREDENTIALS,
            "SoundCloud client id unavailable",
        )
    }

    private suspend fun fetchText(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .build()
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWith(Result.failure<String>(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result: Result<String> = response.use { res ->
                        val text = runCatching { res.body?.string() }.getOrNull()
                        if (res.isSuccessful) {
                            text?.let { Result.success(it) }
                                ?: Result.failure<String>(IOException("SoundCloud response empty"))
                        } else {
                            Result.failure<String>(
                                ProviderHttpException(
                                    res.code,
                                    text?.take(160)?.takeIf(String::isNotBlank) ?: res.message,
                                ),
                            )
                        }
                    }
                    if (continuation.isActive) continuation.resumeWith(result)
                }
            })
        }
    }

    private companion object {
        const val CLIENT_ID_TTL_MS = 6L * 60 * 60 * 1000
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    }
}
