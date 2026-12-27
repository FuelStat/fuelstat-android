package org.fuelstat.android.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ChoiceChips
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.NumberField
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.TintedIcon
import org.fuelstat.android.ui.label
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.android.ui.nav.InvitationsRoute
import org.fuelstat.android.ui.nav.OnboardingRoute
import org.fuelstat.core.api.FuelType

class OnboardingActions(
    val show: (OnboardingStep) -> Unit = {},
    val onFuelType: (FuelType) -> Unit = {},
    val onName: (String) -> Unit = {},
    val onOdometer: (String) -> Unit = {},
    val createVehicle: () -> Unit = {},
    val firstEntry: () -> Unit = {},
    val invitations: () -> Unit = {},
    val skip: () -> Unit = {},
)

/** First start without a vehicle: welcome, vehicle, first entry. "Später" leaves it at any point. */
@Composable
internal fun OnboardingScreen(container: AppContainer, nav: NavController, viewModel: OnboardingViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val vehicles by container.vehicles.active.collectAsStateWithLifecycle()
    val user by container.account.user.collectAsStateWithLifecycle()
    val leave = { nav.popBackStack(OnboardingRoute, inclusive = true); Unit }

    // Whoever already has a vehicle, e.g. after accepting an invitation, does not need this.
    LaunchedEffect(vehicles) {
        val current = viewModel.uiState.value
        if (!vehicles.isNullOrEmpty() && !current.busy && current.vehicleId == null) leave()
    }
    BackHandler(enabled = state.step == OnboardingStep.VEHICLE && !state.busy) { viewModel.show(OnboardingStep.WELCOME) }

    OnboardingContent(
        state,
        pendingInvitations = user?.pendingInvitations ?: 0,
        actions = OnboardingActions(
            show = viewModel::show,
            onFuelType = viewModel::onFuelType,
            onName = viewModel::onName,
            onOdometer = viewModel::onOdometer,
            createVehicle = viewModel::createVehicle,
            firstEntry = {
                state.vehicleId?.let {
                    nav.navigate(CaptureRoute(state.firstEntry, it)) { popUpTo<OnboardingRoute> { inclusive = true } }
                }
            },
            invitations = { nav.navigate(InvitationsRoute) },
            skip = leave,
        ),
    )
}

@Composable
fun OnboardingContent(state: OnboardingUiState, pendingInvitations: Int, actions: OnboardingActions) {
    when (state.step) {
        OnboardingStep.WELCOME -> WelcomePage(pendingInvitations, actions)
        OnboardingStep.VEHICLE -> VehiclePage(state, actions)
        OnboardingStep.READY -> ReadyPage(state, actions)
    }
}

@Composable
private fun WelcomePage(pendingInvitations: Int, actions: OnboardingActions) {
    AuthPage(stringResource(R.string.login_title), subtitle = stringResource(R.string.auth_onboarding_subtitle)) {
        if (pendingInvitations > 0) {
            SettingsGroup {
                NavigationRow(
                    pluralStringResource(R.plurals.auth_onboarding_invitations, pendingInvitations, pendingInvitations),
                    actions.invitations,
                    icon = R.drawable.ic_mail,
                    supporting = stringResource(R.string.auth_onboarding_invitations_text),
                )
            }
        }
        Step(
            1,
            stringResource(R.string.auth_onboarding_step_vehicle),
            stringResource(R.string.auth_onboarding_step_vehicle_text),
            current = true,
        )
        Step(
            2,
            stringResource(R.string.auth_onboarding_step_entry),
            stringResource(R.string.auth_onboarding_step_entry_text),
            current = false,
        )
        PrimaryButton(stringResource(R.string.auth_onboarding_step_vehicle), { actions.show(OnboardingStep.VEHICLE) })
        LaterButton(actions.skip)
    }
}

@Composable
private fun Step(number: Int, title: String, text: String, current: Boolean) {
    val scheme = MaterialTheme.colorScheme
    CardContainer {
        Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Box(
                Modifier
                    .defaultMinSize(36.dp, 36.dp)
                    .background(if (current) scheme.primary else scheme.secondaryContainer, CircleShape)
                    // The order of the steps is clear without the number.
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    number.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (current) scheme.onPrimary else scheme.onSecondaryContainer,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                SecondaryText(text)
            }
        }
    }
}

@Composable
private fun VehiclePage(state: OnboardingUiState, actions: OnboardingActions) {
    AuthPage(
        stringResource(R.string.auth_onboarding_step_vehicle),
        subtitle = stringResource(R.string.auth_onboarding_step_vehicle_text),
        onBack = { if (!state.busy) actions.show(OnboardingStep.WELCOME) },
    ) {
        if (state.error != null) MessageBanner(MessageType.ERROR, state.error.resolve())
        Text(
            stringResource(R.string.auth_onboarding_powertrain),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        ChoiceChips(FuelType.entries, state.fuelType, actions.onFuelType, { stringResource(it.label) })
        if (state.fuelTypeError != null) {
            Text(
                state.fuelTypeError.resolve(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        LabeledTextField(
            stringResource(R.string.auth_onboarding_name),
            state.name,
            actions.onName,
            error = state.nameError?.resolve(),
            hint = stringResource(R.string.auth_onboarding_name_hint),
            enabled = !state.busy,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        )
        NumberField(
            stringResource(R.string.auth_onboarding_odometer),
            state.odometer,
            actions.onOdometer,
            unit = "km",
            error = state.odometerError?.resolve(),
            hint = stringResource(R.string.auth_onboarding_optional),
            enabled = !state.busy,
            imeAction = ImeAction.Done,
            keyboardActions = KeyboardActions(onDone = { actions.createVehicle() }),
        )
        PrimaryButton(stringResource(R.string.auth_onboarding_step_vehicle), actions.createVehicle, busy = state.busy)
        LaterButton(actions.skip, enabled = !state.busy)
    }
}

@Composable
private fun ReadyPage(state: OnboardingUiState, actions: OnboardingActions) {
    AuthPage(
        stringResource(R.string.auth_onboarding_ready, state.name.trim()),
        subtitle = stringResource(R.string.auth_onboarding_ready_text),
        icon = R.drawable.ic_check_circle,
    ) {
        val charge = state.firstEntry == CaptureKind.CHARGE
        PrimaryButton(
            stringResource(if (charge) R.string.auth_onboarding_charge else R.string.auth_onboarding_fuel),
            actions.firstEntry,
            icon = if (charge) R.drawable.ic_ev_station else R.drawable.ic_local_gas_station,
        )
        LaterButton(actions.skip)
        CardContainer {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Permission(
                    R.drawable.ic_location_on,
                    stringResource(R.string.auth_onboarding_location),
                    stringResource(R.string.auth_onboarding_location_text),
                )
                Permission(
                    R.drawable.ic_notifications,
                    stringResource(R.string.auth_onboarding_notifications),
                    stringResource(R.string.auth_onboarding_notifications_text),
                )
            }
        }
    }
}

@Composable
private fun Permission(icon: Int, title: String, text: String) {
    Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        TintedIcon(icon, MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            SecondaryText(text)
        }
    }
}

@Composable
private fun LaterButton(onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(onClick, Modifier.fillMaxWidth(), enabled = enabled) { Text(stringResource(R.string.auth_onboarding_later)) }
}
