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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.accountingapp.app.theme.TEAL_FINANCE_LEGEND_AMOUNT_WIDTH
import com.accountingapp.app.theme.TEAL_FINANCE_LEGEND_DOT
import com.accountingapp.app.theme.TEAL_FINANCE_LEGEND_ROW_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_LEGEND_ROW_PADDING_HORIZONTAL
import com.accountingapp.app.theme.TEAL_FINANCE_LEGEND_ROW_PADDING_VERTICAL
import com.accountingapp.app.theme.TEAL_FINANCE_LEGEND_SHARE_WIDTH
import com.accountingapp.app.theme.TEAL_FINANCE_LINE_BOTTOM
import com.accountingapp.app.theme.TEAL_FINANCE_LINE_DOT
import com.accountingapp.app.theme.TEAL_FINANCE_LINE_DOT_SELECTED
import com.accountingapp.app.theme.TEAL_FINANCE_LINE_STROKE
import com.accountingapp.app.theme.TEAL_FINANCE_LINE_TOP
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_BAR_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_BAR_SELECTED_BORDER
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_BAR_WIDTH
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_RING_SIZE
import com.accountingapp.app.theme.TEAL_FINANCE_PLOT_BASELINE
import com.accountingapp.app.theme.TEAL_FINANCE_PLOT_GRID_MIDDLE
import com.accountingapp.app.theme.TEAL_FINANCE_PLOT_GRID_TOP
import com.accountingapp.app.theme.TEAL_FINANCE_PLOT_LABEL_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_PLOT_LABEL_LINE
import com.accountingapp.app.theme.TEAL_FINANCE_SKELETON_BAR_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_SKELETON_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_SKELETON_WIDTH_SHARES
import com.accountingapp.app.theme.TEAL_FINANCE_TIP_ARROW_HEIGHT
import com.accountingapp.app.theme.TEAL_FINANCE_TIP_ARROW_INSET
import com.accountingapp.app.theme.TEAL_FINANCE_TIP_ARROW_WIDTH
import com.accountingapp.app.theme.TEAL_FINANCE_TIP_LEADER_WIDTH
import com.accountingapp.app.theme.TealFinanceChartBarShape
import com.accountingapp.app.theme.TealFinanceChartSwatchShape
import com.accountingapp.app.theme.TealFinanceCheckboxShape
import com.accountingapp.app.theme.TealFinancePillShape
import com.accountingapp.app.theme.TealFinanceExtraColors
import com.accountingapp.app.theme.exactLineBox
import com.accountingapp.app.theme.extraColors
import com.accountingapp.app.theme.lineBox
import com.accountingapp.app.theme.tealFinanceBudgetSummaryAutoSize
import com.accountingapp.app.theme.tealFinanceChartAxisTextStyle
import com.accountingapp.app.theme.tealFinanceChartLegendTextStyle
import com.accountingapp.app.theme.tealFinanceChartRingValueStyle
import com.accountingapp.app.theme.tealFinanceChartSmallTextStyle
import com.accountingapp.app.theme.tealFinanceChartTipTextStyle
import com.accountingapp.app.theme.tealFinanceChartTitleStyle
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.presentation.ChartType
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

/** The test tag of a column of a chart that takes the tap of one bar or one point; the detail of the chart floats over such columns by design. */
internal const val CHART_TAP_COLUMN_TAG = "chart-tap-column"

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

/**
 * The top padding (pixels) that the bars side by side get so that the detail of the tapped bar stays clear of the title of the card: the detail
 * ([tipLeft], [tipWidth], [tipHeight]) stands [gap] above the top of its column, which is [columnTop] below the top of the bars. When the detail
 * and the title ([titleLeft] to [titleRight], [titleTop] to [titleBottom]) share a part of their width, the detail stays below the title;
 * else it may stand beside the title (frame node 240:1002 at 390 dp) but stays inside the card ([cardPadding] above the title). The y values
 * are from the top of the chart area. A result that is not larger than the free room above the bars changes nothing.
 */
