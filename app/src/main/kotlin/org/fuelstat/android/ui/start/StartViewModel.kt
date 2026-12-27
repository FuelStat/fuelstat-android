package org.fuelstat.android.ui.start

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.entries.EntryLookups
import org.fuelstat.android.ui.entries.loadLookups
import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.api.User
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.VehicleStats
import org.fuelstat.core.api.reminders
import org.fuelstat.core.api.timeline
import org.fuelstat.core.api.vehicleCosts
import org.fuelstat.core.api.vehicleStats

/** Figures and due dates of one vehicle; every part loads and fails on its own. */
data class VehicleSummary(
    val stats: LoadState<VehicleStats> = LoadState(),
    val costs: LoadState<VehicleCosts> = LoadState(),
    val reminders: LoadState<List<Reminder>> = LoadState(),
    val recent: LoadState<List<TimelineItem>> = LoadState(),
) {
    /** Same content, loading again. */
    fun reloading() = VehicleSummary(
        stats.copy(loading = true, error = null),
        costs.copy(loading = true, error = null),
        reminders.copy(loading = true, error = null),
        recent.copy(loading = true, error = null),
    )
}

data class StartUiState(
    val user: User? = null,
    /** Null until the vehicles are loaded. */
    val active: List<Vehicle>? = null,
    val hasArchived: Boolean = false,
    val selected: Vehicle? = null,
    val hasChoice: Boolean = false,
    val vehiclesError: UiText? = null,
    val summaries: Map<String, VehicleSummary> = emptyMap(),
    val lookups: EntryLookups = EntryLookups(),
    val refreshing: Boolean = false,
) {
    val hasFleet: Boolean get() = user?.features?.fleet == true && (active?.size ?: 0) >= 2

    /** Fleet plan without a vehicle chosen in this session: all vehicles as cards (shared design 7.2). */
    val showFleetList: Boolean get() = hasFleet && !hasChoice

    fun summary(vehicleId: String): VehicleSummary = summaries[vehicleId] ?: VehicleSummary()
}

/** At most [max] real due dates, most urgent first. The status is decided by the API, this only sorts. */
fun nextDue(reminders: List<Reminder>, max: Int = 3): List<Reminder> = reminders
    .filter { it.kind != "info" }
    .sortedWith(
        compareBy(
            {
                when (it.status) {
                    DueStatus.OVERDUE -> 0
                    DueStatus.SOON -> 1
                    DueStatus.OK -> 2
                    DueStatus.UNKNOWN -> 3
                }
            },
            { it.days ?: Int.MAX_VALUE },
        ),
    )
    .take(max)

class StartViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow(StartUiState())
    val ui: StateFlow<StartUiState> = state.asStateFlow()

    private var loadJob: Job? = null
    private var loadedFor: LoadKey? = null
    private var onboardingShown = false

    private data class LoadKey(val vehicleIds: List<String>, val fleetList: Boolean, val version: Int)

    init {
        viewModelScope.launch {
            combine(
                container.vehicles.vehicles,
                container.vehicles.selected,
                container.vehicles.hasChoice,
                container.account.user,
                container.changes.version,
            ) { all, selected, hasChoice, user, version ->
                val apply = { now: StartUiState ->
                    now.copy(
                        user = user,
                        active = all?.filterNot { it.isArchived },
                        hasArchived = all?.any { it.isArchived } == true,
                        selected = selected,
                        hasChoice = hasChoice,
                    )
                }
                apply to version
            }.collect { (apply, version) ->
                state.update(apply)
                loadIfChanged(version)
            }
        }
        loadVehicles()
        loadLookups()
    }

    /** True once for an account without any vehicle, so that Back from the first steps does not reopen them. */
    fun consumeOnboarding(): Boolean {
        val now = state.value
        // An invited person gets a vehicle by accepting, not by creating one.
        val empty = now.active?.isEmpty() == true && !now.hasArchived && now.user?.pendingInvitations == 0
        if (!empty || onboardingShown) return false
        onboardingShown = true
        return true
    }

    fun select(vehicleId: String) = container.vehicles.select(vehicleId)

    fun showAllVehicles() = container.vehicles.select(null)

    fun retryVehicles() {
        state.update { it.copy(vehiclesError = null) }
        loadVehicles()
    }

    fun refresh() {
        state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val vehicles = launch {
                val result = apiResult { container.vehicles.refresh() }
                if (result is ApiResult.Failed && state.value.active == null) {
                    state.update { it.copy(vehiclesError = result.text) }
                }
            }
            launch { apiResult { container.account.refresh() } }
            vehicles.join()
            load(container.changes.version.value)
            loadLookups()
            loadJob?.join()
            state.update { it.copy(refreshing = false) }
        }
    }

    /** Loads the shown vehicle again, after an error in one section. */
    fun retrySections() = load(container.changes.version.value)

    private fun loadVehicles() {
        viewModelScope.launch {
            val result = apiResult { container.vehicles.loadIfNeeded() }
            if (result is ApiResult.Failed) state.update { it.copy(vehiclesError = result.text) }
        }
    }

    private fun loadLookups() {
        viewModelScope.launch {
            val lookups = container.loadLookups(state.value.lookups)
            state.update { it.copy(lookups = lookups) }
        }
    }

    private fun shownVehicles(): List<String> = with(state.value) {
        if (showFleetList) active.orEmpty().map { it.id } else listOfNotNull(selected?.id)
    }

    private fun loadIfChanged(version: Int) {
        val before = loadedFor
        if (before == LoadKey(shownVehicles(), state.value.showFleetList, version)) return
        // Own changes may add categories; the vehicle list and the account show new counts as well.
        if (before != null && before.version != version) {
            loadLookups()
            viewModelScope.launch { apiResult { container.vehicles.refresh() } }
        }
        load(version)
    }

    private fun load(version: Int) {
        val ids = shownVehicles()
        val fleetList = state.value.showFleetList
        loadedFor = LoadKey(ids, fleetList, version)
        loadJob?.cancel()
        state.update { now ->
            now.copy(summaries = now.summaries + ids.associateWith { now.summary(it).reloading() })
        }
        loadJob = viewModelScope.launch {
            // A fleet may be large; the server limits the number of requests.
            val gate = Semaphore(6)
            coroutineScope { ids.forEach { loadVehicle(it, gate, withRecent = !fleetList) } }
        }
    }

    private fun CoroutineScope.loadVehicle(id: String, gate: Semaphore, withRecent: Boolean) {
        section(id, gate, { api().vehicleStats(id) }, { it.stats }) { copy(stats = it) }
        section(id, gate, { api().vehicleCosts(id) }, { it.costs }) { copy(costs = it) }
        section(id, gate, { api().reminders(id) }, { it.reminders }) { copy(reminders = it) }
        if (withRecent) section(id, gate, { api().timeline(id, perPage = 5).data }, { it.recent }) { copy(recent = it) }
    }

    private fun api() = container.sessions.api()

    private fun <T> CoroutineScope.section(
        id: String,
        gate: Semaphore,
        request: suspend () -> T,
        read: (VehicleSummary) -> LoadState<T>,
        write: VehicleSummary.(LoadState<T>) -> VehicleSummary,
    ) = launch {
        val result = gate.withPermit { apiResult { request() } }
        state.update { now ->
            val summary = now.summary(id)
            val section = when (result) {
                is ApiResult.Ok -> LoadState(result.value, loading = false)
                is ApiResult.Failed -> read(summary).copy(loading = false, error = result.text)
            }
            now.copy(summaries = now.summaries + (id to summary.write(section)))
        }
    }
}
