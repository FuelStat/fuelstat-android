package org.fuelstat.android.ui.start

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.StartRoute

fun NavGraphBuilder.startGraph(container: AppContainer, nav: NavController) {
    composable<StartRoute> { StartScreen(container, nav, viewModel { StartViewModel(container) }) }
}
