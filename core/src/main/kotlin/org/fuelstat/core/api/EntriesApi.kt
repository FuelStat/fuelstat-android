package org.fuelstat.core.api

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * `GET /vehicles/:id/timeline`: fill-ups, charges, expenses and trips in one list, newest first.
 *
 * @param kinds empty = all
 * @param query searches place, description, category and trip places
 * @param missingOdometer only fill-ups without a real odometer value
 */
public suspend fun FuelstatApi.timeline(
    vehicleId: String,
    page: Int = 1,
    perPage: Int = 25,
    kinds: Set<EntryKind> = emptySet(),
    year: Int? = null,
    query: String? = null,
    missingOdometer: Boolean = false,
): Timeline = get(
    "vehicles/$vehicleId/timeline",
    Timeline.serializer(),
    mapOf(
        "page" to page,
        "per_page" to perPage,
        "type" to kinds.takeIf { it.isNotEmpty() }?.joinToString(",") { it.apiValue },
        "year" to year,
        "q" to query?.trim()?.takeIf { it.isNotEmpty() },
        "missing_odometer" to if (missingOdometer) 1 else null,
    ),
)

public suspend fun FuelstatApi.fillups(vehicleId: String, page: Int = 1, perPage: Int = 25): Page<Fillup> =
    get("vehicles/$vehicleId/fillups", Page.serializer(Fillup.serializer()), mapOf("page" to page, "per_page" to perPage))

public suspend fun FuelstatApi.fillup(id: String): Fillup = get("fillups/$id", Fillup.serializer())

/** `POST /fillups`. The answer may carry `warnings` about the odometer. [id]: see [createVehicle]. */
public suspend fun FuelstatApi.createFillup(vehicleId: String, fields: FillupPatch, id: String? = null): Fillup =
    send("POST", "fillups", fields.toJson("vehicleId" to vehicleId, "id" to id), Fillup.serializer(), headers = idempotency(id))

/**
 * `PATCH /fillups/:id`. Fails with `409 fillup_edit_window_expired` 14 days after the fill-up, except when only the
 * odometer is added. That exception allows no other key in the body, so [expectedUpdatedAt] is then left out.
 */
public suspend fun FuelstatApi.updateFillup(id: String, fields: FillupPatch, expectedUpdatedAt: String? = null): Fillup {
    val changes = fields.toJson()
    val onlyOdometer = changes.keys.all { it == "odometerKm" || it == "odometerEstimated" }
    val body = if (onlyOdometer) changes else fields.toJson("expectedUpdatedAt" to expectedUpdatedAt)
    return send("PATCH", "fillups/$id", body, Fillup.serializer())
}

public suspend fun FuelstatApi.deleteFillup(id: String): DeletedFillup = delete("fillups/$id", DeletedFillup.serializer())

public suspend fun FuelstatApi.entries(vehicleId: String, page: Int = 1, perPage: Int = 25): Page<ExpenseEntry> = get(
    "vehicles/$vehicleId/entries",
    Page.serializer(ExpenseEntry.serializer()),
    mapOf("page" to page, "per_page" to perPage),
)

public suspend fun FuelstatApi.entry(id: String): ExpenseEntry = get("entries/$id", ExpenseEntry.serializer())

/** `POST /entries`: expense or, with category `Kilometerstand` and amount 0, an odometer reading. */
public suspend fun FuelstatApi.createEntry(vehicleId: String, fields: EntryPatch, id: String? = null): ExpenseEntry = send(
    "POST",
    "entries",
    fields.toJson("vehicleId" to vehicleId, "id" to id),
    ExpenseEntry.serializer(),
    headers = idempotency(id),
)

public suspend fun FuelstatApi.updateEntry(
    id: String,
    fields: EntryPatch,
    expectedUpdatedAt: String? = null,
): ExpenseEntry =
    send("PATCH", "entries/$id", fields.toJson("expectedUpdatedAt" to expectedUpdatedAt), ExpenseEntry.serializer())

public suspend fun FuelstatApi.deleteEntry(id: String): Unit = sendUnit("DELETE", "entries/$id")

public suspend fun FuelstatApi.trips(
    vehicleId: String,
    page: Int = 1,
    perPage: Int = 25,
    year: Int? = null,
    purpose: TripPurpose? = null,
): TripPage = get(
    "vehicles/$vehicleId/trips",
    TripPage.serializer(),
    mapOf("page" to page, "per_page" to perPage, "year" to year, "purpose" to purpose?.apiValue),
)

public suspend fun FuelstatApi.tripSummary(vehicleId: String, year: Int? = null): TripSummary =
    get("vehicles/$vehicleId/trips/summary", TripSummary.serializer(), mapOf("year" to year))

public suspend fun FuelstatApi.trip(id: String): Trip = get("trips/$id", Trip.serializer())

public suspend fun FuelstatApi.createTrip(vehicleId: String, fields: TripPatch, id: String? = null): Trip =
    send("POST", "trips", fields.toJson("vehicleId" to vehicleId, "id" to id), Trip.serializer(), headers = idempotency(id))

public suspend fun FuelstatApi.updateTrip(id: String, fields: TripPatch, expectedUpdatedAt: String? = null): Trip =
    send("PATCH", "trips/$id", fields.toJson("expectedUpdatedAt" to expectedUpdatedAt), Trip.serializer())

public suspend fun FuelstatApi.deleteTrip(id: String): Unit = sendUnit("DELETE", "trips/$id")

public suspend fun FuelstatApi.categories(): CategoryCatalog = get("categories", CategoryCatalog.serializer())

/** [icon] and [color] must come from [CustomCategoryRules], [group] from [CategoryCatalog.groups]. */
public suspend fun FuelstatApi.createCategory(name: String, icon: String, color: String, group: String): Category =
    send("POST", "categories", categoryBody(name, icon, color, group), Category.serializer())

/** Null leaves a value unchanged. */
public suspend fun FuelstatApi.updateCategory(
    id: String,
    name: String? = null,
    icon: String? = null,
    color: String? = null,
    group: String? = null,
): Category = send("PATCH", "categories/$id", categoryBody(name, icon, color, group), Category.serializer())

/** Fails with `409 category_in_use` (number in [ApiErrorBody.entries]) until [moveTo] names the new category. */
public suspend fun FuelstatApi.deleteCategory(id: String, moveTo: String? = null): DeletedCategory =
    delete("categories/$id", DeletedCategory.serializer(), mapOf("moveTo" to moveTo))

private fun categoryBody(name: String?, icon: String?, color: String?, group: String?) = buildJsonObject {
    if (name != null) put("name", name)
    if (icon != null) put("icon", icon)
    if (color != null) put("color", color)
    if (group != null) put("group", group)
}
