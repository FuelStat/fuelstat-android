package org.fuelstat.android.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FilterChipRow
import org.fuelstat.android.design.FormMaxWidth
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.StatTileData
import org.fuelstat.android.design.StatTileGrid
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.account.LoadViewModel
import org.fuelstat.android.ui.account.Refreshable
import org.fuelstat.android.ui.account.planName
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.nav.AdminFeedbackRoute
import org.fuelstat.android.ui.nav.AdminUserRoute
import org.fuelstat.core.api.AdminUser
import org.fuelstat.core.api.ApiMetrics
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.RegistrationStatus
import org.fuelstat.core.api.apiMetrics
import org.fuelstat.core.api.registrationStatus
import org.fuelstat.core.api.users
import org.fuelstat.core.formatDateTime
import org.fuelstat.core.formatNumber

/** Overview for operators. Registrations and metrics are extras: without them the list of users still works. */
internal data class AdminUi(
    /** Accounts matching the period filter. */
    val users: List<AdminUser>,
    val total: Int,
    val activeWeek: Int,
    val registrations: RegistrationStatus? = null,
    val metrics: ApiMetrics? = null,
)

/** Loads all pages, because the API cannot search. */
internal suspend fun FuelstatApi.allUsers(activeDays: Int? = null): List<AdminUser> {
    val all = mutableListOf<AdminUser>()
    var page = 1
    do {
        val answer = users(page++, perPage = 100, activeDays = activeDays)
        all += answer.data
    } while (answer.pagination.hasMore && answer.data.isNotEmpty())
    return all.distinctBy { it.id }
}

/** Search in address and user name; every word must occur. */
internal fun List<AdminUser>.matching(query: String): List<AdminUser> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return this
    return filter { user -> "${user.email} ${user.username.orEmpty()}".lowercase().let { text -> words.all { it in text } } }
}

private fun <T> ApiResult<T>.valueOrNull(): T? = (this as? ApiResult.Ok)?.value

internal class AdminViewModel(private val container: AppContainer) : LoadViewModel<AdminUi>() {
    private val days = MutableStateFlow<Int?>(null)
    val activeDays: StateFlow<Int?> = days.asStateFlow()

    init {
        load()
    }

    override suspend fun fetch(): AdminUi = coroutineScope {
        val api = container.sessions.api()
        val filter = days.value
        val users = async { api.allUsers(filter) }
        val total = async { api.users(perPage = 1).pagination.total }
        val week = async { api.users(perPage = 1, activeDays = 7).pagination.total }
        val registrations = async { apiResult { api.registrationStatus() }.valueOrNull() }
        val metrics = async { apiResult { api.apiMetrics() }.valueOrNull() }
        AdminUi(users.await(), total.await(), week.await(), registrations.await(), metrics.await())
    }

    fun filter(activeDays: Int?) {
        days.value = activeDays
        load()
    }
}

private val PERIODS = listOf(null, 1, 7, 30, 90)

@Composable
internal fun AdminScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { AdminViewModel(container) }
    val state by viewModel.data.collectAsStateWithLifecycle()
    val days by viewModel.activeDays.collectAsStateWithLifecycle()
    AdminContent(
        state, days,
        onBack = { nav.popBackStack() },
        onRefresh = viewModel::load,
        onFilter = viewModel::filter,
        onUser = { nav.navigate(AdminUserRoute(it)) },
        onFeedback = { nav.navigate(AdminFeedbackRoute) },
    )
}

