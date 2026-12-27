package org.fuelstat.android.ui.entries

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.nav.EntriesRoute
import org.fuelstat.core.api.EntryKind
import org.fuelstat.core.api.Timeline
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.api.TimelineMonth
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.timeline
import org.fuelstat.core.parseApiDate

/** Filters of the list; the API applies them. */
data class EntryFilter(
    val kind: EntryKind? = null,
    val year: Int? = null,
    val query: String = "",
    /** Readable name when [query] is a category key; shown as a chip instead of in the search field. */
    val label: String? = null,
    val missingOdometer: Boolean = false,
) {
    val isActive: Boolean get() = this != EntryFilter()
}

/** The pages loaded so far. */
data class EntryPages(
    val items: List<TimelineItem>,
    val months: Map<String, TimelineMonth>,
    val page: Int,
    val hasMore: Boolean,
    val total: Int,
    val years: List<Int>,
    val kinds: Map<String, Int>,
    val missingOdometer: Int,
) {
    /** Entries in the order of the API, grouped by month as `YYYY-MM`. */
    val byMonth: Map<String, List<TimelineItem>> by lazy {
        items.groupBy { item -> parseApiDate(item.at)?.toString()?.take(7).orEmpty() }
    }

    /** Appends the next page. An entry added meanwhile shifts the pages, so repeated rows are dropped. */
    operator fun plus(next: Timeline): EntryPages = of(next).let { new ->
        new.copy(items = (items + new.items).distinctBy { it.type to it.id }, months = months + new.months)
    }

    companion object {
        fun of(page: Timeline) = EntryPages(
            items = page.data,
            months = page.months.associateBy { it.month },
            page = page.pagination.currentPage,
            hasMore = page.pagination.hasMore,
            total = page.pagination.total,
            years = page.years,
            kinds = page.kinds,
            missingOdometer = page.missingOdometer,
        )
    }
}

data class EntriesUiState(
    val vehicle: Vehicle? = null,
    /** The account has no active vehicle. */
    val noVehicle: Boolean = false,
    val userId: String? = null,
    val lookups: EntryLookups = EntryLookups(),
    val filter: EntryFilter = EntryFilter(),
    /** Stays set while a new filter loads, because the chips need its counts. */
    val pages: EntryPages? = null,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val error: UiText? = null,
    val moreError: UiText? = null,
)

