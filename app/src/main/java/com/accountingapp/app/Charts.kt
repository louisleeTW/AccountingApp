package com.accountingapp.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.TealFinanceCheckboxShape
import com.accountingapp.app.theme.TealFinanceExtraColors
import com.accountingapp.app.theme.exactLineBox
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.tealFinanceBudgetSummaryAutoSize
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * The charts that the page 週期紀錄 draws (週期紀錄-清單.md 圖表) and that the month charts reuse: two bars with their values, a ring with its legend, and
 * the detail that a tap shows. They are drawn on the Compose canvas with no library. Every figure and text is given by the caller (it comes from
 * `:shared`); this file decides only the geometry and the colours. The sizes are those of the stage-4 frames (nodes 240:156 to 240:221): a bar 72 wide
 * and at most 110 high, 56 apart, in an area 170 high; a ring 140 across with a band of 28; a legend row 17 high, 8 apart.
 */

/** Which colour a bar takes: income is green, expense is red (both from the theme). */
internal enum class ChartBarKind { Income, Expense }

/** One bar: [value] decides its height; the texts are drawn as they are. [tapText] is the detail that a tap on the bar shows. */
internal data class ChartBar(val name: String, val amountText: String, val value: Long, val kind: ChartBarKind, val tapText: String)

/** One part of a ring: [weight] decides its arc; the texts are drawn as they are. [tapText] is the detail that a tap on the part shows. */
internal data class ChartPart(val name: String, val amountText: String, val shareText: String, val weight: Long, val isOther: Boolean, val tapText: String)

internal val CHART_BAR_AREA_HEIGHT: Dp = 170.dp
internal val CHART_BAR_MAX_HEIGHT: Dp = 110.dp

/** The line that a bar of 0 (or of a value too small to see) keeps (frame 240:3108). */
internal val CHART_BAR_MIN_HEIGHT: Dp = 2.dp
internal val CHART_BAR_WIDTH: Dp = 72.dp
internal val CHART_BAR_GAP: Dp = 56.dp
internal val CHART_RING_SIZE: Dp = 140.dp
internal val CHART_RING_THICKNESS: Dp = 28.dp

/** The space between two parts of a ring (the frames draw the card colour between them). */
private val CHART_RING_PART_GAP: Dp = 2.dp

/** The padding of a chart card inside its border: 16 and the border of 1 (frame node 240:156 places its title at 17). */
private val CHART_CARD_PADDING: Dp = 17.dp
private val CHART_CARD_GAP: Dp = 12.dp

/** The smallest touch height of a bar column, so that a bar of 0 can still be tapped. */
private val CHART_BAR_TOUCH_HEIGHT: Dp = 48.dp

// --- the decisions of the drawing ---

/** The heights of the bars of [values]: the largest is [max], the others in proportion to it (whole dp, half up), none below [min]. */
internal fun barHeights(values: List<Long>, max: Dp = CHART_BAR_MAX_HEIGHT, min: Dp = CHART_BAR_MIN_HEIGHT): List<Dp> {
    val top = values.maxOrNull() ?: return emptyList()
    return values.map { value ->
        if (top <= 0L) min else (max.value.toDouble() * value / top).roundToInt().dp.coerceAtLeast(min)
    }
}

/**
 * The smallest arc of a part of a ring, in degrees (about 4 dp wide on the band). A part whose amount rounds to NT$ 0 (a rule of NT$ 1 a year) or whose
 * share is tiny (手續費 0.3 % is 1 degree) is still a part of the ring and its tap shows its detail (週期紀錄-清單.md 點擊圖表), so it keeps this arc
 * and the other parts share the rest of the circle.
 */
internal const val CHART_MIN_SWEEP = 4f

/**
 * The arcs of the parts in degrees, in the order of [weights]; together they are the whole circle. Weights that are all 0 share it equally. A part
 * whose share of the circle is below [CHART_MIN_SWEEP] (a weight of 0 as well) gets [CHART_MIN_SWEEP], and the other parts share the rest of the
 * circle in proportion to their weights; a part that this sharing would take below [CHART_MIN_SWEEP] gets it too.
 */
