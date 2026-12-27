package org.fuelstat.android.ui.login

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.BuildConfig
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionRepository
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.auth.PasskeySignIn
import org.fuelstat.android.ui.auth.toAuthText
import org.fuelstat.core.AppVersionCheck
import org.fuelstat.core.ServerAddress
import org.fuelstat.core.api.Health
import org.fuelstat.core.api.LoginResult
import org.fuelstat.core.api.health
import org.fuelstat.core.api.login
import org.fuelstat.core.api.loginMfa
import org.fuelstat.core.api.loginWithPasskey
import org.fuelstat.core.api.passkeyLoginOptions

data class LoginUiState(
    val server: String = ServerAddress.displayName(ServerAddress.DEFAULT_API_BASE_URL),
    val customServer: Boolean = false,
    /** What the chosen server offers; null while unknown. */
    val health: Health? = null,
    val email: String = "",
    val password: String = "",
    /** Set while the server waits for the 2FA code. */
    val mfaToken: String? = null,
    val code: String = "",
    val busy: Boolean = false,
    val passkeyBusy: Boolean = false,
    val notice: UiText? = null,
    val error: UiText? = null,
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    val serverError: UiText? = null,
    /** The address was registered a moment ago, so a refused sign-in probably lacks the confirmation. */
    val confirmFirst: Boolean = false,
) {
    val working: Boolean get() = busy || passkeyBusy
    val canRegister: Boolean get() = health?.registrationEnabled != false
    val passkeysEnabled: Boolean get() = health?.passkeysEnabled == true
    val updateRequired: Boolean
        get() = AppVersionCheck.status(BuildConfig.VERSION_NAME, health?.android) is AppVersionCheck.Status.UpdateRequired
}

/** Sign-in and the choice of the server, which registration and "Passwort vergessen" take over. */
class LoginViewModel(private val saved: SavedStateHandle, private val sessions: SessionRepository) : ViewModel() {
    private val state = MutableStateFlow(LoginUiState(email = saved[EMAIL] ?: ""))
    val uiState: StateFlow<LoginUiState> = state.asStateFlow()
    private var healthJob: Job? = null

    init {
        viewModelScope.launch {
            // After process death the address typed so far counts, otherwise the server used last.
            val typed: String? = saved[SERVER]
            val last = sessions.lastServer()
            state.update {
                it.copy(
                    server = typed ?: ServerAddress.displayName(last),
                    customServer = typed != null || last != ServerAddress.DEFAULT_API_BASE_URL,
                )
            }
            loadHealth()
        }
    }

    fun onServerChange(value: String) {
        saved[SERVER] = value
        state.update { it.copy(server = value, health = null, error = null, serverError = null) }
        loadHealth(delayMillis = 700)
    }

    fun onEmailChange(value: String) {
        saved[EMAIL] = value
        state.update { it.copy(email = value, error = null, emailError = null, confirmFirst = false) }
    }

    fun onPasswordChange(value: String) =
        state.update { it.copy(password = value, error = null, passwordError = null, confirmFirst = false) }

    fun onCodeChange(value: String) =
        state.update { s -> s.copy(code = value.filter { it.isDigit() }.take(6), error = null) }

    fun useCustomServer() {
        saved[SERVER] = ""
        state.update { it.copy(customServer = true, server = "", health = null) }
    }

    fun useDefaultServer() {
        saved.remove<String>(SERVER)
        state.update {
            it.copy(
                customServer = false,
                server = ServerAddress.displayName(ServerAddress.DEFAULT_API_BASE_URL),
                health = null,
                error = null,
                serverError = null,
            )
        }
        loadHealth()
    }

    fun cancelMfa() = state.update { it.copy(mfaToken = null, code = "", error = null) }
    fun closeNotice() = state.update { it.copy(notice = null) }

    /** Fills in the address after registration, confirmation or reset. */
    fun prefill(email: String?, justRegistered: Boolean, notice: UiText? = null) {
        if (email != null) saved[EMAIL] = email
        if (justRegistered) saved[REGISTERED] = email
        state.update {
            it.copy(
                email = email ?: it.email,
                password = "",
                mfaToken = null,
                code = "",
                notice = notice,
                error = null,
                confirmFirst = false,
            )
        }
    }

