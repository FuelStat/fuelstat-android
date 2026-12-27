package org.fuelstat.android.ui.vehicles

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DateField
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.NumberField
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.parseGermanNumber
import org.fuelstat.android.ui.ApiPhoto
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.invalidField
import org.fuelstat.android.ui.label
import org.fuelstat.core.api.FuelCatalog
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehiclePatch
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.VehicleStatus
import org.fuelstat.core.api.deleteVehicle
import org.fuelstat.core.api.fuels
import org.fuelstat.core.api.reactivateVehicle
import org.fuelstat.core.api.removeVehiclePhoto
import org.fuelstat.core.api.updateVehicle
import org.fuelstat.core.api.uploadVehiclePhoto
import org.fuelstat.core.api.vehicle
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatInput
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatNumber
import org.fuelstat.core.parseApiDate
import org.fuelstat.core.todayInBerlin
import java.io.IOException

/** Question or form that is open above Fahrzeugdaten. */
enum class DataDialog { SOLD, PARKED, REACTIVATE, REMOVE_PHOTO, DELETE }

data class VehicleDataState(
    val vehicle: Vehicle? = null,
    val catalog: FuelCatalog? = null,
    val loading: Boolean = true,
    val error: UiText? = null,
    val busy: Boolean = false,
    val uploading: Boolean = false,
    val dialog: DataDialog? = null,
    val dialogError: UiText? = null,
    val message: UiText? = null,
    val deleted: Boolean = false,
)

class VehicleDataViewModel(
    private val container: AppContainer,
    private val vehicleId: String,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val mutable = MutableStateFlow(
        VehicleDataState(container.vehicles.find(vehicleId), dialog = saved.get<String>("dialog")?.let(DataDialog::valueOf)),
    )
    val state: StateFlow<VehicleDataState> = mutable.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            // Only the names of the fuels; without them the keys are left out.
            val result = apiResult { container.sessions.api().fuels() }
            if (result is ApiResult.Ok) mutable.update { it.copy(catalog = result.value) }
        }
        viewModelScope.launch { container.changes.version.drop(1).collect { if (!mutable.value.deleted) refresh() } }
    }

    fun refresh() {
        viewModelScope.launch {
            mutable.update { it.copy(loading = true) }
            when (val result = apiResult { container.sessions.api().vehicle(vehicleId) }) {
                is ApiResult.Ok -> {
                    container.vehicles.put(result.value)
                    mutable.update { it.copy(vehicle = result.value, loading = false, error = null) }
                }
                is ApiResult.Failed -> mutable.update { it.copy(loading = false, error = result.text) }
            }
        }
    }

    fun open(dialog: DataDialog?) {
        saved["dialog"] = dialog?.name
        mutable.update { it.copy(dialog = dialog, dialogError = null) }
    }

    fun messageShown() = mutable.update { it.copy(message = null) }
    fun cameraMissing() = mutable.update { it.copy(message = UiText(R.string.vehicles_no_camera)) }

    fun saveStatus(patch: VehiclePatch, message: Int) = write(UiText(message)) {
        container.sessions.api().updateVehicle(vehicleId, patch)
    }

    fun reactivate() = write(UiText(R.string.vehicles_reactivated)) { container.sessions.api().reactivateVehicle(vehicleId) }

    fun removePhoto() = write(UiText(R.string.vehicles_photo_removed)) { container.sessions.api().removeVehiclePhoto(vehicleId) }

    private fun write(done: UiText, call: suspend () -> Vehicle) {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true, dialogError = null) }
        viewModelScope.launch {
            when (val result = apiResult { call() }) {
                is ApiResult.Ok -> {
                    show(result.value, done)
                    open(null)
                }
                is ApiResult.Failed -> {
                    val field = result.cause.invalidField
                    val text = if (field == null) result.text else statusFieldError(field)
                    mutable.update { it.copy(busy = false, dialogError = text) }
                }
            }
        }
    }

    private fun statusFieldError(field: String) = UiText(
        if (field == "decommissionedUntil") R.string.vehicles_invalid_until else R.string.vehicles_invalid_status_value,
    )

    private fun show(vehicle: Vehicle, message: UiText) {
        container.vehicles.put(vehicle)
        container.changes.notifyChanged()
        mutable.update { it.copy(vehicle = vehicle, busy = false, uploading = false, message = message) }
    }

    fun uploadPhoto(uri: Uri) {
        if (mutable.value.uploading) return
        mutable.update { it.copy(uploading = true) }
        val app = container.application
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    PhotoFile.toJpeg(app.contentResolver, uri)
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null // The grant of the photo picker ended, e.g. after a restart of the app.
                } finally {
                    PhotoFile.deleteCameraFiles(app)
                }
            }
            if (bytes == null) {
                mutable.update { it.copy(uploading = false, message = UiText(R.string.vehicles_photo_unreadable)) }
                return@launch
            }
            when (val result = apiResult { container.sessions.api().uploadVehiclePhoto(vehicleId, bytes) }) {
                is ApiResult.Ok -> show(result.value, UiText(R.string.vehicles_photo_saved))
                is ApiResult.Failed -> mutable.update { it.copy(uploading = false, message = result.text) }
            }
        }
    }

    fun delete() {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true, dialogError = null) }
        viewModelScope.launch {
            when (val result = apiResult { container.sessions.api().deleteVehicle(vehicleId) }) {
                is ApiResult.Ok -> {
                    mutable.update { it.copy(busy = false, deleted = true) }
                    container.vehicles.remove(vehicleId)
                    container.changes.notifyChanged()
                }
                is ApiResult.Failed -> mutable.update { it.copy(busy = false, dialogError = result.text) }
            }
        }
    }
}

