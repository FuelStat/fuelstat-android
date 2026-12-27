package org.fuelstat.android.ui.entries

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FormMaxWidth
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.TintedIcon
import org.fuelstat.android.design.tabular
import org.fuelstat.android.ui.nav.CaptureRoute
import org.fuelstat.core.NO_VALUE
import org.fuelstat.core.api.EntryKind
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.formatAmount
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatDateTime
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatUnitPrice

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryDetailScreen(nav: NavController, viewModel: EntryDetailViewModel) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.deleted) { if (state.deleted == DeleteResult.DONE) nav.popBackStack() }
    if (state.deleted == DeleteResult.DONE_OLD_FILLUP) {
        val close = { nav.popBackStack(); Unit }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.entries_deleted_title)) },
            text = { Text(stringResource(R.string.entries_deleted_old)) },
            confirmButton = {
                TextButton(close) { Text(stringResource(R.string.entries_deleted_ok)) }
            },
        )
    }

    DetailScaffold(stringResource(R.string.entries_detail_title), onBack = { nav.popBackStack() }) { padding ->
        PullToRefreshBox(state.refreshing, viewModel::refresh, Modifier.fillMaxSize().padding(padding)) {
            EntryDetailContent(
                state = state,
                onRetry = viewModel::load,
                onEdit = {
                    val record = state.record.data
                    val vehicle = state.vehicle
                    if (record != null && vehicle != null) {
                        nav.navigate(CaptureRoute(record.captureKind, vehicle.id, editId = record.recordId))
                    }
                },
                onDelete = { confirm = true },
                onDismissError = viewModel::clearDeleteError,
            )
        }
    }
    val record = state.record.data
    if (confirm && record != null) {
        ConfirmDialog(
            title = stringResource(R.string.entries_delete_title),
            text = stringResource(R.string.entries_delete_text, formatDate(record.at)),
            confirmLabel = stringResource(R.string.entries_delete),
            onConfirm = { confirm = false; viewModel.delete() },
            onDismiss = { confirm = false },
            destructive = true,
        )
    }
}

private val EntryRecord.recordId: String
    get() = when (this) {
        is EntryRecord.Refuel -> value.id
        is EntryRecord.Expense -> value.id
        is EntryRecord.Drive -> value.id
    }

@Composable
fun EntryDetailContent(
    state: EntryDetailUiState,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismissError: () -> Unit,
) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = FormMaxWidth).fillMaxWidth().padding(Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            val record = state.record.data
            val error = state.record.error
            when {
                record != null -> {
                    if (error != null) {
                        MessageBanner(
                            MessageType.ERROR, error.resolve(),
                            actionLabel = stringResource(R.string.retry), onAction = onRetry,
                        )
                    }
                    if (state.deleteError != null) {
                        MessageBanner(MessageType.ERROR, state.deleteError.resolve(), onClose = onDismissError)
                    }
                    Record(state, record)
                    Actions(state, record, onEdit, onDelete)
                }
                error != null -> ErrorState(error.resolve(), onRetry)
                else -> SkeletonList(rows = 4)
            }
        }
    }
}

@Composable
private fun Record(state: EntryDetailUiState, record: EntryRecord) {
    val resources = LocalResources.current
    val category = (record as? EntryRecord.Expense)?.value?.category
    CardContainer {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TintedIcon(
                entryIcon(record.kind, category, state.lookups),
                entryColor(
                    record.kind,
                    category,
                    (record as? EntryRecord.Refuel)?.value?.fuel,
                    (record as? EntryRecord.Drive)?.value?.purpose,
                    state.vehicle,
                    state.lookups,
                ),
            )
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(record.title(state.lookups, resources), style = MaterialTheme.typography.titleLarge)
                record.headline()?.let { Text(it, style = MaterialTheme.typography.titleLarge.tabular) }
            }
        }
        detailRows(record, state, resources).forEach { row ->
            RowDivider()
            DetailLine(row)
        }
    }
    val parts = (record as? EntryRecord.Expense)?.value?.parts.orEmpty()
    if (parts.isNotEmpty()) {
        CardContainer {
            Text(
                stringResource(R.string.entries_detail_parts),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            parts.forEach { part ->
                RowDivider()
                DetailLine(DetailRow(part.name ?: part.key, part.costShare?.let(::formatEuro).orEmpty()))
            }
        }
    }
}

@Composable
private fun Actions(state: EntryDetailUiState, record: EntryRecord, onEdit: () -> Unit, onDelete: () -> Unit) {
    if (state.canEdit) {
        if (record is EntryRecord.Refuel && record.lacksOdometer) {
            SecondaryText(stringResource(R.string.entries_add_odometer_hint))
            PrimaryButton(stringResource(R.string.entries_add_odometer), onEdit, icon = R.drawable.ic_speed)
            SecondaryButton(stringResource(R.string.entries_edit), onEdit, icon = R.drawable.ic_edit)
        } else {
            PrimaryButton(stringResource(R.string.entries_edit), onEdit, icon = R.drawable.ic_edit)
        }
        DestructiveButton(stringResource(R.string.entries_delete), onDelete, enabled = !state.deleting)
    } else {
        val vehicle = state.vehicle ?: return
        MessageBanner(
            MessageType.INFO,
            stringResource(
                when {
                    vehicle.isArchived -> R.string.entries_readonly_archived
                    vehicle.role == VehicleRole.VIEWER -> R.string.entries_readonly_viewer
                    else -> R.string.entries_readonly_foreign
                },
            ),
        )
    }
}

