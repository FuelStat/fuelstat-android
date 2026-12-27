package org.fuelstat.android.ui.admin

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.AdminFeedbackRoute
import org.fuelstat.android.ui.nav.AdminRoute
import org.fuelstat.android.ui.nav.AdminUserRoute
import org.fuelstat.android.ui.nav.Placeholder

fun NavGraphBuilder.adminGraph(container: AppContainer, nav: NavController) {
    composable<AdminRoute> { Placeholder(nav) }
    composable<AdminUserRoute> { Placeholder(nav) }
    composable<AdminFeedbackRoute> { Placeholder(nav) }
}
