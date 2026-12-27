package org.fuelstat.android.ui.account

import android.content.Context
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialNoCreateOptionException
import androidx.credentials.exceptions.CreateCredentialProviderConfigurationException
import androidx.credentials.exceptions.CreateCredentialUnsupportedException
import androidx.credentials.exceptions.domerrors.InvalidStateError
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PasswordField
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.core.api.Passkey
import org.fuelstat.core.api.deletePasskey
import org.fuelstat.core.api.health
import org.fuelstat.core.api.passkeyRegistrationOptions
import org.fuelstat.core.api.passkeys
import org.fuelstat.core.api.registerPasskey
import org.fuelstat.core.api.renamePasskey
import org.fuelstat.core.formatDate

internal data class PasskeysUi(val supported: Boolean, val passkeys: List<Passkey>)

internal class PasskeysViewModel(private val container: AppContainer) : LoadViewModel<PasskeysUi>() {
    init {
        load()
    }

    override suspend fun fetch(): PasskeysUi {
        val api = container.sessions.api()
        return PasskeysUi(api.health().passkeysEnabled, api.passkeys().data)
    }

    /** [context] must be the activity: the system shows its dialog on top of it. */
    fun create(context: Context, password: String) = act(UiText(R.string.account_passkey_created)) {
        val api = container.sessions.api()
        val challenge = api.passkeyRegistrationOptions(password)
        val response = try {
            CredentialManager.create(context)
                .createCredential(context, CreatePublicKeyCredentialRequest(challenge.optionsJson)) as CreatePublicKeyCredentialResponse
        } catch (e: CreateCredentialException) {
            return@act showError(e.toUiText())
        }
        val passkey = api.registerPasskey(challenge.challengeId, response.registrationResponseJson, container.sessions.device.name)
        updateData { it.copy(passkeys = it.passkeys + passkey) }
    }

    fun rename(id: String, name: String) = act {
        val renamed = container.sessions.api().renamePasskey(id, name.trim())
        updateData { ui -> ui.copy(passkeys = ui.passkeys.map { if (it.id == id) renamed else it }) }
    }

    fun delete(id: String) = act(UiText(R.string.account_passkey_removed)) {
        container.sessions.api().deletePasskey(id)
        updateData { ui -> ui.copy(passkeys = ui.passkeys.filterNot { it.id == id }) }
    }

    private fun CreateCredentialException.toUiText() = UiText(
        when (this) {
            is CreateCredentialCancellationException -> R.string.account_passkey_cancelled
            is CreateCredentialNoCreateOptionException,
            is CreateCredentialProviderConfigurationException,
            is CreateCredentialUnsupportedException,
            -> R.string.account_passkey_unsupported
            // The server lists the passkeys this account already has, and one of them is on this device.
            is CreatePublicKeyCredentialDomException ->
                if (domError is InvalidStateError) R.string.account_error_passkey_exists else R.string.account_error_passkey
            else -> R.string.account_error_passkey
        },
    )
}

@Composable
internal fun PasskeysScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { PasskeysViewModel(container) }
    val state by viewModel.data.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    val context = LocalContext.current
    PasskeysContent(
        state, action,
        onBack = { nav.popBackStack() },
        onRefresh = viewModel::load,
        onCloseMessage = viewModel::closeMessage,
        onCreate = { viewModel.create(context, it) },
        onRename = viewModel::rename,
        onDelete = viewModel::delete,
    )
}

@Composable
internal fun PasskeysContent(
    state: LoadState<PasskeysUi>,
    action: ActionState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCloseMessage: () -> Unit,
    onCreate: (password: String) -> Unit,
    onRename: (id: String, name: String) -> Unit,
    onDelete: (id: String) -> Unit,
) {
    var askPassword by rememberSaveable { mutableStateOf(false) }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    ColumnScreen(
        stringResource(R.string.account_passkeys_title), onBack, action, onCloseMessage,
        refreshing = state.loading && state.data != null, onRefresh = onRefresh,
    ) {
        LoadedContent(state, onRefresh, rows = 2) { ui ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                SecondaryText(stringResource(R.string.account_passkeys_intro))
                if (!ui.supported) MessageBanner(MessageType.INFO, stringResource(R.string.account_passkeys_off))
                if (ui.passkeys.isNotEmpty()) {
                    SettingsGroup {
                        ui.passkeys.forEachIndexed { index, passkey ->
                            if (index > 0) RowDivider(Modifier.padding(horizontal = Spacing.m))
                            PasskeyRow(passkey, !action.busy, { renameId = passkey.id }, { deleteId = passkey.id })
                        }
                    }
                }
                if (ui.supported) {
                    PrimaryButton(stringResource(R.string.account_passkey_create), { askPassword = true }, busy = action.busy)
                }
            }
        }
    }
    if (askPassword) {
        var password by remember { mutableStateOf("") }
        ConfirmDialog(
            title = stringResource(R.string.account_passkey_create),
            text = stringResource(R.string.account_passkey_password_text),
            confirmLabel = stringResource(R.string.account_next),
            onConfirm = {
                if (password.isNotEmpty()) {
                    askPassword = false
                    onCreate(password)
                }
            },
            onDismiss = { askPassword = false },
        ) { PasswordField(stringResource(R.string.account_password_current), password, { password = it }) }
    }
    val passkeys = state.data?.passkeys.orEmpty()
    passkeys.firstOrNull { it.id == renameId }?.let { passkey ->
        var name by rememberSaveable(passkey.id) { mutableStateOf(passkey.name.orEmpty()) }
        ConfirmDialog(
            title = stringResource(R.string.account_passkey_rename),
            text = stringResource(R.string.account_passkey_rename_text),
            confirmLabel = stringResource(R.string.account_save),
            onConfirm = {
                if (name.isNotBlank()) {
                    renameId = null
                    onRename(passkey.id, name)
                }
            },
            onDismiss = { renameId = null },
        ) { LabeledTextField(stringResource(R.string.account_passkey_name), name, { name = it }) }
    }
    passkeys.firstOrNull { it.id == deleteId }?.let { passkey ->
        ConfirmDialog(
            title = stringResource(R.string.account_passkey_remove_title),
            text = stringResource(R.string.account_passkey_remove_text, passkeyName(passkey)),
            confirmLabel = stringResource(R.string.account_remove),
            onConfirm = {
                deleteId = null
                onDelete(passkey.id)
            },
            onDismiss = { deleteId = null },
            destructive = true,
        )
    }
}

@Composable
private fun passkeyName(passkey: Passkey): String =
    passkey.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.account_passkey_unnamed)

@Composable
private fun PasskeyRow(passkey: Passkey, enabled: Boolean, onRename: () -> Unit, onDelete: () -> Unit) {
    val name = passkeyName(passkey)
    Row(
        Modifier.padding(start = Spacing.m, end = Spacing.xxs, top = Spacing.xs, bottom = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            SecondaryText(stringResource(R.string.account_passkey_since, formatDate(passkey.createdAt)))
            if (passkey.lastUsedAt != null) SecondaryText(stringResource(R.string.account_last_used, formatDate(passkey.lastUsedAt)))
        }
        IconButton(onRename, enabled = enabled) {
            Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.account_passkey_rename_action, name))
        }
        IconButton(onDelete, enabled = enabled) {
            Icon(
                painterResource(R.drawable.ic_delete),
                stringResource(R.string.account_passkey_remove_action, name),
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}
