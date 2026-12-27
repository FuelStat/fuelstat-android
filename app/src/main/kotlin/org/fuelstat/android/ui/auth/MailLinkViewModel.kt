package org.fuelstat.android.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.fuelstat.android.R
import org.fuelstat.android.data.AccountRepository
import org.fuelstat.android.data.SessionRepository
import org.fuelstat.android.data.SessionState
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.AppLink
import org.fuelstat.core.MailAccount
import org.fuelstat.core.MailServer
import org.fuelstat.core.ServerAddress
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.EmailVerification
import org.fuelstat.core.api.User
import org.fuelstat.core.api.resetPassword
import org.fuelstat.core.api.verifyEmail

/** Links from confirmation and reset mails; other links belong to the screens of the app. */
internal val AppLink.isMailLink: Boolean
    get() = when (this) {
        is AppLink.ConfirmEmail, is AppLink.EmailConfirmed, is AppLink.ResetPassword -> true
        is AppLink.AddEntry, is AppLink.Vehicle -> false
    }

sealed interface MailLinkState {
    data object Working : MailLinkState

    /** The link completes a registration and needs the password chosen there. */
    data class AskPassword(
        val email: String?,
        val password: String = "",
        val busy: Boolean = false,
        val passwordError: UiText? = null,
        val error: UiText? = null,
    ) : MailLinkState

    data class NewPassword(
        val password: String = "",
        val repeat: String = "",
        val busy: Boolean = false,
        val passwordError: UiText? = null,
        val repeatError: UiText? = null,
        val error: UiText? = null,
        /** The link itself is used up or expired. */
        val linkDead: Boolean = false,
    ) : MailLinkState

    /** [signIn]: nobody is signed in here, so that comes next. [open]: the address still has to be confirmed. */
    data class Done(val title: Int, val text: UiText, val signIn: Boolean, val signInAs: String?, val open: Boolean = false) :
        MailLinkState

    data class Failed(val text: UiText, val canRetry: Boolean) : MailLinkState
}

/**
 * Handles one mail link, signed in or out. Requests always go to the server the app uses, never to the one named in
 * the link: links come from outside, and passwords are entered here. The session of another account stays untouched.
 */
