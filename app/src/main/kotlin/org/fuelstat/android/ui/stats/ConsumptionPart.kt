package org.fuelstat.android.ui.stats

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.fuelstat.android.R
import org.fuelstat.android.design.BarChart
import org.fuelstat.android.design.LineChart
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.ShareBar
import org.fuelstat.android.design.StatTile
import org.fuelstat.android.design.StatTileGrid
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.VehicleConsumption
import org.fuelstat.core.api.VehicleStats
import org.fuelstat.core.formatConsumption
import org.fuelstat.core.formatEuroPer100Km
import org.fuelstat.core.formatNumber

/** Part "Verbrauch" (web: tabs/statistiken.php). */
@Composable
internal fun ConsumptionPart(state: StatsState, actions: StatsActions) {
    val fuelType = state.vehicle?.fuelType ?: FuelType.OTHER
    Section(state.data.consumption, actions.onRetry, height = 320) { consumption ->
        if (consumptionIsEmpty(consumption, state.year)) {
            if (state.year == null) {
                EmptyNote(stringResource(R.string.stats_empty_title), stringResource(R.string.stats_empty_text))
            } else {
                EmptyNote(
                    stringResource(R.string.stats_empty_year_title, state.year),
                    stringResource(R.string.stats_empty_year_text),
                )
            }
        } else {
            ConsumptionSections(consumption, state.data.stats.data, state.year, fuelType)
        }
    }
}

@Composable
private fun ConsumptionSections(c: VehicleConsumption, stats: VehicleStats?, year: Int?, fuelType: FuelType) {
    val t = rememberTexts()
    StatTile(primaryTile(c, year, t), Modifier.fillMaxWidth())
    val tiles = energyCostTiles(c, year, t)
    if (tiles.isNotEmpty()) StatTileGrid(tiles)

    energyCards(c, stats, year, t).forEach { card ->
        SectionCard(card.title, card.note) { ValueRows(card.rows) }
    }

    val months = monthCharts(c, year, t)
    if (months.isNotEmpty()) {
        SectionCard(stringResource(R.string.stats_months_title)) {
            EnergyCharts(months) { chart, unit ->
                BarChart(
                    chart.labels, chart.resolvedSeries(fuelType), chart.summary,
                    { formatConsumption(it, unit) }, axisFormat = ::axisNumber,
                )
            }
        }
    }
    val segments = segmentCharts(c, year, t)
    if (segments.isNotEmpty()) {
        SectionCard(stringResource(R.string.stats_segments_title), stringResource(R.string.stats_segments_text)) {
            EnergyCharts(segments) { chart, unit ->
                LineChart(
                    chart.labels, chart.resolvedSeries(fuelType), chart.summary,
                    { formatConsumption(it, unit) }, axisFormat = ::axisNumber,
                )
            }
        }
    }

    rateSection(c, year, t)?.let { rates ->
        SectionCard(stringResource(R.string.stats_rates_title), stringResource(R.string.stats_rates_text)) {
            rates.chart?.let { chart ->
                BarChart(
                    chart.labels, chart.resolvedSeries(fuelType), chart.summary, ::formatEuroPer100Km, axisFormat = ::axisNumber,
                )
                LimitNote(chart)
            }
            if (rates.rows.isNotEmpty()) ValueRows(rates.rows)
        }
    }

    // The API has the following figures for the whole time only.
    if (year != null) return
    yearCards(c, t).takeIf { it.isNotEmpty() }?.let { years ->
        SectionCard(stringResource(R.string.stats_years_title)) {
            years.forEach {
                GroupTitle(it.title)
                ValueRows(it.rows)
            }
        }
    }
    co2Section(c, t)?.let { co2 ->
        SectionCard(stringResource(R.string.stats_co2)) {
            ValueRows(co2.rows)
            co2.sources.forEach { SecondaryText(it) }
        }
    }
    chargeSection(c, t)?.let { charge ->
        SectionCard(stringResource(R.string.stats_charging)) {
            ShareBar(charge.shares.resolvedShares(fuelType), charge.summary)
            ValueRows(charge.rows)
            charge.home?.let { SecondaryText(it) }
            charge.typed?.let { SecondaryText(it) }
        }
    }
    fuelRows(c, t).takeIf { it.isNotEmpty() }?.let { rows ->
        val markup = c.byFuel.values.any { it.markup != null }
        SectionCard(stringResource(R.string.stats_fuels_title), if (markup) stringResource(R.string.stats_fuels_text) else null) {
            ValueRows(rows)
        }
    }
}

@Composable
private fun EnergyCharts(charts: List<EnergyChart>, draw: @Composable (ChartData, unit: String) -> Unit) {
    charts.forEach { item ->
        if (charts.size > 1) GroupTitle(item.title) else SecondaryText(item.title)
        val chart = item.chart
        if (chart == null) {
            SecondaryText(stringResource(R.string.stats_too_little))
        } else {
            draw(chart, item.unit)
            LimitNote(chart)
        }
    }
}

@Composable
internal fun LimitNote(chart: ChartData) {
    if (chart.limited) SecondaryText(stringResource(R.string.stats_latest_only, chart.labels.size))
}

internal fun axisNumber(value: Double): String = formatNumber(value, 0, 2)