internal fun barDetailTopRoom(
    tipLeft: Int,
    tipWidth: Int,
    tipHeight: Int,
    gap: Int,
    columnTop: Int,
    titleLeft: Int,
    titleRight: Int,
    titleTop: Int,
    titleBottom: Int,
    cardPadding: Int,
): Int {
    val besideTitle = tipLeft >= titleRight || tipLeft + tipWidth <= titleLeft
    val limit = if (besideTitle) titleTop - cardPadding else titleBottom
    return (limit + gap + tipHeight - columnTop).coerceAtLeast(0)
}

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

/**
 * The card of a chart: [title] and the [content] below it. [overlay] draws over the card (the detail of a ring part). [action] stands at the end of
 * the title row (the type switch of the month ring). [titleStyle] and [titleLine] are the style and the line box of the title (the month charts
 * draw 16 Bold in 19), [gap] the space between the title row and the parts of the content.
 */
@Composable
internal fun ChartCard(
    title: String,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
    titleStyle: TextStyle? = null,
    titleLine: Dp = 17.dp,
    action: (@Composable () -> Unit)? = null,
    gap: Dp = CHART_CARD_GAP,
    onTitleSized: ((IntSize) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box {
            Column(Modifier.fillMaxWidth().padding(CHART_CARD_PADDING), Arrangement.spacedBy(gap)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(
                        title,
                        Modifier.weight(1f, fill = false)
                            .then(if (onTitleSized != null) Modifier.onSizeChanged(onTitleSized) else Modifier)
                            .then(if (titleStyle != null) Modifier.textLine(titleLine) else Modifier.lineBox(titleLine)),
                        style = titleStyle ?: MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    action?.invoke()
                }
                content()
            }
            overlay()
        }
    }
}

