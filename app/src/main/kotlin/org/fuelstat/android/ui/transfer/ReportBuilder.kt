package org.fuelstat.android.ui.transfer

import org.fuelstat.android.R
import org.fuelstat.android.ui.label
import org.fuelstat.core.NO_VALUE
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.CostShare
import org.fuelstat.core.api.EntryKind
import org.fuelstat.core.api.NextChange
import org.fuelstat.core.api.ServiceOverview
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.api.TotalCostOfOwnership
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleConsumption
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.VehicleStatus
import org.fuelstat.core.formatAmount
import org.fuelstat.core.formatConsumption
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatEuroPerKm
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatNumber
import org.fuelstat.core.formatPercent
import org.fuelstat.core.parseApiDate
import java.time.LocalDate

/** Answers of the API that a report shows. For a report on total costs only [tco] is set. */
class ReportData(
    val vehicle: Vehicle,
    val categories: CategoryCatalog,
    val year: Int? = null,
    val costs: VehicleCosts? = null,
    val consumption: VehicleConsumption? = null,
    val tco: TotalCostOfOwnership? = null,
    val service: ServiceOverview? = null,
    /** Oldest first. */
    val entries: List<TimelineItem>? = null,
)

/** Arranges the values of the API as headings and tables; every number is taken over as it came. */
class ReportBuilder(private val data: ReportData, private val today: LocalDate, private val string: (Int, Array<out Any>) -> String) {
    private val blocks = mutableListOf<ReportBlock>()

    private fun text(id: Int, vararg args: Any): String = string(id, args)
    private fun left(id: Int, weight: Float) = ReportColumn(text(id), weight)
    private fun right(id: Int, weight: Float) = ReportColumn(text(id), weight, alignEnd = true)

    private fun table(title: Int, columns: List<ReportColumn>, rows: List<List<String>>, footer: List<String>? = null) =
        table(text(title), columns, rows, footer)

    private fun table(title: String, columns: List<ReportColumn>, rows: List<List<String>>, footer: List<String>? = null) {
        if (rows.isEmpty()) return
        blocks += ReportBlock.Heading(title)
        blocks += ReportBlock.Table(columns, rows, footer = footer)
    }

    private fun values(title: Int, vararg rows: Pair<String, String>?) {
        blocks += ReportBlock.Heading(text(title))
        blocks += ReportBlock.Table(
            listOf(ReportColumn("", 3f), ReportColumn("", 2f, alignEnd = true)),
            rows.filterNotNull().map { listOf(it.first, it.second) },
            header = false,
        )
    }

    fun build(): ReportDocument {
        val vehicle = data.vehicle
        data.costs?.let { figures(it) }
        data.costs?.let { costsByYear(it) }
        data.consumption?.let { consumptionByYear(it) }
        data.costs?.let { costs ->
            groups(costs.groups, costs.total.total)
            categories(costs.categories, costs.total.total, R.string.transfer_pdf_sum)
        }
        data.tco?.let { totalCosts(it, alone = data.costs == null) }
        data.service?.let { service(it) }
        data.entries?.let { entries(it) }

        val period = data.year?.toString() ?: text(R.string.transfer_pdf_whole_time)
        return ReportDocument(
            title = text(if (data.costs == null) R.string.transfer_pdf_total_title else R.string.transfer_pdf_title, vehicle.name),
            details = listOf(
                listOfNotNull(
                    vehicle.subtitle,
                    vehicle.year?.let { text(R.string.transfer_pdf_model_year, it) },
                    text(vehicle.fuelType.label),
                    vehicle.licensePlate?.takeIf { it.isNotBlank() },
                    when (vehicle.status) {
                        VehicleStatus.ACTIVE -> null
                        VehicleStatus.SOLD -> text(R.string.transfer_pdf_sold)
                        VehicleStatus.DECOMMISSIONED -> text(R.string.transfer_pdf_decommissioned)
                    },
                ).joinToString(" · "),
                text(R.string.transfer_pdf_period, period) + " · " + text(R.string.transfer_pdf_created, formatDate(today)),
            ),
            blocks = blocks,
        )
    }

    private fun figures(costs: VehicleCosts) = values(
        R.string.transfer_pdf_figures,
        text(R.string.transfer_pdf_total_costs) to formatEuro(costs.total.total),
        text(R.string.transfer_pdf_distance) to formatKm(costs.distanceKm),
        text(R.string.transfer_pdf_per_month) to formatEuro(costs.perMonth),
        text(R.string.transfer_pdf_per_km) to formatEuroPerKm(costs.costPerKm?.total),
        *energies().filter { it.avg != null && !it.minor }.map {
            text(R.string.transfer_pdf_avg_consumption, it.name.orEmpty()).replace("  ", " ") to formatConsumption(it.avg, it.unit)
        }.toTypedArray(),
    )

    private fun energies() = data.consumption?.run { energies.mapNotNull { byEnergy[it] } }.orEmpty()

    private fun inPeriod(year: Int) = data.year == null || data.year == year

