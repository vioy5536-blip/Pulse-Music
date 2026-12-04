package com.orbit.music.data.cloud

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.orbit.music.data.auth.FirebaseAccountRepository
import com.orbit.music.data.auth.awaitTask
import com.orbit.music.data.generate.GeneratedTrack
import com.orbit.music.data.generate.distinctSongs
import com.orbit.music.data.generate.soundCloudRefOrNull
import com.orbit.music.data.generate.youtubeVideoIdOrNull
import com.orbit.music.data.playlist.LIKED_SONGS_MODE
import com.orbit.music.data.playlist.LOCAL_SONGS_MODE
import com.orbit.music.data.playlist.LikedSongsManager
import com.orbit.music.data.playlist.PlaylistRepository
import com.orbit.music.data.playlist.SavedPlaylist
import com.orbit.music.diagnostics.AppLog
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The Pulse Music account library in Cloud Firestore.
 *
 * Layout (one owner, one writer per uid):
 *   users/{uid}/liked_tracks/{doc}  -> id, source, title, artist, artworkUrl, durationMs, addedAt
 *   users/{uid}/playlists/{doc}     -> id, title, subtitle, mode, tracks[], createdAt, isPinned
 *
 * Every heart tap and playlist edit already lands in Room first; this repository
 * mirrors that state to Firestore and merges the account's cloud state back on
 * sign-in. Both YouTube Music and SoundCloud rows keep their provider identity,
 * so a SoundCloud track restored from the cloud still resolves through the
 * SoundCloud provider instead of being re-matched to YouTube.
 *
 * Firestore is optional: without google-services.json (or when offline) every
 * operation is a no-op and the local library keeps working.
 */
