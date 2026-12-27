package org.fuelstat.android.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PasswordField
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.ServerAddress
import org.fuelstat.core.api.Health
import org.fuelstat.core.api.RegisterResult
import org.fuelstat.core.api.health
import org.fuelstat.core.api.register

data class RegisterUiState(
    val server: String = "",
    /** Terms and registration switch of the server; the form needs them. */
    val health: Health? = null,
    val loadError: UiText? = null,
    val email: String = "",
    val password: String = "",
    val repeat: String = "",
    val termsAccepted: Boolean = false,
    val busy: Boolean = false,
    val error: UiText? = null,
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    val repeatError: UiText? = null,
    val termsError: UiText? = null,
    /** Address the confirmation mail went to; the account does not exist yet. */
    val mailSentTo: String? = null,
)

class RegisterViewModel(
    private val saved: SavedStateHandle,
    private val sessions: SessionRepository,
    private val baseUrl: String,
    email: String,
) : ViewModel() {
    private val state = MutableStateFlow(
        RegisterUiState(
            server = ServerAddress.displayName(baseUrl),
            email = saved["email"] ?: email,
            termsAccepted = saved["terms"] ?: false,
        ),
    )
    val uiState: StateFlow<RegisterUiState> = state.asStateFlow()

    init {
        load()
    }

    fun load() {
        state.update { it.copy(loadError = null) }
        viewModelScope.launch {
            when (val result = apiResult { sessions.publicApi(baseUrl).health() }) {
                is ApiResult.Ok -> state.update { it.copy(health = result.value) }
                is ApiResult.Failed -> state.update { it.copy(loadError = result.text) }
            }
        }
    }

    fun onEmail(value: String) {
        saved["email"] = value
        state.update { it.copy(email = value, emailError = null, error = null) }
    }

    fun onPassword(value: String) = state.update { it.copy(password = value, passwordError = null, repeatError = null) }
    fun onRepeat(value: String) = state.update { it.copy(repeat = value, repeatError = null) }

    fun onTerms(value: Boolean) {
        saved["terms"] = value
        state.update { it.copy(termsAccepted = value, termsError = null) }
    }

    fun onMailSentShown() = state.update { it.copy(mailSentTo = null) }

    fun submit() {
        val current = state.value
        val health = current.health ?: return
        if (current.busy) return
        val emailError = UiText(R.string.auth_enter_email).takeIf { current.email.isBlank() }
        val passwordError = UiText(R.string.auth_enter_password).takeIf { current.password.isEmpty() }
        val repeatError = UiText(R.string.auth_password_mismatch).takeIf { current.password != current.repeat }
        val termsError = UiText(R.string.auth_terms_missing).takeIf { health.termsVersion != null && !current.termsAccepted }
        val invalid = listOf(emailError, passwordError, repeatError, termsError).any { it != null }
        state.update {
            it.copy(
                error = null, emailError = emailError, passwordError = passwordError,
                repeatError = repeatError, termsError = termsError, busy = !invalid,
            )
        }
        if (invalid) return
        viewModelScope.launch {
            sessions.rememberServer(baseUrl)
            val result = apiResult {
                val answer = sessions.publicApi(baseUrl)
                    .register(current.email.trim(), current.password, health.termsVersion, sessions.device)
                if (answer is RegisterResult.SignedIn) sessions.signIn(baseUrl, answer.tokens)
                answer
            }
            when (result) {
                is ApiResult.Ok -> state.update {
                    val sentTo = (result.value as? RegisterResult.VerificationRequired)?.email
                    it.copy(busy = false, password = "", repeat = "", mailSentTo = sentTo)
                }
                is ApiResult.Failed -> onFailure(result.cause)
            }
        }
    }

    private fun onFailure(cause: Exception) = state.update {
        val text = cause.toAuthText()
        when (cause.apiCode) {
            "invalid_email", "email_already_exists" -> it.copy(busy = false, emailError = text)
            "password_too_short", "password_too_long" -> it.copy(busy = false, passwordError = text)
            else -> it.copy(busy = false, error = text)
        }
    }
}

