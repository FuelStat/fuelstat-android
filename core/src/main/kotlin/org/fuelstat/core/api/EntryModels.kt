package org.fuelstat.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Kind of a row in the entry list; also the filter values of `GET /vehicles/:id/timeline`. */
@Serializable(with = EntryKindSerializer::class)
public enum class EntryKind(public val apiValue: String) {
    FUEL("fuel"),
    CHARGE("charge"),
    EXPENSE("expense"),
    TRIP("trip"),
    ODOMETER("odometer"),
}

internal object EntryKindSerializer :
    ApiEnumSerializer<EntryKind>("EntryKind", EntryKind.entries, EntryKind.EXPENSE, EntryKind::apiValue)

/** Where the vehicle was charged. */
@Serializable(with = ChargeTypeSerializer::class)
public enum class ChargeType(public val apiValue: String) {
    HOME("home"),
    AC_PUBLIC("ac_public"),
    DC("dc"),

    /** Value of a newer server, or charges without a type in the statistics; not selectable. */
    UNKNOWN("unknown"),
}

internal object ChargeTypeSerializer :
    ApiEnumSerializer<ChargeType>("ChargeType", ChargeType.entries, ChargeType.UNKNOWN, ChargeType::apiValue)

@Serializable(with = TripPurposeSerializer::class)
public enum class TripPurpose(public val apiValue: String) {
    PRIVATE("private"),
    BUSINESS("business"),
    COMMUTE("commute"),
}

internal object TripPurposeSerializer :
    ApiEnumSerializer<TripPurpose>("TripPurpose", TripPurpose.entries, TripPurpose.PRIVATE, TripPurpose::apiValue)

/** Implausible odometer value: the entry was saved, [message] is German text for the user. */
@Serializable
public data class OdometerWarning(
    val code: String,
    val message: String,
    val refDate: String? = null,
    val refKm: LenientInt = null,
)

/** Part on an expense. [costShare] is null if the user gave no share. */
@Serializable
public data class EntryPart(
    val key: String,
    val name: String? = null,
    @SerialName("cost_share") val costShare: LenientDouble = null,
)

/** Row of the entry list: a fill-up, charge, expense, odometer reading or trip. Which fields are set depends on [kind]. */
@Serializable
public data class TimelineItem(
    /** Table of the record: `fillup`, `entry` or `trip`; decides which endpoint opens [id]. */
    val type: String,
    val kind: EntryKind,
    val id: String,
    val at: String,
    @SerialName("created_at") val createdAt: String? = null,
    val category: String? = null,
    val cost: LenientDouble = null,
    val amount: LenientDouble = null,
    val unit: String? = null,
    val fuel: String? = null,
    @SerialName("odometer_km") val odometerKm: LenientInt = null,
    @SerialName("odometer_estimated") val odometerEstimated: Boolean = false,
    @SerialName("is_full") val isFull: Boolean? = null,
    @SerialName("skip_previous") val skipPrevious: Boolean? = null,
    /** Station, charging place or vendor. */
    val place: String? = null,
    val description: String? = null,
    val purpose: TripPurpose? = null,
    @SerialName("distance_km") val distanceKm: LenientDouble = null,
    @SerialName("start_place") val startPlace: String? = null,
    @SerialName("end_place") val endPlace: String? = null,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_by_name") val createdByName: String? = null,
    @SerialName("charge_type") val chargeType: ChargeType? = null,
    @SerialName("soc_before_pct") val socBeforePct: LenientInt = null,
    @SerialName("soc_after_pct") val socAfterPct: LenientInt = null,
    @SerialName("charge_minutes") val chargeMinutes: LenientInt = null,
    val parts: List<EntryPart>? = null,
    val countsAsCost: Boolean = true,
    /** Per 100 km in the unit of the entry, only for entries that close a segment. */
    val consumption: LenientDouble = null,
)

/** One page of the entry list with month totals and the values for the filters. */
@Serializable
public data class Timeline(
    val data: List<TimelineItem>,
    val pagination: Pagination = Pagination(),
    /** Totals of the months on this page, over the whole month and with the same filters. */
    val months: List<TimelineMonth> = emptyList(),
    /** Years with entries, regardless of the filters. */
    val years: List<Int> = emptyList(),
    /** Number of entries per kind (`fuel`, `charge` …), regardless of the filters. */
    val kinds: Map<String, Int> = emptyMap(),
    /** Fill-ups without a real odometer value, regardless of the filters. */
    val missingOdometer: Int = 0,
) {
    public fun count(kind: EntryKind): Int = kinds[kind.apiValue] ?: 0
}

