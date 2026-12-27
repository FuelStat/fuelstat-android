package org.fuelstat.android.widget

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.fuelstat.android.shortcuts.canFuel
import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.VehicleStats

/** Figures of one vehicle as last delivered by the API. */
@Serializable
data class WidgetSnapshot(
    val vehicleId: String,
    val name: String,
    val canAdd: Boolean = true,
    val canFuel: Boolean = true,
    val odometerKm: Int? = null,
    /** Average consumption, or energy costs per 100 km when [metricUnit] is `eur_per_100km`. */
    val metricValue: Double? = null,
    val metricUnit: String? = null,
    val monthCost: Double? = null,
    val due: Due? = null,
    val fetchedAt: Long = 0,
) {
    @Serializable
    data class Due(val title: String, val days: Int? = null, val dueKm: Int? = null, val overdue: Boolean = false)

    val metricIsAmount: Boolean get() = metricUnit == COST_UNIT

    companion object {
        const val COST_UNIT = "eur_per_100km"
    }
}

/** What a widget shows. */
sealed interface WidgetState {
    data object Loading : WidgetState
    data object SignedOut : WidgetState
    data object NoVehicle : WidgetState

    /** Never loaded and the last attempt failed. */
    data object Failed : WidgetState

    /** [outdated]: the last attempt failed, the figures are older. */
    data class Data(val snapshot: WidgetSnapshot, val outdated: Boolean, val hideAmounts: Boolean) : WidgetState
}

internal fun snapshotOf(vehicle: Vehicle, stats: VehicleStats, costs: VehicleCosts, reminders: List<Reminder>, now: Long) =
    WidgetSnapshot(
        vehicleId = vehicle.id,
        name = vehicle.name,
        canAdd = vehicle.canAddEntries,
        canFuel = vehicle.canFuel,
        odometerKm = stats.currentOdo,
        metricValue = stats.primary?.value,
        metricUnit = stats.primary?.unit,
        monthCost = costs.currentMonth?.total,
        due = nextDue(reminders)?.let { WidgetSnapshot.Due(it.title, it.days, it.dueKm, it.status == DueStatus.OVERDUE) },
        fetchedAt = now,
    )

/** Overdue ones first, then the nearest date. Estimates do not count as a due date. */
internal fun nextDue(reminders: List<Reminder>): Reminder? = reminders
    .filter { it.kind == "due" && it.group != "estimate" && it.status != DueStatus.UNKNOWN && (it.days != null || it.dueKm != null) }
    .minWithOrNull(compareBy<Reminder>({ it.status != DueStatus.OVERDUE }, { it.days ?: Int.MAX_VALUE }))

internal fun stateOf(cache: WidgetCache, appWidgetId: Int, signedIn: Boolean, hideAmounts: Boolean): WidgetState {
    if (!signedIn) return WidgetState.SignedOut
    val snapshot = cache.snapshotFor(appWidgetId)
    return when {
        snapshot != null -> WidgetState.Data(snapshot, cache.failed, hideAmounts)
        cache.failed -> WidgetState.Failed
        cache.loaded -> WidgetState.NoVehicle
        else -> WidgetState.Loading
    }
}

/** @param choices vehicle per widget; a widget without one shows [defaultVehicle] */
data class WidgetCache(
    val snapshots: Map<String, WidgetSnapshot> = emptyMap(),
    val choices: Map<Int, String> = emptyMap(),
    val defaultVehicle: String? = null,
    val loaded: Boolean = false,
    val failed: Boolean = false,
) {
    /** The chosen vehicle, or the default one when it is gone (sold, no longer shared). */
    fun snapshotFor(appWidgetId: Int): WidgetSnapshot? = choices[appWidgetId]?.let(snapshots::get) ?: snapshots[defaultVehicle]
}

private val Context.widgetData by preferencesDataStore(name = "widgets")

/** Last answers of the API for the widgets, in the private storage of the app; removed on sign-out. */
class WidgetStore(context: Context) {
    private val store = context.applicationContext.widgetData

    val cache: Flow<WidgetCache> = store.data.map(::read)

    suspend fun choose(appWidgetId: Int, vehicleId: String) {
        store.edit { it[stringPreferencesKey("$CHOICE$appWidgetId")] = vehicleId }
    }

    suspend fun forget(appWidgetIds: List<Int>) {
        store.edit { prefs -> appWidgetIds.forEach { prefs.remove(stringPreferencesKey("$CHOICE$it")) } }
    }

    suspend fun save(snapshots: Collection<WidgetSnapshot>, defaultVehicle: String?) {
        store.edit { prefs ->
            prefs[SNAPSHOTS] = JSON.encodeToString(snapshots.toList())
            if (defaultVehicle != null) prefs[DEFAULT] = defaultVehicle else prefs.remove(DEFAULT)
            prefs[LOADED] = true
            prefs[FAILED] = false
        }
    }

    suspend fun markFailed() {
        store.edit { it[FAILED] = true }
    }

    suspend fun clearAccount() {
        store.edit { prefs ->
            val preview = prefs[PREVIEW_VERSION]
            prefs.clear()
            if (preview != null) prefs[PREVIEW_VERSION] = preview
        }
    }

    suspend fun previewVersion(): Int? = store.data.first()[PREVIEW_VERSION]

    suspend fun savePreviewVersion(version: Int) {
        store.edit { it[PREVIEW_VERSION] = version }
    }

    private fun read(prefs: Preferences) = WidgetCache(
        snapshots = prefs[SNAPSHOTS]
            ?.let { text -> runCatching { JSON.decodeFromString<List<WidgetSnapshot>>(text) }.getOrNull() }
            .orEmpty().associateBy { it.vehicleId },
        choices = prefs.asMap().entries.mapNotNull { (key, value) ->
            key.name.takeIf { it.startsWith(CHOICE) }?.removePrefix(CHOICE)?.toIntOrNull()?.let { it to value.toString() }
        }.toMap(),
        defaultVehicle = prefs[DEFAULT],
        loaded = prefs[LOADED] ?: false,
        failed = prefs[FAILED] ?: false,
    )

    private companion object {
        const val CHOICE = "vehicle_"
        val JSON = Json { ignoreUnknownKeys = true }
        val SNAPSHOTS = stringPreferencesKey("snapshots")
        val DEFAULT = stringPreferencesKey("default_vehicle")
        val LOADED = booleanPreferencesKey("loaded")
        val FAILED = booleanPreferencesKey("failed")
        val PREVIEW_VERSION = intPreferencesKey("preview_version")
    }
}
