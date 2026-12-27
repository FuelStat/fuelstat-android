package org.fuelstat.android.ui.stats

import org.fuelstat.android.R
import org.fuelstat.android.design.StatTileData
import org.fuelstat.core.api.BudgetPeriod
import org.fuelstat.core.api.BudgetStatus
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.TotalCostOfOwnership
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.VehicleStatus
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatMonth
import org.fuelstat.core.formatNumber
import org.fuelstat.core.formatPercent

private const val FUEL = "Tankfuellung"
private const val FUEL_GROUP = "kraftstoff"
private const val VALUE_LOSS = "wertverlust"

/** Names, colours and symbols of cost keys from `GET /categories`; keys of a newer server stay readable. */
class CostNames(private val catalog: CategoryCatalog?, private val t: Texts) {
    /** `Tankfuellung:kwh`, `Versicherung`, `custom:<uuid>` or free text from an old import. */
    fun category(key: String): String = when {
        key == "$FUEL:kwh" -> t(R.string.stats_charging_kind)
        isFuel(key) -> t(R.string.stats_fuelling_kind)
        else -> catalog?.category(key)?.name ?: if (key.startsWith("custom:")) t(R.string.stats_other_category) else key
    }

    fun categoryColor(key: String): ColorRef = when {
        key == "$FUEL:kwh" -> ColorRef.Energy("electricity")
        isFuel(key) -> ColorRef.VehicleEnergy
        else -> catalog?.category(key)?.color?.let(ColorRef::Hex) ?: ColorRef.Neutral
    }

    fun categoryIcon(key: String): String? = catalog?.category(if (isFuel(key)) FUEL else key)?.icon

    fun group(key: String): String = when (key) {
        VALUE_LOSS -> t(R.string.stats_value_loss)
        else -> catalog?.groups?.firstOrNull { it.key == key }?.name ?: t(R.string.stats_other_costs)
    }

    fun groupColor(key: String): ColorRef = when (key) {
        FUEL_GROUP -> ColorRef.VehicleEnergy
        VALUE_LOSS -> ColorRef.Neutral
        else -> catalog?.groups?.firstOrNull { it.key == key }?.color?.let(ColorRef::Hex) ?: ColorRef.Neutral
    }

    private fun isFuel(key: String) = key == FUEL || key.startsWith("$FUEL:")
}

/** Text for the entry search that finds the category: the API searches the key, fill-ups without their unit. */
fun entriesQuery(categoryKey: String): String = categoryKey.substringBefore(":").takeIf { it == FUEL } ?: categoryKey

data class TcoCard(
    val total: String,
    val complete: Boolean,
    val untilSale: Boolean,
    val tiles: List<StatTileData>,
    val explanation: List<StatRow>,
    /** What is missing for the loss of value; null when it is known. */
    val missing: String?,
    val shares: List<ShareData>,
    val sharesSummary: String,
)

/** Total costs; null as long as there are neither costs nor a purchase price. */
fun tcoCard(tco: TotalCostOfOwnership, names: CostNames, t: Texts): TcoCard? {
    if ((tco.running.total ?: 0.0) <= 0 && tco.purchase?.price == null) return null
    val sold = tco.status == VehicleStatus.SOLD || tco.sale != null || tco.valueBasis == "sale"
    val lossMissing = tco.valueLoss == null
    val shares = tco.shares.filter { (it.total ?: 0.0) > 0 }.map {
        val percent = it.share?.let { share -> " (${formatPercent(share)})" }.orEmpty()
        ShareData(names.group(it.key), it.total ?: 0.0, names.groupColor(it.key), formatEuro(it.total) + percent)
    }
    val needed = listOfNotNull(
        t(R.string.stats_missing_purchase).takeIf { tco.purchase?.price == null },
        t(if (sold) R.string.stats_missing_sale else R.string.stats_missing_residual).takeIf { tco.valueBasis == null },
    )
    return TcoCard(
        total = formatEuro(tco.total),
        complete = tco.complete,
        untilSale = sold,
        tiles = listOf(
            StatTileData(
                t(R.string.stats_per_month), tco.perMonth?.let { formatNumber(it, 2, 2) }, "€",
                tco.ownershipMonths?.let { t(R.string.stats_ownership_months, formatNumber(it, 0, 1)) },
            ),
            StatTileData(
                t(R.string.stats_per_km), tco.perKm?.let { formatNumber(it, 2, 2) }, "€/km",
                tco.distanceKm?.takeIf { it > 0 }?.let { formatKm(it) } ?: t(R.string.stats_odometer_missing),
            ),
        ),
        explanation = listOf(
            StatRow(t(R.string.stats_running_costs), formatEuro(tco.running.total)),
            StatRow(
                t(R.string.stats_value_loss), formatEuro(tco.valueLoss),
                tco.valueLossPerYear?.let { t(R.string.stats_per_year_amount, formatEuro(it)) },
            ),
        ),
        missing = when {
            !lossMissing -> null
            needed.isEmpty() -> t(R.string.stats_value_loss_unknown)
            else -> t(R.string.stats_value_loss_missing, needed.joinToString(t(R.string.stats_and)))
        },
        shares = shares,
        sharesSummary = shares.maxByOrNull { it.value }?.let { t(R.string.stats_biggest_share, it.name, it.formatted) }.orEmpty(),
    )
}

