package org.fuelstat.android.ui.transfer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.DropdownField
import org.fuelstat.android.design.DueStatus
import org.fuelstat.android.design.EmptyState
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.ExpandableSection
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.StatTileData
import org.fuelstat.android.design.StatTileGrid
import org.fuelstat.android.design.StatusBadge
import org.fuelstat.android.design.SwitchRow
import org.fuelstat.core.ImportField
import org.fuelstat.core.ImportPreviewRow
import org.fuelstat.core.ImportProblem
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.formatAmount
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatKm

private const val PREVIEW_ROWS = 100

class ImportActions(
    val onBack: () -> Unit = {},
    val onReload: () -> Unit = {},
    val onChooseFile: () -> Unit = {},
    val onCloseFile: () -> Unit = {},
    val onTemplate: (FileUse) -> Unit = {},
    val onMap: (ImportField, Int?) -> Unit = { _, _ -> },
    val onDefaultCategory: (String) -> Unit = {},
    val onSkipFaulty: (Boolean) -> Unit = {},
    val onCheckAgain: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onCancelImport: () -> Unit = {},
    val onCloseMessage: () -> Unit = {},
)

@Composable
fun ImportScreen(viewModel: ImportViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.open(uri)
    }
    FileUseEffect(state.ready, viewModel::fileHandled, viewModel::fileSaved)
    ImportContent(
        state,
        ImportActions(
            onBack, viewModel::load,
            // Many file apps do not know CSV and call it plain text, Excel data or nothing at all
            onChooseFile = { picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) },
            viewModel::closeFile, viewModel::template, viewModel::map, viewModel::setDefaultCategory,
            viewModel::setSkipFaulty, viewModel::updatePlan, viewModel::import, viewModel::cancelImport, viewModel::closeMessage,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportContent(state: ImportState, actions: ImportActions) {
    val base = state.base.data
    val error = state.base.error
    DetailScaffold(stringResource(R.string.transfer_import_title), actions.onBack) { padding ->
        PullToRefreshBox(
            isRefreshing = state.base.loading && base != null,
            onRefresh = { if (state.sent == null) actions.onReload() },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                base != null && !base.vehicle.canEditVehicle ->
                    EmptyState(R.drawable.ic_lock, stringResource(R.string.transfer_import_owner_only))
                base != null -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(Spacing.screen),
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                ) {
                    val outcome = state.outcome
                    when {
                        state.sent != null -> item { Progress(state.sent, state.sendable, actions.onCancelImport) }
                        outcome != null -> item { Outcome(outcome, state, actions) }
                        else -> {
                            state.message?.let { item { Message(state, actions) } }
                            if (state.file == null) item { ChooseFile(base.vehicle.fuelType, state.reading, actions) }
                            else mapping(state.file, base, state, actions)
                        }
                    }
                }
                error != null -> ErrorState(error.resolve(), actions.onReload)
                else -> SkeletonList(Modifier.padding(Spacing.screen))
            }
        }
    }
}

@Composable
private fun Message(state: ImportState, actions: ImportActions) {
    val text = state.message ?: return
    MessageBanner(if (state.messageIsError) MessageType.ERROR else MessageType.SUCCESS, text.resolve(), onClose = actions.onCloseMessage)
}

// ---------- Step 1: file ----------

@Composable
private fun ChooseFile(fuelType: FuelType, reading: Boolean, actions: ImportActions) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Text(stringResource(R.string.transfer_import_intro), style = MaterialTheme.typography.bodyLarge)
        CardContainer {
            SecondaryText(stringResource(R.string.transfer_import_rule_header))
            SecondaryText(stringResource(R.string.transfer_import_rule_amount))
            if (fuelType == FuelType.PHEV) SecondaryText(stringResource(R.string.transfer_import_rule_hybrid))
            SecondaryText(stringResource(R.string.transfer_import_rule_duplicates))
        }
        PrimaryButton(
            stringResource(if (reading) R.string.transfer_import_reading else R.string.transfer_import_choose),
            actions.onChooseFile, busy = reading, icon = R.drawable.ic_upload,
        )
        SecondaryText(stringResource(R.string.transfer_import_limit))
        CardContainer {
            Text(
                stringResource(R.string.transfer_import_template),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            SecondaryText(stringResource(R.string.transfer_import_template_text))
            SecondaryButton(stringResource(R.string.transfer_save), { actions.onTemplate(FileUse.SAVE) }, icon = R.drawable.ic_download)
            SecondaryButton(stringResource(R.string.transfer_share), { actions.onTemplate(FileUse.SHARE) }, icon = R.drawable.ic_share)
        }
    }
}

