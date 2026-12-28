package org.fuelstat.android.ui.capture

import kotlinx.serialization.Serializable
import org.fuelstat.android.design.parseGermanNumber
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.core.FillupAmounts
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.ChargeType
import org.fuelstat.core.api.EntryPart
import org.fuelstat.core.api.EntryPatch
import org.fuelstat.core.api.ExpenseEntry
import org.fuelstat.core.api.Fillup
import org.fuelstat.core.api.FillupPatch
import org.fuelstat.core.api.FuelCatalog
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Trip
import org.fuelstat.core.api.TripPatch
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.formatInput
import org.fuelstat.core.parseApiDateTime
import org.fuelstat.core.toApiTimestamp
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Category of an odometer reading without costs. */
internal const val ODOMETER_CATEGORY = "Kilometerstand"
private const val ELECTRICITY = "electricity"
private const val KWH = "kwh"

/** Everything typed into the form, as text, so that it survives rotation and process death unchanged. */
@Serializable
data class CaptureForm(
    /** Local time in Europe/Berlin, ISO format. */
    val at: String,
    val odometer: String = "",
    val odometerEstimated: Boolean = false,
    val amount: String = "",
    val price: String = "",
    val total: String = "",
    /** Which of the three values above the user entered; the others are calculated. */
    val entered: Set<FillupAmounts.Field> = emptySet(),
    val fuel: String? = null,
    val station: String = "",
    val isFull: Boolean = true,
    val skipPrevious: Boolean = false,
    val chargeType: ChargeType? = null,
    val socBefore: String = "",
    val socAfter: String = "",
    val chargeMinutes: String = "",
    val category: String? = null,
    val cost: String = "",
    val vendor: String = "",
    /** Description of an expense, note of an odometer reading or trip. */
    val description: String = "",
    /** Cost share as typed, by part key. */
    val parts: Map<String, String> = emptyMap(),
    val odometerStart: String = "",
    val distance: String = "",
    /** Trip: the user enters the distance instead of the odometer at the start. */
    val byDistance: Boolean = false,
    val endedAt: String? = null,
    val from: String = "",
    val to: String = "",
    val purpose: TripPurpose = TripPurpose.PRIVATE,
) {
    val dateTime: LocalDateTime get() = LocalDateTime.parse(at)

    fun amounts(): FillupAmounts =
        FillupAmounts(parseGermanNumber(amount), parseGermanNumber(price), parseGermanNumber(total), entered)

    /** Takes over a typed value and fills in the third one; typed text is never reformatted. */
    fun withAmount(field: FillupAmounts.Field, text: String, unit: String): CaptureForm {
        val next = amounts().with(field, parseGermanNumber(text), unit)
        return withAmounts(next).withText(field, text)
    }

    /** Replaces the entered price by total ÷ amount, which is what the API stores. */
    fun withAdjustedPrice(): CaptureForm = withAmounts(amounts().adjustPrice())

    private fun withAmounts(next: FillupAmounts): CaptureForm {
        fun text(field: FillupAmounts.Field, current: String, digits: Int) =
            if (field in next.entered) current else formatInput(next.value(field), digits, digits)
        return copy(
            amount = text(FillupAmounts.Field.AMOUNT, amount, 2),
            price = text(FillupAmounts.Field.PRICE_PER_UNIT, price, 3),
            total = text(FillupAmounts.Field.TOTAL, total, 2),
            entered = next.entered,
        )
    }

    private fun withText(field: FillupAmounts.Field, text: String) = when (field) {
        FillupAmounts.Field.AMOUNT -> copy(amount = text)
        FillupAmounts.Field.PRICE_PER_UNIT -> copy(price = text)
        FillupAmounts.Field.TOTAL -> copy(total = text)
    }

    /** Takes over a station; its price only while it is still needed to work out the total. */
    fun withStation(name: String, pricePerUnit: Double?, unit: String): CaptureForm {
        val named = copy(station = name)
        val known = setOf(FillupAmounts.Field.AMOUNT, FillupAmounts.Field.TOTAL)
        if (pricePerUnit == null || entered.containsAll(known)) return named
        return named.withAmount(FillupAmounts.Field.PRICE_PER_UNIT, formatInput(pricePerUnit, 3, 3), unit)
    }

    /**
     * This input on top of [fresh], the entry as another device stored it: what differs from [baseline] stays, the
     * rest is taken from [fresh]. Values that only make sense together stay together.
     */
    fun rebasedOn(fresh: CaptureForm, baseline: CaptureForm): CaptureForm {
        fun <T> kept(value: (CaptureForm) -> T): T = value(if (value(this) != value(baseline)) this else fresh)
        val odometer = kept { it.odometer to it.odometerEstimated }
        val amounts = kept { listOf(it.amount, it.price, it.total) to it.entered }
        val start = kept { Triple(it.byDistance, it.odometerStart, it.distance) }
        return CaptureForm(
            at = kept { it.at },
            odometer = odometer.first,
            odometerEstimated = odometer.second,
            amount = amounts.first[0],
            price = amounts.first[1],
            total = amounts.first[2],
            entered = amounts.second,
            fuel = kept { it.fuel },
            station = kept { it.station },
            isFull = kept { it.isFull },
            skipPrevious = kept { it.skipPrevious },
            chargeType = kept { it.chargeType },
            socBefore = kept { it.socBefore },
            socAfter = kept { it.socAfter },
            chargeMinutes = kept { it.chargeMinutes },
            category = kept { it.category },
            cost = kept { it.cost },
            vendor = kept { it.vendor },
            description = kept { it.description },
            parts = kept { it.parts },
            byDistance = start.first,
            odometerStart = start.second,
            distance = start.third,
            endedAt = kept { it.endedAt },
            from = kept { it.from },
            to = kept { it.to },
            purpose = kept { it.purpose },
        )
    }

    companion object {
        fun empty(now: LocalDateTime) = CaptureForm(at = now.truncatedTo(ChronoUnit.MINUTES).toString())
    }
}

