package org.fuelstat.android.ui.entries

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.EntriesRoute
import org.fuelstat.android.ui.nav.EntryDetailRoute
import org.fuelstat.android.ui.nav.Placeholder

fun NavGraphBuilder.entriesGraph(container: AppContainer, nav: NavController) {
    composable<EntriesRoute> { Placeholder(nav) }
    composable<EntryDetailRoute> { Placeholder(nav) }
}
