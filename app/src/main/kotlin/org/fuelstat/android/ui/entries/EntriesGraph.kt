package org.fuelstat.android.ui.entries

import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.EntriesRoute
import org.fuelstat.android.ui.nav.EntryDetailRoute

fun NavGraphBuilder.entriesGraph(container: AppContainer, nav: NavController) {
    composable<EntriesRoute> { entry ->
        val route = entry.toRoute<EntriesRoute>()
        val viewModel = viewModel { EntriesViewModel(container, createSavedStateHandle(), route) }
        // Opened again while already on top (launchSingleTop): same ViewModel, new arguments.
        LaunchedEffect(route) { viewModel.onRoute(route) }
        EntriesScreen(container, nav, viewModel)
    }
    composable<EntryDetailRoute> { entry ->
        val route = entry.toRoute<EntryDetailRoute>()
        EntryDetailScreen(nav, viewModel { EntryDetailViewModel(container, route) })
    }
}
