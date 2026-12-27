package org.fuelstat.android.ui.auth

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionRepository
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.MailToken
import org.fuelstat.core.api.forgotPassword

data class ForgotPasswordUiState(
    val email: String = "",
    val busy: Boolean = false,
    val emailError: UiText? = null,
    val error: UiText? = null,
    /** The request was accepted. That says nothing about whether the account exists. */
    val sentTo: String? = null,
)

class ForgotPasswordViewModel(
    private val saved: SavedStateHandle,
    private val sessions: SessionRepository,
    private val baseUrl: String,
    email: String,
) : ViewModel() {
    private val state = MutableStateFlow(ForgotPasswordUiState(email = saved["email"] ?: email, sentTo = saved["sentTo"]))
    val uiState: StateFlow<ForgotPasswordUiState> = state.asStateFlow()

    fun onEmail(value: String) {
        saved["email"] = value
        state.update { it.copy(email = value, emailError = null, error = null) }
    }

    fun submit() {
        val email = state.value.email.trim()
        if (state.value.busy) return
        if (email.isEmpty()) return state.update { it.copy(emailError = UiText(R.string.auth_enter_email)) }
        state.update { it.copy(busy = true, error = null, emailError = null) }
        viewModelScope.launch {
            sessions.rememberServer(baseUrl)
            when (val result = apiResult { sessions.publicApi(baseUrl).forgotPassword(email) }) {
                is ApiResult.Ok -> {
                    saved["sentTo"] = email
                    state.update { it.copy(busy = false, sentTo = email) }
                }
                is ApiResult.Failed -> {
                    val text = result.cause.toAuthText()
                    state.update {
                        if (result.cause.apiCode == "invalid_email") it.copy(busy = false, emailError = text)
                        else it.copy(busy = false, error = text)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ForgotPasswordScreen(
    viewModel: ForgotPasswordViewModel,
    onBack: () -> Unit,
    onSignIn: (email: String) -> Unit,
    onEnterCode: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ForgotPasswordContent(state, viewModel::onEmail, viewModel::submit, onBack, { onSignIn(state.email.trim()) }, onEnterCode)
}

@Composable
fun ForgotPasswordContent(
    state: ForgotPasswordUiState,
    onEmail: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onEnterCode: () -> Unit,
) {
    if (state.sentTo != null) {
        AuthPage(
            stringResource(R.string.auth_forgot_sent_title),
            subtitle = stringResource(R.string.auth_forgot_sent, state.sentTo),
            onBack = onBack,
            icon = R.drawable.ic_mail,
        ) {
            PrimaryButton(stringResource(R.string.auth_to_sign_in), onSignIn)
            SecondaryButton(stringResource(R.string.auth_code_open), onEnterCode)
            SecondaryText(stringResource(R.string.auth_almost_spam))
        }
        return
    }
    AuthPage(
        stringResource(R.string.auth_forgot_title),
        subtitle = stringResource(R.string.auth_forgot_text),
        onBack = onBack,
    ) {
        if (state.error != null) MessageBanner(MessageType.ERROR, state.error.resolve())
        LabeledTextField(
            stringResource(R.string.login_email),
            state.email,
            onEmail,
            error = state.emailError?.resolve(),
            enabled = !state.busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSubmit() }),
            contentType = ContentType.Username + ContentType.EmailAddress,
        )
        PrimaryButton(stringResource(R.string.auth_forgot_submit), onSubmit, busy = state.busy)
        TextButton(onClick = onEnterCode, Modifier.fillMaxWidth()) { Text(stringResource(R.string.auth_code_open)) }
    }
}

/** For mails opened on another device: the code or the whole link is typed or pasted. */
@Composable
internal fun MailCodeScreen(onBack: () -> Unit, onToken: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val submit = { MailToken.extract(text)?.let(onToken) ?: run { invalid = true } }
    AuthPage(stringResource(R.string.auth_code_open), onBack = onBack) {
        LabeledTextField(
            stringResource(R.string.auth_code_label),
            text,
            { text = it; invalid = false },
            error = if (invalid) stringResource(R.string.auth_code_invalid) else null,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
        PrimaryButton(stringResource(R.string.auth_code_submit), submit, enabled = text.isNotBlank())
    }
}
