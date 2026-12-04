package com.orbit.music.ui.vibe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.music.data.discover.DiscoverRepository
import com.orbit.music.data.generate.GeneratedTrack
import com.orbit.music.playback.MusicPlayer
import com.orbit.music.playback.toPlayableTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Moods shape the pulse and the wording only; the tracks stay the same
 *  personalised pool the Discover feed already maintains, so the tab needs no
 *  network path of its own. */
enum class VibeMood(val hueShift: Float, val energy: Float) {
    SOFT(0f, 0.85f),
    WARM(12f, 1f),
    ELECTRIC(26f, 1.35f),
    NIGHT(-10f, 0.7f),
}

data class VibeUiState(
    val tracks: List<GeneratedTrack> = emptyList(),
    val mood: VibeMood = VibeMood.SOFT,
    val loading: Boolean = false,
    val loaded: Boolean = false,
)

@HiltViewModel
class VibeViewModel @Inject constructor(
    private val discoverRepository: DiscoverRepository,
    private val musicPlayer: MusicPlayer,
) : ViewModel() {

    private val _state = MutableStateFlow(VibeUiState())
    val state: StateFlow<VibeUiState> = _state.asStateFlow()

    init {
        // Whatever Discover already ranked for this session is shown at once;
        // a batch is only fetched when that pool is still empty.
        val cached = discoverRepository.getCachedFeed()
        if (cached.isNotEmpty()) {
            _state.value = VibeUiState(tracks = cached.take(BATCH), loaded = true)
        } else {
            refresh()
        }
    }

    fun selectMood(mood: VibeMood) {
        _state.update { it.copy(mood = mood) }
    }

    fun refresh() {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                // Ranking, exclusions and the taste profile are IO-bound; keep
                // them off the UI dispatcher like the rest of the app.
                val batch = withContext(Dispatchers.IO) { discoverRepository.nextBatch(BATCH) }
                _state.update { live ->
                    live.copy(
                        tracks = batch.ifEmpty { discoverRepository.getCachedFeed().take(BATCH) },
                        loading = false,
                        loaded = true,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _state.update { live ->
                    live.copy(
                        tracks = live.tracks.ifEmpty { discoverRepository.getCachedFeed().take(BATCH) },
                        loading = false,
                        loaded = true,
                    )
                }
            }
        }
    }

    /** Starts the vibe queue on the existing player; the radio continuation
     *  keeps it growing exactly like Discover does. */
    fun playFrom(index: Int = 0) {
        val tracks = _state.value.tracks
        if (tracks.isEmpty()) return
        musicPlayer.playQueue(
            tracks = tracks.map { it.toPlayableTrack() },
            startIndex = index.coerceIn(tracks.indices),
            sourceLabel = "Your Vibe",
            enableRadioContinuation = true,
        )
    }

    private companion object {
        const val BATCH = 12
    }
}