/** Fields that can show an error, in the order of the forms from top to bottom. */
enum class CaptureField {
    CATEGORY, COST, ODOMETER_START, DISTANCE, ODOMETER, FUEL, STATION, AMOUNT, TOTAL, DATE, END, PURPOSE, FROM, TO,
    VENDOR, DESCRIPTION, PARTS, CHARGE_TYPE, SOC_BEFORE, SOC_AFTER, CHARGE_MINUTES,
}

private val CaptureKind.isFillup get() = this == CaptureKind.FUEL || this == CaptureKind.CHARGE

/**
 * Fields without a usable value. Only whether something was typed that can be sent; limits and plausibility are
 * decided by the API.
 */
internal fun CaptureForm.missingFields(kind: CaptureKind): Set<CaptureField> = buildSet {
    when (kind) {
        CaptureKind.FUEL, CaptureKind.CHARGE -> {
            if ((parseGermanNumber(amount) ?: 0.0) <= 0.0) add(CaptureField.AMOUNT)
            if (parseGermanNumber(total) == null) add(CaptureField.TOTAL)
        }
        CaptureKind.EXPENSE -> {
            if (category == null) add(CaptureField.CATEGORY)
            if (parseGermanNumber(cost) == null) add(CaptureField.COST)
        }
        CaptureKind.ODOMETER -> if (km(odometer) == null) add(CaptureField.ODOMETER)
        CaptureKind.TRIP -> {
            if (km(odometer) == null) add(CaptureField.ODOMETER)
            if (byDistance && parseGermanNumber(distance) == null) add(CaptureField.DISTANCE)
            if (!byDistance && km(odometerStart) == null) add(CaptureField.ODOMETER_START)
        }
    }
    // Digits only, but too long for a number
    if (odometer.isNotEmpty() && km(odometer) == null) add(CaptureField.ODOMETER)
}