class VehicleDataActions(
    val back: () -> Unit = {},
    val refresh: () -> Unit = {},
    val edit: () -> Unit = {},
    val sharing: () -> Unit = {},
    val open: (DataDialog?) -> Unit = {},
    val saveStatus: (VehiclePatch, message: Int) -> Unit = { _, _ -> },
    val reactivate: () -> Unit = {},
    val pickPhoto: () -> Unit = {},
    val takePhoto: () -> Unit = {},
    val removePhoto: () -> Unit = {},
    val delete: () -> Unit = {},
    val messageShown: () -> Unit = {},
)

/** Connects photo picker and camera; the camera app writes into our cache, so no permission is needed. */
@Composable
fun VehicleDataRouteScreen(
    vm: VehicleDataViewModel,
    state: VehicleDataState,
    photo: String?,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onSharing: () -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    var cameraTarget by rememberSaveable { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.uploadPhoto(uri)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        cameraTarget?.let { if (taken) vm.uploadPhoto(it) }
        cameraTarget = null
    }
    LaunchedEffect(state.deleted) { if (state.deleted) onDeleted() }
    VehicleDataScreen(
        state,
        photo,
        VehicleDataActions(
            back = onBack,
            refresh = vm::refresh,
            edit = onEdit,
            sharing = onSharing,
            open = vm::open,
            saveStatus = vm::saveStatus,
            reactivate = vm::reactivate,
            pickPhoto = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            takePhoto = {
                val target = PhotoFile.newCameraTarget(context)
                cameraTarget = target
                try {
                    camera.launch(target)
                } catch (_: ActivityNotFoundException) {
                    vm.cameraMissing()
                }
            },
            removePhoto = vm::removePhoto,
            delete = vm::delete,
            messageShown = vm::messageShown,
        ),
    )
}

@Composable
fun VehicleDataScreen(state: VehicleDataState, photo: String?, actions: VehicleDataActions) {
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(state.message, snackbar, actions.messageShown)
    val vehicle = state.vehicle
    DetailScaffold(
        stringResource(R.string.vehicles_data_title),
        actions.back,
        snackbarHostState = snackbar,
        actions = {
            if (vehicle?.canEditVehicle == true) {
                IconButton(onClick = actions.edit) {
                    Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.vehicles_edit))
                }
            }
        },
    ) { padding ->
        RefreshablePage(padding, vehicle != null, state.loading, state.error, actions.refresh) {
            if (vehicle == null) return@RefreshablePage
            vehicle.statusText()?.let {
                MessageBanner(MessageType.INFO, stringResource(R.string.vehicles_archived_note, it))
            }
            PhotoCard(vehicle, photo, state.uploading, actions)
            MasterData(vehicle, state.catalog)
            SettingsGroup(title = stringResource(R.string.vehicles_sharing_section)) {
                NavigationRow(
                    stringResource(R.string.vehicles_shared_with),
                    actions.sharing,
                    icon = R.drawable.ic_group,
                    supporting = vehicle.ownerName?.let { stringResource(R.string.vehicles_shared_by, it) },
                )
            }
            if (vehicle.role == VehicleRole.OWNER) {
                StatusCard(vehicle, actions)
                CardContainer {
                    SectionHeader(stringResource(R.string.vehicles_delete_title))
                    SecondaryText(stringResource(R.string.vehicles_delete_hint))
                    DestructiveButton(stringResource(R.string.vehicles_delete_title), { actions.open(DataDialog.DELETE) })
                }
            }
        }
    }
    if (vehicle != null) DataDialogs(vehicle, state, actions)
}

