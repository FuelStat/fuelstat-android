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
import org.fuelstat.android.ui.nav.PlanRoute
import org.fuelstat.android.ui.nav.ProfileRoute
import org.fuelstat.android.ui.nav.ReleaseNotesRoute
import org.fuelstat.android.ui.nav.TwoFactorRoute

fun NavGraphBuilder.accountGraph(container: AppContainer, nav: NavController) {
    composable<ProfileRoute> { ProfileScreen(container, nav) }
    composable<AccountRoute> { AccountScreen(container, nav) }
    composable<PasswordRoute> { PasswordScreen(container, nav) }
    composable<TwoFactorRoute> { TwoFactorScreen(container, nav) }
    composable<PasskeysRoute> { PasskeysScreen(container, nav) }
    composable<DevicesRoute> { DevicesScreen(container, nav) }
    composable<AppLockRoute> { AppLockScreen(container, nav) }
    composable<PlanRoute> { PlanScreen(container, nav) }
    composable<DeleteAccountRoute> { DeleteAccountScreen(container, nav) }
    composable<AboutRoute> { AboutScreen(container, nav) }
    composable<ReleaseNotesRoute> { ReleaseNotesScreen(container, nav) }
    composable<FeedbackRoute> { FeedbackScreen(container, nav) }
    composable<LicensesRoute> { LicensesScreen(nav) }
    composable<AppearanceRoute> { AppearanceScreen(container, nav) }
}
