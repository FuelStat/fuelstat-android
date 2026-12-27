package org.fuelstat.android.ui.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.fuelstat.android.R
import org.fuelstat.android.design.ChoiceChip
import org.fuelstat.android.design.ChoiceChips
import org.fuelstat.android.design.DateField
import org.fuelstat.android.design.DateTimeField
import org.fuelstat.android.design.ExpandableSection
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.MultiChoiceChips
import org.fuelstat.android.design.NumberField
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SkeletonBlock
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.SwitchRow
import org.fuelstat.android.design.TintedIcon
import org.fuelstat.android.design.categoryIcon
import org.fuelstat.android.design.isLargeFont
import org.fuelstat.android.design.parseColor
import org.fuelstat.android.design.parseGermanNumber
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.core.FillupAmounts
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.ChargeType
import org.fuelstat.core.api.TripPurpose
import org.fuelstat.core.formatAmount
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatEuro
import org.fuelstat.core.formatKm
import org.fuelstat.core.formatUnitPrice
import org.fuelstat.core.todayInBerlin
import org.fuelstat.core.unitLabel
import java.time.LocalDateTime

@Composable
private fun CaptureState.error(field: CaptureField): String? = errors[field]?.resolve()

/** Label above a group of chips. */
@Composable
internal fun GroupLabel(text: String, error: String? = null) {
    Column {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        if (error != null) ErrorText(error)
    }
}

@Composable
private fun ErrorText(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

/** Two short inputs side by side, below each other with a large system font. */
@Composable
private fun Pair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (isLargeFont()) {
        first(Modifier)
        second(Modifier)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

private val Sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default)
private val Words = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)

@Composable
private fun DateTimeInput(state: CaptureState, actions: CaptureActions, dateLabel: Int = R.string.design_date) {
    DateTimeField(
        value = state.form.dateTime,
        onChange = { value -> actions.edit(CaptureField.DATE) { it.copy(at = value.toString()) } },
        modifier = Modifier.errorAnchor(state, CaptureField.DATE),
        dateLabel = stringResource(dateLabel),
        error = state.error(CaptureField.DATE),
        maxDate = todayInBerlin(),
    )
}

@Composable
private fun OdometerInput(
    state: CaptureState,
    actions: CaptureActions,
    label: Int = R.string.capture_odometer,
    optionalHint: Int? = null,
) {
    val last = state.currentOdometer?.takeIf { !state.editing }
        ?.let { stringResource(R.string.capture_odometer_last, formatKm(it)) }
    val hint = listOfNotNull(last, optionalHint?.let { stringResource(it) }).joinToString(" ").ifEmpty { null }
    NumberField(
        label = stringResource(label),
        value = state.form.odometer,
        onChange = { text -> actions.edit(CaptureField.ODOMETER) { it.copy(odometer = text) } },
        modifier = Modifier.errorAnchor(state, CaptureField.ODOMETER),
        unit = "km",
        error = state.error(CaptureField.ODOMETER),
        hint = hint,
    )
}

@Composable
private fun EstimatedSwitch(state: CaptureState, actions: CaptureActions) {
    if (state.form.odometer.isEmpty()) return
    SwitchRow(
        title = stringResource(R.string.capture_odometer_estimated),
        checked = state.form.odometerEstimated,
        onChange = { on -> actions.edit { it.copy(odometerEstimated = on) } },
        supporting = stringResource(R.string.capture_odometer_estimated_hint),
    )
}

// ---------- Tanken, Laden ----------

