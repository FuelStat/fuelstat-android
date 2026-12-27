package org.fuelstat.android.ui.vehicles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DateField
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.DropdownField
import org.fuelstat.android.design.ExpandableSection
import org.fuelstat.android.design.FormScaffold
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.MultiChoiceChips
import org.fuelstat.android.design.NumberField
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.invalidField
import org.fuelstat.android.ui.label
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.FuelCatalog
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.createVehicle
import org.fuelstat.core.api.fuels
import org.fuelstat.core.api.updateVehicle
import org.fuelstat.core.api.vehicle
import org.fuelstat.core.formatNumber
import org.fuelstat.core.parseApiDate
import org.fuelstat.core.todayInBerlin
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

data class VehicleFormState(
    val isNew: Boolean = true,
    val values: FormValues = emptyMap(),
    /** Values on the server when the form was opened; only differences are sent. */
    val original: FormValues = emptyMap(),
    val catalog: FuelCatalog? = null,
    /** The vehicle to edit is loaded (always true for a new one). */
    val ready: Boolean = true,
    val loading: Boolean = false,
    val loadError: UiText? = null,
    val saving: Boolean = false,
    /** Text per API field. */
    val fieldErrors: Map<String, UiText> = emptyMap(),
    val error: UiText? = null,
    val conflict: Boolean = false,
    val reloaded: Boolean = false,
    /** Sections opened because they contain an error. */
    val forcedOpen: Set<FormSection> = emptySet(),
    val message: UiText? = null,
    val saved: Vehicle? = null,
) {
    val hasChanges: Boolean get() = values.changedFrom(original).isNotEmpty()
}

/** Text for an `invalid_<field>` error; the API names the field, but sends a text only for some. */
internal fun fieldErrorText(field: String, max: Int?): UiText = when {
    max != null -> UiText(R.string.vehicles_invalid_too_long, listOf(max))
    field == "name" -> UiText(R.string.vehicles_invalid_name)
    field == "year" -> UiText(R.string.vehicles_invalid_year)
    field == "vin" -> UiText(R.string.vehicles_invalid_vin)
    field == "electricityCo2Factor" -> UiText(R.string.vehicles_invalid_co2)
    field.endsWith("IntervalMonths") -> UiText(R.string.vehicles_invalid_interval_months)
    field.endsWith("IntervalKm") -> UiText(R.string.vehicles_invalid_interval_km)
    else -> UiText(R.string.vehicles_invalid_value)
}

