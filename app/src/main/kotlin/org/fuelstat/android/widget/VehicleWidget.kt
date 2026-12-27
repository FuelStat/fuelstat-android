package org.fuelstat.android.widget

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.fuelstat.android.FuelstatApplication
import org.fuelstat.android.R
import org.fuelstat.android.data.SessionState
import org.fuelstat.android.design.DarkColors
import org.fuelstat.android.design.DarkFuelstatColors
import org.fuelstat.android.design.LightColors
import org.fuelstat.android.design.LightFuelstatColors
import org.fuelstat.android.shortcuts.EntryLinks
import org.fuelstat.core.NO_VALUE
import org.fuelstat.core.formatConsumption
import org.fuelstat.core.formatDateTime
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatEuroPer100Km
import org.fuelstat.core.formatKm
import java.time.Duration
import java.time.Instant

/** Brand colours in light and dark; dynamic colour is off as in the app (docs/design.md). */
private object WidgetColors {
    val card = pair(LightColors.surfaceContainerLow, DarkColors.surfaceContainerLow)
    val tint = pair(LightColors.secondaryContainer, DarkColors.secondaryContainer)
    val text = pair(LightColors.onSurface, DarkColors.onSurface)
    val secondary = pair(LightColors.onSurfaceVariant, DarkColors.onSurfaceVariant)
    val brand = pair(LightColors.primary, DarkColors.primary)
    val onBrand = pair(LightColors.onPrimary, DarkColors.onPrimary)
    val overdue = pair(LightFuelstatColors.statusOverdue, DarkFuelstatColors.statusOverdue)

    private fun pair(day: Color, night: Color): ColorProvider = ColorProvider(day = day, night = night)
}

private val SMALL = DpSize(110.dp, 48.dp)

/** Too low for the figures: name, button and due date. */
private val COMPACT = DpSize(230.dp, 110.dp)
private val MEDIUM = DpSize(230.dp, 150.dp)
private val LARGE = DpSize(230.dp, 200.dp)

/** One widget for all sizes; shows only what [WidgetStore] holds. */
class VehicleWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, COMPACT, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as FuelstatApplication).container
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        container.sessions.awaitSession()
        val initial = container.widgets.store.cache.first()
        val initialHide = container.settings.hideAmounts.first()
        val hideAmounts = container.settings.hideAmounts
        provideContent {
            val session by container.sessions.sessionState.collectAsState()
            val cache by container.widgets.store.cache.collectAsState(initial)
            val hide by hideAmounts.collectAsState(initialHide)
            WidgetContent(stateOf(cache, appWidgetId, session is SessionState.SignedIn, hide))
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val sample = WidgetSnapshot(
            vehicleId = "preview",
            name = context.getString(R.string.widget_sample_vehicle),
            odometerKm = 84_312,
            metricValue = 6.4,
            metricUnit = "l",
            monthCost = 182.4,
            due = WidgetSnapshot.Due(context.getString(R.string.widget_sample_due), days = 12),
            fetchedAt = System.currentTimeMillis(),
        )
        provideContent { WidgetContent(WidgetState.Data(sample, outdated = false, hideAmounts = false)) }
    }
}

class VehicleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VehicleWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        widgets(context).run {
            schedulePeriodic()
            refreshSoon(Duration.ZERO)
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        widgets(context).cancelPeriodic()
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val container = (context.applicationContext as FuelstatApplication).container
        container.scope.launch { container.widgets.store.forget(appWidgetIds.toList()) }
    }

    private fun widgets(context: Context) = (context.applicationContext as FuelstatApplication).container.widgets
}

@Composable
internal fun WidgetContent(state: WidgetState) {
    val context = LocalContext.current
    val size = LocalSize.current
    val link = (state as? WidgetState.Data)?.let { EntryLinks.vehicle(it.snapshot.vehicleId) }
    val small = size.width < COMPACT.width || size.height < COMPACT.height
    Box(
        GlanceModifier.fillMaxSize().appWidgetBackground().background(WidgetColors.card).cornerRadius(20.dp)
            .clickable(actionStartActivity(EntryLinks.intent(context, link)))
            .padding(horizontal = if (small) 12.dp else 16.dp, vertical = if (small) 8.dp else 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        when (state) {
            WidgetState.Loading -> Message(R.string.loading)
            WidgetState.SignedOut -> Message(R.string.widget_signed_out)
            WidgetState.NoVehicle -> Message(R.string.widget_no_vehicle)
            WidgetState.Failed -> Message(R.string.widget_failed)
            is WidgetState.Data ->
                if (small) SmallContent(state.snapshot) else LargeContent(state, size)
        }
    }
}

@Composable
private fun Message(@StringRes text: Int) {
    Text(LocalContext.current.getString(text), style = TextStyle(color = WidgetColors.text, fontSize = 14.sp), maxLines = 4)
}

@Composable
private fun SmallContent(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    val link = EntryLinks.intent(context, EntryLinks.service(snapshot.vehicleId))
    Column(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(link))) {
        Text(snapshot.name, style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp), maxLines = 1)
        val due = snapshot.due
        if (due == null) {
            Text(context.getString(R.string.widget_no_due), style = TextStyle(color = WidgetColors.text, fontSize = 14.sp), maxLines = 2)
        } else {
            Text(due.title, style = TextStyle(color = WidgetColors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            Text(dueText(context, due), style = TextStyle(color = dueColor(due), fontSize = 14.sp), maxLines = 1)
        }
    }
}

@Composable
private fun LargeContent(state: WidgetState.Data, size: DpSize) {
    val context = LocalContext.current
    val snapshot = state.snapshot
    val metric = metricText(snapshot)
    val showMetric = !(state.hideAmounts && snapshot.metricIsAmount)
    val metricLabel = if (snapshot.metricIsAmount) R.string.widget_energy_cost else R.string.widget_consumption
    Column(GlanceModifier.fillMaxSize()) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    snapshot.name,
                    style = TextStyle(color = WidgetColors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(asOf(context, state), style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp), maxLines = 1)
            }
            if (snapshot.canAdd) {
                Spacer(GlanceModifier.width(8.dp))
                CaptureButton(snapshot)
            }
        }
        if (size.height >= MEDIUM.height) Spacer(GlanceModifier.height(8.dp))
        if (size.height >= LARGE.height) {
            Figure(R.drawable.ic_speed, R.string.widget_odometer, formatKm(snapshot.odometerKm))
            if (showMetric) Figure(R.drawable.ic_trending_up, metricLabel, metric)
            if (!state.hideAmounts) Figure(R.drawable.ic_payments, R.string.widget_month, formatEuro(snapshot.monthCost))
        } else if (size.height >= MEDIUM.height) {
            Row(GlanceModifier.fillMaxWidth()) {
                // Two figures fit next to each other; the amounts of the month come with the large size
                Tile(R.string.widget_odometer, formatKm(snapshot.odometerKm), GlanceModifier.defaultWeight())
                if (showMetric) Tile(metricLabel, metric, GlanceModifier.defaultWeight())
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        DueRow(snapshot)
    }
}

