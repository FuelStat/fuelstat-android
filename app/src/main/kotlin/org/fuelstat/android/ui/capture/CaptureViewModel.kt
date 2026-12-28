package org.fuelstat.android.ui.capture

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.fuelstat.android.R
import org.fuelstat.android.data.EntryWriter
import org.fuelstat.android.data.SaveResult
import org.fuelstat.android.location.LocationResult
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.core.BERLIN
import org.fuelstat.core.FillupAmounts
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.ChargingStation
import org.fuelstat.core.api.FuelCatalog
import org.fuelstat.core.api.FuelStation
import org.fuelstat.core.api.OdometerWarning
import org.fuelstat.core.api.PartCatalog
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.changedFrom
import java.time.LocalDateTime

/** The part of the state that must survive process death. */
@Serializable
data class CaptureDraft(
    val kind: CaptureKind,
    val form: CaptureForm,
    /** Values the form started with: tells changes from untouched fields. */
    val baseline: CaptureForm,
    val editId: String? = null,
    val updatedAt: String? = null,
    /** Unit of the stored fill-up. */
    val unit: String? = null,
    /** Fill-up older than 14 days: the API only accepts the odometer. */
    val onlyOdometer: Boolean = false,
    /** ID of the new entry; stays the same when saving is repeated. */
    val newId: String = "",
)

data class StationSearch(
    val loading: Boolean = true,
    val error: UiText? = null,
    val canRetry: Boolean = true,
    val fuel: List<FuelStation> = emptyList(),
    val charging: List<ChargingStation> = emptyList(),
    val source: String? = null,
    val sourceUrl: String? = null,
)

enum class CaptureDone { SAVED, QUEUED }

data class CaptureState(
    val draft: CaptureDraft,
    val loading: Boolean = false,
    val loadError: UiText? = null,
    val vehicle: Vehicle? = null,
    val currentOdometer: Int? = null,
    val fuelCatalog: FuelCatalog? = null,
    val recentStations: List<RecentStation> = emptyList(),
    val categories: CategoryCatalog? = null,
    val categoriesError: UiText? = null,
    val parts: PartCatalog? = null,
    /** Null: unknown, then the API decides. */
    val allowedPurposes: List<TripPurpose>? = null,
    val errors: Map<CaptureField, UiText> = emptyMap(),
    /** Grows with every failed attempt, so that the screen scrolls to the first error again. */
    val attempt: Int = 0,
    val message: UiText? = null,
    val conflict: Boolean = false,
    /** Loaded again after a conflict; [message] says that the own input is still there. */
    val reloaded: Boolean = false,
    val saving: Boolean = false,
    val warnings: List<String> = emptyList(),
    val search: StationSearch? = null,
    val done: CaptureDone? = null,
) {
    val kind get() = draft.kind
    val form get() = draft.form
    val editing get() = draft.editId != null
    val dirty get() = draft.form != draft.baseline

    val fuels: List<FuelChoice>
        get() {
            val choices = vehicle?.let { fuelChoices(it, kind, fuelCatalog) }.orEmpty()
            val current = form.fuel
            // An entry keeps a grade that the vehicle no longer has
            if (current == null || choices.any { it.key == current }) return choices
            val known = fuelCatalog?.fuel(current)
            return choices + FuelChoice(current, known?.name ?: current, known?.unit ?: draft.unit ?: "l", known?.tankerkoenig)
        }

    val unit: String
        get() = fuels.firstOrNull { it.key == form.fuel }?.unit
            ?: draft.unit
            ?: if (kind == CaptureKind.CHARGE) "kwh" else "l"

    val allowsParts: Boolean get() = categories?.category(form.category)?.allowsParts == true

    /** Without the list of categories nothing is known about parts: keep them, the API decides. */
    val sendsParts: Boolean get() = categories == null || allowsParts
}