@Composable
private fun PhotoCard(vehicle: Vehicle, photo: String?, uploading: Boolean, actions: VehicleDataActions) {
    if (photo == null && !vehicle.canEditVehicle) return
    CardContainer {
        SectionHeader(stringResource(R.string.vehicles_photo))
        if (photo != null) {
            ApiPhoto(
                photo,
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.medium),
                contentDescription = stringResource(R.string.vehicles_photo_description, vehicle.name),
            )
        } else {
            SecondaryText(stringResource(R.string.vehicles_photo_none))
        }
        if (uploading) {
            val label = stringResource(R.string.vehicles_photo_uploading)
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(Spacing.xs)) {
                SecondaryText(label)
                LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = label })
            }
        } else if (vehicle.canEditVehicle) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                SecondaryButton(stringResource(R.string.vehicles_photo_pick), actions.pickPhoto, Modifier, icon = R.drawable.ic_photo_library)
                SecondaryButton(stringResource(R.string.vehicles_photo_take), actions.takePhoto, Modifier, icon = R.drawable.ic_photo_camera)
                if (photo != null) {
                    DestructiveButton(stringResource(R.string.vehicles_photo_remove), { actions.open(DataDialog.REMOVE_PHOTO) }, Modifier)
                }
            }
        }
    }
}

@Composable
private fun MasterData(vehicle: Vehicle, catalog: FuelCatalog?) {
    DataCard(
        R.string.vehicles_section_basics,
        R.string.vehicles_name to vehicle.name,
        R.string.vehicles_plate to vehicle.licensePlate,
        R.string.vehicles_brand_model to vehicle.subtitle,
        R.string.vehicles_year to vehicle.year?.toString(),
        R.string.vehicles_first_registration to vehicle.firstRegistrationDate?.let { formatDate(it) },
        R.string.vehicles_vin to vehicle.vin,
    )
    val type = vehicle.fuelType
    val fuels = catalog?.let { list -> vehicle.fuels.mapNotNull { list.fuel(it)?.name } }?.joinToString(", ")
    DataCard(
        R.string.vehicles_section_technical,
        *listOfNotNull(
            R.string.vehicles_fuel_type to stringResource(type.label),
            R.string.vehicles_fuels to fuels,
            if (vehicle.fuels.size > 1) R.string.vehicles_default_fuel to catalog?.fuel(vehicle.defaultFuel)?.name else null,
            type.capacityLabel to vehicle.tankCapacity?.let { "${formatNumber(it, 0, 1)} ${type.capacityUnit}" },
            if (type == FuelType.PHEV) {
                R.string.vehicles_battery to vehicle.batteryCapacity?.let { "${formatNumber(it, 0, 1)} kWh" }
            } else {
                null
            },
            if (type == FuelType.PHEV || type == FuelType.ELECTRIC) {
                R.string.vehicles_co2 to (
                    vehicle.electricityCo2Factor?.let { "${formatNumber(it, 0, 3)} kg/kWh" }
                        ?: stringResource(R.string.vehicles_co2_default)
                    )
            } else {
                null
            },
            R.string.vehicles_tyres_summer to vehicle.tireSizeSummer,
            R.string.vehicles_tyres_winter to vehicle.tireSizeWinter,
        ).toTypedArray(),
    )
    DataCard(
        R.string.vehicles_section_dates,
        *listOfNotNull(
            R.string.vehicles_purchase to joined(vehicle.purchaseDate?.let { formatDate(it) }, vehicle.purchasePrice?.let(::formatEuro)),
            R.string.vehicles_odometer to vehicle.odometerKm?.let { formatKm(it) },
            R.string.vehicles_residual to vehicle.residualValue?.let(::formatEuro),
            if (vehicle.saleDate != null || vehicle.salePrice != null || vehicle.saleOdometerKm != null) {
                R.string.vehicles_sale to joined(
                    vehicle.saleDate?.let { formatDate(it) },
                    vehicle.salePrice?.let(::formatEuro),
                    vehicle.saleOdometerKm?.let { formatKm(it) },
                )
            } else {
                null
            },
            R.string.vehicles_service_interval to
                (interval(vehicle.serviceIntervalMonths, vehicle.serviceIntervalKm) ?: stringResource(R.string.vehicles_interval_default)),
            R.string.vehicles_oil_interval to interval(vehicle.oilIntervalMonths, vehicle.oilIntervalKm),
            R.string.vehicles_insurance to joined(
                vehicle.insuranceCompany,
                vehicle.insurancePremium?.let(::formatEuro),
                dueMonth(vehicle.insuranceDueMonth),
            ),
            R.string.vehicles_tax_short to joined(vehicle.taxAmount?.let(::formatEuro), dueMonth(vehicle.taxDueMonth)),
        ).toTypedArray(),
    )
}

