package com.accountingapp.app.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The totals and the charts of the page 週期紀錄 (frames 240:2 to 240:3335 of the stage-4 design) and of the month charts.

/** The figure of a total (frame nodes 240:145, 240:148, 240:152, 240:155): 20 Bold. */
fun tealFinanceStatValueTextStyle(typography: Typography): TextStyle =
    typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp)

// The month charts (frames `stage-4 月份圖表 ...`, nodes 251:2 to 252:134). Sizes and text styles are those of the layers of node 251:298
// and 252:4 (get_metadata, get_design_context).

/** The style with the line height of the layer box of the frame (a text of the month charts is as high as its layer), the lines centred in it. */
private fun TextStyle.lined(line: Int): TextStyle = copy(lineHeight = line.sp, lineHeightStyle = TEAL_FINANCE_FULL_LINE_HEIGHT_STYLE)

/** The title of a chart card and of a Loading card of the month page: 16 Bold in 19 (nodes 251:344, 251:394). */
fun tealFinanceChartTitleStyle(typography: Typography): TextStyle = typography.bodyLarge.copy(fontWeight = FontWeight.Bold).lined(19)

/** The text of a type switch option, of the legend of the bars, and of the middle of the ring: 13 in 16 (nodes 251:347, 251:398, 251:359). */
fun tealFinanceChartSmallTextStyle(typography: Typography): TextStyle = typography.bodySmall.copy(fontSize = 13.sp).lined(16)

/** The month under the bars and the line: 10 Regular in 12 (node 251:428). */
fun tealFinanceChartAxisTextStyle(typography: Typography): TextStyle = typography.bodySmall.copy(fontSize = 10.sp).lined(12)

/** The detail of a bar or a point: 12 Medium in 14, in the inverse text colour (node 251:435). */
fun tealFinanceChartTipTextStyle(typography: Typography): TextStyle = typography.labelMedium.lined(14)

/** The amount in the middle of the ring: 16 Bold in 19 (node 251:360). */
fun tealFinanceChartRingValueStyle(typography: Typography): TextStyle = typography.bodyLarge.copy(fontWeight = FontWeight.Bold).lined(19)

/** A row of the legend of the ring and the word of a Loading card: 14 Regular in 17 (nodes 251:365, 252:56). */
fun tealFinanceChartLegendTextStyle(typography: Typography): TextStyle = typography.bodyMedium.lined(17)

/** The text of an option of the view switch: 14 Medium in 17, Bold when selected (nodes 251:339, 251:341). */
fun tealFinanceViewToggleTextStyle(typography: Typography, selected: Boolean): TextStyle =
    typography.labelLarge.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium).lined(17)

/** The text of an option of the type switch 支出 / 收入: 13 in 16, Bold when selected, else Medium (nodes 251:347, 251:349). */
fun tealFinanceTypeToggleTextStyle(typography: Typography, selected: Boolean): TextStyle =
    tealFinanceChartSmallTextStyle(typography).copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)

/** The view switch: two options of 60 x 40 in a pill of 122 x 42 with the 1 dp border (node 251:337). */
val TEAL_FINANCE_VIEW_TOGGLE_OPTION_WIDTH: Dp = 60.dp
val TEAL_FINANCE_VIEW_TOGGLE_OPTION_HEIGHT: Dp = 40.dp

/** The type switch of the ring: two options of 58 x 32 in a pill of 118 x 34 (node 251:345). */
val TEAL_FINANCE_TYPE_TOGGLE_OPTION_WIDTH: Dp = 58.dp
val TEAL_FINANCE_TYPE_TOGGLE_OPTION_HEIGHT: Dp = 32.dp

/** The 1 dp border of both switches. */
val TEAL_FINANCE_TOGGLE_BORDER: Dp = 1.dp

/** The ring of the month page: 176 across, a band of 28 (node 251:351). */
val TEAL_FINANCE_MONTH_RING_SIZE: Dp = 176.dp

/** A row of the legend of the ring: padding 8 x 6, 10 apart from the dot to the name, rows 2 apart (nodes 251:362, 251:363). */
val TEAL_FINANCE_LEGEND_ROW_PADDING_HORIZONTAL: Dp = 8.dp
val TEAL_FINANCE_LEGEND_ROW_PADDING_VERTICAL: Dp = 6.dp
val TEAL_FINANCE_LEGEND_ROW_GAP: Dp = 2.dp
val TEAL_FINANCE_LEGEND_DOT: Dp = 10.dp
val TEAL_FINANCE_LEGEND_AMOUNT_WIDTH: Dp = 76.dp
val TEAL_FINANCE_LEGEND_SHARE_WIDTH: Dp = 52.dp

/** The plot of the bars and of the line: the gridlines at 28 and 83, the baseline at 138, the labels under it (node 251:402). */
val TEAL_FINANCE_PLOT_BASELINE: Dp = 138.dp
val TEAL_FINANCE_PLOT_GRID_TOP: Dp = 28.dp
val TEAL_FINANCE_PLOT_GRID_MIDDLE: Dp = 83.dp
val TEAL_FINANCE_PLOT_LABEL_GAP: Dp = 6.dp
val TEAL_FINANCE_PLOT_LABEL_LINE: Dp = 15.dp

/** A bar of the month chart: 9 wide, the two bars of a month 2 apart (node 251:406). */
val TEAL_FINANCE_MONTH_BAR_WIDTH: Dp = 9.dp
val TEAL_FINANCE_MONTH_BAR_GAP: Dp = 2.dp
val TEAL_FINANCE_MONTH_BAR_SELECTED_BORDER: Dp = 1.5.dp

/** The line: the highest point is 53 and the lowest 126 below the top of the plot; a point is 6 across, the last and the selected 10 (nodes 251:443 to 251:455). */
val TEAL_FINANCE_LINE_TOP: Dp = 53.dp
val TEAL_FINANCE_LINE_BOTTOM: Dp = 126.dp
val TEAL_FINANCE_LINE_DOT: Dp = 6.dp
val TEAL_FINANCE_LINE_DOT_SELECTED: Dp = 10.dp
val TEAL_FINANCE_LINE_STROKE: Dp = 2.dp

/** The detail box of a bar or a point: an arrow of 10 x 6 under it and a leader line of 1 down to the bar (nodes 251:434, 251:436, 252:2). */
val TEAL_FINANCE_TIP_ARROW_WIDTH: Dp = 10.dp
val TEAL_FINANCE_TIP_ARROW_HEIGHT: Dp = 6.dp
val TEAL_FINANCE_TIP_LEADER_WIDTH: Dp = 1.dp
val TEAL_FINANCE_TIP_ARROW_INSET: Dp = 8.dp

/** The Loading card of the month page (node 252:48): the text and the three skeleton bars 14 high, 10 apart; the bars are 324, 240 and 280 of 324 wide. */
val TEAL_FINANCE_SKELETON_GAP: Dp = 10.dp
val TEAL_FINANCE_SKELETON_BAR_HEIGHT: Dp = 14.dp
val TEAL_FINANCE_SKELETON_WIDTH_SHARES: List<Float> = listOf(324f / 324f, 240f / 324f, 280f / 324f)

/** The top corners of a bar are 2 (node 251:406), the swatch of the legend of the bars 2 on every corner (node 251:397). */
val TealFinanceChartBarShape = RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)
val TealFinanceChartSwatchShape = RoundedCornerShape(2.dp)