class VehicleFormViewModel(
    private val container: AppContainer,
    private val vehicleId: String?,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val mutable: MutableStateFlow<VehicleFormState>
    val state: StateFlow<VehicleFormState> get() = mutable.asStateFlow()

    init {
        val values = saved.get<HashMap<String, String>>(KEY_VALUES)
        val original = saved.get<HashMap<String, String>>(KEY_ORIGINAL)
        mutable = MutableStateFlow(
            VehicleFormState(
                isNew = vehicleId == null,
                values = values ?: if (vehicleId == null) NEW_VEHICLE else emptyMap(),
                original = original ?: if (vehicleId == null) NEW_VEHICLE else emptyMap(),
                ready = vehicleId == null || original != null,
            ),
        )
        if (!mutable.value.ready) load()
        loadCatalog()
    }

    fun load() {
        val id = vehicleId ?: return
        viewModelScope.launch {
            mutable.update { it.copy(loading = true, loadError = null) }
            when (val result = apiResult { container.sessions.api().vehicle(id) }) {
                is ApiResult.Ok -> takeOver(result.value)
                is ApiResult.Failed -> mutable.update {
                    // While editing, the form stays; the snackbar tells that reloading failed.
                    if (it.ready) it.copy(loading = false, message = result.text)
                    else it.copy(loading = false, loadError = result.text)
                }
            }
        }
    }

    /** New state of the server; input that was not saved yet stays in the form. */
    private fun takeOver(vehicle: Vehicle) {
        val fresh = vehicle.toFormValues()
        val again = mutable.value.ready
        store(values = fresh + mutable.value.values.changedFrom(mutable.value.original), original = fresh)
        saved[KEY_UPDATED_AT] = vehicle.updatedAt
        mutable.update { it.copy(ready = true, loading = false, conflict = false, error = null, reloaded = again) }
        fillDefaultFuels()
    }

    private fun loadCatalog() {
        viewModelScope.launch {
            // Without the list the choice of fuels is missing; the API then derives them from the drive type.
            val result = apiResult { container.sessions.api().fuels() }
            if (result is ApiResult.Ok) {
                mutable.update { it.copy(catalog = result.value) }
                fillDefaultFuels()
            }
        }
    }

    private fun fillDefaultFuels() {
        val current = mutable.value
        if (current.ready && current.values.fuelKeys().isEmpty()) setFuels(defaultFuels(current.values.fuelType()))
    }

    private fun defaultFuels(type: FuelType) = mutable.value.catalog?.defaultsFor(type).orEmpty()

    fun change(field: String, value: String) {
        store(mutable.value.values + (field to value))
        mutable.update { it.copy(fieldErrors = it.fieldErrors - field) }
    }

    fun changeFuelType(type: FuelType) {
        if (type == mutable.value.values.fuelType()) return
        change("fuelType", type.apiValue)
        setFuels(defaultFuels(type))
    }

    /** At least one fuel stays selected, the API needs one. */
    fun toggleFuel(key: String) {
        val current = mutable.value.values.fuelKeys()
        val next = if (key in current) current - key else current + key
        if (next.isNotEmpty()) setFuels(next)
    }

    private fun setFuels(keys: List<String>) {
        change("fuels", keys.joinToString(","))
        val standard = mutable.value.values["defaultFuel"]
        if (standard !in keys) change("defaultFuel", keys.firstOrNull().orEmpty())
    }

    private fun store(values: FormValues, original: FormValues = mutable.value.original) {
        saved[KEY_VALUES] = HashMap(values)
        saved[KEY_ORIGINAL] = HashMap(original)
        mutable.update { it.copy(values = values, original = original) }
    }

    fun messageShown() = mutable.update { it.copy(message = null) }

    fun save() {
        val current = mutable.value
        if (current.saving || !current.ready) return
        if (current.values["name"].isNullOrBlank()) return showFieldError("name", UiText(R.string.vehicles_invalid_name))
        val changes = current.values.changedFrom(current.original)
        if (vehicleId != null && changes.isEmpty()) {
            mutable.update { it.copy(saved = container.vehicles.find(vehicleId)) }
            return
        }
        mutable.update { it.copy(saving = true, error = null, conflict = false, reloaded = false, fieldErrors = emptyMap()) }
        viewModelScope.launch {
            val result = apiResult {
                if (vehicleId == null) create(current.values)
                else container.sessions.api().updateVehicle(vehicleId, changes.toPatch(), saved[KEY_UPDATED_AT])
                    .also(container.vehicles::put)
            }
            when (result) {
                is ApiResult.Ok -> {
                    container.changes.notifyChanged()
                    mutable.update { it.copy(saving = false, saved = result.value) }
                }
                is ApiResult.Failed -> showFailure(result)
            }
        }
    }

    private suspend fun create(values: FormValues): Vehicle {
        // The same id for a repeated attempt: after a lost answer no second vehicle is created.
        val id = saved.get<String>(KEY_NEW_ID) ?: UUID.randomUUID().toString().also { saved[KEY_NEW_ID] = it }
        val fields = values.filterValues { it.isNotBlank() }.toPatch()
        // Behind the existing ones; otherwise the API would put it first and make it the default vehicle.
        container.vehicles.vehicles.value?.let { known ->
            fields.sortOrder = known.filter { it.role == VehicleRole.OWNER }.maxOfOrNull { it.sortOrder ?: 0 }?.plus(1) ?: 0
        }
        val vehicle = container.sessions.api().createVehicle(fields, id)
        // The vehicle exists; a failed refresh must not look like a failed creation.
        if (apiResult { container.vehicles.refresh() } is ApiResult.Failed) container.vehicles.put(vehicle)
        return vehicle
    }

    private fun showFailure(failure: ApiResult.Failed) {
        val cause = failure.cause
        // An answer of the API means nothing was created; the corrected form is a new request.
        if (cause is ApiException.Http && cause.status < 500) saved.remove<String>(KEY_NEW_ID)
        mutable.update { it.copy(saving = false) }
        val field = if (cause.apiCode == "missing_name") "name" else cause.invalidField
        if (field != null && FormSection.of(field) != null) {
            val body = (cause as ApiException.Http).body
            showFieldError(field, body?.message?.let(::UiText) ?: fieldErrorText(field, body?.max))
        } else {
            mutable.update {
                it.copy(error = failure.text, message = failure.text, conflict = cause.apiCode == "conflict")
            }
        }
    }

    private fun showFieldError(field: String, text: UiText) = mutable.update {
        it.copy(
            fieldErrors = it.fieldErrors + (field to text),
            forcedOpen = it.forcedOpen + setOfNotNull(FormSection.of(field)),
            message = UiText(R.string.vehicles_check_fields),
        )
    }

    private companion object {
        const val KEY_VALUES = "values"
        const val KEY_ORIGINAL = "original"
        const val KEY_UPDATED_AT = "updated_at"
        const val KEY_NEW_ID = "new_id"
        val NEW_VEHICLE: FormValues = mapOf("fuelType" to FuelType.E5.apiValue)
    }
}

