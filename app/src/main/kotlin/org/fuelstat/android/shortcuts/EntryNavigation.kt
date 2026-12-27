package org.fuelstat.android.shortcuts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.flow.first
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.main.openArea
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.android.ui.nav.EntriesRoute
import org.fuelstat.android.ui.nav.ServiceRoute
import org.fuelstat.android.ui.nav.StartRoute
import org.fuelstat.core.EntryLinkKind
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Vehicle

/** Opens the screen a shortcut, tile, widget or notification asked for. Mail links stay in `pendingLink`. */
@Composable
fun EntryLinkEffect(container: AppContainer, nav: NavController) {
    val link by container.pendingLink.collectAsStateWithLifecycle()
    LaunchedEffect(link) {
        val target = link?.let(EntryLinks::target) ?: return@LaunchedEffect
        // Navigation is possible only after the NavHost has set its graph
        nav.currentBackStackEntryFlow.first()
        apiResult { container.vehicles.loadIfNeeded() }
        nav.open(container, target)
        // Last, because the new value restarts this effect
        container.pendingLink.compareAndSet(link, null)
    }
}

private fun NavController.open(container: AppContainer, target: EntryTarget) {
    val vehicles = container.vehicles
    val id = when (target) {
        is EntryTarget.Capture -> target.vehicleId ?: vehicles.selected.value?.id
        is EntryTarget.MissingOdometer -> target.vehicleId
        is EntryTarget.Service -> target.vehicleId
        is EntryTarget.VehicleOverview -> target.vehicleId
    }
    val vehicle = id?.let(vehicles::find)
    // The list is loaded but does not contain the vehicle: deleted, no longer shared or from another account
    if (id == null || (vehicle == null && vehicles.vehicles.value != null)) return openArea(StartRoute, restore = false)
    if (vehicle?.isArchived != true) vehicles.select(id)
    when (target) {
        is EntryTarget.Capture ->
            if (vehicle?.canAddEntries == false) openArea(StartRoute, restore = false)
            else navigate(CaptureRoute(captureKind(target.kind, vehicle), id))
        is EntryTarget.MissingOdometer -> openArea(EntriesRoute(missingOdometer = true), restore = false)
        is EntryTarget.Service -> navigate(ServiceRoute(id)) { launchSingleTop = true }
        is EntryTarget.VehicleOverview -> openArea(StartRoute, restore = false)
    }
}

internal fun captureKind(kind: EntryLinkKind?, vehicle: Vehicle?): CaptureKind = when (kind) {
    EntryLinkKind.FUEL -> CaptureKind.FUEL
    EntryLinkKind.CHARGE -> CaptureKind.CHARGE
    EntryLinkKind.EXPENSE -> CaptureKind.EXPENSE
    EntryLinkKind.ODOMETER -> CaptureKind.ODOMETER
    EntryLinkKind.TRIP -> CaptureKind.TRIP
    null -> if (vehicle != null && !vehicle.canFuel) CaptureKind.CHARGE else CaptureKind.FUEL
}

/** Every vehicle takes fuel except a purely electric one. */
val Vehicle.canFuel: Boolean get() = fuelType != FuelType.ELECTRIC

val Vehicle.canCharge: Boolean
    get() = fuelType == FuelType.ELECTRIC || fuelType == FuelType.PHEV || "electricity" in fuels
