package org.fuelstat.android.ui.account

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.fuelstat.android.AppContainer
import org.fuelstat.android.ui.nav.AboutRoute
import org.fuelstat.android.ui.nav.AccountRoute
import org.fuelstat.android.ui.nav.AppLockRoute
import org.fuelstat.android.ui.nav.AppearanceRoute
import org.fuelstat.android.ui.nav.DeleteAccountRoute
import org.fuelstat.android.ui.nav.DevicesRoute
import org.fuelstat.android.ui.nav.FeedbackRoute
import org.fuelstat.android.ui.nav.LicensesRoute
import org.fuelstat.android.ui.nav.PasskeysRoute
import org.fuelstat.android.ui.nav.PasswordRoute
import org.fuelstat.android.ui.nav.Placeholder
import org.fuelstat.android.ui.nav.PlanRoute
import org.fuelstat.android.ui.nav.ProfileRoute
import org.fuelstat.android.ui.nav.ReleaseNotesRoute
import org.fuelstat.android.ui.nav.TwoFactorRoute

fun NavGraphBuilder.accountGraph(container: AppContainer, nav: NavController) {
    composable<ProfileRoute> { Placeholder(nav) }
    composable<AccountRoute> { Placeholder(nav) }
    composable<PasswordRoute> { Placeholder(nav) }
    composable<TwoFactorRoute> { Placeholder(nav) }
    composable<PasskeysRoute> { Placeholder(nav) }
    composable<DevicesRoute> { Placeholder(nav) }
    composable<AppLockRoute> { Placeholder(nav) }
    composable<PlanRoute> { Placeholder(nav) }
    composable<DeleteAccountRoute> { Placeholder(nav) }
    composable<AboutRoute> { Placeholder(nav) }
    composable<ReleaseNotesRoute> { Placeholder(nav) }
    composable<FeedbackRoute> { Placeholder(nav) }
    composable<LicensesRoute> { Placeholder(nav) }
    composable<AppearanceRoute> { Placeholder(nav) }
}
