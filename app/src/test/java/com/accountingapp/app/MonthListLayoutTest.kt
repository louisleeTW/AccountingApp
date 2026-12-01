package com.accountingapp.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.domain.YearMonth
import com.accountingapp.presentation.ChartType
import com.accountingapp.presentation.MonthlyChartTexts
import com.accountingapp.presentation.MonthlyView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 月份清單 page as a phone draws it (frames 102:2, 102:186 of `MonthlyScreen`): the month switcher, the tables 支出 and 收入, and the record cards.
 */
class MonthListLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val month = "%d/%02d".format(today.year, today.month)
    private val tight = setOf("月份清單", month, "上個月", "下個月") + BOTTOM_BAR

    private fun openMonth() {
        open()
        tab("月份")
        waitFor("月份清單")
        settle()
    }

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedTypical(it, today) }
        openMonth()

        // The title of a transfer (the two accounts) and the line of the store and the note wrap by whole lines when they do not fit
        // (`MonthTextRole.CardTitle`, `MonthTextRole.Summary`).
        val page = check("typical", Allowed(wraps = setOf("薪資帳戶 → 美元帳戶", "薪資帳戶 → 現金", "商店 *")), tight)

        assertOneRow("month switcher", page.control("上個月").rect, page.text(month).laidOut, page.control("下個月").rect)
        if (!largestFont) {
            // A row of a table: the amount is on the row of its category, to the right of it.
            val food = page.textsOf("餐飲").first()
            val amount = page.texts.first { it.ink.top < food.ink.bottom && it.ink.bottom > food.ink.top && it.ink.left > food.ink.left }
            assertOneRow("table row", food.ink, amount.ink)
        }
        if (designFont) {
            // Frames 102:186 and 102:2: the card of a transfer between two currencies is 111 high.
            assertEquals(111f, page.controls.first { it.label.startsWith("薪資帳戶 → 美元帳戶") }.rect.height)
        }
    }

    @Test
    fun theArrowsOfTheMonthSwitcherTakeTapsInAnAreaOf48By48() {
        seed { seedTypical(it, today) }
        openMonth()

        val page = audit()

        // The arrows are drawn 24 x 40 (the size of the frame); the area that takes the tap must still be 48 x 48.
        for (label in listOf("上個月", "下個月")) {
            val arrow = page.control(label)
            assertTrue(arrow.touch.width >= 48f && arrow.touch.height >= 48f, "$label takes taps in ${arrow.touch.width} x ${arrow.touch.height}")
        }
    }

    @Test
    fun withTheLongestNamesAndAmountsEveryNameAndAmountShowsWholeOrEndsWithAnEllipsis() {
        seed { seedLongest(it, today) }
        openMonth()

        // The title and the summary lines of a record card wrap by whole lines (`MonthTextRole.CardTitle`, `MonthTextRole.Summary`).
        // The name of a category in a table takes one line and ends with an ellipsis; an amount always shows whole.
        val page = check(
            "longest",
            Allowed(
                wraps = setOf("${Longest.ACCOUNT_A} → *", Longest.EXPENSE, Longest.EXPENSE_2, Longest.INCOME, "商店 *", Longest.ACCOUNT_A, Longest.ACCOUNT_B, Longest.ACCOUNT_USD),
                ellipsis = setOf(Longest.EXPENSE, Longest.EXPENSE_2, Longest.INCOME),
            ),
            tight,
        )

        val name = page.texts.first { it.text == Longest.EXPENSE && it.ellipsis }
        assertEquals(1, name.lines, "the longest category name of a table takes one line")
        val amount = page.texts.first { it.ink.top < name.ink.bottom && it.ink.bottom > name.ink.top && it.ink.left >= name.ink.right }
        assertTrue(!amount.cut, "the amount [${amount.text}] of the row shows whole")
    }

    @Test
    fun aMonthWithoutARecordShowsItsTextWhole() {
        open()
        tab("月份")
        waitFor("月份清單")
        settle()

        check("empty", tight = tight)
    }

    // ---- the chart view (frames `stage-4 月份圖表 ...`, nodes 251:2 to 252:134): the ring, the bars and the line with their details ----

    /** The tight blocks of the chart view: the fixed texts of the filter and of the type switch; a title may wrap, a name ends with an ellipsis. */
    private val chartTight = tight + setOf("清單", "圖表", "支出", "收入")

    /** The names of the longest seed that end with an ellipsis in the legend and in the hole of the ring. */
    private val longestNames = Allowed(ellipsis = setOf(Longest.EXPENSE, Longest.EXPENSE_2, Longest.INCOME))

    private fun openCharts() {
        openMonth()
        tap("圖表")
        waitFor(MonthlyChartTexts.RING_TITLE)
        settle()
    }

    /** The label of the first control that starts with [start] and holds [word], found by scrolling the page down from where it is. */
    private fun chartControl(start: String, word: String): String {
        for (page in 0..MAX_PAGES) {
            audit().controls.firstOrNull { it.label.startsWith(start) && it.label.contains(word) }?.let { return it.label }
            if (!scrollDown()) break
        }
        error("No control that starts with [$start] and holds [$word]. Controls: ${audit().controls.map { it.label }}")
    }

    private fun monthText(month: YearMonth) = "%d/%02d".format(month.year, month.month)

    /** The month of the first bar and the first point (11 months before the month in view). */
    private fun firstMonth(): YearMonth = (1..11).fold(today.yearMonth) { month, _ -> month.previous() }

    /** The detail that [label] shows is a text on the screen: whole, and inside the window. */
    private fun assertDetailShowsWhole(label: String) {
        val detail = audit().texts.firstOrNull { it.text == label } ?: error("No detail [$label] on the screen. Texts: ${audit().texts.map { it.text }}")
        assertTrue(!detail.cut, "the detail [$label] shows whole: $detail")
        assertTrue(detail.shown.left >= 0f && detail.shown.right <= phone.widthDp, "the detail [$label] is inside the window: ${detail.shown}")
    }

    /**
     * The checks of [check] for a page that shows the detail [detail] of a bar or a point. The detail floats over the plot (frames 251:434, 252:2),
     * above the columns that take the taps of the bars and the points, so the audit finds the detail text on a column: that overlap is the design of
     * the frame and is the only finding that this check leaves out. Every other finding fails, also a cut of the detail.
     */
    private fun checkDetail(case: String, allowed: Allowed, detail: String) {
        assertDetailShowsWhole(detail)
        val audits = mutableListOf(audit())
        var steps = 0
        while (steps++ < MAX_PAGES && scrollDown()) audits += audit()
        val found = audits.flatMap { if (largestFont) it.findingsOf(chartTight, allowed) else it.findings(allowed) }
            .filterNot { it.kind == Finding.Kind.OVERLAP && it.subject == detail && it.detail.startsWith("on control [") }
            .distinctBy { it.kind to it.subject }
        assertEquals(emptyList(), found, "$case on $phone: layout defects\n${found.joinToString("\n")}\n")
    }

    @Test
    fun theChartViewWithTheDataOfTheDesignHasNoDefectAndEveryShareShowsWhole() {
        seed { seedTypical(it, today) }
        openCharts()

        val page = check("charts", tight = chartTight)

        assertTrue(page.texts.none { it.cut && it.text.endsWith("%") }, "a share shows whole")
    }

    @Test
    fun theChartViewWithTheLongestNamesAndAmountsShowsEveryAmountAndShareWhole() {
        seed { seedLongest(it, today) }
        openCharts()

        val page = check("charts-longest", longestNames, chartTight)

        assertTrue(page.texts.none { it.cut && !it.ellipsis }, "no text is cut without an ellipsis")
        assertTrue(page.texts.none { it.text.endsWith("%") && it.cut }, "a share shows whole")
    }

    @Test
    fun theChartViewWithoutDataShowsTheThreeEmptyTextsWhole() {
        openCharts()

        check("charts-empty", tight = chartTight)
    }

    @Test
    fun theIncomeRingWithTheLongestNamesShowsWhole() {
        seed { seedLongest(it, today) }
        openCharts()
        compose.onAllNodes(hasClickAction() and hasText("收入"))[0].performClick()
        settle()

        check("charts-longest-income", longestNames, chartTight)
    }

    @Test
    fun theDetailOfARingBlockInTheHoleShowsWholeWithTheDataOfTheDesign() {
        seed { seedTypical(it, today) }
        openCharts()
        tap("餐飲")
        settle()

        check("charts-ring-detail", tight = chartTight)
    }

    @Test
    fun theDetailOfARingBlockInTheHoleShowsWholeWithTheLongestNamesAndAmounts() {
        seed { seedLongest(it, today) }
        openCharts()
        tap(Longest.EXPENSE)
        settle()

        check("charts-ring-detail-longest", longestNames, chartTight)
    }

    @Test
    fun theDetailOfTheLastBarShowsWholeWithTheDataOfTheDesign() {
        seed { seedTypical(it, today) }
        openCharts()
        val bar = chartControl("${monthText(today.yearMonth)} 支出 NT$", "")
        tap(bar)
        settle()

        checkDetail("charts-bar-detail", Allowed(), bar)
    }

    @Test
    fun theDetailOfTheLastBarShowsWholeWithTheLongestAmounts() {
        seed { seedLongest(it, today) }
        openCharts()
        val bar = chartControl("${monthText(today.yearMonth)} 支出 NT$", "")
        tap(bar)
        settle()

        checkDetail("charts-bar-detail-longest", longestNames, bar)
    }

    @Test
    fun theDetailOfTheFirstBarShowsWholeInsideTheWindow() {
        seed { seedLongest(it, today) }
        openCharts()
        val bar = chartControl("${monthText(firstMonth())} 收入 NT$", "")
        tap(bar)
        settle()

        checkDetail("charts-first-bar-detail", longestNames, bar)
    }

    @Test
    fun theDetailOfTheLastPointOfTheLineShowsWholeWithTheLongestAmounts() {
        seed { seedLongest(it, today) }
        openCharts()
        val point = chartControl("${monthText(today.yearMonth)} ${MonthlyChartTexts.NET_ASSETS}", "")
        tap(point)
        settle()

        checkDetail("charts-point-detail-longest", longestNames, point)
    }

    @Test
    fun theDetailOfTheFirstPointOfTheLineShowsWholeWithTheDataOfTheDesign() {
        seed { seedTypical(it, today) }
        openCharts()
        val point = chartControl("${monthText(firstMonth())} ${MonthlyChartTexts.NET_ASSETS}", "")
        tap(point)
        settle()

        checkDetail("charts-first-point-detail", Allowed(), point)
    }

    @Test
    fun theLoadingCardsOfTheChartViewShowTheirTextsWhole() {
        val items = listOf(
            MonthPageItem.Filter(monthText(today.yearMonth), MonthlyView.CHARTS),
            MonthPageItem.Skeleton(
                "skeleton-charts",
                listOf(
                    SkeletonCard(MonthlyChartTexts.RING_TITLE, ChartType.EXPENSE),
                    SkeletonCard(MonthlyChartTexts.BARS_TITLE),
                    SkeletonCard(MonthlyChartTexts.LINE_TITLE),
                ),
            ),
        )
        compose.setContent {
            AccountingAppTheme {
                Column { MonthPageContent(items, onPrevious = {}, onNext = {}, onSelectView = {}, onSelectType = {}, onTapRow = {}) }
            }
        }
        compose.waitForIdle()

        check("charts-loading", tight = chartTight)
    }

    private companion object {
        const val MAX_PAGES = 12
    }
}
