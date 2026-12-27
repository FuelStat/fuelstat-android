package org.fuelstat.android.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.fuelstat.android.R
import org.fuelstat.android.design.LoadingState
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PasswordField
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton

class MailLinkActions(
    val onPassword: (String) -> Unit = {},
    val onRepeat: (String) -> Unit = {},
    val submit: () -> Unit = {},
    val retry: () -> Unit = {},
    val close: () -> Unit = {},
    val signIn: (email: String?) -> Unit = {},
    /** Null while signed in, where "Passwort vergessen" is not reachable. */
    val newResetLink: (() -> Unit)? = null,
)

/** Full-screen page above everything else while a mail link is handled. */
@Composable
internal fun MailLinkScreen(viewModel: MailLinkViewModel, signedIn: Boolean, onClose: (SignInRequest?) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler { onClose(null) }
    MailLinkContent(
        state,
        MailLinkActions(
            onPassword = viewModel::onPassword,
            onRepeat = viewModel::onRepeat,
            submit = viewModel::submit,
            retry = viewModel::start,
            close = { onClose(null) },
            signIn = { onClose(SignInRequest(email = it)) },
            newResetLink = if (signedIn) null else ({ onClose(SignInRequest(forgotPassword = true)) }),
        ),
    )
}

@Composable
fun MailLinkContent(state: MailLinkState, actions: MailLinkActions) {
    when (state) {
        MailLinkState.Working -> LoadingState()
        is MailLinkState.AskPassword -> AuthPage(
            stringResource(R.string.auth_confirm_title),
            subtitle = if (state.email == null) stringResource(R.string.auth_confirm_password_text)
            else stringResource(R.string.auth_confirm_password_text_for, state.email),
            onClose = actions.close,
        ) {
            if (state.error != null) MessageBanner(MessageType.ERROR, state.error.resolve())
            PasswordField(
                stringResource(R.string.login_password),
                state.password,
                actions.onPassword,
                error = state.passwordError?.resolve(),
                enabled = !state.busy,
                keyboardActions = KeyboardActions(onDone = { actions.submit() }),
            )
            PrimaryButton(stringResource(R.string.auth_confirm_submit), actions.submit, busy = state.busy)
        }
        is MailLinkState.NewPassword -> NewPasswordPage(state, actions)
        is MailLinkState.Done -> AuthPage(
            stringResource(state.title),
            subtitle = state.text.resolve(),
            onClose = actions.close,
            icon = if (state.open) R.drawable.ic_mail else R.drawable.ic_check_circle,
        ) {
            if (state.signIn) PrimaryButton(stringResource(R.string.auth_to_sign_in), { actions.signIn(state.signInAs) })
            else PrimaryButton(stringResource(R.string.auth_done), actions.close)
        }
        is MailLinkState.Failed -> AuthPage(
            stringResource(R.string.auth_link_failed_title),
            subtitle = state.text.resolve(),
            onClose = actions.close,
            icon = R.drawable.ic_link_off,
        ) {
            if (state.canRetry) PrimaryButton(stringResource(R.string.design_retry), actions.retry)
            else PrimaryButton(stringResource(R.string.design_close), actions.close)
        }
    }
}

@Composable
private fun NewPasswordPage(state: MailLinkState.NewPassword, actions: MailLinkActions) {
    AuthPage(
        stringResource(R.string.auth_reset_title),
        subtitle = stringResource(R.string.auth_reset_text),
        onClose = actions.close,
    ) {
        if (state.error != null) MessageBanner(MessageType.ERROR, state.error.resolve())
        if (state.linkDead) {
            actions.newResetLink?.let { SecondaryButton(stringResource(R.string.auth_link_new), it) }
            return@AuthPage
        }
        PasswordField(
            stringResource(R.string.auth_reset_label),
            state.password,
            actions.onPassword,
            error = state.passwordError?.resolve(),
            hint = stringResource(passwordHint(state.password)),
            enabled = !state.busy,
            newPassword = true,
            imeAction = ImeAction.Next,
        )
        PasswordField(
            stringResource(R.string.auth_password_repeat),
            state.repeat,
            actions.onRepeat,
            error = state.repeatError?.resolve(),
            enabled = !state.busy,
            newPassword = true,
            keyboardActions = KeyboardActions(onDone = { actions.submit() }),
        )
        PrimaryButton(stringResource(R.string.auth_reset_submit), actions.submit, busy = state.busy)
    }
}
