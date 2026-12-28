package org.fuelstat.android.ui.account

import android.os.Build
import androidx.annotation.ArrayRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.navigation.NavController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.fuelstat.android.AppContainer
import org.fuelstat.android.BuildConfig
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionState
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.Spacing
import org.fuelstat.core.ServerAddress

/** What changed in one app version, written for users. Add an entry with every release (CLAUDE.md, "Release process"). */
internal data class ReleaseNote(val version: String, @param:ArrayRes val items: Int)

internal val RELEASE_NOTES = listOf(
    ReleaseNote("0.2.1", R.array.account_notes_0_2_1),
    ReleaseNote("0.2.0", R.array.account_notes_0_2_0),
    ReleaseNote("0.1.0", R.array.account_notes_0_1_0),
)

private val KEY_SEEN = stringPreferencesKey("release_notes_seen")

/**
 * Whether to point to the notes of the running version. [seen] is the last version whose hint was closed; versions
 * before this feature stored nothing, so then only an [updated] installation gets the hint, a fresh one does not.
 */
internal fun showWhatsNew(seen: String?, current: String, updated: Boolean, noted: Collection<String>): Boolean =
    current in noted && if (seen == null) updated else seen != current

/** One-time hint after an update of the app. */
internal fun whatsNewFlow(container: AppContainer): Flow<Boolean> {
    val app = container.application
    val updated = runCatching {
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)
    return container.settings.store.data
        .map { showWhatsNew(it[KEY_SEEN], BuildConfig.VERSION_NAME, updated, RELEASE_NOTES.map(ReleaseNote::version)) }
        .distinctUntilChanged()
}

internal suspend fun AppContainer.markReleaseNotesSeen() {
    settings.store.edit { it[KEY_SEEN] = BuildConfig.VERSION_NAME }
}

/** Address of a page of the web app on the server in use. */
internal fun AppContainer.webPage(page: String): String {
    val server = (sessions.sessionState.value as? SessionState.SignedIn)?.session?.apiBaseUrl
    return ServerAddress.webPageUrl(page, server ?: ServerAddress.DEFAULT_API_BASE_URL)
}

/** For feedback: app version, Android version and device model, nothing that identifies the device. */
internal fun originText(device: String): String = "Android-App ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, $device"

@Composable
internal fun ReleaseNotesScreen(container: AppContainer, nav: NavController) {
    LaunchedEffect(Unit) { container.markReleaseNotesSeen() }
    val context = LocalContext.current
    var noBrowser by remember { mutableStateOf(false) }
    ReleaseNotesContent(noBrowser, { nav.popBackStack() }) {
        noBrowser = !context.openWebPage(container.webPage(PAGE_NEWS))
    }
}

@Composable
internal fun ReleaseNotesContent(noBrowser: Boolean, onBack: () -> Unit, onServerNews: () -> Unit) {
    ColumnScreen(stringResource(R.string.account_news_title), onBack) {
        if (noBrowser) MessageBanner(MessageType.ERROR, stringResource(R.string.account_no_browser))
        RELEASE_NOTES.forEach { note ->
            CardContainer {
                SectionHeader(stringResource(R.string.account_version, note.version))
                stringArrayResource(note.items).forEach { item ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Icon(
                            painterResource(R.drawable.ic_check), null,
                            Modifier.padding(top = 2.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(item, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        SettingsGroup {
            NavigationRow(
                stringResource(R.string.account_server_news), onServerNews,
                icon = R.drawable.ic_newspaper, supporting = stringResource(R.string.account_server_news_text),
                trailingIcon = R.drawable.ic_open_in_new,
            )
        }
    }
}