internal fun ringSweeps(weights: List<Long>): List<Float> {
    if (weights.isEmpty()) return emptyList()
    val total = weights.sum()
    if (total <= 0L || weights.size * CHART_MIN_SWEEP >= 360f) return weights.map { 360f / weights.size }
    val share = weights.map { 360.0 * it / total }
    val kept = BooleanArray(weights.size) { share[it] < CHART_MIN_SWEEP }
    while (true) {
        val room = 360.0 - kept.count { it } * CHART_MIN_SWEEP
        val rest = share.filterIndexed { index, _ -> !kept[index] }.sum()
        val toSmall = share.indices.filter { !kept[it] && share[it] * room / rest < CHART_MIN_SWEEP }
        if (toSmall.isEmpty()) {
            return share.mapIndexed { index, value -> if (kept[index]) CHART_MIN_SWEEP else (value * room / rest).toFloat() }
        }
        toSmall.forEach { kept[it] = true }
    }
}

/**
 * The index of the part that the point [point] of a ring [size] across (a band [thickness] wide) lies on, or null when the point is in the hole or
 * outside the ring. The first part starts at the top and the parts run clockwise.
 */
internal fun ringPartAt(point: Offset, size: Float, thickness: Float, sweeps: List<Float>): Int? {
    val radius = size / 2f
    val dx = point.x - radius
    val dy = point.y - radius
    val distance = sqrt(dx * dx + dy * dy)
    if (distance > radius || distance < radius - thickness || sweeps.isEmpty()) return null
    var angle = atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI + 90.0
    if (angle < 0.0) angle += 360.0
    if (angle >= 360.0) angle -= 360.0
    var end = 0.0
    sweeps.forEachIndexed { index, sweep ->
        end += sweep
        if (angle < end) return index
    }
    return sweeps.lastIndex
}

/** The left edge (in pixels or in dp, the same unit for all) of the detail of a bar: [shift] left of its column, and inside the area of the chart at both ends. */
internal fun barTooltipLeft(columnLeft: Int, areaWidth: Int, tooltipWidth: Int, shift: Int): Int =
    (columnLeft - shift).coerceIn(0, (areaWidth - tooltipWidth).coerceAtLeast(0))

/** How much wider than its column a figure may be at its own size: the layout shrinks it by up to this share before it gives the figures more room. */
internal const val CHART_FIT_RATIO = 1.25f

/** True when figures of the widths [naturalWidths] (at their own size, in pixels) fit side by side in columns of [columnWidth] pixels. */
internal fun fitsSideBySide(naturalWidths: List<Int>, columnWidth: Float): Boolean = naturalWidths.all { it <= columnWidth * CHART_FIT_RATIO }

/** True when every text of [texts] drawn in [style] fits side by side in columns of [columnWidth] ([fitsSideBySide]). */
@Composable
internal fun textsFitSideBySide(texts: List<String>, style: TextStyle, columnWidth: Dp): Boolean {
    val measurer = rememberTextMeasurer()
    val widthPx = with(LocalDensity.current) { columnWidth.toPx() }
    return fitsSideBySide(texts.map { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width }, widthPx)
}

/** The colour of the part [index] of a ring: the chart colours of the theme in turn (accent, warning, danger, success, text); 其他 is the muted colour. */
internal fun chartPartColor(index: Int, isOther: Boolean, scheme: ColorScheme, extra: TealFinanceExtraColors): Color {
    if (isOther) return scheme.onSurfaceVariant
    return when (index % 5) {
        0 -> scheme.primary
        1 -> extra.warning
        2 -> scheme.error
        3 -> extra.success
        else -> scheme.onSurface
    }
}

/** The colour of a bar: green for income and red for expense. */
internal fun chartBarColor(kind: ChartBarKind, scheme: ColorScheme, extra: TealFinanceExtraColors): Color = when (kind) {
    ChartBarKind.Income -> extra.success
    ChartBarKind.Expense -> scheme.error
}