@Composable
internal fun FillupFields(state: CaptureState, actions: CaptureActions) {
    val form = state.form
    val charge = state.kind == CaptureKind.CHARGE
    OdometerInput(state, actions, optionalHint = R.string.capture_odometer_optional)
    EstimatedSwitch(state, actions)
    // Without the list of fuels only keys are known, then the default of the vehicle applies
    if (state.fuels.size > 1 && state.fuelCatalog != null) {
        Column(Modifier.errorAnchor(state, CaptureField.FUEL)) {
            GroupLabel(stringResource(R.string.capture_fuel), state.error(CaptureField.FUEL))
            ChoiceChips(
                options = state.fuels,
                selected = state.fuels.firstOrNull { it.key == form.fuel },
                onSelect = { choice -> actions.edit(CaptureField.FUEL) { it.copy(fuel = choice.key) } },
                label = { it.name },
            )
        }
    }
    StationInput(state, actions, charge)
    Amounts(state, actions, charge)
    FullChips(form.isFull, charge) { full -> actions.edit { it.copy(isFull = full) } }
    DateTimeInput(state, actions)
    if (charge) ChargeDetails(state, actions)
    ExpandableSection(
        title = stringResource(R.string.capture_more),
        supporting = stringResource(R.string.capture_more_hint),
        initiallyExpanded = form.skipPrevious,
    ) {
        SwitchRow(
            title = stringResource(R.string.capture_gap),
            checked = form.skipPrevious,
            onChange = { on -> actions.edit { it.copy(skipPrevious = on) } },
            supporting = stringResource(R.string.capture_gap_hint),
        )
    }
}

@Composable
private fun StationInput(state: CaptureState, actions: CaptureActions, charge: Boolean) {
    val form = state.form
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        LabeledTextField(
            label = stringResource(if (charge) R.string.capture_charging_station else R.string.capture_station),
            value = form.station,
            onChange = { text -> actions.edit(CaptureField.STATION) { it.copy(station = text) } },
            modifier = Modifier.errorAnchor(state, CaptureField.STATION),
            error = state.error(CaptureField.STATION),
            hint = stringResource(R.string.capture_optional),
            keyboardOptions = Words,
        )
        if (form.station.isBlank() && state.recentStations.isNotEmpty()) {
            SecondaryText(stringResource(R.string.capture_recent))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                state.recentStations.forEach { recent ->
                    ChoiceChip(recent.name, false, { actions.setStation(recent.name, recent.price) }, icon = R.drawable.ic_history)
                }
            }
        }
        SecondaryButton(
            text = stringResource(if (charge) R.string.capture_search_charging else R.string.capture_search_fuel),
            onClick = actions.searchNearby,
            icon = R.drawable.ic_location_on,
        )
    }
}

@Composable
private fun Amounts(state: CaptureState, actions: CaptureActions, charge: Boolean) {
    val form = state.form
    val amounts = form.amounts()
    val unit = unitLabel(state.unit)
    val calculated = stringResource(R.string.capture_calculated)
    fun hint(field: FillupAmounts.Field) = calculated.takeIf { amounts.isCalculated(field) }
    NumberField(
        label = stringResource(if (charge) R.string.capture_amount_charge else R.string.capture_amount_fuel),
        value = form.amount,
        onChange = { actions.setAmount(FillupAmounts.Field.AMOUNT, it) },
        modifier = Modifier.errorAnchor(state, CaptureField.AMOUNT),
        unit = unit,
        decimals = 3,
        error = state.error(CaptureField.AMOUNT),
        hint = hint(FillupAmounts.Field.AMOUNT),
    )
    Pair(
        {
            NumberField(
                label = stringResource(R.string.capture_price),
                value = form.price,
                onChange = { text -> actions.setAmount(FillupAmounts.Field.PRICE_PER_UNIT, text) },
                modifier = it,
                unit = "€/$unit",
                decimals = 3,
                hint = hint(FillupAmounts.Field.PRICE_PER_UNIT),
            )
        },
        {
            NumberField(
                label = stringResource(R.string.capture_total),
                value = form.total,
                onChange = { text -> actions.setAmount(FillupAmounts.Field.TOTAL, text) },
                modifier = it.errorAnchor(state, CaptureField.TOTAL),
                unit = "€",
                decimals = 2,
                error = state.error(CaptureField.TOTAL),
                hint = hint(FillupAmounts.Field.TOTAL),
                imeAction = ImeAction.Done,
            )
        },
    )
    val mismatch = amounts.mismatch
    if (mismatch != null) {
        MessageBanner(
            MessageType.INFO,
            stringResource(
                R.string.capture_mismatch,
                formatEuro(mismatch.calculatedTotal),
                formatEuro(mismatch.total),
                formatUnitPrice(mismatch.actualPrice, state.unit),
            ),
            actionLabel = stringResource(R.string.capture_mismatch_fix),
            onAction = { actions.edit { it.withAdjustedPrice() } },
        )
    } else if (amounts.entered.size < 2) {
        SecondaryText(stringResource(R.string.capture_amounts_hint))
    }
}

