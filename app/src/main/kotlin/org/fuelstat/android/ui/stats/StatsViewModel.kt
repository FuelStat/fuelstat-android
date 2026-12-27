package org.fuelstat.android.ui.stats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.data.DataChanges
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.invalidField
import org.fuelstat.core.api.BudgetStatus
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.TotalCostOfOwnership
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleConsumption
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.VehicleStats
import org.fuelstat.core.api.budget
import org.fuelstat.core.api.categories
import org.fuelstat.core.api.setBudget
import org.fuelstat.core.api.totalCostOfOwnership
import org.fuelstat.core.api.vehicleConsumption
import org.fuelstat.core.api.vehicleCosts
import org.fuelstat.core.api.vehicleStats

enum class StatsPart { CONSUMPTION, COSTS }

/** Values of the selected vehicle; every section has its own state so that a slow or failed one does not block the rest. */
data class StatsData(
    val consumption: LoadState<VehicleConsumption> = LoadState(),
    /** Only adds the current consumption; the screen works without it. */
    val stats: LoadState<VehicleStats> = LoadState(),
    /** Whole time; also the source of the years to choose from. */
    val costs: LoadState<VehicleCosts> = LoadState(),
    /** Costs of [StatsState.year]; unused for the whole time. */
    val yearCosts: LoadState<VehicleCosts> = LoadState(),
    val tco: LoadState<TotalCostOfOwnership> = LoadState(),
    val budget: LoadState<BudgetStatus> = LoadState(),
    val catalog: LoadState<CategoryCatalog> = LoadState(),
)

data class StatsState(
    val vehicles: LoadState<List<Vehicle>> = LoadState(),
    val vehicle: Vehicle? = null,
    val part: StatsPart = StatsPart.CONSUMPTION,
    /** Null: the whole time. */
    val year: Int? = null,
    val data: StatsData = StatsData(),
    val refreshing: Boolean = false,
    val budgetForm: BudgetFormState? = null,
)

/** State of the budget form; the typed amounts live in the screen. */
data class BudgetFormState(val saving: Boolean = false, val error: UiText? = null, val invalidField: String? = null)

/** What the statistics need from the app; small enough to replace in tests. */
class StatsSource(
    val active: StateFlow<List<Vehicle>?>,
    val selected: StateFlow<Vehicle?>,
    val changes: DataChanges,
    val loadVehicles: suspend () -> Unit,
    val refreshVehicles: suspend () -> Unit,
    val api: () -> FuelstatApi,
) {
    constructor(container: AppContainer) : this(
        active = container.vehicles.active,
        selected = container.vehicles.selected,
        changes = container.changes,
        loadVehicles = { container.vehicles.loadIfNeeded() },
        refreshVehicles = { container.vehicles.refresh() },
        api = { container.sessions.api() },
    )
}

class StatsViewModel(private val source: StatsSource, private val saved: SavedStateHandle) : ViewModel() {
    private val mutable = MutableStateFlow(
        StatsState(
            part = if (saved.get<Boolean>(COSTS) == true) StatsPart.COSTS else StatsPart.CONSUMPTION,
            year = saved[YEAR],
            budgetForm = if (saved.get<Boolean>(FORM) == true) BudgetFormState() else null,
        ),
    )
    val state: StateFlow<StatsState> = mutable.asStateFlow()

    private val jobs = mutableMapOf<String, Job>()

    init {
        viewModelScope.launch { loadVehicles() }
        viewModelScope.launch {
            combine(source.active, source.selected) { list, selected -> list to selected }
                .distinctUntilChanged()
                .collect { (list, selected) -> onVehicles(list, selected) }
        }
        viewModelScope.launch { source.changes.version.drop(1).collect { reload() } }
    }

    private suspend fun loadVehicles() {
        val result = apiResult { source.loadVehicles() }
        if (result is ApiResult.Failed) {
            mutable.update { it.copy(vehicles = it.vehicles.copy(loading = false, error = result.text)) }
        }
    }

    private fun onVehicles(list: List<Vehicle>?, selected: Vehicle?) {
        val before = state.value.vehicle
        // The switcher must never show one vehicle above the figures of another, so old values go at once.
        val switched = selected?.id != before?.id
        if (switched) cancelAll()
        // After process death the first vehicle arrives with a restored year, which has to stay.
        if (switched && before != null) {
            saved[YEAR] = null
            saved[FORM] = false
        }
        mutable.update {
            it.copy(
                vehicles = if (list == null) it.vehicles else LoadState(list, loading = false),
                vehicle = selected,
                year = if (switched && before != null) null else it.year,
                budgetForm = if (switched && before != null) null else it.budgetForm,
                data = if (switched) StatsData() else it.data,
            )
        }
        loadMissing()
    }