/**
 * Calls [onTap] after every tap on this element or inside it, whoever takes the tap (it looks at the touch before the children and consumes nothing):
 * the page closes the detail of a chart with it. A drag that scrolls the page is no tap.
 */
internal fun Modifier.onAnyTap(onTap: () -> Unit): Modifier = pointerInput(onTap) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (waitForUpOrCancellation(PointerEventPass.Initial) != null) onTap()
    }
}

// --- the card ---

/** The card of a chart: [title] and the [content] below it. [overlay] draws over the card (the detail of a ring part). */
@Composable
internal fun ChartCard(
    title: String,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box {
            Column(Modifier.fillMaxWidth().padding(CHART_CARD_PADDING), Arrangement.spacedBy(CHART_CARD_GAP)) {
                Text(title, Modifier.lineBox(17.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                content()
            }
            overlay()
        }
    }
}

/** The message that a chart draws in place of its figure (尚無可統計的規則 and the others): 57 high, the text 20 from the top, centred. */
@Composable
internal fun ChartEmpty(text: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = 57.dp), contentAlignment = Alignment.TopCenter) {
        Text(
            text,
            Modifier.padding(top = 20.dp).lineBox(17.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
            textAlign = TextAlign.Center,
        )
    }
}

/** The detail that a tap shows: the text on the inverse colour of the theme, 8 high above and below, 12 left and right (frame node 240:1002). */
@Composable
internal fun ChartTooltip(text: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.extraSmall, color = MaterialTheme.colorScheme.inverseSurface) {
        Text(
            text,
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp).lineBox(17.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}

// --- the bar chart ---

/** A card with a bar chart, or with [emptyText] when the caller has no figure to draw. [selected] is the bar whose detail shows. */
@Composable
internal fun BarChartCard(title: String, bars: List<ChartBar>, emptyText: String?, selected: Int?, onTap: (Int) -> Unit, modifier: Modifier = Modifier) {
    ChartCard(title, modifier) {
        if (emptyText != null) ChartEmpty(emptyText) else BarChart(bars, selected, onTap)
    }
}

/**
 * The bars side by side, bottom aligned and centred, each with its amount above and its name below. A tap on a column (the bar and its two texts) calls
 * [onTap] with its index. The detail of the [selected] bar shows above the column, 24 to the left of it as the frame draws it (node 240:1002).
 */
@Composable
internal fun BarChart(bars: List<ChartBar>, selected: Int?, onTap: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (bars.isEmpty()) return
    val heights = barHeights(bars.map { it.value })
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    var areaOrigin by remember { mutableStateOf(Offset.Zero) }
    var columns by remember { mutableStateOf(emptyMap<Int, Offset>()) }
    val amountStyle = MaterialTheme.typography.labelMedium
    BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = CHART_BAR_AREA_HEIGHT).onGloballyPositioned { areaOrigin = it.positionInRoot() }) {
        val columnMax = (maxWidth - CHART_BAR_GAP * (bars.size - 1)) / bars.size
        // The bars stand side by side as the frames draw them; when an amount is too long for its column (a large system font, a huge amount) they
        // stand one above the other, each with the whole width, so that no amount is cut.
        val sideBySide = textsFitSideBySide(bars.map { it.amountText }, amountStyle, columnMax)
        val column: @Composable (Int, ChartBar) -> Unit = { index, bar ->
            BarColumn(
                bar = bar,
                height = heights[index],
                maxWidth = if (sideBySide) columnMax else maxWidth,
                color = chartBarColor(bar.kind, scheme, extra),
                onClick = { onTap(index) },
                onPlaced = { columns = columns + (index to it) },
            )
        }
        if (sideBySide) {
            Row(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                Arrangement.spacedBy(CHART_BAR_GAP, Alignment.CenterHorizontally),
                Alignment.Bottom,
            ) {
                bars.forEachIndexed { index, bar -> column(index, bar) }
            }
        } else {
            Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter), Arrangement.spacedBy(CHART_CARD_GAP), Alignment.CenterHorizontally) {
                bars.forEachIndexed { index, bar -> column(index, bar) }
            }
        }
        val anchor = selected?.let { columns[it] }
        val detail = selected?.let { bars.getOrNull(it) }
        if (anchor != null && detail != null) {
            val gap = with(LocalDensity.current) { 17.dp.roundToPx() }
            val shift = with(LocalDensity.current) { 24.dp.roundToPx() }
            ChartTooltip(
                detail.tapText,
                Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(placeable.width, placeable.height) {
                        val x = barTooltipLeft((anchor.x - areaOrigin.x).roundToInt(), constraints.maxWidth, placeable.width, shift)
                        placeable.place(x, (anchor.y - areaOrigin.y).roundToInt() - gap - placeable.height)
                    }
                },
            )
        }
    }
}

