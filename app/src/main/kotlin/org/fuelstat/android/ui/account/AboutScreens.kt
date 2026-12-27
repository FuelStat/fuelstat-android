package org.fuelstat.android.ui.account

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.BuildConfig
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionState
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.ui.nav.LicensesRoute
import org.fuelstat.core.ServerAddress

@Composable
internal fun AboutScreen(container: AppContainer, nav: NavController) {
    val context = LocalContext.current
    var noBrowser by remember { mutableStateOf(false) }
    val server = (container.sessions.sessionState.collectAsStateWithLifecycle().value as? SessionState.SignedIn)?.session?.apiBaseUrl.orEmpty()
    AboutContent(
        ServerAddress.displayName(server), noBrowser,
        onBack = { nav.popBackStack() },
        onPage = { noBrowser = !context.openWebPage(container.webPage(it)) },
        onLicenses = { nav.navigate(LicensesRoute) },
    )
}

@Composable
internal fun AboutContent(server: String, noBrowser: Boolean, onBack: () -> Unit, onPage: (String) -> Unit, onLicenses: () -> Unit) {
    ColumnScreen(stringResource(R.string.account_about_title), onBack) {
        if (noBrowser) MessageBanner(MessageType.ERROR, stringResource(R.string.account_no_browser))
        SettingsGroup(footer = stringResource(R.string.account_legal_footer, server)) {
            listOf(
                Triple(R.string.account_imprint, R.drawable.ic_info, PAGE_IMPRINT),
                Triple(R.string.account_privacy, R.drawable.ic_shield, PAGE_PRIVACY),
                Triple(R.string.account_terms, R.drawable.ic_description, PAGE_TERMS),
            ).forEach { (title, icon, page) ->
                NavigationRow(stringResource(title), { onPage(page) }, icon = icon, trailingIcon = R.drawable.ic_open_in_new)
            }
        }
        SettingsGroup(footer = stringResource(R.string.account_version, BuildConfig.VERSION_NAME)) {
            NavigationRow(stringResource(R.string.account_licenses_title), onLicenses, icon = R.drawable.ic_gavel)
        }
    }
}

private const val APACHE = "https://www.apache.org/licenses/LICENSE-2.0"
private const val AGPL = "https://www.gnu.org/licenses/agpl-3.0.html"
private const val SOURCE = "https://github.com/FuelStat/fuelstat-android"

/** Libraries that are part of the app (gradle/libs.versions.toml, without test libraries). All are Apache 2.0. */
private val LIBRARIES = listOf(
    "Kotlin" to "JetBrains",
    "kotlinx.coroutines" to "JetBrains",
    "kotlinx.serialization" to "JetBrains",
    "OkHttp und Okio" to "Square",
    "AndroidX Core, Activity, Lifecycle, Navigation" to "The Android Open Source Project",
    "Jetpack Compose und Material 3" to "The Android Open Source Project",
    "AndroidX DataStore, Room, WorkManager" to "The Android Open Source Project",
    "AndroidX Biometric, Credentials, Browser, Glance" to "The Android Open Source Project",
    "Coil" to "Coil Contributors",
    "ZXing" to "ZXing authors",
    "Material Symbols" to "Google",
)

@Composable
internal fun LicensesScreen(nav: NavController) {
    val context = LocalContext.current
    var noBrowser by remember { mutableStateOf(false) }
    LicensesContent(noBrowser, { nav.popBackStack() }) { noBrowser = !context.openWebPage(it) }
}

@Composable
internal fun LicensesContent(noBrowser: Boolean, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val open = R.drawable.ic_open_in_new
    ColumnScreen(stringResource(R.string.account_licenses_title), onBack) {
        if (noBrowser) MessageBanner(MessageType.ERROR, stringResource(R.string.account_no_browser))
        CardContainer {
            SectionHeader(stringResource(R.string.app_name))
            SecondaryText(stringResource(R.string.account_license_app))
        }
        SettingsGroup {
            NavigationRow(stringResource(R.string.account_license_agpl), { onOpen(AGPL) }, trailingIcon = open)
            NavigationRow(stringResource(R.string.account_license_source), { onOpen(SOURCE) }, trailingIcon = open)
        }
        SettingsGroup(
            title = stringResource(R.string.account_license_libraries),
            footer = stringResource(R.string.account_license_libraries_text),
        ) {
            LIBRARIES.forEach { (name, owner) ->
                NavigationRow(
                    name, { onOpen(APACHE) },
                    supporting = stringResource(R.string.account_license_apache, owner), trailingIcon = open,
                )
            }
        }
    }
}
