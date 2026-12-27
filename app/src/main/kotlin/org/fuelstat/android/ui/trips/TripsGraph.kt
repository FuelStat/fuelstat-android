package org.fuelstat.android.ui.trips

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.android.ui.nav.EntryDetailRoute
import org.fuelstat.android.ui.nav.TripsRoute

fun NavGraphBuilder.tripsGraph(container: AppContainer, nav: NavController) {
    composable<TripsRoute> { entry ->
        val vehicleId = entry.toRoute<TripsRoute>().vehicleId
        TripsScreen(
            viewModel = viewModel { TripsViewModel(container, vehicleId) },
            onBack = { nav.popBackStack() },
            onAdd = { nav.navigate(CaptureRoute(CaptureKind.TRIP, vehicleId)) },
            onOpen = { nav.navigate(EntryDetailRoute(vehicleId, "trip", it)) },
        )
    }
}