private fun joined(vararg parts: String?): String? =
    parts.filterNot { it.isNullOrBlank() }.joinToString(" · ").takeIf { it.isNotEmpty() }

@Composable
private fun dueMonth(month: Int?): String? =
    month?.takeIf { it in 1..12 }?.let { stringResource(R.string.vehicles_due_in, monthName(it)) }

@Composable
private fun interval(months: Int?, km: Int?): String? {
    val time = months?.let { stringResource(R.string.vehicles_interval_months, it) }
    val distance = km?.let { formatKm(it) }
    return if (time != null && distance != null) stringResource(R.string.vehicles_interval_both, time, distance)
    else time ?: distance
}

@Composable
private fun DataCard(title: Int, vararg rows: Pair<Int, String?>) = CardContainer {
    SectionHeader(stringResource(title))
    val empty = stringResource(R.string.design_empty_value)
    val spoken = stringResource(R.string.design_empty_value_spoken)
    rows.forEach { (label, value) ->
        Column(Modifier.fillMaxWidth().padding(vertical = Spacing.xxs).semantics(mergeDescendants = true) {}) {
            SecondaryText(stringResource(label))
            Text(
                if (value.isNullOrBlank()) empty else value,
                style = MaterialTheme.typography.bodyLarge,
                modifier = if (value.isNullOrBlank()) Modifier.semantics { contentDescription = spoken } else Modifier,
            )
        }
    }
}

@Composable
private fun StatusCard(vehicle: Vehicle, actions: VehicleDataActions) = CardContainer {
    SectionHeader(stringResource(R.string.vehicles_status))
    if (vehicle.isArchived) {
        Text(vehicle.statusText().orEmpty(), style = MaterialTheme.typography.bodyLarge)
        SecondaryText(stringResource(R.string.vehicles_reactivate_hint))
        SecondaryButton(stringResource(R.string.vehicles_reactivate), { actions.open(DataDialog.REACTIVATE) }, icon = R.drawable.ic_unarchive)
    } else {
        Text(stringResource(R.string.vehicles_status_active), style = MaterialTheme.typography.bodyLarge)
        SecondaryText(stringResource(R.string.vehicles_archive_explanation))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        val sold = vehicle.status == VehicleStatus.SOLD
        val parked = vehicle.status == VehicleStatus.DECOMMISSIONED
        TextButton(onClick = { actions.open(DataDialog.SOLD) }) {
            Text(stringResource(if (sold) R.string.vehicles_sold_edit else R.string.vehicles_mark_sold))
        }
        TextButton(onClick = { actions.open(DataDialog.PARKED) }) {
            Text(stringResource(if (parked) R.string.vehicles_parked_edit else R.string.vehicles_mark_parked))
        }
    }
}

