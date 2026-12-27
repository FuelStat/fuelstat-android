package org.fuelstat.android.ui.notifications

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.MailSettingsRoute
import org.fuelstat.android.ui.nav.NotificationsRoute

fun NavGraphBuilder.notificationsGraph(container: AppContainer, nav: NavController) {
    composable<NotificationsRoute> { NotificationsScreen(container, nav) }
    composable<MailSettingsRoute> { MailSettingsScreen(container, nav) }
}