class EntriesViewModel(
    private val container: AppContainer,
    private val saved: SavedStateHandle,
    route: EntriesRoute,
) : ViewModel() {
    private val state = MutableStateFlow(EntriesUiState(filter = savedFilter()))
    val ui: StateFlow<EntriesUiState> = state.asStateFlow()

    private var loadJob: Job? = null
    private var seenVersion = container.changes.version.value

    init {
        onRoute(route)
        viewModelScope.launch {
            container.account.user.collect { user -> state.update { it.copy(userId = user?.id) } }
        }
        viewModelScope.launch {
            combine(container.vehicles.active.filterNotNull(), container.vehicles.selected, container.changes.version, ::Triple)
                .collect { (active, vehicle, version) -> onContext(active.isEmpty(), vehicle, version) }
        }
        loadVehicles()
        loadLookups()
    }

    /** Applies the filter the area was opened with, once per navigation. */
    fun onRoute(route: EntriesRoute) {
        val key = route.toString()
        if (saved.get<String>(KEY_ROUTE) == key) return
        saved[KEY_ROUTE] = key
        setFilter(EntryFilter(year = route.year, query = route.query.orEmpty(), label = route.label, missingOdometer = route.missingOdometer))
    }

    private fun onContext(noVehicle: Boolean, vehicle: Vehicle?, version: Int) {
        val before = state.value.vehicle
        val changed = version != seenVersion
        seenVersion = version
        state.update { it.copy(vehicle = vehicle, noVehicle = noVehicle) }
        when {
            vehicle == null -> if (noVehicle) state.update { it.copy(loading = false, pages = null) }
            before?.id != vehicle.id -> {
                // Kinds and years of another vehicle would not fit.
                if (before != null) store(EntryFilter())
                state.update { it.copy(pages = null) }
                load()
            }
            changed -> {
                load(keepPages = true)
                loadLookups()
            }
        }
    }

    fun setFilter(filter: EntryFilter) {
        if (filter == state.value.filter) return
        store(filter)
        load()
    }

    fun refresh() {
        state.update { it.copy(refreshing = true) }
        loadLookups()
        load(keepPages = true)
    }

    fun retry() {
        state.update { it.copy(loading = true, error = null) }
        if (container.vehicles.active.value == null) loadVehicles() else load()
    }

    fun loadMore() {
        val now = state.value
        val pages = now.pages ?: return
        val vehicle = now.vehicle ?: return
        if (!pages.hasMore || now.loading || now.loadingMore || loadJob?.isActive == true) return
        state.update { it.copy(loadingMore = true, moreError = null) }
        loadJob = viewModelScope.launch {
            val result = apiResult { request(vehicle.id, pages.page + 1, now.filter) }
            state.update {
                when (result) {
                    is ApiResult.Ok -> it.copy(pages = it.pages?.plus(result.value), loadingMore = false)
                    is ApiResult.Failed -> it.copy(loadingMore = false, moreError = result.text)
                }
            }
        }
    }

    /** Loads the first page, or with [keepPages] all pages shown so far, so that the scroll position stays valid. */
    private fun load(keepPages: Boolean = false) {
        loadJob?.cancel()
        val vehicle = state.value.vehicle
        if (vehicle == null) {
            state.update { it.copy(refreshing = false) }
            return
        }
        val filter = state.value.filter
        val pageCount = if (keepPages) state.value.pages?.page ?: 1 else 1
        state.update { it.copy(loading = !keepPages || it.pages == null, loadingMore = false, moreError = null, error = null) }
        loadJob = viewModelScope.launch {
            val result = apiResult {
                var pages = EntryPages.of(request(vehicle.id, 1, filter))
                while (pages.page < pageCount && pages.hasMore) pages += request(vehicle.id, pages.page + 1, filter)
                pages
            }
            state.update {
                val done = it.copy(loading = false, refreshing = false)
                when (result) {
                    is ApiResult.Ok -> done.copy(pages = result.value)
                    is ApiResult.Failed -> done.copy(error = result.text)
                }
            }
        }
    }

    private suspend fun request(vehicleId: String, page: Int, filter: EntryFilter): Timeline =
        container.sessions.api().timeline(
            vehicleId = vehicleId,
            page = page,
            perPage = PAGE_SIZE,
            kinds = setOfNotNull(filter.kind),
            year = filter.year,
            query = filter.query,
            missingOdometer = filter.missingOdometer,
        )

    private fun loadVehicles() {
        viewModelScope.launch {
            val result = apiResult { container.vehicles.loadIfNeeded() }
            if (result is ApiResult.Failed) state.update { it.copy(loading = false, error = result.text) }
        }
    }

    private fun loadLookups() {
        viewModelScope.launch {
            val lookups = container.loadLookups(state.value.lookups)
            state.update { it.copy(lookups = lookups) }
        }
    }

    private fun store(filter: EntryFilter) {
        saved[KEY_KIND] = filter.kind?.name
        saved[KEY_YEAR] = filter.year
        saved[KEY_QUERY] = filter.query
        saved[KEY_LABEL] = filter.label
        saved[KEY_MISSING] = filter.missingOdometer
        state.update { it.copy(filter = filter) }
    }

    private fun savedFilter() = EntryFilter(
        kind = saved.get<String>(KEY_KIND)?.let { name -> EntryKind.entries.firstOrNull { it.name == name } },
        year = saved[KEY_YEAR],
        query = saved.get<String>(KEY_QUERY).orEmpty(),
        label = saved[KEY_LABEL],
        missingOdometer = saved.get<Boolean>(KEY_MISSING) ?: false,
    )

    private companion object {
        const val PAGE_SIZE = 50
        const val KEY_ROUTE = "appliedRoute"
        const val KEY_KIND = "filterKind"
        const val KEY_YEAR = "filterYear"
        const val KEY_QUERY = "filterQuery"
        const val KEY_LABEL = "filterLabel"
        const val KEY_MISSING = "filterMissing"
    }
}
