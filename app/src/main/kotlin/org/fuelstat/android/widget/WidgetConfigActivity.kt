package org.fuelstat.android.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.fuelstat.android.FuelstatApplication
import org.fuelstat.android.R
import org.fuelstat.android.data.ThemeMode
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.design.NavigationRow
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SettingsGroup
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.shortcuts.EntryLinks
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.api.Vehicle
import java.time.Duration

/** Lets the user choose the vehicle of a widget, when it is added and later from the launcher. */
class WidgetConfigActivity : ComponentActivity() {
    private val container get() = (application as FuelstatApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // Leaving without a choice must not add the widget
        setResult(RESULT_CANCELED, resultIntent(widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        setContent {
            val mode by container.settings.themeMode.collectAsStateWithLifecycle()
            FuelstatTheme(if (mode == ThemeMode.SYSTEM) isSystemInDarkTheme() else mode == ThemeMode.DARK) { Content(widgetId) }
        }
    }

    @Composable
    private fun Content(widgetId: Int) {
        var state by remember { mutableStateOf<WidgetConfigState>(WidgetConfigState.Loading) }
        var attempt by remember { mutableIntStateOf(0) }
        LaunchedEffect(attempt) {
            state = WidgetConfigState.Loading
            state = if (container.sessions.awaitSession() == null) WidgetConfigState.SignedOut
            else when (val result = apiResult { container.vehicles.loadIfNeeded() }) {
                is ApiResult.Ok -> WidgetConfigState.Choice(result.value.filterNot { it.isArchived })
                is ApiResult.Failed -> WidgetConfigState.Failed(result.text)
            }
        }
        WidgetConfigContent(
            state,
            onClose = ::finish,
            onChoose = { choose(widgetId, it) },
            onRetry = { attempt++ },
            onOpenApp = {
                startActivity(EntryLinks.intent(this, null))
                finish()
            },
        )
    }

    private fun choose(widgetId: Int, vehicle: Vehicle) {
        lifecycleScope.launch {
            container.widgets.store.choose(widgetId, vehicle.id)
            container.widgets.refreshSoon(Duration.ZERO)
            VehicleWidget().updateAll(this@WidgetConfigActivity)
            setResult(RESULT_OK, resultIntent(widgetId))
            finish()
        }
    }

    private fun resultIntent(widgetId: Int) = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
}

sealed interface WidgetConfigState {
    data object Loading : WidgetConfigState
    data object SignedOut : WidgetConfigState
    data class Failed(val text: UiText) : WidgetConfigState
    data class Choice(val vehicles: List<Vehicle>) : WidgetConfigState
}

@Composable
internal fun WidgetConfigContent(
    state: WidgetConfigState,
    onClose: () -> Unit,
    onChoose: (Vehicle) -> Unit,
    onRetry: () -> Unit,
    onOpenApp: () -> Unit,
) {
    DetailScaffold(stringResource(R.string.widget_config_title), onBack = onClose) { padding ->
        val open = stringResource(R.string.widget_open_app, stringResource(R.string.app_name))
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Spacing.screen)) {
            when (state) {
                WidgetConfigState.Loading -> SkeletonList(rows = 3)
                WidgetConfigState.SignedOut ->
                    EmptyState(R.drawable.ic_person, stringResource(R.string.widget_signed_out), actionLabel = open, onAction = onOpenApp)
                is WidgetConfigState.Failed -> ErrorState(state.text.resolve(), onRetry)
                is WidgetConfigState.Choice ->
                    if (state.vehicles.isEmpty()) {
                        EmptyState(R.drawable.ic_car, stringResource(R.string.widget_no_vehicle), actionLabel = open, onAction = onOpenApp)
                    } else SettingsGroup(footer = stringResource(R.string.widget_config_hint)) {
                        state.vehicles.forEachIndexed { index, vehicle ->
                            if (index > 0) RowDivider()
                            NavigationRow(
                                vehicle.name, { onChoose(vehicle) },
                                icon = R.drawable.ic_car, supporting = vehicle.licensePlate ?: vehicle.subtitle, trailingIcon = null,
                            )
                        }
                    }
            }
        }
    }
}
