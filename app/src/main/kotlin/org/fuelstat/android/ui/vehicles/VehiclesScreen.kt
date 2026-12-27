package org.fuelstat.android.ui.vehicles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.ExpandableSection
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.VehicleThumbnail
import org.fuelstat.android.ui.ApiPhoto
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.energyColor
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehiclePatch
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.updateVehicle

data class VehiclesState(
    /** Null until loaded for the first time. */
    val vehicles: List<Vehicle>? = null,
    val loading: Boolean = true,
    val error: UiText? = null,
    val message: UiText? = null,
) {
    val active: List<Vehicle> get() = vehicles.orEmpty().filterNot { it.isArchived }
    val archived: List<Vehicle> get() = vehicles.orEmpty().filter { it.isArchived }

    /** Shared vehicles always follow the own ones, so only own vehicles can be moved. */
    val movable: List<Vehicle> get() = active.filter { it.role == VehicleRole.OWNER }
}

/** [list] with the vehicles named in [order] rearranged on the places they occupy together. */
internal fun arrange(list: List<Vehicle>, order: List<String>): List<Vehicle> {
    val sorted = order.mapNotNull { id -> list.firstOrNull { it.id == id } }.iterator()
    return list.map { if (it.id in order) sorted.next() else it }
}

class VehiclesViewModel(private val container: AppContainer) : ViewModel() {
    private val local = MutableStateFlow(VehiclesState())

    /** Order shown while it is being saved. */
    private val pendingOrder = MutableStateFlow<List<String>?>(null)
    private val saving = Mutex()

    val state: StateFlow<VehiclesState> =
        combine(local, container.vehicles.vehicles, pendingOrder) { state, vehicles, order ->
            state.copy(vehicles = if (vehicles != null && order != null) arrange(vehicles, order) else vehicles)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, VehiclesState(container.vehicles.vehicles.value))

    init {
        refresh()
        viewModelScope.launch { container.changes.version.drop(1).collect { refresh() } }
    }

    fun refresh() {
        viewModelScope.launch {
            local.update { it.copy(loading = true) }
            val result = apiResult { container.vehicles.refresh() }
            local.update { it.copy(loading = false, error = (result as? ApiResult.Failed)?.text) }
        }
    }

    fun messageShown() = local.update { it.copy(message = null) }

    fun move(vehicleId: String, up: Boolean) {
        val ids = state.value.movable.map { it.id }.toMutableList()
        val from = ids.indexOf(vehicleId)
        val to = if (up) from - 1 else from + 1
        if (from < 0 || to !in ids.indices) return
        ids[from] = ids[to].also { ids[to] = ids[from] }
        pendingOrder.value = ids
        viewModelScope.launch {
            // One after the other: a second tap must not overtake the requests of the first one.
            saving.withLock { if (pendingOrder.value == ids) save(ids) }
        }
    }

    private suspend fun save(order: List<String>) {
        val result = apiResult {
            val archived = state.value.archived.filter { it.role == VehicleRole.OWNER }.map { it.id }
            (order + archived).forEachIndexed { index, id ->
                if (container.vehicles.find(id)?.sortOrder != index) {
                    val changed = VehiclePatch().apply { sortOrder = index }
                    container.vehicles.put(container.sessions.api().updateVehicle(id, changed))
                }
            }
        }
        if (result is ApiResult.Failed) local.update { it.copy(message = result.text) }
        // Loads the stored order, also after a failure in the middle.
        apiResult { container.vehicles.refresh() }
        pendingOrder.compareAndSet(order, null)
        container.changes.notifyChanged()
    }
}