@Composable
private fun DetailLine(row: DetailRow) {
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = Spacing.xxs).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        SecondaryText(row.label, Modifier.padding(end = Spacing.m))
        val missing = stringResource(R.string.design_empty_value_spoken)
        Text(
            row.value,
            if (row.value == NO_VALUE) Modifier.semantics { contentDescription = missing } else Modifier,
            style = MaterialTheme.typography.bodyLarge.tabular,
        )
    }
}

internal data class DetailRow(val label: String, val value: String)

private fun EntryRecord.title(lookups: EntryLookups, resources: Resources): String = when (kind) {
    EntryKind.FUEL -> resources.getString(R.string.entries_kind_fuel)
    EntryKind.CHARGE -> resources.getString(R.string.entries_kind_charge)
    EntryKind.TRIP -> resources.getString(R.string.entries_kind_trip)
    EntryKind.ODOMETER -> resources.getString(R.string.entries_kind_odometer)
    EntryKind.EXPENSE -> lookups.categoryName((this as? EntryRecord.Expense)?.value?.category, resources)
}

private fun EntryRecord.headline(): String? = when (this) {
    is EntryRecord.Refuel -> value.totalCostEur?.let(::formatEuro)
    is EntryRecord.Expense ->
        if (kind == EntryKind.ODOMETER) value.odometerKm?.let(::formatKm) else value.amountEur?.let(::formatEuro)
    is EntryRecord.Drive -> value.distanceKm?.let { formatKm(it, 1) }
}

/** All filled fields of the record as label and value; the headline figure is not repeated. */
internal fun detailRows(record: EntryRecord, state: EntryDetailUiState, resources: Resources): List<DetailRow> = buildList {
    fun row(label: Int, value: String?) {
        if (!value.isNullOrBlank()) add(DetailRow(resources.getString(label), value))
    }
    fun yesNo(value: Boolean) = resources.getString(if (value) R.string.entries_yes else R.string.entries_no)

    when (record) {
        is EntryRecord.Refuel -> with(record.value) {
            row(R.string.entries_detail_date, formatDateTime(filledAt))
            // Always listed: the missing value is what the user may want to add.
            row(
                R.string.entries_detail_odometer,
                when {
                    odometerKm == null -> NO_VALUE
                    odometerEstimated -> resources.getString(R.string.entries_estimated, formatKm(odometerKm))
                    else -> formatKm(odometerKm)
                },
            )
            row(R.string.entries_detail_amount, amount?.let { formatAmount(it, unit) })
            row(R.string.entries_detail_price, pricePerUnit?.let { formatUnitPrice(it, unit) })
            row(R.string.entries_detail_fuel, if (isCharge) null else state.lookups.fuels.fuel(fuel)?.name ?: fuel)
            row(if (isCharge) R.string.entries_detail_charger else R.string.entries_detail_station, station)
            row(if (isCharge) R.string.entries_detail_full_charge else R.string.entries_detail_full, yesNo(isFull))
            if (skipPrevious) row(R.string.entries_detail_skip, yesNo(true))
            row(R.string.entries_detail_charge_type, chargeType?.label?.let(resources::getString))
            val soc = when {
                socBeforePct != null && socAfterPct != null -> R.string.entries_detail_soc
                socBeforePct != null -> R.string.entries_detail_soc_before
                else -> R.string.entries_detail_soc_after
            }
            row(soc, socText(socBeforePct, socAfterPct, resources))
            row(R.string.entries_detail_duration, chargeMinutes?.let { durationText(it, resources) })
        }
        is EntryRecord.Expense -> with(record.value) {
            row(R.string.entries_detail_date, formatDateTime(occurredAt))
            if (record.kind == EntryKind.EXPENSE) row(R.string.entries_detail_odometer, odometerKm?.let(::formatKm))
            row(R.string.entries_detail_vendor, vendor)
            row(R.string.entries_detail_description, description)
        }
        is EntryRecord.Drive -> with(record.value) {
            row(R.string.entries_detail_start, formatDateTime(startedAt))
            row(R.string.entries_detail_end, endedAt?.let(::formatDateTime))
            row(R.string.entries_detail_purpose, resources.getString(purpose.label))
            row(R.string.entries_detail_from, startPlace)
            row(R.string.entries_detail_to, endPlace)
            row(R.string.entries_detail_odometer_start, odometerStart?.let(::formatKm))
            row(R.string.entries_detail_odometer_end, odometerEnd?.let(::formatKm))
            row(R.string.entries_detail_note, note)
        }
    }
    row(R.string.entries_detail_vehicle, state.vehicle?.name)
    row(R.string.entries_detail_recorded_by, record.createdByName)
}

internal fun durationText(minutes: Int, resources: Resources): String =
    if (minutes < 60) resources.getString(R.string.entries_minutes, minutes)
    else resources.getString(R.string.entries_hours_minutes, minutes / 60, minutes % 60)
