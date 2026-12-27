package org.fuelstat.android.ui.service

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.DropdownField
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.ExpandableSection
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.NumberField
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.StatTileData
import org.fuelstat.android.design.StatTileGrid
import org.fuelstat.android.design.StatusBadge
import org.fuelstat.android.design.TintedIcon
import org.fuelstat.android.design.categoryIcon
import org.fuelstat.android.design.tabular
import org.fuelstat.core.api.PartChange
import org.fuelstat.core.api.PartInterval
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.api.ServicePart
import org.fuelstat.core.api.VehiclePart
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatNumber

private const val MAINTENANCE = "Wartung"

/** Everything the service view can ask for. */
class ServiceActions(
    val onBack: () -> Unit = {},
    val onReload: () -> Unit = {},
    val onCapture: (category: String, part: String?) -> Unit = { _, _ -> },
    val onOpenEntry: (String) -> Unit = {},
    val onSetInterval: (String, Int?, Int?, () -> Unit) -> Unit = { _, _, _, _ -> },
    val onSavePart: (String?, String, () -> Unit) -> Unit = { _, _, _ -> },
    val onDeletePart: (String, () -> Unit) -> Unit = { _, _ -> },
    val onDialogClosed: () -> Unit = {},
)

@Composable
fun ServiceScreen(
    viewModel: ServiceViewModel,
    onBack: () -> Unit,
    onCapture: (String, String?) -> Unit,
    onOpenEntry: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ServiceContent(
        state,
        ServiceActions(
            onBack, viewModel::reload, onCapture, onOpenEntry,
            viewModel::setInterval, viewModel::savePart, viewModel::removePart, viewModel::clearDialogError,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceContent(state: ServiceState, actions: ServiceActions) {
    val data = state.load.data
    DetailScaffold(stringResource(R.string.service_title), actions.onBack) { padding ->
        PullToRefreshBox(
            isRefreshing = state.load.loading && data != null,
            onRefresh = actions.onReload,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            val error = state.load.error
            when {
                data != null -> ServiceList(data, state, actions)
                error != null -> ErrorState(error.resolve(), actions.onReload)
                else -> SkeletonList(Modifier.padding(Spacing.screen))
            }
        }
    }
}

@Composable
private fun ServiceList(data: ServiceData, state: ServiceState, actions: ServiceActions) {
    // Keys instead of objects, so that an open dialog survives rotation and process death
    var intervalFor by rememberSaveable { mutableStateOf<String?>(null) }
    var partDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val canAdd = data.vehicle.canAddEntries
    val canEdit = data.vehicle.canEditVehicle
    val ownParts = data.catalog.parts.filter { !it.builtin && it.id != null }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.screen),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        state.load.error?.let { error ->
            item(key = "error") {
                MessageBanner(
                    MessageType.ERROR, error.resolve(),
                    actionLabel = stringResource(R.string.retry), onAction = actions.onReload,
                )
            }
        }
        item(key = "due") { DueDates(data, actions.onCapture.takeIf { canAdd }) }
        item(key = "parts-title") { SectionHeader(stringResource(R.string.service_parts)) }
        if (data.overview.parts.isEmpty()) {
            item(key = "parts-empty") {
                CardContainer {
                    Text(stringResource(R.string.service_empty_title), style = MaterialTheme.typography.titleMedium)
                    SecondaryText(stringResource(R.string.service_empty_text))
                }
            }
        }
        items(data.overview.parts, key = { "part-${it.key}" }) { part ->
            PartCard(
                part = part,
                onEditInterval = { intervalFor = part.key }.takeIf { canEdit },
                onLogChange = { actions.onCapture(MAINTENANCE, part.key) }.takeIf { canAdd },
                onOpenEntry = actions.onOpenEntry,
            )
        }
        if (canEdit && data.partsWithoutHistory().isNotEmpty()) {
            item(key = "interval-other") {
                SecondaryButton(stringResource(R.string.service_interval_other), onClick = { intervalFor = "" })
            }
        }
        if (canAdd) {
            item(key = "own") {
                OwnParts(ownParts, onAdd = { partDialog = "" }, onRename = { partDialog = it }, onDelete = { deleting = it })
            }
        }
    }

    intervalFor?.let { key ->
        val close = { intervalFor = null; actions.onDialogClosed() }
        IntervalDialog(
            part = data.catalog.parts.firstOrNull { it.key == key },
            initial = data.overview.parts.firstOrNull { it.key == key }?.interval,
            choices = data.partsWithoutHistory(),
            state = state,
            onSave = { part, months, km -> actions.onSetInterval(part, months, km) { intervalFor = null } },
            onDismiss = close,
        )
    }
    partDialog?.let { id ->
        PartNameDialog(
            initial = ownParts.firstOrNull { it.id == id }?.name,
            state = state,
            onSave = { name -> actions.onSavePart(id.ifEmpty { null }, name) { partDialog = null } },
            onDismiss = { partDialog = null; actions.onDialogClosed() },
        )
    }
    ownParts.firstOrNull { it.id == deleting }?.let { part ->
        ConfirmDialog(
            title = stringResource(R.string.service_own_delete_title),
            text = stringResource(R.string.service_own_delete_text, part.name),
            confirmLabel = stringResource(R.string.service_delete),
            onConfirm = { actions.onDeletePart(part.id.orEmpty()) { deleting = null } },
            onDismiss = { deleting = null; actions.onDialogClosed() },
            destructive = true,
            content = state.dialogError?.let { { MessageBanner(MessageType.ERROR, it.resolve()) } },
        )
    }
}

private fun ServiceData.partsWithoutHistory(): List<VehiclePart> {
    val shown = overview.parts.map { it.key }.toSet()
    return catalog.parts.filter { it.key !in shown }
}

// ---------- Due dates ----------

@Composable
private fun DueDates(data: ServiceData, onCapture: ((String, String?) -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        SectionHeader(
            stringResource(R.string.service_due_dates),
            actionLabel = stringResource(R.string.service_log_maintenance).takeIf { onCapture != null },
            onAction = { onCapture?.invoke(MAINTENANCE, null) },
        )
        CardContainer {
            if (data.reminders.isEmpty()) SecondaryText(stringResource(R.string.service_no_due_dates))
            // The API sends deadlines first, then parts, estimates and information
            val (deadlines, parts) = data.reminders.partition { it.group == null || it.group == "deadline" }
            val headings = deadlines.isNotEmpty() && parts.isNotEmpty()
            if (headings) GroupTitle(stringResource(R.string.service_deadlines))
            DueRows(deadlines, data, onCapture)
            if (headings) GroupTitle(stringResource(R.string.service_parts))
            DueRows(parts, data, onCapture)
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun DueRows(reminders: List<Reminder>, data: ServiceData, onCapture: ((String, String?) -> Unit)?) {
    reminders.forEachIndexed { index, reminder ->
        if (index > 0) RowDivider()
        DueRow(
            reminder,
            icon = categoryIcon(reminder.icon ?: data.categories.category(reminder.category)?.icon),
            onCapture = onCapture?.let { capture -> { capture(reminder.expenseCategory, reminder.part) } },
        )
    }
}

@Composable
private fun DueRow(reminder: Reminder, icon: Int, onCapture: (() -> Unit)?) {
    val due = reminder.due()
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (onCapture == null) Modifier
                else Modifier.clickable(onClickLabel = stringResource(R.string.service_log_reminder, reminder.title), onClick = onCapture),
            )
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 56.dp)
            .padding(vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TintedIcon(icon, MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(reminder.title, style = MaterialTheme.typography.titleMedium)
            if (reminder.kind != "info") {
                StatusBadge(due.status.apiValue, due.badgeText())
                SecondaryText(due.dateText() ?: stringResource(R.string.service_missing_date))
            }
            val last = reminder.last
            when {
                last != null -> SecondaryText(
                    listOfNotNull(lastText(last, reminder.lastOdometerKm), reminder.lastDescription).joinToString(" · "),
                )
                reminder.kind == "info" -> SecondaryText(stringResource(R.string.service_never))
                reminder.source == "erstzulassung" -> SecondaryText(stringResource(R.string.service_from_registration))
                reminder.source == "faelligkeitsmonat" -> SecondaryText(stringResource(R.string.service_from_vehicle))
            }
        }
    }
}

// ---------- Parts ----------

@Composable
private fun PartCard(
    part: ServicePart,
    onEditInterval: (() -> Unit)?,
    onLogChange: (() -> Unit)?,
    onOpenEntry: (String) -> Unit,
) {
    CardContainer {
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TintedIcon(partIcon(part.icon), MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(part.name, style = MaterialTheme.typography.titleMedium)
                val date = part.last?.date
                SecondaryText(if (date != null) lastText(date, part.last?.odometerKm) else stringResource(R.string.service_never))
                part.next?.due()?.let { due ->
                    StatusBadge(due.status.apiValue, due.badgeText())
                    due.dateText()?.let { SecondaryText(it) }
                }
            }
        }
        ExpandableSection(stringResource(R.string.service_part_details), supporting = null) {
            PartDetails(part, onOpenEntry)
        }
        RowDivider()
        IntervalRow(part.interval, onEditInterval)
        if (onLogChange != null) {
            SecondaryButton(stringResource(R.string.service_log_change), onLogChange)
        }
    }
}

@Composable
private fun PartDetails(part: ServicePart, onOpenEntry: (String) -> Unit) {
    val lifetime = part.lifetime
    StatTileGrid(
        listOf(
            StatTileData(stringResource(R.string.service_changes), part.changes.toString()),
            StatTileData(stringResource(R.string.service_known_costs), part.totalCost?.let { formatEuro(it) }),
            StatTileData(
                stringResource(R.string.service_avg_lifetime),
                lifetime?.avgKm?.let { formatNumber(it.toDouble(), maxDigits = 0) }, "km",
            ),
            StatTileData(
                stringResource(R.string.service_avg_months),
                lifetime?.avgMonths?.let { formatNumber(it, maxDigits = 1) }, stringResource(R.string.service_months_unit),
            ),
        ),
    )
    SecondaryText(
        stringResource(
            when {
                part.next == null -> R.string.service_next_unknown
                part.next?.source == "lifetime" -> R.string.service_next_estimated
                else -> R.string.service_next_interval
            },
        ),
    )
    if (part.history.isNotEmpty()) {
        Text(
            stringResource(R.string.service_history),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        part.history.forEach { HistoryRow(it) { onOpenEntry(it.entryId) } }
        if (part.changes > part.history.size) {
            SecondaryText(stringResource(R.string.service_history_limited, part.history.size, part.changes))
        }
    }
}

@Composable
private fun HistoryRow(change: PartChange, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                change.date?.let { formatDate(it) } ?: stringResource(R.string.service_no_date),
                style = MaterialTheme.typography.bodyLarge,
            )
            val details = listOfNotNull(change.odometerKm?.let { formatKm(it) }, change.vendor, change.description)
            if (details.isNotEmpty()) SecondaryText(details.joinToString(" · "))
        }
        val cost = change.cost
        if (cost != null) {
            Text(formatEuro(cost), style = MaterialTheme.typography.bodyLarge.tabular)
        } else {
            SecondaryText(stringResource(R.string.service_cost_unknown))
        }
        Icon(painterResource(R.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun IntervalRow(interval: PartInterval?, onEdit: (() -> Unit)?) {
    val months = interval?.months?.let { stringResource(R.string.service_interval_months, it) }
    val km = interval?.km?.let { formatKm(it) }
    val value = when {
        months != null && km != null -> stringResource(R.string.service_interval_or, months, km)
        else -> months ?: km ?: stringResource(R.string.service_interval_none)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onEdit != null) Modifier.clickable(onClick = onEdit) else Modifier)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.service_interval), style = MaterialTheme.typography.bodyLarge)
            SecondaryText(value)
        }
        if (onEdit != null) Icon(painterResource(R.drawable.ic_edit), null, tint = MaterialTheme.colorScheme.primary)
    }
}

