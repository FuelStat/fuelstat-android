package org.fuelstat.android.ui.offline

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.OutboxRoute

fun NavGraphBuilder.offlineGraph(container: AppContainer, nav: NavController) {
    composable<OutboxRoute> { OutboxScreen(container, nav) }
}