@Serializable
public data class TimelineMonth(val month: String, val count: Int = 0, val total: LenientDouble = null)

/** Fill-up or charge. */
@Serializable
public data class Fillup(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("odometer_km") val odometerKm: LenientInt = null,
    @SerialName("odometer_estimated") val odometerEstimated: Boolean = false,
    val amount: LenientDouble = null,
    /** `l`, `kwh` or `kg`. */
    val unit: String = "l",
    val fuel: String? = null,
    @SerialName("total_cost_eur") val totalCostEur: LenientDouble = null,
    @SerialName("price_per_unit") val pricePerUnit: LenientDouble = null,
    val station: String? = null,
    @SerialName("filled_at") val filledAt: String,
    @SerialName("is_full") val isFull: Boolean = true,
    @SerialName("skip_previous") val skipPrevious: Boolean = false,
    @SerialName("charge_type") val chargeType: ChargeType? = null,
    @SerialName("soc_before_pct") val socBeforePct: LenientInt = null,
    @SerialName("soc_after_pct") val socAfterPct: LenientInt = null,
    @SerialName("charge_minutes") val chargeMinutes: LenientInt = null,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_by_name") val createdByName: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val warnings: List<OdometerWarning> = emptyList(),
) {
    val isCharge: Boolean get() = unit == "kwh"
}

/** Fields of a fill-up; `amount` and `totalCostEur` are required to create one. Times are ISO 8601. */
public class FillupPatch : ApiFields() {
    public var odometerKm: Int? by integer()
    public var odometerEstimated: Boolean? by flag()
    public var amount: Double? by number()

    /** Only needed without [fuel]; the unit follows from the fuel grade. */
    public var unit: String? by text()
    public var fuel: String? by text()
    public var totalCostEur: Double? by number()
    public var station: String? by text()
    public var filledAt: String? by text()
    public var isFull: Boolean? by flag()
    public var skipPrevious: Boolean? by flag()

    /** The charge fields are only allowed for kWh. */
    public var chargeType: ChargeType? by field { JsonPrimitive(it.apiValue) }
    public var socBeforePct: Int? by integer()
    public var socAfterPct: Int? by integer()
    public var chargeMinutes: Int? by integer()
}

public fun Fillup.toPatch(): FillupPatch = FillupPatch().also {
    it.odometerKm = odometerKm
    it.odometerEstimated = odometerEstimated
    it.amount = amount
    it.unit = unit
    it.fuel = fuel
    it.totalCostEur = totalCostEur
    it.station = station
    it.filledAt = filledAt
    it.isFull = isFull
    it.skipPrevious = skipPrevious
    it.chargeType = chargeType
    it.socBeforePct = socBeforePct
    it.socAfterPct = socAfterPct
    it.chargeMinutes = chargeMinutes
}

/** Answer of `DELETE /fillups/:id`. */
@Serializable
public data class DeletedFillup(
    val deletedId: String,
    /** The next fill-up then starts a new consumption segment. */
    val olderThan14Days: Boolean = false,
    val message: String? = null,
)

/** Expense or odometer reading (category `Kilometerstand`). */
@Serializable
public data class ExpenseEntry(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    /** Key from `GET /categories`. */
    val category: String,
    @SerialName("amount_eur") val amountEur: LenientDouble = null,
    @SerialName("odometer_km") val odometerKm: LenientInt = null,
    @SerialName("occurred_at") val occurredAt: String,
    val vendor: String? = null,
    val description: String? = null,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_by_name") val createdByName: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val parts: List<EntryPart> = emptyList(),
    val warnings: List<OdometerWarning> = emptyList(),
)

/** Fields of an expense; `category` and `amountEur` are required to create one. */
public class EntryPatch : ApiFields() {
    public var category: String? by text()
    public var amountEur: Double? by number()
    public var odometerKm: Int? by integer()
    public var occurredAt: String? by text()
    public var vendor: String? by text()
    public var description: String? by text()

    /** Only for categories with `allowsParts`; an empty list removes all parts. */
    public var parts: List<EntryPart>? by field { parts ->
        JsonArray(
            parts.map {
                buildJsonObject {
                    put("key", it.key)
                    if (it.costShare != null) put("costShare", it.costShare)
                }
            },
        )
    }
}

public fun ExpenseEntry.toPatch(): EntryPatch = EntryPatch().also {
    it.category = category
    it.amountEur = amountEur
    it.odometerKm = odometerKm
    it.occurredAt = occurredAt
    it.vendor = vendor
    it.description = description
    it.parts = parts
}

