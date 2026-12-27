package org.fuelstat.android.ui.offline

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import org.fuelstat.android.R
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.toUiText
import org.fuelstat.core.api.ApiErrorBody
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.formatAmount
import org.fuelstat.core.formatDateTime
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatKm
import org.fuelstat.core.sync.INVALID_RESPONSE
import org.fuelstat.core.sync.NewEntryKind
import org.fuelstat.core.sync.NewEntryRequest
import org.fuelstat.core.sync.OutboxEntry
import org.fuelstat.core.sync.OutboxError
import org.fuelstat.core.sync.OutboxStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the user needs to recognise a waiting entry. */
data class OutboxItem(
    val id: String,
    @param:StringRes val kind: Int,
    @param:DrawableRes val icon: Int,
    /** Electric energy or fuel, for the colour; null for the others. */
    val electric: Boolean?,
    val vehicle: String?,
    /** Amount, category or places. */
    val detail: UiText?,
    val cost: String?,
    val time: String,
    val status: OutboxStatus,
    val error: UiText?,
)

fun OutboxEntry.toItem(vehicleName: String?): OutboxItem {
    val body = runCatching { Json.parseToJsonElement(request.body) as JsonObject }.getOrDefault(JsonObject(emptyMap()))
    fun text(key: String) = (body[key] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
    fun number(key: String) = (body[key] as? JsonPrimitive)?.doubleOrNull

    val electric = text("unit") == "kwh" || text("fuel") == "electricity"
    val odometer = text("category") == ODOMETER_CATEGORY
    val km = number("odometerKm")?.let { formatKm(it) }
    return OutboxItem(
        id = request.id,
        kind = when (request.kind) {
            NewEntryKind.FILLUP -> if (electric) R.string.offline_kind_charge else R.string.offline_kind_fuel
            NewEntryKind.ENTRY -> if (odometer) R.string.offline_kind_odometer else R.string.offline_kind_expense
            NewEntryKind.TRIP -> R.string.offline_kind_trip
        },
        icon = when (request.kind) {
            NewEntryKind.FILLUP -> if (electric) R.drawable.ic_ev_station else R.drawable.ic_local_gas_station
            NewEntryKind.ENTRY -> if (odometer) R.drawable.ic_speed else R.drawable.ic_payments
            NewEntryKind.TRIP -> R.drawable.ic_route
        },
        electric = electric.takeIf { request.kind == NewEntryKind.FILLUP },
        vehicle = vehicleName,
        detail = when (request.kind) {
            NewEntryKind.FILLUP -> number("amount")?.let { UiText(formatAmount(it, if (electric) "kwh" else text("unit") ?: "l")) }
            NewEntryKind.ENTRY -> (if (odometer) km else text("vendor") ?: text("description") ?: text("category"))?.let(::UiText)
            NewEntryKind.TRIP -> places(text("startPlace"), text("endPlace"))
        },
        cost = (number("totalCostEur") ?: number("amountEur").takeIf { !odometer })?.let { formatEuro(it) },
        time = (text("filledAt") ?: text("occurredAt") ?: text("startedAt"))?.let(::formatDateTime) ?: formatMillis(createdAtMillis),
        status = status,
        error = error?.toUiText(request),
    )
}

/** The API's category for odometer readings. */
private const val ODOMETER_CATEGORY = "Kilometerstand"

private fun places(from: String?, to: String?): UiText? = when {
    from != null && to != null -> UiText(R.string.offline_trip_places, listOf(from, to))
    else -> (from ?: to)?.let(::UiText)
}

/** The API's text, except where the outbox can say better what to do now. */
private fun OutboxError.toUiText(request: NewEntryRequest): UiText = when (code) {
    "vehicle_not_found" -> UiText(R.string.offline_error_vehicle_gone)
    "vehicle_archived" -> UiText(R.string.offline_error_vehicle_archived)
    "duplicate_id", "idempotency_key_reused" -> UiText(R.string.offline_error_already_sent)
    INVALID_RESPONSE -> ApiException.InvalidResponse().toUiText()
    else -> if (httpStatus == 0) {
        UiText(R.string.error_unexpected)
    } else {
        ApiException.Http(httpStatus, code, ApiErrorBody(code, message = message)).toUiText()
    }
}

private val DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm", Locale.ROOT)

internal fun formatMillis(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.of("Europe/Berlin")).format(DATE_TIME)