/** Symbols of parts that the category table does not know. */
private fun partIcon(name: String?): Int = when (name?.substringAfterLast(' ')) {
    "fa-droplet" -> R.drawable.ic_water_drop
    "fa-compact-disc", "fa-circle-notch" -> R.drawable.ic_album
    "fa-gear" -> R.drawable.ic_settings
    "fa-sun" -> R.drawable.ic_tire_repair
    "fa-wind", "fa-temperature-low" -> R.drawable.ic_ac_unit
    null -> R.drawable.ic_build
    else -> categoryIcon(name).takeIf { it != R.drawable.ic_sell } ?: R.drawable.ic_build
}

@Composable
private fun OwnParts(
    parts: List<VehiclePart>,
    onAdd: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        SectionHeader(
            stringResource(R.string.service_own_parts),
            actionLabel = stringResource(R.string.service_own_add),
            onAction = onAdd,
        )
        CardContainer {
            if (parts.isEmpty()) SecondaryText(stringResource(R.string.service_own_none))
            parts.forEach { part ->
                val id = part.id ?: return@forEach
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(part.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    IconButton(onClick = { onRename(id) }) {
                        Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.service_own_rename_named, part.name))
                    }
                    IconButton(onClick = { onDelete(id) }) {
                        Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.service_own_delete, part.name))
                    }
                }
            }
        }
    }
}

