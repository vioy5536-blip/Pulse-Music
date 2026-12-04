package com.pulse.music.ui.account

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulse.music.data.auth.AccountAuthException
import com.pulse.music.data.auth.AccountAuthFailure
import com.pulse.music.data.auth.FirebaseAccountRepository
import com.pulse.music.data.auth.GoogleCredentialSignIn
import com.pulse.music.data.local.PulseProfilePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PulseAccountMode { SIGN_IN, REGISTER }

data class PulseAccountUiState(
    val mode: PulseAccountMode = PulseAccountMode.SIGN_IN,
    val name: String = "",
    val login: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    /** Kept in the ViewModel so the eye toggle survives rotation, process
     *  recreation of the composition and switching between Sign in/Register. */
    val passwordVisible: Boolean = false,
    val confirmPasswordVisible: Boolean = false,
    val nameError: String? = null,
    val loginError: String? = null,
    val passwordError: String? = null,
    val confirmPasswordError: String? = null,
    val error: String? = null,
    val notice: String? = null,
    val isBusy: Boolean = false,
)

@HiltViewModel
class PulseAccountViewModel @Inject constructor(
    private val accounts: FirebaseAccountRepository,
    private val pulseProfile: PulseProfilePreferences,
) : ViewModel() {
    private val _uiState = MutableStateFlow(PulseAccountUiState())
    val uiState: StateFlow<PulseAccountUiState> = _uiState.asStateFlow()

    /** Firebase user for the profile header; null while signed out. */
    val account: StateFlow<FirebaseAccountRepository.Account?> = accounts.account

    /** False until app/google-services.json is part of the build. */
    val isConfigured: Boolean get() = accounts.isConfigured

    fun setMode(mode: PulseAccountMode) {
        // Field contents reset per mode, but the eye toggles are a view
        // preference: keep whatever the user chose.
        val keep = _uiState.value
        _uiState.value = PulseAccountUiState(
            mode = mode,
            passwordVisible = keep.passwordVisible,
            confirmPasswordVisible = keep.confirmPasswordVisible,
        )
    }

    fun onNameChange(value: String) =
        _uiState.update { it.copy(name = value, nameError = null, error = null, notice = null) }

    fun onLoginChange(value: String) =
        _uiState.update { it.copy(login = value, loginError = null, error = null, notice = null) }

    fun onPasswordChange(value: String) =
        _uiState.update { it.copy(password = value, passwordError = null, error = null, notice = null) }

    fun onConfirmPasswordChange(value: String) =
        _uiState.update {
            it.copy(confirmPassword = value, confirmPasswordError = null, error = null, notice = null)
        }

    fun togglePasswordVisibility() =
        _uiState.update { it.copy(passwordVisible = !it.passwordVisible) }

    fun toggleConfirmPasswordVisibility() =
        _uiState.update { it.copy(confirmPasswordVisible = !it.confirmPasswordVisible) }

    /**
     * One-tap Google sign-in: Credential Manager returns a Google ID token,
     * Firebase exchanges it for a session. Must be called with an Activity so
     * Play Services can show its account sheet.
     */
    fun signInWithGoogle(activity: Activity) {
        if (_uiState.value.isBusy) return
        if (!accounts.isConfigured) {
            _uiState.update { it.copy(error = accounts.notConfiguredMessage) }
            return
        }
        _uiState.update { it.copy(isBusy = true, error = null, notice = null) }
        viewModelScope.launch {
            val token = GoogleCredentialSignIn.requestIdToken(activity)
            val idToken = token.getOrElse { error ->
                val authError = error as? AccountAuthException
                _uiState.update {
                    // A dismissed Google sheet is not a failure: show it as a
                    // notice and keep the button ready for another tap, while a
                    // configuration/provider problem stays a real error.
                    if (authError?.failure == AccountAuthFailure.CANCELLED) {
                        it.copy(
                            isBusy = false,
                            error = null,
                            notice = authError.message,
                        )
                    } else {
                        it.copy(
                            isBusy = false,
                            error = authError?.message
                                ?: error.message
                                ?: "Google sign-in failed",
                        )
                    }
                }
                return@launch
            }
            accounts.signInWithGoogleIdToken(idToken)
                .onSuccess {
                    _uiState.value = PulseAccountUiState(
                        passwordVisible = _uiState.value.passwordVisible,
                        confirmPasswordVisible = _uiState.value.confirmPasswordVisible,
                    )
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            error = error.message ?: "Google sign-in failed",
                        )
                    }
                }
        }
    }

    /** Google needs an Activity context; the host screen could not provide one. */
    fun onGoogleUnavailable() {
        _uiState.update {
            it.copy(error = "Google sign-in is not available on this screen. Reopen the account page and try again.")
        }
    }

    fun submit() {
        val checked = validate(_uiState.value)
        if (checked.hasErrors()) {
            _uiState.value = checked
            return
        }
        _uiState.update { it.copy(isBusy = true, error = null, notice = null) }
        viewModelScope.launch {
            val working = _uiState.value
            val result = if (working.mode == PulseAccountMode.REGISTER) {
                accounts.registerWithEmail(
                    email = working.login.trim(),
                    password = working.password,
                    displayName = working.name,
                )
            } else {
                accounts.signInWithEmail(working.login.trim(), working.password)
            }
            result
                .onSuccess {
                    _uiState.value = PulseAccountUiState(
                        passwordVisible = working.passwordVisible,
                        confirmPasswordVisible = working.confirmPasswordVisible,
                    )
                }
                .onFailure { error ->
                    // Keep the typed email, drop the passwords, keep the toggles.
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            password = "",
                            confirmPassword = "",
                            error = error.message ?: "Authentication failed",
                        )
                    }
                }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            accounts.signOut()
            // The local profile used to be the launch gate; clear it as well so
            // "Sign out" cannot leave another identity signed in.
            runCatching { pulseProfile.signOut() }
            _uiState.value = PulseAccountUiState(
                passwordVisible = _uiState.value.passwordVisible,
                confirmPasswordVisible = _uiState.value.confirmPasswordVisible,
                notice = "Signed out.",
            )
        }
    }

    private fun validate(state: PulseAccountUiState): PulseAccountUiState {
        if (state.mode == PulseAccountMode.SIGN_IN) {
            return state.copy(
                loginError = if (state.login.isBlank()) "Enter your email." else null,
                passwordError = if (state.password.isBlank()) "Enter your password." else null,
                confirmPasswordError = null,
            )
        }
        val name = state.name.trim()
        val login = state.login.trim()
        return state.copy(
            nameError = when {
                name.length < 2 -> "Name must be at least 2 characters."
                name.length > 40 -> "Name must be at most 40 characters."
                else -> null
            },
            loginError = if (!EMAIL_REGEX.matches(login)) {
                "Enter a valid email address."
            } else null,
            passwordError = when {
                state.password.length < 8 -> "Password must be at least 8 characters."
                state.password.length > 128 -> "Password must be at most 128 characters."
                else -> null
            },
            confirmPasswordError = if (state.password != state.confirmPassword) {
                "Passwords don't match."
            } else null,
        )
    }

    private fun PulseAccountUiState.hasErrors(): Boolean =
        nameError != null || loginError != null || passwordError != null || confirmPasswordError != null

    private companion object {
        val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    }
}
