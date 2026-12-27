package org.fuelstat.android.ui.vehicles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ChoiceChips
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.VehicleInvitation
import org.fuelstat.core.api.VehicleMember
import org.fuelstat.core.api.VehicleMembers
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.changeMemberRole
import org.fuelstat.core.api.inviteToVehicle
import org.fuelstat.core.api.leaveVehicle
import org.fuelstat.core.api.removeMember
import org.fuelstat.core.api.vehicleMembers
import org.fuelstat.core.api.withdrawInvitation
import org.fuelstat.core.formatDate

data class SharingState(
    val members: VehicleMembers? = null,
    val ownUserId: String? = null,
    /** Archived vehicles cannot be shared further. */
    val archived: Boolean = false,
    val loading: Boolean = true,
    val error: UiText? = null,
    val busy: Boolean = false,
    val inviteError: UiText? = null,
    /** Grows with every sent invitation, so the form empties itself. */
    val invited: Int = 0,
    val message: UiText? = null,
    val left: Boolean = false,
)

class VehicleSharingViewModel(private val container: AppContainer, private val vehicleId: String) : ViewModel() {
    private val mutable = MutableStateFlow(
        SharingState(
            ownUserId = container.account.user.value?.id,
            archived = container.vehicles.find(vehicleId)?.isArchived == true,
        ),
    )
    val state: StateFlow<SharingState> = mutable.asStateFlow()

    init {
        refresh()
        viewModelScope.launch { container.account.user.collect { user -> mutable.update { it.copy(ownUserId = user?.id) } } }
    }

    fun refresh() {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        mutable.update { it.copy(loading = true) }
        val result = apiResult { container.sessions.api().vehicleMembers(vehicleId) }
        mutable.update {
            when (result) {
                is ApiResult.Ok -> it.copy(members = result.value, loading = false, error = null)
                is ApiResult.Failed -> it.copy(loading = false, error = result.text)
            }
        }
    }

    fun messageShown() = mutable.update { it.copy(message = null) }

    fun invite(email: String, role: VehicleRole) {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true, inviteError = null) }
        viewModelScope.launch {
            when (val result = apiResult { container.sessions.api().inviteToVehicle(vehicleId, email.trim(), role) }) {
                is ApiResult.Ok -> {
                    val text = if (result.value.mailed == false) R.string.vehicles_invited_no_mail else R.string.vehicles_invited
                    mutable.update {
                        it.copy(busy = false, invited = it.invited + 1, message = UiText(text, listOf(result.value.email)))
                    }
                    load()
                }
                is ApiResult.Failed ->
                    mutable.update { it.copy(busy = false, inviteError = result.cause.toSharingText()) }
            }
        }
    }

    fun withdraw(invitation: VehicleInvitation) =
        change(R.string.vehicles_withdrawn) { withdrawInvitation(vehicleId, invitation.id) }

    fun changeRole(member: VehicleMember, role: VehicleRole) {
        if (member.role != role) change(R.string.vehicles_role_changed) { changeMemberRole(vehicleId, member.userId, role) }
    }

    fun remove(member: VehicleMember) = change(R.string.vehicles_member_removed) { removeMember(vehicleId, member.userId) }

    private fun change(done: Int, call: suspend FuelstatApi.() -> Unit) {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true) }
        viewModelScope.launch {
            val result = apiResult { container.sessions.api().call() }
            val text = if (result is ApiResult.Failed) result.cause.toSharingText() else UiText(done)
            mutable.update { it.copy(busy = false, message = text) }
            load()
        }
    }

    fun leave() {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true) }
        viewModelScope.launch {
            when (val result = apiResult { container.sessions.api().leaveVehicle(vehicleId) }) {
                is ApiResult.Ok -> {
                    mutable.update { it.copy(busy = false, left = true) }
                    container.vehicles.remove(vehicleId)
                    container.changes.notifyChanged()
                }
                is ApiResult.Failed -> mutable.update { it.copy(busy = false, message = result.cause.toSharingText()) }
            }
        }
    }
}

class SharingActions(
    val back: () -> Unit = {},
    val refresh: () -> Unit = {},
    val invite: (String, VehicleRole) -> Unit = { _, _ -> },
    val withdraw: (VehicleInvitation) -> Unit = {},
    val changeRole: (VehicleMember, VehicleRole) -> Unit = { _, _ -> },
    val remove: (VehicleMember) -> Unit = {},
    val leave: () -> Unit = {},
    val messageShown: () -> Unit = {},
)

private val MemberRoles = listOf(VehicleRole.EDITOR, VehicleRole.VIEWER)