    private fun costsByYear(costs: VehicleCosts) = table(
        R.string.transfer_pdf_yearly,
        listOf(left(R.string.transfer_pdf_year, 1f), right(R.string.transfer_pdf_count, 1f), right(R.string.transfer_pdf_cost, 1f)),
        costs.byYear.filter { inPeriod(it.year) }.map { listOf(it.year.toString(), it.count.toString(), formatEuro(it.total)) },
    )

    private fun consumptionByYear(consumption: VehicleConsumption) = consumption.energies.mapNotNull { consumption.byEnergy[it] }
        .forEach { energy ->
            table(
                text(R.string.transfer_pdf_yearly_energy, energy.name ?: energy.unit),
                listOf(
                    left(R.string.transfer_pdf_year, 1f), right(R.string.transfer_pdf_count, 1f),
                    right(R.string.transfer_pdf_amount, 1.4f), right(R.string.transfer_pdf_cost, 1.4f),
                    right(R.string.transfer_pdf_consumption, 1.8f), right(R.string.transfer_pdf_co2, 1.2f),
                ),
                energy.years.filter { inPeriod(it.year) }.map {
                    listOf(
                        it.year.toString(), it.fillCount.toString(), formatAmount(it.amountBought, energy.unit),
                        formatEuro(it.cost), formatConsumption(it.consumption, energy.unit),
                        it.co2Kg?.let { kg -> formatNumber(kg, maxDigits = 0) + " kg" } ?: NO_VALUE,
                    )
                },
            )
        }

    private fun shareColumns(name: Int, sum: Int) = listOf(
        left(name, 3f), right(R.string.transfer_pdf_count, 1f), right(R.string.transfer_pdf_share, 1f), right(sum, 1.4f),
    )

    private fun groups(groups: List<CostShare>, total: Double?) = table(
        R.string.transfer_pdf_by_group,
        shareColumns(R.string.transfer_pdf_group, R.string.transfer_pdf_sum),
        groups.filter { it.count > 0 }.map { group ->
            listOf(
                data.categories.groups.firstOrNull { it.key == group.key }?.name ?: group.key,
                group.count.toString(), formatPercent(group.share, 1), formatEuro(group.total),
            )
        },
        footer = listOf(text(R.string.transfer_pdf_running), "", "", formatEuro(total)),
    )

    /** The API sends a share only for the total costs; the column is left out otherwise. */
    private fun categories(shares: List<CostShare>, total: Double?, footer: Int) {
        val withShare = shares.any { it.share != null }
        val columns = shareColumns(R.string.transfer_pdf_category, R.string.transfer_pdf_sum)
        fun <T> List<T>.fit() = if (withShare) this else filterIndexed { index, _ -> index != 2 }
        table(
            R.string.transfer_pdf_by_category, columns.fit(),
            shares.map {
                listOf(categoryName(it.key), if (it.key == VALUE_LOSS) NO_VALUE else it.count.toString(), formatPercent(it.share, 1), formatEuro(it.total)).fit()
            },
            footer = listOf(text(footer), "", "", formatEuro(total)).fit(),
        )
    }

    private fun totalCosts(tco: TotalCostOfOwnership, alone: Boolean) {
        fun dated(id: Int, date: String?) =
            if (date == null) text(id) else text(R.string.transfer_pdf_dated, text(id), formatDate(date))

        fun price(value: Double?) = value?.let { formatEuro(it) } ?: text(R.string.transfer_pdf_not_given)
        val sale = tco.sale
        values(
            R.string.transfer_pdf_tco,
            if (tco.from == null || tco.to == null) null else text(R.string.transfer_pdf_ownership) to text(
                R.string.transfer_pdf_ownership_value, formatDate(tco.from), formatDate(tco.to), formatNumber(tco.ownershipMonths, maxDigits = 1),
            ),
            if (alone) text(R.string.transfer_pdf_distance) to formatKm(tco.distanceKm) else null,
            text(R.string.transfer_pdf_running) to formatEuro(tco.running.total),
            dated(R.string.transfer_pdf_purchase, tco.purchase?.date) to price(tco.purchase?.price),
            if (sale != null) dated(R.string.transfer_pdf_sale, sale.date) to price(sale.price)
            else text(R.string.transfer_pdf_residual) to price(tco.residualValue),
            text(R.string.transfer_pdf_value_loss) to formatEuro(tco.valueLoss),
            text(R.string.transfer_pdf_value_loss_year) to formatEuro(tco.valueLossPerYear),
            text(if (tco.complete) R.string.transfer_pdf_tco else R.string.transfer_pdf_tco_incomplete) to formatEuro(tco.total),
            text(R.string.transfer_pdf_per_month) to formatEuro(tco.perMonth),
            text(R.string.transfer_pdf_per_km) to formatEuroPerKm(tco.perKm),
        )
        blocks += ReportBlock.Note(text(R.string.transfer_pdf_tco_note))
        if (alone) {
            groups(tco.running.groups, tco.running.total)
            // The value loss is part of the total, so the rows add up only with it
            val loss = tco.shares.filter { it.key == VALUE_LOSS && (it.total ?: 0.0) > 0 }
            categories(tco.categories + loss, tco.total, if (tco.complete) R.string.transfer_pdf_tco else R.string.transfer_pdf_tco_incomplete)
        }
    }

