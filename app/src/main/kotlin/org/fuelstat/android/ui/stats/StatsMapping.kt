package org.fuelstat.android.ui.stats

import androidx.annotation.StringRes
import org.fuelstat.android.R
import org.fuelstat.android.design.StatTileData
import org.fuelstat.core.NO_VALUE
import org.fuelstat.core.api.ChargeType
import org.fuelstat.core.api.EnergyConsumption
import org.fuelstat.core.api.PrimaryMetric
import org.fuelstat.core.api.VehicleConsumption
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.VehicleStats
import org.fuelstat.core.formatAmount
import org.fuelstat.core.formatConsumption
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatEuroPer100Km
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatMonth
import org.fuelstat.core.formatNumber
import org.fuelstat.core.formatPercent
import org.fuelstat.core.formatUnitPrice
import org.fuelstat.core.unitLabel

// Turns answers of the API into what the screen shows. Values are selected, ordered and formatted here, never calculated.

/** String resources, as a function so that the mapping needs no Context. */
fun interface Texts {
    operator fun invoke(@StringRes id: Int, vararg args: Any): String
}

/** Colour of a series or share, resolved in the UI because it depends on light and dark mode. */
sealed interface ColorRef {
    data class Energy(val key: String?) : ColorRef

    /** Colour from `GET /categories`. */
    data class Hex(val value: String) : ColorRef

    /** Fill-ups in the energy colour of the vehicle. */
    data object VehicleEnergy : ColorRef
    data object Brand : ColorRef
    data object Neutral : ColorRef
}

/** Line of a card; [detail] stands below the value. A [value] of [NO_VALUE] is spoken as "keine Angabe". */
data class StatRow(val label: String, val value: String, val detail: String? = null)

data class SeriesData(val name: String, val color: ColorRef, val values: List<Double?>)

/** Chart with its spoken [summary]; the list of values is part of the chart component. */
data class ChartData(val labels: List<String>, val series: List<SeriesData>, val summary: String, val limited: Boolean = false)

data class EnergyCard(val title: String, val color: ColorRef, val rows: List<StatRow>, val note: String? = null)

/** Chart of one energy; [chart] is null while there is too little data. */
data class EnergyChart(val title: String, val unit: String, val chart: ChartData?)

data class RateSection(val chart: ChartData?, val rows: List<StatRow>)

data class YearCard(val title: String, val rows: List<StatRow>)

data class ChargeSection(val shares: List<ShareData>, val rows: List<StatRow>, val summary: String, val home: String?, val typed: String?)

data class ShareData(val name: String, val value: Double, val color: ColorRef, val formatted: String)

data class Co2Section(val rows: List<StatRow>, val sources: List<String>)

/** Most points a chart shows; more would be too narrow to read on a phone. */
internal const val MAX_MONTHS = 36
internal const val MAX_SEGMENTS = 60

/** `Nov 25` in a chart over several years, `Nov` within one year. */
internal fun shortMonth(month: String, withYear: Boolean): String {
    val full = formatMonth(month)
    if (full == NO_VALUE) return month
    return full.take(3) + if (withYear) " " + month.substring(2, 4) else ""
}

/** Years to choose from, newest first. */
fun availableYears(costs: VehicleCosts?, consumption: VehicleConsumption?): List<Int> =
    (costs?.years.orEmpty() + consumption?.orderedEnergies().orEmpty().flatMap { e -> e.years.map { it.year } })
        .distinct().sortedDescending()

/** Energies in the order of the API; servers without `byEnergy` only know units. */
internal fun VehicleConsumption.orderedEnergies(): List<EnergyConsumption> =
    energies.mapNotNull { byEnergy[it] }
        .ifEmpty { byEnergy.values.toList() }
        .ifEmpty { units.mapNotNull { byUnit[it] } }

private val VehicleConsumption.showsCosts: Boolean get() = primary?.metric == "costPer100km"

private fun VehicleConsumption.mainEnergy(): EnergyConsumption? =
    orderedEnergies().let { all -> all.firstOrNull { !it.minor && it.unit == primary?.unit } ?: all.firstOrNull { !it.minor } }

private fun energyName(e: EnergyConsumption, t: Texts): String =
    e.name ?: if (e.unit == "kwh") t(R.string.stats_electricity) else t(R.string.stats_fuel)

private fun energyColor(e: EnergyConsumption) =
    if (e.energy != null) ColorRef.Energy(e.energy) else if (e.unit == "kwh") ColorRef.Energy("electricity") else ColorRef.VehicleEnergy

private fun value(number: Double?, digits: Int): String? = number?.let { formatNumber(it, digits, digits) }

