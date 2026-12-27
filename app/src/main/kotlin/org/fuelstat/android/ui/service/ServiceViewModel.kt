package org.fuelstat.android.ui.service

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
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.PartCatalog
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.api.ServiceOverview
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.categories
import org.fuelstat.core.api.createPart
import org.fuelstat.core.api.deletePart
import org.fuelstat.core.api.partCatalog
import org.fuelstat.core.api.reminders
import org.fuelstat.core.api.renamePart
import org.fuelstat.core.api.serviceOverview
import org.fuelstat.core.api.setPartInterval
import org.fuelstat.core.api.vehicle

data class ServiceData(
    val vehicle: Vehicle,
    val reminders: List<Reminder> = emptyList(),
    val overview: ServiceOverview = ServiceOverview(),
    val catalog: PartCatalog = PartCatalog(),
    val categories: CategoryCatalog = CategoryCatalog(),
)

data class ServiceState(
    val load: LoadState<ServiceData> = LoadState(),
    /** A change is being saved. */
    val saving: Boolean = false,
    /** Error of the open dialog. */
    val dialogError: UiText? = null,
)

class ServiceViewModel(private val container: AppContainer, private val vehicleId: String) : ViewModel() {
    private val mutableState = MutableStateFlow(ServiceState())
    val state: StateFlow<ServiceState> = mutableState.asStateFlow()
    private var loadJob: Job? = null

    init {
        viewModelScope.launch { container.changes.version.collect { reload() } }
    }

    fun reload() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            mutableState.update { it.copy(load = it.load.copy(loading = true, error = null)) }
            val result = apiResult { load(container.sessions.api()) }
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

    private suspend fun load(api: FuelstatApi): ServiceData = coroutineScope {
        val vehicle = async { container.vehicles.find(vehicleId) ?: api.vehicle(vehicleId) }
        val reminders = async { api.reminders(vehicleId) }
        val overview = async { api.serviceOverview(vehicleId) }
        val catalog = async { api.partCatalog(vehicleId) }
        val categories = async { api.categories() }
        ServiceData(vehicle.await(), reminders.await(), overview.await(), catalog.await(), categories.await())
    }

    fun clearDialogError() = mutableState.update { it.copy(dialogError = null) }

    fun setInterval(partKey: String, months: Int?, km: Int?, onDone: () -> Unit) =
        save(onDone) { setPartInterval(vehicleId, partKey, months, km) }

    /** Creates a part, or renames the one with [partId]. */
    fun savePart(partId: String?, name: String, onDone: () -> Unit) = save(onDone) {
        if (partId == null) createPart(vehicleId, name.trim()) else renamePart(vehicleId, partId, name.trim())
    }

    fun removePart(partId: String, onDone: () -> Unit) = save(onDone) { deletePart(vehicleId, partId) }

    private fun save(onDone: () -> Unit, change: suspend FuelstatApi.() -> Unit) {
        if (mutableState.value.saving) return
        viewModelScope.launch {
            mutableState.update { it.copy(saving = true, dialogError = null) }
            val result = apiResult { container.sessions.api().change() }
            mutableState.update { it.copy(saving = false, dialogError = (result as? ApiResult.Failed)?.partText()) }
            if (result is ApiResult.Ok) {
                onDone()
                container.changes.notifyChanged()
            }
        }
    }

    private fun ApiResult.Failed.partText(): UiText = when (cause.apiCode) {
        "part_exists" -> UiText(R.string.service_error_part_exists)
        "too_many_parts" -> UiText(R.string.service_error_part_limit)
        "invalid_name" -> UiText(R.string.service_error_name)
        else -> text
    }
}
