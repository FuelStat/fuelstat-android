package org.fuelstat.android.ui.start

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ContentMaxWidth
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.SkeletonBlock
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.StatTile
import org.fuelstat.android.design.StatTileData
import org.fuelstat.android.design.StatTileGrid
import org.fuelstat.android.design.StatusBadge
import org.fuelstat.android.design.TintedIcon
import org.fuelstat.android.design.VehicleHero
import org.fuelstat.android.design.VehicleThumbnail
import org.fuelstat.android.design.categoryIcon
import org.fuelstat.android.design.parseColor
import org.fuelstat.android.design.tabular
import org.fuelstat.android.ui.ApiPhoto
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.VehicleTopBar
import org.fuelstat.android.ui.auth.EmailConfirmationBanner
import org.fuelstat.android.ui.capture.CaptureFab
import org.fuelstat.android.ui.energyColor
import org.fuelstat.android.ui.entries.EntryLookups
import org.fuelstat.android.ui.entries.TimelineRow
import org.fuelstat.android.ui.entries.join
import org.fuelstat.android.ui.entries.unbroken
import org.fuelstat.android.ui.label
import org.fuelstat.android.ui.main.openArea
import org.fuelstat.android.ui.nav.EntriesRoute
import org.fuelstat.android.ui.nav.EntryDetailRoute
import org.fuelstat.android.ui.nav.InvitationsRoute
import org.fuelstat.android.ui.nav.OnboardingRoute
import org.fuelstat.android.ui.nav.ServiceRoute
import org.fuelstat.android.ui.nav.StatsRoute
import org.fuelstat.android.ui.nav.TripsRoute
import org.fuelstat.android.ui.nav.VehicleDataRoute
import org.fuelstat.android.ui.nav.VehiclesRoute
import org.fuelstat.android.ui.photoUrl
import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.VehicleStats
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatNumber
import org.fuelstat.core.unitLabel
import kotlin.math.roundToInt

/** Where the parts of Start lead to. */
class StartActions(
    val onSelect: (String) -> Unit = {},
    val onAllVehicles: () -> Unit = {},
    val onStats: () -> Unit = {},
    val onService: (String) -> Unit = {},
    val onTrips: (String) -> Unit = {},
    val onVehicleData: (String) -> Unit = {},
    val onEntries: () -> Unit = {},
    val onMissingOdometer: () -> Unit = {},
    val onEntry: (String, TimelineItem) -> Unit = { _, _ -> },
    val onInvitations: () -> Unit = {},
    val onOnboarding: () -> Unit = {},
    val onManageVehicles: () -> Unit = {},
    val onRetryVehicles: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartScreen(container: AppContainer, nav: NavController, viewModel: StartViewModel) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val actions = StartActions(
        onSelect = viewModel::select,
        onAllVehicles = viewModel::showAllVehicles,
        onStats = { nav.openArea(StatsRoute) },
        onService = { nav.navigate(ServiceRoute(it)) },
        onTrips = { nav.navigate(TripsRoute(it)) },
        onVehicleData = { nav.navigate(VehicleDataRoute(it)) },
        onEntries = { nav.openArea(EntriesRoute(), restore = false) },
        onMissingOdometer = { nav.openArea(EntriesRoute(missingOdometer = true), restore = false) },
        onEntry = { vehicleId, item -> nav.navigate(EntryDetailRoute(vehicleId, item.type, item.id)) },
        onInvitations = { nav.navigate(InvitationsRoute) },
        onOnboarding = { nav.navigate(OnboardingRoute) },
        onManageVehicles = { nav.navigate(VehiclesRoute) },
        onRetryVehicles = viewModel::retryVehicles,
        onRetry = viewModel::retrySections,
    )
    LaunchedEffect(state.active, state.user) { if (viewModel.consumeOnboarding()) nav.navigate(OnboardingRoute) }
    BackHandler(enabled = state.hasFleet && state.hasChoice, onBack = viewModel::showAllVehicles)

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            VehicleTopBar(
                container,
                nav,
                stringResource(if (state.showFleetList) R.string.start_fleet_title else R.string.nav_start),
                showProfile = true,
                showSwitcher = !state.showFleetList,
                scrollBehavior = scroll,
            )
        },
        // In the list of all vehicles no vehicle is chosen yet, so there is nothing the entry could belong to.
        floatingActionButton = { if (!state.showFleetList) CaptureFab(container, nav) },
    ) { padding ->
        PullToRefreshBox(state.refreshing, viewModel::refresh, Modifier.fillMaxSize().padding(padding)) {
            val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
            StartContent(state, actions, twoColumns = width >= 840.dp, photoUrl = container::photoUrl) {
                EmailConfirmationBanner(container)
            }
        }
    }
}