/** The message that a chart draws in place of its figure (尚無可統計的規則 and the others): 57 high, the text 20 from the top, centred. */
@Composable
internal fun ChartEmpty(text: String, minHeight: Dp = 57.dp) {
    Box(Modifier.fillMaxWidth().heightIn(min = minHeight), contentAlignment = Alignment.TopCenter) {
        Text(
            text,
            Modifier.padding(top = 20.dp).lineBox(17.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The detail that a tap shows: the text on the inverse colour of the theme, 8 high above and below, 12 left and right (frame node 240:1002). The
 * [compact] detail of the month charts is 12 Medium with 6 above and below and 10 left and right (frame node 251:434); it takes one line and
 * draws a smaller text when the text is wider than the room that the plot gives it (a large system font, a huge amount), so that nothing is cut.
 */
@Composable
internal fun ChartTooltip(text: String, modifier: Modifier = Modifier, compact: Boolean = false) {
    Surface(modifier, shape = MaterialTheme.shapes.extraSmall, color = MaterialTheme.colorScheme.inverseSurface) {
        if (compact) {
            Text(
                text,
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp).textLine(14.dp),
                style = tealFinanceChartTipTextStyle(MaterialTheme.typography),
                color = MaterialTheme.colorScheme.inverseOnSurface,
                maxLines = 1,
                autoSize = tealFinanceBudgetSummaryAutoSize(tealFinanceChartTipTextStyle(MaterialTheme.typography)),
            )
        } else {
            Text(
                text,
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp).lineBox(17.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
            )
        }
    }
}

// --- the bar chart ---

/** A card with a bar chart, or with [emptyText] when the caller has no figure to draw. [selected] is the bar whose detail shows. */
@Composable
internal fun BarChartCard(title: String, bars: List<ChartBar>, emptyText: String?, selected: Int?, onTap: (Int) -> Unit, modifier: Modifier = Modifier) {
    var titleSize by remember { mutableStateOf<IntSize?>(null) }
    ChartCard(title, modifier, onTitleSized = { titleSize = it }) {
        if (emptyText != null) ChartEmpty(emptyText) else BarChart(bars, selected, onTap, titleSize = titleSize)
    }
}

/**
 * The bars side by side, bottom aligned and centred, each with its amount above and its name below. A tap on a column (the bar and its two texts) calls
 * [onTap] with its index. The detail of the [selected] bar shows above the column, 24 to the left of it as the frame draws it (node 240:1002). The
 * detail never lies over the title of the card ([titleSize]: the title stands at the start of the card, [CHART_CARD_GAP] above the bars) or over the
 * texts of another bar: the bars side by side move down by the room that it needs ([barDetailTopRoom]); the bars one above the other get the room
 * of the detail above the tapped bar. The room comes from sizes only, never from a position on the screen, so a scroll of the page does not change it.
 */
@Composable
internal fun BarChart(bars: List<ChartBar>, selected: Int?, onTap: (Int) -> Unit, modifier: Modifier = Modifier, titleSize: IntSize? = null) {
    if (bars.isEmpty()) return
    val heights = barHeights(bars.map { it.value })
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    val density = LocalDensity.current
    var areaOrigin by remember { mutableStateOf(Offset.Zero) }
    var columns by remember { mutableStateOf(emptyMap<Int, Offset>()) }
    var columnHeights by remember { mutableStateOf(emptyMap<Int, Int>()) }
    var tipSize by remember { mutableStateOf(IntSize.Zero) }
    val amountStyle = MaterialTheme.typography.labelMedium
    val tipGap = with(density) { 17.dp.roundToPx() }
    val shift = with(density) { 24.dp.roundToPx() }
    val anchor = selected?.let { columns[it] }
    val detail = selected?.let { bars.getOrNull(it) }
    BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = CHART_BAR_AREA_HEIGHT).onGloballyPositioned { areaOrigin = it.positionInRoot() }) {
        val columnMax = (maxWidth - CHART_BAR_GAP * (bars.size - 1)) / bars.size
        val areaWidth = constraints.maxWidth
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
                onHeightChanged = { columnHeights = columnHeights + (index to it) },
            )
        }
        val showsDetail = anchor != null && detail != null && tipSize.height > 0
        if (sideBySide) {
            val tapped = selected?.let { columnHeights[it] }
            val room = if (showsDetail && titleSize != null && tapped != null && columnHeights.size == bars.size) {
                // The bars and their columns stand at the bottom of the row, which is as high as the highest column (at least the touch height).
                val rowHeight = maxOf(columnHeights.values.max(), with(density) { CHART_BAR_TOUCH_HEIGHT.roundToPx() })
                val titleBottom = -with(density) { CHART_CARD_GAP.roundToPx() }
                barDetailTopRoom(
                    tipLeft = barTooltipLeft((anchor!!.x - areaOrigin.x).roundToInt(), areaWidth, tipSize.width, shift),
                    tipWidth = tipSize.width,
                    tipHeight = tipSize.height,
                    gap = tipGap,
                    columnTop = rowHeight - tapped,
                    titleLeft = 0,
                    titleRight = titleSize.width,
                    titleTop = titleBottom - titleSize.height,
                    titleBottom = titleBottom,
                    cardPadding = with(density) { CHART_CARD_PADDING.roundToPx() },
                )
            } else {
                0
            }
            Row(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(top = with(density) { room.toDp() }),
                Arrangement.spacedBy(CHART_BAR_GAP, Alignment.CenterHorizontally),
                Alignment.Bottom,
            ) {
                bars.forEachIndexed { index, bar -> column(index, bar) }
            }
        } else {
            Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter), Arrangement.spacedBy(CHART_CARD_GAP), Alignment.CenterHorizontally) {
                bars.forEachIndexed { index, bar ->
                    // The detail stands in this room, below the bar above (or the top of the area) and above the tapped bar.
                    if (showsDetail && index == selected) Spacer(Modifier.height(with(density) { (tipSize.height + tipGap).toDp() }))
                    column(index, bar)
                }
            }
        }
        if (anchor != null && detail != null) {
            ChartTooltip(
                detail.tapText,
                Modifier.onSizeChanged { tipSize = it }.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(placeable.width, placeable.height) {
                        val x = barTooltipLeft((anchor.x - areaOrigin.x).roundToInt(), constraints.maxWidth, placeable.width, shift)
                        placeable.place(x, (anchor.y - areaOrigin.y).roundToInt() - tipGap - placeable.height)
                    }
                },
            )
        }
    }
}

