package org.fuelstat.android.ui.admin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.ui.account.ColumnScreen
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.LoadingState
import org.fuelstat.android.ui.nav.AdminFeedbackRoute
import org.fuelstat.android.ui.nav.AdminRoute
import org.fuelstat.android.ui.nav.AdminUserRoute

fun NavGraphBuilder.adminGraph(container: AppContainer, nav: NavController) {
    composable<AdminRoute> { AdminOnly(container, nav) { AdminScreen(container, nav) } }
    composable<AdminUserRoute> { entry ->
        AdminOnly(container, nav) {
            AdminUserScreen(container, nav, entry.toRoute<AdminUserRoute>().userId) {
                // A new entry instead of going back, so that the list no longer shows the deleted account.
                nav.navigate(AdminRoute) { popUpTo<AdminRoute> { inclusive = true } }
            }
        }
    }
    composable<AdminFeedbackRoute> { AdminOnly(container, nav) { AdminFeedbackScreen(container, nav) } }
}

/** The API refuses everyone else anyway; this only avoids pointless requests. */
@Composable
private fun AdminOnly(container: AppContainer, nav: NavController, content: @Composable () -> Unit) {
    val user by container.account.user.collectAsStateWithLifecycle()
    when (user?.isAdmin) {
        true -> content()
        null -> LoadingState()
        false -> ColumnScreen(stringResource(R.string.admin_title), { nav.popBackStack() }) {
            ErrorState(stringResource(R.string.error_forbidden), onRetry = null)
        }
    }
}