/** Everything below the top bar; stateless. */
@Composable
fun StartContent(
    state: StartUiState,
    actions: StartActions,
    twoColumns: Boolean,
    photoUrl: (String?) -> String?,
    accountHint: @Composable () -> Unit = {},
) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = ContentMaxWidth)
                .fillMaxWidth()
                .padding(start = Spacing.m, end = Spacing.m, top = Spacing.xs, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            accountHint()
            val invitations = state.user?.pendingInvitations ?: 0
            if (invitations > 0) {
                MessageBanner(
                    MessageType.INFO,
                    pluralStringResource(R.plurals.start_invitations, invitations, invitations),
                    actionLabel = stringResource(R.string.start_invitations_action),
                    onAction = actions.onInvitations,
                )
            }
            val vehicle = state.selected
            when {
                state.active == null ->
                    if (state.vehiclesError != null) {
                        ErrorState(state.vehiclesError.resolve(), actions.onRetryVehicles)
                    } else {
                        SkeletonList(rows = 5, rowHeight = 96.dp)
                    }
                state.active.isEmpty() -> NoVehicle(state.hasArchived, actions)
                state.showFleetList -> FleetList(state, actions, twoColumns, photoUrl)
                vehicle != null -> Overview(state, vehicle, actions, twoColumns, photoUrl)
            }
        }
    }
}

@Composable
private fun NoVehicle(hasArchived: Boolean, actions: StartActions) = if (hasArchived) {
    EmptyState(
        R.drawable.ic_archive,
        stringResource(R.string.start_archived_title),
        text = stringResource(R.string.start_archived_text),
        actionLabel = stringResource(R.string.start_archived_action),
        onAction = actions.onManageVehicles,
    )
} else {
    EmptyState(
        R.drawable.ic_directions_car,
        stringResource(R.string.start_empty_title),
        text = stringResource(R.string.start_empty_text),
        actionLabel = stringResource(R.string.start_empty_action),
        onAction = actions.onOnboarding,
    )
}

// ---------- Overview of one vehicle ----------

@Composable
private fun ColumnScope.Overview(
    state: StartUiState,
    vehicle: Vehicle,
    actions: StartActions,
    twoColumns: Boolean,
    photoUrl: (String?) -> String?,
) {
    val summary = state.summary(vehicle.id)
    if (state.hasFleet) {
        TextButton(actions.onAllVehicles) {
            Icon(painterResource(R.drawable.ic_arrow_back), null, Modifier.padding(end = Spacing.xs))
            Text(stringResource(R.string.start_all_vehicles))
        }
    }
    val head: @Composable ColumnScope.() -> Unit = {
        Hero(vehicle, summary.stats.data, photoUrl)
        Section(summary.stats.error ?: summary.costs.error, actions.onRetry) {
            Figures(summary.stats, summary.costs, actions.onStats)
        }
        MissingOdometer(vehicle, summary.stats.data?.missingOdometer ?: 0, actions.onMissingOdometer)
        DueDates(vehicle, summary.reminders, state.lookups, actions)
    }
    val rest: @Composable ColumnScope.() -> Unit = {
        RecentEntries(vehicle, summary.recent, state, actions)
        SettingsGroup(title = stringResource(R.string.start_more)) {
            NavigationRow(
                stringResource(R.string.start_more_service),
                { actions.onService(vehicle.id) },
                icon = R.drawable.ic_build,
            )
            NavigationRow(
                stringResource(R.string.start_more_trips),
                { actions.onTrips(vehicle.id) },
                icon = R.drawable.ic_route,
            )
            NavigationRow(
                stringResource(R.string.start_more_data),
                { actions.onVehicleData(vehicle.id) },
                icon = R.drawable.ic_directions_car,
            )
        }
    }
    if (twoColumns) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(Spacing.m), content = head)
            Column(Modifier.weight(1f), Arrangement.spacedBy(Spacing.m), content = rest)
        }
    } else {
        head()
        rest()
    }
}

