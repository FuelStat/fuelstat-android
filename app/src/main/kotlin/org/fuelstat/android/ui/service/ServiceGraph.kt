package org.fuelstat.android.ui.service

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.Placeholder
import org.fuelstat.android.ui.nav.ServiceRoute

fun NavGraphBuilder.serviceGraph(container: AppContainer, nav: NavController) {
    composable<ServiceRoute> { Placeholder(nav) }
}
