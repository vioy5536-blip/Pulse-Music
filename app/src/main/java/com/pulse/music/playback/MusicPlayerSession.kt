package com.pulse.music.playback

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import com.pulse.music.data.local.musicHapticsConfig
import com.pulse.music.data.lyrics.LyricLine
import com.pulse.music.data.lyrics.LyricsResult
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import android.media.MediaCodecList
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.ts.AdtsExtractor
import com.pulse.music.R
import com.pulse.music.data.download.Fmp4IndexBuilder
import com.pulse.music.data.plugin.SegmentedMpdBuilder
import coil.imageLoader
import coil.request.ImageRequest
import com.pulse.music.data.discover.DiscoverRepository
import com.pulse.music.data.generate.GeneratedTrack
import com.pulse.music.data.generate.youtubeVideoIdOrNull
import com.pulse.music.data.local.MiscSettings
import com.pulse.music.data.local.CacheStoragePolicy
import com.pulse.music.data.local.AdaptiveCacheEvictor
import com.pulse.music.data.local.EqualizerPreferences
import com.pulse.music.data.local.SettingsPreferences
import com.pulse.music.data.local.db.DownloadedTrackEntity
import com.pulse.music.data.music.InnerTubeMusicApi
import com.pulse.music.data.music.ConfirmedUnplayableMediaException
import com.pulse.music.data.music.YouTubeAudioStream
import com.pulse.music.data.music.YouTubeMusicTrack
import com.pulse.music.data.music.YOUTUBE_WEB_USER_AGENT
import com.pulse.music.data.lossless.LosslessAudioStream
import com.pulse.music.data.lossless.LosslessMusicApi
import com.pulse.music.data.network.NetworkMonitor
import com.pulse.music.data.playlist.PlaylistRepository
import com.pulse.music.data.plugin.ModuleDrmFactory
import com.pulse.music.data.plugin.SegmentedDashBridge
import com.pulse.music.data.plugin.stableCacheKey
import com.pulse.music.data.recommend.RecommendationRepository
import com.pulse.music.data.ytmusic.YtMusicAuthManager
import com.pulse.music.playback.resolve.MetadataLog
import com.pulse.music.playback.resolve.PlaybackStartupLog
import com.pulse.music.playback.resolve.StreamCache
import com.pulse.music.playback.resolve.StreamResolveCoordinator
import com.pulse.music.playback.resolve.TrackIdentity
import com.pulse.music.playback.resolve.playbackIdentity
import com.pulse.music.playback.resolve.toYouTubeAudioStream
import com.pulse.music.playback.usb.UsbExclusivePrefs
import com.pulse.music.widget.WidgetUpdater
import kotlinx.coroutines.flow.first
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.isActive
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random


internal fun MusicPlayer.restorePlaybackSession(): Boolean {
        val raw = playbackPreferences.getString(PLAYBACK_SESSION_KEY, null) ?: return false
        val session = runCatching {
            persistenceJson.decodeFromString<PersistedPlaybackSession>(raw)
        }.getOrElse {
            clearPersistedPlaybackSession()
            return false
        }
        val restoredQueue = session.queue
            .filter { it.title.isNotBlank() && it.artist.isNotBlank() }
            .map {
                val isLocal = it.playbackUrl?.let { url ->
                    url.startsWith("/") || url.startsWith("content://") || url.startsWith("file://")
                } == true
                if (isLocal) it else it.copy(playbackUrl = null, playbackMimeType = null)
            }
        if (restoredQueue.isEmpty()) {
            clearPersistedPlaybackSession()
            return false
        }
        val restoredIndex = session.currentIndex.coerceIn(restoredQueue.indices)
        discoverQueueActive = session.isEndlessQueue && session.sourceLabel == "Discover"
        radioQueueActive = session.isEndlessQueue && session.sourceLabel != "Discover" && autoplaySimilarEnabled
        val restoredDuration = session.durationMs.takeIf { it > 0L }
            ?: restoredQueue[restoredIndex].durationMs
            ?: findKnownDuration(restoredQueue[restoredIndex])
            ?: 0L
        _state.update { live -> MusicPlayerState(
            current = restoredQueue[restoredIndex],
            queue = restoredQueue,
            currentIndex = restoredIndex,
            sourceLabel = session.sourceLabel,
            isEndlessQueue = session.isEndlessQueue,
            positionMs = session.positionMs.coerceAtLeast(0),
            durationMs = restoredDuration,
            shuffleEnabled = session.shuffleEnabled,
            repeatMode = session.repeatMode,
            speed = session.speed,
            pitch = session.pitch,
        ).withSubsystemStateFrom(live) }
        durationOwnerMediaId = restoredQueue[restoredIndex].mediaIdKey()
        pendingRestoredSession = session.copy(
            queue = restoredQueue,
            currentIndex = restoredIndex,
        )
        restoredQueue[restoredIndex].videoId?.takeIf(String::isNotBlank)?.let { videoId ->
            applicationScope.launch(Dispatchers.IO) { innerTube.warmPlaybackCipher(videoId) }
        }
        return true
    }

    /**
     * Narrow gate for the dead-videoId rematch: only explicit unplayability
     * (video removed, region-locked, no playable format) â€” never transient
     * network trouble, which must reach the normal retry path untouched.
     */
internal fun MusicPlayer.isDeadVideoIdFailure(error: Throwable): Boolean =
        error.causeChain().any { cause ->
            cause is ConfirmedUnplayableMediaException ||
                (cause is java.io.IOException && cause.message?.let { msg ->
                    msg.contains("Unable to resolve a playable audio stream", ignoreCase = true) ||
                    msg.contains("No reliable YouTube Music match found", ignoreCase = true) ||
                    msg.contains("No playable match found", ignoreCase = true)
                } == true)
        }

