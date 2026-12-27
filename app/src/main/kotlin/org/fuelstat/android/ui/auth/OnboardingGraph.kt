package org.fuelstat.android.ui.auth

import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.OnboardingRoute

fun NavGraphBuilder.onboardingGraph(container: AppContainer, nav: NavController) {
    composable<OnboardingRoute> {
        OnboardingScreen(container, nav, viewModel { OnboardingViewModel(container, createSavedStateHandle()) })
    }
}