@Composable
private fun BarColumn(bar: ChartBar, height: Dp, maxWidth: Dp, color: Color, onClick: () -> Unit, onPlaced: (Offset) -> Unit, onHeightChanged: (Int) -> Unit) {
    val amountStyle = MaterialTheme.typography.labelMedium
    Box(
        Modifier
            .widthIn(min = CHART_BAR_WIDTH, max = maxWidth)
            .heightIn(min = CHART_BAR_TOUCH_HEIGHT)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .testTag(CHART_TAP_COLUMN_TAG),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.onGloballyPositioned { onPlaced(it.positionInRoot()) }.onSizeChanged { onHeightChanged(it.height) },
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

/**
 * The ring of [parts] with [centerLabel] and [centerValue] in its hole. A tap calls [onTap] with the part that it hits, or null. The month ring is
 * [ringSize] across, takes its colours from [colorOf], and draws [center] in its hole in place of the two texts (nothing, when it is null and the
 * texts are empty).
 */
@Composable
internal fun RingChart(
    parts: List<ChartPart>,
    centerLabel: String,
    centerValue: String,
    onTap: (Int?) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    ringSize: Dp = CHART_RING_SIZE,
    colorOf: ((Int, Boolean) -> Color)? = null,
    center: (@Composable BoxScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    val sweeps = ringSweeps(parts.map { it.weight })
    val colors = parts.mapIndexed { index, part -> colorOf?.invoke(index, part.isOther) ?: chartPartColor(index, part.isOther, scheme, extra) }
    val latestTap by rememberUpdatedState(onTap)
    // The ring is 140 across at the normal font size (frame node 240:181) and grows with a larger system font, so that the hole keeps the text of its middle whole.
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val thickness = CHART_RING_THICKNESS * scale
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .size(ringSize * scale)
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
            if (center != null) {
                center()
            } else if (centerLabel.isNotEmpty() || centerValue.isNotEmpty()) {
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

// --- the month charts (frames `stage-4 月份圖表 ...`, nodes 251:2 to 252:134) ---

/** One month of the bars: the label under the bars and the two amounts; the texts are what a tap on a bar shows. */
internal data class ChartMonthBar(val label: String, val income: Long, val expense: Long, val incomeTapText: String, val expenseTapText: String)

/** One point of the line: the label under it, its value, and the text that a tap on it shows. */
internal data class ChartLinePoint(val label: String, val value: Long, val tapText: String)

/** Which of the two bars of a month a tap or a detail belongs to. */
internal enum class ChartBarSide { Income, Expense }

/** The distance between two labels under the plot at the normal font: every second month; with a large system font, [MONTH_AXIS_LARGE_FONT_STEP]. */
internal const val MONTH_AXIS_LABEL_STEP = 2
internal const val MONTH_AXIS_LARGE_FONT_STEP = 4

/** The font scale above which a label is wider than two slots of the plot on the narrow phone (52 dp against 48 dp at 2.0), so the labels stand 4 months apart. */
internal const val MONTH_AXIS_LARGE_FONT_SCALE = 1.3f

/**
 * The months that have a label under the bars and under the line: the last month, and every [step]th month before it (frame nodes 251:428 to
 * 251:433: 25/12, 26/02, ... 26/10 of the months 25/11 to 26/10, with the step 2).
 */
internal fun monthAxisLabelIndexes(count: Int, step: Int = MONTH_AXIS_LABEL_STEP): List<Int> = (0 until count).filter { (count - 1 - it) % step == 0 }

/**
 * The height of each point of the line as a share from 0 (the lowest value) to 1 (the highest), in proportion to its value. Equal values stand
 * in the middle. The calculation is in `Double`, so values up to the limits of a 64-bit integer do not overflow.
 */
internal fun linePointFractions(values: List<Long>): List<Float> {
    if (values.isEmpty()) return emptyList()
    val low = values.min()
    val high = values.max()
    if (low == high) return values.map { 0.5f }
    val span = high.toDouble() - low.toDouble()
    return values.map { ((it.toDouble() - low.toDouble()) / span).toFloat() }
}

/**
 * The colour of the block [index] of the month ring: the theme colours in turn, in the order of the frames (the expense ring starts with the
 * accent, the income ring with the success colour; node 251:2, 251:159); the fifth is the accent at half strength; the merged block 其他 is muted.
 */
internal fun monthRingColor(type: ChartType, index: Int, isOther: Boolean, scheme: ColorScheme, extra: TealFinanceExtraColors): Color {
    if (isOther) return scheme.onSurfaceVariant
    val half = scheme.primary.copy(alpha = 0.5f)
    val order = if (type == ChartType.INCOME) listOf(extra.success, scheme.primary, extra.warning, scheme.error, half)
    else listOf(scheme.primary, extra.warning, scheme.error, extra.success, half)
    return order[index % order.size]
}

/**
 * The card of the month ring: the title with the type switch [typeToggle] at its end, the ring (176 across) with the detail of the [selected]
 * block in its hole, and the legend; [emptyText] replaces the ring and the legend. A tap on a block of the ring or on a row of the legend calls
 * [onSelect] with its index; a tap in the hole calls it with null.
 */
@Composable
internal fun MonthRingCard(
    title: String,
    typeToggle: @Composable () -> Unit,
    parts: List<ChartPart>,
    emptyText: String?,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    colorOf: (Int, Boolean) -> Color,
    ringDescription: String,
    modifier: Modifier = Modifier,
) {
    ChartCard(title, modifier, titleStyle = tealFinanceChartTitleStyle(MaterialTheme.typography), titleLine = 19.dp, action = typeToggle) {
        if (emptyText != null) {
            ChartEmpty(emptyText, minHeight = 62.dp)
        } else {
            val detail = selected?.let { parts.getOrNull(it) }
            RingChart(
                parts, "", "", onSelect, ringDescription,
                ringSize = TEAL_FINANCE_MONTH_RING_SIZE,
                colorOf = colorOf,
                center = detail?.let { part -> { MonthRingDetail(part) } },
            )
            MonthRingLegend(parts, selected, onSelect, colorOf)
        }
    }
}

/** The block that a tap selected, in the hole of the ring: its name, its amount, and its share, 2 apart (node 251:358). */
@Composable
private fun BoxScope.MonthRingDetail(part: ChartPart) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val small = tealFinanceChartSmallTextStyle(MaterialTheme.typography)
    val value = tealFinanceChartRingValueStyle(MaterialTheme.typography)
    Column(Modifier.align(Alignment.Center).width(100.dp * scale), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
        Text(
            part.name, Modifier.textLine(16.dp), style = small, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            part.amountText, Modifier.textLine(19.dp), style = value, color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center, maxLines = 1, autoSize = tealFinanceBudgetSummaryAutoSize(value),
        )
        Text(
            part.shareText, Modifier.textLine(16.dp), style = small, color = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
            textAlign = TextAlign.Center, maxLines = 1,
        )
    }
}

/** The font scale from which a row of the legend of the month ring puts the share under the amount. */
internal const val MONTH_LEGEND_STACK_FONT_SCALE = 1.5f

/**
 * The legend of the month ring (node 251:362): one row for each block with its colour, name, amount, and share; the row of the [selected] block
 * is filled with the border colour. A tap on a row selects its block.
 */
@Composable
private fun MonthRingLegend(parts: List<ChartPart>, selected: Int?, onSelect: (Int?) -> Unit, colorOf: (Int, Boolean) -> Color) {
    val scheme = MaterialTheme.colorScheme
    val stacked = LocalDensity.current.fontScale >= MONTH_LEGEND_STACK_FONT_SCALE
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(TEAL_FINANCE_LEGEND_ROW_GAP)) {
        parts.forEachIndexed { index, part ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraSmall)
                    .then(if (selected == index) Modifier.background(scheme.outlineVariant) else Modifier)
                    .plainButton { onSelect(index) }
                    .padding(horizontal = TEAL_FINANCE_LEGEND_ROW_PADDING_HORIZONTAL, vertical = TEAL_FINANCE_LEGEND_ROW_PADDING_VERTICAL),
                Arrangement.spacedBy(8.dp),
                Alignment.CenterVertically,
            ) {
                Box(Modifier.size(TEAL_FINANCE_LEGEND_DOT).background(colorOf(index, part.isOther), TealFinancePillShape))
                val style = tealFinanceChartLegendTextStyle(MaterialTheme.typography)
                Text(part.name, Modifier.weight(1f).textLine(17.dp), style = style, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val amount: @Composable () -> Unit = {
                    Text(
                        part.amountText, Modifier.widthIn(min = TEAL_FINANCE_LEGEND_AMOUNT_WIDTH).textLine(17.dp), style = style,
                        color = scheme.onSurface, textAlign = TextAlign.End, maxLines = 1, softWrap = false,
                    )
                }
                val share: @Composable () -> Unit = {
                    Text(
                        part.shareText, Modifier.widthIn(min = TEAL_FINANCE_LEGEND_SHARE_WIDTH).textLine(17.dp), style = style,
                        color = tealFinanceSecondaryTextColor(scheme), textAlign = TextAlign.End, maxLines = 1, softWrap = false,
                    )
                }
                // With a large system font the amount and the share do not stand side by side on the narrow phone: the share goes under the amount, and only
                // the name ends with an ellipsis.
                if (stacked) {
                    Column(horizontalAlignment = Alignment.End) {
                        amount()
                        share()
                    }
                } else {
                    amount()
                    share()
                }
            }
        }
    }
}

/**
 * The card of the bars of 12 months: the title, the legend of the two colours ([legend]: the word and the kind), and the plot with two bars for
 * each month and the label of every second month; [emptyText] replaces the legend and the plot. A tap on a bar calls [onSelect]; the detail of
 * the [selected] bar shows above the plot.
 */
@Composable
internal fun MonthBarsCard(
    title: String,
    legend: List<Pair<String, ChartBarKind>>,
    bars: List<ChartMonthBar>,
    emptyText: String?,
    selected: Pair<Int, ChartBarSide>?,
    onSelect: (Int, ChartBarSide) -> Unit,
    modifier: Modifier = Modifier,
) {
    ChartCard(title, modifier, titleStyle = tealFinanceChartTitleStyle(MaterialTheme.typography), titleLine = 19.dp) {
        if (emptyText != null) {
            ChartEmpty(emptyText, minHeight = 61.dp)
        } else {
            val scheme = MaterialTheme.colorScheme
            val extra = MaterialTheme.extraColors
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                legend.forEach { (word, kind) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(TEAL_FINANCE_LEGEND_DOT).background(chartBarColor(kind, scheme, extra), TealFinanceChartSwatchShape))
                        Text(
                            word, Modifier.textLine(16.dp), style = tealFinanceChartSmallTextStyle(MaterialTheme.typography),
                            color = tealFinanceSecondaryTextColor(scheme), maxLines = 1, softWrap = false,
                        )
                    }
                }
            }
            MonthBars(bars, selected, onSelect)
        }
    }
}

