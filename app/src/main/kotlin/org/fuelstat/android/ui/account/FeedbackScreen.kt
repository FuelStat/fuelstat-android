package org.fuelstat.android.ui.account

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.ChoiceChips
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.FormScaffold
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.api.FeedbackCategory
import org.fuelstat.core.api.sendFeedback

@get:StringRes
internal val FeedbackCategory.label: Int
    get() = when (this) {
        FeedbackCategory.BUG -> R.string.account_feedback_bug
        FeedbackCategory.IDEA -> R.string.account_feedback_idea
        FeedbackCategory.PRAISE -> R.string.account_feedback_praise
        FeedbackCategory.OTHER -> R.string.account_feedback_other
    }

internal data class FeedbackUi(val busy: Boolean = false, val sent: Boolean = false, val error: UiText? = null)

internal class FeedbackViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow(FeedbackUi())
    val ui: StateFlow<FeedbackUi> = state.asStateFlow()
    val origin: String = originText(container.sessions.device.name)

    fun send(category: FeedbackCategory, message: String) {
        if (state.value.busy) return
        state.value = FeedbackUi(busy = true)
        viewModelScope.launch {
            state.value = when (val result = apiResult { container.sessions.api().sendFeedback(category, message.trim(), origin) }) {
                is ApiResult.Ok -> FeedbackUi(sent = true)
                is ApiResult.Failed -> FeedbackUi(error = result.text)
            }
        }
    }
}

@Composable
internal fun FeedbackScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { FeedbackViewModel(container) }
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val close = { nav.popBackStack(); Unit }
    if (ui.sent) {
        DetailScaffold(stringResource(R.string.account_feedback_title), close) { padding ->
            EmptyState(
                R.drawable.ic_check_circle, stringResource(R.string.account_feedback_done), Modifier.padding(padding),
                text = stringResource(R.string.account_feedback_done_text),
                actionLabel = stringResource(R.string.account_done), onAction = close,
            )
        }
    } else {
        FeedbackContent(ui, viewModel.origin, close, viewModel::send)
    }
}

@Composable
internal fun FeedbackContent(ui: FeedbackUi, origin: String, onClose: () -> Unit, onSend: (FeedbackCategory, String) -> Unit) {
    var category by rememberSaveable { mutableStateOf(FeedbackCategory.BUG) }
    var message by rememberSaveable { mutableStateOf("") }
    FormScaffold(
        title = stringResource(R.string.account_feedback_title),
        onClose = onClose,
        primaryLabel = stringResource(R.string.account_feedback_send),
        onPrimary = { onSend(category, message) },
        busy = ui.busy,
        primaryEnabled = message.isNotBlank(),
        message = ui.error?.let { { MessageBanner(MessageType.ERROR, it.resolve()) } },
    ) {
        SecondaryText(stringResource(R.string.account_feedback_text))
        ChoiceChips(FeedbackCategory.entries, category, { category = it }, { stringResource(it.label) })
        LabeledTextField(
            stringResource(R.string.account_feedback_message), message, { message = it.take(MAX_MESSAGE) },
            hint = stringResource(R.string.account_feedback_hint), singleLine = false,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
        )
        SecondaryText(stringResource(R.string.account_feedback_origin, origin))
    }
}

/** Limit of the API. */
private const val MAX_MESSAGE = 5000