    /** Address of the chosen server; shows the error at the field and returns null when it is not usable. */
    fun baseUrl(): String? {
        val url = currentBaseUrl()
        if (url == null) state.update { it.copy(serverError = UiText(R.string.error_invalid_server)) }
        return url
    }

    private fun currentBaseUrl(): String? = with(state.value) {
        if (customServer) ServerAddress.apiBaseUrl(server)?.let(ServerAddress::current) else ServerAddress.DEFAULT_API_BASE_URL
    }

    fun loadHealth(delayMillis: Long = 0) {
        healthJob?.cancel()
        healthJob = viewModelScope.launch {
            delay(delayMillis)
            val url = currentBaseUrl() ?: return@launch
            // Without an answer the form stays usable; the sign-in itself tells what is wrong.
            val health = (apiResult { sessions.publicApi(url).health() } as? ApiResult.Ok)?.value ?: return@launch
            sessions.rememberServer(url)
            state.update { it.copy(health = health) }
        }
    }

    fun submit() {
        val current = state.value
        if (current.working) return
        val baseUrl = baseUrl()
        val emailError = UiText(R.string.auth_enter_email).takeIf { current.email.isBlank() }
        val passwordError = UiText(R.string.auth_enter_password).takeIf { current.password.isEmpty() }
        state.update { it.copy(emailError = emailError, passwordError = passwordError) }
        if (baseUrl == null || emailError != null || passwordError != null) return
        val email = current.email.trim()
        run({ copy(busy = it) }) {
            when (val result = sessions.publicApi(baseUrl).login(email, current.password, sessions.device)) {
                is LoginResult.Success -> signedIn(baseUrl, result)
                is LoginResult.MfaRequired -> state.update { it.copy(mfaToken = result.mfaToken, code = "") }
            }
        }
    }

    fun submitCode() {
        val current = state.value
        val mfaToken = current.mfaToken ?: return
        if (current.working || current.code.length != 6) return
        val baseUrl = baseUrl() ?: return
        run({ copy(busy = it) }) {
            signedIn(baseUrl, sessions.publicApi(baseUrl).loginMfa(mfaToken, current.code, sessions.device))
        }
    }

    /** [answer] shows the system sheet for the options of the server. */
    internal fun signInWithPasskey(answer: suspend (optionsJson: String) -> PasskeySignIn.Answer) {
        if (state.value.working) return
        val baseUrl = baseUrl() ?: return
        run({ copy(passkeyBusy = it) }) {
            val api = sessions.publicApi(baseUrl)
            val challenge = api.passkeyLoginOptions()
            when (val result = answer(challenge.optionsJson)) {
                is PasskeySignIn.Answer.Signed ->
                    signedIn(baseUrl, api.loginWithPasskey(challenge.challengeId, result.responseJson, sessions.device))
                is PasskeySignIn.Answer.Failed -> state.update { it.copy(error = result.text) }
                PasskeySignIn.Answer.Cancelled -> Unit
            }
        }
    }

    private suspend fun signedIn(baseUrl: String, result: LoginResult.Success) {
        sessions.signIn(baseUrl, result.tokens)
        saved.remove<String>(REGISTERED)
        state.update { it.copy(password = "", mfaToken = null, code = "", notice = null) }
    }

    private fun run(busy: LoginUiState.(Boolean) -> LoginUiState, block: suspend () -> Unit) {
        state.update { it.copy(error = null, notice = null, confirmFirst = false).busy(true) }
        viewModelScope.launch {
            when (val result = apiResult { block() }) {
                is ApiResult.Ok -> state.update { it.busy(false) }
                is ApiResult.Failed -> onFailure(result.cause, busy)
            }
        }
    }

    private fun onFailure(cause: Exception, busy: LoginUiState.(Boolean) -> LoginUiState) {
        val code = cause.apiCode
        val registered: String? = saved[REGISTERED]
        state.update {
            it.copy(
                error = cause.toAuthText(),
                confirmFirst = code == "invalid_credentials" && registered.equals(it.email.trim(), ignoreCase = true),
                code = "",
                // The first step expired, the password has to be entered again.
                mfaToken = it.mfaToken.takeUnless { code == "invalid_mfa_token" },
            ).busy(false)
        }
    }

    private companion object {
        const val EMAIL = "email"
        const val SERVER = "server"
        const val REGISTERED = "registered"
    }
}
