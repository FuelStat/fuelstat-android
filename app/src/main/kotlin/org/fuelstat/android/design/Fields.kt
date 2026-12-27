package org.fuelstat.android.design

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.fuelstat.android.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val GermanDate: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMANY)
private val GermanTime: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY)

private fun Modifier.fieldSemantics(errorText: String?, type: ContentType? = null) = semantics {
    if (errorText != null) error(errorText)
    if (type != null) contentType = type
}

private fun supporting(error: String?, hint: String?): (@Composable () -> Unit)? =
    (error ?: hint)?.let { { Text(it) } }

/** Text field with a visible label; [error] replaces [hint] and is announced by TalkBack. */
@Composable
fun LabeledTextField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    hint: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    contentType: ContentType? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth().fieldSemantics(error, contentType),
        enabled = enabled,
        label = { Text(label) },
        supportingText = supporting(error, hint),
        isError = error != null,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        trailingIcon = trailing,
        shape = MaterialTheme.shapes.medium,
    )
}

/** Password field with a show/hide button; [newPassword] tells password managers to offer a new one. */
@Composable
fun PasswordField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    hint: String? = null,
    enabled: Boolean = true,
    newPassword: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier
            .fillMaxWidth()
            .fieldSemantics(error, if (newPassword) ContentType.NewPassword else ContentType.Password),
        enabled = enabled,
        label = { Text(label) },
        supportingText = supporting(error, hint),
        isError = error != null,
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
        keyboardActions = keyboardActions,
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    painterResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                    stringResource(if (visible) R.string.design_hide_password else R.string.design_show_password),
                )
            }
        },
        shape = MaterialTheme.shapes.medium,
    )
}

/**
 * Large number field with label and unit. [value] is the typed text with a German comma;
 * read it with [parseGermanNumber]. [decimals] 0 allows whole numbers only.
 */
@Composable
fun NumberField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    unit: String? = null,
    decimals: Int = 0,
    error: String? = null,
    hint: String? = null,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Next,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(sanitizeNumberInput(it, decimals)) },
        modifier = modifier.fillMaxWidth().fieldSemantics(error),
        enabled = enabled,
        textStyle = MaterialTheme.typography.titleLarge.tabular,
        label = { Text(label) },
        suffix = unit?.let { { Text(it, style = MaterialTheme.typography.bodyMedium) } },
        supportingText = supporting(error, hint),
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimals > 0) KeyboardType.Decimal else KeyboardType.Number,
            imeAction = imeAction,
        ),
        keyboardActions = keyboardActions,
        shape = MaterialTheme.shapes.medium,
    )
}

private val ThousandsGroups = Regex("""\d{1,3}(\.\d{3})+""")

/** Keeps digits and one comma; accepts a point as decimal separator and pasted values such as "1.234,5". */
internal fun sanitizeNumberInput(raw: String, decimals: Int): String {
    val trimmed = raw.filter { it.isDigit() || it == ',' || it == '.' }
    val grouped = ',' in trimmed && trimmed.indexOf('.') in 0 until trimmed.indexOf(',')
    val plain = when {
        grouped || (decimals == 0 && ThousandsGroups.matches(trimmed)) -> trimmed.replace(".", "")
        else -> trimmed.replace('.', ',')
    }
    val whole = plain.substringBefore(',')
    if (decimals == 0 || ',' !in plain) return whole
    return whole + "," + plain.substringAfter(',').filter { it.isDigit() }.take(decimals)
}

/** Value of a [NumberField] text ("1234,5"), or null when it is empty or not a number. */
fun parseGermanNumber(text: String): Double? =
    text.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toDoubleOrNull()

/** Read-only field that opens a picker on tap and is read by TalkBack as one button. */
@Composable
private fun PickerField(
    label: String,
    text: String,
    icon: Int,
    onClick: () -> Unit,
    modifier: Modifier,
    error: String?,
    enabled: Boolean,
) {
    val spoken = text.ifEmpty { stringResource(R.string.design_empty_value_spoken) }
    Box(modifier) {
        OutlinedTextField(
            value = text,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            label = { Text(label) },
            supportingText = supporting(error, null),
            isError = error != null,
            singleLine = true,
            trailingIcon = { Icon(painterResource(icon), null) },
            shape = MaterialTheme.shapes.medium,
        )
        Box(
            Modifier
                .matchParentSize()
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics {
                    contentDescription = "$label, $spoken"
                    if (error != null) error(error)
                },
        )
    }
}

