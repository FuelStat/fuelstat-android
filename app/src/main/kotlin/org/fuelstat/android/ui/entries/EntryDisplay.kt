package org.fuelstat.android.ui.entries

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.DueStatus
import org.fuelstat.android.design.EntryRow
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.design.StatusBadge
import org.fuelstat.android.design.categoryIcon
import org.fuelstat.android.design.parseColor
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.apiResult
import org.fuelstat.android.ui.energyColor
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.ChargeType
import org.fuelstat.core.api.EntryKind
import org.fuelstat.core.api.FuelCatalog
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.categories
import org.fuelstat.core.api.fuels
import org.fuelstat.core.formatAmount
import org.fuelstat.core.formatConsumption
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatPercent

/** Names, icons and colours of categories and fuel grades, both from the API. */
data class EntryLookups(val categories: CategoryCatalog = CategoryCatalog(), val fuels: FuelCatalog = FuelCatalog())

/** Loads the catalogues; what fails keeps its value from [previous], because entries stay readable without them. */
suspend fun AppContainer.loadLookups(previous: EntryLookups): EntryLookups = coroutineScope {
    val categories = async { apiResult { sessions.api().categories() } }
    val fuels = async { if (previous.fuels.fuels.isEmpty()) apiResult { sessions.api().fuels() } else null }
    EntryLookups(
        categories = (categories.await() as? ApiResult.Ok)?.value ?: previous.categories,
        fuels = (fuels.await() as? ApiResult.Ok)?.value ?: previous.fuels,
    )
}

/** Owners change all entries, editors only their own, nobody those of an archived vehicle. The API has the last word. */
fun canEditEntry(vehicle: Vehicle?, createdBy: String?, userId: String?): Boolean = when {
    vehicle == null || !vehicle.canAddEntries -> false
    vehicle.role == VehicleRole.OWNER -> true
    else -> createdBy == null || createdBy == userId
}

@get:StringRes
val TripPurpose.label: Int
    get() = when (this) {
        TripPurpose.PRIVATE -> R.string.entries_purpose_private
        TripPurpose.BUSINESS -> R.string.entries_purpose_business
        TripPurpose.COMMUTE -> R.string.entries_purpose_commute
    }

/** Null for types this app version does not know. */
@get:StringRes
val ChargeType.label: Int?
    get() = when (this) {
        ChargeType.HOME -> R.string.entries_charge_home
        ChargeType.AC_PUBLIC -> R.string.entries_charge_ac
        ChargeType.DC -> R.string.entries_charge_dc
        ChargeType.UNKNOWN -> null
    }

/** Name of a category; free text of old imports and unknown keys are shown as they are. */
fun EntryLookups.categoryName(key: String?, resources: Resources): String =
    categories.category(key)?.name ?: key?.takeIf { it.isNotBlank() } ?: resources.getString(R.string.entries_kind_expense)

/** First line of an entry, for example "Tanken · Aral Aalen" or "Fahrt · dienstlich". */
fun TimelineItem.titleText(lookups: EntryLookups, resources: Resources): String {
    val name = when (kind) {
        EntryKind.FUEL -> resources.getString(R.string.entries_kind_fuel)
        EntryKind.CHARGE -> resources.getString(R.string.entries_kind_charge)
        EntryKind.TRIP -> resources.getString(R.string.entries_kind_trip)
        EntryKind.ODOMETER -> resources.getString(R.string.entries_kind_odometer)
        EntryKind.EXPENSE -> lookups.categoryName(category, resources)
    }
    val detail = if (kind == EntryKind.TRIP) purpose?.let { resources.getString(it.label) } else place
    return join(name, detail)
}

/** Second line: date, odometer, consumption, charging details, places or description. */
fun TimelineItem.subtitleText(
    vehicle: Vehicle?,
    lookups: EntryLookups,
    userId: String?,
    resources: Resources,
): String {
    val odometer = odometerKm?.let {
        if (odometerEstimated) resources.getString(R.string.entries_estimated, formatKm(it)) else formatKm(it)
    }
    val isFillup = kind == EntryKind.FUEL || kind == EntryKind.CHARGE
    val grade = fuel?.takeIf { kind == EntryKind.FUEL && (vehicle?.fuels?.size ?: 0) > 1 }?.let { lookups.fuels.fuel(it)?.name }
    val partial = when {
        !isFillup || isFull != false -> null
        kind == EntryKind.CHARGE -> R.string.entries_partial_charge
        else -> R.string.entries_partial_fuel
    }
    return join(
        formatDate(at),
        odometer?.unbroken(),
        consumption?.let { formatConsumption(it, unit).unbroken() },
        grade,
        chargeType?.label?.let(resources::getString),
        socText(socBeforePct, socAfterPct, resources),
        partial?.let(resources::getString),
        if (kind == EntryKind.TRIP) routeText(startPlace, endPlace, resources) else null,
        description.takeIf { !isFillup },
        createdByName?.takeIf { createdBy != null && userId != null && createdBy != userId }
            ?.let { resources.getString(R.string.entries_by, it) },
    )
}

