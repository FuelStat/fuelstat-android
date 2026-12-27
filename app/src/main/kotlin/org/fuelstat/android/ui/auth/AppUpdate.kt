package org.fuelstat.android.ui.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.BuildConfig
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionState
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.AppVersionCheck
import org.fuelstat.core.api.health

data class AppUpdateState(
    val required: Boolean = false,
    /** Newer version to mention; null when there is none or the hint was closed. */
    val recommended: String? = null,
    val checking: Boolean = false,
    val error: UiText? = null,
)

/** Compares the app with the versions the server supports, once per session and again on request. */
class AppUpdateViewModel(private val container: AppContainer) : ViewModel() {
    private data class Check(
        val status: AppVersionCheck.Status = AppVersionCheck.Status.UpToDate,
        val running: Boolean = false,
        val error: UiText? = null,
    )

    private val check = MutableStateFlow(Check())

    val uiState: StateFlow<AppUpdateState> =
        combine(check, container.sessions.appOutdated, container.settings.store.data) { check, refused, settings ->
            val newer = (check.status as? AppVersionCheck.Status.UpdateRecommended)?.version
            AppUpdateState(
                required = refused || check.status is AppVersionCheck.Status.UpdateRequired,
                recommended = newer.takeIf { it != settings[KEY_CLOSED] },
                checking = check.running,
                error = check.error,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUpdateState())

    init {
        viewModelScope.launch {
            container.sessions.sessionState.collectLatest { session ->
                // The answer belongs to one server; another one may support this version.
                check.value = Check()
                container.sessions.resetAppOutdated()
                if (session is SessionState.SignedIn) load()
            }
        }
    }

    fun recheck() {
        if (check.value.running) return
        viewModelScope.launch { load() }
    }

    fun closeHint() {
        val version = uiState.value.recommended ?: return
        viewModelScope.launch { container.settings.store.edit { it[KEY_CLOSED] = version } }
    }

    fun signOut() {
        viewModelScope.launch { container.sessions.signOut() }
    }

    private suspend fun load() {
        check.update { it.copy(running = true, error = null) }
        when (val result = apiResult { container.sessions.api().health() }) {
            is ApiResult.Ok -> {
                container.sessions.resetAppOutdated()
                check.value = Check(AppVersionCheck.status(BuildConfig.VERSION_NAME, result.value.android))
            }
            is ApiResult.Failed -> check.update { it.copy(running = false, error = result.text) }
        }
    }

    private companion object {
        val KEY_CLOSED = stringPreferencesKey("update_hint_closed")
    }
}

/** Blocks the app when the server no longer supports this version. Signing out allows to use another server. */
@Composable
fun UpdateRequiredContent(state: AppUpdateState, onOpen: () -> Unit, onRecheck: () -> Unit, onSignOut: () -> Unit) {
    AuthPage(
        stringResource(R.string.auth_update_title),
        subtitle = stringResource(R.string.auth_update_text, stringResource(R.string.app_name)),
        icon = R.drawable.ic_download,
    ) {
        PrimaryButton(stringResource(R.string.auth_update_open), onOpen)
        SecondaryButton(stringResource(R.string.auth_update_check), onRecheck, enabled = !state.checking)
        SecondaryButton(stringResource(R.string.auth_sign_out), onSignOut)
        if (state.error != null) {
            MessageBanner(MessageType.ERROR, state.error.resolve())
        }
    }
}

@Composable
internal fun UpdateRequiredScreen(state: AppUpdateState, viewModel: AppUpdateViewModel) {
    val context = LocalContext.current
    UpdateRequiredContent(state, { context.openInBrowser(RELEASES_URL) }, viewModel::recheck, viewModel::signOut)
}