private fun km(text: String): Int? = text.trim().toIntOrNull()
private fun text(value: String): String? = value.trim().ifEmpty { null }
private fun timestamp(value: String): String = toApiTimestamp(LocalDateTime.parse(value))

internal fun CaptureForm.toFillupPatch(kind: CaptureKind, unit: String): FillupPatch = FillupPatch().also {
    it.odometerKm = km(odometer)
    it.odometerEstimated = odometerEstimated && km(odometer) != null
    it.amount = parseGermanNumber(amount)
    it.totalCostEur = parseGermanNumber(total)
    // The unit follows from the fuel; without a fuel (server without a list) the API needs the unit
    if (fuel != null) it.fuel = fuel else it.unit = unit
    it.station = text(station)
    it.filledAt = timestamp(at)
    it.isFull = isFull
    it.skipPrevious = skipPrevious
    if (kind == CaptureKind.CHARGE) {
        it.chargeType = chargeType
        it.socBeforePct = km(socBefore)
        it.socAfterPct = km(socAfter)
        it.chargeMinutes = km(chargeMinutes)
    }
}

/** For fill-ups older than 14 days, where the API accepts nothing else. */
internal fun CaptureForm.toOdometerPatch(): FillupPatch = FillupPatch().also {
    it.odometerKm = km(odometer)
    it.odometerEstimated = odometerEstimated && km(odometer) != null
}

internal fun CaptureForm.toEntryPatch(kind: CaptureKind, allowsParts: Boolean): EntryPatch = EntryPatch().also {
    it.occurredAt = timestamp(at)
    it.odometerKm = km(odometer)
    it.description = text(description)
    if (kind == CaptureKind.ODOMETER) {
        it.category = ODOMETER_CATEGORY
        it.amountEur = 0.0
    } else {
        it.category = category
        it.amountEur = parseGermanNumber(cost)
        it.vendor = text(vendor)
        it.parts = if (allowsParts) parts.map { (key, share) -> EntryPart(key, costShare = parseGermanNumber(share)) } else emptyList()
    }
}

internal fun CaptureForm.toTripPatch(): TripPatch = TripPatch().also {
    it.startedAt = timestamp(at)
    if (endedAt != null) it.endedAt = timestamp(endedAt)
    it.odometerEnd = km(odometer)
    if (byDistance) {
        it.odometerStart = null
        it.distanceKm = parseGermanNumber(distance)
    } else {
        it.odometerStart = km(odometerStart)
    }
    it.startPlace = text(from)
    it.endPlace = text(to)
    it.purpose = purpose
    it.note = text(description)
}

private fun localTime(apiValue: String?): String? = parseApiDateTime(apiValue)?.toString()

private fun startOf(apiValue: String): String = localTime(apiValue) ?: CaptureForm.empty(LocalDateTime.now()).at

internal fun Fillup.toForm(): CaptureForm {
    val known = FillupAmounts.of(amount, totalCostEur, unit)
    return CaptureForm(
        at = startOf(filledAt),
        odometer = odometerKm?.toString().orEmpty(),
        odometerEstimated = odometerEstimated,
        amount = formatInput(amount, 0, 3),
        price = formatInput(known.pricePerUnit ?: pricePerUnit, 3, 3),
        total = formatInput(totalCostEur, 2, 2),
        entered = known.entered,
        fuel = fuel,
        station = station.orEmpty(),
        isFull = isFull,
        skipPrevious = skipPrevious,
        chargeType = chargeType,
        socBefore = socBeforePct?.toString().orEmpty(),
        socAfter = socAfterPct?.toString().orEmpty(),
        chargeMinutes = chargeMinutes?.toString().orEmpty(),
    )
}

