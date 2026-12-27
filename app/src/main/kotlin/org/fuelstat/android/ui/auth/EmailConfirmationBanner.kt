package org.fuelstat.android.ui.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.api.resendVerification

/** Result of "Mail erneut senden". */
data class ResendState(val busy: Boolean = false, val message: UiText? = null, val failed: Boolean = false)

class EmailConfirmationViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow(ResendState())
    val uiState: StateFlow<ResendState> = state.asStateFlow()

    fun resend() {
        if (state.value.busy) return
        state.value = ResendState(busy = true)
        viewModelScope.launch {
            state.value = when (val result = apiResult { container.sessions.api().resendVerification() }) {
                is ApiResult.Ok -> {
                    val email = result.value ?: container.account.user.value?.let { it.pendingEmail ?: it.email }.orEmpty()
                    ResendState(message = UiText(R.string.auth_banner_sent, listOf(email)))
                }
                is ApiResult.Failed -> when (result.cause.apiCode) {
                    "already_verified" -> {
                        refresh()
                        ResendState()
                    }
                    "resend_too_soon" -> ResendState(message = UiText(R.string.auth_error_resend_too_soon), failed = true)
                    "too_many_attempts" -> ResendState(message = UiText(R.string.auth_error_resend_daily), failed = true)
                    else -> ResendState(message = result.cause.toAuthText(), failed = true)
                }
            }
        }
    }

    fun closeMessage() {
        state.value = ResendState()
    }

    /** The link may have been opened in the browser meanwhile. */
    fun refreshSilently() {
        viewModelScope.launch { refresh() }
    }

    private suspend fun refresh() {
        apiResult { container.account.refresh() }
    }
}

/** Reminder to confirm the e-mail address with "Mail erneut senden"; shows nothing once it is confirmed. */
@Composable
fun EmailConfirmationBanner(container: AppContainer, modifier: Modifier = Modifier) {
    val user by container.account.user.collectAsStateWithLifecycle()
    val current = user ?: return
    val pending = current.pendingEmail
    if (current.emailVerified != false && pending == null) return

    val viewModel = viewModel { EmailConfirmationViewModel(container) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshSilently()
        onPauseOrDispose {}
    }
    EmailConfirmationContent(current.email, pending, state, viewModel::resend, viewModel::closeMessage, modifier)
}

@Composable
fun EmailConfirmationContent(
    email: String,
    pendingEmail: String?,
    state: ResendState,
    onResend: () -> Unit,
    onCloseMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.message != null) {
        val type = if (state.failed) MessageType.ERROR else MessageType.SUCCESS
        MessageBanner(type, state.message.resolve(), modifier, onClose = onCloseMessage)
        return
    }
    MessageBanner(
        MessageType.WARNING,
        if (pendingEmail == null) stringResource(R.string.auth_banner_text, email)
        else stringResource(R.string.auth_banner_pending, pendingEmail, email),
        modifier,
        actionLabel = stringResource(if (state.busy) R.string.design_busy else R.string.auth_banner_resend),
        onAction = onResend,
    )
}
