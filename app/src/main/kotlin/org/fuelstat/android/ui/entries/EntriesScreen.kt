package org.fuelstat.android.ui.entries

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.ChoiceChip
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.tabular
import org.fuelstat.android.ui.VehicleTopBar
import org.fuelstat.android.ui.capture.CaptureFab
import org.fuelstat.android.ui.nav.EntryDetailRoute
import org.fuelstat.android.ui.nav.ExportRoute
import org.fuelstat.android.ui.nav.ImportRoute
import org.fuelstat.android.ui.nav.ReportRoute
import org.fuelstat.android.ui.nav.VehiclesRoute
import org.fuelstat.core.api.EntryKind
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatMonth
import org.fuelstat.core.formatNumber

private val ListMaxWidth = 840.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntriesScreen(container: AppContainer, nav: NavController, viewModel: EntriesViewModel) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            VehicleTopBar(container, nav, stringResource(R.string.nav_entries), scrollBehavior = scroll) {
                state.vehicle?.let { vehicle ->
                    TransferMenu(
                        onReport = { nav.navigate(ReportRoute(vehicle.id)) },
                        onExport = { nav.navigate(ExportRoute(vehicle.id)) },
                        onImport = if (vehicle.canAddEntries) ({ nav.navigate(ImportRoute(vehicle.id)) }) else null,
                    )
                }
            }
        },
        floatingActionButton = { CaptureFab(container, nav) },
    ) { padding ->
        PullToRefreshBox(state.refreshing, viewModel::refresh, Modifier.fillMaxSize().padding(padding)) {
            EntriesContent(
                state = state,
                onFilter = viewModel::setFilter,
                onOpen = { item ->
                    state.vehicle?.let { nav.navigate(EntryDetailRoute(it.id, item.type, item.id)) }
                },
                onLoadMore = viewModel::loadMore,
                onRetry = viewModel::retry,
                onManageVehicles = { nav.navigate(VehiclesRoute) },
            )
        }
    }
}

@Composable
private fun TransferMenu(onReport: () -> Unit, onExport: () -> Unit, onImport: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.entries_menu))
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            @Composable
            fun item(@StringRes label: Int, icon: Int, action: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(label)) },
                onClick = { open = false; action() },
                leadingIcon = { Icon(painterResource(icon), null) },
            )
            item(R.string.entries_menu_report, R.drawable.ic_description, onReport)
            item(R.string.entries_menu_export, R.drawable.ic_download, onExport)
            if (onImport != null) item(R.string.entries_menu_import, R.drawable.ic_upload, onImport)
        }
    }
}

/** List with search and filters; stateless. */
@Composable
fun EntriesContent(
    state: EntriesUiState,
    onFilter: (EntryFilter) -> Unit,
    onOpen: (TimelineItem) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onManageVehicles: () -> Unit,
) {
    if (state.noVehicle) {
        EmptyState(
            R.drawable.ic_directions_car,
            stringResource(R.string.entries_no_vehicle_title),
            text = stringResource(R.string.entries_no_vehicle_text),
            actionLabel = stringResource(R.string.entries_no_vehicle_action),
            onAction = onManageVehicles,
        )
        return
    }
    val list = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = list.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 8
        }
    }
    val pages = state.pages
    // After an error the next page waits for a tap, otherwise it would be requested again and again.
    LaunchedEffect(nearEnd, pages?.page, state.loading, state.moreError) {
        if (nearEnd && pages?.hasMore == true && !state.loading && state.moreError == null) onLoadMore()
    }
    LaunchedEffect(state.filter, state.vehicle?.id) { if (list.firstVisibleItemIndex > 0) list.scrollToItem(0) }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        // Room for the floating button, so that it never covers the last amount.
        contentPadding = PaddingValues(start = Spacing.m, end = Spacing.m, top = Spacing.xs, bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item("filter") {
            Column(Modifier.widthIn(max = ListMaxWidth), Arrangement.spacedBy(Spacing.xs)) {
                SearchField(if (state.filter.label == null) state.filter.query else "") {
                    onFilter(state.filter.copy(query = it, label = null))
                }
                FilterRow(state, onFilter)
                if (state.filter.isActive) Hits(state) { onFilter(EntryFilter()) }
                if (state.error != null && pages != null && !state.loading) {
                    MessageBanner(
                        MessageType.ERROR,
                        state.error.resolve(),
                        actionLabel = stringResource(R.string.retry),
                        onAction = onRetry,
                    )
                }
            }
        }
        when {
            state.loading -> item("loading") {
                SkeletonList(Modifier.widthIn(max = ListMaxWidth).padding(top = Spacing.m))
            }
            pages == null -> if (state.error != null) {
                item("error") { ErrorState(state.error.resolve(), onRetry, Modifier.fillParentMaxHeight(0.7f)) }
            }
            pages.items.isEmpty() -> item("empty") {
                if (state.filter.isActive) {
                    EmptyState(
                        R.drawable.ic_search,
                        stringResource(R.string.entries_empty_filter_title),
                        Modifier.fillParentMaxHeight(0.6f),
                        text = stringResource(R.string.entries_empty_filter_text),
                        actionLabel = stringResource(R.string.entries_reset),
                        onAction = { onFilter(EntryFilter()) },
                    )
                } else {
                    EmptyState(
                        R.drawable.ic_receipt_long,
                        stringResource(R.string.entries_empty_title),
                        Modifier.fillParentMaxHeight(0.6f),
                        text = stringResource(R.string.entries_empty_text),
                    )
                }
            }
            else -> {
                pages.byMonth.forEach { (month, items) -> month(month, items, state, onOpen) }
                if (state.loadingMore) {
                    item("more") {
                        val label = stringResource(R.string.loading)
                        Box(Modifier.fillMaxWidth().padding(Spacing.m), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.semantics { contentDescription = label })
                        }
                    }
                }
                if (state.moreError != null) {
                    item("moreError") {
                        MessageBanner(
                            MessageType.ERROR,
                            state.moreError.resolve(),
                            Modifier.widthIn(max = ListMaxWidth).padding(top = Spacing.m),
                            actionLabel = stringResource(R.string.retry),
                            onAction = onLoadMore,
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.month(
    month: String,
    items: List<TimelineItem>,
    state: EntriesUiState,
    onOpen: (TimelineItem) -> Unit,
) {
    stickyHeader(key = "month-$month", contentType = "month") {
        FlowRow(
            Modifier
                .widthIn(max = ListMaxWidth)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(top = Spacing.m, bottom = Spacing.xs)
                .semantics(mergeDescendants = true) { heading() },
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatMonth(month), style = MaterialTheme.typography.titleMedium)
            state.pages?.months?.get(month)?.total?.let {
                Text(formatEuro(it), style = MaterialTheme.typography.titleMedium.tabular)
            }
        }
    }
    itemsIndexed(items, key = { _, item -> "${item.type}-${item.id}" }, contentType = { _, _ -> "entry" }) { index, item ->
        // One card per month, drawn row by row so that long months stay lazy.
        val top = if (index == 0) 20.dp else 0.dp
        val bottom = if (index == items.lastIndex) 20.dp else 0.dp
        Surface(
            Modifier.widthIn(max = ListMaxWidth).fillMaxWidth(),
            shape = RoundedCornerShape(top, top, bottom, bottom),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column {
                TimelineRow(
                    item, state.vehicle, state.lookups, state.userId, { onOpen(item) },
                    Modifier.padding(horizontal = Spacing.m),
                )
                if (index < items.lastIndex) RowDivider(Modifier.padding(start = 64.dp))
            }
        }
    }
}

@Composable
private fun ColumnScope.SearchField(query: String, onSearch: (String) -> Unit) {
    // The text belongs to the field until "Suchen"; a new filter (reset, other vehicle) replaces it.
    var text by rememberSaveable(query) { mutableStateOf(query) }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(100) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.entries_search)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        trailingIcon = if (text.isEmpty()) null else {
            {
                IconButton(onClick = { text = ""; onSearch("") }) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.entries_search_clear))
                }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSearch(text.trim()) }),
    )
}