/** Amount at the end of the row: costs, or the distance of a trip. */
fun TimelineItem.amountText(): String? = when {
    kind == EntryKind.TRIP -> distanceKm?.let { formatKm(it, 1) }
    countsAsCost -> cost?.let(::formatEuro)
    else -> null
}

internal fun socText(before: Int?, after: Int?, resources: Resources): String? = when {
    before != null && after != null -> resources.getString(
        R.string.entries_soc, formatPercent(before.toDouble()).unbroken(), formatPercent(after.toDouble()).unbroken(),
    )
    else -> (after ?: before)?.let { formatPercent(it.toDouble()) }
}

private fun routeText(start: String?, end: String?, resources: Resources): String? {
    val from = start?.takeIf { it.isNotBlank() }
    val to = end?.takeIf { it.isNotBlank() }
    return if (from != null && to != null) resources.getString(R.string.entries_route, from, to) else from ?: to
}

/** Keeps number and unit on one line where rows wrap. */
internal fun String.unbroken(): String = replace(' ', '\u00A0').replace("/", "/\u2060")

internal fun join(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.joinToString(" · ")

@DrawableRes
fun entryIcon(kind: EntryKind, category: String?, lookups: EntryLookups): Int = when (kind) {
    EntryKind.FUEL -> R.drawable.ic_local_gas_station
    EntryKind.CHARGE -> R.drawable.ic_bolt
    EntryKind.TRIP -> R.drawable.ic_route
    EntryKind.ODOMETER -> R.drawable.ic_speed
    EntryKind.EXPENSE -> categoryIcon(lookups.categories.category(category)?.icon)
}

/** Colour of the symbol: energy, category of the API or trip purpose (shared design 3.3 to 3.5). */
@Composable
@ReadOnlyComposable
fun entryColor(
    kind: EntryKind,
    category: String?,
    fuel: String?,
    purpose: TripPurpose?,
    vehicle: Vehicle?,
    lookups: EntryLookups,
): Color = with(FuelstatTheme.colors) {
    when (kind) {
        EntryKind.CHARGE -> energyElectric
        EntryKind.FUEL -> lookups.fuels.fuel(fuel)?.let { energyColor(it.energy) }
            ?: vehicle?.fuelType?.energyColor
            ?: energyPetrol
        EntryKind.EXPENSE -> parseColor(lookups.categories.category(category)?.color) ?: purposeExpense
        EntryKind.ODOMETER -> purposeOdometer
        EntryKind.TRIP -> when (purpose) {
            TripPurpose.BUSINESS -> tripBusiness
            TripPurpose.COMMUTE -> tripCommute
            TripPurpose.PRIVATE, null -> tripPrivate
        }
    }
}

/** Entry of the timeline as a row; used by Start and Einträge. */
@Composable
fun TimelineRow(
    item: TimelineItem,
    vehicle: Vehicle?,
    lookups: EntryLookups,
    userId: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    val isFillup = item.kind == EntryKind.FUEL || item.kind == EntryKind.CHARGE
    val badge = when {
        !isFillup -> null
        item.odometerKm == null -> R.string.entries_badge_odometer_missing
        item.odometerEstimated -> R.string.entries_badge_odometer_estimated
        else -> null
    }
    EntryRow(
        icon = entryIcon(item.kind, item.category, lookups),
        color = entryColor(item.kind, item.category, item.fuel, item.purpose, vehicle, lookups),
        title = item.titleText(lookups, resources),
        modifier = modifier,
        subtitle = item.subtitleText(vehicle, lookups, userId, resources),
        amount = item.amountText(),
        amountSupporting = if (isFillup) item.amount?.let { formatAmount(it, item.unit) } else null,
        badge = badge?.let { { StatusBadge(DueStatus.SOON, resources.getString(it)) } },
        onClick = onClick,
    )
}
