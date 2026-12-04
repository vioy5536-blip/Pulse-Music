package com.orbit.music.data.music

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response

/**
 * One OkHttp-backed downloader for every NewPipe service.
 *
 * NewPipe keeps a single process-wide downloader, so a SoundCloud-only
 * downloader would swap YouTube's User-Agent/Origin the moment the user plays
 * a SoundCloud track (and vice versa). Service-aware defaults keep both hosts
 * correct no matter which extractor calls [org.schabi.newpipe.extractor.NewPipe.init] first.
 */
internal class NewPipeHttpDownloader(
    private val http: OkHttpClient,
) : Downloader() {
    override fun execute(request: Request): Response {
        val headers = request.headers()
        val host = request.url().toHttpUrlOrNull()?.host.orEmpty()
        val isSoundCloud = host == "soundcloud.com" || host.endsWith(".soundcloud.com")
        val isYouTube = host == "youtube.com" || host.endsWith(".youtube.com")

        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
        headers.forEach { (name, values) ->
            values.forEach { value -> builder.addHeader(name, value) }
        }

        fun hasHeader(name: String) = headers.keys.any { it.equals(name, ignoreCase = true) }

        if (!hasHeader("User-Agent")) {
            builder.header(
                "User-Agent",
                if (isSoundCloud) SOUNDCLOUD_WEB_USER_AGENT else YOUTUBE_WEB_USER_AGENT,
            )
        }
        if (!hasHeader("Accept-Language")) {
            builder.header("Accept-Language", "en-US,en;q=0.9")
        }

        val origin = when {
            isSoundCloud -> SOUNDCLOUD_ORIGIN
            isYouTube && host == "music.youtube.com" -> "https://music.youtube.com"
            isYouTube -> YOUTUBE_ORIGIN
            else -> null
        }
        if (origin != null) {
            if (!hasHeader("Origin")) builder.header("Origin", origin)
            if (!hasHeader("Referer")) builder.header("Referer", "$origin/")
        }

        return http.newCall(builder.build()).execute().use { response ->
            Response(
                response.code,
                response.message,
                response.headers.names().associateWith(response.headers::values),
                response.body?.string().orEmpty(),
                response.request.url.toString(),
            )
        }
    }
}

internal const val SOUNDCLOUD_ORIGIN = "https://soundcloud.com"

internal const val SOUNDCLOUD_WEB_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
