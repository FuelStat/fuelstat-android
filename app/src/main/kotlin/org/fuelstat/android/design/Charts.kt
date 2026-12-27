package org.fuelstat.android.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.fuelstat.android.R
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** One series of a chart; [values] has one item per label, null is a gap. */
@Immutable
data class ChartSeries(val name: String, val color: Color, val values: List<Double?>)

/** One part of a [ShareBar]; [formatted] is the text shown for it, for example "120,00 € (34 %)". */
@Immutable
data class ChartShare(val name: String, val value: Double, val color: Color, val formatted: String)

/** Bar chart, several series are stacked; [summary] is the spoken sentence, tapping a bar shows its values. */
@Composable
fun BarChart(
    labels: List<String>,
    series: List<ChartSeries>,
    summary: String,
    format: (Double) -> String,
    modifier: Modifier = Modifier,
    axisFormat: (Double) -> String = format,
    height: Dp = 200.dp,
    showValueList: Boolean = true,
) {
    val totals = labels.indices.map { i -> series.sumOf { (it.values.getOrNull(i) ?: 0.0).coerceAtLeast(0.0) } }
    val scale = remember(totals) { AxisScale.of(0.0, totals.maxOrNull() ?: 0.0) }
    AxisChart(labels, series, summary, format, axisFormat, scale, modifier, height, showValueList, dashed = false) { plot, _ ->
        val slot = plot.width / labels.size.coerceAtLeast(1)
        val barWidth = (slot * 0.64f).coerceAtMost(32.dp.toPx())
        val gap = 2.dp.toPx()
        labels.indices.forEach { index ->
            val parts = series.mapNotNull { s ->
                s.values.getOrNull(index)?.takeIf { it > 0 }?.let { s.color to it }
            }
            val left = plot.left + slot * index + (slot - barWidth) / 2
            var sum = 0.0
            parts.forEachIndexed { partIndex, (color, value) ->
                val bottom = scale.y(sum, plot) - if (partIndex > 0) gap else 0f
                sum += value
                val top = scale.y(sum, plot).coerceAtMost(bottom - 1f)
                val radius = if (partIndex == parts.lastIndex) CornerRadius(minOf(4.dp.toPx(), barWidth / 2, bottom - top)) else CornerRadius.Zero
                drawPath(
                    Path().apply {
                        addRoundRect(
                            RoundRect(Rect(left, top, left + barWidth, bottom), topLeft = radius, topRight = radius),
                        )
                    },
                    color,
                )
            }
        }
    }
}

/** Line chart; from three series on the lines also differ by dashes, tapping shows the values of a point. */
@Composable
fun LineChart(
    labels: List<String>,
    series: List<ChartSeries>,
    summary: String,
    format: (Double) -> String,
    modifier: Modifier = Modifier,
    axisFormat: (Double) -> String = format,
    height: Dp = 200.dp,
    startAtZero: Boolean = false,
    showValueList: Boolean = true,
) {
    val values = series.flatMap { it.values.filterNotNull() }
    val scale = remember(values, startAtZero) {
        AxisScale.of(if (startAtZero) 0.0 else values.minOrNull() ?: 0.0, values.maxOrNull() ?: 0.0)
    }
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val dashed = series.size > 2
    AxisChart(labels, series, summary, format, axisFormat, scale, modifier, height, showValueList, dashed) { plot, selected ->
        val slot = plot.width / labels.size.coerceAtLeast(1)
        fun point(index: Int, value: Double) = Offset(plot.left + slot * (index + 0.5f), scale.y(value, plot))
        series.forEachIndexed { seriesIndex, s ->
            val path = Path()
            var connected = false
            s.values.take(labels.size).forEachIndexed { index, value ->
                if (value == null) {
                    connected = false
                } else {
                    val p = point(index, value)
                    if (connected) path.lineTo(p.x, p.y) else path.moveTo(p.x, p.y)
                    connected = true
                }
            }
            drawPath(
                path,
                s.color,
                style = Stroke(
                    2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = if (dashed) dash(seriesIndex, density) else null,
                ),
            )
            s.values.take(labels.size).forEachIndexed { index, value ->
                // Dots on every point only while they stay readable; a value between two gaps always needs one.
                val alone = s.values.getOrNull(index - 1) == null && s.values.getOrNull(index + 1) == null
                if (value != null && (index == selected || alone || labels.size <= 12)) {
                    val radius = if (index == selected) 5.dp.toPx() else 3.dp.toPx()
                    drawCircle(surface, radius + 2.dp.toPx(), point(index, value))
                    drawCircle(s.color, radius, point(index, value))
                }
            }
        }
    }
}

/** Shares of a whole as one horizontal bar with a legend that carries every value. */
@Composable
fun ShareBar(shares: List<ChartShare>, summary: String, modifier: Modifier = Modifier, height: Dp = 16.dp) {
    val visible = shares.filter { it.value > 0 }
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Spacing.xs)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(4.dp))
                .semantics { contentDescription = summary },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            visible.forEach { Box(Modifier.weight(it.value.toFloat()).fillMaxHeight().background(it.color)) }
        }
        shares.forEach { share ->
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(10.dp).background(share.color, CircleShape))
                // Side by side a large font leaves so little width that names break inside words.
                if (isLargeFont()) {
                    Column(Modifier.weight(1f)) {
                        Text(share.name, style = MaterialTheme.typography.bodyMedium)
                        Text(share.formatted, style = MaterialTheme.typography.bodyMedium.tabular)
                    }
                } else {
                    Text(share.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(share.formatted, style = MaterialTheme.typography.bodyMedium.tabular)
                }
            }
        }
    }
}

