package org.fuelstat.android.ui.vehicles

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FormMaxWidth
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.main.openArea
import org.fuelstat.android.ui.nav.StartRoute
import org.fuelstat.android.ui.nav.VehiclesRoute
import org.fuelstat.android.ui.toUiText
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.VehicleStatus
import org.fuelstat.core.formatDate

/** Absolute address of the photo, or null without a photo or session. */
internal fun AppContainer.photoUrl(vehicle: Vehicle): String? = vehicle.imageUrl?.let { path ->
    try {
        sessions.api().resolveUrl(path)
    } catch (_: ApiException) {
        null // Signed out while the screen is still visible.
    }
}

@get:StringRes
internal val VehicleRole.label: Int
    get() = when (this) {
        VehicleRole.OWNER -> R.string.vehicles_role_owner
        VehicleRole.EDITOR -> R.string.vehicles_role_editor
        VehicleRole.VIEWER -> R.string.vehicles_role_viewer
    }

/** "Verkauft am 12.03.2026" and the like; null for active vehicles. */
@Composable
internal fun Vehicle.statusText(): String? = when (status) {
    VehicleStatus.ACTIVE -> null
    VehicleStatus.SOLD -> saleDate
        ?.let { stringResource(R.string.vehicles_status_sold_on, formatDate(it.take(10))) }
        ?: stringResource(R.string.vehicles_status_sold)
    VehicleStatus.DECOMMISSIONED -> {
        val from = decommissionedFrom?.take(10)
        val until = decommissionedUntil?.take(10)
        when {
            from != null && until != null ->
                stringResource(R.string.vehicles_status_parked_range, formatDate(from), formatDate(until))
            from != null -> stringResource(R.string.vehicles_status_parked_from, formatDate(from))
            else -> stringResource(R.string.vehicles_status_parked)
        }
    }
}

/** Sharing errors come without a text of the API. */
internal fun Throwable.toSharingText(): UiText = when (apiCode) {
    "invalid_email" -> UiText(R.string.vehicles_error_invalid_email)
    "cannot_invite_self" -> UiText(R.string.vehicles_error_invite_self)
    "already_member" -> UiText(R.string.vehicles_error_already_member)
    "member_limit_reached" -> UiText(R.string.vehicles_error_member_limit)
    "too_many_invitations" -> UiText(R.string.vehicles_error_too_many_invitations)
    "invitation_not_found" -> UiText(R.string.vehicles_error_invitation_not_found)
    "invitation_expired" -> UiText(R.string.vehicles_error_invitation_expired)
    "member_not_found" -> UiText(R.string.vehicles_error_member_not_found)
    "owner_cannot_leave" -> UiText(R.string.vehicles_error_owner_cannot_leave)
    else -> toUiText()
}

/** Shows [message] once as a snackbar. */
@Composable
internal fun MessageEffect(message: UiText?, host: SnackbarHostState, onShown: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(message) {
        if (message != null) {
            // Reported first: a rotation while the snackbar is visible must not show it again.
            val text = message.resolve(context)
            onShown()
            host.showSnackbar(text)
        }
    }
}

/**
 * Scrolling page with pull to refresh and the states loading, error and content. Old data stays visible when a
 * refresh fails; the error then stands above it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RefreshablePage(
    padding: PaddingValues,
    hasData: Boolean,
    loading: Boolean,
    error: UiText?,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = loading && hasData,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize().padding(padding),
    ) {
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = FormMaxWidth).fillMaxWidth().padding(Spacing.m),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                when {
                    hasData -> {
                        if (error != null) {
                            MessageBanner(
                                MessageType.ERROR,
                                error.resolve(),
                                actionLabel = stringResource(R.string.retry),
                                onAction = onRefresh,
                            )
                        }
                        content()
                    }
                    error != null -> ErrorState(error.resolve(), onRefresh)
                    else -> SkeletonList()
                }
            }
        }
    }
}

/** After deleting or leaving a vehicle every screen about it is gone from the back stack. */
internal fun NavController.leaveVehicle() {
    if (!popBackStack(VehiclesRoute, inclusive = false)) openArea(StartRoute, restore = false)
}
