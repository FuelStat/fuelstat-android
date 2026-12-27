package org.fuelstat.android.ui.capture

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.android.ui.nav.CategoriesRoute
import org.fuelstat.core.api.Vehicle

fun NavGraphBuilder.captureGraph(container: AppContainer, nav: NavController) {
    composable<CaptureRoute> { entry ->
        val route = entry.toRoute<CaptureRoute>()
        CaptureScreen(
            viewModel = viewModel { CaptureViewModel(AppCaptureGateway(container), route, createSavedStateHandle()) },
            onClose = { nav.popBackStack() },
        )
    }
    composable<CategoriesRoute> {
        CategoriesScreen(
            viewModel = viewModel { CategoriesViewModel(AppCategoriesGateway(container), createSavedStateHandle()) },
            onBack = { nav.popBackStack() },
        )
    }
}

/** The one "+" of Start and Einträge: opens the choice of what to record for the selected vehicle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureFab(container: AppContainer, nav: NavController, modifier: Modifier = Modifier) {
    val vehicle by container.vehicles.selected.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    val current = vehicle ?: return
    if (!current.canAddEntries) return
    FloatingActionButton({ open = true }, modifier, containerColor = MaterialTheme.colorScheme.primary) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.action_add_entry))
    }
    if (!open) return
    ModalBottomSheet(onDismissRequest = { open = false }) {
        CaptureChoice(current) { kind ->
            open = false
            nav.navigate(CaptureRoute(kind, current.id))
        }
    }
}

@Composable
internal fun CaptureChoice(vehicle: Vehicle, onSelect: (CaptureKind) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = Spacing.m)) {
        SectionHeader(stringResource(R.string.action_add_entry), Modifier.padding(horizontal = Spacing.m))
        SecondaryText(vehicle.name, Modifier.padding(horizontal = Spacing.m).padding(bottom = Spacing.xs))
        (vehicle.energyKinds + listOf(CaptureKind.EXPENSE, CaptureKind.ODOMETER, CaptureKind.TRIP)).forEach { kind ->
            NavigationRow(
                stringResource(kind.label),
                { onSelect(kind) },
                icon = kind.icon,
                trailingIcon = null,
            )
        }
    }
}

internal val CaptureKind.label: Int
    get() = when (this) {
        CaptureKind.FUEL -> R.string.capture_kind_fuel
        CaptureKind.CHARGE -> R.string.capture_kind_charge
        CaptureKind.EXPENSE -> R.string.capture_kind_expense
        CaptureKind.ODOMETER -> R.string.capture_kind_odometer
        CaptureKind.TRIP -> R.string.capture_kind_trip
    }

internal val CaptureKind.icon: Int
    get() = when (this) {
        CaptureKind.FUEL -> R.drawable.ic_local_gas_station
        CaptureKind.CHARGE -> R.drawable.ic_bolt
        CaptureKind.EXPENSE -> R.drawable.ic_receipt_long
        CaptureKind.ODOMETER -> R.drawable.ic_speed
        CaptureKind.TRIP -> R.drawable.ic_route
    }
