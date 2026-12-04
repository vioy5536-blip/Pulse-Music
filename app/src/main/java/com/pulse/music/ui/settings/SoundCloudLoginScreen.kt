package com.pulse.music.ui.settings

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulse.music.R
import com.pulse.music.data.soundcloud.SoundCloudLoginUrls
import com.pulse.music.diagnostics.AppLog
import com.pulse.music.ui.common.ExpressiveHeader
import com.pulse.music.ui.common.adaptiveContentWidth
import kotlinx.coroutines.delay

private const val TAG = "SoundCloudLogin"

/** Embedded SoundCloud sign-in: the web page owns the password; only the
 * resulting `oauth_token` is persisted, never the credentials. */
@Composable
fun SoundCloudLoginScreen(
    onBack: () -> Unit,
    onConnected: () -> Unit,
    viewModel: SoundCloudLoginViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var loadProgressVisible by remember { mutableStateOf(true) }
    var webViewError by remember { mutableStateOf<String?>(null) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        runCatching {
            SoundCloudLoginUrls.clearSoundCloudCookies(CookieManager.getInstance())
        }
    }

    fun connectFromCookies() {
        val token = readSoundCloudToken()
        if (token != null) viewModel.attemptConnect(token)
    }

    LaunchedEffect(state.connectedName, state.verifying, activeWebView, webViewError) {
        if (state.connectedName != null || state.verifying || webViewError != null) return@LaunchedEffect
        while (true) {
            if (activeWebView?.url?.let(SoundCloudLoginUrls::isSoundCloudUrl) == true) {
                connectFromCookies()
            }
            delay(1_200L)
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxSize().adaptiveContentWidth(maxWidth = 760.dp)) {
            ExpressiveHeader(
                title = "Connect SoundCloud",
                subtitle = "Sign in on SoundCloud's own page",
                onBack = onBack,
            )

            Box(Modifier.weight(1f)) {
                // A failed or crashed WebView cannot recover in place; a new key
                // gives Reload a fresh instance instead of a stuck white page.
                key(reloadKey) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            var createdWebView: WebView? = null
                            try {
                                WebView(ctx).also {
                                    createdWebView = it
                                    activeWebView = it
                                }.apply {
                                    @SuppressLint("SetJavaScriptEnabled")
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.databaseEnabled = true
                                    clearCache(true)
                                    clearHistory()
                                    clearFormData()
                                    settings.userAgentString = settings.userAgentString
                                        ?.replace("; wv", "")
                                        ?.replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
                                        ?.takeIf { it.isNotBlank() }
                                        ?: "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
                                    CookieManager.getInstance().setAcceptCookie(true)
                                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                                    webViewClient = object : WebViewClient() {
                                        override fun shouldInterceptRequest(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                        ): WebResourceResponse? {
                                            val url = request?.url?.toString()
                                            if (SoundCloudLoginUrls.isSoundCloudUrl(url)) {
                                                SoundCloudLoginUrls.tokenFromAuthorization(
                                                    request?.requestHeaders?.firstNotNullOfOrNull { (key, value) ->
                                                        value.takeIf { key.equals("Authorization", ignoreCase = true) }
                                                    },
                                                )?.let(viewModel::attemptConnect)
                                            }
                                            return null
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?,
                                        ) {
                                            super.onReceivedError(view, request, error)
                                            // Stale callbacks from a replaced WebView must not overwrite the new state.
                                            if (view !== activeWebView || request?.isForMainFrame != true) return
                                            AppLog.e(
                                                TAG,
                                                "Load failed url=${request.url} code=${error?.errorCode} description=${error?.description}",
                                            )
                                            webViewError = "SoundCloud page failed to load (${error?.errorCode}: ${error?.description})."
                                            loadProgressVisible = false
                                        }

                                        override fun onReceivedHttpError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            response: WebResourceResponse?,
                                        ) {
                                            super.onReceivedHttpError(view, request, response)
                                            if (view !== activeWebView || request?.isForMainFrame != true ||
                                                response == null || response.statusCode < 400
                                            ) return
                                            AppLog.w(
                                                TAG,
                                                "HTTP error url=${request.url} status=${response.statusCode} reason=${response.reasonPhrase}",
                                            )
                                            webViewError = "SoundCloud page returned HTTP ${response.statusCode}."
                                            loadProgressVisible = false
                                        }

                                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                                            super.onPageCommitVisible(view, url)
                                            if (view === activeWebView && webViewError == null) loadProgressVisible = false
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            if (view !== activeWebView) return
                                            if (webViewError == null) {
                                                loadProgressVisible = false
                                                connectFromCookies()
                                            }
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: android.webkit.RenderProcessGoneDetail?,
                                        ): Boolean {
                                            if (view === activeWebView) {
                                                AppLog.e(TAG, "Renderer gone url=${view?.url} didCrash=${detail?.didCrash()}")
                                                activeWebView = null
                                                webViewError = "SoundCloud page crashed. Reload to try again."
                                                loadProgressVisible = false
                                            }
                                            runCatching {
                                                (view?.parent as? android.view.ViewGroup)?.removeView(view)
                                                view?.destroy()
                                            }
                                            return true
                                        }
                                    }
                                    AppLog.i(TAG, "Loading sign-in page ${SoundCloudLoginUrls.LOGIN_URL}")
                                    loadUrl(SoundCloudLoginUrls.LOGIN_URL)
                                }
                            } catch (error: Exception) {
                                AppLog.e(TAG, "WebView is unavailable", error)
                                runCatching { createdWebView?.destroy() }
                                activeWebView = null
                                loadProgressVisible = false
                                webViewError = "Android System WebView is unavailable. Install or enable a WebView provider to connect SoundCloud."
                                android.widget.FrameLayout(ctx)
                            } catch (error: LinkageError) {
                                AppLog.e(TAG, "WebView provider is incompatible", error)
                                runCatching { createdWebView?.destroy() }
                                activeWebView = null
                                loadProgressVisible = false
                                webViewError = "This ROM's WebView implementation is incompatible. SoundCloud sign-in is disabled safely."
                                android.widget.FrameLayout(ctx)
                            }
                        },
                        onRelease = { released ->
                            if (released === activeWebView) activeWebView = null
                            runCatching { (released as? WebView)?.destroy() }
                        },
                    )
                }

                if (webViewError != null) {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    ) {
                        Column(
                            Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                webViewError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Button(
                                onClick = {
                                    webViewError = null
                                    loadProgressVisible = true
                                    reloadKey++
                                },
                                shape = CircleShape,
                            ) {
                                Text("Reload page")
                            }
                        }
                    }
                }

                if (state.connectedName != null) {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    ) {
                        Column(
                            Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(56.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                            }
                            Text(
                                "Connected",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                state.connectedName.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                            Button(onClick = onConnected, shape = CircleShape) {
                                Text(stringResource(R.string.ytlogin_continue))
                            }
                        }
                    }
                }

                if (loadProgressVisible && state.connectedName == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                }
            }

            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.CloudSync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Pulse Music never sees your password — sign-in happens entirely inside SoundCloud's page.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.errorMessage != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { connectFromCookies() },
                        enabled = webViewError == null && !state.verifying && state.connectedName == null,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                    ) {
                        if (state.verifying) {
                            CircularProgressIndicator(
                                Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("I'm signed in")
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "After signing in you'll be returned here automatically.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

private fun readSoundCloudToken(): String? = try {
    val cm = CookieManager.getInstance()
    cm.flush()
    SoundCloudLoginUrls.tokenFromCookieHeader(cm.getCookie("https://soundcloud.com"))
        ?: SoundCloudLoginUrls.tokenFromCookieHeader(cm.getCookie("https://api-v2.soundcloud.com"))
} catch (_: Exception) {
    null
} catch (_: LinkageError) {
    null
}