private fun join(vararg parts: String?): String? = parts.filterNotNull().filter { it != NO_VALUE }.joinToString(" · ").ifEmpty { null }

// ---------- Consumption ----------

/** True when nothing was refuelled or charged yet (in [year]). */
fun consumptionIsEmpty(c: VehicleConsumption, year: Int?): Boolean = c.orderedEnergies().none { e ->
    if (year == null) e.fillCount > 0 else e.years.any { it.year == year && it.fillCount > 0 }
}

/** The key figure the API names in `primary`, for the whole time or [year]. */
fun primaryTile(c: VehicleConsumption, year: Int?, t: Texts): StatTileData {
    val main = c.mainEnergy()
    if (c.showsCosts) {
        val period = c.costPer100kmPeriods?.years?.firstOrNull { it.period == year?.toString() }
        return StatTileData(
            label = t(R.string.stats_energy_cost),
            value = value(if (year == null) c.primary?.value else period?.costPer100km, 2),
            unit = t(R.string.stats_unit_euro_100km),
            trend = join(
                (if (year == null) c.energyCost else period?.cost)?.let { t(R.string.stats_total_of, formatEuro(it)) },
                c.electricShare?.takeIf { year == null }?.let { t(R.string.stats_electric_share_of_cost, formatPercent(it)) },
            ),
        )
    }
    val metric = c.primary ?: PrimaryMetric("consumption", main?.unit, main?.avg)
    val unit = metric.unit ?: main?.unit
    return StatTileData(
        label = t(R.string.stats_avg_consumption),
        value = value(if (year == null) metric.value else main?.years?.firstOrNull { it.year == year }?.consumption, 1),
        unit = "${unitLabel(unit)}/100 km",
        trend = if (year == null && main?.avgMethod == "sum") t(R.string.stats_avg_from_sum) else null,
    )
}

/** Energy costs next to the key figure; for vehicles whose key figure already is a cost there is nothing to add. */
fun energyCostTiles(c: VehicleConsumption, year: Int?, t: Texts): List<StatTileData> {
    if (c.showsCosts) return emptyList()
    val period = c.costPer100kmPeriods?.years?.firstOrNull { it.period == year?.toString() }
    val cost = if (year == null) c.energyCost else period?.cost
    return listOf(
        StatTileData(
            t(R.string.stats_energy_cost),
            value(if (year == null) c.costPer100km else period?.costPer100km, 2),
            t(R.string.stats_unit_euro_100km),
        ),
        StatTileData(t(R.string.stats_energy_cost_total), value(cost, 2), "€"),
    )
}

/** One card per energy with average, current, lowest and highest consumption, amount and price. */
fun energyCards(c: VehicleConsumption, stats: VehicleStats?, year: Int?, t: Texts): List<EnergyCard> {
    val all = c.orderedEnergies()
    return all.mapNotNull { e ->
        val rows = mutableListOf<StatRow>()
        if (year == null) {
            if (e.minor) {
                rows += StatRow(t(R.string.stats_avg_consumption), NO_VALUE, t(R.string.stats_minor))
            } else {
                if (all.size > 1) rows += StatRow(t(R.string.stats_avg_consumption), formatConsumption(e.avg, e.unit))
                val trend = (stats?.energies?.get(e.energy) ?: stats?.units?.get(e.unit))?.trend
                trend?.current?.let { rows += StatRow(t(R.string.stats_current), formatConsumption(it, e.unit)) }
                e.min?.let { rows += StatRow(t(R.string.stats_min), formatConsumption(it, e.unit)) }
                e.max?.let { rows += StatRow(t(R.string.stats_max), formatConsumption(it, e.unit)) }
            }
            rows += StatRow(t(R.string.stats_bought), formatAmount(e.amountBought, e.unit), t(R.string.stats_times, e.fillCount))
            rows += StatRow(
                t(R.string.stats_costs), formatEuro(e.cost),
                e.avgPrice?.let { t(R.string.stats_average_of, formatUnitPrice(it, e.unit)) },
            )
            if (all.size > 1 && e.costShare != null) rows += StatRow(t(R.string.stats_share_energy_cost), formatPercent(e.costShare))
        } else {
            val y = e.years.firstOrNull { it.year == year } ?: return@mapNotNull null
            if (e.minor) {
                rows += StatRow(t(R.string.stats_avg_consumption), NO_VALUE, t(R.string.stats_minor))
            } else if (all.size > 1) {
                rows += StatRow(t(R.string.stats_avg_consumption), formatConsumption(y.consumption, e.unit))
            }
            rows += StatRow(t(R.string.stats_bought), formatAmount(y.amountBought, e.unit), t(R.string.stats_times, y.fillCount))
            rows += StatRow(t(R.string.stats_costs), formatEuro(y.cost))
            y.co2Kg?.let { rows += StatRow(t(R.string.stats_co2), kilograms(it)) }
        }
        val note = if (year == null && all.size > 1 && !e.minor && e.avgMethod == "sum") t(R.string.stats_avg_from_sum) else null
        EnergyCard(energyName(e, t), energyColor(e), rows, note)
    }
}

