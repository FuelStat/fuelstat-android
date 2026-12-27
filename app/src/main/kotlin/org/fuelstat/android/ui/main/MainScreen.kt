package org.fuelstat.android.ui.main

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.shortcuts.EntryLinkEffect
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.account.accountGraph
import org.fuelstat.android.ui.admin.adminGraph
import org.fuelstat.android.ui.auth.onboardingGraph
import org.fuelstat.android.ui.capture.captureGraph
import org.fuelstat.android.ui.entries.entriesGraph
import org.fuelstat.android.ui.notifications.notificationsGraph
import org.fuelstat.android.ui.offline.OfflineBannerHost
import org.fuelstat.android.ui.offline.offlineGraph
import org.fuelstat.android.ui.service.serviceGraph
import org.fuelstat.android.ui.start.startGraph
import org.fuelstat.android.ui.stats.statsGraph
import org.fuelstat.android.ui.transfer.transferGraph
import org.fuelstat.android.ui.trips.tripsGraph
import org.fuelstat.android.ui.vehicles.vehiclesGraph
import org.fuelstat.android.ui.nav.EntriesRoute
import org.fuelstat.android.ui.nav.ProfileRoute
import org.fuelstat.android.ui.nav.StartRoute
import org.fuelstat.android.ui.nav.StatsRoute
import kotlin.reflect.KClass

/** The four top-level destinations (shared design document, 7.1 and 7.7). */
private enum class Destination(
    val route: Any,
    val routeClass: KClass<*>,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
) {
    START(StartRoute, StartRoute::class, R.string.nav_start, R.drawable.ic_home),
    ENTRIES(EntriesRoute(), EntriesRoute::class, R.string.nav_entries, R.drawable.ic_list),
    STATS(StatsRoute, StatsRoute::class, R.string.nav_stats, R.drawable.ic_bar_chart),
    PROFILE(ProfileRoute, ProfileRoute::class, R.string.nav_profile, R.drawable.ic_person),
}

/**
 * Switches to one of the four areas like a tap in the navigation bar does. Pass a filtered [EntriesRoute] to
 * open Einträge with that filter; [restore] brings back the state the area was left in.
 */
fun NavController.openArea(route: Any, restore: Boolean = true) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = restore
    }
}

/**
 * Signed-in app shell: navigation bar on phones, rail on large screens; hidden on detail screens and forms.
 * Every screen brings its own top bar, so that switcher, title and actions belong to the screen.
 */
@Composable
fun MainScreen(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val current = Destination.entries.firstOrNull { backStackEntry?.destination?.hasRoute(it.routeClass) == true }
    val defaultType = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo())

    LaunchedEffect(Unit) {
        // Failures show up on the screens, which load what they need themselves.
        apiResult { container.account.refresh() }
        apiResult { container.vehicles.loadIfNeeded() }
    }

    EntryLinkEffect(container, navController)

    NavigationSuiteScaffold(
        layoutType = if (current == null) NavigationSuiteType.None else defaultType,
        navigationSuiteItems = {
            Destination.entries.forEach { destination ->
                item(
                    selected = destination == current,
                    onClick = { navController.openArea(destination.route) },
                    // The label is visible, so the icon itself needs no description.
                    icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                    label = { Text(stringResource(destination.label)) },
                )
            }
        },
    ) {
        OfflineBannerHost(container, navController, enabled = current != null) {
            NavHost(navController, startDestination = StartRoute, modifier = Modifier.fillMaxSize()) {
                accountGraph(container, navController)
                adminGraph(container, navController)
                vehiclesGraph(container, navController)
                startGraph(container, navController)
                entriesGraph(container, navController)
                captureGraph(container, navController)
                statsGraph(container, navController)
                serviceGraph(container, navController)
                tripsGraph(container, navController)
                transferGraph(container, navController)
                notificationsGraph(container, navController)
                onboardingGraph(container, navController)
                offlineGraph(container, navController)
            }
        }
    }
}
