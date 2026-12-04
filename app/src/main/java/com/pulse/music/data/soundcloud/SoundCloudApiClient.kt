package com.pulse.music.data.soundcloud

import com.pulse.music.data.search.ProviderDataException
import com.pulse.music.data.search.ProviderFailureKind
import com.pulse.music.data.search.ProviderHttpException
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Reads the connected account from SoundCloud's unofficial api-v2 web API. */
@Singleton
class SoundCloudApiClient @Inject constructor(
    okHttpClient: OkHttpClient,
    private val auth: SoundCloudAuthManager,
) {
    private val client = okHttpClient.newBuilder()
        .callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchAccount(): SoundCloudAccount = fetchAccount(auth.requireToken())

    /** Verifies an OAuth token before it is saved as the account session. */
    suspend fun fetchAccount(token: String): SoundCloudAccount = withContext(Dispatchers.IO) {
        val root = parseObject(callWithClientId("/me", token, emptyMap()).first)
        SoundCloudAccount(
            username = root.str("username") ?: "SoundCloud",
            avatarUrl = root.str("avatar_url"),
        )
    }

    /** Public permalink for an id-only track, used to hand it to NewPipe. */
    suspend fun fetchPermalink(id: Long): String? = withContext(Dispatchers.IO) {
        try {
            parseObject(requestPublic("/tracks/$id", emptyMap())).str("permalink_url")
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    /** Public api-v2 search; covers, remixes and user uploads are kept as returned. */
    suspend fun searchTracks(query: String, limit: Int = 20): List<SoundCloudTrack> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val body = requestPublic(
            "/search/tracks",
            mapOf(
                "q" to query,
                "limit" to limit.coerceIn(1, LIMIT).toString(),
                "offset" to "0",
                "linked_partitioning" to "1",
            ),
        )
        parseObject(body).arr("collection").mapNotNull { it.obj()?.toTrack() }
    }

    /** Public api-v2 playlist search; no account needed, same as track search. */
    suspend fun searchPlaylists(query: String, limit: Int = 20): List<SoundCloudPlaylist> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val body = requestPublic(
            "/search/playlists",
            mapOf(
                "q" to query,
                "limit" to limit.coerceIn(1, LIMIT).toString(),
                "offset" to "0",
                "linked_partitioning" to "1",
            ),
        )
        parseObject(body).arr("collection").mapNotNull { it.obj()?.toPlaylistSummary() }
    }

    suspend fun fetchLikedTracks(): List<SoundCloudTrack> = withContext(Dispatchers.IO) {
        pagedTracks("/me/track_likes") { item ->
            // Likes wrap the real track; older endpoints return bare tracks.
            (item.obj("track") ?: item).toTrack()
        }
    }

    suspend fun fetchUserPlaylists(): List<SoundCloudPlaylist> = withContext(Dispatchers.IO) {
        pagedPlaylists("/me/playlists/liked_and_owned")
    }

    suspend fun fetchPlaylist(id: String): SoundCloudPlaylist = withContext(Dispatchers.IO) {
        // Search opens public playlists while no SoundCloud account is connected;
        // the OAuth token is only needed for private/owned ones.
        val root = parseObject(requestOptional("/playlists/${encode(id)}"))
        val summary = root.toPlaylistSummary()
            ?: throw IOException("SoundCloud playlist unreadable")
        val tracks = root.arr("tracks").mapNotNull { it.obj()?.toTrack() }
        summary.copy(
            trackCount = tracks.size.takeIf { it > 0 } ?: summary.trackCount,
            tracks = tracks,
        )
    }

    /** Progressive mp3 first (cheapest for ExoPlayer), HLS as fallback. */
    suspend fun resolveStream(track: SoundCloudTrack): SoundCloudStream = withContext(Dispatchers.IO) {
        var transcodings = track.media?.transcodings.orEmpty()
        if (transcodings.isEmpty()) {
            val fresh = parseObject(requestOptional("/tracks/${track.id}")).toTrack()
            transcodings = fresh?.media?.transcodings.orEmpty()
        }
        val chosen = transcodings.sortedWith(
            compareByDescending<SoundCloudTranscoding> {
                it.protocol.equals("progressive", ignoreCase = true) &&
                    it.mimeType.orEmpty().contains("mpeg", ignoreCase = true)
            }.thenByDescending {
                it.protocol.equals("progressive", ignoreCase = true)
            }.thenByDescending {
                it.protocol.equals("hls", ignoreCase = true)
            },
        ).firstOrNull() ?: throw IOException("SoundCloud stream unavailable")

        val mediaUrl = resolveMediaUrl(chosen.url)
        val isHls = chosen.protocol.equals("hls", ignoreCase = true) ||
            chosen.mimeType.orEmpty().contains("mpegurl", ignoreCase = true)
        SoundCloudStream(
            url = mediaUrl,
            mimeType = chosen.mimeType?.takeIf(String::isNotBlank)
                ?: if (isHls) "application/x-mpegURL" else "audio/mpeg",
            isHls = isHls,
        )
    }

    private suspend fun pagedTracks(
        path: String,
        transform: (JsonObject) -> SoundCloudTrack?,
    ): List<SoundCloudTrack> {
        val out = mutableListOf<SoundCloudTrack>()
        var next: String? = path
        var page = 0
        while (next != null && page < MAX_PAGES) {
            val root = parseObject(request(next, mapOf("limit" to LIMIT.toString())))
            out += root.arr("collection").mapNotNull { it.obj()?.let(transform) }
            next = root.str("next_href")?.takeIf { it.contains("api-v2.soundcloud.com") }
            page++
        }
        return out.distinctBy { it.id }
    }

    private suspend fun pagedPlaylists(path: String): List<SoundCloudPlaylist> {
        val out = mutableListOf<SoundCloudPlaylist>()
        var next: String? = path
        var page = 0
        while (next != null && page < MAX_PAGES) {
            val root = parseObject(request(next, mapOf("limit" to LIMIT.toString())))
            out += root.arr("collection").mapNotNull { it.obj()?.toPlaylistSummary() }
            next = root.str("next_href")?.takeIf { it.contains("api-v2.soundcloud.com") }
            page++
        }
        return out.distinctBy { it.id }
    }

    private suspend fun request(
        pathOrUrl: String,
        extra: Map<String, String> = emptyMap(),
    ): String = callWithClientId(pathOrUrl, auth.requireToken(), extra).first

    /** Search needs no OAuth token and must be cancellable by the search timeout. */
    private suspend fun requestPublic(
        pathOrUrl: String,
        extra: Map<String, String>,
    ): String = callWithClientId(pathOrUrl, token = null, extra = extra).first

    /** Same as [request], but a missing SoundCloud session is fine (public data). */
    private suspend fun requestOptional(
        pathOrUrl: String,
        extra: Map<String, String> = emptyMap(),
    ): String = callWithClientId(pathOrUrl, auth.token(), extra).first

    /** One request; a stale client id is refreshed once, then the reason is kept. */
    private suspend fun callWithClientId(
        pathOrUrl: String,
        token: String?,
        extra: Map<String, String>,
        accept: String = "application/json",
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        for (attempt in 0 until 2) {
            val clientId = auth.clientId(force = attempt > 0)
            val result = executeCall(buildRequest(pathOrUrl, clientId, token, extra, accept))
            if (isClientIdRejection(result.code)) {
                auth.invalidateClientId()
                if (attempt == 0) continue
                throw ProviderHttpException(result.code, result.detail)
            }
            if (!result.isSuccessful) throw ProviderHttpException(result.code, result.detail)
            val body = result.body ?: throw ProviderDataException(ProviderFailureKind.PARSE, "empty response")
            auth.markClientIdWorking(clientId)
            return@withContext body to clientId
        }
        throw IOException("SoundCloud HTTP 401")
    }

    private fun isClientIdRejection(code: Int): Boolean = code == 401 || code == 403

    private suspend fun executeCall(request: Request): SoundCloudCallResult =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, error: IOException) {
                    if (continuation.isActive) continuation.resumeWith(Result.failure(error))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = response.use { res ->
                        val text = runCatching { res.body?.string() }.getOrNull()
                        SoundCloudCallResult(
                            code = res.code,
                            body = if (res.isSuccessful) text else null,
                            detail = text?.take(160)?.takeIf(String::isNotBlank) ?: res.message,
                        )
                    }
                    if (continuation.isActive) continuation.resumeWith(Result.success(result))
                }
            })
        }

    private data class SoundCloudCallResult(
        val code: Int,
        val body: String?,
        val detail: String,
    ) {
        val isSuccessful: Boolean get() = code in 200..299
    }

    private fun buildRequest(
        pathOrUrl: String,
        clientId: String,
        token: String?,
        extra: Map<String, String>,
        accept: String,
    ): Request = Request.Builder()
        .url(withClientId(pathOrUrl, clientId, extra))
        .header("User-Agent", USER_AGENT)
        .header("Accept", accept)
        .apply { if (token != null) header("Authorization", "OAuth $token") }
        .build()

    /** api-v2 answers with `{"url": "<signed cdn url>"}`, never with audio. */
    private suspend fun resolveMediaUrl(transcodingUrl: String): String {
        val (body, _) = callWithClientId(transcodingUrl, auth.token(), emptyMap(), "*/*")
        val mediaUrl = runCatching { json.parseToJsonElement(body).jsonObject.str("url") }
            .getOrNull()
            ?.takeIf { it.startsWith("http", ignoreCase = true) }
        return mediaUrl ?: throw ProviderDataException(
            ProviderFailureKind.PARSE,
            "SoundCloud media URL missing",
        )
    }

    private fun withClientId(pathOrUrl: String, clientId: String, extra: Map<String, String>): String {
        val base = if (pathOrUrl.startsWith("http", ignoreCase = true)) {
            pathOrUrl
        } else {
            "$API_BASE/${pathOrUrl.trimStart('/')}"
        }
        val params = buildString {
            if (!base.contains("client_id=")) {
                append("client_id=").append(encode(clientId))
            }
            extra.forEach { (key, value) ->
                if (isNotEmpty()) append('&')
                append(encode(key)).append('=').append(encode(value))
            }
        }
        return if (params.isEmpty()) base else if (base.contains('?')) "$base&$params" else "$base?$params"
    }

    private fun parseObject(body: String): JsonObject =
        runCatching { json.parseToJsonElement(body).jsonObject }
            .getOrElse { throw ProviderDataException(ProviderFailureKind.PARSE, "SoundCloud response unreadable") }

    private fun JsonElement.obj(): JsonObject? = runCatching { jsonObject }.getOrNull()

    private fun JsonObject.obj(key: String): JsonObject? = this[key]?.obj()

    private fun JsonObject.arr(key: String): JsonArray =
        this[key]?.runCatching { jsonArray }?.getOrNull() ?: JsonArray(emptyList())

    private fun JsonObject.str(key: String): String? =
        this[key]?.runCatching { jsonPrimitive.contentOrNull }?.getOrNull()

    private fun JsonObject.integer(key: String): Long? = this[key]?.runCatching {
        val primitive = jsonPrimitive
        primitive.longOrNull ?: primitive.contentOrNull?.toLongOrNull()
    }?.getOrNull()

    private fun JsonObject.toTrack(): SoundCloudTrack? {
        val id = integer("id") ?: return null
        val user = obj("user")
        val artwork = str("artwork_url") ?: user?.str("avatar_url")
        return SoundCloudTrack(
            id = id,
            title = str("title")?.takeIf(String::isNotBlank) ?: "Untitled",
            artist = user?.str("username") ?: str("user_username") ?: "Unknown artist",
            artworkUrl = artwork?.replace("large.jpg", "t500x500.jpg"),
            durationMs = integer("duration"),
            permalinkUrl = str("permalink_url"),
            media = obj("media")?.let { media ->
                SoundCloudMedia(
                    transcodings = media.arr("transcodings").mapNotNull { it.obj()?.toTranscoding() },
                )
            },
        )
    }

    private fun JsonObject.toTranscoding(): SoundCloudTranscoding? {
        val url = str("url")?.takeIf(String::isNotBlank) ?: return null
        val format = obj("format")
        return SoundCloudTranscoding(
            url = url,
            protocol = format?.str("protocol"),
            mimeType = format?.str("mime_type"),
            quality = str("quality"),
        )
    }

    private fun JsonObject.toPlaylistSummary(): SoundCloudPlaylist? {
        val id = str("id") ?: integer("id")?.toString() ?: return null
        return SoundCloudPlaylist(
            id = id,
            title = str("title")?.takeIf(String::isNotBlank) ?: "Untitled playlist",
            description = str("description"),
            artworkUrl = str("artwork_url")?.replace("large.jpg", "t500x500.jpg"),
            trackCount = (integer("track_count") ?: integer("length"))?.toInt(),
        )
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private const val API_BASE = "https://api-v2.soundcloud.com"
        const val LIMIT = 200
        private const val MAX_PAGES = 5
    }
}
