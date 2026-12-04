package com.pulse.music.data.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.common.api.ApiException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.pulse.music.R
import com.pulse.music.diagnostics.AppLog

/**
 * One-tap Google sign-in through Android Credential Manager.
 *
 * The consent sheet and the account picker belong to Google Play Services; the
 * app only receives the ID token, which [FirebaseAccountRepository] exchanges
 * for a Firebase session. No OAuth secret lives in the app.
 */
object GoogleCredentialSignIn {

    private const val TAG = "GoogleCredentialSignIn"

    /** Unwraps the Activity Credential Manager needs to show its sheet. */
    fun activityOf(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    suspend fun requestIdToken(activity: Activity): Result<String> {
        val webClientId = webClientId(activity)
            ?: return Result.failure(
                AccountAuthException(
                    activity.getString(R.string.account_google_needs_config),
                    failure = AccountAuthFailure.NOT_CONFIGURED,
                ),
            )
        val credentialManager = runCatching { CredentialManager.create(activity) }.getOrElse { error ->
            return Result.failure(
                AccountAuthException(
                    activity.getString(R.string.account_google_provider_error),
                    error,
                    AccountAuthFailure.PROVIDER,
                ),
            )
        }
        // filterByAuthorizedAccounts(false): also offer accounts that never signed
        // in to this app, which is what makes the very first tap work.
        // autoSelect(false): the button must always show the account picker
        // instead of silently reusing the last account.
        val oneTapRequest = GetCredentialRequest.Builder()
            .addCredentialOption(
                GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setAutoSelectEnabled(false)
                    .setServerClientId(webClientId)
                    .build(),
            )
            .build()
        // The quick sheet only lists accounts Play Services already knows about.
        // No saved account throws NoCredentialException, which is the only case
        // that may open the full "Sign in with Google" sheet (it can add an
        // account). A dismissed sheet stays cancelled: reopening a second sheet
        // right after the user closed the first one is not what they asked for.
        val signInRequest = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
            .build()
        return try {
            val credential = try {
                credentialManager.getCredential(activity, oneTapRequest).credential
            } catch (noAccounts: NoCredentialException) {
                logFailure("one-tap/no-credential", noAccounts)
                credentialManager.getCredential(activity, signInRequest).credential
            }
            idTokenFrom(activity, credential)
        } catch (error: GetCredentialCancellationException) {
            logFailure("request", error)
            Result.failure(
                AccountAuthException(
                    activity.getString(R.string.account_google_cancelled),
                    error,
                    AccountAuthFailure.CANCELLED,
                ),
            )
        } catch (error: NoCredentialException) {
            logFailure("request", error)
            Result.failure(
                AccountAuthException(
                    activity.getString(R.string.account_google_no_account),
                    error,
                    AccountAuthFailure.NO_ACCOUNT,
                ),
            )
        } catch (error: GoogleIdTokenParsingException) {
            // The token shape/caller id did not match the configured client.
            logFailure("id-token", error)
            Result.failure(
                AccountAuthException(
                    activity.getString(R.string.account_google_token_rejected),
                    error,
                    AccountAuthFailure.NOT_CONFIGURED,
                ),
            )
        } catch (error: GetCredentialProviderConfigurationException) {
            logFailure("provider-config", error)
            Result.failure(
                AccountAuthException(
                    googleSignInMessage(activity, error),
                    error,
                    AccountAuthFailure.PROVIDER,
                ),
            )
        } catch (error: GetCredentialException) {
            logFailure("request", error)
            Result.failure(
                AccountAuthException(
                    googleSignInMessage(activity, error),
                    error,
                    AccountAuthFailure.PROVIDER,
                ),
            )
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // Play Services sometimes surfaces a bare ApiException (10, 12500)
            // instead of a GetCredentialException. Without this catch it escaped
            // the ViewModel coroutine, so the sheet closed and the screen looked
            // like it had silently returned with nothing to show.
            logFailure("request/unwrapped", error)
            Result.failure(
                AccountAuthException(
                    googleSignInMessage(activity, error),
                    error,
                    AccountAuthFailure.PROVIDER,
                ),
            )
        }
    }

    /**
     * Play Services reports developer-side failures as bare status codes —
     * `10` DEVELOPER_ERROR, `12500` SIGN_IN_FAILED — wrapped in exceptions whose
     * `message` is null or a code-only string. Turn them into a sentence the
     * listener can act on instead of leaving the sheet's dismissal unexplained.
     */
    private fun googleSignInMessage(activity: Activity, error: Throwable): String {
        val code = googleStatusCode(error)
        return when (code) {
            7 -> activity.getString(R.string.account_error_network)
            10 -> activity.getString(R.string.account_google_config_error)
            4, 8, 16, 17, 12500 -> activity.getString(R.string.account_google_provider_error)
            12501 -> activity.getString(R.string.account_google_cancelled)
            12502 -> activity.getString(R.string.account_google_in_progress)
            null -> when (error) {
                is GetCredentialProviderConfigurationException ->
                    activity.getString(R.string.account_google_config_error)
                is GetCredentialInterruptedException,
                is GetCredentialUnknownException ->
                    activity.getString(R.string.account_google_provider_error)
                is GoogleIdTokenParsingException ->
                    activity.getString(R.string.account_google_token_rejected)
                else -> activity.getString(R.string.account_auth_generic_error)
            }
            else -> activity.getString(R.string.account_google_failed_with_code, code)
        }
    }

    /** Finds the Play Services status code in the exception chain or its text. */
    private fun googleStatusCode(error: Throwable): Int? {
        error.causes().forEach { cause ->
            if (cause is ApiException) return cause.statusCode
            val text = (cause as? GetCredentialException)?.errorMessage?.toString()
                ?: cause.message
            text?.let { STATUS_CODE_PREFIX.find(it) }?.let { match ->
                return match.groupValues[1].toIntOrNull()
            }
        }
        return null
    }

    private fun Throwable.causes(): Sequence<Throwable> =
        generateSequence(this) { it.cause }.take(12)

    /** Play Services prefixes its own errors with the numeric status code. */
    private val STATUS_CODE_PREFIX = Regex("""(?:^|\s)(\d{1,5}):\s""")

    /**
     * Credential Manager hides the real cause in `type`/`errorMessage`, so both
     * are logged before the user-facing message is picked. This is what makes a
     * failed button press diagnosable from `adb logcat` and the diagnostics file.
     */
    private fun logFailure(stage: String, error: Throwable) {
        val credentialError = error as? GetCredentialException
        val errorCode = credentialError?.errorMessage?.toString()?.takeIf(String::isNotBlank)
            ?: error.message?.takeIf(String::isNotBlank)
            ?: "none"
        AppLog.w(
            TAG,
            "Google sign-in failed at $stage: ${error::class.java.simpleName} " +
                "type=${credentialError?.type ?: "n/a"} errorCode=$errorCode " +
                "googleCode=${googleStatusCode(error) ?: "n/a"}",
            error,
        )
    }

    /** GoogleIdTokenCredential is a CustomCredential, not a passkey. */
    private fun idTokenFrom(activity: Activity, credential: Credential): Result<String> {
        if (credential is CustomCredential && credential.type in GOOGLE_ID_TOKEN_TYPES) {
            val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val idToken = googleCredential.idToken
            if (!idToken.isNullOrBlank()) return Result.success(idToken)
        }
        return Result.failure(
            AccountAuthException(
                activity.getString(R.string.account_auth_generic_error),
                failure = AccountAuthFailure.PROVIDER,
            ),
        )
    }

    private val GOOGLE_ID_TOKEN_TYPES = setOf(
        GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
        GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL,
    )

    /**
     * Firebase needs the *web* client ID (client_type 3) as serverClientId. The
     * google-services plugin generates it as `default_web_client_id`; looking it
     * up by name keeps this file compiling before that file exists.
     */
    private fun webClientId(context: Context): String? {
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (id == 0) return null
        return runCatching { context.getString(id) }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
