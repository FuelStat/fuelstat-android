package org.fuelstat.android.ui.auth

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.OnboardingRoute
import org.fuelstat.android.ui.nav.Placeholder

fun NavGraphBuilder.onboardingGraph(container: AppContainer, nav: NavController) {
    composable<OnboardingRoute> { Placeholder(nav) }
}
