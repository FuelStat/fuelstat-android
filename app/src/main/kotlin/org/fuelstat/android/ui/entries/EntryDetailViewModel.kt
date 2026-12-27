package org.fuelstat.android.ui.entries

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.nav.EntryDetailRoute
import org.fuelstat.core.api.EntryKind
import org.fuelstat.core.api.ExpenseEntry
import org.fuelstat.core.api.Fillup
import org.fuelstat.core.api.Trip
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.deleteEntry
import org.fuelstat.core.api.deleteFillup
import org.fuelstat.core.api.deleteTrip
import org.fuelstat.core.api.entry
import org.fuelstat.core.api.fillup
import org.fuelstat.core.api.trip

/** One record behind a row of the timeline. */
sealed interface EntryRecord {
    val kind: EntryKind
    val createdBy: String?
    val createdByName: String?
    val at: String

    data class Refuel(val value: Fillup) : EntryRecord {
        override val kind get() = if (value.isCharge) EntryKind.CHARGE else EntryKind.FUEL
        override val createdBy get() = value.createdBy ?: value.userId
        override val createdByName get() = value.createdByName
        override val at get() = value.filledAt
        val lacksOdometer get() = value.odometerKm == null || value.odometerEstimated
    }

    data class Expense(val value: ExpenseEntry) : EntryRecord {
        override val kind get() = if (value.category == ODOMETER_CATEGORY) EntryKind.ODOMETER else EntryKind.EXPENSE
        override val createdBy get() = value.createdBy ?: value.userId
        override val createdByName get() = value.createdByName
        override val at get() = value.occurredAt
    }

    data class Drive(val value: Trip) : EntryRecord {
        override val kind get() = EntryKind.TRIP
        override val createdBy get() = value.createdBy
        override val createdByName get() = value.createdByName
        override val at get() = value.startedAt
    }

    /** Form that edits the record. */
    val captureKind: CaptureKind
        get() = when (kind) {
            EntryKind.FUEL -> CaptureKind.FUEL
            EntryKind.CHARGE -> CaptureKind.CHARGE
            EntryKind.EXPENSE -> CaptureKind.EXPENSE
            EntryKind.ODOMETER -> CaptureKind.ODOMETER
            EntryKind.TRIP -> CaptureKind.TRIP
        }

    private companion object {
        const val ODOMETER_CATEGORY = "Kilometerstand"
    }
}

/** What happened to a deleted entry. */
enum class DeleteResult { DONE, DONE_OLD_FILLUP }

data class EntryDetailUiState(
    val vehicle: Vehicle? = null,
    val userId: String? = null,
    val lookups: EntryLookups = EntryLookups(),
    val record: LoadState<EntryRecord> = LoadState(),
    val refreshing: Boolean = false,
    val deleting: Boolean = false,
    val deleteError: UiText? = null,
    val deleted: DeleteResult? = null,
) {
    val canEdit: Boolean get() = record.data?.let { canEditEntry(vehicle, it.createdBy, userId) } ?: false
}

class EntryDetailViewModel(private val container: AppContainer, private val route: EntryDetailRoute) : ViewModel() {
    private val state = MutableStateFlow(EntryDetailUiState())
    val ui: StateFlow<EntryDetailUiState> = state.asStateFlow()
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            combine(container.vehicles.vehicles, container.account.user, ::Pair).collect { (list, user) ->
                state.update { it.copy(vehicle = list?.firstOrNull { v -> v.id == route.vehicleId }, userId = user?.id) }
            }
        }
        viewModelScope.launch {
            // After deleting there is nothing left to load.
            container.changes.version.drop(1).collect { if (state.value.deleted == null && !state.value.deleting) load() }
        }
        viewModelScope.launch {
            val lookups = container.loadLookups(EntryLookups())
            state.update { it.copy(lookups = lookups) }
        }
        load()
    }

    fun refresh() {
        state.update { it.copy(refreshing = true) }
        load()
    }

    fun load() {
        loadJob?.cancel()
        state.update { it.copy(record = it.record.copy(loading = true, error = null)) }
        loadJob = viewModelScope.launch {
            val result = apiResult {
                container.vehicles.loadIfNeeded()
                val api = container.sessions.api()
                when (route.type) {
                    "fillup" -> EntryRecord.Refuel(api.fillup(route.id))
                    "trip" -> EntryRecord.Drive(api.trip(route.id))
                    else -> EntryRecord.Expense(api.entry(route.id))
                }
            }
            state.update {
                it.copy(
                    refreshing = false,
                    record = when (result) {
                        is ApiResult.Ok -> LoadState(result.value, loading = false)
                        is ApiResult.Failed -> it.record.copy(loading = false, error = result.text)
                    },
                )
            }
        }
    }

    fun delete() {
        if (state.value.deleting) return
        state.update { it.copy(deleting = true, deleteError = null) }
        viewModelScope.launch {
            val result = apiResult {
                val api = container.sessions.api()
                when (route.type) {
                    "fillup" ->
                        if (api.deleteFillup(route.id).olderThan14Days) DeleteResult.DONE_OLD_FILLUP else DeleteResult.DONE
                    "trip" -> { api.deleteTrip(route.id); DeleteResult.DONE }
                    else -> { api.deleteEntry(route.id); DeleteResult.DONE }
                }
            }
            when (result) {
                is ApiResult.Ok -> {
                    state.update { it.copy(deleted = result.value) }
                    container.changes.notifyChanged()
                }
                is ApiResult.Failed -> state.update { it.copy(deleteError = result.text) }
            }
            state.update { it.copy(deleting = false) }
        }
    }

    fun clearDeleteError() = state.update { it.copy(deleteError = null) }
}
