package org.fuelstat.android.ui.auth

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.data.EntryWriter
import org.fuelstat.android.design.parseGermanNumber
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehiclePatch
import org.fuelstat.core.api.createVehicle

enum class OnboardingStep { WELCOME, VEHICLE, READY }

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val fuelType: FuelType? = null,
    val name: String = "",
    val odometer: String = "",
    val vehicleId: String? = null,
    val busy: Boolean = false,
    val error: UiText? = null,
    val fuelTypeError: UiText? = null,
    val nameError: UiText? = null,
    val odometerError: UiText? = null,
) {
    /** What the first entry of the new vehicle will be. */
    val firstEntry: CaptureKind get() = if (fuelType == FuelType.ELECTRIC) CaptureKind.CHARGE else CaptureKind.FUEL
}

class OnboardingViewModel(private val container: AppContainer, private val saved: SavedStateHandle) : ViewModel() {
    private val state = MutableStateFlow(
        OnboardingUiState(
            step = saved.get<String>(STEP)?.let(OnboardingStep::valueOf) ?: OnboardingStep.WELCOME,
            fuelType = saved.get<String>(FUEL)?.let(FuelType::fromApi),
            name = saved[NAME] ?: "",
            odometer = saved[ODOMETER] ?: "",
            vehicleId = saved[VEHICLE],
        ),
    )
    val uiState: StateFlow<OnboardingUiState> = state.asStateFlow()

    /** Stays the same for every attempt, so a lost answer does not create the vehicle twice. */
    private val newId: String = saved[NEW_ID] ?: EntryWriter.newId().also { saved[NEW_ID] = it }

    fun show(step: OnboardingStep) {
        saved[STEP] = step.name
        state.update { it.copy(step = step, error = null) }
    }

    fun onFuelType(value: FuelType) {
        saved[FUEL] = value.apiValue
        state.update { it.copy(fuelType = value, fuelTypeError = null) }
    }

    fun onName(value: String) {
        saved[NAME] = value
        state.update { it.copy(name = value, nameError = null) }
    }

    fun onOdometer(value: String) {
        saved[ODOMETER] = value
        state.update { it.copy(odometer = value, odometerError = null) }
    }

    fun createVehicle() {
        val current = state.value
        if (current.busy) return
        val fuelTypeError = UiText(R.string.auth_onboarding_powertrain_missing).takeIf { current.fuelType == null }
        val nameError = UiText(R.string.auth_onboarding_name_missing).takeIf { current.name.isBlank() }
        val valid = fuelTypeError == null && nameError == null
        state.update { it.copy(fuelTypeError = fuelTypeError, nameError = nameError, error = null, busy = valid) }
        if (!valid) return
        viewModelScope.launch {
            val fields = VehiclePatch().apply {
                name = current.name.trim()
                fuelType = current.fuelType
                parseGermanNumber(current.odometer)?.let { odometerKm = it }
            }
            when (val result = apiResult { container.sessions.api().createVehicle(fields, newId) }) {
                is ApiResult.Ok -> onCreated(result.value)
                is ApiResult.Failed -> onFailure(result)
            }
        }
    }

    private suspend fun onCreated(vehicle: Vehicle) {
        container.vehicles.put(vehicle)
        // The list may not have been loaded yet; a failure shows up on Start, the vehicle exists.
        if (container.vehicles.find(vehicle.id) == null) apiResult { container.vehicles.refresh() }
        container.vehicles.select(vehicle.id)
        container.changes.notifyChanged()
        saved[VEHICLE] = vehicle.id
        state.update { it.copy(busy = false, vehicleId = vehicle.id) }
        show(OnboardingStep.READY)
    }

    private fun onFailure(result: ApiResult.Failed) = state.update {
        val idle = it.copy(busy = false)
        when (result.cause.apiCode) {
            "missing_name", "invalid_name" -> idle.copy(nameError = result.text)
            "invalid_fuelType" -> idle.copy(fuelTypeError = result.text)
            "invalid_odometerKm" -> idle.copy(odometerError = result.text)
            else -> idle.copy(error = result.text)
        }
    }

    private companion object {
        const val STEP = "step"
        const val FUEL = "fuel"
        const val NAME = "name"
        const val ODOMETER = "odometer"
        const val VEHICLE = "vehicle"
        const val NEW_ID = "newId"
    }
}
