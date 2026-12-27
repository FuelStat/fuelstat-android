package org.fuelstat.android.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.fuelstat.android.R

/** Small vehicle picture; without [image] a tinted placeholder with a car in the energy colour. */
@Composable
fun VehicleThumbnail(
    energyColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    image: (@Composable () -> Unit)? = null,
) {
    Box(
        modifier
            .size(size)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) image()
        else Icon(painterResource(R.drawable.ic_directions_car), null, Modifier.size(size * 0.55f), tint = energyColor)
    }
}

/** Head of a vehicle: photo with name, plate, odometer and energy; [image] should fill its slot (crop). */
@Composable
fun VehicleHero(
    name: String,
    energyColor: Color,
    modifier: Modifier = Modifier,
    plate: String? = null,
    odometer: String? = null,
    energyLabel: String? = null,
    onClick: (() -> Unit)? = null,
    image: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val onPhoto = image != null
    val textColor = if (onPhoto) OnPhotoScrim else FuelstatTheme.colors.brandDeep
    val secondaryColor = if (onPhoto) OnPhotoScrim else scheme.onSurfaceVariant
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.secondaryContainer,
    ) {
        Box(
            (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .semantics(mergeDescendants = true) {}
                .heightIn(min = if (onPhoto) 200.dp else 0.dp),
            contentAlignment = Alignment.BottomStart,
        ) {
            if (image != null) Box(Modifier.matchParentSize()) { image() }
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (onPhoto) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.4f to PhotoScrim.copy(alpha = 0.62f),
                                    1f to PhotoScrim.copy(alpha = 0.82f),
                                ),
                            ).padding(top = Spacing.xl)
                        } else {
                            Modifier
                        },
                    )
                    .padding(Spacing.m),
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!onPhoto) {
                    Icon(painterResource(R.drawable.ic_directions_car), null, Modifier.size(56.dp), tint = energyColor)
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(Spacing.xxs)) {
                    Text(name, style = MaterialTheme.typography.headlineMedium, color = textColor)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        if (plate != null) {
                            Text(plate, style = MaterialTheme.typography.bodyMedium, color = secondaryColor)
                        }
                        if (odometer != null) {
                            Text(odometer, style = MaterialTheme.typography.bodyMedium.tabular, color = secondaryColor)
                        }
                        if (energyLabel != null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(10.dp).clip(CircleShape)
                                        .background(energyColor),
                                )
                                Text(energyLabel, style = MaterialTheme.typography.bodyMedium, color = secondaryColor)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One vehicle in the [VehicleSwitcher]; [image] fills the thumbnail slot. */
data class VehicleOption(
    val id: String,
    val name: String,
    val supporting: String? = null,
    val fuelType: String? = null,
    val image: (@Composable () -> Unit)? = null,
)

/** Head button with the current vehicle; opens the sheet to choose another one or to manage vehicles. */
@Composable
fun VehicleSwitcher(
    vehicles: List<VehicleOption>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    onManage: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val current = vehicles.firstOrNull { it.id == selectedId }
    Row(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.design_vehicle_switch)) { open = true }
            .heightIn(min = 48.dp)
            .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (current != null) VehicleThumbnail(energyColor(current.fuelType), size = 36.dp, image = current.image)
        Text(
            current?.name ?: stringResource(R.string.design_vehicle_choose),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(painterResource(R.drawable.ic_expand_more), null)
    }
    if (open) {
        VehicleSwitcherSheet(
            vehicles = vehicles,
            selectedId = selectedId,
            onSelect = { open = false; onSelect(it) },
            onDismiss = { open = false },
            onManage = onManage?.let { manage -> { open = false; manage() } },
        )
    }
}

/** Modal bottom sheet of [VehicleSwitcher], also usable on its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleSwitcherSheet(
    vehicles: List<VehicleOption>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    onManage: (() -> Unit)? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) { VehicleSwitcherList(vehicles, selectedId, onSelect, onManage) }
}

@Composable
internal fun VehicleSwitcherList(
    vehicles: List<VehicleOption>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onManage: (() -> Unit)?,
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = Spacing.m)) {
        Text(
            stringResource(R.string.design_vehicle_choose),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = Spacing.m, vertical = Spacing.xs).semantics { heading() },
        )
        vehicles.forEach { vehicle ->
            val selected = vehicle.id == selectedId
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected, role = Role.RadioButton) { onSelect(vehicle.id) }
                    .heightIn(min = 64.dp)
                    .padding(horizontal = Spacing.m, vertical = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VehicleThumbnail(energyColor(vehicle.fuelType), image = vehicle.image)
                Column(Modifier.weight(1f)) {
                    Text(vehicle.name, style = MaterialTheme.typography.titleMedium)
                    if (vehicle.supporting != null) SecondaryText(vehicle.supporting)
                }
                if (selected) {
                    Icon(painterResource(R.drawable.ic_check), null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (onManage != null) {
            RowDivider(Modifier.padding(vertical = Spacing.xs))
            NavigationRow(stringResource(R.string.design_vehicle_manage), onManage, icon = R.drawable.ic_settings)
        }
    }
}
