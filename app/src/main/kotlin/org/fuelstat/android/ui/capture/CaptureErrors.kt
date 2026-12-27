package org.fuelstat.android.ui.capture

import org.fuelstat.android.R
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.android.ui.toUiText
import org.fuelstat.core.api.ApiException

internal fun missingText(field: CaptureField, kind: CaptureKind): UiText = UiText(
    when (field) {
        CaptureField.AMOUNT -> R.string.capture_error_amount
        CaptureField.TOTAL -> R.string.capture_error_total
        CaptureField.CATEGORY -> R.string.capture_error_category
        CaptureField.COST -> R.string.capture_error_cost
        CaptureField.ODOMETER -> if (kind == CaptureKind.TRIP) R.string.capture_error_odometer_end else R.string.capture_error_odometer
        CaptureField.ODOMETER_START -> R.string.capture_error_odometer_start
        CaptureField.DISTANCE -> R.string.capture_error_distance
        else -> R.string.capture_error_value
    },
)

/** Field and text for an error of the API that belongs to one input; null if it concerns the whole entry. */
internal fun Throwable.fieldError(kind: CaptureKind): Pair<CaptureField, UiText>? {
    val http = this as? ApiException.Http ?: return null
    val (field, text) = when (http.code) {
        "invalid_amount" -> CaptureField.AMOUNT to R.string.capture_error_amount
        "invalid_totalCostEur" -> CaptureField.TOTAL to R.string.capture_error_total
        "invalid_odometerKm", "invalid_odometerEnd" -> CaptureField.ODOMETER to missingText(CaptureField.ODOMETER, kind).id
        "invalid_odometerStart" -> CaptureField.ODOMETER_START to R.string.capture_error_start_above_end
        "invalid_distanceKm" -> CaptureField.DISTANCE to R.string.capture_error_distance
        "invalid_filledAt", "invalid_occurredAt", "invalid_startedAt" -> CaptureField.DATE to R.string.capture_error_date
        "invalid_endedAt" -> CaptureField.END to R.string.capture_error_end
        "invalid_fuel", "invalid_unit" -> CaptureField.FUEL to R.string.capture_error_fuel
        "invalid_station" -> CaptureField.STATION to R.string.capture_error_value
        "invalid_chargeType", "charge_fields_kwh_only" -> CaptureField.CHARGE_TYPE to R.string.capture_error_value
        "invalid_socBeforePct" -> CaptureField.SOC_BEFORE to R.string.capture_error_percent
        "invalid_socAfterPct" -> CaptureField.SOC_AFTER to R.string.capture_error_percent
        "invalid_soc" -> CaptureField.SOC_AFTER to R.string.capture_error_soc_order
        "invalid_chargeMinutes" -> CaptureField.CHARGE_MINUTES to R.string.capture_error_minutes
        "missing_category", "invalid_category", "unknown_category" -> CaptureField.CATEGORY to R.string.capture_error_category
        "invalid_amountEur" -> CaptureField.COST to R.string.capture_error_cost
        "invalid_vendor" -> CaptureField.VENDOR to R.string.capture_error_value
        "invalid_description", "invalid_note" -> CaptureField.DESCRIPTION to R.string.capture_error_value
        "cost_share_exceeds_amount" -> CaptureField.PARTS to R.string.capture_error_shares
        "invalid_costShare" -> CaptureField.PARTS to R.string.capture_error_value
        "invalid_parts", "unknown_part", "duplicate_part", "too_many_parts", "parts_not_allowed" ->
            CaptureField.PARTS to R.string.capture_error_parts
        "invalid_startPlace" -> CaptureField.FROM to R.string.capture_error_value
        "invalid_endPlace" -> CaptureField.TO to R.string.capture_error_value
        "invalid_purpose" -> CaptureField.PURPOSE to R.string.capture_error_value
        "plan_required" -> when (http.body?.feature) {
            "premiumCategories", "customCategories" -> CaptureField.CATEGORY
            "tripCategories" -> CaptureField.PURPOSE
            else -> return null
        } to R.string.error_plan_required
        else -> return null
    }
    val body = http.body
    val max = body?.max
    return field to when {
        !body?.message.isNullOrBlank() -> toUiText()
        // Only text fields answer with a limit under these codes
        max != null && text == R.string.capture_error_value -> UiText(R.string.capture_error_too_long, listOf(max))
        else -> UiText(text)
    }
}

/** Errors of the station search; the form works without it. */
internal fun Throwable.stationText(): UiText = when ((this as? ApiException.Http)?.code) {
    "stations_not_configured", "charging_stations_not_configured" -> UiText(R.string.capture_stations_not_configured)
    else -> toUiText()
}
