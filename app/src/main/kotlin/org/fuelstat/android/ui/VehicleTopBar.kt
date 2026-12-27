package org.fuelstat.android.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.VehicleOption
import org.fuelstat.android.design.VehicleSwitcher
import org.fuelstat.android.ui.main.openArea
import org.fuelstat.android.ui.nav.ProfileRoute
import org.fuelstat.android.ui.nav.VehiclesRoute
import org.fuelstat.core.api.Vehicle

/**
 * Top bar of Start, Einträge and Statistik with the vehicle switcher. Without an active vehicle it shows [title].
 *
 * `Scaffold(topBar = { VehicleTopBar(container, nav, stringResource(R.string.stats_title)) }) { … }`
 */
@Composable
fun VehicleTopBar(
    container: AppContainer,
    nav: NavController,
    title: String,
    modifier: Modifier = Modifier,
    showProfile: Boolean = false,
    /** False shows [title] although vehicles exist (Start with the list of all vehicles). */
    showSwitcher: Boolean = true,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val vehicles by container.vehicles.active.collectAsStateWithLifecycle()
    val selected by container.vehicles.selected.collectAsStateWithLifecycle()
    val user by container.account.user.collectAsStateWithLifecycle()
    VehicleTopBarContent(
        vehicles = if (showSwitcher) vehicles.orEmpty().map { it.toOption(container) } else emptyList(),
        selectedId = selected?.id,
        title = title,
        onSelect = container.vehicles::select,
        onManage = { nav.navigate(VehiclesRoute) },
        modifier = modifier,
        scrollBehavior = scrollBehavior,
        actions = {
            actions()
            if (showProfile) {
                val photo = container.photoUrl(user?.profileImageUrl)
                IconButton(onClick = { nav.openArea(ProfileRoute) }) {
                    if (photo != null) {
                        ApiPhoto(photo, Modifier.size(32.dp).clip(CircleShape), stringResource(R.string.start_profile))
                    } else {
                        Icon(painterResource(R.drawable.ic_person), stringResource(R.string.start_profile))
                    }
                }
            }
        },
    )
}

/** Stateless part of [VehicleTopBar], for previews and screenshot tests. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleTopBarContent(
    vehicles: List<VehicleOption>,
    selectedId: String?,
    title: String,
    onSelect: (String) -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            if (vehicles.isEmpty()) {
                Text(title, Modifier.semantics { heading() })
            } else {
                VehicleSwitcher(vehicles, selectedId, onSelect, onManage = onManage)
            }
        },
        modifier = modifier,
        actions = actions,
        scrollBehavior = scrollBehavior,
    )
}

/** Absolute address of a photo; null without one, and while the session ends (`api()` throws then). */
fun AppContainer.photoUrl(path: String?): String? =
    if (path.isNullOrBlank()) null else runCatching { sessions.api().resolveUrl(path) }.getOrNull()

/** Vehicle as an entry of the switcher, with photo and number plate. */
fun Vehicle.toOption(container: AppContainer): VehicleOption {
    val photo = container.photoUrl(imageUrl)
    return VehicleOption(
        id = id,
        name = name,
        supporting = licensePlate?.takeIf { it.isNotBlank() } ?: subtitle,
        fuelType = fuelType.apiValue,
        image = photo?.let { { ApiPhoto(it, Modifier.fillMaxSize()) } },
    )
}
