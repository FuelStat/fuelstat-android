package org.fuelstat.android.ui.vehicles

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.ExportRoute
import org.fuelstat.android.ui.nav.InvitationsRoute
import org.fuelstat.android.ui.nav.ServiceRoute
import org.fuelstat.android.ui.nav.TripsRoute
import org.fuelstat.android.ui.nav.VehicleDataRoute
import org.fuelstat.android.ui.nav.VehicleFormRoute
import org.fuelstat.android.ui.nav.VehicleSharingRoute
import org.fuelstat.android.ui.nav.VehiclesRoute

/** Page of one vehicle below the list; only reached from there. */
@Serializable internal data class VehiclePageRoute(val vehicleId: String)

fun NavGraphBuilder.vehiclesGraph(container: AppContainer, nav: NavController) {
    composable<VehiclesRoute> {
        val vm = viewModel { VehiclesViewModel(container) }
        val state by vm.state.collectAsStateWithLifecycle()
        VehiclesScreen(
            state,
            container::photoUrl,
            onBack = { nav.popBackStack() },
            onRefresh = vm::refresh,
            onOpen = { nav.navigate(VehiclePageRoute(it.id)) },
            onAdd = { nav.navigate(VehicleFormRoute()) },
            onMove = vm::move,
            onMessageShown = vm::messageShown,
        )
    }
    composable<VehiclePageRoute> { entry ->
        val id = entry.toRoute<VehiclePageRoute>().vehicleId
        val vm = viewModel { VehicleDataViewModel(container, id, createSavedStateHandle()) }
        val state by vm.state.collectAsStateWithLifecycle()
        VehiclePageScreen(
            state.vehicle,
            state.vehicle?.let(container::photoUrl),
            state.loading,
            state.error,
            onBack = { nav.popBackStack() },
            onRefresh = vm::refresh,
            onService = { nav.navigate(ServiceRoute(id)) },
            onTrips = { nav.navigate(TripsRoute(id)) },
            onData = { nav.navigate(VehicleDataRoute(id)) },
            onExport = { nav.navigate(ExportRoute(id)) },
        )
    }
    composable<VehicleDataRoute> { entry ->
        val id = entry.toRoute<VehicleDataRoute>().vehicleId
        val vm = viewModel { VehicleDataViewModel(container, id, createSavedStateHandle()) }
        val state by vm.state.collectAsStateWithLifecycle()
        VehicleDataRouteScreen(
            vm,
            state,
            state.vehicle?.let(container::photoUrl),
            onBack = { nav.popBackStack() },
            onEdit = { nav.navigate(VehicleFormRoute(id)) },
            onSharing = { nav.navigate(VehicleSharingRoute(id)) },
            onDeleted = { nav.leaveVehicle() },
        )
    }
    composable<VehicleFormRoute> { entry ->
        val id = entry.toRoute<VehicleFormRoute>().vehicleId
        val vm = viewModel { VehicleFormViewModel(container, id, createSavedStateHandle()) }
        val state by vm.state.collectAsStateWithLifecycle()
        LaunchedEffect(state.saved) {
            val vehicle = state.saved ?: return@LaunchedEffect
            nav.popBackStack()
            // A new vehicle opens its data, where the photo can be added.
            if (id == null) nav.navigate(VehicleDataRoute(vehicle.id))
        }
        VehicleFormScreen(
            state,
            remember(vm) {
                VehicleFormActions(
                    change = vm::change,
                    fuelType = vm::changeFuelType,
                    toggleFuel = vm::toggleFuel,
                    save = vm::save,
                    reload = vm::load,
                    close = { nav.popBackStack() },
                    messageShown = vm::messageShown,
                )
            },
        )
    }
    composable<VehicleSharingRoute> { entry ->
        val id = entry.toRoute<VehicleSharingRoute>().vehicleId
        val vm = viewModel { VehicleSharingViewModel(container, id) }
        val state by vm.state.collectAsStateWithLifecycle()
        LaunchedEffect(state.left) { if (state.left) nav.leaveVehicle() }
        VehicleSharingScreen(
            state,
            remember(vm) {
                SharingActions(
                    back = { nav.popBackStack() },
                    refresh = vm::refresh,
                    invite = vm::invite,
                    withdraw = vm::withdraw,
                    changeRole = vm::changeRole,
                    remove = vm::remove,
                    leave = vm::leave,
                    messageShown = vm::messageShown,
                )
            },
        )
    }
    composable<InvitationsRoute> {
        val vm = viewModel { InvitationsViewModel(container) }
        val state by vm.state.collectAsStateWithLifecycle()
        InvitationsScreen(state, { nav.popBackStack() }, vm::refresh, vm::answer, vm::messageShown)
    }
}