private fun kilograms(kg: Double) = "${formatNumber(kg, 0, 0)} kg"

/** Consumption per month, one chart per energy because the units differ. */
fun monthCharts(c: VehicleConsumption, year: Int?, t: Texts): List<EnergyChart> = consumptionCharts(c, t) { e ->
    val points = e.months.filter { it.consumption != null && (year == null || it.month.startsWith("$year-")) }
        .sortedBy { it.month }.map { Point(shortMonth(it.month, year == null), formatMonth(it.month), it.consumption!!) }
    chart(points, MAX_MONTHS, 1, energyName(e, t), energyColor(e), t) { formatConsumption(it, e.unit) }
}

/** Consumption between full fill-ups or known charge levels. */
fun segmentCharts(c: VehicleConsumption, year: Int?, t: Texts): List<EnergyChart> = consumptionCharts(c, t) { e ->
    val points = e.segments.filter { it.consumption != null && (year == null || formatDate(it.date).endsWith(".$year")) }
        .sortedBy { it.date }.map {
            val date = formatDate(it.date)
            Point(if (date.length == 10) date.take(6) + date.takeLast(2) else date, date, it.consumption!!)
        }
    chart(points, MAX_SEGMENTS, 2, energyName(e, t), energyColor(e), t) { formatConsumption(it, e.unit) }
}

private fun consumptionCharts(c: VehicleConsumption, t: Texts, build: (EnergyConsumption) -> ChartData?): List<EnergyChart> {
    val shown = c.orderedEnergies().filter { !it.minor }
    return shown.map { e ->
        val unit = "${unitLabel(e.unit)}/100 km"
        EnergyChart(if (shown.size > 1) "${energyName(e, t)}, $unit" else unit, e.unit, build(e))
    }
}

private class Point(val label: String, val spoken: String, val value: Double)

private fun chart(
    all: List<Point>, max: Int, min: Int, name: String, color: ColorRef, t: Texts, format: (Double) -> String,
): ChartData? {
    if (all.size < min) return null
    val points = all.takeLast(max)
    val low = points.minBy { it.value }
    val high = points.maxBy { it.value }
    val last = points.last()
    return ChartData(
        labels = points.map { it.label },
        series = listOf(SeriesData(name, color, points.map { it.value })),
        summary = t(
            R.string.stats_chart_summary, name, format(last.value), last.spoken,
            format(low.value), low.spoken, format(high.value), high.spoken,
        ),
        limited = all.size > max,
    )
}

/** Energy costs per 100 km for vehicles with two energies (plug-in hybrid); null for all others. */
fun rateSection(c: VehicleConsumption, year: Int?, t: Texts): RateSection? {
    val periods = c.costPer100kmPeriods?.takeIf { c.showsCosts } ?: return null
    val points = periods.months.filter { it.costPer100km != null && (year == null || it.period.startsWith("$year-")) }
        .sortedBy { it.period }.map { Point(shortMonth(it.period, year == null), formatMonth(it.period), it.costPer100km!!) }
    val rows = if (year != null) emptyList() else listOfNotNull(
        periods.best?.let { StatRow(t(R.string.stats_best_month), formatEuroPer100Km(it.costPer100km), formatMonth(it.period)) },
        periods.worst?.let { StatRow(t(R.string.stats_worst_month), formatEuroPer100Km(it.costPer100km), formatMonth(it.period)) },
    ) + periods.years.filter { it.costPer100km != null }
        .map { StatRow(it.period, formatEuroPer100Km(it.costPer100km), it.distanceKm?.let { km -> formatKm(km) }) }
    val chart = chart(points, MAX_MONTHS, 1, t(R.string.stats_energy_cost), ColorRef.Brand, t, ::formatEuroPer100Km)
    return if (chart == null && rows.isEmpty()) null else RateSection(chart, rows)
}

