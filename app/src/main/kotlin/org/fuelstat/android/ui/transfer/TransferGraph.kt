package org.fuelstat.android.ui.transfer

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.ExportRoute
import org.fuelstat.android.ui.nav.ImportRoute
import org.fuelstat.android.ui.nav.Placeholder
import org.fuelstat.android.ui.nav.ReportRoute

fun NavGraphBuilder.transferGraph(container: AppContainer, nav: NavController) {
    composable<ExportRoute> { Placeholder(nav) }
    composable<ImportRoute> { Placeholder(nav) }
    composable<ReportRoute> { Placeholder(nav) }
}
