package org.fuelstat.core.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import org.fuelstat.core.api.ApiFields
import org.fuelstat.core.api.EntryPatch
import org.fuelstat.core.api.FillupPatch
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.FuelstatJson
import org.fuelstat.core.api.OdometerWarning
import org.fuelstat.core.api.TripPatch
import org.fuelstat.core.api.idempotency

/** What can be captured without a connection. [apiValue] is also the stored value, so do not change it. */
public enum class NewEntryKind(public val apiValue: String, internal val path: String) {
    FILLUP("fillup", "fillups"),
    ENTRY("entry", "entries"),
    TRIP("trip", "trips"),
}

/**
 * A create request that can be stored and sent later. [body] is the JSON as text and is always sent unchanged: the
 * API compares repeated requests with the same [id] by their content (docs/api.md, "Offline-Sync").
 */
public data class NewEntryRequest(
    val kind: NewEntryKind,
    val vehicleId: String,
    val id: String,
    val body: String,
)

public fun FillupPatch.toRequest(vehicleId: String, id: String): NewEntryRequest = request(NewEntryKind.FILLUP, vehicleId, id)

public fun EntryPatch.toRequest(vehicleId: String, id: String): NewEntryRequest = request(NewEntryKind.ENTRY, vehicleId, id)

public fun TripPatch.toRequest(vehicleId: String, id: String): NewEntryRequest = request(NewEntryKind.TRIP, vehicleId, id)

private fun ApiFields.request(kind: NewEntryKind, vehicleId: String, id: String) =
    NewEntryRequest(kind, vehicleId, id, toJson("vehicleId" to vehicleId, "id" to id).toString())

@Serializable
public data class CreatedEntry(val id: String, val warnings: List<OdometerWarning> = emptyList())

/** Creates the record. Sending the same request again returns the first answer and creates nothing twice. */
public suspend fun FuelstatApi.create(request: NewEntryRequest): CreatedEntry = send(
    "POST",
    request.kind.path,
    FuelstatJson.decodeFromString(JsonObject.serializer(), request.body),
    CreatedEntry.serializer(),
    headers = idempotency(request.id),
)
