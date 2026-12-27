package org.fuelstat.android.ui.trips

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.fuelstat.android.R
import org.fuelstat.android.design.BarChart
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ChartSeries
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.EntryRow
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FilterChipRow
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SkeletonBlock
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.StatTileData
import org.fuelstat.android.design.StatTileGrid
import org.fuelstat.android.ui.transfer.FileUse
import org.fuelstat.android.ui.transfer.FileUseEffect
import org.fuelstat.core.api.Trip
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.TripSummary
import org.fuelstat.core.api.TripSummaryMonth
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatEuroPerKm
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatMonth
import org.fuelstat.core.formatNumber

private val TripPurpose.label: Int
    get() = when (this) {
        TripPurpose.PRIVATE -> R.string.trips_purpose_private
        TripPurpose.BUSINESS -> R.string.trips_purpose_business
        TripPurpose.COMMUTE -> R.string.trips_purpose_commute
    }

private val TripPurpose.icon: Int
    get() = when (this) {
        TripPurpose.PRIVATE -> R.drawable.ic_person
        TripPurpose.BUSINESS -> R.drawable.ic_work
        TripPurpose.COMMUTE -> R.drawable.ic_commute
    }

private val TripPurpose.color: Color
    @Composable get() = when (this) {
        TripPurpose.PRIVATE -> FuelstatTheme.colors.tripPrivate
        TripPurpose.BUSINESS -> FuelstatTheme.colors.tripBusiness
        TripPurpose.COMMUTE -> FuelstatTheme.colors.tripCommute
    }

class TripsActions(
    val onBack: () -> Unit = {},
    val onReload: () -> Unit = {},
    val onYear: (Int?) -> Unit = {},
    val onPurpose: (TripPurpose?) -> Unit = {},
    val onMore: () -> Unit = {},
    val onAdd: () -> Unit = {},
    val onOpen: (String) -> Unit = {},
    val onExport: (FileUse) -> Unit = {},
    val onCloseMessage: () -> Unit = {},
)

@Composable
fun TripsScreen(viewModel: TripsViewModel, onBack: () -> Unit, onAdd: () -> Unit, onOpen: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FileUseEffect(state.ready, viewModel::fileHandled, viewModel::fileSaved)
    TripsContent(
        state,
        TripsActions(
            onBack, viewModel::reload, viewModel::setYear, viewModel::setPurpose, viewModel::loadMore,
            onAdd, onOpen, viewModel::export, viewModel::closeMessage,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsContent(state: TripsState, actions: TripsActions) {
    val data = state.load.data
    DetailScaffold(
        title = stringResource(R.string.trips_title),
        onBack = actions.onBack,
        actions = { if (data != null && data.trips.isNotEmpty()) ExportMenu(state.exporting, actions.onExport) },
        floatingActionButton = {
            if (data?.canAdd == true) {
                FloatingActionButton(onClick = actions.onAdd) {
                    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.trips_add))
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.load.loading && data != null,
            onRefresh = actions.onReload,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            val error = state.load.error
            when {
                data != null -> TripsList(data, state, actions)
                error != null -> ErrorState(error.resolve(), actions.onReload)
                else -> SkeletonList(Modifier.padding(Spacing.screen))
            }
        }
    }
}

@Composable
private fun ExportMenu(busy: Boolean, onExport: (FileUse) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = !busy) {
            Icon(painterResource(R.drawable.ic_share), stringResource(R.string.trips_export))
        }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.trips_export_share)) },
                onClick = { open = false; onExport(FileUse.SHARE) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_share), null) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.trips_export_save)) },
                onClick = { open = false; onExport(FileUse.SAVE) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_download), null) },
            )
        }
    }
}

