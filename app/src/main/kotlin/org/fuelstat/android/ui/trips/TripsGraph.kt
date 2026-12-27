package org.fuelstat.android.ui.trips

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.Placeholder
import org.fuelstat.android.ui.nav.TripsRoute

fun NavGraphBuilder.tripsGraph(container: AppContainer, nav: NavController) {
    composable<TripsRoute> { Placeholder(nav) }
}
