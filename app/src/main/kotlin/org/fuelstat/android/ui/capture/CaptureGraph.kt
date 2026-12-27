package org.fuelstat.android.ui.capture

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.android.ui.nav.CategoriesRoute
import org.fuelstat.android.ui.nav.Placeholder

fun NavGraphBuilder.captureGraph(container: AppContainer, nav: NavController) {
    composable<CaptureRoute> { Placeholder(nav) }
    composable<CategoriesRoute> { Placeholder(nav) }
}