fun costsAreEmpty(costs: VehicleCosts): Boolean =
    (costs.total.total ?: 0.0) == 0.0 && costs.categories.none { it.count > 0 }

/**
 * Figures of the period. Over the whole time the total costs card already names sum, month and kilometre with other
 * bases, so [withSums] is false next to it (shared design: one figure for the total costs).
 */
fun costTiles(costs: VehicleCosts, year: Int?, withSums: Boolean, t: Texts): List<StatTileData> {
    fun euro(value: Double?) = value?.let { formatNumber(it, 2, 2) }
    val tiles = mutableListOf<StatTileData>()
    if (withSums) {
        tiles += StatTileData(t(R.string.stats_expenses), euro(costs.total.total), "€")
        tiles += StatTileData(
            t(R.string.stats_per_month), euro(costs.perMonth), "€",
            t(if (costs.monthCount == 1) R.string.stats_month_one else R.string.stats_months, costs.monthCount),
        )
        tiles += StatTileData(
            t(R.string.stats_per_km), euro(costs.costPerKm?.total), "€/km",
            costs.distanceKm?.takeIf { it > 0 }?.let { formatKm(it) } ?: t(R.string.stats_odometer_missing),
        )
    }
    if (year == null) {
        costs.currentMonth?.let {
            tiles += StatTileData(t(R.string.stats_this_month), euro(it.total), "€", it.month?.let(::formatMonth))
        }
        costs.previousMonth?.let {
            tiles += StatTileData(t(R.string.stats_last_month), euro(it.total), "€", it.month?.let(::formatMonth))
        }
    }
    costs.costPerKm?.energy?.let { tiles += StatTileData(t(R.string.stats_energy_per_km), euro(it), "€/km") }
    costs.maintenancePer10000Km?.let {
        tiles += StatTileData(t(R.string.stats_maintenance), formatNumber(it, 0, 0), t(R.string.stats_unit_10000km))
    }
    return tiles
}

/** Costs per month, stacked by cost group; a chosen year always has twelve months. */
fun costMonthsChart(costs: VehicleCosts, names: CostNames, year: Int?, t: Texts): ChartData? {
    val byMonth = costs.months.associateBy { it.month }
    val keys = if (year != null) (1..12).map { "%d-%02d".format(java.util.Locale.ROOT, year, it) } else byMonth.keys.sorted()
    val shown = keys.takeLast(MAX_MONTHS)
    val withCosts = shown.mapNotNull { byMonth[it] }.filter { (it.total ?: 0.0) > 0 }
    if (withCosts.isEmpty()) return null
    val present = withCosts.flatMap { month -> month.byGroup.filterValues { (it ?: 0.0) > 0 }.keys }.distinct()
    val order = costs.groups.map { it.key }
    val series = present.sortedBy { key -> order.indexOf(key).let { if (it < 0) order.size else it } }.map { key ->
        SeriesData(names.group(key), names.groupColor(key), shown.map { byMonth[it]?.byGroup?.get(key)?.takeIf { v -> v > 0 } })
    }.ifEmpty { listOf(SeriesData(t(R.string.stats_expenses), ColorRef.Brand, shown.map { byMonth[it]?.total })) }
    val high = withCosts.maxBy { it.total ?: 0.0 }
    val last = withCosts.maxBy { it.month }
    return ChartData(
        labels = shown.map { shortMonth(it, year == null) },
        series = series,
        summary = t(
            R.string.stats_cost_months_summary,
            formatEuro(last.total), formatMonth(last.month), formatEuro(high.total), formatMonth(high.month),
        ),
        limited = keys.size > MAX_MONTHS,
    )
}