/** Date field (German format) with the Material date picker; [onClear] adds a "Leeren" button to the picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    label: String,
    value: LocalDate?,
    onChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
    onClear: (() -> Unit)? = null,
    maxDate: LocalDate? = null,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    PickerField(
        label, value?.format(GermanDate).orEmpty(), R.drawable.ic_calendar_month, { open = true },
        modifier.fillMaxWidth(), error, enabled,
    )
    if (!open) return
    // The picker works in UTC days, independent of the device's time zone.
    val state = rememberDatePickerState(
        initialSelectedDateMillis = (value ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = maxDate == null || !utcDate(utcTimeMillis).isAfter(maxDate)
            override fun isSelectableYear(year: Int) = maxDate == null || year <= maxDate.year
        },
    )
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onChange(utcDate(it)) }
                open = false
            }) { Text(stringResource(R.string.design_ok)) }
        },
        dismissButton = {
            if (onClear != null && value != null) {
                TextButton(onClick = { onClear(); open = false }) { Text(stringResource(R.string.design_clear)) }
            }
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.design_cancel)) }
        },
    ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
}

private fun utcDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

/** Time field (24 hours) with a keyboard time picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(
    label: String,
    value: LocalTime?,
    onChange: (LocalTime) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    PickerField(
        label, value?.format(GermanTime).orEmpty(), R.drawable.ic_schedule, { open = true },
        modifier.fillMaxWidth(), error, enabled,
    )
    if (!open) return
    val initial = value ?: LocalTime.now()
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(label) },
        text = { TimeInput(state) },
        confirmButton = {
            TextButton(onClick = {
                onChange(LocalTime.of(state.hour, state.minute))
                open = false
            }) { Text(stringResource(R.string.design_ok)) }
        },
        dismissButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.design_cancel)) }
        },
    )
}

/** Date and time side by side, below each other with a large system font. */
@Composable
fun DateTimeField(
    value: LocalDateTime,
    onChange: (LocalDateTime) -> Unit,
    modifier: Modifier = Modifier,
    dateLabel: String = stringResource(R.string.design_date),
    timeLabel: String = stringResource(R.string.design_time),
    error: String? = null,
    enabled: Boolean = true,
    maxDate: LocalDate? = null,
) {
    val date: @Composable (Modifier) -> Unit = {
        DateField(dateLabel, value.toLocalDate(), { d -> onChange(value.with(d)) }, it, error, enabled, maxDate = maxDate)
    }
    val time: @Composable (Modifier) -> Unit = {
        TimeField(timeLabel, value.toLocalTime(), { t -> onChange(value.with(t)) }, it, enabled = enabled)
    }
    if (isLargeFont()) {
        Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Spacing.xs)) {
            date(Modifier)
            time(Modifier)
        }
    } else {
        Row(modifier.fillMaxWidth(), Arrangement.spacedBy(Spacing.xs)) {
            date(Modifier.weight(3f))
            time(Modifier.weight(2f))
        }
    }
}

/** Field that opens a menu with fixed options; use chips instead for up to five short options. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DropdownField(
    label: String,
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    optionLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    error: String? = null,
    hint: String? = null,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { if (enabled) open = it }, modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selected?.let { optionLabel(it) }.orEmpty(),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
                .fieldSemantics(error),
            label = { Text(label) },
            supportingText = supporting(error, hint),
            isError = error != null,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            shape = MaterialTheme.shapes.medium,
        )
        ExposedDropdownMenu(open, { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                    trailingIcon = if (option != selected) null else {
                        { Icon(painterResource(R.drawable.ic_check), null) }
                    },
                )
            }
        }
    }
}

/** Setting with a switch; the whole row toggles it. */
@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    icon: Int? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (supporting != null) SecondaryText(supporting)
        }
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Six digit boxes for the 2FA code, with paste and SMS/authenticator autofill; [onComplete] fires at six digits. */
@Composable
fun CodeField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
    onComplete: ((String) -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Spacing.xs)) {
        SecondaryText(label, Modifier.clearAndSetSemantics {})
        BasicTextField(
            value = value,
            onValueChange = { raw ->
                val code = raw.filter(Char::isDigit).take(CODE_LENGTH)
                if (code != value) {
                    onChange(code)
                    if (code.length == CODE_LENGTH) onComplete?.invoke(code)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .fieldSemantics(error, ContentType.SmsOtpCode)
                .semantics { contentDescription = label },
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            decorationBox = {
                // The real text field stays invisible, so the boxes are drawn from the value alone.
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Spacing.xs)) {
                    repeat(CODE_LENGTH) { index -> CodeDigit(value.getOrNull(index), index == value.length, error != null) }
                }
            },
        )
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = scheme.error)
        }
    }
}

@Composable
private fun RowScope.CodeDigit(digit: Char?, active: Boolean, error: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val color = if (error) scheme.error else if (active) scheme.primary else scheme.outline
    Box(
        Modifier
            .weight(1f)
            .widthIn(max = 56.dp)
            .heightIn(min = 56.dp)
            .border(if (active) 2.dp else 1.dp, color, MaterialTheme.shapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            digit?.toString().orEmpty(),
            style = MaterialTheme.typography.titleLarge.tabular,
            textAlign = TextAlign.Center,
        )
    }
}

private const val CODE_LENGTH = 6
