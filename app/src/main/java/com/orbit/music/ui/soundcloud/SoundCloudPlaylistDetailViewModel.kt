package com.orbit.music.ui.soundcloud

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orbit.music.data.soundcloud.SoundCloudLibraryManager
import com.orbit.music.data.soundcloud.SoundCloudPlaylist
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SoundCloudPlaylistUiState(
    val playlist: SoundCloudPlaylist? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
class SoundCloudPlaylistDetailViewModel @Inject constructor(
    private val library: SoundCloudLibraryManager,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SoundCloudPlaylistUiState())
    val uiState: StateFlow<SoundCloudPlaylistUiState> = _uiState.asStateFlow()

    fun load(playlistId: String) {
        viewModelScope.launch {
            _uiState.value = SoundCloudPlaylistUiState()
            try {
                _uiState.value = SoundCloudPlaylistUiState(
                    playlist = library.loadPlaylist(playlistId),
                    isLoading = false,
                )
            } catch (cancellation: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw cancellation
            } catch (e: Exception) {
                _uiState.value = SoundCloudPlaylistUiState(isLoading = false, error = e.message ?: "Couldn't load playlist")
            }
        }
    }
}
