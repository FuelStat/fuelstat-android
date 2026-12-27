package org.fuelstat.android.ui.transfer

import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.ExportRoute
import org.fuelstat.android.ui.nav.ImportRoute
import org.fuelstat.android.ui.nav.ReportRoute

fun NavGraphBuilder.transferGraph(container: AppContainer, nav: NavController) {
    composable<ExportRoute> { entry ->
        val vehicleId = entry.toRoute<ExportRoute>().vehicleId
        ExportScreen(viewModel { ExportViewModel(container, vehicleId) }, onBack = { nav.popBackStack() })
    }
    composable<ImportRoute> { entry ->
        val vehicleId = entry.toRoute<ImportRoute>().vehicleId
        ImportScreen(
            viewModel { ImportViewModel(container, vehicleId, createSavedStateHandle()) },
            onBack = { nav.popBackStack() },
        )
    }
    composable<ReportRoute> { entry ->
        val route = entry.toRoute<ReportRoute>()
        ReportScreen(
            viewModel { ReportViewModel(container, route.vehicleId, route.totalCostOnly) },
            onBack = { nav.popBackStack() },
        )
    }
}
