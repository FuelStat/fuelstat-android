package org.fuelstat.android.design

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.fuelstat.android.R

/** True when side-by-side content should stack because the system font is large. */
@Composable
internal fun isLargeFont(): Boolean = LocalDensity.current.fontScale >= 1.5f

// ---------- Surfaces and headings ----------

/** Card surface with the shared radius and padding; never put one inside another. */
@Composable
fun CardContainer(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            content = content,
        )
    }
}

/** Section title, announced as a heading, with an optional text action at the end. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(vertical = Spacing.xs).semantics { heading() },
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

/** Section whose content opens and closes with a tap on its title row; the state survives rotation. */
@Composable
fun ExpandableSection(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val state = stringResource(if (expanded) R.string.design_expanded else R.string.design_collapsed)
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = state }
                .heightIn(min = 48.dp)
                .padding(vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (supporting != null) SecondaryText(supporting)
            }
            Icon(painterResource(if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more), null)
        }
        AnimatedVisibility(expanded) {
            Column(
                Modifier.fillMaxWidth().padding(bottom = Spacing.xs),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                content = content,
            )
        }
    }
}

/** Label or subtitle text in the secondary colour. */
@Composable
fun SecondaryText(text: String, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
    )
}

// ---------- Figures ----------

/** One figure; [description] is the full spoken sentence, a null [value] shows "–". */
@Immutable
data class StatTileData(
    val label: String,
    val value: String?,
    val unit: String? = null,
    val trend: String? = null,
    val description: String? = null,
    val onClick: (() -> Unit)? = null,
)

/** Tile with a large value, its unit, a label and an optional trend line. */
@Composable
fun StatTile(data: StatTileData, modifier: Modifier = Modifier) {
    val missing = stringResource(R.string.design_empty_value_spoken)
    val spoken = data.description ?: listOfNotNull(
        data.label,
        data.value?.let { listOfNotNull(it, data.unit).joinToString(" ") } ?: missing,
        data.trend,
    ).joinToString(", ")
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = (if (data.onClick != null) Modifier.clickable(onClick = data.onClick) else Modifier)
                .semantics(mergeDescendants = true) { contentDescription = spoken }
                .padding(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            FlowRow(
                modifier = Modifier.clearAndSetSemantics {},
                horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
            ) {
                Text(
                    data.value ?: stringResource(R.string.design_empty_value),
                    style = MaterialTheme.typography.titleLarge.tabular,
                    modifier = Modifier.alignByBaseline(),
                )
                if (data.unit != null && data.value != null) {
                    Text(
                        data.unit,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }
            SecondaryText(data.label, Modifier.clearAndSetSemantics {})
            if (data.trend != null) {
                Text(
                    data.trend,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}

/** Grid of [StatTile]s: rows always fill the width and have equal heights, whatever the number of tiles. */
@Composable
fun StatTileGrid(tiles: List<StatTileData>, modifier: Modifier = Modifier) {
    val largeFont = isLargeFont()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wide = maxWidth >= 600.dp
        val columns = when {
            largeFont && !wide -> 1
            !wide -> 2
            tiles.size == 4 -> 4
            else -> 3
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            tiles.chunked(columns).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    row.forEach { StatTile(it, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
    }
}

// ---------- Chips and badges ----------

/** Single capsule chip; selected in brand colour, otherwise tinted. */
@Composable
fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    iconTint: Color = Color.Unspecified,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = modifier,
        enabled = enabled,
        shape = CircleShape,
        border = null,
        leadingIcon = if (icon == null) null else {
            {
                val tint = if (selected || iconTint == Color.Unspecified) Color.Unspecified else iconTint
                if (tint == Color.Unspecified) {
                    Icon(painterResource(icon), null, Modifier.size(18.dp))
                } else {
                    Icon(painterResource(icon), null, Modifier.size(18.dp), tint = tint)
                }
            }
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = scheme.secondaryContainer,
            labelColor = scheme.onSurface,
            iconColor = scheme.onSurface,
            selectedContainerColor = scheme.primary,
            selectedLabelColor = scheme.onPrimary,
            selectedLeadingIconColor = scheme.onPrimary,
        ),
    )
}

/** Single-select chips that wrap onto several lines, for forms. */
@Composable
fun <T> ChoiceChips(
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> Int?)? = null,
    iconTint: @Composable (T) -> Color = { Color.Unspecified },
) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        options.forEach {
            ChoiceChip(label(it), it == selected, { onSelect(it) }, icon = icon?.invoke(it), iconTint = iconTint(it))
        }
    }
}

/** Multi-select chips that wrap onto several lines. */
@Composable
fun <T> MultiChoiceChips(
    options: List<T>,
    selected: Set<T>,
    onToggle: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> Int?)? = null,
) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        options.forEach { ChoiceChip(label(it), it in selected, { onToggle(it) }, icon = icon?.invoke(it)) }
    }
}