internal fun ExpenseEntry.toForm() = CaptureForm(
    at = startOf(occurredAt),
    odometer = odometerKm?.toString().orEmpty(),
    category = category,
    cost = formatInput(amountEur, 2, 2),
    vendor = vendor.orEmpty(),
    description = description.orEmpty(),
    parts = parts.associate { it.key to formatInput(it.costShare, 2, 2) },
)

internal fun Trip.toForm() = CaptureForm(
    at = startOf(startedAt),
    endedAt = localTime(endedAt),
    odometer = odometerEnd?.toString().orEmpty(),
    odometerStart = odometerStart?.toString().orEmpty(),
    distance = formatInput(distanceKm, 0, 1),
    byDistance = odometerStart == null,
    from = startPlace.orEmpty(),
    to = endPlace.orEmpty(),
    purpose = purpose,
    description = note.orEmpty(),
)

// ---------- What a vehicle can record ----------

/** Fuel grade to choose in the form. */
data class FuelChoice(val key: String, val name: String, val unit: String, val stationType: String? = null)

/** Tanken and/or Laden, by the fuels of the vehicle. */
internal val Vehicle.energyKinds: List<CaptureKind>
    get() {
        val charges = if (fuels.isEmpty()) fuelType == FuelType.ELECTRIC || fuelType == FuelType.PHEV else ELECTRICITY in fuels
        val fuelsUp = if (fuels.isEmpty()) fuelType != FuelType.ELECTRIC else fuels.any { it != ELECTRICITY }
        return listOfNotNull(CaptureKind.FUEL.takeIf { fuelsUp }, CaptureKind.CHARGE.takeIf { charges })
    }

/** Grades of the vehicle for [kind]; works without the catalog (offline). */
internal fun fuelChoices(vehicle: Vehicle, kind: CaptureKind, catalog: FuelCatalog?): List<FuelChoice> = vehicle.fuels
    .map { key ->
        val fuel = catalog?.fuel(key)
        FuelChoice(key, fuel?.name ?: key, fuel?.unit ?: unitWithoutCatalog(key), fuel?.tankerkoenig)
    }
    .filter { (it.unit == KWH) == (kind == CaptureKind.CHARGE) }

private fun unitWithoutCatalog(fuel: String): String = when (fuel) {
    ELECTRICITY -> KWH
    "cng", "bio_cng", "hydrogen" -> "kg"
    else -> "l"
}

internal fun defaultFuel(vehicle: Vehicle, choices: List<FuelChoice>): String? =
    (choices.firstOrNull { it.key == vehicle.defaultFuel } ?: choices.firstOrNull())?.key

/** Station used before; [price] is only known for charging, where it hardly ever changes. */
data class RecentStation(val name: String, val price: Double? = null)

internal fun recentStations(fillups: List<Fillup>, kind: CaptureKind, limit: Int = 5): List<RecentStation> = fillups
    .filter { it.isCharge == (kind == CaptureKind.CHARGE) && !it.station.isNullOrBlank() }
    .distinctBy { it.station?.trim()?.lowercase() }
    .take(limit)
    .map { RecentStation(it.station.orEmpty().trim(), it.pricePerUnit.takeIf { _ -> it.isCharge }) }

/** Categories offered for an expense: those of the plan first, then the locked ones. */
internal fun expenseCategories(catalog: CategoryCatalog): List<Category> =
    catalog.categories.filter { it.selectable && it.form == "expense" }.sortedBy { !it.available }

/** Shortcut from Service with a part but no category. */
internal fun categoryForPart(catalog: CategoryCatalog): String? {
    val possible = catalog.categories.filter { it.allowsParts && it.available }
    return (possible.firstOrNull { it.key == "Wartung" } ?: possible.firstOrNull())?.key
}

internal fun CaptureKind.orKindOf(fillup: Fillup): CaptureKind =
    if (!isFillup) this else if (fillup.isCharge) CaptureKind.CHARGE else CaptureKind.FUEL
