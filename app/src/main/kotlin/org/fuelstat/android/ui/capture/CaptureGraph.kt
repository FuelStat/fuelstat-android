package org.fuelstat.android.ui.capture

import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.android.ui.nav.CategoriesRoute
import org.fuelstat.android.ui.nav.Placeholder

fun NavGraphBuilder.captureGraph(container: AppContainer, nav: NavController) {
    composable<CaptureRoute> { Placeholder(nav) }
    composable<CategoriesRoute> { Placeholder(nav) }
}

/** The one "+" of Start and Einträge: opens the choice of what to record for the selected vehicle. */
@Composable
fun CaptureFab(container: AppContainer, nav: NavController, modifier: Modifier = Modifier) {
    val vehicle by container.vehicles.selected.collectAsStateWithLifecycle()
    val current = vehicle ?: return
    if (!current.canAddEntries) return
    FloatingActionButton(onClick = { nav.navigate(CaptureRoute(CaptureKind.FUEL, current.id)) }, modifier = modifier) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.action_add_entry))
    }
}