@Composable
fun VehiclesScreen(
    state: VehiclesState,
    photoUrl: (Vehicle) -> String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpen: (Vehicle) -> Unit,
    onAdd: () -> Unit,
    onMove: (String, up: Boolean) -> Unit,
    onMessageShown: () -> Unit,
    initiallySorting: Boolean = false,
) {
    val snackbar = remember { SnackbarHostState() }
    MessageEffect(state.message, snackbar, onMessageShown)
    var sortMode by rememberSaveable { mutableStateOf(initiallySorting) }
    val canSort = state.movable.size > 1
    val sorting = sortMode && canSort

    DetailScaffold(
        stringResource(R.string.vehicles_title),
        onBack,
        snackbarHostState = snackbar,
        actions = {
            if (canSort) {
                if (sorting) {
                    TextButton(onClick = { sortMode = false }) { Text(stringResource(R.string.vehicles_sort_done)) }
                } else {
                    // An icon, because the label leaves no room for the title with a large font.
                    IconButton(onClick = { sortMode = true }) {
                        Icon(painterResource(R.drawable.ic_swap_vert), stringResource(R.string.vehicles_sort))
                    }
                }
            }
        },
    ) { padding ->
        if (state.vehicles?.isEmpty() == true && state.error == null) {
            EmptyState(
                R.drawable.ic_directions_car,
                stringResource(R.string.vehicles_empty_title),
                Modifier.fillMaxSize().padding(padding),
                text = stringResource(R.string.vehicles_empty_text),
                actionLabel = stringResource(R.string.vehicles_add),
                onAction = onAdd,
            )
            return@DetailScaffold
        }
        RefreshablePage(padding, state.vehicles != null, state.loading, state.error, onRefresh) {
            if (sorting) SecondaryText(stringResource(R.string.vehicles_sort_hint))
            if (state.active.isNotEmpty()) {
                CardContainer {
                    state.active.forEachIndexed { index, vehicle ->
                        if (index > 0) RowDivider()
                        val position = state.movable.indexOf(vehicle)
                        VehicleRow(
                            vehicle,
                            photoUrl(vehicle),
                            isDefault = index == 0,
                            onClick = if (sorting) null else ({ onOpen(vehicle) }),
                        ) {
                            if (sorting && position >= 0) {
                                MoveButton(R.drawable.ic_arrow_upward, R.string.vehicles_move_up, vehicle, position > 0) {
                                    onMove(vehicle.id, true)
                                }
                                MoveButton(
                                    R.drawable.ic_arrow_downward,
                                    R.string.vehicles_move_down,
                                    vehicle,
                                    position < state.movable.lastIndex,
                                ) { onMove(vehicle.id, false) }
                            }
                        }
                    }
                }
            } else if (state.archived.isNotEmpty()) {
                SecondaryText(stringResource(R.string.vehicles_no_active))
            }
            if (!sorting) {
                PrimaryButton(stringResource(R.string.vehicles_add), onAdd, icon = R.drawable.ic_add)
                if (state.archived.isNotEmpty()) {
                    ExpandableSection(
                        stringResource(R.string.vehicles_archive, state.archived.size),
                        initiallyExpanded = state.active.isEmpty(),
                    ) {
                        SecondaryText(stringResource(R.string.vehicles_archive_hint))
                        CardContainer {
                            state.archived.forEachIndexed { index, vehicle ->
                                if (index > 0) RowDivider()
                                VehicleRow(vehicle, photoUrl(vehicle), isDefault = false, onClick = { onOpen(vehicle) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoveButton(icon: Int, label: Int, vehicle: Vehicle, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick, enabled = enabled) {
        Icon(painterResource(icon), stringResource(label, vehicle.name))
    }
}

@Composable
private fun VehicleRow(
    vehicle: Vehicle,
    photo: String?,
    isDefault: Boolean,
    onClick: (() -> Unit)?,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 72.dp)
            .padding(vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VehicleThumbnail(
            vehicle.fuelType.energyColor,
            size = 56.dp,
            image = photo?.let { { ApiPhoto(it, Modifier.fillMaxSize()) } },
        )
        Column(Modifier.weight(1f)) {
            Text(vehicle.name, style = MaterialTheme.typography.titleMedium)
            val details = listOfNotNull(vehicle.licensePlate, vehicle.subtitle).joinToString(" · ")
            if (details.isNotEmpty()) SecondaryText(details)
            val note = vehicle.statusText()
                ?: vehicle.ownerName?.let { stringResource(R.string.vehicles_shared_by, it) }
                ?: if (isDefault) stringResource(R.string.vehicles_default) else null
            if (note != null) {
                Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        trailing?.invoke()
        if (onClick != null) {
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