@Composable
private fun FullChips(isFull: Boolean, charge: Boolean, onChange: (Boolean) -> Unit) {
    val full = if (charge) R.string.capture_full_charge else R.string.capture_full_fuel
    val partial = if (charge) R.string.capture_partial_charge else R.string.capture_partial_fuel
    ChoiceChips(listOf(true, false), isFull, onChange, { stringResource(if (it) full else partial) })
}

internal val ChargeType.label: Int
    get() = when (this) {
        ChargeType.HOME -> R.string.capture_charge_home
        ChargeType.AC_PUBLIC -> R.string.capture_charge_ac
        ChargeType.DC -> R.string.capture_charge_dc
        ChargeType.UNKNOWN -> R.string.capture_charge_unknown
    }

@Composable
private fun ChargeDetails(state: CaptureState, actions: CaptureActions) {
    val form = state.form
    ExpandableSection(
        title = stringResource(R.string.capture_charge_details),
        supporting = stringResource(R.string.capture_charge_details_hint),
        initiallyExpanded = state.editing &&
            (form.chargeType != null || (form.socBefore + form.socAfter + form.chargeMinutes).isNotEmpty()),
    ) {
        GroupLabel(stringResource(R.string.capture_charge_type), state.error(CaptureField.CHARGE_TYPE))
        ChoiceChips(
            options = ChargeType.entries - ChargeType.UNKNOWN,
            selected = form.chargeType,
            // A second tap takes the choice back, the value is optional
            onSelect = { type ->
                actions.edit(CaptureField.CHARGE_TYPE) { it.copy(chargeType = type.takeIf { type != form.chargeType }) }
            },
            label = { stringResource(it.label) },
        )
        Pair(
            {
                NumberField(
                    label = stringResource(R.string.capture_soc_before),
                    value = form.socBefore,
                    onChange = { text -> actions.edit(CaptureField.SOC_BEFORE, CaptureField.SOC_AFTER) { it.copy(socBefore = text) } },
                    modifier = it.errorAnchor(state, CaptureField.SOC_BEFORE),
                    unit = "%",
                    error = state.error(CaptureField.SOC_BEFORE),
                )
            },
            {
                NumberField(
                    label = stringResource(R.string.capture_soc_after),
                    value = form.socAfter,
                    onChange = { text -> actions.edit(CaptureField.SOC_AFTER) { it.copy(socAfter = text) } },
                    modifier = it.errorAnchor(state, CaptureField.SOC_AFTER),
                    unit = "%",
                    error = state.error(CaptureField.SOC_AFTER),
                )
            },
        )
        NumberField(
            label = stringResource(R.string.capture_charge_minutes),
            value = form.chargeMinutes,
            onChange = { text -> actions.edit(CaptureField.CHARGE_MINUTES) { it.copy(chargeMinutes = text) } },
            modifier = Modifier.errorAnchor(state, CaptureField.CHARGE_MINUTES),
            unit = stringResource(R.string.capture_minutes),
            error = state.error(CaptureField.CHARGE_MINUTES),
            imeAction = ImeAction.Done,
        )
    }
}