/** Callbacks of the form, so the content can be shown without a ViewModel. */
class VehicleFormActions(
    val change: (String, String) -> Unit = { _, _ -> },
    val fuelType: (FuelType) -> Unit = {},
    val toggleFuel: (String) -> Unit = {},
    val save: () -> Unit = {},
    val reload: () -> Unit = {},
    val close: () -> Unit = {},
    val messageShown: () -> Unit = {},
)

@Composable
fun VehicleFormScreen(state: VehicleFormState, actions: VehicleFormActions) {
    val title = stringResource(if (state.isNew) R.string.vehicles_add else R.string.vehicles_edit)
    if (!state.ready) {
        DetailScaffold(title, actions.close) { padding ->
            RefreshablePage(padding, false, state.loading, state.loadError, actions.reload) {}
        }
        return
    }
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(state.message, snackbar, actions.messageShown)
    var confirmClose by rememberSaveable { mutableStateOf(false) }
    // The preselected fuels of a new vehicle are no input of the user.
    val dirty = if (state.isNew) state.values.any { (key, value) -> key !in ENGINE_CHOICE && value.isNotBlank() } else state.hasChanges
    val close = { if (dirty && !state.saving) confirmClose = true else actions.close() }
    BackHandler(enabled = dirty) { close() }
    if (confirmClose) {
        ConfirmDialog(
            stringResource(R.string.vehicles_discard_title),
            stringResource(R.string.vehicles_discard_text),
            stringResource(R.string.vehicles_discard),
            onConfirm = { confirmClose = false; actions.close() },
            onDismiss = { confirmClose = false },
            destructive = true,
            dismissLabel = stringResource(R.string.vehicles_keep_editing),
        )
    }

    FormScaffold(
        title = title,
        onClose = close,
        primaryLabel = stringResource(if (state.isNew) R.string.vehicles_create else R.string.vehicles_save),
        onPrimary = actions.save,
        busy = state.saving,
        snackbarHostState = snackbar,
        message = when {
            state.conflict -> {
                {
                    MessageBanner(
                        MessageType.WARNING,
                        state.error?.resolve().orEmpty(),
                        actionLabel = stringResource(R.string.vehicles_reload),
                        onAction = actions.reload,
                    )
                }
            }
            state.error != null -> { { MessageBanner(MessageType.ERROR, state.error.resolve()) } }
            state.reloaded -> { { MessageBanner(MessageType.INFO, stringResource(R.string.vehicles_reloaded)) } }
            else -> null
        },
    ) {
        BasicsSection(state, actions)
        EngineSection(state, actions)
        OptionalSection(FormSection.MODEL, R.string.vehicles_section_model, state) {
            TextInput(state, actions, "brand", R.string.vehicles_brand, hint = R.string.vehicles_brand_hint)
            TextInput(state, actions, "model", R.string.vehicles_model, hint = R.string.vehicles_model_hint)
            NumberInput(state, actions, "year", R.string.vehicles_year)
            DateInput(state, actions, "firstRegistration", R.string.vehicles_first_registration)
            SecondaryText(stringResource(R.string.vehicles_first_registration_hint))
            TextInput(state, actions, "vin", R.string.vehicles_vin, R.string.vehicles_vin_hint, KeyboardCapitalization.Characters)
        }
        OptionalSection(FormSection.PURCHASE, R.string.vehicles_section_purchase, state) {
            DateInput(state, actions, "purchaseDate", R.string.vehicles_purchase_date)
            NumberInput(state, actions, "purchasePrice", R.string.vehicles_purchase_price, "€", 2)
            NumberInput(state, actions, "odometerKm", R.string.vehicles_odometer, "km", hint = R.string.vehicles_odometer_hint)
            NumberInput(state, actions, "residualValue", R.string.vehicles_residual, "€", 2, R.string.vehicles_residual_hint)
        }
        OptionalSection(FormSection.INTERVALS, R.string.vehicles_section_intervals, state) {
            SecondaryText(stringResource(R.string.vehicles_intervals_hint))
            val months = stringResource(R.string.vehicles_months)
            NumberInput(state, actions, "serviceIntervalMonths", R.string.vehicles_service_months, months)
            NumberInput(state, actions, "serviceIntervalKm", R.string.vehicles_service_km, "km")
            NumberInput(state, actions, "oilIntervalMonths", R.string.vehicles_oil_months, months)
            NumberInput(state, actions, "oilIntervalKm", R.string.vehicles_oil_km, "km")
        }
        OptionalSection(FormSection.INSURANCE, R.string.vehicles_section_insurance, state) {
            SecondaryText(stringResource(R.string.vehicles_due_hint))
            TextInput(state, actions, "insuranceCompany", R.string.vehicles_insurance)
            NumberInput(state, actions, "insurancePremium", R.string.vehicles_premium, "€", 2)
            MonthInput(state, actions, "insuranceDueMonth", R.string.vehicles_insurance_due)
            NumberInput(state, actions, "taxAmount", R.string.vehicles_tax, "€", 2)
            MonthInput(state, actions, "taxDueMonth", R.string.vehicles_tax_due)
        }
        OptionalSection(FormSection.TYRES, R.string.vehicles_section_tyres, state) {
            TextInput(state, actions, "tireSizeSummer", R.string.vehicles_tyres_summer, R.string.vehicles_tyres_hint, KeyboardCapitalization.Characters)
            TextInput(
                state, actions, "tireSizeWinter", R.string.vehicles_tyres_winter,
                capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done,
            )
        }
    }
}