@Composable
fun VehicleSharingScreen(state: SharingState, actions: SharingActions) {
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(state.message, snackbar, actions.messageShown)
    var removing by remember { mutableStateOf<VehicleMember?>(null) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val members = state.members
    val isOwner = members?.role == VehicleRole.OWNER

    DetailScaffold(stringResource(R.string.vehicles_shared_with), actions.back, snackbarHostState = snackbar) { padding ->
        RefreshablePage(padding, members != null, state.loading, state.error, actions.refresh) {
            if (members == null) return@RefreshablePage
            CardContainer {
                members.owner?.let { MemberRow(it, state.ownUserId, null, null) }
                members.members.forEach { member ->
                    RowDivider()
                    MemberRow(
                        member,
                        state.ownUserId,
                        onRole = if (isOwner && !state.archived) ({ actions.changeRole(member, it) }) else null,
                        onRemove = if (isOwner) ({ removing = member }) else null,
                    )
                }
                if (members.members.isEmpty()) SecondaryText(stringResource(R.string.vehicles_not_shared))
            }
            if (members.invitations.isNotEmpty()) {
                CardContainer {
                    SectionHeader(stringResource(R.string.vehicles_open_invitations))
                    members.invitations.forEachIndexed { index, invitation ->
                        if (index > 0) RowDivider()
                        InvitationRow(invitation) { actions.withdraw(invitation) }
                    }
                }
            }
            if (isOwner && !state.archived) InviteCard(state, actions)
            if (!isOwner) {
                DestructiveButton(stringResource(R.string.vehicles_leave), { leaving = true }, icon = R.drawable.ic_logout)
            }
        }
    }
    removing?.let { member ->
        ConfirmDialog(
            stringResource(R.string.vehicles_remove_member_title),
            stringResource(R.string.vehicles_remove_member_text, member.name ?: member.email.orEmpty()),
            stringResource(R.string.vehicles_remove_member),
            onConfirm = { removing = null; actions.remove(member) },
            onDismiss = { removing = null },
            destructive = true,
        )
    }
    if (leaving) {
        ConfirmDialog(
            stringResource(R.string.vehicles_leave_title),
            stringResource(R.string.vehicles_leave_text),
            stringResource(R.string.vehicles_leave),
            onConfirm = { leaving = false; actions.leave() },
            onDismiss = { leaving = false },
            destructive = true,
        )
    }
}

@Composable
private fun MemberRow(
    member: VehicleMember,
    ownUserId: String?,
    onRole: ((VehicleRole) -> Unit)?,
    onRemove: (() -> Unit)?,
) {
    val name = member.name ?: member.email.orEmpty()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 56.dp), Arrangement.spacedBy(Spacing.s), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = Spacing.xs)) {
                Text(
                    if (member.userId == ownUserId) stringResource(R.string.vehicles_member_you, name) else name,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (onRole == null) SecondaryText(stringResource(member.role.label))
            }
            if (onRemove != null) {
                IconButton(onRemove) {
                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.vehicles_remove_member_named, name))
                }
            }
        }
        if (onRole != null) ChoiceChips(MemberRoles, member.role, onRole, { stringResource(it.label) })
    }
}

@Composable
private fun InvitationRow(invitation: VehicleInvitation, onWithdraw: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), Arrangement.spacedBy(Spacing.s), Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = Spacing.xs)) {
            Text(invitation.email, style = MaterialTheme.typography.titleMedium)
            SecondaryText(
                stringResource(R.string.vehicles_invitation_details, stringResource(invitation.role.label), formatDate(invitation.expiresAt)),
            )
        }
        IconButton(onWithdraw) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.vehicles_withdraw_named, invitation.email))
        }
    }
}

@Composable
private fun InviteCard(state: SharingState, actions: SharingActions) {
    var email by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf(VehicleRole.EDITOR) }
    var emptied by rememberSaveable { mutableStateOf(state.invited) }
    LaunchedEffect(state.invited) {
        if (state.invited > emptied) email = ""
        emptied = state.invited
    }
    val send = { if (email.isNotBlank()) actions.invite(email, role) }
    CardContainer {
        SectionHeader(stringResource(R.string.vehicles_invite_title))
        LabeledTextField(
            stringResource(R.string.vehicles_invite_email),
            email,
            { email = it },
            error = state.inviteError?.resolve(),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Email, ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { send() }),
            contentType = ContentType.EmailAddress,
        )
        ChoiceChips(MemberRoles, role, { role = it }, { stringResource(it.label) })
        SecondaryText(stringResource(R.string.vehicles_invite_hint))
        PrimaryButton(stringResource(R.string.vehicles_invite), send, busy = state.busy, enabled = email.isNotBlank())
    }
}
