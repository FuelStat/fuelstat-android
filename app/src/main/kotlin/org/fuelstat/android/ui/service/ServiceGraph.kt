package org.fuelstat.android.ui.service

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.android.ui.nav.EntryDetailRoute
import org.fuelstat.android.ui.nav.ServiceRoute

fun NavGraphBuilder.serviceGraph(container: AppContainer, nav: NavController) {
    composable<ServiceRoute> { entry ->
        val vehicleId = entry.toRoute<ServiceRoute>().vehicleId
        ServiceScreen(
            viewModel = viewModel { ServiceViewModel(container, vehicleId) },
            onBack = { nav.popBackStack() },
            onCapture = { category, part ->
                nav.navigate(CaptureRoute(CaptureKind.EXPENSE, vehicleId, category = category, part = part))
            },
            onOpenEntry = { nav.navigate(EntryDetailRoute(vehicleId, "entry", it)) },
        )
    }
}