@Composable
private fun TripsList(data: TripsData, state: TripsState, actions: TripsActions) {
    val nothingAtAll = data.trips.isEmpty() && data.years.isEmpty() && state.year == null && state.purpose == null
    LazyColumn(
        Modifier.fillMaxSize(),
        // Room for the button above the last row
        contentPadding = PaddingValues(Spacing.screen, Spacing.screen, Spacing.screen, 96.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        state.message?.let { message ->
            item(key = "message") {
                MessageBanner(
                    if (state.messageIsError) MessageType.ERROR else MessageType.SUCCESS,
                    message.resolve(), onClose = actions.onCloseMessage,
                )
            }
        }
        state.load.error?.let { error ->
            item(key = "error") {
                MessageBanner(
                    MessageType.ERROR, error.resolve(),
                    actionLabel = stringResource(R.string.retry), onAction = actions.onReload,
                )
            }
        }
        if (nothingAtAll) {
            item(key = "empty") {
                EmptyState(
                    R.drawable.ic_route, stringResource(R.string.trips_empty_title),
                    Modifier.fillParentMaxHeight(0.7f), stringResource(R.string.trips_empty_text),
                )
            }
            return@LazyColumn
        }
        item(key = "years") {
            FilterChipRow(
                listOf(null) + data.years, state.year, actions.onYear,
                label = { it?.toString() ?: stringResource(R.string.trips_all_years) },
            )
        }
        item(key = "summary") { Summary(data.summary) }
        if (data.summary.months.size > 1) item(key = "chart") { MonthChart(data.summary.months) }
        item(key = "purposes") {
            FilterChipRow(
                listOf(null) + TripPurpose.entries, state.purpose, actions.onPurpose,
                label = { stringResource(it?.label ?: R.string.trips_all_purposes) },
                icon = { it?.icon },
            )
        }
        if (data.trips.isEmpty()) item(key = "none") { SecondaryText(stringResource(R.string.trips_empty_filter)) }
        items(data.byMonth.entries.toList(), key = { "month-${it.key}" }) { (month, trips) ->
            MonthCard(month, data.months[month]?.km, trips, actions.onOpen)
        }
        if (data.hasMore) {
            item(key = "more") {
                if (state.moreFailed) {
                    SecondaryButton(stringResource(R.string.trips_more_error), actions.onMore)
                } else {
                    // Also starts again when the page did not fill the screen
                    LaunchedEffect(data.page) { actions.onMore() }
                    SkeletonBlock()
                }
            }
        }
        item(key = "hint") { SecondaryText(stringResource(R.string.trips_hint)) }
    }
}

@Composable
private fun Summary(summary: TripSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        StatTileGrid(
            listOf(
                StatTileData(stringResource(R.string.trips_distance), summary.totalKm?.let { formatNumber(it, maxDigits = 0) }, "km"),
                StatTileData(stringResource(R.string.trips_count), summary.count.toString()),
                StatTileData(
                    stringResource(R.string.trips_business_share), summary.businessShare?.let { formatNumber(it, maxDigits = 1) }, "%",
                ),
            ),
        )
        CardContainer {
            Text(
                stringResource(R.string.trips_by_purpose),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            TripPurpose.entries.forEachIndexed { index, purpose ->
                val sum = summary.byPurpose[purpose.apiValue]
                val count = sum?.count ?: 0
                if (index > 0) RowDivider()
                EntryRow(
                    icon = purpose.icon,
                    color = purpose.color,
                    title = stringResource(purpose.label),
                    subtitle = pluralStringResource(R.plurals.trips_number, count, count),
                    amount = formatKm(sum?.km ?: 0.0, 1),
                    amountSupporting = sum?.estimatedCost?.let { stringResource(R.string.trips_estimated_cost, formatEuro(it)) },
                )
            }
            if (summary.costPerKm != null) {
                SecondaryText(stringResource(R.string.trips_cost_hint, formatEuroPerKm(summary.costPerKm)))
            }
        }
    }
}

@Composable
private fun MonthChart(months: List<TripSummaryMonth>) {
    CardContainer {
        Text(
            stringResource(R.string.trips_km_per_month),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        BarChart(
            // "2026-03" as "03/26": twelve months fit side by side
            labels = months.map { it.month.drop(5) + "/" + it.month.take(4).takeLast(2) },
            series = listOf(
                ChartSeries(stringResource(TripPurpose.PRIVATE.label), TripPurpose.PRIVATE.color, months.map { it.private }),
                ChartSeries(stringResource(TripPurpose.BUSINESS.label), TripPurpose.BUSINESS.color, months.map { it.business }),
                ChartSeries(stringResource(TripPurpose.COMMUTE.label), TripPurpose.COMMUTE.color, months.map { it.commute }),
            ),
            summary = stringResource(R.string.trips_km_per_month),
            format = { formatKm(it, 1) },
        )
    }
}

@Composable
private fun MonthCard(month: String, km: Double?, trips: List<Trip>, onOpen: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        SectionHeader(formatMonth(month))
        if (km != null) SecondaryText(formatKm(km, 1))
        CardContainer {
            trips.forEachIndexed { index, trip ->
                if (index > 0) RowDivider()
                TripRow(trip) { onOpen(trip.id) }
            }
        }
    }
}

@Composable
private fun TripRow(trip: Trip, onClick: () -> Unit) {
    val places = listOfNotNull(trip.startPlace, trip.endPlace).filter { it.isNotBlank() }
    val purpose = stringResource(trip.purpose.label)
    EntryRow(
        icon = trip.purpose.icon,
        color = trip.purpose.color,
        title = when (places.size) {
            2 -> stringResource(R.string.trips_route, places[0], places[1])
            1 -> places[0]
            else -> purpose
        },
        modifier = Modifier.fillMaxWidth(),
        subtitle = listOfNotNull(formatDate(trip.startedAt), purpose.takeIf { places.isNotEmpty() }, trip.note?.takeIf { it.isNotBlank() })
            .joinToString(" · "),
        amount = formatKm(trip.distanceKm, 1),
        onClick = onClick,
    )
}