/** Single-select filter chips in one row that scrolls sideways, for the top of lists. */
@Composable
fun <T> FilterChipRow(
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> Int?)? = null,
) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        options.forEach { ChoiceChip(label(it), it == selected, { onSelect(it) }, icon = icon?.invoke(it)) }
    }
}

/** Due status as decided by the API (`ok`, `bald`, `ueberfaellig`, `unbekannt`). */
enum class DueStatus {
    OK, SOON, OVERDUE, UNKNOWN;

    companion object {
        fun fromApi(value: String?): DueStatus = when (value) {
            "ok" -> OK
            "bald" -> SOON
            "ueberfaellig" -> OVERDUE
            else -> UNKNOWN
        }
    }
}

/** Due status as symbol and text in the status colour. */
@Composable
fun StatusBadge(status: DueStatus, text: String, modifier: Modifier = Modifier) {
    val colors = FuelstatTheme.colors
    val (icon, color) = when (status) {
        DueStatus.OK -> R.drawable.ic_check_circle to colors.statusOk
        DueStatus.SOON -> R.drawable.ic_schedule to colors.statusSoon
        DueStatus.OVERDUE -> R.drawable.ic_warning to colors.statusOverdue
        DueStatus.UNKNOWN -> R.drawable.ic_help to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(16.dp), tint = color)
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** [StatusBadge] for the raw `status` value of the API; unknown values are shown neutrally. */
@Composable
fun StatusBadge(status: String?, text: String, modifier: Modifier = Modifier) =
    StatusBadge(DueStatus.fromApi(status), text, modifier)

// ---------- Rows ----------

/** Symbol in a circle (36 dp) tinted with 15 % of [color]; the symbol itself stays in the text colour. */
@Composable
fun TintedIcon(@DrawableRes icon: Int, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.size(36.dp).background(color.copy(alpha = 0.15f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** List row of an entry: tinted symbol, title, subtitle, amount at the end; read by TalkBack as one element. */
@Composable
fun EntryRow(
    @DrawableRes icon: Int,
    color: Color,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    amount: String? = null,
    amountSupporting: String? = null,
    badge: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val stack = isLargeFont()
    val amountContent: @Composable (Alignment.Horizontal) -> Unit = { alignment ->
        Column(horizontalAlignment = alignment) {
            if (amount != null) Text(amount, style = MaterialTheme.typography.titleMedium.tabular)
            if (amountSupporting != null) SecondaryText(amountSupporting)
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 56.dp)
            .padding(vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = if (stack || badge != null) Alignment.Top else Alignment.CenterVertically,
    ) {
        TintedIcon(icon, color)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) SecondaryText(subtitle)
            if (stack) amountContent(Alignment.Start)
            badge?.invoke()
        }
        if (!stack) amountContent(Alignment.End)
    }
}

/** Row that opens another screen: optional symbol, title, supporting text or current value, chevron. */
@Composable
fun NavigationRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    supporting: String? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
    @DrawableRes trailingIcon: Int? = R.drawable.ic_chevron_right,
) {
    val scheme = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else 0.38f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = (if (destructive) scheme.error else scheme.primary).copy(alpha))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = (if (destructive) scheme.error else scheme.onSurface).copy(alpha),
            )
            if (supporting != null) SecondaryText(supporting)
        }
        if (trailingIcon != null) Icon(painterResource(trailingIcon), null, tint = scheme.onSurfaceVariant)
    }
}

/** Card with an optional heading that groups [NavigationRow]s and [SwitchRow]s edge to edge. */
@Composable
fun SettingsGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        if (title != null) SectionHeader(title)
        Surface(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.padding(vertical = Spacing.xxs), content = content)
        }
        if (footer != null) SecondaryText(footer, Modifier.padding(horizontal = Spacing.m))
    }
}

/** Thin decorative separator between rows. */
@Composable
fun RowDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier, color = MaterialTheme.colorScheme.outlineVariant)
}

// ---------- Buttons ----------