// ---------- Dialogs ----------

@Composable
private fun PartNameDialog(initial: String?, state: ServiceState, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial.orEmpty()) }
    ServiceDialog(
        title = stringResource(if (initial == null) R.string.service_own_add else R.string.service_own_rename),
        state = state,
        canSave = name.isNotBlank(),
        onSave = { onSave(name) },
        onDismiss = onDismiss,
    ) { LabeledTextField(stringResource(R.string.service_own_name), name, { name = it }) }
}

/** [part] null: the user picks one of [choices] first. */
@Composable
private fun IntervalDialog(
    part: VehiclePart?,
    initial: PartInterval?,
    choices: List<VehiclePart>,
    state: ServiceState,
    onSave: (String, Int?, Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosenKey by rememberSaveable { mutableStateOf(part?.key) }
    var months by rememberSaveable { mutableStateOf(initial?.months?.toString().orEmpty()) }
    var km by rememberSaveable { mutableStateOf(initial?.km?.toString().orEmpty()) }
    val monthsOk = months.isEmpty() || months.toIntOrNull() in 1..240
    val kmOk = km.isEmpty() || km.toIntOrNull() in 1_000..1_000_000
    ServiceDialog(
        title = if (part == null) stringResource(R.string.service_interval_other)
        else stringResource(R.string.service_interval_title, part.name),
        state = state,
        canSave = chosenKey != null && monthsOk && kmOk,
        onSave = { chosenKey?.let { onSave(it, months.toIntOrNull(), km.toIntOrNull()) } },
        onDismiss = onDismiss,
    ) {
        if (part == null) {
            DropdownField(
                stringResource(R.string.service_choose_part), choices, choices.firstOrNull { it.key == chosenKey },
                { chosenKey = it.key }, { it.name },
            )
        }
        NumberField(
            stringResource(R.string.service_interval_field_months), months, { months = it },
            error = stringResource(R.string.service_error_months).takeIf { !monthsOk },
        )
        NumberField(
            stringResource(R.string.service_interval_field_km), km, { km = it },
            // An error for every digit on the way to 1.000 would be noise
            error = stringResource(R.string.service_error_km).takeIf { !kmOk && km.length > 3 },
            hint = stringResource(R.string.service_error_km).takeIf { !kmOk },
        )
        SecondaryText(stringResource(R.string.service_interval_text))
        if (chosenKey == "oil") SecondaryText(stringResource(R.string.service_interval_oil))
    }
}

@Composable
private fun ServiceDialog(
    title: String,
    state: ServiceState,
    canSave: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                state.dialogError?.let { MessageBanner(MessageType.ERROR, it.resolve()) }
                content()
            }
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = canSave && !state.saving) { Text(stringResource(R.string.service_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        shape = MaterialTheme.shapes.large,
    )
}