@get:StringRes
private val EntryKind.filterLabel: Int
    get() = when (this) {
        EntryKind.FUEL -> R.string.entries_kind_fuel
        EntryKind.CHARGE -> R.string.entries_kind_charge
        EntryKind.EXPENSE -> R.string.entries_kind_expenses
        EntryKind.TRIP -> R.string.entries_kind_trips
        EntryKind.ODOMETER -> R.string.entries_kind_odometer
    }

@Composable
private fun FilterRow(state: EntriesUiState, onFilter: (EntryFilter) -> Unit) {
    val filter = state.filter
    val pages = state.pages
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        if (filter.year != null || pages?.years?.isNotEmpty() == true) {
            YearChip(pages?.years.orEmpty(), filter.year) { onFilter(filter.copy(year = it)) }
        }
        if (filter.label != null) {
            ChoiceChip(filter.label, true, { onFilter(filter.copy(query = "", label = null)) }, icon = R.drawable.ic_close)
        }
        ChoiceChip(stringResource(R.string.entries_kind_all), filter.kind == null, { onFilter(filter.copy(kind = null)) })
        EntryKind.entries.forEach { kind ->
            val count = pages?.kinds?.get(kind.apiValue) ?: 0
            if (count > 0 || filter.kind == kind) {
                ChoiceChip(
                    withCount(stringResource(kind.filterLabel), count),
                    filter.kind == kind,
                    { onFilter(filter.copy(kind = if (filter.kind == kind) null else kind)) },
                )
            }
        }
        val missing = pages?.missingOdometer ?: 0
        if (missing > 0 || filter.missingOdometer) {
            ChoiceChip(
                withCount(stringResource(R.string.entries_missing_odometer), missing),
                filter.missingOdometer,
                { onFilter(filter.copy(missingOdometer = !filter.missingOdometer)) },
            )
        }
    }
}

@Composable
private fun withCount(label: String, count: Int): String =
    stringResource(R.string.entries_chip_count, label, formatNumber(count.toDouble(), 0, 0))

@Composable
private fun YearChip(years: List<Int>, selected: Int?, onSelect: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val chooseLabel = stringResource(R.string.entries_year_choose)
    Box {
        ChoiceChip(
            selected?.toString() ?: stringResource(R.string.entries_all_years),
            selected != null,
            { open = true },
            Modifier.semantics { stateDescription = chooseLabel },
            icon = R.drawable.ic_calendar_month,
        )
        DropdownMenu(open, onDismissRequest = { open = false }) {
            (listOf<Int?>(null) + years).forEach { year ->
                DropdownMenuItem(
                    text = { Text(year?.toString() ?: stringResource(R.string.entries_all_years)) },
                    onClick = { open = false; onSelect(year) },
                    trailingIcon = if (year != selected) null else ({ Icon(painterResource(R.drawable.ic_check), null) }),
                )
            }
        }
    }
}

@Composable
private fun Hits(state: EntriesUiState, onReset: () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        val total = state.pages?.total ?: 0
        val text = if (state.loading) {
            stringResource(R.string.loading)
        } else {
            pluralStringResource(R.plurals.entries_hits, total, formatNumber(total.toDouble(), 0, 0))
        }
        SecondaryText(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        TextButton(onClick = onReset) { Text(stringResource(R.string.entries_reset)) }
    }
}
