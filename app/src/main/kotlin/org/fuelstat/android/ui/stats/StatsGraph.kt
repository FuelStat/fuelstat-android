package org.fuelstat.android.ui.stats

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.Placeholder
import org.fuelstat.android.ui.nav.StatsRoute

fun NavGraphBuilder.statsGraph(container: AppContainer, nav: NavController) {
    composable<StatsRoute> { Placeholder(nav) }
}
