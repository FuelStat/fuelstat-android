package org.fuelstat.android.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.async
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.offline.signOutWarning
import org.fuelstat.core.api.DeviceSession
import org.fuelstat.core.api.deviceSessions
import org.fuelstat.core.api.endDeviceSession
import org.fuelstat.core.api.revokeAllSessions
import org.fuelstat.core.formatDateTime

internal class DevicesViewModel(private val container: AppContainer) : LoadViewModel<List<DeviceSession>>() {
    init {
        load()
    }

    override suspend fun fetch(): List<DeviceSession> = container.sessions.api().deviceSessions().data

    fun signOut(id: String) = act(UiText(R.string.account_device_signed_out)) {
        container.sessions.api().endDeviceSession(id)
        updateData { list -> list.filterNot { it.id == id } }
    }

    fun signOutEverywhere() = act {
        // In the scope of the app: this screen goes away while the session is being cleared.
        container.scope.async {
            runCatching {
                val user = container.account.user.value ?: container.account.refresh()
                container.sessions.api().revokeAllSessions(user.id)
                container.sessions.clearSession()
                container.clearImageCache()
            }
        }.await().getOrThrow()
    }
}

@Composable
internal fun DevicesScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { DevicesViewModel(container) }
    val state by viewModel.data.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    DevicesContent(
        state, action,
        onBack = { nav.popBackStack() },
        onRefresh = viewModel::load,
        onCloseMessage = viewModel::closeMessage,
        onSignOut = viewModel::signOut,
        onSignOutEverywhere = viewModel::signOutEverywhere,
        pendingCount = container.outbox::pendingCount,
    )
}

@Composable
internal fun DevicesContent(
    state: LoadState<List<DeviceSession>>,
    action: ActionState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCloseMessage: () -> Unit,
    onSignOut: (String) -> Unit,
    onSignOutEverywhere: () -> Unit,
    pendingCount: suspend () -> Int = { 0 },
) {
    var askId by rememberSaveable { mutableStateOf<String?>(null) }
    var askAll by rememberSaveable { mutableStateOf(false) }
    ColumnScreen(
        stringResource(R.string.account_devices_title), onBack, action, onCloseMessage,
        refreshing = state.loading && state.data != null, onRefresh = onRefresh,
    ) {
        LoadedContent(state, onRefresh) { devices ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                SettingsGroup(footer = stringResource(R.string.account_devices_footer)) {
                    if (devices.isEmpty()) SecondaryText(stringResource(R.string.account_devices_empty), Modifier.padding(Spacing.m))
                    devices.forEachIndexed { index, device ->
                        if (index > 0) RowDivider(Modifier.padding(horizontal = Spacing.m))
                        DeviceRow(device, enabled = !action.busy, onSignOut = { askId = device.id })
                    }
                }
                DestructiveButton(
                    stringResource(R.string.account_sign_out_everywhere), { askAll = true },
                    enabled = !action.busy, icon = R.drawable.ic_logout,
                )
            }
        }
    }
    val asked = state.data?.firstOrNull { it.id == askId }
    if (asked != null) {
        ConfirmDialog(
            title = stringResource(R.string.account_device_sign_out_title),
            text = stringResource(R.string.account_device_sign_out_text, deviceName(asked)),
            confirmLabel = stringResource(R.string.profile_logout),
            onConfirm = {
                askId = null
                onSignOut(asked.id)
            },
            onDismiss = { askId = null },
        )
    }
    pendingWhen(askAll, pendingCount)?.let { pending ->
        ConfirmDialog(
            title = stringResource(R.string.account_sign_out_everywhere_title),
            text = listOfNotNull(signOutWarning(pending), stringResource(R.string.account_sign_out_everywhere_text))
                .joinToString("\n\n"),
            confirmLabel = stringResource(R.string.profile_logout),
            onConfirm = {
                askAll = false
                onSignOutEverywhere()
            },
            onDismiss = { askAll = false },
            destructive = true,
        )
    }
}

@Composable
private fun deviceName(device: DeviceSession): String =
    device.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.account_device_unknown)

@Composable
private fun DeviceRow(device: DeviceSession, enabled: Boolean, onSignOut: () -> Unit) {
    val name = deviceName(device)
    Row(
        Modifier.padding(start = Spacing.m, end = Spacing.xxs, top = Spacing.xs, bottom = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_smartphone), null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            val platform = when (device.platform) {
                "android" -> stringResource(R.string.account_device_android)
                "ios" -> stringResource(R.string.account_device_ios)
                else -> device.platform
            }
            val app = listOfNotNull(platform, device.appVersion).joinToString(" ")
            if (app.isNotEmpty()) SecondaryText(app)
            SecondaryText(
                if (device.current) {
                    stringResource(R.string.account_device_current)
                } else {
                    stringResource(R.string.account_last_used, formatDateTime(device.lastUsedAt))
                },
            )
        }
        if (!device.current) {
            IconButton(onSignOut, enabled = enabled) {
                Icon(painterResource(R.drawable.ic_logout), stringResource(R.string.account_device_sign_out_action, name))
            }
        }
    }
}