@Composable
private fun MonthBars(bars: List<ChartMonthBar>, selected: Pair<Int, ChartBarSide>?, onSelect: (Int, ChartBarSide) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extraColors
    // One scale for all 24 bars: the largest is 110 high (up to the upper gridline).
    val heights = barHeights(bars.flatMap { listOf(it.income, it.expense) })
    fun heightOf(index: Int, side: ChartBarSide): Dp = heights[index * 2 + if (side == ChartBarSide.Income) 0 else 1]
    MonthPlot(
        labels = bars.map { it.label },
        tip = { slot ->
            selected?.let { (index, side) ->
                // A selection that has no bar in the list draws no detail (as `BarChart` does).
                val bar = bars.getOrNull(index) ?: return@let null
                val offset = (TEAL_FINANCE_MONTH_BAR_WIDTH + TEAL_FINANCE_MONTH_BAR_GAP) / 2
                PlotTip(
                    if (side == ChartBarSide.Income) bar.incomeTapText else bar.expenseTapText,
                    slot * index + slot / 2 + if (side == ChartBarSide.Income) -offset else offset,
                    TEAL_FINANCE_PLOT_BASELINE - heightOf(index, side),
                )
            }
        },
    ) {
        Row(Modifier.fillMaxWidth().height(TEAL_FINANCE_PLOT_BASELINE)) {
            bars.forEachIndexed { index, bar ->
                Row(Modifier.weight(1f).fillMaxHeight()) {
                    ChartBarSide.entries.forEach { side ->
                        val income = side == ChartBarSide.Income
                        val kind = if (income) ChartBarKind.Income else ChartBarKind.Expense
                        val isSelected = selected == index to side
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .plainButton { onSelect(index, side) }
                                .semantics { contentDescription = if (income) bar.incomeTapText else bar.expenseTapText }
                                .testTag(CHART_TAP_COLUMN_TAG),
                            contentAlignment = if (income) Alignment.BottomEnd else Alignment.BottomStart,
                        ) {
                            Box(
                                Modifier
                                    .padding(start = if (income) 0.dp else TEAL_FINANCE_MONTH_BAR_GAP / 2, end = if (income) TEAL_FINANCE_MONTH_BAR_GAP / 2 else 0.dp)
                                    .width(TEAL_FINANCE_MONTH_BAR_WIDTH)
                                    .height(heightOf(index, side))
                                    .then(
                                        if (isSelected) Modifier.border(TEAL_FINANCE_MONTH_BAR_SELECTED_BORDER, scheme.onSurface, TealFinanceChartBarShape) else Modifier,
                                    )
                                    .background(chartBarColor(kind, scheme, extra), TealFinanceChartBarShape),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The card of the line of 12 points: the title and the plot with the line, a dot on each point, and the label of every second month; [emptyText]
 * replaces the plot. The last point and the [selected] point are drawn larger. A tap on a point calls [onSelect].
 */
@Composable
internal fun MonthLineCard(
    title: String,
    points: List<ChartLinePoint>,
    emptyText: String?,
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    ChartCard(title, modifier, titleStyle = tealFinanceChartTitleStyle(MaterialTheme.typography), titleLine = 19.dp) {
        if (emptyText != null) ChartEmpty(emptyText, minHeight = 61.dp) else MonthLine(points, selected, onSelect)
    }
}

@Composable
private fun MonthLine(points: List<ChartLinePoint>, selected: Int?, onSelect: (Int) -> Unit) {
    val fractions = linePointFractions(points.map { it.value })
    val lineColor = MaterialTheme.colorScheme.primary
    fun yOf(index: Int): Dp = TEAL_FINANCE_LINE_BOTTOM - (TEAL_FINANCE_LINE_BOTTOM - TEAL_FINANCE_LINE_TOP) * fractions[index]
    MonthPlot(
        labels = points.map { it.label },
        tip = { slot ->
            selected?.takeIf { it in points.indices }?.let { PlotTip(points[it].tapText, slot * it + slot / 2, yOf(it) - TEAL_FINANCE_LINE_DOT_SELECTED / 2) }
        },
    ) { slot ->
        Canvas(Modifier.fillMaxSize()) {
            val centers = fractions.indices.map { Offset(slot.toPx() * (it + 0.5f), yOf(it).toPx()) }
            val path = androidx.compose.ui.graphics.Path()
            centers.forEachIndexed { index, center -> if (index == 0) path.moveTo(center.x, center.y) else path.lineTo(center.x, center.y) }
            drawPath(
                path, lineColor,
                style = Stroke(width = TEAL_FINANCE_LINE_STROKE.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round),
            )
            centers.forEachIndexed { index, center ->
                val big = index == centers.lastIndex || index == selected
                drawCircle(lineColor, (if (big) TEAL_FINANCE_LINE_DOT_SELECTED else TEAL_FINANCE_LINE_DOT).toPx() / 2f, center)
            }
        }
        Row(Modifier.fillMaxWidth().height(TEAL_FINANCE_PLOT_BASELINE)) {
            points.forEachIndexed { index, point ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .plainButton { onSelect(index) }
                        .semantics { contentDescription = point.tapText }
                        .testTag(CHART_TAP_COLUMN_TAG),
                )
            }
        }
    }
}

/** The detail of a bar or a point: its [text], the x of its middle, and the y of its top, in dp from the top left of the plot. */
private class PlotTip(val text: String, val anchorX: Dp, val anchorY: Dp)

/**
 * The plot of the bars and of the line (node 251:402): the two gridlines and the baseline, what [content] draws over them (it gets the width of
 * the slot of a month), the detail [tip] of the selected bar or point, and under the baseline the labels of every second month.
 */
@Composable
private fun MonthPlot(labels: List<String>, tip: (Dp) -> PlotTip?, content: @Composable BoxScope.(Dp) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    val labelled = monthAxisLabelIndexes(labels.size, if (fontScale > MONTH_AXIS_LARGE_FONT_SCALE) MONTH_AXIS_LARGE_FONT_STEP else MONTH_AXIS_LABEL_STEP)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val slot = maxWidth / labels.size.coerceAtLeast(1)
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(TEAL_FINANCE_PLOT_BASELINE + 1.dp)) {
                listOf(TEAL_FINANCE_PLOT_GRID_TOP, TEAL_FINANCE_PLOT_GRID_MIDDLE, TEAL_FINANCE_PLOT_BASELINE).forEach { y ->
                    Box(Modifier.offset(y = y).fillMaxWidth().height(1.dp).background(scheme.outlineVariant))
                }
                content(slot)
                tip(slot)?.let { PlotTipView(it) }
            }
            Row(Modifier.fillMaxWidth().padding(top = TEAL_FINANCE_PLOT_LABEL_GAP)) {
                labels.forEachIndexed { index, label ->
                    Box(Modifier.weight(1f).heightIn(min = TEAL_FINANCE_PLOT_LABEL_LINE), contentAlignment = Alignment.Center) {
                        if (index in labelled) {
                            Text(
                                label, Modifier.wrapContentWidth(unbounded = true).textLine(TEAL_FINANCE_PLOT_LABEL_LINE),
                                style = tealFinanceChartAxisTextStyle(MaterialTheme.typography), color = tealFinanceSecondaryTextColor(scheme),
                                maxLines = 1, softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The detail box at the top of the plot with the arrow under it and the leader line down to the bar or the point (nodes 251:434, 251:436,
 * 252:2). The arrow stands at [PlotTip.anchorX]; the box stays inside the plot and ends 8 after the arrow where it can ([barTooltipLeft]).
 */
@Composable
private fun PlotTipView(tip: PlotTip) {
    val color = MaterialTheme.colorScheme.inverseSurface
    val leader = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme)
    Layout(
        content = {
            ChartTooltip(tip.text, compact = true)
            Canvas(Modifier.size(TEAL_FINANCE_TIP_ARROW_WIDTH, TEAL_FINANCE_TIP_ARROW_HEIGHT)) {
                val arrow = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width / 2f, size.height)
                    close()
                }
                drawPath(arrow, color)
            }
            Box(Modifier.width(TEAL_FINANCE_TIP_LEADER_WIDTH).fillMaxHeight().background(leader))
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val box = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val arrow = measurables[1].measure(Constraints())
        val anchorX = tip.anchorX.roundToPx()
        val lineTop = box.height + arrow.height
        val lineHeight = (tip.anchorY.roundToPx() - lineTop).coerceAtLeast(0)
        val line = measurables[2].measure(Constraints.fixed(TEAL_FINANCE_TIP_LEADER_WIDTH.roundToPx().coerceAtLeast(1), lineHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val left = barTooltipLeft(anchorX, constraints.maxWidth, box.width, box.width - TEAL_FINANCE_TIP_ARROW_INSET.roundToPx())
            box.place(left, 0)
            arrow.place(anchorX - arrow.width / 2, box.height)
            line.place(anchorX - line.width / 2, lineTop)
        }
    }
}

/** One Loading card of the month page (node 252:48): the title, [loadingText], and three skeleton bars, all 10 apart; [action] stands at the end of the title row. */
@Composable
internal fun ChartSkeletonCard(title: String, loadingText: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    ChartCard(
        title, modifier, titleStyle = tealFinanceChartTitleStyle(MaterialTheme.typography), titleLine = 19.dp, action = action,
        gap = TEAL_FINANCE_SKELETON_GAP,
    ) {
        Text(loadingText, Modifier.textLine(17.dp), style = tealFinanceChartLegendTextStyle(MaterialTheme.typography), color = tealFinanceSecondaryTextColor(scheme))
        TEAL_FINANCE_SKELETON_WIDTH_SHARES.forEach { share ->
            Box(Modifier.fillMaxWidth(share).height(TEAL_FINANCE_SKELETON_BAR_HEIGHT).background(scheme.outlineVariant, TealFinancePillShape))
        }
    }
}

/** The tap area of a month chart part: it takes a tap as a button, and shows no ripple (the selected part is drawn by the chart). */
@Composable
private fun Modifier.plainButton(onClick: () -> Unit): Modifier =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)

/**
 * A text that is as high as the layer box of its frame ([box]) at the normal font size, and as high as the line height of its style at a larger
 * system font (the line height is [box] as sp): the text is centred in it. A line with CJK glyphs is higher than the layer box of the frame, so
 * the layout does not take the height of the text.
 */
@Composable
private fun Modifier.textLine(box: Dp): Modifier {
    val scaled = with(LocalDensity.current) { box.value.sp.toDp() }
    return exactLineBox(maxOf(box, scaled))
}
