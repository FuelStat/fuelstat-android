package org.fuelstat.android.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.fuelstat.android.R
import org.fuelstat.android.design.BarChart
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.EntryRow
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.ShareBar
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.StatTileGrid
import org.fuelstat.android.design.categoryIcon
import org.fuelstat.android.design.tabular
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.formatEuro

/** Part "Kosten" (web: tabs/ausgaben.php). */
@Composable
internal fun CostsPart(state: StatsState, actions: StatsActions) {
    val t = rememberTexts()
    val data = state.data
    val fuelType = state.vehicle?.fuelType ?: FuelType.OTHER
    val canEdit = state.vehicle?.canEditVehicle == true
    val names = CostNames(data.catalog.data, t)

    Section(data.tco, actions.onRetry, height = 260) { tco ->
        tcoCard(tco, names, t)?.let { TcoSection(it, fuelType, canEdit, actions) }
    }
    Section(data.budget, actions.onRetry, height = 200) { BudgetSection(budgetCard(it, t), canEdit, actions.onEditBudget) }

    val period = if (state.year == null) data.costs else data.yearCosts
    Section(period, actions.onRetry, height = 320) { costs ->
        if (costsAreEmpty(costs)) {
            EmptyNote(
                state.year?.let { stringResource(R.string.stats_costs_empty_year_title, it) }
                    ?: stringResource(R.string.stats_costs_empty_title),
                stringResource(R.string.stats_costs_empty_text),
            )
        } else {
            // Without the total costs card (still loading or failed) its place is taken by the running costs.
            val withSums = state.year != null || (data.tco.data == null && data.tco.error != null)
            CostSections(costs, names, state.year, withSums, fuelType, actions)
        }
    }
}

@Composable
private fun TcoSection(card: TcoCard, fuelType: FuelType, canEdit: Boolean, actions: StatsActions) {
    CardContainer {
        SectionHeader(
            stringResource(if (card.untilSale) R.string.stats_tco_until_sale else R.string.stats_tco_title),
            actionLabel = stringResource(R.string.stats_report),
            onAction = actions.onReport,
        )
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(card.total, style = MaterialTheme.typography.headlineMedium.tabular)
            SecondaryText(stringResource(if (card.complete) R.string.stats_tco_complete else R.string.stats_tco_incomplete))
        }
        StatTileGrid(card.tiles)
        ValueRows(card.explanation)
        if (card.missing != null) {
            SecondaryText(card.missing)
            if (canEdit) TextButton(actions.onCompleteData) { Text(stringResource(R.string.stats_complete_data)) }
        }
        if (card.shares.isNotEmpty()) ShareBar(card.shares.resolvedShares(fuelType), card.sharesSummary)
        SecondaryText(stringResource(R.string.stats_tco_footer))
    }
}

@Composable
private fun CostSections(
    costs: VehicleCosts, names: CostNames, year: Int?, withSums: Boolean, fuelType: FuelType, actions: StatsActions,
) {
    val t = rememberTexts()
    SectionHeader(
        year?.let { stringResource(R.string.stats_costs_of_year, it) } ?: stringResource(R.string.stats_costs_overview),
    )
    costTiles(costs, year, withSums, t).takeIf { it.isNotEmpty() }?.let { StatTileGrid(it) }

    costMonthsChart(costs, names, year, t)?.let { chart ->
        SectionCard(stringResource(R.string.stats_cost_months_title)) {
            BarChart(chart.labels, chart.resolvedSeries(fuelType), chart.summary, ::formatEuro, axisFormat = ::axisNumber)
            LimitNote(chart)
        }
    }
    groupRows(costs, names, t).takeIf { it.isNotEmpty() }?.let { rows ->
        SectionCard(stringResource(R.string.stats_structure_title)) { rows.forEach { CostRowItem(it, fuelType) } }
    }
    categoryRows(costs, names, t).takeIf { it.isNotEmpty() }?.let { rows ->
        SectionCard(stringResource(R.string.stats_categories_title), stringResource(R.string.stats_categories_text)) {
            rows.forEach { row -> CostRowItem(row, fuelType) { row.query?.let { actions.onCategory(it, row.name) } } }
        }
    }
    if (year == null) {
        yearComparison(costs, names, t)?.let { comparison ->
            val chart = comparison.chart
            SectionCard(stringResource(R.string.stats_compare_title)) {
                BarChart(chart.labels, chart.resolvedSeries(fuelType), chart.summary, ::formatEuro, axisFormat = ::axisNumber)
                ValueRows(comparison.years.map { it.rows.first().copy(label = it.title) })
            }
        }
    }
    expenseRows(costs, names).takeIf { it.isNotEmpty() }?.let { rows ->
        SectionCard(stringResource(R.string.stats_largest_title)) {
            Column {
                rows.forEachIndexed { index, row ->
                    if (index > 0) RowDivider()
                    EntryRow(
                        categoryIcon(row.icon), row.color.resolve(fuelType), row.title,
                        subtitle = row.subtitle, amount = row.amount, onClick = { actions.onExpense(row.id) },
                    )
                }
            }
        }
    }
}

/** Name and amount above a bar; with [onClick] the row opens its entries. */
@Composable
private fun CostRowItem(row: CostRow, fuelType: FuelType, onClick: (() -> Unit)? = null) {
    val click = if (onClick == null) Modifier else {
        Modifier.clickable(onClickLabel = stringResource(R.string.stats_show_entries), role = Role.Button, onClick = onClick)
    }
    Row(
        Modifier.fillMaxWidth().then(click).semantics(mergeDescendants = true) {}.heightIn(min = 48.dp).padding(vertical = Spacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(Spacing.xxs)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(row.name, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.bodyLarge)
                Text(row.amount, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium.tabular)
            }
            ProgressBar(row.fraction, row.color.resolve(fuelType))
            if (row.detail != null) SecondaryText(row.detail)
        }
        if (onClick != null) {
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
