package org.fuelstat.android.ui.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.fuelstat.android.R
import org.fuelstat.android.design.CodeField
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PasswordField
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.auth.AuthPage
import org.fuelstat.android.ui.auth.PasskeySignIn
import org.fuelstat.android.ui.auth.RELEASES_URL
import org.fuelstat.android.ui.auth.openInBrowser
import org.fuelstat.core.ServerAddress

/** What the sign-in screen can do; separate from the ViewModel for previews and tests. */
class LoginActions(
    val onEmail: (String) -> Unit = {},
    val onPassword: (String) -> Unit = {},
    val onCode: (String) -> Unit = {},
    val onServer: (String) -> Unit = {},
    val useCustomServer: () -> Unit = {},
    val useDefaultServer: () -> Unit = {},
    val submit: () -> Unit = {},
    val submitCode: () -> Unit = {},
    val cancelCode: () -> Unit = {},
    val passkey: () -> Unit = {},
    val forgotPassword: () -> Unit = {},
    val register: () -> Unit = {},
    val closeNotice: () -> Unit = {},
    val openUpdate: () -> Unit = {},
)

@Composable
fun LoginScreen(viewModel: LoginViewModel, sessionExpired: Boolean, onForgotPassword: () -> Unit, onRegister: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val passkeysAvailable = remember { PasskeySignIn.isAvailable(context) }

    // The answer may be missing because the device was offline when the screen opened.
    LaunchedEffect(Unit) { if (viewModel.uiState.value.health == null) viewModel.loadHealth(delayMillis = 300) }
    BackHandler(enabled = state.mfaToken != null, onBack = viewModel::cancelMfa)

    LoginContent(
        state,
        sessionExpired = sessionExpired,
        showPasskey = passkeysAvailable && state.passkeysEnabled,
        actions = LoginActions(
            onEmail = viewModel::onEmailChange,
            onPassword = viewModel::onPasswordChange,
            onCode = viewModel::onCodeChange,
            onServer = viewModel::onServerChange,
            useCustomServer = viewModel::useCustomServer,
            useDefaultServer = viewModel::useDefaultServer,
            submit = viewModel::submit,
            submitCode = viewModel::submitCode,
            cancelCode = viewModel::cancelMfa,
            passkey = { viewModel.signInWithPasskey { options -> PasskeySignIn.answer(context, options) } },
            forgotPassword = onForgotPassword,
            register = onRegister,
            closeNotice = viewModel::closeNotice,
            openUpdate = { context.openInBrowser(RELEASES_URL) },
        ),
    )
}

@Composable
fun LoginContent(state: LoginUiState, sessionExpired: Boolean, showPasskey: Boolean, actions: LoginActions) {
    if (state.mfaToken != null) {
        AuthPage(
            stringResource(R.string.login_mfa_title),
            subtitle = stringResource(R.string.login_mfa_text),
            onBack = actions.cancelCode,
        ) { CodeForm(state, actions) }
    } else {
        AuthPage(stringResource(R.string.login_title), subtitle = stringResource(R.string.login_subtitle)) {
            CredentialsForm(state, sessionExpired, showPasskey, actions)
        }
    }
}

@Composable
private fun ColumnScope.CredentialsForm(
    state: LoginUiState,
    sessionExpired: Boolean,
    showPasskey: Boolean,
    actions: LoginActions,
) {
    when {
        state.updateRequired -> MessageBanner(
            MessageType.WARNING,
            stringResource(R.string.error_app_update),
            actionLabel = stringResource(R.string.auth_update_open),
            onAction = actions.openUpdate,
        )
        state.notice != null -> MessageBanner(MessageType.SUCCESS, state.notice.resolve(), onClose = actions.closeNotice)
        sessionExpired && state.error == null -> MessageBanner(MessageType.INFO, stringResource(R.string.auth_session_expired))
    }
    if (state.error != null) MessageBanner(MessageType.ERROR, state.error.resolve())
    if (state.confirmFirst) MessageBanner(MessageType.INFO, stringResource(R.string.auth_just_registered))

    LabeledTextField(
        stringResource(R.string.login_email),
        state.email,
        actions.onEmail,
        error = state.emailError?.resolve(),
        enabled = !state.working,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        contentType = ContentType.Username + ContentType.EmailAddress,
    )
    PasswordField(
        stringResource(R.string.login_password),
        state.password,
        actions.onPassword,
        error = state.passwordError?.resolve(),
        enabled = !state.working,
        keyboardActions = KeyboardActions(onDone = { actions.submit() }),
    )
    if (state.customServer) {
        LabeledTextField(
            stringResource(R.string.login_server),
            state.server,
            actions.onServer,
            error = state.serverError?.resolve(),
            hint = stringResource(R.string.login_server_hint),
            enabled = !state.working,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        )
    }
    PrimaryButton(stringResource(R.string.login_submit), actions.submit, busy = state.busy, enabled = !state.passkeyBusy)
    if (showPasskey) {
        SecondaryButton(
            stringResource(R.string.auth_passkey_sign_in),
            actions.passkey,
            enabled = !state.working,
            icon = R.drawable.ic_passkey,
        )
    }
    TextButton(onClick = actions.forgotPassword, Modifier.fillMaxWidth(), enabled = !state.working) {
        Text(stringResource(R.string.auth_forgot_link))
    }
    if (state.canRegister) {
        SecondaryText(
            stringResource(R.string.auth_no_account),
            Modifier.fillMaxWidth().padding(top = Spacing.xs),
            textAlign = TextAlign.Center,
        )
        SecondaryButton(stringResource(R.string.auth_register), actions.register, enabled = !state.working)
    }
    val defaultServer = ServerAddress.displayName(ServerAddress.DEFAULT_API_BASE_URL)
    TextButton(
        onClick = if (state.customServer) actions.useDefaultServer else actions.useCustomServer,
        modifier = Modifier.fillMaxWidth(),
        enabled = !state.working,
    ) {
        Text(
            if (state.customServer) stringResource(R.string.auth_server_default, defaultServer)
            else stringResource(R.string.login_server_change),
        )
    }
}

@Composable
private fun ColumnScope.CodeForm(state: LoginUiState, actions: LoginActions) {
    CodeField(
        stringResource(R.string.login_mfa_code),
        state.code,
        actions.onCode,
        error = state.error?.resolve(),
        enabled = !state.working,
        onComplete = { actions.submitCode() },
    )
    PrimaryButton(
        stringResource(R.string.login_mfa_submit),
        actions.submitCode,
        busy = state.busy,
        enabled = state.code.length == 6 || state.busy,
    )
}