private val ENGINE_CHOICE = setOf("fuelType", "fuels", "defaultFuel")

@Composable
private fun BasicsSection(state: VehicleFormState, actions: VehicleFormActions) {
    SectionHeader(stringResource(R.string.vehicles_section_basics))
    TextInput(state, actions, "name", R.string.vehicles_name, R.string.vehicles_name_hint)
    TextInput(state, actions, "licensePlate", R.string.vehicles_plate, capitalization = KeyboardCapitalization.Characters)
}

@Composable
private fun EngineSection(state: VehicleFormState, actions: VehicleFormActions) {
    val type = state.values.fuelType()
    SectionHeader(stringResource(R.string.vehicles_section_engine))
    DropdownField(
        stringResource(R.string.vehicles_fuel_type),
        FuelType.entries,
        type,
        actions.fuelType,
        { stringResource(it.label) },
        error = state.fieldErrors["fuelType"]?.resolve(),
    )
    NumberInput(state, actions, "tankCapacity", type.capacityLabel, type.capacityUnit, 1)
    if (type == FuelType.PHEV) NumberInput(state, actions, "batteryCapacity", R.string.vehicles_battery, "kWh", 1)

    val catalog = state.catalog
    if (catalog != null) {
        val chosen = state.values.fuelKeys()
        // Open when the vehicle uses other fuels than its drive type suggests; that is the rare case.
        val special = remember(state.original) {
            val before = state.original.fuelKeys()
            before.isNotEmpty() && before.toSet() != catalog.defaultsFor(state.original.fuelType()).toSet()
        }
        key(FormSection.ENGINE in state.forcedOpen) {
            ExpandableSection(
                stringResource(R.string.vehicles_fuels),
                supporting = chosen.joinToString(", ") { catalog.fuel(it)?.name ?: it }.takeIf { it.isNotEmpty() },
                initiallyExpanded = special || state.fieldErrors.keys.any { it == "fuels" || it == "defaultFuel" },
            ) {
                FuelChoice(catalog, chosen, state, actions)
            }
        }
    }
    if (type == FuelType.ELECTRIC || type == FuelType.PHEV) {
        // The value of the German grid mix comes from the API, it changes with new server versions.
        val gridMix = catalog?.energies?.firstOrNull { it.key == "electricity" }?.co2Factor
        LabelledCo2(state, actions, gridMix)
    }
}