@Composable
private fun ColumnScope.Hero(vehicle: Vehicle, stats: VehicleStats?, photoUrl: (String?) -> String?) {
    val photo = photoUrl(vehicle.imageUrl)
    VehicleHero(
        name = vehicle.name,
        energyColor = vehicle.fuelType.energyColor,
        plate = vehicle.licensePlate?.takeIf { it.isNotBlank() },
        odometer = vehicle.currentKm(stats),
        energyLabel = stringResource(vehicle.fuelType.label),
        image = photo?.let { { ApiPhoto(it, Modifier.fillMaxSize()) } },
    )
    if (vehicle.role != VehicleRole.OWNER && !vehicle.ownerName.isNullOrBlank()) {
        SecondaryText(stringResource(R.string.start_shared_by, vehicle.ownerName.orEmpty()))
    }
}

/** Latest real reading from the statistics; until they are loaded the value of the vehicle. */
private fun Vehicle.currentKm(stats: VehicleStats?): String? =
    (stats?.currentOdo?.toDouble() ?: mileageKm ?: odometerKm)?.let { formatKm(it) }

/** Shows [content] and, when loading failed, the reason with a retry below it. */
@Composable
private fun Section(error: UiText?, onRetry: () -> Unit, content: @Composable () -> Unit) {
    content()
    if (error != null) {
        MessageBanner(
            MessageType.ERROR, error.resolve(),
            actionLabel = stringResource(R.string.retry), onAction = onRetry,
        )
    }
}