/** Older than 14 days: only the odometer can be added or corrected. */
@Composable
internal fun OldFillupFields(state: CaptureState, actions: CaptureActions) {
    val form = state.draft.baseline
    SecondaryText(
        listOfNotNull(
            formatDate(form.dateTime.toLocalDate()),
            formatAmount(parseGermanNumber(form.amount), state.unit),
            formatEuro(parseGermanNumber(form.total)),
            form.station.ifBlank { null },
        ).joinToString(" · "),
    )
    if (state.message == null) MessageBanner(MessageType.INFO, stringResource(R.string.error_edit_window))
    OdometerInput(state, actions)
    EstimatedSwitch(state, actions)
}

// ---------- Ausgabe ----------

@Composable
internal fun ExpenseFields(state: CaptureState, actions: CaptureActions) {
    val form = state.form
    CategoryInput(state, actions)
    NumberField(
        label = stringResource(R.string.capture_cost),
        value = form.cost,
        onChange = { text -> actions.edit(CaptureField.COST, CaptureField.PARTS) { it.copy(cost = text) } },
        modifier = Modifier.errorAnchor(state, CaptureField.COST),
        unit = "€",
        decimals = 2,
        error = state.error(CaptureField.COST),
    )
    DateField(
        label = stringResource(R.string.design_date),
        value = form.dateTime.toLocalDate(),
        onChange = { date -> actions.edit(CaptureField.DATE) { it.copy(at = it.dateTime.with(date).toString()) } },
        modifier = Modifier.errorAnchor(state, CaptureField.DATE),
        error = state.error(CaptureField.DATE),
        maxDate = todayInBerlin(),
    )
    if (state.allowsParts) PartsInput(state, actions)
    LabeledTextField(
        label = stringResource(R.string.capture_vendor),
        value = form.vendor,
        onChange = { text -> actions.edit(CaptureField.VENDOR) { it.copy(vendor = text) } },
        modifier = Modifier.errorAnchor(state, CaptureField.VENDOR),
        error = state.error(CaptureField.VENDOR),
        hint = stringResource(R.string.capture_optional),
        keyboardOptions = Words,
    )
    DescriptionInput(state, actions, R.string.capture_description)
    OdometerInput(state, actions, optionalHint = R.string.capture_optional_sentence)
}

@Composable
private fun DescriptionInput(state: CaptureState, actions: CaptureActions, label: Int) {
    LabeledTextField(
        label = stringResource(label),
        value = state.form.description,
        onChange = { text -> actions.edit(CaptureField.DESCRIPTION) { it.copy(description = text) } },
        modifier = Modifier.errorAnchor(state, CaptureField.DESCRIPTION),
        error = state.error(CaptureField.DESCRIPTION),
        hint = stringResource(R.string.capture_optional),
        singleLine = false,
        keyboardOptions = Sentences,
    )
}

@Composable
private fun CategoryInput(state: CaptureState, actions: CaptureActions) {
    val key = state.form.category
    val selected = state.categories?.category(key)
    var choosing by rememberSaveable { mutableStateOf(key == null) }
    val error = state.error(CaptureField.CATEGORY)
    Column(Modifier.errorAnchor(state, CaptureField.CATEGORY), Arrangement.spacedBy(Spacing.xs)) {
        GroupLabel(stringResource(R.string.capture_category), error)
        if (key != null && !choosing && error == null) {
            SelectedCategory(selected, key) { choosing = true }
            return@Column
        }
        val catalog = state.categories
        when {
            catalog != null -> CategoryGrid(expenseCategories(catalog), key) { category ->
                choosing = false
                actions.edit(CaptureField.CATEGORY, CaptureField.PARTS) { it.copy(category = category.key) }
            }
            state.categoriesError != null -> MessageBanner(
                MessageType.ERROR,
                state.categoriesError.resolve(),
                actionLabel = stringResource(R.string.retry),
                onAction = actions.loadCategories,
            )
            else -> SkeletonBlock(height = 240.dp)
        }
    }
}

