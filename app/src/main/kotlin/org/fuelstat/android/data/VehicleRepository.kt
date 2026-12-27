package org.fuelstat.android.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.allVehicles
import org.fuelstat.core.api.isArchived

/**
 * Vehicles of the account and the vehicle chosen in the switcher. The choice is kept in memory only: after a
 * restart the default vehicle (first in the order of the API) is selected again (shared design, 7.2).
 */
class VehicleRepository(private val sessions: SessionRepository, scope: CoroutineScope) {
    private val mutex = Mutex()
    private val all = MutableStateFlow<List<Vehicle>?>(null)
    private val chosenId = MutableStateFlow<String?>(null)

    /** All vehicles including archived ones; null until loaded for the first time. */
    val vehicles: StateFlow<List<Vehicle>?> = all.asStateFlow()

    /** Vehicles offered by the switcher and for new entries. */
    val active: StateFlow<List<Vehicle>?> =
        all.map { list -> list?.filterNot { it.isArchived } }.stateIn(scope, SharingStarted.Eagerly, null)

    /** The vehicle shown on Start, Einträge and Statistik; null without vehicles or before loading. */
    val selected: StateFlow<Vehicle?> = combine(active, chosenId) { list, id ->
        list?.firstOrNull { it.id == id } ?: list?.firstOrNull()
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** True once the user picked a vehicle in this session (Start with fleet plan shows the list before that). */
    val hasChoice: StateFlow<Boolean> = chosenId.map { it != null }.stateIn(scope, SharingStarted.Eagerly, false)

    init {
        sessions.onSignOut {
            all.value = null
            chosenId.value = null
        }
    }

    fun select(vehicleId: String?) {
        chosenId.value = vehicleId
    }

    /** Loads the list from the API; throws [org.fuelstat.core.api.ApiException]. */
    suspend fun refresh(): List<Vehicle> = mutex.withLock {
        sessions.api().allVehicles().also { all.value = it }
    }

    suspend fun loadIfNeeded(): List<Vehicle> = all.value ?: refresh()

    fun find(vehicleId: String): Vehicle? = all.value?.firstOrNull { it.id == vehicleId }

    /** Puts a vehicle returned by create or patch into the list without loading everything again. */
    fun put(vehicle: Vehicle) = all.update { list ->
        when {
            list == null -> null
            list.any { it.id == vehicle.id } -> list.map { if (it.id == vehicle.id) vehicle else it }
            else -> list + vehicle
        }
    }

    fun remove(vehicleId: String) = all.update { list -> list?.filterNot { it.id == vehicleId } }
}
