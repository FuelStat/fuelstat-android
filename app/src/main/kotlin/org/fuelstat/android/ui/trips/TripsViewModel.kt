package org.fuelstat.android.ui.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.transfer.FileUse
import org.fuelstat.android.ui.transfer.MIME_CSV
import org.fuelstat.android.ui.transfer.ReadyFile
import org.fuelstat.android.ui.transfer.TransferFiles
import org.fuelstat.core.api.Trip
import org.fuelstat.core.api.TripMonth
import org.fuelstat.core.api.TripPage
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.TripSummary
import org.fuelstat.core.api.exportTrips
import org.fuelstat.core.api.tripSummary
import org.fuelstat.core.api.trips
import org.fuelstat.core.api.vehicle
import org.fuelstat.core.parseApiDate

data class TripsData(
    val summary: TripSummary,
    val trips: List<Trip>,
    /** Totals of the API by month (`2026-12`). */
    val months: Map<String, TripMonth>,
    val years: List<Int>,
    val page: Int,
    val hasMore: Boolean,
    val canAdd: Boolean,
) {
    /** Trips under the month of their start, in the order of the API. */
    val byMonth: Map<String, List<Trip>> get() = trips.groupBy { monthOf(it.startedAt) }

    /** Adds the next page. A trip recorded meanwhile shifts the pages, so known trips are skipped. */
    fun plus(next: TripPage): TripsData {
        val known = trips.mapTo(HashSet()) { it.id }
        val new = next.data.filter { it.id !in known }
        return copy(
            trips = trips + new,
            months = months + next.months.associateBy { it.month },
            page = page + 1,
            hasMore = next.pagination.hasMore && next.data.isNotEmpty(),
        )
    }
}

internal fun monthOf(startedAt: String): String = parseApiDate(startedAt)?.toString()?.take(7).orEmpty()

data class TripsState(
    val year: Int? = null,
    val purpose: TripPurpose? = null,
    val load: LoadState<TripsData> = LoadState(),
    val loadingMore: Boolean = false,
    val moreFailed: Boolean = false,
    val exporting: Boolean = false,
    val message: UiText? = null,
    val messageIsError: Boolean = true,
    val ready: ReadyFile? = null,
)

class TripsViewModel(private val container: AppContainer, private val vehicleId: String) : ViewModel() {
    private val mutableState = MutableStateFlow(TripsState())
    val state: StateFlow<TripsState> = mutableState.asStateFlow()
    private val files = TransferFiles(container.application)
    private var loadJob: Job? = null

    init {
        viewModelScope.launch { container.changes.version.collect { reload() } }
    }

    fun setYear(year: Int?) {
        mutableState.update { it.copy(year = year) }
        reload()
    }

    fun setPurpose(purpose: TripPurpose?) {
        mutableState.update { it.copy(purpose = purpose) }
        reload()
    }

    fun reload() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            mutableState.update {
                it.copy(load = it.load.copy(loading = true, error = null), loadingMore = false, moreFailed = false)
            }
            val filter = mutableState.value
            val result = apiResult { load(filter.year, filter.purpose) }
            mutableState.update {
                it.copy(
                    load = when (result) {
                        is ApiResult.Ok -> LoadState(result.value, loading = false)
                        is ApiResult.Failed -> it.load.copy(loading = false, error = result.text)
                    },
                )
            }
        }
    }

    private suspend fun load(year: Int?, purpose: TripPurpose?): TripsData = coroutineScope {
        val api = container.sessions.api()
        val vehicle = async { container.vehicles.find(vehicleId) ?: api.vehicle(vehicleId) }
        val summary = async { api.tripSummary(vehicleId, year) }
        val first = api.trips(vehicleId, page = 1, year = year, purpose = purpose)
        TripsData(
            summary = summary.await(),
            trips = first.data,
            months = first.months.associateBy { it.month },
            years = first.years,
            page = 1,
            hasMore = first.pagination.hasMore,
            canAdd = vehicle.await().canAddEntries,
        )
    }

    fun loadMore() {
        val current = mutableState.value
        val data = current.load.data ?: return
        if (current.loadingMore || current.load.loading || !data.hasMore) return
        // Shares the job with reload, so a page of the old filter never lands in the new list
        loadJob = viewModelScope.launch {
            mutableState.update { it.copy(loadingMore = true, moreFailed = false) }
            val result = apiResult {
                container.sessions.api().trips(vehicleId, data.page + 1, year = current.year, purpose = current.purpose)
            }
            mutableState.update {
                when (result) {
                    is ApiResult.Ok -> it.copy(load = it.load.copy(data = data.plus(result.value)), loadingMore = false)
                    is ApiResult.Failed -> it.copy(loadingMore = false, moreFailed = true)
                }
            }
        }
    }

    /** CSV of the chosen year. Without the plan for it the API answers with a text for the user. */
    fun export(use: FileUse) {
        val current = mutableState.value
        if (current.exporting) return
        viewModelScope.launch {
            mutableState.update { it.copy(exporting = true, message = null) }
            val result = apiResult {
                val csv = container.sessions.api().exportTrips(vehicleId, current.year)
                files.write(csv.fileName ?: "fahrten.csv") { it.write(csv.bytes) }.name
            }
            mutableState.update {
                when (result) {
                    is ApiResult.Ok -> it.copy(exporting = false, ready = ReadyFile(result.value, MIME_CSV, use))
                    is ApiResult.Failed -> it.copy(exporting = false, message = result.text, messageIsError = true)
                }
            }
        }
    }

    fun fileHandled() = mutableState.update { it.copy(ready = null) }

    fun fileSaved(ok: Boolean) = mutableState.update {
        it.copy(message = UiText(if (ok) R.string.transfer_saved else R.string.transfer_save_failed), messageIsError = !ok)
    }

    fun closeMessage() = mutableState.update { it.copy(message = null) }
}
