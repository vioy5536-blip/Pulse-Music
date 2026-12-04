package com.orbit.music.data.auth

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.userProfileChangeRequest
import com.orbit.music.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Thrown for every account failure so the UI can show [message] as-is. */
enum class AccountAuthFailure { CANCELLED, NO_ACCOUNT, NOT_CONFIGURED, PROVIDER }

class AccountAuthException(
    message: String,
    cause: Throwable? = null,
    val failure: AccountAuthFailure = AccountAuthFailure.PROVIDER,
) : Exception(message, cause)

/**
 * Firebase Authentication wrapper (Google one-tap and email/password).
 *
 * The Firebase Gradle plugin is applied only when `app/google-services.json`
 * exists (see app/build.gradle.kts), so the file can be missing on a fresh
 * checkout. In that case [auth] is null, [isConfigured] is false and every call
 * fails with a readable message instead of initialising a broken FirebaseApp.
 *
 * The YouTube Music session ([com.orbit.music.data.ytmusic.YtMusicAuthManager])
 * is a separate, untouched source binding: connecting YouTube stays optional.
 */
@Singleton
class FirebaseAccountRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class Account(
        val uid: String,
        val email: String?,
        val displayName: String?,
        val photoUrl: String?,
    ) {
        /** What the profile header shows: display name, else the email local part. */
        val label: String
            get() = displayName?.takeIf { it.isNotBlank() }
                ?: email?.substringBefore('@')?.takeIf { it.isNotBlank() }
                ?: "Listener"
    }

    private val auth: FirebaseAuth? = runCatching {
        val app = FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(context)
        // A FirebaseApp built without google-services.json has no applicationId;
        // FirebaseAuth on top of it would throw on first use.
        app?.takeIf { it.options.applicationId.isNotBlank() }?.let(FirebaseAuth::getInstance)
    }.getOrNull()

    /** True once google-services.json has been added and the plugin ran. */
    val isConfigured: Boolean get() = auth != null

    private val _account = MutableStateFlow(auth?.currentUser?.toAccount())
    /** Current Firebase user, or null when signed out. Survives configuration changes. */
    val account: StateFlow<Account?> = _account.asStateFlow()

    init {
        runCatching {
            auth?.addAuthStateListener { firebaseAuth ->
                _account.value = firebaseAuth.currentUser?.toAccount()
            }
        }
    }

    /** Message shown when Firebase credentials are not in the build yet. */
    val notConfiguredMessage: String
        get() = context.getString(R.string.account_firebase_not_configured)

    suspend fun signInWithEmail(email: String, password: String): Result<Account> =
        runAuthCall {
            val user = requireBackend().signInWithEmailAndPassword(email.trim(), password).awaitTask().user
                ?: throw AccountAuthException(unexpectedMessage())
            user.toAccount() ?: throw AccountAuthException(unexpectedMessage())
        }

    suspend fun registerWithEmail(
        email: String,
        password: String,
        displayName: String,
    ): Result<Account> = runAuthCall {
        val firebaseAuth = requireBackend()
        val created = firebaseAuth.createUserWithEmailAndPassword(email.trim(), password).awaitTask().user
            ?: throw AccountAuthException(unexpectedMessage())
        val name = displayName.trim()
        if (name.isNotEmpty()) {
            created.updateProfile(userProfileChangeRequest { setDisplayName(name) }).awaitTask()
        }
        (firebaseAuth.currentUser ?: created).toAccount()
            ?: throw AccountAuthException(unexpectedMessage())
    }

    /** Exchanges a Google ID token from Credential Manager for a Firebase session. */
    suspend fun signInWithGoogleIdToken(idToken: String): Result<Account> = runAuthCall {
        if (idToken.isBlank()) throw AccountAuthException("Google returned an empty ID token.")
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val user = requireBackend().signInWithCredential(credential).awaitTask().user
            ?: throw AccountAuthException(unexpectedMessage())
        user.toAccount() ?: throw AccountAuthException(unexpectedMessage())
    }

    fun signOut() {
        runCatching { auth?.signOut() }
    }

    private fun requireBackend(): FirebaseAuth =
        auth ?: throw AccountAuthException(notConfiguredMessage)

    private fun unexpectedMessage(): String =
        context.getString(R.string.account_auth_generic_error)

    private suspend fun runAuthCall(block: suspend () -> Account): Result<Account> =
        withContext(Dispatchers.IO) {
            if (auth == null) {
                return@withContext Result.failure(AccountAuthException(notConfiguredMessage))
            }
            try {
                Result.success(block())
            } catch (error: AccountAuthException) {
                Result.failure(error)
            } catch (error: Exception) {
                Result.failure(AccountAuthException(friendlyMessage(error), error))
            }
        }

    private fun friendlyMessage(error: Exception): String {
        val fallback = error.message?.takeIf { it.isNotBlank() } ?: unexpectedMessage()
        return when (error) {
            is FirebaseAuthWeakPasswordException ->
                context.getString(R.string.account_error_weak_password)

            is FirebaseAuthInvalidUserException -> when (error.errorCode) {
                "ERROR_USER_DISABLED" -> context.getString(R.string.account_error_user_disabled)
                else -> context.getString(R.string.account_error_user_not_found)
            }

            is FirebaseAuthInvalidCredentialsException -> when (error.errorCode) {
                "ERROR_INVALID_EMAIL" -> context.getString(R.string.account_error_invalid_email)
                "ERROR_WRONG_PASSWORD" -> context.getString(R.string.account_error_wrong_password)
                // Raised by signInWithCredential when Google's ID token is
                // rejected (wrong client/SHA-1), not by email sign-in.
                "ERROR_INVALID_CREDENTIAL" -> context.getString(R.string.account_google_token_rejected)
                else -> context.getString(R.string.account_error_wrong_credentials)
            }

            is FirebaseAuthException -> when (error.errorCode) {
                "ERROR_EMAIL_ALREADY_IN_USE" -> context.getString(R.string.account_error_email_in_use)
                "ERROR_NETWORK_REQUEST_FAILED" -> context.getString(R.string.account_error_network)
                "ERROR_OPERATION_NOT_ALLOWED" -> context.getString(R.string.account_error_provider_disabled)
                "ERROR_TOO_MANY_REQUESTS" -> context.getString(R.string.account_error_too_many_requests)
                "ERROR_INVALID_EMAIL" -> context.getString(R.string.account_error_invalid_email)
                "ERROR_WEAK_PASSWORD" -> context.getString(R.string.account_error_weak_password)
                "ERROR_INVALID_CREDENTIAL" -> context.getString(R.string.account_google_token_rejected)
                else -> fallback
            }

            // Play Services can surface its own status codes through Firebase.
            is com.google.android.gms.common.api.ApiException -> when (error.statusCode) {
                7 -> context.getString(R.string.account_error_network)
                10 -> context.getString(R.string.account_google_config_error)
                else -> context.getString(R.string.account_google_provider_error)
            }

            else -> fallback
        }
    }
}

private fun FirebaseUser.toAccount(): FirebaseAccountRepository.Account? {
    if (uid.isBlank()) return null
    return FirebaseAccountRepository.Account(
        uid = uid,
        email = email,
        displayName = displayName,
        photoUrl = photoUrl?.toString(),
    )
}

/**
 * Bridges a Play Services [Task] into a coroutine without pulling in
 * kotlinx-coroutines-play-services.
 */
internal suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (task.isSuccessful) {
            @Suppress("UNCHECKED_CAST")
            continuation.resume(task.result as T)
        } else {
            continuation.resumeWithException(
                task.exception ?: AccountAuthException("Firebase request failed"),
            )
        }
    }
}