@Composable
private fun CaptureButton(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    val label = context.getString(if (snapshot.canFuel) R.string.shortcut_fuel else R.string.shortcut_charge)
    val link = EntryLinks.intent(context, EntryLinks.capture(null, snapshot.vehicleId))
    Box(
        GlanceModifier.size(48.dp).cornerRadius(24.dp).background(WidgetColors.brand)
            .clickable(actionStartActivity(link))
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Symbol(if (snapshot.canFuel) R.drawable.ic_local_gas_station else R.drawable.ic_ev_station, WidgetColors.onBrand, 24)
    }
}

@Composable
private fun Tile(@StringRes label: Int, value: String, modifier: GlanceModifier) {
    val context = LocalContext.current
    Column(modifier.semantics { contentDescription = spoken(context, label, value) }) {
        Text(context.getString(label), style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp), maxLines = 1)
        Text(value, style = TextStyle(color = WidgetColors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

@Composable
private fun Figure(@DrawableRes icon: Int, @StringRes label: Int, value: String) {
    val context = LocalContext.current
    Row(
        GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).semantics { contentDescription = spoken(context, label, value) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Symbol(icon, WidgetColors.brand, 20)
        Spacer(GlanceModifier.width(8.dp))
        Text(
            context.getString(label),
            GlanceModifier.defaultWeight(),
            style = TextStyle(color = WidgetColors.secondary, fontSize = 14.sp),
            maxLines = 1,
        )
        Text(value, style = TextStyle(color = WidgetColors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

@Composable
private fun DueRow(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    val due = snapshot.due
    Row(
        GlanceModifier.fillMaxWidth().background(WidgetColors.tint).cornerRadius(14.dp).padding(horizontal = 12.dp, vertical = 6.dp)
            .clickable(actionStartActivity(EntryLinks.intent(context, EntryLinks.service(snapshot.vehicleId)))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Symbol(R.drawable.ic_calendar_month, WidgetColors.brand, 20)
        Spacer(GlanceModifier.width(8.dp))
        Text(
            due?.title ?: context.getString(R.string.widget_no_due),
            GlanceModifier.defaultWeight(),
            style = TextStyle(color = WidgetColors.text, fontSize = 14.sp),
            maxLines = 1,
        )
        if (due != null) {
            Text(
                dueText(context, due),
                style = TextStyle(color = dueColor(due), fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Symbol(@DrawableRes icon: Int, color: ColorProvider, size: Int) {
    Image(ImageProvider(icon), contentDescription = null, GlanceModifier.size(size.dp), colorFilter = ColorFilter.tint(color))
}

private fun dueColor(due: WidgetSnapshot.Due) = if (due.overdue) WidgetColors.overdue else WidgetColors.text

private fun spoken(context: Context, @StringRes label: Int, value: String): String =
    "${context.getString(label)}: " + if (value == NO_VALUE) context.getString(R.string.widget_no_value) else value

internal fun metricText(snapshot: WidgetSnapshot): String =
    if (snapshot.metricIsAmount) formatEuroPer100Km(snapshot.metricValue)
    else formatConsumption(snapshot.metricValue, snapshot.metricUnit)

/** "Stand 27.12.2026, 14:05"; a relative time would be wrong as soon as it is drawn. */
private fun asOf(context: Context, state: WidgetState.Data): String = context.getString(
    if (state.outdated) R.string.widget_as_of_offline else R.string.widget_as_of,
    formatDateTime(Instant.ofEpochMilli(state.snapshot.fetchedAt).toString()),
)

internal fun dueText(context: Context, due: WidgetSnapshot.Due): String {
    val days = due.days
    val km = due.dueKm
    return when {
        due.overdue -> context.getString(R.string.widget_overdue)
        days == null -> if (km != null) context.getString(R.string.widget_due_km, formatKm(km)) else NO_VALUE
        days <= 0 -> context.getString(R.string.widget_due_today)
        else -> context.resources.getQuantityString(R.plurals.widget_due_days, days, days)
    }
}
