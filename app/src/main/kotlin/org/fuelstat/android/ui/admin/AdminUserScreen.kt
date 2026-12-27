package org.fuelstat.android.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ChoiceChips
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DateField
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.SwitchRow
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.account.ActionState
import org.fuelstat.android.ui.account.ColumnScreen
import org.fuelstat.android.ui.account.LoadViewModel
import org.fuelstat.android.ui.account.LoadedContent
import org.fuelstat.android.ui.account.onOff
import org.fuelstat.android.ui.account.planName
import org.fuelstat.core.api.AdminUser
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.PlanChange
import org.fuelstat.core.api.deleteAccount
import org.fuelstat.core.api.planHistory
import org.fuelstat.core.api.revokeAllSessions
import org.fuelstat.core.api.setBetaTester
import org.fuelstat.core.api.setPlan
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatDateTime
import org.fuelstat.core.parseApiDate
import org.fuelstat.core.toApiTimestamp
import java.time.LocalDate

internal data class AdminUserUi(val user: AdminUser, val history: List<PlanChange>, val isSelf: Boolean)

internal class AdminUserViewModel(private val container: AppContainer, private val userId: String) : LoadViewModel<AdminUserUi>() {
    private val gone = MutableStateFlow(false)

    /** The account was deleted; the screen closes. */
    val deleted: StateFlow<Boolean> = gone.asStateFlow()

    init {
        load()
    }

    override suspend fun fetch(): AdminUserUi {
        val api = container.sessions.api()
        // GET /auth/users/:id leaves out plan, beta and activity, so the account comes from the list.
        val user = api.allUsers().firstOrNull { it.id == userId } ?: throw ApiException.Http(404, "user_not_found", null)
        val own = container.account.user.value ?: container.account.refresh()
        return AdminUserUi(user, api.planHistory(userId), own.id == userId)
    }

    fun setBeta(on: Boolean) = act {
        container.sessions.api().setBetaTester(userId, on)
        updateData { it.copy(user = it.user.copy(betaTester = on)) }
    }

    /** [until] is the last day in Germany on which the plan is valid. */
    fun setPlan(plan: String, until: LocalDate?, note: String) = act(UiText(R.string.admin_plan_saved)) {
        val end = until?.let { toApiTimestamp(it.atTime(23, 59, 59)) }
        container.sessions.api().setPlan(userId, plan, end, note.trim().ifEmpty { null })
        val fresh = fetch()
        updateData { fresh }
    }

    fun signOut() = act(UiText(R.string.admin_signed_out)) { container.sessions.api().revokeAllSessions(userId) }

    fun delete() = act {
        // The own account is deleted in the profile, with its password.
        if (data.value.data?.isSelf != false) return@act
        container.sessions.api().deleteAccount(userId)
        gone.value = true
    }
}

@Composable
internal fun AdminUserScreen(container: AppContainer, nav: NavController, userId: String, onDeleted: () -> Unit) {
    val viewModel = viewModel(key = userId) { AdminUserViewModel(container, userId) }
    val state by viewModel.data.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    LaunchedEffect(deleted) { if (deleted) onDeleted() }
    AdminUserContent(
        state, action,
        onBack = { nav.popBackStack() },
        onRefresh = viewModel::load,
        onCloseMessage = viewModel::closeMessage,
        onBeta = viewModel::setBeta,
        onPlan = viewModel::setPlan,
        onSignOut = viewModel::signOut,
        onDelete = viewModel::delete,
    )
}

private enum class Ask { PLAN, SIGN_OUT, DELETE }