// ---------- Step 2: columns and preview ----------

private fun LazyListScope.mapping(file: ImportFile, base: ImportBase, state: ImportState, actions: ImportActions) {
    item(key = "file") {
        SectionHeader(
            stringResource(R.string.transfer_import_columns),
            actionLabel = stringResource(R.string.transfer_import_other_file), onAction = actions.onCloseFile,
        )
        SecondaryText(stringResource(R.string.transfer_import_file, file.name, file.table.rows.size))
    }
    item(key = "columns") { Columns(file, base, state, actions) }
    item(key = "preview") { SectionHeader(stringResource(R.string.transfer_import_preview)) }
    if (ImportField.DATE !in state.mapping) {
        item(key = "date") { MessageBanner(MessageType.WARNING, stringResource(R.string.transfer_import_date_needed)) }
        return
    }
    val plan = state.plan ?: return
    item(key = "counts") { Counts(state) }
    if (state.checking) {
        item(key = "checking") {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                SecondaryText(stringResource(R.string.transfer_import_checking))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
    state.checkError?.let {
        item(key = "check-error") {
            MessageBanner(
                MessageType.ERROR, stringResource(R.string.transfer_import_check_failed, it.resolve()),
                actionLabel = stringResource(R.string.retry), onAction = actions.onCheckAgain,
            )
        }
    }
    if (plan.otherCategories.isNotEmpty()) {
        item(key = "others") {
            val names = plan.otherCategories.entries.joinToString(", ") { (name, count) -> "$name ($count)" }
            MessageBanner(MessageType.INFO, stringResource(R.string.transfer_import_other_categories, names))
        }
    }
    item(key = "submit") { Submit(state, actions) }
    val faulty = state.faultyLines
    val rows = plan.preview.sortedBy { row ->
        when {
            row.line in faulty -> 0
            state.check?.warnings?.containsKey(row.line) == true -> 1
            else -> 2
        }
    }.take(PREVIEW_ROWS)
    if (plan.preview.size > rows.size) {
        item(key = "limit") { SecondaryText(stringResource(R.string.transfer_import_first_rows, rows.size, plan.preview.size)) }
    }
    items(rows, key = { "row-${it.line}" }) { PreviewRow(it, base.vehicle.fuelType, state.check) }
}

@Composable
private fun Columns(file: ImportFile, base: ImportBase, state: ImportState, actions: ImportActions) {
    val none = stringResource(R.string.transfer_import_no_column)
    CardContainer {
        ExpandableSection(
            stringResource(R.string.transfer_import_columns_found, state.mapping.size, ImportField.entries.size),
            initiallyExpanded = ImportField.DATE !in state.mapping,
        ) {
            ImportField.entries.forEach { field ->
                DropdownField(
                    stringResource(field.label), listOf(-1) + file.table.header.indices, state.mapping[field] ?: -1,
                    { actions.onMap(field, it.takeIf { column -> column >= 0 }) },
                    {
                        if (it < 0) none
                        else file.table.header[it].ifBlank { stringResource(R.string.transfer_import_column_number, it + 1) }
                    },
                )
            }
        }
        val categories = base.expenseCategories
        if (categories.isNotEmpty()) {
            DropdownField(
                stringResource(R.string.transfer_import_default_category), categories,
                categories.firstOrNull { it.key == state.defaultCategory }, { actions.onDefaultCategory(it.key) }, { it.name },
            )
        }
    }
}

@Composable
private fun Counts(state: ImportState) {
    StatTileGrid(
        listOf(
            StatTileData(stringResource(R.string.transfer_import_ready), (state.sendable - state.duplicates).toString()),
            StatTileData(stringResource(R.string.transfer_import_duplicates), state.check?.duplicates?.size?.toString()),
            StatTileData(stringResource(R.string.transfer_import_faulty), state.faultyLines.size.toString()),
            StatTileData(stringResource(R.string.transfer_import_warnings), state.check?.warnings?.size?.toString()),
        ),
    )
}

@Composable
private fun Submit(state: ImportState, actions: ImportActions) {
    val count = state.sendable - state.duplicates
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        if (state.faultyLines.isNotEmpty()) {
            SwitchRow(stringResource(R.string.transfer_import_skip_faulty), state.skipFaulty, actions.onSkipFaulty)
        }
        PrimaryButton(
            pluralStringResource(R.plurals.transfer_import_submit, count, count), actions.onImport,
            enabled = count > 0 && !state.checking && (state.skipFaulty || state.faultyLines.isEmpty()),
            icon = R.drawable.ic_upload,
        )
    }
}

@Composable
private fun PreviewRow(row: ImportPreviewRow, fuelType: FuelType, check: ImportCheck?) {
    val unit = row.unit ?: when (fuelType) {
        FuelType.ELECTRIC -> "kwh"
        FuelType.CNG, FuelType.HYDROGEN -> "kg"
        else -> "l"
    }
    val warning = check?.warnings?.get(row.line)
    val rejected = check?.rejected?.get(row.line)
    CardContainer(Modifier.semantics(mergeDescendants = true) {}) {
        val kind = when {
            !row.isFillup -> row.category.orEmpty()
            unit == "kwh" -> stringResource(R.string.transfer_charge)
            else -> stringResource(R.string.transfer_refuel)
        }
        Text(
            listOfNotNull(row.date?.let { formatDate(it) }, kind, row.cost?.let { formatEuro(it) }).joinToString(" · "),
            style = MaterialTheme.typography.titleMedium,
        )
        SecondaryText(
            listOfNotNull(
                stringResource(R.string.transfer_import_line, row.line),
                row.odometerKm?.let { formatKm(it) },
                row.amount?.let { formatAmount(it, unit) },
                row.place,
            ).joinToString(" · "),
        )
        when {
            row.problem != null || rejected != null ->
                StatusBadge(DueStatus.OVERDUE, stringResource(row.problem?.text ?: rejectionText(rejected)))
            warning != null -> StatusBadge(DueStatus.SOON, warning)
            row.line in check?.duplicates.orEmpty() ->
                StatusBadge(DueStatus.UNKNOWN, stringResource(R.string.transfer_import_duplicate_row))
        }
    }
}

// ---------- Step 3: import and result ----------

@Composable
private fun Progress(sent: Int, total: Int, onCancel: () -> Unit) {
    CardContainer {
        Text(stringResource(R.string.transfer_import_progress, sent, total), style = MaterialTheme.typography.bodyLarge)
        LinearProgressIndicator(progress = { if (total == 0) 0f else sent.toFloat() / total }, modifier = Modifier.fillMaxWidth())
        SecondaryButton(stringResource(R.string.transfer_cancel), onCancel)
    }
}

@Composable
private fun Outcome(outcome: ImportOutcome, state: ImportState, actions: ImportActions) {
    val error = state.message?.resolve()
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        SectionHeader(stringResource(R.string.transfer_import_result))
        MessageBanner(
            if (outcome.stopped) MessageType.WARNING else MessageType.SUCCESS,
            when {
                !outcome.stopped -> stringResource(R.string.transfer_import_done)
                error != null -> stringResource(R.string.transfer_import_stopped_error, error)
                else -> stringResource(R.string.transfer_import_stopped)
            },
        )
        StatTileGrid(
            listOf(
                StatTileData(stringResource(R.string.transfer_import_imported_fillups), outcome.fillups.toString()),
                StatTileData(stringResource(R.string.transfer_import_imported_entries), outcome.entries.toString()),
                StatTileData(stringResource(R.string.transfer_import_skipped), outcome.duplicates.toString()),
                StatTileData(stringResource(R.string.transfer_import_faulty), outcome.faulty.toString()),
            ),
        )
        FaultyLines(state)
        if (outcome.stopped) {
            PrimaryButton(stringResource(R.string.transfer_import_retry), actions.onImport)
        } else {
            PrimaryButton(stringResource(R.string.transfer_import_finish), actions.onBack)
        }
        SecondaryButton(stringResource(R.string.transfer_import_another), actions.onCloseFile)
    }
}

