package org.fuelstat.android.ui.notifications

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.MailSettingsRoute
import org.fuelstat.android.ui.nav.NotificationsRoute
import org.fuelstat.android.ui.nav.Placeholder

fun NavGraphBuilder.notificationsGraph(container: AppContainer, nav: NavController) {
    composable<NotificationsRoute> { Placeholder(nav) }
    composable<MailSettingsRoute> { Placeholder(nav) }
}
