package org.fuelstat.android.ui.auth

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.ServerAddress
import org.fuelstat.core.api.TermsStatus
import org.fuelstat.core.api.acceptTerms
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

data class TermsPromptState(val busy: Boolean = false, val error: UiText? = null)

class TermsPromptViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow(TermsPromptState())
    val uiState: StateFlow<TermsPromptState> = state.asStateFlow()

    fun accept(version: String) {
        if (state.value.busy) return
        state.value = TermsPromptState(busy = true)
        viewModelScope.launch {
            val accepted = apiResult { container.sessions.api().acceptTerms(version) }
            // The account tells whether the prompt is still needed, also when the terms changed in between.
            val changed = (accepted as? ApiResult.Failed)?.cause?.apiCode == "invalid_terms_version"
            val refreshed = if (accepted is ApiResult.Ok || changed) apiResult { container.account.refresh() } else null
            val failure = accepted as? ApiResult.Failed ?: refreshed as? ApiResult.Failed
            state.value = TermsPromptState(error = failure?.cause?.toAuthText())
        }
    }

    fun signOut() {
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            container.sessions.signOut()
            state.value = TermsPromptState()
        }
    }
}

/** Shown instead of the app until the current terms of use are accepted. */
@Composable
internal fun TermsPrompt(container: AppContainer, terms: TermsStatus, apiBaseUrl: String) {
    val viewModel = viewModel { TermsPromptViewModel(container) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    TermsPromptContent(
        terms,
        state,
        onOpenPage = { context.openWebPage(ServerAddress.webPageUrl(it, apiBaseUrl)) },
        onAccept = { terms.version?.let(viewModel::accept) },
        onSignOut = viewModel::signOut,
    )
}

@Composable
fun TermsPromptContent(
    terms: TermsStatus,
    state: TermsPromptState,
    onOpenPage: (String) -> Unit,
    onAccept: () -> Unit,
    onSignOut: () -> Unit,
) {
    val text = if (terms.acceptedVersion == null) R.string.auth_terms_first else R.string.auth_terms_changed
    AuthPage(
        stringResource(R.string.auth_terms_title),
        subtitle = stringResource(text, stringResource(R.string.app_name)),
        icon = R.drawable.ic_gavel,
    ) {
        if (state.error != null) MessageBanner(MessageType.ERROR, state.error.resolve())
        terms.version?.let { SecondaryText(stringResource(R.string.auth_terms_version, termsDate(it))) }
        SecondaryButton(
            stringResource(R.string.auth_terms_read),
            { onOpenPage(TERMS_PAGE) },
            icon = R.drawable.ic_open_in_new,
        )
        TextButton(onClick = { onOpenPage(PRIVACY_PAGE) }) { Text(stringResource(R.string.auth_privacy_read)) }
        PrimaryButton(stringResource(R.string.auth_terms_submit), onAccept, busy = state.busy)
        TextButton(onClick = onSignOut, enabled = !state.busy) { Text(stringResource(R.string.auth_sign_out)) }
    }
}

/** The hosted service uses dates as versions; a self-hosted server may use any text. */
private fun termsDate(version: String): String = try {
    LocalDate.parse(version).format(DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMANY))
} catch (_: DateTimeParseException) {
    version
}