/** Every year with consumption, amount, costs and CO₂ of each energy. */
fun yearCards(c: VehicleConsumption, t: Texts): List<YearCard> {
    val all = c.orderedEnergies()
    val years = all.flatMap { e -> e.years.filter { it.fillCount > 0 }.map { it.year } }.distinct().sortedDescending()
    return years.map { year ->
        YearCard(
            year.toString(),
            all.mapNotNull { e ->
                val y = e.years.firstOrNull { it.year == year && it.fillCount > 0 } ?: return@mapNotNull null
                StatRow(
                    label = energyName(e, t),
                    value = if (e.minor) NO_VALUE else formatConsumption(y.consumption, e.unit),
                    detail = join(
                        formatAmount(y.amountBought, e.unit), formatEuro(y.cost),
                        y.co2Kg?.let { t(R.string.stats_co2_amount, kilograms(it)) },
                    ),
                )
            },
        )
    }
}

/** CO₂ over the whole time with the origin of the factors; null when the API has no value. */
fun co2Section(c: VehicleConsumption, t: Texts): Co2Section? {
    val total = c.co2?.totalKg ?: return null
    return Co2Section(
        rows = listOfNotNull(
            StatRow(t(R.string.stats_co2_total), kilograms(total)),
            StatRow(t(R.string.stats_co2_per_km), c.co2?.gPerKm?.let { "${formatNumber(it, 0, 0)} g/km" } ?: NO_VALUE),
        ),
        sources = c.orderedEnergies().mapNotNull { e ->
            val factor = e.co2?.factor ?: return@mapNotNull null
            val text = t(R.string.stats_co2_factor, formatNumber(factor, 0, 3), unitLabel(e.unit))
            when {
                e.unit != "kwh" -> t(R.string.stats_co2_source_fuel, energyName(e, t), text)
                e.co2?.source == "vehicle" -> t(R.string.stats_co2_source_vehicle, text)
                else -> t(R.string.stats_co2_source_grid, text)
            }
        },
    )
}

/** Charging by type; null for vehicles that do not charge or have no charge with a type. */
fun chargeSection(c: VehicleConsumption, t: Texts): ChargeSection? {
    val charge = c.chargeTypes?.takeIf { (it.typedShare ?: 0.0) > 0 } ?: return null
    fun name(type: ChargeType?) = t(
        when (type) {
            ChargeType.HOME -> R.string.stats_charge_home
            ChargeType.AC_PUBLIC -> R.string.stats_charge_ac
            ChargeType.DC -> R.string.stats_charge_dc
            ChargeType.UNKNOWN -> R.string.stats_charge_other
            null -> R.string.stats_charge_none
        },
    )
    val shares = charge.types.mapNotNull { type ->
        val share = type.share ?: return@mapNotNull null
        val color = when (type.type) {
            ChargeType.HOME -> ColorRef.Energy("electricity")
            ChargeType.AC_PUBLIC -> ColorRef.Brand
            ChargeType.DC -> ColorRef.Energy("diesel")
            else -> ColorRef.Neutral
        }
        ShareData(name(type.type), share, color, formatPercent(share))
    }
    val biggest = shares.maxByOrNull { it.value }
    return ChargeSection(
        shares = shares,
        rows = charge.types.map { type ->
            StatRow(
                name(type.type),
                formatUnitPrice(type.avgPrice, "kwh"),
                join(
                    t(R.string.stats_times, type.count), formatAmount(type.amount, "kwh"),
                    type.avgPowerKw?.let { t(R.string.stats_average_of, "${formatNumber(it, 0, 1)} kW") },
                ),
            )
        },
        summary = biggest?.let { t(R.string.stats_biggest_share, it.name, it.formatted) } ?: t(R.string.stats_charging),
        home = charge.homeShare?.let { t(R.string.stats_charge_home_share, formatPercent(it)) },
        typed = charge.typedShare?.takeIf { it < 100 }?.let { t(R.string.stats_charge_typed_share, formatPercent(it)) },
    )
}

/** Prices per grade, only where one energy has several grades or a premium grade; otherwise the cards say it all. */
fun fuelRows(c: VehicleConsumption, t: Texts): List<StatRow> {
    val fuels = c.byFuel.values
    if (fuels.none { it.premium } && fuels.groupBy { it.energy }.none { it.value.size > 1 }) return emptyList()
    return fuels.map { f ->
        StatRow(
            f.name ?: f.fuel,
            formatUnitPrice(f.avgPrice, f.unit),
            join(
                t(R.string.stats_times, f.fillCount),
                f.shareOfEnergy?.let { t(R.string.stats_share, formatPercent(it)) },
                f.markup?.perUnit?.let { markup ->
                    val percent = f.markup?.percent?.let { " (${formatPercent(it, 1)})" }.orEmpty()
                    t(R.string.stats_markup, formatUnitPrice(markup, f.unit) + percent)
                },
            ),
        )
    }
}
