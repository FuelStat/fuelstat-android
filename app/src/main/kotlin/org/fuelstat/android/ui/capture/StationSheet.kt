package org.fuelstat.android.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import org.fuelstat.android.R
import org.fuelstat.android.design.EntryRow
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.energyColor
import org.fuelstat.core.api.ChargingStation
import org.fuelstat.core.api.FuelStation
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatNumber
import org.fuelstat.core.formatUnitPrice

/** Stations around the current position; a tap takes over name and, if known, price. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StationSheet(
    search: StationSearch,
    type: String?,
    onRetry: () -> Unit,
    onPick: (String, Double?) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) { StationList(search, type, onRetry, onPick) }
}

@Composable
internal fun StationList(search: StationSearch, type: String?, onRetry: () -> Unit, onPick: (String, Double?) -> Unit) {
    val uriHandler = LocalUriHandler.current
    LazyColumn(Modifier.fillMaxWidth().padding(horizontal = Spacing.m)) {
        item { SectionHeader(stringResource(R.string.capture_nearby)) }
        when {
            search.loading -> item { SkeletonList(Modifier.padding(bottom = Spacing.xl), rows = 4) }
            search.error != null -> item {
                Column(Modifier.padding(bottom = Spacing.xl), Arrangement.spacedBy(Spacing.xs)) {
                    MessageBanner(
                        MessageType.INFO,
                        search.error.resolve(),
                        actionLabel = if (search.canRetry) stringResource(R.string.retry) else null,
                        onAction = onRetry,
                    )
                }
            }
            search.fuel.isEmpty() && search.charging.isEmpty() -> item {
                SecondaryText(stringResource(R.string.capture_nearby_empty), Modifier.padding(bottom = Spacing.xl))
            }
        }
        items(search.fuel, key = { it.id }) { station ->
            FuelStationRow(station, type) { onPick(station.title, type?.let { station.prices[it] }) }
            RowDivider()
        }
        items(search.charging, key = { it.id }) { station ->
            ChargingStationRow(station) { onPick(station.name, null) }
            RowDivider()
        }
        if (search.source != null) {
            item {
                TextButton(
                    onClick = { search.sourceUrl?.let { runCatching { uriHandler.openUri(it) } } },
                    modifier = Modifier.padding(bottom = Spacing.m),
                ) { Text(stringResource(R.string.capture_source, search.source), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

/** Brand and street tell stations apart better than the registered name. */
internal val FuelStation.title: String
    get() = listOfNotNull(brand?.trim()?.ifEmpty { null } ?: name, street?.trim()?.ifEmpty { null }).joinToString(" ")

private fun place(vararg parts: String?): String? =
    parts.mapNotNull { it?.trim()?.ifEmpty { null } }.joinToString(", ").ifEmpty { null }

@Composable
private fun FuelStationRow(station: FuelStation, type: String?, onClick: () -> Unit) {
    val closed = stringResource(R.string.capture_station_closed).takeIf { station.isOpen == false }
    val price = type?.let { station.prices[it] }
    EntryRow(
        icon = R.drawable.ic_local_gas_station,
        color = energyColor(if (type == "diesel") "diesel" else "petrol"),
        title = station.title,
        subtitle = listOfNotNull(place(station.place), closed).joinToString(" · ").ifEmpty { null },
        amount = price?.let { formatUnitPrice(it, "l") },
        amountSupporting = station.distanceKm?.let { formatKm(it, 1) },
        onClick = onClick,
    )
}

@Composable
private fun ChargingStationRow(station: ChargingStation, onClick: () -> Unit) {
    val details = listOfNotNull(
        station.connectors.joinToString().ifEmpty { null },
        station.points?.let { stringResource(R.string.capture_charging_points, it) },
        stringResource(R.string.capture_station_out_of_order).takeIf { station.isOperational == false },
    ).joinToString(" · ")
    EntryRow(
        icon = R.drawable.ic_ev_station,
        color = energyColor("electricity"),
        title = station.name,
        subtitle = listOfNotNull(place(station.street, station.place), details.ifEmpty { null }, station.usageCost?.ifBlank { null })
            .joinToString("\n").ifEmpty { null },
        amount = station.maxKw?.let { stringResource(R.string.capture_kilowatt, formatNumber(it, 0, 1)) },
        amountSupporting = station.distanceKm?.let { formatKm(it, 1) },
        onClick = onClick,
    )
}