@Composable
internal fun AdminContent(
    state: LoadState<AdminUi>,
    activeDays: Int?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onFilter: (Int?) -> Unit,
    onUser: (String) -> Unit,
    onFeedback: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    DetailScaffold(stringResource(R.string.admin_title), onBack) { padding ->
        Refreshable(state.loading && state.data != null, onRefresh, padding) {
            LazyColumn(
                Modifier.widthIn(max = FormMaxWidth).fillMaxSize(),
                contentPadding = PaddingValues(Spacing.screen),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val ui = state.data
                if (ui == null) {
                    item {
                        if (state.error == null) SkeletonList() else ErrorState(state.error.resolve(), onRefresh, Modifier.fillMaxWidth())
                    }
                    return@LazyColumn
                }
                state.error?.let { item { MessageBanner(MessageType.ERROR, it.resolve()) } }
                item { Overview(ui, onFeedback) }
                item { SectionHeader(stringResource(R.string.admin_users)) }
                item {
                    LabeledTextField(stringResource(R.string.admin_search), query, { query = it })
                }
                item { FilterChipRow(PERIODS, activeDays, onFilter, { periodLabel(it) }) }
                val shown = ui.users.matching(query)
                item { SecondaryText(stringResource(R.string.admin_shown, shown.size, ui.total), Modifier.fillMaxWidth()) }
                if (shown.isEmpty()) item { SecondaryText(stringResource(R.string.admin_none), Modifier.fillMaxWidth()) }
                items(shown, key = { it.id }) { user -> UserCard(user) { onUser(user.id) } }
            }
        }
    }
}

@Composable
private fun periodLabel(days: Int?): String =
    if (days == null) stringResource(R.string.admin_all) else pluralStringResource(R.plurals.admin_active_days, days, days)

@Composable
private fun UserCard(user: AdminUser, onClick: () -> Unit) {
    val entries = user.fillupCount + user.tripCount + user.expenseCount
    SettingsGroup {
        NavigationRow(
            user.email,
            onClick,
            supporting = listOfNotNull(
                user.username?.takeIf { it.isNotBlank() },
                planName(user.plan ?: "free"),
                if (user.betaTester) stringResource(R.string.admin_beta) else null,
                pluralStringResource(R.plurals.admin_vehicles, user.vehicleCount, user.vehicleCount),
                pluralStringResource(R.plurals.admin_entries, entries, count(entries)),
                if (user.emailVerified) null else stringResource(R.string.admin_unverified),
            ).joinToString(" · "),
        )
    }
}

@Composable
private fun Overview(ui: AdminUi, onFeedback: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        val today = ui.metrics?.periods?.get("today")
        StatTileGrid(
            listOf(
                StatTileData(stringResource(R.string.admin_users), count(ui.total)),
                StatTileData(stringResource(R.string.admin_active_week), count(ui.activeWeek)),
                StatTileData(stringResource(R.string.admin_requests_today), today?.let { count(it.requests) }),
                StatTileData(stringResource(R.string.admin_errors_today), today?.let { count(it.serverErrors) }),
            ),
        )
        ui.registrations?.let { Registrations(it) }
        SettingsGroup {
            NavigationRow(stringResource(R.string.admin_feedback_title), onFeedback, icon = R.drawable.ic_inbox)
        }
        ui.metrics?.let { MetricsCard(it) } ?: SecondaryText(stringResource(R.string.admin_metrics_missing))
    }
}

@Composable
private fun Registrations(status: RegistrationStatus) {
    if (status.blockedLast24h > 0) {
        MessageBanner(
            MessageType.WARNING,
            stringResource(R.string.admin_mails_blocked, status.blockedLast24h, formatDateTime(status.lastBlockedAt)),
        )
    }
    CardContainer {
        SectionHeader(stringResource(R.string.admin_registrations))
        ValueRow(stringResource(R.string.admin_registrations_open), count(status.pendingRegistrations))
        ValueRow(stringResource(R.string.admin_registrations_unverified), count(status.unverifiedAccounts))
        ValueRow(
            stringResource(R.string.admin_registrations_mails),
            status.mailsPerHourLimit?.let { stringResource(R.string.admin_of, count(status.mailsLastHour), count(it)) }
                ?: count(status.mailsLastHour),
        )
    }
}

internal fun count(value: Number): String = formatNumber(value.toDouble(), 0, 0)