class CaptureViewModel(
    private val gateway: CaptureGateway,
    private val route: CaptureRoute,
    private val saved: SavedStateHandle,
    private val now: () -> LocalDateTime = { LocalDateTime.now(BERLIN) },
) : ViewModel() {
    private val mutable: MutableStateFlow<CaptureState>
    val state: StateFlow<CaptureState>
    private var searchJob: Job? = null
    private var savedId: String? = null

    init {
        val restored = saved.get<String>(KEY_DRAFT)?.let { runCatching { Json.decodeFromString<CaptureDraft>(it) }.getOrNull() }
        mutable = MutableStateFlow(CaptureState(restored ?: newDraft()))
        state = mutable.asStateFlow()
        load()
    }

    private fun newDraft(): CaptureDraft {
        val form = CaptureForm.empty(now())
            .copy(category = route.category, parts = route.part?.let { mapOf(it to "") }.orEmpty())
        return CaptureDraft(route.kind, form, form, newId = EntryWriter.newId())
    }

    private fun setDraft(change: (CaptureDraft) -> CaptureDraft) {
        mutable.update { it.copy(draft = change(it.draft)) }
        saved[KEY_DRAFT] = Json.encodeToString(CaptureDraft.serializer(), mutable.value.draft)
    }

    fun load() {
        // A restored draft already contains the record and the user's changes
        val needsRecord = route.editId != null && mutable.value.draft.editId == null
        mutable.update { it.copy(loading = needsRecord || it.kind.needsVehicle, loadError = null) }
        viewModelScope.launch {
            val failure = loadVehicle() ?: if (needsRecord) loadRecord(route.editId.orEmpty()) else null
            mutable.update { it.copy(loading = false, loadError = failure) }
            if (failure == null) loadExtras()
        }
    }

    /** The fuels of the vehicle decide between litres and kWh; the other forms work without the vehicle. */
    private val CaptureKind.needsVehicle get() = this == CaptureKind.FUEL || this == CaptureKind.CHARGE

    private suspend fun loadVehicle(): UiText? = when (val result = apiResult { gateway.vehicle(route.vehicleId) }) {
        is ApiResult.Failed -> result.text.takeIf { mutable.value.kind.needsVehicle }
        is ApiResult.Ok -> {
            mutable.update { it.copy(vehicle = result.value) }
            if (result.value == null && mutable.value.kind.needsVehicle) UiText(R.string.error_not_found) else null
        }
    }

    private suspend fun loadRecord(id: String): UiText? =
        (apiResult { loadRecordAs(route.kind, id) } as? ApiResult.Failed)?.text

    /** Suggestions and lists; the form is usable before they arrive and when they fail. */
    private fun loadExtras() {
        val vehicleId = route.vehicleId
        extra({ gateway.currentOdometer(vehicleId) }) { copy(currentOdometer = it) }
        when (mutable.value.kind) {
            CaptureKind.FUEL, CaptureKind.CHARGE -> {
                chooseDefaultFuel()
                extra({ gateway.fuels() }) { copy(fuelCatalog = it) }
                extra({ gateway.recentFillups(vehicleId) }) { copy(recentStations = recentStations(it, kind)) }
            }
            CaptureKind.EXPENSE -> {
                loadCategories()
                extra({ gateway.parts(vehicleId) }) { copy(parts = it) }
            }
            CaptureKind.TRIP -> extra({ gateway.allowedPurposes(vehicleId) }) { copy(allowedPurposes = it.ifEmpty { null }) }
            CaptureKind.ODOMETER -> Unit
        }
    }

    private fun <T> extra(call: suspend () -> T, apply: CaptureState.(T) -> CaptureState) {
        viewModelScope.launch {
            val result = apiResult { call() }
            if (result is ApiResult.Ok) mutable.update { it.apply(result.value) }
        }
    }

    private fun chooseDefaultFuel() {
        val state = mutable.value
        val vehicle = state.vehicle ?: return
        if (state.editing || state.form.fuel != null) return
        val fuel = defaultFuel(vehicle, fuelChoices(vehicle, state.kind, state.fuelCatalog)) ?: return
        setDraft { it.copy(form = it.form.copy(fuel = fuel), baseline = it.baseline.copy(fuel = fuel)) }
    }

    fun loadCategories() {
        mutable.update { it.copy(categoriesError = null) }
        viewModelScope.launch {
            when (val result = apiResult { gateway.categories() }) {
                is ApiResult.Failed -> mutable.update { it.copy(categoriesError = result.text) }
                is ApiResult.Ok -> {
                    mutable.update { it.copy(categories = result.value) }
                    val form = mutable.value.form
                    if (form.category == null && form.parts.isNotEmpty()) {
                        val category = categoryForPart(result.value)
                        setDraft { it.copy(form = it.form.copy(category = category), baseline = it.baseline.copy(category = category)) }
                    }
                }
            }
        }
    }

    // ---------- Input ----------

    /** Changes the form; [fields] are the inputs touched, whose errors disappear. */
    fun edit(vararg fields: CaptureField, change: (CaptureForm) -> CaptureForm) {
        setDraft { it.copy(form = change(it.form)) }
        if (fields.isNotEmpty()) mutable.update { it.copy(errors = it.errors - fields.toSet()) }
    }

    fun setAmount(field: FillupAmounts.Field, text: String) {
        val unit = mutable.value.unit
        edit(CaptureField.AMOUNT, CaptureField.TOTAL) { it.withAmount(field, text, unit) }
    }

    fun setStation(name: String, price: Double?) {
        val unit = mutable.value.unit
        edit(CaptureField.STATION) { it.withStation(name, price, unit) }
        closeSearch()
    }

    fun dismissMessage() = mutable.update { it.copy(message = null) }

    // ---------- Stations nearby ----------

    /** Called after the user tapped the search and answered the question for the permission. */
    fun searchNearby() {
        searchJob?.cancel()
        mutable.update { it.copy(search = StationSearch()) }
        searchJob = viewModelScope.launch {
            val found = when (val location = gateway.locate()) {
                is LocationResult.Found -> stationsAt(location)
                LocationResult.NoPermission -> StationSearch(error = UiText(R.string.capture_location_denied), canRetry = false)
                LocationResult.Disabled -> StationSearch(error = UiText(R.string.capture_location_disabled))
                LocationResult.NotFound -> StationSearch(error = UiText(R.string.capture_location_not_found))
            }
            mutable.update { it.copy(search = found.copy(loading = false)) }
        }
    }

    private suspend fun stationsAt(location: LocationResult.Found): StationSearch {
        val state = mutable.value
        val result = apiResult {
            if (state.kind == CaptureKind.CHARGE) {
                gateway.chargingStations(location.lat, location.lng)
                    .let { StationSearch(charging = it.stations, source = it.source, sourceUrl = it.sourceUrl) }
            } else {
                gateway.fuelStations(location.lat, location.lng, state.stationType)
                    .let { StationSearch(fuel = it.stations, source = it.source, sourceUrl = it.sourceUrl) }
            }
        }
        return when (result) {
            is ApiResult.Ok -> result.value
            is ApiResult.Failed -> {
                val code = result.cause.apiCode
                val hopeless = code == "external_quota_exceeded" || code?.endsWith("stations_not_configured") == true
                StationSearch(error = result.cause.stationText(), canRetry = !hopeless)
            }
        }
    }

    fun closeSearch() {
        searchJob?.cancel()
        mutable.update { it.copy(search = null) }
    }

    // ---------- Saving ----------

    fun save() {
        val state = mutable.value
        if (state.saving || state.done != null) return
        val missing = if (state.draft.onlyOdometer) {
            state.form.missingFields(CaptureKind.ODOMETER)
        } else {
            state.form.missingFields(state.kind)
        }
        if (missing.isNotEmpty()) {
            showErrors(missing.associateWith { missingText(it, state.kind) })
            return
        }
        mutable.update { it.copy(saving = true, errors = emptyMap(), message = null, conflict = false, reloaded = false) }
        viewModelScope.launch {
            when (val result = apiResult { send() }) {
                is ApiResult.Ok -> finish(result.value)
                is ApiResult.Failed -> fail(result)
            }
            mutable.update { it.copy(saving = false) }
        }
    }

    private suspend fun send(): SaveResult {
        val draft = mutable.value.draft
        if (draft.editId != null) return update(draft)
        return try {
            create(draft)
        } catch (e: Exception) {
            if (e.apiCode != "idempotency_key_reused") throw e
            // An earlier attempt did arrive and the form was changed since: change the stored entry instead
            val typed = draft.form
            loadRecordAs(draft.kind, draft.newId)
            edit { typed }
            update(mutable.value.draft)
        }
    }

    private suspend fun create(draft: CaptureDraft): SaveResult = with(gateway) {
        val vehicleId = route.vehicleId
        when (draft.kind) {
            CaptureKind.FUEL, CaptureKind.CHARGE ->
                createFillup(vehicleId, draft.form.toFillupPatch(draft.kind, mutable.value.unit), draft.newId)
            CaptureKind.EXPENSE, CaptureKind.ODOMETER ->
                createEntry(vehicleId, draft.form.toEntryPatch(draft.kind, mutable.value.sendsParts), draft.newId)
            CaptureKind.TRIP -> createTrip(vehicleId, draft.form.toTripPatch(), draft.newId)
        }
    }

    /** Sends only what changed, so that untouched values keep their full precision. */
    private suspend fun update(draft: CaptureDraft): SaveResult {
        val id = draft.editId.orEmpty()
        val form = draft.form
        val before = draft.baseline
        return when (draft.kind) {
            CaptureKind.FUEL, CaptureKind.CHARGE -> {
                val unit = mutable.value.unit
                val patch = if (draft.onlyOdometer) {
                    form.toOdometerPatch().changedFrom(before.toOdometerPatch())
                } else {
                    form.toFillupPatch(draft.kind, unit).changedFrom(before.toFillupPatch(draft.kind, unit))
                }
                // A new odometer value counts as real unless the request says otherwise
                if (form.odometer != before.odometer) patch.odometerEstimated = form.odometerEstimated && form.odometer.isNotEmpty()
                if (patch.isEmpty) return SaveResult.Saved(id, emptyList())
                gateway.updateFillup(id, patch, draft.updatedAt).let { SaveResult.Saved(id, it.warnings) }
            }
            CaptureKind.EXPENSE, CaptureKind.ODOMETER -> {
                val patch = form.toEntryPatch(draft.kind, mutable.value.sendsParts).changedFrom(before.toEntryPatch(draft.kind, true))
                if (patch.isEmpty) return SaveResult.Saved(id, emptyList())
                gateway.updateEntry(id, patch, draft.updatedAt).let { SaveResult.Saved(id, it.warnings) }
            }
            CaptureKind.TRIP -> {
                val patch = form.toTripPatch().changedFrom(before.toTripPatch())
                if (patch.isEmpty) return SaveResult.Saved(id, emptyList())
                gateway.updateTrip(id, patch, draft.updatedAt).let { SaveResult.Saved(id, it.warnings) }
            }
        }
    }

    private fun finish(result: SaveResult) {
        when (result) {
            SaveResult.Queued -> mutable.update { it.copy(done = CaptureDone.QUEUED) }
            is SaveResult.Saved -> {
                savedId = result.id
                if (result.warnings.isEmpty()) {
                    mutable.update { it.copy(done = CaptureDone.SAVED) }
                } else {
                    mutable.update { it.copy(warnings = result.warnings.map(OdometerWarning::message)) }
                }
            }
        }
    }

    /** "Passt so": the entry is stored already, the API only warned. */
    fun acceptWarnings() = mutable.update { it.copy(warnings = emptyList(), done = CaptureDone.SAVED) }

    /** "Bearbeiten": continues with the stored entry, so that saving again changes it instead of adding a second one. */
    fun correctAfterWarning() {
        mutable.update { it.copy(warnings = emptyList()) }
        savedId?.let(::reload)
    }

    /** Loads the stored entry again after a conflict; input that was not saved yet stays in the form. */
    fun reloadAfterConflict() {
        val own = mutable.value.draft
        val id = own.editId ?: return
        reload(id) {
            setDraft { fresh ->
                val typed = own.form.rebasedOn(fresh.form, own.baseline)
                if (!fresh.onlyOdometer) return@setDraft fresh.copy(form = typed)
                // Too old by now for anything but the odometer
                fresh.copy(form = fresh.form.copy(odometer = typed.odometer, odometerEstimated = typed.odometerEstimated))
            }
            mutable.update { it.copy(reloaded = true, message = UiText(R.string.form_reloaded)) }
        }
    }

    private fun reload(id: String, onLoaded: () -> Unit = {}) {
        mutable.update { it.copy(loading = true, message = null, conflict = false, errors = emptyMap(), loadError = null) }
        viewModelScope.launch {
            when (val result = apiResult { loadRecordAs(mutable.value.kind, id) }) {
                is ApiResult.Ok -> onLoaded()
                // Still the old state: saving again would only end in the same conflict, so offer the reload again
                is ApiResult.Failed -> mutable.update { it.copy(message = result.text, conflict = it.draft.editId != null) }
            }
            mutable.update { it.copy(loading = false) }
        }
    }

    private suspend fun loadRecordAs(kind: CaptureKind, id: String) {
        val draft = when (kind) {
            CaptureKind.FUEL, CaptureKind.CHARGE -> gateway.fillup(id).let {
                val form = it.toForm()
                val old = form.dateTime.isBefore(now().minusDays(EDIT_DAYS))
                CaptureDraft(kind.orKindOf(it), form, form, id, it.updatedAt, it.unit, old)
            }
            CaptureKind.EXPENSE, CaptureKind.ODOMETER -> gateway.entry(id).let {
                val actual = if (it.category == ODOMETER_CATEGORY) CaptureKind.ODOMETER else CaptureKind.EXPENSE
                CaptureDraft(actual, it.toForm(), it.toForm(), id, it.updatedAt)
            }
            CaptureKind.TRIP -> gateway.trip(id).let { CaptureDraft(kind, it.toForm(), it.toForm(), id, it.updatedAt) }
        }
        setDraft { draft }
    }

    private fun fail(result: ApiResult.Failed) {
        val state = mutable.value
        val field = result.cause.fieldError(state.kind)
        when {
            field != null -> showErrors(mapOf(field))
            result.cause.apiCode == "conflict" -> mutable.update { it.copy(message = result.text, conflict = true) }
            result.cause.apiCode == "fillup_edit_window_expired" -> {
                setDraft {
                    val kept = it.baseline.copy(odometer = it.form.odometer, odometerEstimated = it.form.odometerEstimated)
                    it.copy(form = kept, onlyOdometer = true)
                }
                mutable.update { it.copy(message = UiText(R.string.error_edit_window)) }
            }
            else -> mutable.update { it.copy(message = result.text) }
        }
    }

    private fun showErrors(errors: Map<CaptureField, UiText>) =
        mutable.update { it.copy(errors = errors, attempt = it.attempt + 1) }

    companion object {
        private const val KEY_DRAFT = "capture_draft"
        private const val EDIT_DAYS = 14L
    }
}

/** Value of the `type` filter and key of the price list, if Tankerkönig knows the chosen grade. */
internal val CaptureState.stationType: String? get() = fuels.firstOrNull { it.key == form.fuel }?.stationType
