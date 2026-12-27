package org.fuelstat.android.ui.vehicles

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.fuelstat.android.R
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.VehicleHero
import org.fuelstat.android.ui.ApiPhoto
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.energyColor
import org.fuelstat.android.ui.label
import org.fuelstat.core.api.Vehicle

/** Profil → Fahrzeuge → [vehicle]: the ways to its views (shared design, 7.2). */
@Composable
fun VehiclePageScreen(
    vehicle: Vehicle?,
    photo: String?,
    loading: Boolean,
    error: UiText?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onService: () -> Unit,
    onTrips: () -> Unit,
    onData: () -> Unit,
    onExport: () -> Unit,
) {
    DetailScaffold(vehicle?.name.orEmpty(), onBack) { padding ->
        RefreshablePage(padding, vehicle != null, loading, error, onRefresh) {
            if (vehicle == null) return@RefreshablePage
            VehicleHero(
                vehicle.subtitle ?: vehicle.name,
                vehicle.fuelType.energyColor,
                plate = vehicle.licensePlate,
                energyLabel = stringResource(vehicle.fuelType.label),
                image = photo?.let { { ApiPhoto(it, Modifier.fillMaxSize()) } },
            )
            vehicle.statusText()?.let {
                MessageBanner(MessageType.INFO, stringResource(R.string.vehicles_archived_note, it))
            }
            vehicle.ownerName?.let { SecondaryText(stringResource(R.string.vehicles_shared_by, it)) }
            SettingsGroup {
                NavigationRow(stringResource(R.string.vehicles_service), onService, icon = R.drawable.ic_build)
                NavigationRow(stringResource(R.string.vehicles_trips), onTrips, icon = R.drawable.ic_route)
                NavigationRow(stringResource(R.string.vehicles_data_title), onData, icon = R.drawable.ic_directions_car)
                // Archived vehicles are missing in the switcher, so Einträge does not lead to their export.
                if (vehicle.isArchived) {
                    NavigationRow(stringResource(R.string.vehicles_export), onExport, icon = R.drawable.ic_download)
                }
            }
        }
    }
}
