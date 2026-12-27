package org.fuelstat.android.ui.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.FormScaffold
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PasswordField
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.PasswordRules
import org.fuelstat.core.api.changePassword
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier

/** Passwords live only in memory: they survive a rotation, but are never written to the saved state. */
internal data class PasswordUi(
    val current: String = "",
    val new: String = "",
    val repeat: String = "",
    val busy: Boolean = false,
    val currentError: UiText? = null,
    val error: UiText? = null,
    val done: Boolean = false,
) {
    val mismatch: Boolean get() = repeat.isNotEmpty() && repeat != new
    val canSubmit: Boolean get() = current.isNotEmpty() && new.isNotEmpty() && repeat == new
}

internal class PasswordViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow(PasswordUi())
    val ui: StateFlow<PasswordUi> = state.asStateFlow()

    fun edit(transform: (PasswordUi) -> PasswordUi) = state.update { transform(it).copy(error = null) }

    fun submit() {
        val form = state.value
        if (form.busy || !form.canSubmit) return
        state.update { it.copy(busy = true, error = null, currentError = null) }
        viewModelScope.launch {
            val sessions = container.sessions
            val result = apiResult { sessions.replaceTokens { sessions.api().changePassword(form.current, form.new) } }
            state.value = when (result) {
                is ApiResult.Ok -> PasswordUi(done = true)
                is ApiResult.Failed ->
                    if (result.cause.apiCode == "invalid_current_password") {
                        form.copy(currentError = result.text)
                    } else {
                        form.copy(error = result.text)
                    }
            }
        }
    }
}

@Composable
internal fun PasswordScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { PasswordViewModel(container) }
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val close = { nav.popBackStack(); Unit }
    if (ui.done) {
        DetailScaffold(stringResource(R.string.account_password_title), close) { padding ->
            EmptyState(
                R.drawable.ic_check_circle,
                stringResource(R.string.account_password_done_title),
                Modifier.padding(padding),
                text = stringResource(R.string.account_password_done_text),
                actionLabel = stringResource(R.string.account_done),
                onAction = close,
            )
        }
    } else {
        PasswordContent(ui, viewModel::edit, viewModel::submit, close)
    }
}

@Composable
internal fun PasswordContent(ui: PasswordUi, onEdit: ((PasswordUi) -> PasswordUi) -> Unit, onSubmit: () -> Unit, onClose: () -> Unit) {
    FormScaffold(
        title = stringResource(R.string.account_password_title),
        onClose = onClose,
        primaryLabel = stringResource(R.string.account_password_submit),
        onPrimary = onSubmit,
        busy = ui.busy,
        primaryEnabled = ui.canSubmit,
        message = ui.error?.let { { MessageBanner(MessageType.ERROR, it.resolve()) } },
    ) {
        SecondaryText(stringResource(R.string.account_password_text))
        PasswordField(
            stringResource(R.string.account_password_current), ui.current,
            { value -> onEdit { it.copy(current = value, currentError = null) } },
            error = ui.currentError?.resolve(), imeAction = ImeAction.Next,
        )
        PasswordField(
            stringResource(R.string.account_password_new), ui.new, { value -> onEdit { it.copy(new = value) } },
            hint = passwordHint(ui.new), newPassword = true, imeAction = ImeAction.Next,
        )
        PasswordField(
            stringResource(R.string.account_password_repeat), ui.repeat, { value -> onEdit { it.copy(repeat = value) } },
            error = if (ui.mismatch) stringResource(R.string.account_password_mismatch) else null, newPassword = true,
        )
    }
}

@Composable
private fun passwordHint(password: String): String = stringResource(
    when (if (password.isEmpty()) null else PasswordRules.hint(password)) {
        PasswordRules.Hint.TOO_LONG -> R.string.account_password_hint_long
        PasswordRules.Hint.COMMON -> R.string.account_password_hint_common
        PasswordRules.Hint.TOO_SHORT, null -> R.string.account_password_hint_short
    },
)
