package org.fuelstat.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// German formats regardless of the phone's language, like the web app. Unknown values become NO_VALUE.

/** Shown for a missing value; TalkBack needs its own text ("keine Angabe"). */
public const val NO_VALUE: String = "–"

/** The API counts days and months in this zone. */
public val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")

private val MONTHS = listOf(
    "Januar", "Februar", "März", "April", "Mai", "Juni",
    "Juli", "August", "September", "Oktober", "November", "Dezember",
)
private val DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.ROOT)
private val DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm", Locale.ROOT)

internal fun roundTo(value: Double, digits: Int): Double =
    if (value.isFinite()) BigDecimal.valueOf(value).setScale(digits, RoundingMode.HALF_UP).toDouble() else value

/** Number with decimal comma and thousands dot: `1.234,5`. */
public fun formatNumber(value: Double?, minDigits: Int = 0, maxDigits: Int = 2): String =
    format(value, minDigits, maxDigits, grouping = true) ?: NO_VALUE

/** Text for an input field: decimal comma, no thousands dots; empty for null. [parseDecimal] reads it back. */
public fun formatInput(value: Double?, minDigits: Int = 0, maxDigits: Int = 3): String =
    format(value, minDigits, maxDigits, grouping = false).orEmpty()

private fun format(value: Double?, minDigits: Int, maxDigits: Int, grouping: Boolean): String? {
    if (value == null || !value.isFinite()) return null
    val symbols = DecimalFormatSymbols(Locale.GERMANY).apply {
        decimalSeparator = ','
        groupingSeparator = '.'
        minusSign = '-'
    }
    val rounded = BigDecimal.valueOf(value).setScale(maxDigits, RoundingMode.HALF_UP)
    return DecimalFormat("0", symbols).apply {
        minimumFractionDigits = minDigits
        maximumFractionDigits = maxDigits
        isGroupingUsed = grouping
        groupingSize = 3
        // BigDecimal has no negative zero, so -0.001 does not become "-0,00"
    }.format(rounded)
}

/** `84.312 km` */
public fun formatKm(km: Int?): String = formatKm(km?.toDouble())

/** `84.312 km`; trips may have one decimal: `12,5 km`. */
public fun formatKm(km: Double?, digits: Int = 0): String = withUnit(formatNumber(km, 0, digits), "km")

/** `1.234,50 €` */
public fun formatEuro(value: Double?): String = withUnit(formatNumber(value, 2, 2), "€")

/** `1,689 €/l` */
public fun formatUnitPrice(value: Double?, unit: String?): String =
    withUnit(formatNumber(value, 3, 3), "€/${unitLabel(unit)}")

/** `0,14 €/km` */
public fun formatEuroPerKm(value: Double?): String = withUnit(formatNumber(value, 2, 2), "€/km")

/** `9,67 €/100 km` */
public fun formatEuroPer100Km(value: Double?): String = withUnit(formatNumber(value, 2, 2), "€/100 km")

/** `40,39 l`, `17,5 kWh` */
public fun formatAmount(value: Double?, unit: String?): String = withUnit(formatNumber(value, 0, 2), unitLabel(unit))

/** `6,4 l/100 km` */
public fun formatConsumption(value: Double?, unit: String?, digits: Int = 1): String =
    withUnit(formatNumber(value, digits, digits), "${unitLabel(unit)}/100 km")

/** `39,8 %` */
public fun formatPercent(value: Double?, digits: Int = 0): String = withUnit(formatNumber(value, 0, digits), "%")

/** Unit of the API (`l`, `kwh`, `kg`) as shown. */
public fun unitLabel(unit: String?): String = when (unit) {
    "kwh" -> "kWh"
    null -> ""
    else -> unit
}

private fun withUnit(number: String, unit: String): String =
    if (number == NO_VALUE || unit.isEmpty()) number else "$number $unit"

/**
 * Reads a number typed by the user, with units and spaces around it; null if it is none.
 *
 * With a comma, dots are thousands separators (`1.234,56`). A single dot is ambiguous: it separates thousands when three
 * digits follow (`15.900`) and is a decimal point otherwise (`42.5`, `0.299`).
 *
 * @param dotIsDecimal for prices per unit, where `1.759` means 1,759
 */
public fun parseDecimal(text: String?, dotIsDecimal: Boolean = false): Double? {
    val kept = text.orEmpty().filterNot { it.isWhitespace() || it == '\u00A0' || it == '\u202F' || it == '€' }
        .replace(Regex("(?i)(kwh|kg|km|l)$"), "")
    val normalized = when {
        !Regex("[+-]?[0-9.,]*[0-9][0-9.,]*").matches(kept) -> return null
        kept.contains(',') -> {
            if (kept.indexOf(',') != kept.lastIndexOf(',') || kept.lastIndexOf('.') > kept.indexOf(',')) return null
            kept.replace(".", "").replace(',', '.')
        }
        kept.count { it == '.' } > 1 -> kept.takeIf { THOUSANDS.matches(it) }?.replace(".", "") ?: return null
        !dotIsDecimal && THOUSANDS.matches(kept) -> kept.replace(".", "")
        else -> kept
    }
    return normalized.toDoubleOrNull()
}

private val THOUSANDS = Regex("[+-]?[1-9][0-9]{0,2}(\\.[0-9]{3})+")

/** Odometer value typed by the user: `84.312`, `84312 km`; decimals are cut off. Null if empty, invalid or negative. */
public fun parseKm(text: String?): Int? =
    parseDecimal(text)?.takeIf { it >= 0 && it <= Int.MAX_VALUE }?.toInt()

/** Day in Europe/Berlin of a calendar date (`2026-11-11`) or point in time (`2026-11-10T23:30:00Z`) from the API. */
public fun parseApiDate(value: String?): LocalDate? {
    val text = value?.trim().orEmpty()
    return try {
        if (text.length == 10) LocalDate.parse(text) else OffsetDateTime.parse(text).atZoneSameInstant(BERLIN).toLocalDate()
    } catch (_: DateTimeException) {
        null
    }
}

/** Point in time from the API as local time in Europe/Berlin. */
public fun parseApiDateTime(value: String?): LocalDateTime? = try {
    OffsetDateTime.parse(value?.trim().orEmpty()).atZoneSameInstant(BERLIN).toLocalDateTime()
} catch (_: DateTimeException) {
    null
}

/** Local time in Europe/Berlin as the API expects it: `2026-11-11T08:30:00Z`. */
public fun toApiTimestamp(value: LocalDateTime): String =
    value.atZone(BERLIN).toInstant().truncatedTo(ChronoUnit.SECONDS).toString()

public fun todayInBerlin(now: Instant = Instant.now()): LocalDate = now.atZone(BERLIN).toLocalDate()

/** `11.11.2026` */
public fun formatDate(date: LocalDate?): String = date?.format(DATE) ?: NO_VALUE

/** `11.11.2026`, from a value of the API. */
public fun formatDate(apiValue: String?): String = formatDate(parseApiDate(apiValue))

/** `11.11.2026, 08:30`, from a point in time of the API. */
public fun formatDateTime(apiValue: String?): String = parseApiDateTime(apiValue)?.format(DATE_TIME) ?: NO_VALUE

/** `November 2026` from `2026-11`. */
public fun formatMonth(month: String?): String {
    val parts = month.orEmpty().split('-')
    val name = parts.getOrNull(1)?.toIntOrNull()?.let { MONTHS.getOrNull(it - 1) }
    return if (name == null) NO_VALUE else "$name ${parts[0]}"
}