    private fun service(service: ServiceOverview) {
        val changes = service.parts.flatMap { part -> part.history.map { part.name to it } }
            .filter { (_, change) -> data.year == null || parseApiDate(change.date)?.year == data.year }
            .sortedBy { it.second.date.orEmpty() }
        if (changes.isEmpty()) return
        table(
            R.string.transfer_pdf_service,
            listOf(
                left(R.string.transfer_pdf_part, 2f), right(R.string.transfer_pdf_changes, 0.8f),
                left(R.string.transfer_pdf_lifetime, 2f), left(R.string.transfer_pdf_next, 2.6f),
            ),
            service.parts.map { part ->
                val lifetime = listOfNotNull(
                    part.lifetime?.avgKm?.let { formatKm(it) },
                    part.lifetime?.avgMonths?.let { text(R.string.transfer_pdf_months, formatNumber(it, maxDigits = 1)) },
                )
                listOf(part.name, part.changes.toString(), lifetime.joinToString(" · ").ifEmpty { NO_VALUE }, next(part.next))
            },
        )
        table(
            R.string.transfer_pdf_history,
            listOf(
                left(R.string.transfer_pdf_date, 1f), left(R.string.transfer_pdf_part, 2f), right(R.string.transfer_pdf_odometer, 1f),
                right(R.string.transfer_pdf_cost, 1.2f), left(R.string.transfer_pdf_vendor, 2f),
            ),
            changes.map { (name, change) ->
                listOf(
                    formatDate(change.date), name, change.odometerKm?.let { formatNumber(it.toDouble()) }.orEmpty(),
                    change.cost?.let { formatEuro(it) } ?: text(R.string.transfer_pdf_unknown), change.vendor.orEmpty(),
                )
            },
        )
    }

    private fun next(next: NextChange?): String {
        val values = listOfNotNull(next?.dueDate?.let { formatDate(it) }, next?.dueKm?.let { formatKm(it) })
        val text = when (values.size) {
            0 -> return NO_VALUE
            1 -> values[0]
            else -> text(R.string.transfer_pdf_or, values[0], values[1])
        }
        return if (next?.source == "lifetime") text(R.string.transfer_pdf_estimated, text) else text
    }

    private fun entries(entries: List<TimelineItem>) {
        if (entries.isEmpty()) {
            blocks += ReportBlock.Heading(text(R.string.transfer_pdf_entries))
            blocks += ReportBlock.Note(text(R.string.transfer_pdf_no_entries))
        }
        table(
            R.string.transfer_pdf_entries,
            listOf(
                left(R.string.transfer_pdf_date, 1.25f), left(R.string.transfer_pdf_category, 1.5f),
                right(R.string.transfer_pdf_odometer, 1f), right(R.string.transfer_pdf_amount, 1.2f),
                right(R.string.transfer_pdf_entry_consumption, 1.6f), right(R.string.transfer_pdf_cost, 1.3f),
                left(R.string.transfer_pdf_place, 2.6f),
            ),
            entries.map { entry ->
                listOf(
                    formatDate(entry.at),
                    when (entry.kind) {
                        EntryKind.FUEL -> text(R.string.transfer_refuel)
                        EntryKind.CHARGE -> text(R.string.transfer_charge)
                        EntryKind.TRIP -> text(R.string.transfer_trip)
                        EntryKind.ODOMETER -> text(R.string.transfer_odometer)
                        EntryKind.EXPENSE -> categoryName(entry.category.orEmpty())
                    },
                    entry.odometerKm?.let { formatNumber(it.toDouble()) }.orEmpty(),
                    entry.amount?.let { formatAmount(it, entry.unit) } ?: entry.distanceKm?.let { formatKm(it, 1) }.orEmpty(),
                    entry.consumption?.let { formatConsumption(it, entry.unit) }.orEmpty(),
                    if (entry.kind == EntryKind.TRIP || entry.kind == EntryKind.ODOMETER) "" else entry.cost?.let { formatEuro(it) }.orEmpty(),
                    listOfNotNull(route(entry), entry.place, entry.description).filter { it.isNotBlank() }.joinToString(", "),
                )
            },
        )
    }

    private fun route(entry: TimelineItem): String? {
        val from = entry.startPlace
        val to = entry.endPlace
        return if (from != null && to != null) text(R.string.transfer_pdf_route, from, to) else from ?: to
    }

    /** Fill-ups come split by unit: `Tankfuellung:kwh`. */
    private fun categoryName(key: String): String = when {
        key == VALUE_LOSS -> text(R.string.transfer_pdf_value_loss)
        key == "$FILLUP:kwh" -> text(R.string.transfer_charge)
        key.startsWith(FILLUP) -> text(R.string.transfer_refuel)
        else -> data.categories.category(key)?.name ?: key
    }

    private companion object {
        const val FILLUP = "Tankfuellung"
        const val VALUE_LOSS = "wertverlust"
    }
}
