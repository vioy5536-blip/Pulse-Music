package com.pulse.music.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.pulse.music.R
import com.pulse.music.data.auth.FirebaseAccountRepository
import com.pulse.music.data.auth.GoogleCredentialSignIn
import com.pulse.music.ui.common.ExpressiveHeader
import com.pulse.music.ui.common.adaptiveContentWidth
import com.pulse.music.ui.shell.BottomPanelDefaults

@Composable
fun PulseAccountScreen(
    onBack: () -> Unit,
    onOpenYouTubeLogin: () -> Unit,
    viewModel: PulseAccountViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ExpressiveHeader(
            title = "Pulse Music account",
            subtitle = if (account != null) "Signed in with Firebase" else "Sign in or create an account",
            onBack = onBack,
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .adaptiveContentWidth(maxWidth = 760.dp)
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .padding(bottom = BottomPanelDefaults.contentBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val currentAccount = account
            if (currentAccount != null) {
                ProfileContent(
                    account = currentAccount,
                    error = state.error,
                    notice = state.notice,
                    onSignOut = viewModel::signOut,
                    onOpenYouTubeLogin = onOpenYouTubeLogin,
                )
            } else {
                AuthForm(
                    state = state,
                    viewModel = viewModel,
                    configured = viewModel.isConfigured,
                    onGoogleClick = {
                        val activity = GoogleCredentialSignIn.activityOf(context)
                        if (activity != null) {
                            viewModel.signInWithGoogle(activity)
                        } else {
                            viewModel.onGoogleUnavailable()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ProfileContent(
    account: FirebaseAccountRepository.Account,
    error: String?,
    notice: String?,
    onSignOut: () -> Unit,
    onOpenYouTubeLogin: () -> Unit,
) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        val photo = account.photoUrl
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (!photo.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(photo).crossfade(true).size(160).build(),
                    contentDescription = stringResource(R.string.account_avatar),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                )
            } else {
                Text(
                    text = account.label.take(1).uppercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.size(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = account.label,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            account.email?.let { email ->
                Text(
                    text = email,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (error != null) {
        Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    if (notice != null) {
        Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    Text("Connect services", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Deliberately separate from the Firebase account: this only binds the
        // YouTube Music session used for library sync and playback.
        OutlinedButton(
            onClick = onOpenYouTubeLogin,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text("YouTube Music") }
    }

    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = onSignOut,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) { Text("Sign out") }
}

@Composable
private fun AuthForm(
    state: PulseAccountUiState,
    viewModel: PulseAccountViewModel,
    configured: Boolean,
    onGoogleClick: () -> Unit,
) {
    PrimaryTabRow(
        selectedTabIndex = if (state.mode == PulseAccountMode.SIGN_IN) 0 else 1,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Tab(
            selected = state.mode == PulseAccountMode.SIGN_IN,
            onClick = { viewModel.setMode(PulseAccountMode.SIGN_IN) },
            text = { Text("Sign in") },
        )
        Tab(
            selected = state.mode == PulseAccountMode.REGISTER,
            onClick = { viewModel.setMode(PulseAccountMode.REGISTER) },
            text = { Text("Register") },
        )
    }

    if (!configured) {
        Text(
            text = stringResource(R.string.account_firebase_not_configured),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }

    state.error?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    state.notice?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    OutlinedButton(
        onClick = onGoogleClick,
        enabled = !state.isBusy,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) {
        GoogleMark()
        Spacer(Modifier.size(10.dp))
        Text(
            text = stringResource(R.string.account_google_continue),
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
    Text(
        text = stringResource(R.string.account_google_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(modifier = Modifier.weight(1f))
        Text(
            text = stringResource(R.string.account_or_divider),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        HorizontalDivider(modifier = Modifier.weight(1f))
    }

    if (state.mode == PulseAccountMode.REGISTER) {
        Field(
            label = "Name or nickname",
            value = state.name,
            error = state.nameError,
            enabled = !state.isBusy,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Next,
            onChange = viewModel::onNameChange,
        )
    }

    Field(
        label = "Email",
        value = state.login,
        error = state.loginError,
        enabled = !state.isBusy,
        keyboardType = KeyboardType.Email,
        imeAction = ImeAction.Next,
        onChange = viewModel::onLoginChange,
    )

    Field(
        label = "Password",
        value = state.password,
        error = state.passwordError,
        enabled = !state.isBusy,
        keyboardType = KeyboardType.Password,
        imeAction = if (state.mode == PulseAccountMode.REGISTER) ImeAction.Next else ImeAction.Done,
        onDone = if (state.mode == PulseAccountMode.SIGN_IN) viewModel::submit else null,
        onChange = viewModel::onPasswordChange,
        password = true,
        passwordVisible = state.passwordVisible,
        onTogglePasswordVisibility = viewModel::togglePasswordVisibility,
    )

    if (state.mode == PulseAccountMode.REGISTER) {
        Field(
            label = "Confirm password",
            value = state.confirmPassword,
            error = state.confirmPasswordError,
            enabled = !state.isBusy,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
            onDone = viewModel::submit,
            onChange = viewModel::onConfirmPasswordChange,
            password = true,
            passwordVisible = state.confirmPasswordVisible,
            onTogglePasswordVisibility = viewModel::toggleConfirmPasswordVisibility,
        )
    }

    Button(
        onClick = viewModel::submit,
        enabled = !state.isBusy,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) {
        if (state.isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.height(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            Text(if (state.mode == PulseAccountMode.SIGN_IN) "Sign in" else "Create account")
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    error: String?,
    enabled: Boolean,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    onChange: (String) -> Unit,
    onDone: (() -> Unit)? = null,
    password: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePasswordVisibility: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = error != null,
        shape = MaterialTheme.shapes.small,
        visualTransformation = if (password && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        trailingIcon = if (password && onTogglePasswordVisibility != null) {
            {
                IconButton(
                    onClick = onTogglePasswordVisibility,
                    enabled = enabled,
                ) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = stringResource(
                            if (passwordVisible) R.string.account_hide_password else R.string.account_show_password,
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction,
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone?.invoke() }),
        supportingText = error?.let { message ->
            { Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Neutral "G" mark for the Google button. The project has no Google brand
 * asset and the multi-colour logo is trademarked, so this is a plain glyph in
 * the current accent colour rather than an imitation of it.
 */
@Composable
private fun GoogleMark() {
    Box(
        modifier = Modifier
            .size(20.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "G",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}