/** Row with a bar; [fraction] is only the length of the bar, [query] opens the matching entries. */
data class CostRow(
    val name: String, val amount: String, val detail: String?, val color: ColorRef, val fraction: Float, val query: String? = null,
)

fun groupRows(costs: VehicleCosts, names: CostNames, t: Texts): List<CostRow> =
    costs.groups.filter { (it.total ?: 0.0) > 0 }.sortedByDescending { it.total }.map {
        CostRow(
            names.group(it.key), formatEuro(it.total),
            listOfNotNull(it.share?.let { s -> formatPercent(s) }, entryCount(it.count, t)).joinToString(" · "),
            names.groupColor(it.key), ((it.share ?: 0.0) / 100).toFloat().coerceIn(0f, 1f),
        )
    }

/** Categories by amount. The API sends no share for them, so the bar is relative to the biggest category. */
fun categoryRows(costs: VehicleCosts, names: CostNames, t: Texts): List<CostRow> {
    val sorted = costs.categories.filter { (it.total ?: 0.0) > 0 }.sortedByDescending { it.total }
    val biggest = sorted.firstOrNull()?.total ?: return emptyList()
    return sorted.map {
        CostRow(
            names.category(it.key), formatEuro(it.total), entryCount(it.count, t), names.categoryColor(it.key),
            ((it.total ?: 0.0) / biggest).toFloat(), entriesQuery(it.key),
        )
    }
}

private fun entryCount(count: Int, t: Texts): String =
    if (count == 1) t(R.string.stats_entry_one) else t(R.string.stats_entries, count)

data class YearComparison(val chart: ChartData, val years: List<YearCard>)

/** Yearly totals by cost group; null with fewer than two years. */
fun yearComparison(costs: VehicleCosts, names: CostNames, t: Texts): YearComparison? {
    val years = costs.byYear.filter { (it.total ?: 0.0) > 0 }.sortedBy { it.year }
    if (years.size < 2) return null
    val keys = years.flatMap { y -> y.byGroup.filterValues { (it ?: 0.0) > 0 }.keys }.distinct()
    val high = years.maxBy { it.total ?: 0.0 }
    val last = years.last()
    return YearComparison(
        ChartData(
            labels = years.map { it.year.toString() },
            series = keys.map { key -> SeriesData(names.group(key), names.groupColor(key), years.map { it.byGroup[key]?.takeIf { v -> v > 0 } }) }
                .ifEmpty { listOf(SeriesData(t(R.string.stats_expenses), ColorRef.Brand, years.map { it.total })) },
            summary = t(
                R.string.stats_years_summary,
                last.year.toString(), formatEuro(last.total), high.year.toString(), formatEuro(high.total),
            ),
        ),
        years.reversed().map { YearCard(it.year.toString(), listOf(StatRow(t(R.string.stats_sum), formatEuro(it.total), entryCount(it.count, t)))) },
    )
}

data class ExpenseRow(val id: String, val title: String, val subtitle: String, val amount: String, val icon: String?, val color: ColorRef)

fun expenseRows(costs: VehicleCosts, names: CostNames): List<ExpenseRow> = costs.largestExpenses.map { e ->
    val category = names.category(e.category)
    val title = e.description?.takeIf { it.isNotBlank() } ?: category
    ExpenseRow(
        e.id, title,
        listOfNotNull(formatDate(e.at), category.takeIf { it != title }, e.vendor?.takeIf { it.isNotBlank() }).joinToString(" · "),
        formatEuro(e.cost), names.categoryIcon(e.category), names.categoryColor(e.category),
    )
}

// ---------- Budget ----------

/** `ok`, `near`, `over` of the API; anything else is shown without a judgement. */
enum class BudgetLevel { OK, NEAR, OVER, UNKNOWN }