/** Which lines were left out and why, so they can be corrected in the file. */
@Composable
private fun FaultyLines(state: ImportState) {
    val rows = state.plan?.preview.orEmpty().filter { it.line in state.faultyLines }
    if (rows.isEmpty()) return
    CardContainer {
        ExpandableSection(stringResource(R.string.transfer_import_faulty), supporting = rows.size.toString()) {
            rows.take(PREVIEW_ROWS).forEach { row ->
                val reason = stringResource(row.problem?.text ?: rejectionText(state.check?.rejected?.get(row.line)))
                SecondaryText(stringResource(R.string.transfer_import_line, row.line) + ": " + reason)
            }
        }
    }
}

private val ImportProblem.text: Int
    get() = when (this) {
        ImportProblem.DATE_INVALID -> R.string.transfer_problem_date
        ImportProblem.AMOUNT_MISSING -> R.string.transfer_problem_amount
        ImportProblem.COST_INVALID -> R.string.transfer_problem_cost
    }

private fun rejectionText(code: String?): Int = when (code) {
    "invalid_filledAt", "invalid_occurredAt" -> R.string.transfer_problem_date
    "invalid_odometerKm" -> R.string.transfer_problem_odometer
    "invalid_amount" -> R.string.transfer_problem_amount
    "invalid_totalCostEur", "invalid_amountEur" -> R.string.transfer_problem_cost
    "invalid_fuel" -> R.string.transfer_problem_fuel
    "invalid_unit" -> R.string.transfer_problem_unit
    "invalid_chargeType", "invalid_socBeforePct", "invalid_socAfterPct", "invalid_soc", "invalid_chargeMinutes",
    "charge_fields_kwh_only",
    -> R.string.transfer_problem_charge
    "missing_category", "invalid_category", "unknown_category" -> R.string.transfer_problem_category
    "invalid_parts", "parts_not_allowed" -> R.string.transfer_problem_parts
    "plan_required" -> R.string.transfer_problem_plan
    "invalid_station", "invalid_vendor", "invalid_description" -> R.string.transfer_problem_text
    else -> R.string.transfer_problem_other
}

private val ImportField.label: Int
    get() = when (this) {
        ImportField.DATE -> R.string.transfer_field_date
        ImportField.KIND -> R.string.transfer_field_kind
        ImportField.ODOMETER -> R.string.transfer_field_odometer
        ImportField.AMOUNT -> R.string.transfer_field_amount
        ImportField.COST -> R.string.transfer_field_cost
        ImportField.UNIT -> R.string.transfer_field_unit
        ImportField.FUEL -> R.string.transfer_field_fuel
        ImportField.PRICE_PER_UNIT -> R.string.transfer_field_price
        ImportField.FULL -> R.string.transfer_field_full
        ImportField.GAP_BEFORE -> R.string.transfer_field_gap
        ImportField.CHARGE_TYPE -> R.string.transfer_field_charge_type
        ImportField.SOC_BEFORE -> R.string.transfer_field_soc_before
        ImportField.SOC_AFTER -> R.string.transfer_field_soc_after
        ImportField.CHARGE_MINUTES -> R.string.transfer_field_charge_minutes
        ImportField.PLACE -> R.string.transfer_field_place
        ImportField.NOTE -> R.string.transfer_field_note
        ImportField.PARTS -> R.string.transfer_field_parts
    }
