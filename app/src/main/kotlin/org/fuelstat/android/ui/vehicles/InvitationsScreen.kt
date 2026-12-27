package org.fuelstat.android.ui.vehicles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.api.Invitation
import org.fuelstat.core.api.acceptInvitation
import org.fuelstat.core.api.declineInvitation
import org.fuelstat.core.api.invitations
import org.fuelstat.core.formatDate

data class InvitationsState(
    val invitations: List<Invitation>? = null,
    /** The API hides invitations until the address is confirmed. */
    val emailUnverified: Boolean = false,
    val loading: Boolean = true,
    val error: UiText? = null,
    /** Invitation that is being answered. */
    val busyId: String? = null,
    val message: UiText? = null,
)

class InvitationsViewModel(private val container: AppContainer) : ViewModel() {
    private val mutable = MutableStateFlow(InvitationsState())
    val state: StateFlow<InvitationsState> = mutable.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            container.account.user.collect { user -> mutable.update { it.copy(emailUnverified = user?.emailVerified == false) } }
        }
    }

    fun refresh() {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        mutable.update { it.copy(loading = true) }
        val result = apiResult { container.sessions.api().invitations().data }
        mutable.update {
            when (result) {
                is ApiResult.Ok -> it.copy(invitations = result.value, loading = false, error = null)
                is ApiResult.Failed -> it.copy(loading = false, error = result.text)
            }
        }
    }

    fun messageShown() = mutable.update { it.copy(message = null) }

    fun answer(invitation: Invitation, accept: Boolean) {
        if (mutable.value.busyId != null) return
        mutable.update { it.copy(busyId = invitation.id) }
        viewModelScope.launch {
            val result = apiResult {
                val api = container.sessions.api()
                if (accept) api.acceptInvitation(invitation.id) else api.declineInvitation(invitation.id)
            }
            val text = when {
                result is ApiResult.Failed -> result.cause.toSharingText()
                accept -> UiText(R.string.vehicles_invitation_accepted)
                else -> UiText(R.string.vehicles_invitation_declined)
            }
            mutable.update { it.copy(busyId = null, message = text) }
            load()
            // The number of open invitations is part of the account.
            apiResult { container.account.refresh() }
            if (accept && result is ApiResult.Ok) {
                apiResult { container.vehicles.refresh() }
                container.changes.notifyChanged()
            }
        }
    }
}

@Composable
fun InvitationsScreen(
    state: InvitationsState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onAnswer: (Invitation, accept: Boolean) -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(state.message, snackbar, onMessageShown)
    DetailScaffold(stringResource(R.string.vehicles_invitations), onBack, snackbarHostState = snackbar) { padding ->
        RefreshablePage(padding, state.invitations != null, state.loading, state.error, onRefresh) {
            if (state.invitations.isNullOrEmpty()) {
                EmptyState(
                    R.drawable.ic_mail,
                    stringResource(R.string.vehicles_invitations_empty),
                    Modifier.fillMaxWidth(),
                    text = stringResource(
                        if (state.emailUnverified) R.string.vehicles_invitations_unverified
                        else R.string.vehicles_invitations_empty_text,
                    ),
                )
            }
            state.invitations?.forEach { invitation ->
                CardContainer {
                    Text(
                        invitation.vehicleName.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    invitation.invitedByName?.let { SecondaryText(stringResource(R.string.vehicles_invited_by, it)) }
                    SecondaryText(
                        stringResource(
                            if (invitation.role == "editor") R.string.vehicles_role_editor_long else R.string.vehicles_role_viewer,
                        ),
                    )
                    SecondaryText(stringResource(R.string.vehicles_invitation_until, formatDate(invitation.expiresAt)))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        val enabled = state.busyId == null
                        SecondaryButton(stringResource(R.string.vehicles_accept), { onAnswer(invitation, true) }, Modifier, enabled)
                        TextButton(onClick = { onAnswer(invitation, false) }, enabled = enabled) {
                            Text(stringResource(R.string.vehicles_decline))
                        }
                    }
                }
            }
        }
    }
}