@Composable
private fun FuelChoice(catalog: FuelCatalog, chosen: List<String>, state: VehicleFormState, actions: VehicleFormActions) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val usedEnergies = chosen.mapNotNull { catalog.fuel(it)?.energy }.toSet()
    SecondaryText(stringResource(R.string.vehicles_fuels_hint))
    catalog.energies.filter { showAll || it.key in usedEnergies }.forEach { energy ->
        val fuels = catalog.fuels.filter { it.energy == energy.key }
        if (fuels.isNotEmpty()) {
            Column {
                SecondaryText(energy.name)
                MultiChoiceChips(
                    fuels.map { it.key },
                    chosen.toSet(),
                    actions.toggleFuel,
                    { key -> catalog.fuel(key)?.name ?: key },
                )
            }
        }
    }
    TextButton(onClick = { showAll = !showAll }) {
        Text(stringResource(if (showAll) R.string.vehicles_fuels_less else R.string.vehicles_fuels_more))
    }
    state.fieldErrors["fuels"]?.let { MessageBanner(MessageType.ERROR, it.resolve()) }
    if (chosen.size > 1) {
        DropdownField(
            stringResource(R.string.vehicles_default_fuel),
            chosen,
            state.values["defaultFuel"],
            { actions.change("defaultFuel", it) },
            { key -> catalog.fuel(key)?.name ?: key },
            error = state.fieldErrors["defaultFuel"]?.resolve(),
            hint = stringResource(R.string.vehicles_default_fuel_hint),
        )
    }
}

@Composable
private fun LabelledCo2(state: VehicleFormState, actions: VehicleFormActions, gridMix: Double?) = NumberField(
    stringResource(R.string.vehicles_co2),
    state.values["electricityCo2Factor"].orEmpty(),
    { actions.change("electricityCo2Factor", it) },
    unit = "kg/kWh",
    decimals = 3,
    error = state.fieldErrors["electricityCo2Factor"]?.resolve(),
    hint = if (gridMix == null) stringResource(R.string.vehicles_co2_hint)
    else stringResource(R.string.vehicles_co2_hint_value, formatNumber(gridMix, 0, 3)),
)

internal val FuelType.capacityLabel: Int
    get() = if (this == FuelType.ELECTRIC) R.string.vehicles_battery else R.string.vehicles_tank

internal val FuelType.capacityUnit: String
    get() = when (this) {
        FuelType.ELECTRIC -> "kWh"
        FuelType.CNG, FuelType.HYDROGEN -> "kg"
        else -> "l"
    }

@Composable
private fun OptionalSection(
    section: FormSection,
    title: Int,
    state: VehicleFormState,
    content: @Composable ColumnScope.() -> Unit,
) {
    val forced = section in state.forcedOpen
    // A new key resets the section, so an error inside opens it.
    key(forced) {
        ExpandableSection(stringResource(title), initiallyExpanded = forced) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s), content = content)
        }
    }
}

@Composable
private fun TextInput(
    state: VehicleFormState,
    actions: VehicleFormActions,
    field: String,
    label: Int,
    hint: Int? = null,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    imeAction: ImeAction = ImeAction.Next,
) = LabeledTextField(
    stringResource(label),
    state.values[field].orEmpty(),
    { actions.change(field, it) },
    error = state.fieldErrors[field]?.resolve(),
    hint = hint?.let { stringResource(it) },
    keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = imeAction),
)

@Composable
private fun NumberInput(
    state: VehicleFormState,
    actions: VehicleFormActions,
    field: String,
    label: Int,
    unit: String? = null,
    decimals: Int = 0,
    hint: Int? = null,
) = NumberField(
    stringResource(label),
    state.values[field].orEmpty(),
    { actions.change(field, it) },
    unit = unit,
    decimals = decimals,
    error = state.fieldErrors[field]?.resolve(),
    hint = hint?.let { stringResource(it) },
)

@Composable
private fun DateInput(state: VehicleFormState, actions: VehicleFormActions, field: String, label: Int) = DateField(
    stringResource(label),
    parseApiDate(state.values[field]),
    { actions.change(field, it.toString()) },
    error = state.fieldErrors[field]?.resolve(),
    onClear = { actions.change(field, "") },
    maxDate = todayInBerlin(),
)

@Composable
private fun MonthInput(state: VehicleFormState, actions: VehicleFormActions, field: String, label: Int) {
    val none = stringResource(R.string.vehicles_no_value)
    DropdownField(
        stringResource(label),
        listOf(0) + (1..12),
        state.values[field]?.toIntOrNull() ?: 0,
        { actions.change(field, if (it == 0) "" else it.toString()) },
        { if (it == 0) none else monthName(it) },
        error = state.fieldErrors[field]?.resolve(),
    )
}

internal fun monthName(month: Int): String =
    java.time.Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, Locale.GERMANY)
