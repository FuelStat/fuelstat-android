package org.fuelstat.android.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import org.fuelstat.android.R
import org.fuelstat.android.design.EmptyState

/** Stand-in for a destination that is not built yet. */
@Composable
fun Placeholder(nav: NavController) {
    EmptyState(
        icon = R.drawable.ic_car,
        title = stringResource(R.string.coming_soon),
        actionLabel = stringResource(R.string.back),
        onAction = { nav.popBackStack() },
    )
}
