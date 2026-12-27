package org.fuelstat.android.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FilterChipRow
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.VehicleOption
import org.fuelstat.android.design.VehicleSwitcher
import org.fuelstat.android.ui.ApiPhoto
import org.fuelstat.android.ui.main.openArea
import org.fuelstat.android.ui.nav.EntriesRoute
import org.fuelstat.android.ui.nav.EntryDetailRoute
import org.fuelstat.android.ui.nav.ReportRoute
import org.fuelstat.android.ui.nav.VehicleFormRoute
import org.fuelstat.android.ui.nav.VehiclesRoute

/** What the sections can trigger; defaults keep tests and previews short. */
class StatsActions(
    val onPart: (StatsPart) -> Unit = {},
    val onYear: (Int?) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onManageVehicles: () -> Unit = {},
    val onReport: () -> Unit = {},
    val onCompleteData: () -> Unit = {},
    val onCategory: (query: String) -> Unit = {},
    val onExpense: (entryId: String) -> Unit = {},
    val onEditBudget: () -> Unit = {},
)

@Composable
fun StatsScreen(container: AppContainer, nav: NavController) {
    val viewModel = viewModel { StatsViewModel(container, createSavedStateHandle()) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = remember(viewModel, nav) {
        fun withVehicle(block: (String) -> Unit) {
            viewModel.state.value.vehicle?.id?.let(block)
        }
        StatsActions(
            onPart = viewModel::selectPart,
            onYear = viewModel::selectYear,
            onRetry = viewModel::retry,
            onRefresh = viewModel::refresh,
            onManageVehicles = { nav.navigate(VehiclesRoute) },
            onReport = { withVehicle { nav.navigate(ReportRoute(it, totalCostOnly = true)) } },
            onCompleteData = { withVehicle { nav.navigate(VehicleFormRoute(it)) } },
            onCategory = { query -> nav.openArea(EntriesRoute(query = query), restore = false) },
            onExpense = { entry -> withVehicle { nav.navigate(EntryDetailRoute(it, "entry", entry)) } },
            onEditBudget = viewModel::openBudgetForm,
        )
    }
    StatsContent(state, actions, topBar = { StatsTopBar(container, nav) })

    val budget = state.data.budget.data
    val form = state.budgetForm
    if (budget != null && form != null) {
        BudgetForm(budget, form, viewModel::saveBudget, viewModel::closeBudgetForm)
    }
}

/** Top bar with the vehicle switcher; to be replaced by the shared bar of the start area. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatsTopBar(container: AppContainer, nav: NavController) {
    val vehicles by container.vehicles.active.collectAsStateWithLifecycle()
    val selected by container.vehicles.selected.collectAsStateWithLifecycle()
    TopAppBar(
        title = {
            if (vehicles.isNullOrEmpty()) {
                Text(stringResource(R.string.nav_stats), Modifier.semantics { heading() })
            } else {
                VehicleSwitcher(
                    vehicles = vehicles.orEmpty().map { vehicle ->
                        val photo = vehicle.imageUrl?.let { container.sessions.api().resolveUrl(it) }
                        VehicleOption(
                            id = vehicle.id,
                            name = vehicle.name,
                            supporting = vehicle.licensePlate?.takeIf { it.isNotBlank() } ?: vehicle.subtitle,
                            fuelType = vehicle.fuelType.apiValue,
                            image = photo?.let { { ApiPhoto(it, Modifier.fillMaxSize()) } },
                        )
                    },
                    selectedId = selected?.id,
                    onSelect = container.vehicles::select,
                    onManage = { nav.navigate(VehiclesRoute) },
                )
            }
        },
    )
}

@Composable
internal fun rememberTexts(): Texts {
    val resources = LocalResources.current
    return remember(resources) { Texts { id, args -> resources.getString(id, *args) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsContent(state: StatsState, actions: StatsActions, topBar: @Composable () -> Unit = {}) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(Modifier.nestedScroll(scrollBehavior.nestedScrollConnection), topBar = topBar) { padding ->
        val vehicles = state.vehicles
        when {
            vehicles.data == null && vehicles.error != null ->
                ErrorState(vehicles.error.resolve(), actions.onRetry, Modifier.padding(padding))

            vehicles.data == null -> SkeletonList(Modifier.padding(padding).padding(Spacing.screen), rowHeight = 120.dp)

            state.vehicle == null -> EmptyState(
                R.drawable.ic_directions_car,
                stringResource(R.string.stats_no_vehicle_title),
                Modifier.padding(padding),
                stringResource(R.string.stats_no_vehicle_text),
                stringResource(R.string.stats_no_vehicle_action),
                actions.onManageVehicles,
            )

            else -> PullToRefreshBox(state.refreshing, actions.onRefresh, Modifier.fillMaxSize().padding(padding)) {
                // A new vehicle, part or year starts at the top again.
                key(state.vehicle.id, state.part) {
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) {
                        Column(
                            Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(Spacing.screen),
                            verticalArrangement = Arrangement.spacedBy(Spacing.m),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                PartChoice(state.part, actions.onPart)
                                YearChoice(state, actions.onYear)
                            }
                            when (state.part) {
                                StatsPart.CONSUMPTION -> ConsumptionPart(state, actions)
                                StatsPart.COSTS -> CostsPart(state, actions)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PartChoice(part: StatsPart, onPart: (StatsPart) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        StatsPart.entries.forEachIndexed { index, item ->
            SegmentedButton(
                selected = item == part,
                onClick = { onPart(item) },
                shape = SegmentedButtonDefaults.itemShape(index, StatsPart.entries.size),
            ) {
                Text(
                    stringResource(
                        if (item == StatsPart.CONSUMPTION) R.string.stats_part_consumption else R.string.stats_part_costs,
                    ),
                )
            }
        }
    }
}

@Composable
private fun YearChoice(state: StatsState, onYear: (Int?) -> Unit) {
    val years = availableYears(state.data.costs.data, state.data.consumption.data)
    // A restored year stays selectable even before the list has been loaded.
    val options = listOf<Int?>(null) + (years + listOfNotNull(state.year)).distinct().sortedDescending()
    if (options.size == 1) return
    FilterChipRow(options, state.year, onYear, { it?.toString() ?: stringResource(R.string.stats_all_years) })
}