@Composable
private fun SelectedCategory(category: Category?, key: String, onChange: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        TintedIcon(categoryIcon(category?.icon), parseColor(category?.color) ?: MaterialTheme.colorScheme.primary)
        Text(category?.name ?: key, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = onChange) { Text(stringResource(R.string.capture_change)) }
    }
}

/** Categories as tiles; the ones outside the plan are visible but cannot be chosen. */
@Composable
internal fun CategoryGrid(categories: List<Category>, selected: String?, onSelect: (Category) -> Unit) {
    val columns = if (isLargeFont()) 2 else 3
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        categories.chunked(columns).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                row.forEach { CategoryTile(it, it.key == selected, { onSelect(it) }, Modifier.weight(1f).fillMaxHeight()) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CategoryTile(category: Category, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected, enabled = category.available, role = Role.RadioButton, onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) scheme.primary else scheme.surfaceContainerLow,
        contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
    ) {
        Column(
            Modifier.heightIn(min = 88.dp).padding(Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xxs, Alignment.CenterVertically),
        ) {
            val muted = Modifier.alpha(if (category.available) 1f else 0.6f)
            if (selected) {
                Icon(painterResource(categoryIcon(category.icon)), null, Modifier.size(36.dp).padding(Spacing.xs))
            } else {
                TintedIcon(categoryIcon(category.icon), parseColor(category.color) ?: scheme.primary, muted)
            }
            Text(category.name, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            if (!category.available) PlusHint()
        }
    }
}

@Composable
internal fun PlusHint() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        Icon(painterResource(R.drawable.ic_lock), null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(R.string.capture_with_plus),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PartsInput(state: CaptureState, actions: CaptureActions) {
    val catalog = state.parts
    val chosen = state.form.parts
    if (catalog == null && chosen.isEmpty()) return
    val names = catalog?.parts.orEmpty().associate { it.key to it.name }
    ExpandableSection(
        title = stringResource(R.string.capture_parts),
        supporting = chosen.keys.joinToString { names[it] ?: it }.ifEmpty { stringResource(R.string.capture_parts_hint) },
        initiallyExpanded = chosen.isNotEmpty(),
    ) {
        state.error(CaptureField.PARTS)?.let { Column(Modifier.errorAnchor(state, CaptureField.PARTS)) { ErrorText(it) } }
        catalog?.parts.orEmpty().groupBy { it.group }.forEach { (group, parts) ->
            SecondaryText(catalog?.groups?.firstOrNull { it.key == group }?.name ?: stringResource(R.string.capture_parts_own))
            MultiChoiceChips(
                options = parts,
                selected = parts.filter { it.key in chosen }.toSet(),
                onToggle = { part ->
                    actions.edit(CaptureField.PARTS) {
                        it.copy(parts = if (part.key in it.parts) it.parts - part.key else it.parts + (part.key to ""))
                    }
                },
                label = { it.name },
            )
        }
        chosen.forEach { (key, share) ->
            NumberField(
                label = stringResource(R.string.capture_part_share, names[key] ?: key),
                value = share,
                onChange = { text -> actions.edit(CaptureField.PARTS) { it.copy(parts = it.parts + (key to text)) } },
                unit = "€",
                decimals = 2,
                hint = stringResource(R.string.capture_optional),
            )
        }
    }
}

// ---------- Kilometerstand, Fahrt ----------

@Composable
internal fun OdometerFields(state: CaptureState, actions: CaptureActions) {
    OdometerInput(state, actions)
    DateTimeInput(state, actions)
    DescriptionInput(state, actions, R.string.capture_note)
    SecondaryText(stringResource(R.string.capture_odometer_info))
}

internal val TripPurpose.label: Int
    get() = when (this) {
        TripPurpose.PRIVATE -> R.string.capture_purpose_private
        TripPurpose.BUSINESS -> R.string.capture_purpose_business
        TripPurpose.COMMUTE -> R.string.capture_purpose_commute
    }

@Composable
internal fun TripFields(state: CaptureState, actions: CaptureActions) {
    val form = state.form
    ChoiceChips(
        options = listOf(false, true),
        selected = form.byDistance,
        onSelect = { byDistance ->
            actions.edit(CaptureField.DISTANCE, CaptureField.ODOMETER_START) { it.copy(byDistance = byDistance) }
        },
        label = { stringResource(if (it) R.string.capture_trip_by_distance else R.string.capture_trip_by_odometer) },
    )
    if (form.byDistance) {
        NumberField(
            label = stringResource(R.string.capture_distance),
            value = form.distance,
            onChange = { text -> actions.edit(CaptureField.DISTANCE) { it.copy(distance = text) } },
            modifier = Modifier.errorAnchor(state, CaptureField.DISTANCE),
            unit = "km",
            decimals = 1,
            error = state.error(CaptureField.DISTANCE),
        )
    } else {
        val last = state.currentOdometer?.takeIf { !state.editing }
        NumberField(
            label = stringResource(R.string.capture_odometer_start),
            value = form.odometerStart,
            onChange = { text -> actions.edit(CaptureField.ODOMETER_START) { it.copy(odometerStart = text) } },
            modifier = Modifier.errorAnchor(state, CaptureField.ODOMETER_START),
            unit = "km",
            error = state.error(CaptureField.ODOMETER_START),
        )
        if (last != null && form.odometerStart.isEmpty()) {
            ChoiceChip(
                stringResource(R.string.capture_take_over, formatKm(last)),
                false,
                { actions.edit(CaptureField.ODOMETER_START) { it.copy(odometerStart = last.toString()) } },
                icon = R.drawable.ic_history,
            )
        }
    }
    OdometerInput(state, actions, label = R.string.capture_odometer_end)
    DateTimeInput(state, actions, R.string.capture_trip_start)
    form.endedAt?.let { ended ->
        DateTimeField(
            value = LocalDateTime.parse(ended),
            onChange = { value -> actions.edit(CaptureField.END) { it.copy(endedAt = value.toString()) } },
            modifier = Modifier.errorAnchor(state, CaptureField.END),
            dateLabel = stringResource(R.string.capture_trip_end),
            error = state.error(CaptureField.END),
        )
    }
    Column(Modifier.fillMaxWidth().errorAnchor(state, CaptureField.PURPOSE)) {
        GroupLabel(stringResource(R.string.capture_purpose), state.error(CaptureField.PURPOSE))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            TripPurpose.entries.forEach { purpose ->
                // The purpose of a stored trip stays allowed, whatever the plan is now
                val allowed = state.allowedPurposes?.contains(purpose) != false || purpose == state.draft.baseline.purpose
                val name = stringResource(purpose.label)
                ChoiceChip(
                    label = if (allowed) name else stringResource(R.string.capture_purpose_locked, name),
                    selected = form.purpose == purpose,
                    onClick = { actions.edit(CaptureField.PURPOSE) { it.copy(purpose = purpose) } },
                    icon = if (allowed) null else R.drawable.ic_lock,
                    enabled = allowed,
                )
            }
        }
    }
    listOf(
        Triple(CaptureField.FROM, R.string.capture_from, form.from),
        Triple(CaptureField.TO, R.string.capture_to, form.to),
    ).forEach { (field, label, value) ->
        LabeledTextField(
            label = stringResource(label),
            value = value,
            onChange = { text ->
                actions.edit(field) { if (field == CaptureField.FROM) it.copy(from = text) else it.copy(to = text) }
            },
            modifier = Modifier.errorAnchor(state, field),
            error = state.error(field),
            hint = stringResource(R.string.capture_optional),
            keyboardOptions = Words,
        )
    }
    DescriptionInput(state, actions, R.string.capture_note)
}