@Composable
private fun BarColumn(bar: ChartBar, height: Dp, maxWidth: Dp, color: Color, onClick: () -> Unit, onPlaced: (Offset) -> Unit) {
    val amountStyle = MaterialTheme.typography.labelMedium
    Box(
        Modifier
            .widthIn(min = CHART_BAR_WIDTH, max = maxWidth)
            .heightIn(min = CHART_BAR_TOUCH_HEIGHT)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.onGloballyPositioned { onPlaced(it.positionInRoot()) },
            Arrangement.spacedBy(4.dp),
            Alignment.CenterHorizontally,
        ) {
            Text(
                bar.amountText,
                Modifier.lineBox(14.dp),
                style = amountStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                autoSize = tealFinanceBudgetSummaryAutoSize(amountStyle),
            )
            Box(Modifier.width(CHART_BAR_WIDTH).height(height).background(color, MaterialTheme.shapes.extraSmall))
            Text(
                bar.name,
                Modifier.lineBox(14.dp),
                style = MaterialTheme.typography.bodySmall,
                color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// --- the ring chart ---

/**
 * A card with a ring and its legend, or with [emptyText] when there is no part. [selected] is the part whose detail shows, at the top end of the card.
 * [onTap] gets the index of the tapped part, or null for a tap in the hole or beside the ring.
 */
@Composable
internal fun RingChartCard(
    title: String,
    parts: List<ChartPart>,
    centerLabel: String,
    centerValue: String,
    emptyText: String?,
    selected: Int?,
    onTap: (Int?) -> Unit,
    ringDescription: String,
    modifier: Modifier = Modifier,
) {
    ChartCard(
        title,
        modifier,
        overlay = {
            val detail = selected?.let { parts.getOrNull(it) }
            if (detail != null) ChartTooltip(detail.tapText, Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 11.dp))
        },
    ) {
        if (emptyText != null) {
            ChartEmpty(emptyText)
        } else {
            RingChart(parts, centerLabel, centerValue, onTap, ringDescription)
            ChartLegend(parts)
        }
    }
}

/** The ring of [parts] with [centerLabel] and [centerValue] in its hole. A tap calls [onTap] with the part that it hits, or null. */
@Composable
internal fun RingChart(parts: List<ChartPart>, centerLabel: String, centerValue: String, onTap: (Int?) -> Unit, description: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    val sweeps = ringSweeps(parts.map { it.weight })
    val colors = parts.mapIndexed { index, part -> chartPartColor(index, part.isOther, scheme, extra) }
    val latestTap by rememberUpdatedState(onTap)
    // The ring is 140 across at the normal font size (frame node 240:181) and grows with a larger system font, so that the hole keeps the text of its middle whole.
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val thickness = CHART_RING_THICKNESS * scale
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .size(CHART_RING_SIZE * scale)
                .semantics { contentDescription = description }
                .pointerInput(sweeps, thickness) {
                    detectTapGestures { offset -> latestTap(ringPartAt(offset, size.width.toFloat(), thickness.toPx(), sweeps)) }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = thickness.toPx()
                val diameter = size.minDimension - stroke
                val gap = if (parts.size > 1) (CHART_RING_PART_GAP.toPx() / (diameter / 2f) * 180.0 / PI).toFloat() else 0f
                var start = -90f
                sweeps.forEachIndexed { index, sweep ->
                    val drawn = if (parts.size > 1) (sweep - gap).coerceAtLeast(1f) else sweep
                    drawArc(
                        color = colors[index],
                        startAngle = start + (sweep - drawn) / 2f,
                        sweepAngle = drawn,
                        useCenter = false,
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(diameter, diameter),
                        style = Stroke(width = stroke),
                    )
                    start += sweep
                }
            }
            val valueStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
            Column(Modifier.align(Alignment.Center).width(100.dp * scale), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Text(
                    centerLabel,
                    Modifier.lineBox(14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = tealFinanceSecondaryTextColor(scheme),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    autoSize = tealFinanceBudgetSummaryAutoSize(MaterialTheme.typography.bodySmall),
                )
                Text(
                    centerValue,
                    Modifier.exactLineBox(17.dp),
                    style = valueStyle,
                    color = scheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    autoSize = tealFinanceBudgetSummaryAutoSize(valueStyle),
                )
            }
        }
    }
}

/**
 * The legend of a ring: a swatch of the colour of the part, its name, and its amount with its share. Each row is one line (frame nodes 240:189 to 240:204)
 * when the name and the amount fit side by side; when they do not (a large system font, a long amount), the amount goes on a second line at the end, so
 * that a name is cut with an ellipsis only when it is longer than the whole row.
 */
@Composable
internal fun ChartLegend(parts: List<ChartPart>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        parts.forEachIndexed { index, part ->
            LegendRow(part, chartPartColor(index, part.isOther, scheme, extra))
        }
    }
}

