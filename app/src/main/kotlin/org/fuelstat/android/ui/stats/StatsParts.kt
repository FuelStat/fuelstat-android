package org.fuelstat.android.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ChartSeries
import org.fuelstat.android.design.ChartShare
import org.fuelstat.android.design.FuelstatTheme
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SkeletonBlock
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.isLargeFont
import org.fuelstat.android.design.parseColor
import org.fuelstat.android.design.tabular
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.energyColor
import org.fuelstat.core.NO_VALUE
import org.fuelstat.core.api.FuelType

// Small building blocks of the statistics sections.

@Composable
internal fun ColorRef.resolve(fuelType: FuelType): Color = when (this) {
    is ColorRef.Energy -> energyColor(key)
    is ColorRef.Hex -> parseColor(value) ?: FuelstatTheme.colors.purposeExpense
    ColorRef.VehicleEnergy -> fuelType.energyColor
    ColorRef.Brand -> MaterialTheme.colorScheme.primary
    ColorRef.Neutral -> FuelstatTheme.colors.purposeOdometer
}

@Composable
internal fun ChartData.resolvedSeries(fuelType: FuelType): List<ChartSeries> =
    series.map { ChartSeries(it.name, it.color.resolve(fuelType), it.values) }

@Composable
internal fun List<ShareData>.resolvedShares(fuelType: FuelType): List<ChartShare> =
    map { ChartShare(it.name, it.value, it.color.resolve(fuelType), it.formatted) }

/** Card with a heading, an optional explanation and its content. */
@Composable
internal fun SectionCard(title: String, text: String? = null, content: @Composable ColumnScope.() -> Unit) {
    CardContainer {
        Column {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            if (text != null) SecondaryText(text)
        }
        content()
    }
}

/** Label on the left, value on the right with an optional detail below; read by TalkBack as one element. */
@Composable
internal fun ValueRow(row: StatRow, modifier: Modifier = Modifier) {
    val none = stringResource(R.string.design_empty_value_spoken)
    val spoken = listOfNotNull(row.label, if (row.value == NO_VALUE) none else row.value, row.detail).joinToString(", ")
    val stack = isLargeFont()
    val align = if (stack) TextAlign.Start else TextAlign.End
    val value: @Composable (Modifier) -> Unit = {
        Text(row.value, it, style = MaterialTheme.typography.bodyLarge.tabular, fontWeight = FontWeight.SemiBold, textAlign = align)
    }
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }.padding(vertical = Spacing.xxs)) {
        if (stack) {
            SecondaryText(row.label)
            value(Modifier)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                SecondaryText(row.label, Modifier.weight(1f).alignByBaseline())
                value(Modifier.alignByBaseline())
            }
        }
        if (row.detail != null) {
            Text(
                row.detail,
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall.tabular,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = align,
            )
        }
    }
}

@Composable
internal fun ValueRows(rows: List<StatRow>) {
    Column {
        rows.forEachIndexed { index, row ->
            if (index > 0) RowDivider()
            ValueRow(row)
        }
    }
}

/** Heading of a group inside a card, for example a year or an energy. */
@Composable
internal fun GroupTitle(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

/** Thin bar; the text next to it carries the value, so TalkBack skips it. */
@Composable
internal fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth(fraction).height(6.dp).clip(MaterialTheme.shapes.small).background(color))
    }
}

/**
 * Placeholder, error with retry or [content] of one section. Loaded values stay visible while they are refreshed;
 * if that fails a note says so.
 */
@Composable
internal fun <T> Section(state: LoadState<T>, onRetry: () -> Unit, height: Int = 160, content: @Composable (T) -> Unit) {
    val data = state.data
    when {
        data != null -> {
            if (state.error != null) {
                MessageBanner(
                    MessageType.WARNING,
                    stringResource(R.string.stats_refresh_failed, state.error.resolve()),
                )
            }
            content(data)
        }
        state.error != null -> MessageBanner(
            MessageType.ERROR,
            state.error.resolve(),
            actionLabel = stringResource(R.string.design_retry),
            onAction = onRetry,
        )
        else -> {
            val label = stringResource(R.string.loading)
            SkeletonBlock(Modifier.semantics { contentDescription = label }, height.dp)
        }
    }
}

/** Friendly note inside a card that has nothing to show yet. */
@Composable
internal fun EmptyNote(title: String, text: String) {
    CardContainer {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        SecondaryText(text)
    }
}