@Composable
private fun DataDialogs(vehicle: Vehicle, state: VehicleDataState, actions: VehicleDataActions) {
    val dismiss = { if (!state.busy) actions.open(null) }
    val error: @Composable () -> Unit = {
        state.dialogError?.let { MessageBanner(MessageType.ERROR, it.resolve()) }
        if (state.busy) Box { LinearProgressIndicator(Modifier.fillMaxWidth()) }
    }
    when (state.dialog) {
        null -> Unit
        DataDialog.SOLD -> SoldDialog(vehicle, dismiss, error) { actions.saveStatus(it, R.string.vehicles_sold_done) }
        DataDialog.PARKED -> ParkedDialog(vehicle, dismiss, error) { actions.saveStatus(it, R.string.vehicles_parked_done) }
        DataDialog.REACTIVATE -> ConfirmDialog(
            stringResource(R.string.vehicles_reactivate_title),
            stringResource(R.string.vehicles_reactivate_text),
            stringResource(R.string.vehicles_reactivate),
            actions.reactivate,
            dismiss,
        ) { error() }
        DataDialog.REMOVE_PHOTO -> ConfirmDialog(
            stringResource(R.string.vehicles_photo_remove_title),
            stringResource(R.string.vehicles_photo_remove_text),
            stringResource(R.string.vehicles_photo_remove),
            actions.removePhoto,
            dismiss,
            destructive = true,
        ) { error() }
        DataDialog.DELETE -> ConfirmDialog(
            stringResource(R.string.vehicles_delete_confirm_title, vehicle.name),
            stringResource(R.string.vehicles_delete_confirm_text),
            stringResource(R.string.vehicles_delete_confirm),
            actions.delete,
            dismiss,
            destructive = true,
        ) { error() }
    }
}

@Composable
private fun SoldDialog(vehicle: Vehicle, onDismiss: () -> Unit, error: @Composable () -> Unit, onSave: (VehiclePatch) -> Unit) {
    var date by rememberSaveable { mutableStateOf(vehicle.saleDate?.take(10) ?: todayInBerlin().toString()) }
    var km by rememberSaveable { mutableStateOf(vehicle.saleOdometerKm?.toString().orEmpty()) }
    var price by rememberSaveable { mutableStateOf(formatInput(vehicle.salePrice, 0, 2)) }
    ConfirmDialog(
        stringResource(R.string.vehicles_mark_sold),
        stringResource(R.string.vehicles_archive_explanation),
        stringResource(R.string.vehicles_status_save),
        onConfirm = {
            onSave(
                VehiclePatch().apply {
                    status = VehicleStatus.SOLD
                    saleDate = date
                    saleOdometerKm = parseGermanNumber(km)?.toInt()
                    salePrice = parseGermanNumber(price)
                },
            )
        },
        onDismiss = onDismiss,
    ) {
        DateField(stringResource(R.string.vehicles_sold_on), parseApiDate(date), { date = it.toString() }, maxDate = todayInBerlin())
        NumberField(stringResource(R.string.vehicles_odometer_now), km, { km = it }, unit = "km")
        NumberField(stringResource(R.string.vehicles_sale_price), price, { price = it }, unit = "€", decimals = 2)
        error()
    }
}

@Composable
private fun ParkedDialog(vehicle: Vehicle, onDismiss: () -> Unit, error: @Composable () -> Unit, onSave: (VehiclePatch) -> Unit) {
    var from by rememberSaveable { mutableStateOf(vehicle.decommissionedFrom?.take(10) ?: todayInBerlin().toString()) }
    var until by rememberSaveable { mutableStateOf(vehicle.decommissionedUntil?.take(10)) }
    ConfirmDialog(
        stringResource(R.string.vehicles_mark_parked),
        stringResource(R.string.vehicles_archive_explanation),
        stringResource(R.string.vehicles_status_save),
        onConfirm = {
            onSave(
                VehiclePatch().apply {
                    status = VehicleStatus.DECOMMISSIONED
                    decommissionedFrom = from
                    decommissionedUntil = until
                },
            )
        },
        onDismiss = onDismiss,
    ) {
        DateField(stringResource(R.string.vehicles_parked_from), parseApiDate(from), { from = it.toString() })
        DateField(stringResource(R.string.vehicles_parked_until), parseApiDate(until), { until = it.toString() }, onClear = { until = null })
        SecondaryText(stringResource(R.string.vehicles_parked_hint))
        error()
    }
}
