package org.fuelstat.android.ui.vehicles

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.InvitationsRoute
import org.fuelstat.android.ui.nav.Placeholder
import org.fuelstat.android.ui.nav.VehicleDataRoute
import org.fuelstat.android.ui.nav.VehicleFormRoute
import org.fuelstat.android.ui.nav.VehicleSharingRoute
import org.fuelstat.android.ui.nav.VehiclesRoute

fun NavGraphBuilder.vehiclesGraph(container: AppContainer, nav: NavController) {
    composable<VehiclesRoute> { Placeholder(nav) }
    composable<VehicleDataRoute> { Placeholder(nav) }
    composable<VehicleFormRoute> { Placeholder(nav) }
    composable<VehicleSharingRoute> { Placeholder(nav) }
    composable<InvitationsRoute> { Placeholder(nav) }
}