@Composable
private fun LegendRow(part: ChartPart, color: Color) {
    val scheme = MaterialTheme.colorScheme
    val amountStyle = MaterialTheme.typography.bodyMedium
    Layout(
        content = {
            // The swatch is 12 across with a corner of 3 (frame node 240:190).
            Box(Modifier.size(12.dp).background(color, TealFinanceCheckboxShape))
            Text(
                part.name,
                Modifier.lineBox(17.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${part.amountText}（${part.shareText}）",
                Modifier.lineBox(17.dp),
                style = amountStyle,
                color = tealFinanceSecondaryTextColor(scheme),
                maxLines = 1,
                softWrap = false,
                autoSize = tealFinanceBudgetSummaryAutoSize(amountStyle),
            )
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val lineGap = 4.dp.roundToPx()
        val available = constraints.maxWidth
        val swatch = measurables[0].measure(Constraints())
        val textWidth = (available - swatch.width - gap).coerceAtLeast(0)
        val nameNatural = measurables[1].maxIntrinsicWidth(Constraints.Infinity)
        val amountNatural = measurables[2].maxIntrinsicWidth(Constraints.Infinity)
        val oneRow = nameNatural + gap + amountNatural <= textWidth
        val amount = measurables[2].measure(Constraints(maxWidth = minOf(amountNatural, textWidth)))
        val name = measurables[1].measure(Constraints(maxWidth = if (oneRow) (textWidth - gap - amount.width).coerceAtLeast(0) else textWidth))
        val height = if (oneRow) maxOf(name.height, amount.height, swatch.height) else name.height + lineGap + amount.height
        layout(available, height) {
            val firstLine = if (oneRow) height else name.height
            swatch.placeRelative(0, (firstLine - swatch.height) / 2)
            name.placeRelative(swatch.width + gap, (firstLine - name.height) / 2)
            if (oneRow) {
                amount.placeRelative(available - amount.width, (height - amount.height) / 2)
            } else {
                amount.placeRelative(available - amount.width, name.height + lineGap)
            }
        }
    }
}