private fun dash(index: Int, density: Float): PathEffect? = when (index % 3) {
    1 -> PathEffect.dashPathEffect(floatArrayOf(8f * density, 6f * density))
    2 -> PathEffect.dashPathEffect(floatArrayOf(1f * density, 6f * density))
    else -> null
}

/** Axis from [min] to [max] with round steps. */
internal data class AxisScale(val min: Double, val max: Double, val step: Double) {
    val ticks: List<Double> get() = (0..Math.round((max - min) / step).toInt()).map { min + it * step }

    fun y(value: Double, plot: Rect): Float = (plot.bottom - (value - min) / (max - min) * plot.height).toFloat()

    companion object {
        fun of(low: Double, high: Double): AxisScale {
            // All values zero (or none at all): an axis from 0 to 1 keeps the grid visible.
            if (low == 0.0 && high == 0.0) return AxisScale(0.0, 1.0, 1.0)
            val span = (high - low).takeIf { it > 0 } ?: high.coerceAtLeast(1.0)
            val magnitude = 10.0.pow(floor(log10(span / 4)))
            val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * magnitude }.first { it >= span / 4 * 0.999 }
            val min = floor(low / step) * step
            val max = (ceil(high / step) * step).takeIf { it > min } ?: (min + step)
            return AxisScale(min, max, step)
        }
    }
}

@Composable
private fun AxisChart(
    labels: List<String>,
    series: List<ChartSeries>,
    summary: String,
    format: (Double) -> String,
    axisFormat: (Double) -> String,
    scale: AxisScale,
    modifier: Modifier,
    height: Dp,
    showValueList: Boolean,
    dashed: Boolean,
    drawData: DrawScope.(plot: Rect, selected: Int?) -> Unit,
) {
    var selected by remember(labels, series) { mutableStateOf<Int?>(null) }
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.tabular.copy(color = scheme.onSurfaceVariant)
    val yLabels = scale.ticks.map { measurer.measure(axisFormat(it), axisStyle) }
    val yWidth = yLabels.maxOf { it.size.width }.toFloat()

    fun valuesAt(index: Int) = series.mapNotNull { s ->
        s.values.getOrNull(index)?.let { if (series.size > 1) "${s.name} ${format(it)}" else format(it) }
    }
    val none = stringResource(R.string.design_empty_value_spoken)

    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(Spacing.xs)) {
        if (series.size > 1) Legend(series, dashed)
        Text(
            selected?.let { i -> labels[i] + ": " + valuesAt(i).joinToString(", ").ifEmpty { none } }
                ?: stringResource(R.string.design_chart_hint),
            style = MaterialTheme.typography.bodySmall.tabular,
            color = if (selected == null) scheme.onSurfaceVariant else scheme.onSurface,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .clearAndSetSemantics { contentDescription = summary }
                .pointerInput(labels, yWidth) {
                    detectTapGestures { tap ->
                        val left = yWidth + 8.dp.toPx()
                        val index = ((tap.x - left) / ((size.width - left) / labels.size.coerceAtLeast(1))).toInt()
                        selected = index.takeIf { it in labels.indices && it != selected }
                    }
                },
        ) {
            val lineHeight = yLabels.first().size.height.toFloat()
            val plot = Rect(yWidth + 8.dp.toPx(), lineHeight / 2, size.width, size.height - lineHeight - 6.dp.toPx())
            selected?.let {
                val slot = plot.width / labels.size
                drawRect(scheme.secondaryContainer, Offset(plot.left + slot * it, plot.top), Size(slot, plot.height))
            }
            scale.ticks.forEachIndexed { i, tick ->
                val y = scale.y(tick, plot)
                drawLine(scheme.outlineVariant, Offset(plot.left, y), Offset(plot.right, y), 1.dp.toPx())
                val text = yLabels[i]
                // With a very large font the axis labels would overlap, so every second one is left out.
                val crowded = plot.height / (scale.ticks.size - 1) < text.size.height
                if (!crowded || i % 2 == 0) drawText(text, topLeft = Offset(yWidth - text.size.width, y - text.size.height / 2f))
            }
            drawXLabels(labels, plot, measurer, axisStyle)
            drawData(plot, selected)
        }
        if (showValueList && labels.isNotEmpty()) {
            ExpandableSection(stringResource(R.string.design_chart_values)) {
                labels.forEachIndexed { index, label ->
                    FlowRow(
                        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SecondaryText(label)
                        Text(
                            valuesAt(index).joinToString(", ").ifEmpty { none },
                            style = MaterialTheme.typography.bodyMedium.tabular,
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawXLabels(labels: List<String>, plot: Rect, measurer: TextMeasurer, style: TextStyle) {
    if (labels.isEmpty()) return
    val texts: List<TextLayoutResult> = labels.map { measurer.measure(it, style, maxLines = 1) }
    val slot = plot.width / labels.size
    val every = ceil((texts.maxOf { it.size.width } + 6.dp.toPx()) / slot).toInt().coerceAtLeast(1)
    var previousEnd = 0f
    for (index in labels.indices step every) {
        val text = texts[index]
        val x = (plot.left + slot * (index + 0.5f) - text.size.width / 2f)
            .coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f))
        // The first label is pushed to the right by the edge and could run into the second one.
        if (x < previousEnd) continue
        previousEnd = x + text.size.width + 6.dp.toPx()
        drawText(text, topLeft = Offset(x, size.height - text.size.height))
    }
}

@Composable
private fun Legend(series: List<ChartSeries>, dashed: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        series.forEachIndexed { index, s ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (dashed) {
                    Canvas(Modifier.size(24.dp, 10.dp)) {
                        drawLine(
                            s.color, Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx(),
                            StrokeCap.Round, dash(index, density),
                        )
                    }
                } else {
                    Box(Modifier.size(10.dp).background(s.color, CircleShape))
                }
                Text(s.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
