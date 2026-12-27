package org.fuelstat.android.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.ExpandableSection
import org.fuelstat.android.design.FormScaffold
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NumberField
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.parseGermanNumber
import org.fuelstat.android.design.tabular
import org.fuelstat.core.api.BudgetStatus
import org.fuelstat.core.formatInput

/** Actual costs against the budget and the forecast until the end of the year (web: includes/budget_karte.php). */
@Composable
internal fun BudgetSection(card: BudgetCard, isOwner: Boolean, onEdit: () -> Unit) {
    SectionCard(stringResource(R.string.stats_budget_title, card.year)) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            card.meters.forEach { Meter(it) }
            if (card.actual.isNotEmpty()) ValueRows(card.actual)
            if (card.groups.isNotEmpty()) {
                GroupTitle(card.groupTitle)
                card.groups.forEach { Meter(it) }
            }
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                SecondaryText(stringResource(R.string.stats_forecast))
                Text(card.forecastTotal, style = MaterialTheme.typography.titleLarge.tabular)
                Text(
                    card.forecastText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (card.forecastOver) FuelstatTheme.colors.statusOverdue else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (card.forecastOver) FontWeight.SemiBold else null,
                )
            }
        }
        if (card.items.isNotEmpty()) {
            ExpandableSection(stringResource(R.string.stats_forecast_items)) {
                ValueRows(card.items)
                SecondaryText(stringResource(R.string.stats_forecast_note))
            }
        }
        if (!card.hasBudget) {
            SecondaryText(stringResource(if (isOwner) R.string.stats_budget_hint else R.string.stats_budget_hint_viewer))
        }
        if (isOwner) {
            SecondaryButton(
                stringResource(if (card.hasBudget) R.string.stats_budget_change else R.string.stats_budget_set), onEdit,
            )
        }
    }
}

@Composable
private fun Meter(meter: BudgetMeter) {
    val colors = FuelstatTheme.colors
    val color = when (meter.level) {
        BudgetLevel.OK -> colors.statusOk
        BudgetLevel.NEAR -> colors.statusSoon
        BudgetLevel.OVER -> colors.statusOverdue
        BudgetLevel.UNKNOWN -> MaterialTheme.colorScheme.primary
    }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(Spacing.xxs)) {
        SecondaryText(meter.label)
        Text(meter.text, style = MaterialTheme.typography.titleMedium.tabular)
        ProgressBar(meter.fraction, color)
        if (meter.status != null) {
            Text(
                meter.status,
                style = MaterialTheme.typography.bodyMedium.tabular,
                color = if (meter.level == BudgetLevel.UNKNOWN) MaterialTheme.colorScheme.onSurfaceVariant else color,
            )
        }
    }
}

/** Full-screen form for the monthly total and the amounts per cost group. */
@Composable
internal fun BudgetForm(status: BudgetStatus, form: BudgetFormState, onSave: (BudgetInput) -> Unit, onClose: () -> Unit) {
    val groups = status.month.byGroup
    // Kept outside the dialog, which would lose it together with its window on rotation.
    var total by rememberSaveable { mutableStateOf(formatInput(status.budget?.monthlyTotal, maxDigits = 2)) }
    var amounts by rememberSaveable {
        mutableStateOf(HashMap(groups.associate { it.key to formatInput(status.budget?.byGroup?.get(it.key), maxDigits = 2) }))
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BudgetFormContent(
            groups = groups.map { it.key to (it.name ?: it.key) },
            total = total,
            onTotal = { total = it },
            amounts = amounts,
            onAmount = { key, value -> amounts = HashMap(amounts + (key to value)) },
            hasBudget = status.budget != null,
            form = form,
            onSave = onSave,
            onClose = onClose,
        )
    }
}

@Composable
internal fun BudgetFormContent(
    groups: List<Pair<String, String>>,
    total: String,
    onTotal: (String) -> Unit,
    amounts: Map<String, String>,
    onAmount: (key: String, value: String) -> Unit,
    hasBudget: Boolean,
    form: BudgetFormState,
    onSave: (BudgetInput) -> Unit,
    onClose: () -> Unit,
) {
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    val totalError = form.error?.takeIf { form.invalidField == "monthlyTotal" }?.resolve()
    FormScaffold(
        title = stringResource(if (hasBudget) R.string.stats_budget_change else R.string.stats_budget_set),
        onClose = onClose,
        primaryLabel = stringResource(R.string.stats_budget_form_save),
        onPrimary = { onSave(budgetInput(total, amounts)) },
        busy = form.saving,
        message = form.error?.takeIf { totalError == null }?.let { error -> { MessageBanner(MessageType.ERROR, error.resolve()) } },
    ) {
        NumberField(
            stringResource(R.string.stats_budget_form_total), total, onTotal,
            unit = "€", decimals = 2, error = totalError, hint = stringResource(R.string.stats_budget_form_total_hint),
        )
        if (groups.isNotEmpty()) {
            CardContainer {
                ExpandableSection(
                    stringResource(R.string.stats_budget_form_groups),
                    supporting = stringResource(R.string.stats_budget_form_groups_hint),
                    initiallyExpanded = amounts.values.any { it.isNotEmpty() },
                ) {
                    groups.forEachIndexed { index, (key, name) ->
                        NumberField(
                            name, amounts[key].orEmpty(), { onAmount(key, it) }, unit = "€", decimals = 2,
                            imeAction = if (index == groups.lastIndex) ImeAction.Done else ImeAction.Next,
                        )
                    }
                }
            }
        }
        if (hasBudget) {
            DestructiveButton(stringResource(R.string.stats_budget_remove), { confirmRemove = true }, enabled = !form.saving)
        }
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = stringResource(R.string.stats_budget_remove_title),
            text = stringResource(R.string.stats_budget_remove_text),
            confirmLabel = stringResource(R.string.stats_budget_remove_confirm),
            onConfirm = {
                confirmRemove = false
                onSave(BudgetInput(null, emptyMap()))
            },
            onDismiss = { confirmRemove = false },
            destructive = true,
        )
    }
}

/** Empty fields mean no budget for this group. */
internal fun budgetInput(total: String, amounts: Map<String, String>): BudgetInput = BudgetInput(
    parseGermanNumber(total),
    amounts.mapNotNull { (key, text) -> parseGermanNumber(text)?.let { key to it } }.toMap(),
)