class MailLinkViewModel(
    private val link: AppLink,
    private val sessions: SessionRepository,
    private val account: AccountRepository,
) : ViewModel() {
    private val state = MutableStateFlow<MailLinkState>(MailLinkState.Working)
    val uiState: StateFlow<MailLinkState> = state.asStateFlow()
    private var server: String = ServerAddress.DEFAULT_API_BASE_URL

    init {
        start()
    }

    fun start() {
        state.value = MailLinkState.Working
        viewModelScope.launch {
            server = sessions.awaitSession()?.apiBaseUrl ?: sessions.lastServer()
            val named = when (link) {
                is AppLink.ConfirmEmail -> link.server
                is AppLink.EmailConfirmed -> link.server
                is AppLink.ResetPassword -> link.server
                else -> null
            }
            if (!MailServer.matches(named, server)) {
                val names = listOf(ServerAddress.displayName(named.orEmpty()), ServerAddress.displayName(server))
                state.value = MailLinkState.Failed(UiText(R.string.auth_link_wrong_server, names), canRetry = false)
                return@launch
            }
            when (link) {
                is AppLink.ConfirmEmail -> confirm(link.token, null)
                is AppLink.EmailConfirmed -> showConfirmedInBrowser()
                is AppLink.ResetPassword -> state.value = MailLinkState.NewPassword()
                else -> Unit
            }
        }
    }

    fun onPassword(value: String) {
        when (val current = state.value) {
            is MailLinkState.AskPassword -> state.value = current.copy(password = value, passwordError = null)
            is MailLinkState.NewPassword ->
                state.value = current.copy(password = value, passwordError = null, repeatError = null)
            else -> Unit
        }
    }

    fun onRepeat(value: String) {
        val current = state.value as? MailLinkState.NewPassword ?: return
        state.value = current.copy(repeat = value, repeatError = null)
    }

    fun submit() {
        when (val current = state.value) {
            is MailLinkState.AskPassword -> submitRegistration(current)
            is MailLinkState.NewPassword -> submitNewPassword(current)
            else -> Unit
        }
    }

    private fun submitRegistration(current: MailLinkState.AskPassword) {
        if (current.busy || link !is AppLink.ConfirmEmail) return
        if (current.password.isEmpty()) {
            state.value = current.copy(passwordError = UiText(R.string.auth_enter_password))
            return
        }
        state.value = current.copy(busy = true, passwordError = null, error = null)
        viewModelScope.launch { confirm(link.token, current) }
    }

    private suspend fun confirm(token: String, form: MailLinkState.AskPassword?) {
        when (val result = apiResult { sessions.publicApi(server).verifyEmail(token, form?.password) }) {
            is ApiResult.Ok -> showConfirmed(result.value)
            is ApiResult.Failed -> {
                val cause = result.cause
                state.value = when (cause.apiCode) {
                    "password_required" ->
                        MailLinkState.AskPassword((cause as ApiException.Http).body?.email ?: form?.email)
                    "invalid_password" -> (form ?: MailLinkState.AskPassword(null))
                        .copy(busy = false, passwordError = UiText(R.string.auth_confirm_wrong_password))
                    "invalid_token", "token_expired", "email_already_exists" ->
                        MailLinkState.Failed(cause.toAuthText(), canRetry = false)
                    else -> form?.copy(busy = false, error = cause.toAuthText())
                        ?: MailLinkState.Failed(cause.toAuthText(), canRetry = true)
                }
            }
        }
    }

    private suspend fun showConfirmed(result: EmailVerification) {
        val before = account.user.value
        val user = refreshedUser()
        val email = result.email
        val signedIn = isSignedIn()
        // A changed address was still pending before, so both states of the account count as the own one.
        val other = signedIn && MailAccount.compare(user?.email, email) is MailAccount.Other &&
            MailAccount.compare(before?.pendingEmail, email) !is MailAccount.Own
        state.value = when {
            result.accountCreated && signedIn && user != null && email != null ->
                done(R.string.auth_confirm_account_title, UiText(R.string.auth_confirm_account_other, listOf(email, user.email)))
            result.accountCreated && email != null && !signedIn ->
                signInNext(R.string.auth_confirm_account_title, UiText(R.string.auth_confirm_account, listOf(email)), email)
            other && user != null && email != null ->
                done(R.string.auth_confirm_done_title, UiText(R.string.auth_confirm_done_other, listOf(email, user.email)))
            else -> {
                val text = if (email == null) UiText(R.string.auth_confirm_done_plain) else UiText(R.string.auth_confirm_done, listOf(email))
                if (signedIn) done(R.string.auth_confirm_done_title, text)
                else signInNext(R.string.auth_confirm_done_title, text, email)
            }
        }
    }

    private suspend fun showConfirmedInBrowser() {
        val user = refreshedUser()
        state.value = when {
            !isSignedIn() ->
                signInNext(R.string.auth_confirm_done_title, UiText(R.string.auth_confirm_account_browser), null)
            user != null && user.emailVerified == false ->
                done(R.string.auth_confirm_title, UiText(R.string.auth_confirm_still_open, listOf(user.email))).copy(open = true)
            user != null -> done(R.string.auth_confirm_done_title, UiText(R.string.auth_confirm_done, listOf(user.email)))
            else -> done(R.string.auth_confirm_done_title, UiText(R.string.auth_confirm_done_plain))
        }
    }

    private fun submitNewPassword(current: MailLinkState.NewPassword) {
        if (current.busy || link !is AppLink.ResetPassword) return
        val passwordError = UiText(R.string.auth_enter_password).takeIf { current.password.isEmpty() }
        val repeatError = UiText(R.string.auth_password_mismatch).takeIf { current.password != current.repeat }
        if (passwordError != null || repeatError != null) {
            state.value = current.copy(passwordError = passwordError, repeatError = repeatError)
            return
        }
        state.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            when (val result = apiResult { sessions.publicApi(server).resetPassword(link.token, current.password) }) {
                is ApiResult.Ok -> showReset(result.value.email)
                is ApiResult.Failed -> {
                    val code = result.cause.apiCode
                    val text = result.cause.toAuthText()
                    state.value = when (code) {
                        "password_too_short", "password_too_long" -> current.copy(passwordError = text)
                        else -> current.copy(error = text, linkDead = code == "invalid_token" || code == "token_expired")
                    }
                }
            }
        }
    }

    private suspend fun showReset(email: String?) {
        val before = account.user.value
        // The reset ended all sessions of its account on the server. If ours is among them, this request signs the
        // app out; the session of another account simply continues.
        val user = refreshedUser() ?: before
        val title = R.string.auth_reset_done_title
        state.value = when {
            !isSignedIn() || MailAccount.compare(user?.email, email) == MailAccount.Own -> signInNext(
                title,
                if (email == null) UiText(R.string.auth_reset_done) else UiText(R.string.auth_reset_done_account, listOf(email)),
                email,
            )
            email != null && user != null -> done(title, UiText(R.string.auth_reset_done_other, listOf(email, user.email)))
            else -> done(title, UiText(R.string.auth_reset_done_unknown))
        }
    }

    /** The account as the server sees it now; the last known one when it cannot be reached. */
    private suspend fun refreshedUser(): User? {
        if (!isSignedIn()) return null
        return when (val result = apiResult { account.refresh() }) {
            is ApiResult.Ok -> result.value
            is ApiResult.Failed -> account.user.value
        }
    }

    private fun isSignedIn() = sessions.sessionState.value is SessionState.SignedIn

    private fun done(title: Int, text: UiText) = MailLinkState.Done(title, text, signIn = false, signInAs = null)
    private fun signInNext(title: Int, text: UiText, email: String?) =
        MailLinkState.Done(title, text, signIn = true, signInAs = email)
}
