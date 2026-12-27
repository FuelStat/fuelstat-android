package org.fuelstat.android.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionRepository
import org.fuelstat.android.data.SessionState
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.PasswordField
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.nav.ExportRoute
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.DeviceInfo
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.LoginResult
import org.fuelstat.core.api.TokenSource
import org.fuelstat.core.api.User
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.deleteAccount
import org.fuelstat.core.api.endCurrentSession
import org.fuelstat.core.api.login

/** Exported before the deletion: all own vehicles, archived ones too. */
internal data class DeleteAccountUi(val user: User, val vehicles: List<Vehicle>)

internal class DeleteAccountViewModel(private val container: AppContainer) : LoadViewModel<DeleteAccountUi>() {
    private val mutableVerified = MutableStateFlow(false)

    /** The password was right; the last question is open. */
    val verified: StateFlow<Boolean> = mutableVerified.asStateFlow()

    init {
        load()
    }

    override suspend fun fetch() = DeleteAccountUi(
        container.account.refresh(),
        container.vehicles.refresh().filter { it.role == VehicleRole.OWNER },
    )

    fun verify(password: String) {
        val user = data.value.data?.user ?: return
        act {
            if (container.sessions.isPasswordOf(user.email, password)) {
                mutableVerified.value = true
            } else {
                showError(UiText(R.string.error_invalid_password))
            }
        }
    }

    fun cancel() {
        mutableVerified.value = false
    }

    fun delete() {
        val user = data.value.data?.user ?: return
        // Without the check of the password nothing is deleted, whatever the screen does.
        if (!mutableVerified.value) return
        mutableVerified.value = false
        act {
            // In the scope of the app: once the server deleted the account, the local data must go too.
            container.scope.async {
                runCatching {
                    container.sessions.api().deleteAccount(user.id)
                    container.sessions.clearSession()
                    container.clearImageCache()
                }
            }.await().getOrThrow()
        }
    }
}

internal suspend fun SessionRepository.isPasswordOf(email: String, password: String): Boolean {
    val baseUrl = (sessionState.value as? SessionState.SignedIn)?.session?.apiBaseUrl
        ?: throw ApiException.Http(401, "missing_token", null)
    return checkPassword(email, password, device, publicApi(baseUrl)) { FuelstatApi(baseUrl, httpClient, tokens = it) }
}

/**
 * Checks the password with a sign-in, because deleting an account asks the API for none. With two-factor the API
 * answers `mfa_required` only after the right password. The session this creates is ended at once through [withTokens].
 */
internal suspend fun checkPassword(
    email: String,
    password: String,
    device: DeviceInfo,
    api: FuelstatApi,
    withTokens: (TokenSource) -> FuelstatApi,
): Boolean {
    val result = try {
        api.login(email, password, device)
    } catch (e: ApiException.Http) {
        if (e.code == "invalid_credentials") return false else throw e
    }
    if (result is LoginResult.Success) {
        val token = result.tokens.accessToken
        val source = object : TokenSource {
            override suspend fun accessToken() = token
            override suspend fun renew(rejected: String): String? = null
        }
        apiResult { withTokens(source).endCurrentSession() }
    }
    return true
}

@Composable
internal fun DeleteAccountScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { DeleteAccountViewModel(container) }
    val state by viewModel.data.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    val verified by viewModel.verified.collectAsStateWithLifecycle()
    DeleteAccountContent(
        state, action, verified,
        onBack = { nav.popBackStack() },
        onRefresh = viewModel::load,
        onCloseMessage = viewModel::closeMessage,
        onExport = { nav.navigate(ExportRoute(it)) },
        onVerify = viewModel::verify,
        onCancel = viewModel::cancel,
        onDelete = viewModel::delete,
        pendingCount = container.outbox::pendingCount,
    )
}

@Composable
internal fun DeleteAccountContent(
    state: LoadState<DeleteAccountUi>,
    action: ActionState,
    verified: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCloseMessage: () -> Unit,
    onExport: (vehicleId: String) -> Unit,
    onVerify: (password: String) -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    pendingCount: suspend () -> Int = { 0 },
) {
    var password by remember { mutableStateOf("") }
    ColumnScreen(stringResource(R.string.account_delete_title), onBack, action, onCloseMessage) {
        LoadedContent(state, onRefresh) { ui ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                CardContainer {
                    SectionHeader(stringResource(R.string.account_delete_what))
                    SecondaryText(stringResource(R.string.account_delete_own))
                    SecondaryText(stringResource(R.string.account_delete_shared))
                    SecondaryText(stringResource(R.string.account_delete_final))
                }
                if (ui.vehicles.isNotEmpty()) {
                    SettingsGroup(
                        title = stringResource(R.string.account_delete_export),
                        footer = stringResource(R.string.account_delete_export_text),
                    ) {
                        ui.vehicles.forEach { vehicle ->
                            NavigationRow(vehicle.name, { onExport(vehicle.id) }, icon = R.drawable.ic_download)
                        }
                    }
                }
                CardContainer {
                    SectionHeader(stringResource(R.string.account_delete_confirm))
                    SecondaryText(stringResource(R.string.account_delete_password_text, ui.user.email))
                    PasswordField(stringResource(R.string.account_password_current), password, { password = it }, enabled = !action.busy)
                    DestructiveButton(
                        stringResource(R.string.account_delete_action), { onVerify(password) },
                        enabled = password.isNotEmpty() && !action.busy,
                    )
                }
            }
        }
    }
    pendingWhen(verified, pendingCount)?.let { pending ->
        val lost = if (pending > 0) pluralStringResource(R.plurals.account_delete_pending, pending, pending) else null
        ConfirmDialog(
            title = stringResource(R.string.account_delete_last_title),
            text = listOfNotNull(lost, stringResource(R.string.account_delete_last_text)).joinToString("\n\n"),
            confirmLabel = stringResource(R.string.account_delete_action),
            onConfirm = onDelete,
            onDismiss = onCancel,
            destructive = true,
        )
    }
}
