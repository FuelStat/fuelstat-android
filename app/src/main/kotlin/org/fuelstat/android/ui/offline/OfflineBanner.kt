package org.fuelstat.android.ui.offline

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.nav.OutboxRoute
import org.fuelstat.core.sync.OutboxStatus

data class OfflineBannerState(
    /** Formatted time of the oldest stored answer on screen; null while online. */
    val asOf: String? = null,
    val waiting: Int = 0,
    val failed: Int = 0,
) {
    val visible: Boolean get() = asOf != null || waiting > 0 || failed > 0
}

@Composable
private fun offlineBannerState(container: AppContainer): OfflineBannerState {
    val since by container.sessions.cacheStatus.servedFromCacheSince.collectAsStateWithLifecycle()
    val entries by container.outbox.entries.collectAsStateWithLifecycle()
    val failed = entries.orEmpty().count { it.status == OutboxStatus.FAILED }
    return OfflineBannerState(since?.let(::formatMillis), entries.orEmpty().size - failed, failed)
}

/** "Keine Verbindung. Stand von …" and the number of entries that are not on the server yet. */
@Composable
fun OfflineBanner(container: AppContainer, nav: NavController) =
    OfflineBannerContent(offlineBannerState(container), onShow = { nav.navigate(OutboxRoute) })

/** Puts [OfflineBanner] above [content]. The banner then takes the space of the status bar, not the top bar below. */
@Composable
fun OfflineBannerHost(container: AppContainer, nav: NavController, enabled: Boolean, content: @Composable () -> Unit) {
    val visible = enabled && offlineBannerState(container).visible
    Column {
        if (visible) OfflineBanner(container, nav)
        Box(
            Modifier.weight(1f)
                .then(if (visible) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier),
        ) { content() }
    }
}

@Composable
fun OfflineBannerContent(state: OfflineBannerState, onShow: () -> Unit) {
    if (!state.visible) return
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            if (state.asOf != null) {
                BannerRow(R.drawable.ic_cloud_off, stringResource(R.string.offline_banner_as_of, state.asOf))
            }
            if (state.waiting > 0) {
                BannerRow(
                    R.drawable.ic_schedule,
                    pluralStringResource(R.plurals.offline_banner_waiting, state.waiting, state.waiting),
                    onShow,
                )
            }
            if (state.failed > 0) {
                BannerRow(
                    R.drawable.ic_error,
                    pluralStringResource(R.plurals.offline_banner_failed, state.failed, state.failed),
                    onShow,
                )
            }
        }
    }
}

@Composable
private fun BannerRow(icon: Int, text: String, onClick: (() -> Unit)? = null) {
    val label = stringResource(R.string.offline_banner_show)
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (onClick == null) {
                    Modifier
                } else {
                    Modifier.clickable(onClickLabel = label, role = Role.Button, onClick = onClick).heightIn(min = 48.dp)
                },
            )
            .padding(horizontal = Spacing.m, vertical = Spacing.xs)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (onClick != null) {
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Text for the sign-out dialog when entries would be lost, else null; [count] from `container.outbox.pendingCount()`. */
@Composable
fun signOutWarning(count: Int): String? =
    if (count > 0) pluralStringResource(R.plurals.offline_sign_out_warning, count, count) else null