@Composable
internal fun AdminUserContent(
    state: LoadState<AdminUserUi>,
    action: ActionState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCloseMessage: () -> Unit,
    onBeta: (Boolean) -> Unit,
    onPlan: (plan: String, until: LocalDate?, note: String) -> Unit,
    onSignOut: () -> Unit,
    onDelete: () -> Unit,
) {
    ColumnScreen(
        stringResource(R.string.admin_user), onBack, action, onCloseMessage,
        refreshing = state.loading && state.data != null, onRefresh = onRefresh,
    ) {
        LoadedContent(state, onRefresh) { ui ->
            val user = ui.user
            var ask by rememberSaveable { mutableStateOf<Ask?>(null) }
            // The stored plan is the starting point again after it was changed.
            var plan by rememberSaveable(user.plan, user.planUntil) { mutableStateOf(user.plan ?: "free") }
            var until by rememberSaveable(user.plan, user.planUntil) { mutableStateOf(parseApiDate(user.planUntil)?.toString()) }
            var note by rememberSaveable(user.plan, user.planUntil) { mutableStateOf("") }
            val untilDate = until?.let(LocalDate::parse).takeIf { plan != "free" }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                UserFacts(user)
                SettingsGroup {
                    SwitchRow(stringResource(R.string.admin_beta), user.betaTester, onBeta, enabled = !action.busy)
                }
                CardContainer {
                    SectionHeader(stringResource(R.string.account_plan_title))
                    // An unknown plan of a newer server stays selectable, so that saving does not change it by accident.
                    ChoiceChips((PLANS + plan).distinct(), plan, { plan = it }, { planName(it) })
                    if (plan != "free") {
                        DateField(
                            stringResource(R.string.admin_plan_until), untilDate, { until = it.toString() },
                            onClear = { until = null },
                        )
                        SecondaryText(stringResource(R.string.admin_plan_until_hint))
                    }
                    LabeledTextField(
                        stringResource(R.string.admin_plan_note), note, { note = it.take(200) },
                        hint = stringResource(R.string.admin_plan_note_hint),
                    )
                    PrimaryButton(stringResource(R.string.admin_plan_save), { ask = Ask.PLAN }, busy = action.busy)
                }
                History(ui.history)
                if (ui.isSelf) {
                    SecondaryText(stringResource(R.string.admin_self))
                } else {
                    SecondaryButton(
                        stringResource(R.string.account_sign_out_everywhere), { ask = Ask.SIGN_OUT },
                        enabled = !action.busy, icon = R.drawable.ic_logout,
                    )
                    DestructiveButton(stringResource(R.string.admin_delete), { ask = Ask.DELETE }, enabled = !action.busy)
                }
            }
            val close = { ask = null }
            when (ask) {
                Ask.PLAN -> ConfirmDialog(
                    title = stringResource(R.string.admin_plan_ask_title),
                    text = stringResource(R.string.admin_plan_ask_text, user.email, planName(plan)),
                    confirmLabel = stringResource(R.string.admin_plan_save),
                    onConfirm = { close(); onPlan(plan, untilDate, note) },
                    onDismiss = close,
                )
                Ask.SIGN_OUT -> ConfirmDialog(
                    title = stringResource(R.string.account_sign_out_everywhere_title),
                    text = stringResource(R.string.admin_sign_out_text, user.email),
                    confirmLabel = stringResource(R.string.profile_logout),
                    onConfirm = { close(); onSignOut() },
                    onDismiss = close,
                )
                Ask.DELETE -> ConfirmDialog(
                    title = stringResource(R.string.admin_delete_title),
                    text = stringResource(R.string.admin_delete_text, user.email),
                    confirmLabel = stringResource(R.string.admin_delete),
                    onConfirm = { close(); onDelete() },
                    onDismiss = close,
                    destructive = true,
                )
                null -> Unit
            }
        }
    }
}

private val PLANS = listOf("free", "plus", "fleet")

@Composable
private fun UserFacts(user: AdminUser) {
    CardContainer {
        SectionHeader(user.username?.takeIf { it.isNotBlank() } ?: user.email)
        ValueRow(stringResource(R.string.account_email), user.email)
        user.pendingEmail?.let { ValueRow(stringResource(R.string.admin_pending_email), it) }
        ValueRow(
            stringResource(R.string.admin_verified),
            stringResource(if (user.emailVerified) R.string.admin_yes else R.string.admin_no),
        )
        ValueRow(stringResource(R.string.account_mfa_title), onOff(user.mfaEnabled))
        ValueRow(stringResource(R.string.admin_created), formatDate(user.createdAt))
        ValueRow(stringResource(R.string.admin_last_seen), formatDateTime(user.lastSeenAt))
        ValueRow(stringResource(R.string.admin_last_login), formatDateTime(user.lastLoginAt))
        ValueRow(stringResource(R.string.admin_last_entry), formatDateTime(user.lastEntryAt))
        ValueRow(stringResource(R.string.account_group_vehicles), count(user.vehicleCount))
        ValueRow(stringResource(R.string.admin_fillups), count(user.fillupCount))
        ValueRow(stringResource(R.string.admin_trips), count(user.tripCount))
        ValueRow(stringResource(R.string.admin_expenses), count(user.expenseCount))
        ValueRow(stringResource(R.string.admin_recent, user.entriesRecentDays), count(user.entriesRecent))
    }
}

@Composable
private fun History(changes: List<PlanChange>) {
    CardContainer {
        SectionHeader(stringResource(R.string.admin_history))
        if (changes.isEmpty()) SecondaryText(stringResource(R.string.admin_history_empty))
        changes.forEach { change ->
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(
                    stringResource(R.string.admin_history_change, planName(change.oldPlan ?: "free"), planName(change.newPlan ?: "free")),
                    style = MaterialTheme.typography.bodyLarge,
                )
                SecondaryText(
                    listOfNotNull(
                        formatDateTime(change.createdAt),
                        change.newPlanUntil?.let { stringResource(R.string.admin_history_until, formatDate(it)) },
                        change.note?.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                )
            }
        }
    }
}