class RegisterActions(
    val onEmail: (String) -> Unit = {},
    val onPassword: (String) -> Unit = {},
    val onRepeat: (String) -> Unit = {},
    val onTerms: (Boolean) -> Unit = {},
    val submit: () -> Unit = {},
    val retry: () -> Unit = {},
    val back: () -> Unit = {},
    /** Opens a page of the chosen server. */
    val openPage: (String) -> Unit = {},
)

@Composable
internal fun RegisterScreen(viewModel: RegisterViewModel, baseUrl: String, onBack: () -> Unit, onMailSent: (String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(state.mailSentTo) {
        state.mailSentTo?.let {
            viewModel.onMailSentShown()
            onMailSent(it)
        }
    }
    RegisterContent(
        state,
        RegisterActions(
            onEmail = viewModel::onEmail,
            onPassword = viewModel::onPassword,
            onRepeat = viewModel::onRepeat,
            onTerms = viewModel::onTerms,
            submit = viewModel::submit,
            retry = viewModel::load,
            back = onBack,
            openPage = { context.openWebPage(ServerAddress.webPageUrl(it, baseUrl)) },
        ),
    )
}

@Composable
fun RegisterContent(state: RegisterUiState, actions: RegisterActions) {
    AuthPage(
        stringResource(R.string.auth_register_title),
        subtitle = stringResource(R.string.auth_server_current, state.server),
        onBack = actions.back,
    ) {
        when {
            state.loadError != null -> ErrorState(state.loadError.resolve(), actions.retry)
            state.health == null -> SkeletonList(rows = 3)
            !state.health.registrationEnabled ->
                MessageBanner(MessageType.INFO, stringResource(R.string.auth_registration_disabled))
            else -> RegisterForm(state, actions)
        }
    }
}

@Composable
private fun ColumnScope.RegisterForm(state: RegisterUiState, actions: RegisterActions) {
    if (state.error != null) MessageBanner(MessageType.ERROR, state.error.resolve())
    LabeledTextField(
        stringResource(R.string.login_email),
        state.email,
        actions.onEmail,
        error = state.emailError?.resolve(),
        enabled = !state.busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        contentType = ContentType.NewUsername + ContentType.EmailAddress,
    )
    PasswordField(
        stringResource(R.string.login_password),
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
    if (state.health?.termsVersion != null) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(state.termsAccepted, enabled = !state.busy, role = Role.Checkbox, onValueChange = actions.onTerms)
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(state.termsAccepted, onCheckedChange = null, enabled = !state.busy)
            Text(stringResource(R.string.auth_terms_accept), style = MaterialTheme.typography.bodyLarge)
        }
        if (state.termsError != null) {
            Text(state.termsError.resolve(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { actions.openPage(TERMS_PAGE) }) { Text(stringResource(R.string.auth_terms_read)) }
    }
    TextButton(onClick = { actions.openPage(PRIVACY_PAGE) }) { Text(stringResource(R.string.auth_privacy_read)) }
    PrimaryButton(stringResource(R.string.auth_register), actions.submit, busy = state.busy)
}

/** After a registration on a server with mail: the account is created with the link and the password. */
@Composable
fun AlmostDoneContent(email: String, onSignIn: () -> Unit, onEnterCode: () -> Unit) {
    AuthPage(
        stringResource(R.string.auth_almost_title),
        subtitle = stringResource(R.string.auth_almost_text, email),
        icon = R.drawable.ic_mail,
    ) {
        PrimaryButton(stringResource(R.string.auth_to_sign_in), onSignIn)
        SecondaryButton(stringResource(R.string.auth_code_open), onEnterCode)
        SecondaryText(stringResource(R.string.auth_almost_spam))
    }
}