/** Actual against budget; [fraction] is the length of the bar. */
data class BudgetMeter(val label: String, val text: String, val status: String?, val level: BudgetLevel, val fraction: Float)

data class BudgetCard(
    val year: String,
    val hasBudget: Boolean,
    /** Month and year with a total budget; empty without one. */
    val meters: List<BudgetMeter>,
    /** Actual costs, shown when there is no total budget. */
    val actual: List<StatRow>,
    val groupTitle: String,
    val groups: List<BudgetMeter>,
    val forecastTotal: String,
    val forecastText: String,
    val forecastOver: Boolean,
    val items: List<StatRow>,
)

private fun level(status: String?) = when (status) {
    "ok" -> BudgetLevel.OK
    "near" -> BudgetLevel.NEAR
    "over" -> BudgetLevel.OVER
    else -> BudgetLevel.UNKNOWN
}

private fun meter(label: String, actual: Double?, budget: Double, percent: Int?, status: String?, t: Texts): BudgetMeter {
    val level = level(status)
    val judgement = when (level) {
        BudgetLevel.OK -> t(R.string.stats_budget_ok)
        BudgetLevel.NEAR -> t(R.string.stats_budget_near)
        BudgetLevel.OVER -> t(R.string.stats_budget_over)
        BudgetLevel.UNKNOWN -> null
    }
    return BudgetMeter(
        label = label,
        text = t(R.string.stats_budget_of, formatEuro(actual), formatEuro(budget)),
        status = listOfNotNull(percent?.let { formatPercent(it.toDouble()) }, judgement).joinToString(", ").ifEmpty { null },
        level = level,
        fraction = ((percent ?: 0) / 100f).coerceIn(0f, 1f),
    )
}

private fun totalMeter(label: String, period: BudgetPeriod, t: Texts) =
    period.budget?.let { meter(label, period.actual, it, period.percent, period.status, t) }

fun budgetCard(status: BudgetStatus, t: Texts): BudgetCard {
    val month = formatMonth(status.month.period)
    val yearLabel = t(R.string.stats_so_far, status.year.period)
    val meters = listOfNotNull(totalMeter(month, status.month, t), totalMeter(yearLabel, status.year, t))
    val forecast = status.forecast
    val items = forecast.items.filter { it.amount != null || it.dueDate != null }.map { item ->
        val basis = when (item.basis) {
            "previous_year" -> R.string.stats_basis_previous_year
            "average" -> R.string.stats_basis_average
            "average_12_months" -> R.string.stats_basis_average_12
            "due" -> R.string.stats_basis_due
            "overdue" -> R.string.stats_basis_overdue
            else -> null
        }
        StatRow(
            item.label,
            item.amount?.let { formatEuro(it) } ?: t(R.string.stats_amount_unknown),
            listOfNotNull(basis?.let { t(it) }, item.dueDate?.let { formatDate(it) }).joinToString(" · ").ifEmpty { null },
        )
    }
    return BudgetCard(
        year = status.year.period,
        hasBudget = status.budget != null,
        meters = meters,
        actual = if (meters.isNotEmpty()) emptyList() else listOf(
            StatRow(month, formatEuro(status.month.actual)),
            StatRow(yearLabel, formatEuro(status.year.actual)),
        ),
        groupTitle = t(R.string.stats_budget_groups_in, month),
        groups = status.month.byGroup.mapNotNull { g ->
            g.budget?.let { meter(g.name ?: t(R.string.stats_other_costs), g.actual, it, g.percent, g.status, t) }
        },
        forecastTotal = formatEuro(forecast.total),
        forecastText = when (forecast.exceedsBudget) {
            true -> forecast.overBy?.let { t(R.string.stats_forecast_over, formatEuro(it)) } ?: t(R.string.stats_forecast_over_unknown)
            false -> t(R.string.stats_forecast_ok)
            null -> t(R.string.stats_forecast_expected, formatEuro(forecast.expected))
        },
        forecastOver = forecast.exceedsBudget == true,
        items = if (items.isEmpty()) items else listOf(StatRow(yearLabel, formatEuro(forecast.actual))) + items,
    )
}

/** Amounts typed into the budget form; [groups] by key. */
data class BudgetInput(val monthlyTotal: Double?, val groups: Map<String, Double>)