@Serializable
public data class Trip(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("odometer_start") val odometerStart: LenientInt = null,
    @SerialName("odometer_end") val odometerEnd: LenientInt = null,
    @SerialName("distance_km") val distanceKm: LenientDouble = null,
    @SerialName("start_place") val startPlace: String? = null,
    @SerialName("end_place") val endPlace: String? = null,
    val purpose: TripPurpose = TripPurpose.PRIVATE,
    val note: String? = null,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_by_name") val createdByName: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val warnings: List<OdometerWarning> = emptyList(),
)

/** Fields of a trip; `odometerEnd` is required to create one, plus `odometerStart` or `distanceKm`. */
public class TripPatch : ApiFields() {
    public var startedAt: String? by text()
    public var endedAt: String? by text()
    public var odometerStart: Int? by integer()
    public var odometerEnd: Int? by integer()

    /** Only used by the API when `odometerStart` is null. */
    public var distanceKm: Double? by number()
    public var startPlace: String? by text()
    public var endPlace: String? by text()
    public var purpose: TripPurpose? by field { JsonPrimitive(it.apiValue) }
    public var note: String? by text()
}

public fun Trip.toPatch(): TripPatch = TripPatch().also {
    it.startedAt = startedAt
    it.endedAt = endedAt
    it.odometerStart = odometerStart
    it.odometerEnd = odometerEnd
    it.distanceKm = distanceKm
    it.startPlace = startPlace
    it.endPlace = endPlace
    it.purpose = purpose
    it.note = note
}

@Serializable
public data class TripPage(
    val data: List<Trip>,
    val pagination: Pagination = Pagination(),
    val months: List<TripMonth> = emptyList(),
    val years: List<Int> = emptyList(),
)

@Serializable
public data class TripMonth(val month: String, val count: Int = 0, val km: LenientDouble = null)

/** Answer of `GET /vehicles/:id/trips/summary`. */
@Serializable
public data class TripSummary(
    val year: Int? = null,
    val count: Int = 0,
    val totalKm: LenientDouble = null,
    /** By [TripPurpose.apiValue]. */
    val byPurpose: Map<String, PurposeSummary> = emptyMap(),
    /** Percent. */
    val businessShare: LenientDouble = null,
    val costPerKm: LenientDouble = null,
    val months: List<TripSummaryMonth> = emptyList(),
    val allowedPurposes: List<TripPurpose> = emptyList(),
    val canExport: Boolean = false,
)

@Serializable
public data class PurposeSummary(val km: LenientDouble = null, val count: Int = 0, val estimatedCost: LenientDouble = null)

/** Kilometres per purpose in one month. */
@Serializable
public data class TripSummaryMonth(
    val month: String,
    val private: LenientDouble = null,
    val business: LenientDouble = null,
    val commute: LenientDouble = null,
)

/** Answer of `GET /categories`, the only source for names, icons and colours of categories. */
@Serializable
public data class CategoryCatalog(
    val groups: List<CategoryGroup> = emptyList(),
    val categories: List<Category> = emptyList(),
    val custom: CustomCategoryRules = CustomCategoryRules(),
) {
    public fun category(key: String?): Category? = categories.firstOrNull { it.key == key }
}

@Serializable
public data class CategoryGroup(val key: String, val name: String, val icon: String? = null, val color: String? = null)

@Serializable
public data class Category(
    val key: String,
    val name: String,
    /** Font Awesome 6 name, e.g. `fa-wrench`. */
    val icon: String? = null,
    val color: String? = null,
    val group: String? = null,
    /** `expense`, `trip`, `odometer` or `fillup`. */
    val form: String = "expense",
    val countsAsCost: Boolean = true,
    val plan: String? = null,
    val selectable: Boolean = false,
    /** Allowed in the current plan. */
    val available: Boolean = false,
    val allowsParts: Boolean = false,
    val custom: Boolean = false,
    /** Free text from old imports, cannot be selected. */
    val legacy: Boolean = false,
    /** Only for own categories. */
    val id: String? = null,
)

@Serializable
public data class CustomCategoryRules(
    val max: Int? = null,
    val used: Int = 0,
    val canCreate: Boolean = false,
    val icons: List<String> = emptyList(),
    val colors: List<String> = emptyList(),
    val nameMaxLength: Int = 40,
)

/** Answer of `DELETE /categories/:id`. */
@Serializable
public data class DeletedCategory(val deleted: String, val moved: Int = 0, val moveTo: String? = null)