    fun selectPart(part: StatsPart) {
        saved[COSTS] = part == StatsPart.COSTS
        mutable.update { it.copy(part = part) }
        loadMissing()
    }

    fun selectYear(year: Int?) {
        if (year == state.value.year) return
        saved[YEAR] = year
        jobs.remove(YEAR)?.cancel()
        mutable.update { it.copy(year = year, data = it.data.copy(yearCosts = LoadState())) }
        loadMissing()
    }

    fun retry() {
        if (state.value.vehicles.data == null) {
            mutable.update { it.copy(vehicles = LoadState()) }
            viewModelScope.launch { loadVehicles() }
        } else {
            loadMissing()
        }
    }

    fun refresh() {
        if (state.value.refreshing) return
        mutable.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            apiResult { source.refreshVehicles() }
            reload().joinAll()
            mutable.update { it.copy(refreshing = false) }
        }
    }

    private fun cancelAll() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
    }

    /** Loads the visible part again; the other part loads when it is opened. */
    private fun reload(): List<Job> {
        cancelAll()
        mutable.update {
            it.copy(
                data = if (it.part == StatsPart.CONSUMPTION) {
                    StatsData(consumption = it.data.consumption, stats = it.data.stats, costs = it.data.costs, catalog = it.data.catalog)
                } else {
                    it.data.copy(consumption = LoadState(), stats = LoadState())
                },
            )
        }
        return load(force = true)
    }

    private fun loadMissing() {
        load(force = false)
    }

    private fun load(force: Boolean): List<Job> {
        val current = state.value
        val vehicle = current.vehicle ?: return emptyList()
        val id = vehicle.id
        // Both parts need the years, which come with the costs of the whole time.
        section("costs", force, { it.costs }, { copy(costs = it) }) { vehicleCosts(id) }
        if (current.part == StatsPart.CONSUMPTION) {
            section("consumption", force, { it.consumption }, { copy(consumption = it) }) { vehicleConsumption(id) }
            section("stats", force, { it.stats }, { copy(stats = it) }) { vehicleStats(id) }
        } else {
            current.year?.let { year ->
                section(YEAR, force, { it.yearCosts }, { copy(yearCosts = it) }) { vehicleCosts(id, year) }
            }
            section("tco", force, { it.tco }, { copy(tco = it) }) { totalCostOfOwnership(id) }
            section("budget", force, { it.budget }, { copy(budget = it) }) { budget(id) }
            section("catalog", force, { it.catalog }, { copy(catalog = it) }) { categories() }
        }
        return jobs.values.toList()
    }

    private fun <T> section(
        key: String,
        force: Boolean,
        get: (StatsData) -> LoadState<T>,
        set: StatsData.(LoadState<T>) -> StatsData,
        call: suspend FuelstatApi.() -> T,
    ) {
        if (jobs[key]?.isActive == true || (!force && get(state.value.data).data != null)) return
        fun change(block: (LoadState<T>) -> LoadState<T>) = mutable.update { it.copy(data = it.data.set(block(get(it.data)))) }
        change { it.copy(loading = true, error = null) }
        jobs[key] = viewModelScope.launch {
            when (val result = apiResult { source.api().call() }) {
                is ApiResult.Ok -> change { LoadState(result.value, loading = false) }
                is ApiResult.Failed -> change { it.copy(loading = false, error = result.text) }
            }
        }
    }

    // ---------- Budget ----------

    fun openBudgetForm() = setForm(BudgetFormState())

    fun closeBudgetForm() {
        if (state.value.budgetForm?.saving != true) setForm(null)
    }

    private fun setForm(form: BudgetFormState?) {
        saved[FORM] = form != null
        mutable.update { it.copy(budgetForm = form) }
    }

    /** Replaces the whole budget; an empty [input] removes it. */
    fun saveBudget(input: BudgetInput) {
        val vehicleId = state.value.vehicle?.id ?: return
        if (state.value.budgetForm?.saving == true) return
        setForm(BudgetFormState(saving = true))
        viewModelScope.launch {
            val result = apiResult { source.api().setBudget(vehicleId, input.monthlyTotal, input.groups) }
            val stillShown = state.value.vehicle?.id == vehicleId
            when (result) {
                is ApiResult.Ok -> {
                    if (stillShown) {
                        mutable.update { it.copy(data = it.data.copy(budget = LoadState(result.value, loading = false))) }
                        setForm(null)
                    }
                    source.changes.notifyChanged()
                }
                is ApiResult.Failed ->
                    if (stillShown) setForm(BudgetFormState(error = result.text, invalidField = result.cause.invalidField))
            }
        }
    }

    private companion object {
        const val COSTS = "costs_part"
        const val YEAR = "year"
        const val FORM = "budget_form"
    }
}