@Singleton
class CloudLibraryRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val firebaseAccount: FirebaseAccountRepository,
    private val playlistRepository: PlaylistRepository,
    private val likedSongsManager: LikedSongsManager,
    private val applicationScope: CoroutineScope,
) {
    private val firestore: FirebaseFirestore? = runCatching {
        val app = FirebaseApp.getApps(context).firstOrNull()
            ?.takeIf { it.options.applicationId.isNotBlank() }
        app?.let { FirebaseFirestore.getInstance(it) }
    }.getOrNull()

    private val syncMutex = Mutex()
    private val addedAtById = ConcurrentHashMap<String, Long>()
    @Volatile private var started = false

    /** Called once from the Application; safe to call more than once. */
    fun start() {
        if (started) return
        started = true
        applicationScope.launch(Dispatchers.IO) {
            firebaseAccount.account.collectLatest { account ->
                val uid = account?.uid?.takeIf(String::isNotBlank) ?: return@collectLatest
                pullAndMerge(uid)
                pushAll(uid)
            }
        }
        applicationScope.launch(Dispatchers.IO) {
            playlistRepository.changes.debounce(CHANGE_DEBOUNCE_MS).collect {
                val uid = firebaseAccount.account.value?.uid
                    ?.takeIf(String::isNotBlank) ?: return@collect
                pushAll(uid)
            }
        }
    }

    /** Manual trigger (e.g. after profile sign-in) for callers that want an immediate pass. */
    suspend fun syncNow() {
        val uid = firebaseAccount.account.value?.uid?.takeIf(String::isNotBlank) ?: return
        pullAndMerge(uid)
        pushAll(uid)
    }

    private suspend fun pullAndMerge(uid: String) = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext
        syncMutex.withLock {
            val user = db.collection(USERS).document(uid)
            runCloud("pull liked tracks") { pullLikedTracks(user) }
            runCloud("pull playlists") { pullPlaylists(user) }
        }
    }

    private suspend fun pushAll(uid: String) = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext
        syncMutex.withLock {
            val user = db.collection(USERS).document(uid)
            runCloud("push liked tracks") { pushLikedTracks(user) }
            runCloud("push playlists") { pushPlaylists(user) }
        }
    }

    private suspend fun pullLikedTracks(user: com.google.firebase.firestore.DocumentReference) {
        val snapshot = user.collection(LIKED_TRACKS).get().awaitTask()
        val cloud = snapshot.documents.mapNotNull { it.toCloudTrack() }
        if (cloud.isEmpty()) return
        val tracks = cloud.sortedBy { it.addedAt }.mapNotNull { it.toGeneratedTrack() }
        cloud.forEach { addedAtById[it.identityKey()] = it.addedAt }
        if (tracks.isNotEmpty()) likedSongsManager.mergeTracks(tracks)
    }

    private suspend fun pullPlaylists(user: com.google.firebase.firestore.DocumentReference) {
        val snapshot = user.collection(PLAYLISTS).get().awaitTask()
        val cloud = snapshot.documents.mapNotNull { it.toCloudPlaylist() }
        if (cloud.isEmpty()) return
        val local = playlistRepository.getAll()
        for (remote in cloud) {
            if (remote.mode == LIKED_SONGS_MODE || remote.mode == LOCAL_SONGS_MODE) continue
            val tracks = remote.tracks.mapNotNull { it.toGeneratedTrack() }
            val existing = local.firstOrNull {
                it.mode == remote.mode && it.title.equals(remote.title, ignoreCase = true)
            }
            if (existing == null) {
                playlistRepository.save(
                    title = remote.title,
                    subtitle = remote.subtitle,
                    mode = remote.mode,
                    tracks = tracks,
                )
            } else {
                val merged = (existing.tracks + tracks).distinctSongs()
                if (merged.size > existing.tracks.size) {
                    playlistRepository.replaceTracksForSync(existing.id, merged, existing.tracks)
                }
            }
        }
    }

    private suspend fun pushLikedTracks(user: com.google.firebase.firestore.DocumentReference) {
        val collection = user.collection(LIKED_TRACKS)
        val now = System.currentTimeMillis()
        val tracks = playlistRepository.getLikedSongs()?.tracks.orEmpty()
            .mapNotNull { it.toCloudTrack(now) }
        val currentIds = tracks.associateBy { it.documentId() }
        val existing = collection.get().awaitTask()
        for (track in tracks) {
            collection.document(track.documentId()).set(track.toMap()).awaitTask()
        }
        existing.documents
            .map { it.id }
            .filterNot(currentIds::containsKey)
            .forEach { collection.document(it).delete().awaitTask() }
    }

    private suspend fun pushPlaylists(user: com.google.firebase.firestore.DocumentReference) {
        val collection = user.collection(PLAYLISTS)
        val playlists = playlistRepository.getAll()
            .filter { it.mode != LIKED_SONGS_MODE && it.mode != LOCAL_SONGS_MODE }
        val now = System.currentTimeMillis()
        val currentIds = playlists.associateBy { it.id.toString() }
        val existing = collection.get().awaitTask()
        for (playlist in playlists) {
            collection.document(playlist.id.toString())
                .set(playlist.toCloudMap(now))
                .awaitTask()
        }
        existing.documents
            .map { it.id }
            .filterNot(currentIds::containsKey)
            .forEach { collection.document(it).delete().awaitTask() }
    }

    private suspend fun runCloud(label: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLog.w(TAG, "Cloud library $label failed", error)
        }
    }

    private fun GeneratedTrack.toCloudTrack(now: Long): CloudTrack? {
        val youtubeId = youtubeVideoIdOrNull()
        val soundCloudId = soundCloudRefOrNull()
        val (id, source) = when {
            !youtubeId.isNullOrBlank() -> youtubeId to CloudSource.YOUTUBE
            !soundCloudId.isNullOrBlank() -> soundCloudId to CloudSource.SOUNDCLOUD
            // Imported device files are not account content.
            else -> return null
        }
        val key = "$source:$id"
        val cloud = CloudTrack(
            id = id,
            source = source,
            title = name,
            artist = artist,
            artworkUrl = artworkUrl,
            durationMs = durationMs,
            addedAt = addedAtById[key] ?: now,
        )
        addedAtById[cloud.identityKey()] = cloud.addedAt
        return cloud
    }

    private fun CloudTrack.identityKey(): String = "$source:$id"

    private fun CloudTrack.documentId(): String = stableDocumentId(identityKey())

    private fun stableDocumentId(key: String): String =
        UUID.nameUUIDFromBytes(key.toByteArray()).toString()

    private fun CloudTrack.toMap(): Map<String, Any?> = buildMap {
        put("id", id)
        put("source", source)
        put("title", title)
        put("artist", artist)
        put("artworkUrl", artworkUrl)
        put("durationMs", durationMs)
        put("addedAt", addedAt)
    }

    private fun CloudTrack.toGeneratedTrack(): GeneratedTrack? = when (source) {
        CloudSource.YOUTUBE -> GeneratedTrack(
            name = title,
            artist = artist,
            artworkUrl = artworkUrl,
            durationMs = durationMs,
            url = "https://music.youtube.com/watch?v=$id",
        )
        CloudSource.SOUNDCLOUD -> GeneratedTrack(
            name = title,
            artist = artist,
            artworkUrl = artworkUrl,
            durationMs = durationMs,
            url = if (id.startsWith("http", ignoreCase = true)) id else "soundcloud://track/$id",
        )
        else -> null
    }

    private fun SavedPlaylist.toCloudMap(now: Long): Map<String, Any?> = buildMap {
        put("id", id.toString())
        put("title", title)
        put("subtitle", subtitle)
        put("mode", mode)
        put("createdAt", createdAtMillis)
        put("isPinned", isPinned)
        put("tracks", tracks.mapNotNull { it.toCloudTrack(now)?.toMap() })
    }

    private fun DocumentSnapshot.toCloudTrack(): CloudTrack? {
        val id = getString("id")?.takeIf(String::isNotBlank) ?: return null
        val source = getString("source")?.takeIf(String::isNotBlank) ?: return null
        return CloudTrack(
            id = id,
            source = source,
            title = getString("title") ?: "Untitled",
            artist = getString("artist") ?: "Unknown artist",
            artworkUrl = getString("artworkUrl"),
            durationMs = getLong("durationMs"),
            addedAt = getLong("addedAt") ?: 0L,
        )
    }

    private fun DocumentSnapshot.toCloudPlaylist(): CloudPlaylist? {
        val id = getString("id")?.toLongOrNull()
            ?: id.toLongOrNull()
            ?: return null
        val title = getString("title")?.takeIf(String::isNotBlank) ?: return null
        val rawTracks: List<*> = get("tracks") as? List<*> ?: emptyList<Any>()
        val tracks = rawTracks.mapNotNull { (it as? Map<*, *>)?.toCloudTrack() }
        return CloudPlaylist(
            id = id,
            title = title,
            subtitle = getString("subtitle").orEmpty(),
            mode = getString("mode") ?: "custom",
            tracks = tracks,
            createdAtMillis = getLong("createdAt") ?: id,
            isPinned = getBoolean("isPinned") ?: false,
        )
    }

    private fun Map<*, *>.toCloudTrack(): CloudTrack? {
        val id = this["id"] as? String ?: return null
        val source = this["source"] as? String ?: return null
        return CloudTrack(
            id = id,
            source = source,
            title = this["title"] as? String ?: "Untitled",
            artist = this["artist"] as? String ?: "Unknown artist",
            artworkUrl = this["artworkUrl"] as? String,
            durationMs = (this["durationMs"] as? Number)?.toLong(),
            addedAt = (this["addedAt"] as? Number)?.toLong() ?: 0L,
        )
    }

    private companion object {
        const val TAG = "CloudLibrary"
        const val USERS = "users"
        const val LIKED_TRACKS = "liked_tracks"
        const val PLAYLISTS = "playlists"
        const val CHANGE_DEBOUNCE_MS = 900L
    }
}