internal fun MusicPlayer.isExplicitlyUnplayableFailure(error: Throwable): Boolean =
        error.causeChain().any { cause ->
            cause is ConfirmedUnplayableMediaException ||
                (cause is java.io.IOException && cause.message?.let { msg ->
                    msg.contains("No reliable YouTube Music match found", ignoreCase = true) ||
                    msg.contains("No playable match found", ignoreCase = true) ||
                    msg.contains("Unable to resolve a playable audio stream", ignoreCase = true) ||
                    msg.contains("No video ID or search query available", ignoreCase = true) ||
                    msg.contains("Rejected mismatched stream", ignoreCase = true) ||
                    msg.contains("No audio stream available", ignoreCase = true)
                } == true)
        }

internal fun MusicPlayer.isUnsupportedMediaFailure(error: Throwable): Boolean =
        error.causeChain().filterIsInstance<PlaybackException>().any {
            it.errorCode in PERMANENT_PLAYBACK_ERROR_CODES
        }

internal fun Throwable.causeChain(): Sequence<Throwable> =
        generateSequence(this) { it.cause }.take(12)

internal fun MusicPlayer.persistPlaybackSession() {
        val snapshot = _state.value
        val sourceQueue = snapshot.queue.ifEmpty {
            snapshot.current?.let(::listOf).orEmpty()
        }
        if (sourceQueue.isEmpty()) return
        val sourceIndex = snapshot.currentIndex.coerceIn(sourceQueue.indices)
        // A queue that fits is saved whole. Trimming played songs off the
        // front shrank playlists after a restart, and under shuffle those
        // "earlier" list positions are usually songs that have not played yet.
        val startIndex = if (sourceQueue.size <= MAX_PERSISTED_QUEUE_SIZE) 0
        else (sourceIndex - RESTORED_PREVIOUS_TRACKS).coerceAtLeast(0)
        val endIndex = minOf(sourceQueue.size, startIndex + MAX_PERSISTED_QUEUE_SIZE)
        val persistedIndex = sourceIndex - startIndex
        val persistedShuffleOrder = if (
            snapshot.shuffleEnabled && startIndex == 0 && endIndex == sourceQueue.size &&
            Looper.myLooper() == Looper.getMainLooper() && playerDelegate.isInitialized() &&
            player.shuffleModeEnabled && player.mediaItemCount == sourceQueue.size
        ) currentPlayOrder() else emptyList()
        // The signature is built before the queue is copied: refresh() calls
        // this on every player event, and stripping up to 200 tracks (one
        // queueKey() string each) on the main thread during startup was pure
        // work whenever the signature had not moved. An unchanged signature
        // means the saved session would be byte-identical.
        val signature = buildString {
            append(endIndex - startIndex).append('|')
            append(persistedIndex).append('|')
            append(sourceQueue[sourceIndex].queueKey()).append('|')
            append(snapshot.positionMs / POSITION_PERSIST_INTERVAL_MS).append('|')
            append(snapshot.sourceLabel).append('|')
            append(snapshot.isEndlessQueue).append('|')
            append(snapshot.shuffleEnabled).append('|')
            append(snapshot.repeatMode).append('|')
            append(snapshot.speed).append('|')
            append(snapshot.pitch).append('|')
            append(persistedShuffleOrder.hashCode())
        }
        if (signature == lastPersistedSignature) return
        val persistedQueue = sourceQueue.subList(startIndex, endIndex).map {
            val isLocal = it.playbackUrl?.let { url ->
                url.startsWith("/") || url.startsWith("content://") || url.startsWith("file://")
            } == true
            if (isLocal) it else it.copy(playbackUrl = null, playbackMimeType = null)
        }
        val currentDuration = snapshot.durationMs.takeIf { it > 0L }
            ?: snapshot.current?.durationMs
            ?: 0L
        val session = PersistedPlaybackSession(
            queue = persistedQueue,
            currentIndex = persistedIndex,
            positionMs = snapshot.positionMs.coerceAtLeast(0),
            sourceLabel = snapshot.sourceLabel,
            isEndlessQueue = snapshot.isEndlessQueue,
            shuffleEnabled = snapshot.shuffleEnabled,
            repeatMode = snapshot.repeatMode,
            speed = snapshot.speed,
            pitch = snapshot.pitch,
            durationMs = currentDuration,
            shuffleOrder = persistedShuffleOrder,
        )
        lastPersistedSignature = signature
        val generation = ++persistenceGeneration
        playbackPersistenceJob?.cancel()
        playbackPersistenceJob = applicationScope.launch(Dispatchers.IO) {
            val encoded = runCatching { persistenceJson.encodeToString(session) }.getOrNull()
                ?: return@launch
            synchronized(playbackPersistenceLock) {
                if (generation == persistenceGeneration) {
                    playbackPreferences.edit().putString(PLAYBACK_SESSION_KEY, encoded).apply()
                }
            }
        }
    }

internal fun MusicPlayer.clearPersistedPlaybackSession() {
        pendingRestoredSession = null
        persistenceGeneration++
        playbackPersistenceJob?.cancel()
        playbackPersistenceJob = null
        lastPersistedSignature = ""
        synchronized(playbackPersistenceLock) {
            playbackPreferences.edit().remove(PLAYBACK_SESSION_KEY).apply()
        }
    }