@Composable
private fun Figures(stats: LoadState<VehicleStats>, costs: LoadState<VehicleCosts>, onOpen: () -> Unit) {
    if ((stats.loading && stats.data == null) || (costs.loading && costs.data == null)) {
        SkeletonBlock(height = 84.dp)
        return
    }
    val tiles = figureTiles(stats.data, costs.data, LocalResources.current).map { it.copy(onClick = onOpen) }
    // Three in one row (shared design 7.8), unless large type or long amounts need more width.
    if (LocalDensity.current.fontScale > 1.2f || tiles.any { (it.value?.length ?: 0) > 7 }) {
        StatTileGrid(tiles)
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(Spacing.xs)) {
            tiles.forEach { StatTile(it, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** Key figure suggested by the API, costs per kilometre and costs of this month. */
internal fun figureTiles(stats: VehicleStats?, costs: VehicleCosts?, resources: Resources): List<StatTileData> {
    val primary = stats?.primary
    val first = if (primary?.metric == "costPer100km") {
        val value = primary.value?.let { formatNumber(it, 2, 2) }
        StatTileData(
            resources.getString(R.string.start_energy_cost),
            value,
            resources.getString(R.string.start_energy_cost_unit),
            description = value?.let { resources.getString(R.string.start_energy_cost_spoken, it) },
        )
    } else {
        val value = primary?.value?.let { formatNumber(it, 1, 1) }
        val spoken = when (primary?.unit) {
            "l" -> R.string.start_consumption_spoken_l
            "kwh" -> R.string.start_consumption_spoken_kwh
            "kg" -> R.string.start_consumption_spoken_kg
            else -> null
        }
        StatTileData(
            resources.getString(R.string.start_consumption),
            value,
            primary?.unit?.let { resources.getString(R.string.start_consumption_unit, unitLabel(it)) },
            description = if (value != null && spoken != null) resources.getString(spoken, value) else null,
        )
    }
    val perKm = costs?.costPerKm?.total?.let { formatNumber(it, 2, 2) }
    val month = costs?.currentMonth?.total?.let { formatNumber(it, 2, 2) }
    return listOf(
        first,
        StatTileData(
            resources.getString(R.string.start_cost_per_km),
            perKm,
            resources.getString(R.string.start_cost_per_km_unit),
            description = perKm?.let { resources.getString(R.string.start_cost_per_km_spoken, it) },
        ),
        StatTileData(
            resources.getString(R.string.start_this_month),
            month,
            "€",
            description = month?.let { resources.getString(R.string.start_this_month_spoken, it) },
        ),
    )
}

@Composable
private fun MissingOdometer(vehicle: Vehicle, count: Int, onOpen: () -> Unit) {
    if (count <= 0 || !vehicle.canAddEntries) return
    val text = when (vehicle.fuelType) {
        FuelType.ELECTRIC -> R.plurals.start_missing_charge
        FuelType.PHEV -> R.plurals.start_missing_mixed
        else -> R.plurals.start_missing_fuel
    }
    MessageBanner(
        MessageType.WARNING,
        pluralStringResource(text, count, count),
        actionLabel = stringResource(R.string.start_missing_action),
        onAction = onOpen,
    )
}

// ---------- Due dates ----------

/** Distance to a due date in words. The status comes from the API and wins where kilometres decided it. */
internal fun dueText(reminder: Reminder, resources: Resources): String {
    val days = reminder.days
    val byKm = reminder.dueKm != null && days != null &&
        (reminder.status == DueStatus.OVERDUE && days >= 0 || reminder.status == DueStatus.SOON && days > 60)
    if (days == null || byKm) {
        return resources.getString(
            when (reminder.status) {
                DueStatus.OVERDUE -> R.string.start_due_overdue
                DueStatus.SOON -> R.string.start_due_soon
                DueStatus.OK -> R.string.start_due_ok
                DueStatus.UNKNOWN -> R.string.start_due_unknown
            },
        )
    }
    val text = when {
        days < 0 -> resources.getQuantityString(R.plurals.start_due_overdue_days, -days, -days)
        days == 0 -> resources.getString(R.string.start_due_today)
        days == 1 -> resources.getString(R.string.start_due_tomorrow)
        days <= 60 -> resources.getString(R.string.start_due_in_days, days)
        else -> resources.getString(R.string.start_due_in_months, (days / 30.0).roundToInt())
    }
    return if (reminder.isEstimate) resources.getString(R.string.start_due_estimated, text) else text
}

private val Reminder.isEstimate: Boolean get() = group == "estimate"

@Composable
private fun ColumnScope.DueDates(
    vehicle: Vehicle,
    reminders: LoadState<List<Reminder>>,
    lookups: EntryLookups,
    actions: StartActions,
) {
    val resources = LocalResources.current
    SectionHeader(
        stringResource(R.string.start_due),
        actionLabel = stringResource(R.string.start_show_all),
        onAction = { actions.onService(vehicle.id) },
    )
    Section(reminders.error, actions.onRetry) {
        val due = reminders.data?.let { nextDue(it) }
        when {
            due == null -> if (reminders.loading) SkeletonList(rows = 3)
            due.isEmpty() -> CardContainer { SecondaryText(stringResource(R.string.start_due_empty)) }
            else -> CardContainer(onClick = { actions.onService(vehicle.id) }) {
                due.forEachIndexed { index, reminder ->
                    if (index > 0) RowDivider()
                    DueRow(reminder, lookups, resources)
                }
            }
        }
    }
}

@Composable
private fun DueRow(reminder: Reminder, lookups: EntryLookups, resources: Resources) {
    val category = lookups.categories.category(reminder.category)
    val date = reminder.dueDate?.let {
        if (reminder.isEstimate) resources.getString(R.string.start_due_estimated, formatDate(it)) else formatDate(it)
    }
    val km = reminder.dueKm?.let { resources.getString(R.string.start_due_at_km, formatKm(it).unbroken()) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        TintedIcon(
            categoryIcon(reminder.icon ?: category?.icon ?: "fa-calendar-check"),
            parseColor(category?.color) ?: MaterialTheme.colorScheme.primary,
        )
        Column(Modifier.weight(1f), Arrangement.spacedBy(Spacing.xxs)) {
            Text(reminder.title, style = MaterialTheme.typography.titleMedium)
            join(date, km).takeIf { it.isNotEmpty() }?.let { SecondaryText(it) }
            StatusBadge(reminder.status.apiValue, dueText(reminder, resources))
        }
    }
}

// ---------- Latest entries ----------

@Composable
private fun ColumnScope.RecentEntries(
    vehicle: Vehicle,
    recent: LoadState<List<TimelineItem>>,
    state: StartUiState,
    actions: StartActions,
) {
    SectionHeader(
        stringResource(R.string.start_recent),
        actionLabel = stringResource(R.string.start_show_all),
        onAction = actions.onEntries,
    )
    Section(recent.error, actions.onRetry) {
        val items = recent.data
        when {
            items == null -> if (recent.loading) SkeletonList(rows = 5)
            items.isEmpty() -> CardContainer { SecondaryText(stringResource(R.string.start_recent_empty)) }
            else -> CardContainer {
                items.forEachIndexed { index, item ->
                    if (index > 0) RowDivider()
                    TimelineRow(item, vehicle, state.lookups, state.user?.id, { actions.onEntry(vehicle.id, item) })
                }
            }
        }
    }
}

// ---------- All vehicles (fleet plan) ----------

@Composable
private fun FleetList(
    state: StartUiState,
    actions: StartActions,
    twoColumns: Boolean,
    photoUrl: (String?) -> String?,
) {
    state.active.orEmpty().chunked(if (twoColumns) 2 else 1).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Spacing.m)) {
            row.forEach { vehicle ->
                Box(Modifier.weight(1f)) {
                    FleetCard(vehicle, state.summary(vehicle.id), photoUrl(vehicle.imageUrl)) { actions.onSelect(vehicle.id) }
                }
            }
            if (twoColumns && row.size == 1) Box(Modifier.weight(1f))
        }
    }
}

@Composable
private fun FleetCard(vehicle: Vehicle, summary: VehicleSummary, photo: String?, onClick: () -> Unit) {
    val resources = LocalResources.current
    CardContainer(onClick = onClick) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VehicleThumbnail(
                vehicle.fuelType.energyColor,
                size = 72.dp,
                image = photo?.let { { ApiPhoto(it, Modifier.fillMaxSize()) } },
            )
            Column(Modifier.weight(1f), Arrangement.spacedBy(Spacing.xxs)) {
                Text(vehicle.name, style = MaterialTheme.typography.titleLarge)
                SecondaryText(join(vehicle.licensePlate, vehicle.currentKm(summary.stats.data)))
                val figures = figureTiles(summary.stats.data, summary.costs.data, resources).take(2).filter { it.value != null }
                if (figures.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        figures.forEach { figure ->
                            val text = "${figure.value} ${figure.unit.orEmpty()}"
                            Text(
                                text,
                                Modifier.clearAndSetSemantics { contentDescription = figure.description ?: text },
                                style = MaterialTheme.typography.titleMedium.tabular,
                            )
                        }
                    }
                }
                summary.reminders.data?.let { nextDue(it, 1).firstOrNull() }?.let {
                    StatusBadge(
                        it.status.apiValue,
                        stringResource(R.string.start_due_with_title, it.title, dueText(it, resources)),
                    )
                }
                (summary.stats.error ?: summary.costs.error ?: summary.reminders.error)?.let {
                    SecondaryText(it.resolve())
                }
            }
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
