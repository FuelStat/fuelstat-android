package org.fuelstat.core.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

/** Most rows the API takes in one import request. */
public const val MAX_IMPORT_ROWS: Int = 1000

/** Fill-up or charge of an import. */
@Serializable
public data class ImportFillup(
    val filledAt: String,
    val odometerKm: Int? = null,
    val amount: Double,
    val totalCostEur: Double,
    val station: String? = null,
    val isFull: Boolean = true,
    val skipPrevious: Boolean = false,
    /** Null: the vehicle decides. */
    val unit: String? = null,
    val fuel: String? = null,
    val chargeType: String? = null,
    val socBeforePct: Int? = null,
    val socAfterPct: Int? = null,
    val chargeMinutes: Int? = null,
)

/** Expense of an import. */
@Serializable
public data class ImportEntry(
    val occurredAt: String,
    val category: String,
    val amountEur: Double,
    val odometerKm: Int? = null,
    val vendor: String? = null,
    val description: String? = null,
    /** Part keys. */
    val parts: List<String>? = null,
)

/** Row reference in the answers: [type] is `fillup` or `entry`, [index] the position in the list that was sent. */
@Serializable
public data class ImportRowRef(val type: String, val index: Int)

@Serializable
public data class ImportRowError(val type: String, val index: Int, val error: String, val category: String? = null)

@Serializable
public data class ImportRowWarning(val type: String, val index: Int, val code: String, val message: String)

@Serializable
public data class ImportCount(val fillups: Int = 0, val entries: Int = 0) {
    val total: Int get() = fillups + entries
}

/** Result of an import, or of its preview ([dryRun]). */
@Serializable
public data class ImportResult(
    val imported: ImportCount = ImportCount(),
    val skipped: ImportCount = ImportCount(),
    /** Rows that already exist; they are skipped. */
    val duplicates: List<ImportRowRef> = emptyList(),
    val warnings: List<ImportRowWarning> = emptyList(),
    val dryRun: Boolean = false,
)

/**
 * `POST /vehicles/:id/import`, all or nothing. With [dryRun] nothing is saved: preview with duplicates and warnings.
 * Rejected rows: `400 invalid_rows` with [ApiErrorBody.rows]. At most [MAX_IMPORT_ROWS] rows.
 */
public suspend fun FuelstatApi.importEntries(
    vehicleId: String,
    fillups: List<ImportFillup>,
    entries: List<ImportEntry>,
    dryRun: Boolean = false,
): ImportResult = send(
    "POST",
    "vehicles/$vehicleId/import",
    buildJsonObject {
        put("fillups", ImportJson.encodeToJsonElement(fillups))
        put("entries", ImportJson.encodeToJsonElement(entries))
        put("dryRun", dryRun)
    },
    ImportResult.serializer(),
)

// Defaults such as isFull = true are sent, so the request does not depend on defaults of the server
private val ImportJson = Json {
    encodeDefaults = true
    explicitNulls = false
}

/** CSV of all entries of a vehicle; the import reads this format again. */
public suspend fun FuelstatApi.exportEntries(vehicleId: String, year: Int? = null): ApiFile =
    download("vehicles/$vehicleId/export", mapOf("year" to year))

/** CSV of the trips (plan with `tripExport`). */
public suspend fun FuelstatApi.exportTrips(vehicleId: String, year: Int? = null): ApiFile =
    download("vehicles/$vehicleId/trips/export", mapOf("year" to year))
