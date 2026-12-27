package org.fuelstat.android.ui.offline

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.OutboxRoute
import org.fuelstat.android.ui.nav.Placeholder

fun NavGraphBuilder.offlineGraph(container: AppContainer, nav: NavController) {
    composable<OutboxRoute> { Placeholder(nav) }
}