/** Main action, full width; while [busy] it stays in place, shows progress and ignores taps. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    val busyLabel = stringResource(R.string.design_busy)
    Button(
        onClick = { if (!busy) onClick() },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { if (busy) stateDescription = busyLabel },
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
    ) {
        if (busy) {
            CircularProgressIndicator(
                Modifier.padding(end = Spacing.xs).size(18.dp).clearAndSetSemantics {},
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
            )
        } else if (icon != null) {
            Icon(painterResource(icon), null, Modifier.padding(end = Spacing.xs).size(18.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** Second action next to a [PrimaryButton], tinted, full width by default. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = Spacing.xs).size(18.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** Action that deletes something, in the error colour; confirm it with [ConfirmDialog]. */
@Composable
fun DestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    @DrawableRes icon: Int? = R.drawable.ic_delete,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = Spacing.xs).size(18.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

// ---------- Messages and states ----------

/** Kind of a [MessageBanner]. */
enum class MessageType { SUCCESS, WARNING, ERROR, INFO }

/** Inline message with symbol, text and close button on one line; announced by TalkBack when it appears. */
@Composable
fun MessageBanner(
    type: MessageType,
    text: String,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = FuelstatTheme.colors
    val (icon, color, name) = when (type) {
        MessageType.SUCCESS -> Triple(R.drawable.ic_check_circle, colors.statusOk, R.string.design_message_success)
        MessageType.WARNING -> Triple(R.drawable.ic_warning, colors.statusSoon, R.string.design_message_warning)
        MessageType.ERROR -> Triple(R.drawable.ic_error, colors.statusOverdue, R.string.design_message_error)
        MessageType.INFO -> Triple(R.drawable.ic_info, MaterialTheme.colorScheme.primary, R.string.design_message_info)
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(Modifier.padding(start = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Icon(painterResource(icon), stringResource(name), Modifier.padding(top = Spacing.s).size(24.dp), tint = color)
            Column(
                Modifier.weight(1f).padding(top = Spacing.s, bottom = if (actionLabel == null) Spacing.s else 0.dp),
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .padding(end = if (onClose == null) Spacing.s else 0.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (actionLabel != null && onAction != null) TextButton(onClick = onAction) { Text(actionLabel) }
            }
            if (onClose != null) {
                IconButton(onClick = onClose) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.design_close))
                }
            }
        }
    }
}

/** Asks before an action that cannot be undone or has wide effects. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    dismissLabel: String = stringResource(R.string.design_cancel),
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(Spacing.s)) {
                Text(text)
                content?.invoke(this)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.run { if (destructive) error else primary },
                ),
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel) } },
        shape = MaterialTheme.shapes.large,
    )
}

/** Centered message for empty lists, placeholders and errors, with an optional action. */
@Composable
fun EmptyState(
    @DrawableRes icon: Int,
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterVertically),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (text != null) SecondaryText(text, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            SecondaryButton(actionLabel, onAction, Modifier)
        }
    }
}

/** Error in plain words with a retry button; [message] is the text of the API or of the error table. */
@Composable
fun ErrorState(
    message: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int = R.drawable.ic_error,
    actionLabel: String = stringResource(R.string.design_retry),
) {
    EmptyState(
        icon = icon,
        title = stringResource(R.string.design_error_title),
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        text = message,
        actionLabel = if (onRetry == null) null else actionLabel,
        onAction = onRetry,
    )
}

/** Full-screen loading indicator, announced to TalkBack; lists use [SkeletonList] instead. */
@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.loading)
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.semantics { contentDescription = label })
    }
}

/** Calm placeholder block in the size of the later content. */
@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, height: Dp = 72.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.secondaryContainer),
    )
}

/** Placeholder rows for a loading list, shown only after [delayMillis] so that fast answers do not flicker. */
@Composable
fun SkeletonList(
    modifier: Modifier = Modifier,
    rows: Int = 6,
    rowHeight: Dp = 72.dp,
    delayMillis: Long = 300,
) {
    var visible by remember { mutableStateOf(delayMillis <= 0) }
    LaunchedEffect(Unit) {
        delay(delayMillis)
        visible = true
    }
    val label = stringResource(R.string.loading)
    Column(
        modifier.fillMaxWidth().semantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        if (visible) repeat(rows) { SkeletonBlock(height = rowHeight) }
    }
}

/** Note that the shown data is a saved copy; [asOf] is the formatted time, for example "24.12., 18:05 Uhr". */
@Composable
fun OfflineNote(asOf: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_cloud_off),
            null,
            Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SecondaryText(stringResource(R.string.design_offline_as_of, asOf))
    }
}
