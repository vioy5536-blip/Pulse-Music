package com.orbit.music.data.soundcloud

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SoundCloudLoginUrlsTest {
    @Test
    fun readsTokenFromCookieHeaderOrAuthorization() {
        assertThat(
            SoundCloudLoginUrls.tokenFromCookieHeader("sc=abc; oauth_token=token-123; other=1"),
        ).isEqualTo("token-123")
        assertThat(SoundCloudLoginUrls.tokenFromAuthorization("OAuth token-456")).isEqualTo("token-456")
        assertThat(SoundCloudLoginUrls.tokenFromAuthorization("Bearer token-456")).isNull()
    }

    @Test
    fun acceptsOnlySoundCloudHosts() {
        assertThat(SoundCloudLoginUrls.isSoundCloudUrl("https://api-v2.soundcloud.com/me")).isTrue()
        assertThat(SoundCloudLoginUrls.isSoundCloudUrl("https://soundcloud.com/signin")).isTrue()
        assertThat(SoundCloudLoginUrls.isSoundCloudUrl("https://example.com")).isFalse()
    }
}
