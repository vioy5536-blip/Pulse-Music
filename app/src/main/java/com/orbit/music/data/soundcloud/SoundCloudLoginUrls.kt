package com.orbit.music.data.soundcloud

/** Sign-in constants and token extraction for the embedded SoundCloud WebView. */
object SoundCloudLoginUrls {
    const val LOGIN_URL = "https://soundcloud.com/signin"
    const val HOME_URL = "https://soundcloud.com"

    private val OAUTH_HEADER = Regex("""^\s*OAuth\s+([^\s,]+)""", RegexOption.IGNORE_CASE)

    fun isSoundCloudUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { java.net.URI(url).host }.getOrNull()?.lowercase() ?: return false
        return host == "soundcloud.com" || host.endsWith(".soundcloud.com")
    }

    fun tokenFromCookieHeader(header: String?): String? {
        if (header.isNullOrBlank()) return null
        return header.split(';').mapNotNull { part ->
            val index = part.indexOf('=')
            if (index <= 0) return@mapNotNull null
            val name = part.substring(0, index).trim()
            val value = part.substring(index + 1).trim()
            if (name.equals("oauth_token", ignoreCase = true)) value.takeIf(String::isNotBlank) else null
        }.firstOrNull()
    }

    fun tokenFromAuthorization(value: String?): String? =
        value?.let { OAUTH_HEADER.find(it)?.groupValues?.getOrNull(1)?.takeIf(String::isNotBlank) }

    /** Clears only SoundCloud cookies, leaving YouTube/Spotify sessions intact. */
    fun clearSoundCloudCookies(cookieManager: android.webkit.CookieManager) {
        for (domain in listOf("soundcloud.com", ".soundcloud.com", "accounts.soundcloud.com")) {
            runCatching {
                val cookies = cookieManager.getCookie("https://$domain").orEmpty()
                cookies.split(';').forEach { part ->
                    val name = part.substringBefore('=').trim()
                    if (name.isNotBlank()) {
                        cookieManager.setCookie(
                            "https://$domain",
                            "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/; Domain=$domain",
                        )
                    }
                }
            }
        }
        cookieManager.flush()
    }
}
