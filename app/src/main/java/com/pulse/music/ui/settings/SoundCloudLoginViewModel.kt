package com.pulse.music.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulse.music.data.soundcloud.SoundCloudApiClient
import com.pulse.music.data.soundcloud.SoundCloudAuthManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SoundCloudLoginUiState(
    val verifying: Boolean = false,
    val connectedName: String? = null,
    val errorMessage: String? = null,
)

@HiltViewModel
class SoundCloudLoginViewModel @Inject constructor(
    private val auth: SoundCloudAuthManager,
    private val api: SoundCloudApiClient,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SoundCloudLoginUiState())
    val uiState: StateFlow<SoundCloudLoginUiState> = _uiState.asStateFlow()

    fun attemptConnect(token: String) {
        if (token.isBlank() || _uiState.value.verifying || _uiState.value.connectedName != null) return
        viewModelScope.launch {
            _uiState.value = SoundCloudLoginUiState(verifying = true)
            try {
                // Verify the web token first: saving it unchecked would mark a
                // dead session as connected and every later call would 401.
                val account = try {
                    api.fetchAccount(token)
                } catch (cancellation: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    throw cancellation
                } catch (e: Exception) {
                    _uiState.value = SoundCloudLoginUiState(
                        errorMessage = "SoundCloud rejected this session. Please sign in again.",
                    )
                    return@launch
                }
                val username = account.username.takeIf(String::isNotBlank) ?: "SoundCloud"
                auth.saveSession(token, username, account.avatarUrl)
                _uiState.value = SoundCloudLoginUiState(connectedName = username)
            } catch (cancellation: CancellationException) {
                currentCoroutineContext().ensureActive()
                throw cancellation
            } catch (e: Exception) {
                _uiState.value = SoundCloudLoginUiState(
                    errorMessage = "Couldn't finish SoundCloud sign-in. Please try again.",
                )
            }
        }
    }
}
