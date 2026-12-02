package com.accountingapp.app

import android.graphics.Bitmap
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.app.theme.TealFinanceExtraColors
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceExtraColors
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.BarChartState
import com.accountingapp.presentation.ChartType
import com.accountingapp.presentation.LineChartState
import com.accountingapp.presentation.MonthBarItem
import com.accountingapp.presentation.MonthRowKind
import com.accountingapp.presentation.MonthlyChartsPageState
import com.accountingapp.presentation.MonthlyChartsState
import com.accountingapp.presentation.MonthlyPageState
import com.accountingapp.presentation.MonthlyState
import com.accountingapp.presentation.MonthlyView
import com.accountingapp.presentation.MonthlyViewSwitchState
import com.accountingapp.presentation.NetAssetItem
import com.accountingapp.presentation.RecordItem
import com.accountingapp.presentation.RingBlockItem
import com.accountingapp.presentation.RingChartState
import com.accountingapp.presentation.TotalRow
import com.accountingapp.presentation.UserMessage
import com.accountingapp.domain.transaction.TransactionType
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The data of the stage-4 frames of 月度檢視 (frame names and node ids are listed in the dev log): the list of the frame
 * `stage-4 月份清單 清單檢視 (刷卡、手續費、回饋與對帳調整)` (node 248:2), and the charts of the frames `stage-4 月份圖表 ...` (nodes 251:2 and the others).
 */
internal object MonthFrames {
    val october = YearMonth(2026, 10)

    private const val DOT = "商店 - · 備註 -"

    private fun row(
        id: String,
        date: String,
        type: TransactionType,
        label: String,
        title: String,
        account: String,
        amount: String,
        second: String? = null,
        fee: String? = null,
        kind: MonthRowKind = MonthRowKind.RECORD,
        reward: Boolean = false,
    ) = RecordItem(
        id = id, dateText = date, typeLabel = label, categoryText = title, accountText = account, storeText = "-", itemCountText = "-",
        itemCount = 0, amountText = amount, secondAmountText = second, noteText = "-", type = type, feeText = fee, rowKind = kind,
        isCashReward = reward,
    )

    val adjustment = row("j", "2026/10/31", TransactionType.EXPENSE, "支出", "對帳調整", "現金乙", "NT$ 40")
    val salary = row("a", "2026/10/25", TransactionType.INCOME, "收入", "薪資", "活存甲", "NT$ 50,000")
    val payment = row("i", "2026/10/20", TransactionType.TRANSFER, "繳款", "-", "活存甲 → 信用卡丁", "NT$ 2,000", kind = MonthRowKind.PAYMENT)
    val transferWithFee = row("h", "2026/10/20", TransactionType.TRANSFER, "轉帳", "-", "活存甲 → 現金乙", "NT$ 3,000", fee = "手續費 NT$ 15")
    val foreignExpense = row("g", "2026/10/12", TransactionType.EXPENSE, "支出", "交通", "美元丙", "USD 20.00", second = "NT$ 630")
    val refund = row("f", "2026/10/12", TransactionType.INCOME, "收入", "其他", "信用卡丁", "NT$ 300")
    val rewardOfForeign = row("e", "2026/10/10", TransactionType.INCOME, "收入", "信用卡回饋", "活存甲", "NT$ 22", reward = true)
    val foreignCardExpense = row("d", "2026/10/10", TransactionType.EXPENSE, "支出", "購物", "信用卡丁", "JPY 10,000", second = "NT$ 2,155")
    val rewardOfDinner = row("c", "2026/10/05", TransactionType.INCOME, "收入", "信用卡回饋", "活存甲", "NT$ 8", reward = true)
    val cardExpense = row("b", "2026/10/05", TransactionType.EXPENSE, "支出", "餐飲", "信用卡丁", "NT$ 800")

    val rows = listOf(adjustment, salary, payment, transferWithFee, foreignExpense, refund, rewardOfForeign, foreignCardExpense, rewardOfDinner, cardExpense)

    val expenseTable = listOf(
        TotalRow("購物", "2,155"), TotalRow("餐飲", "800"), TotalRow("交通", "630"), TotalRow("對帳調整", "40"), TotalRow("手續費", "15"), TotalRow("合計", "3,640"),
    )
    val incomeTable = listOf(TotalRow("薪資", "50,000"), TotalRow("其他", "300"), TotalRow("信用卡回饋", "30"), TotalRow("合計", "50,330"))

    val listState = MonthlyState("2026/10", expenseTable, incomeTable, rows)
    val listPage = MonthlyPageState(october, loading = false, content = listState, message = null)

    private fun block(name: String, amount: Long, tenths: Int, others: Boolean = false) =
        RingBlockItem(name, amount, "NT$ ${"%,d".format(amount)}", tenths, "${tenths / 10}.${tenths % 10}%", others, "$name NT$ ${"%,d".format(amount)} ${tenths / 10}.${tenths % 10}%")

    val expenseRing = RingChartState(
        listOf(block("餐飲", 3_000, 370), block("交通", 1_500, 185), block("購物", 1_200, 148), block("娛樂", 900, 111), block("醫療", 800, 99), block("其他", 700, 86, true)),
        "NT$ 8,100", null,
    )
    val incomeRing = RingChartState(listOf(block("薪資", 50_000, 993), block("其他", 300, 6), block("信用卡回饋", 30, 1)), "NT$ 50,330", null)

    /** The 12 months 2025/11 to 2026/10: income 50,000 and expense 3,000, and in the last month 50,330 and 3,640. */
    val bars = BarChartState(
        (0 until 12).map { index ->
            val month = YearMonth(2025, 11).let { start -> var m = start; repeat(index) { m = m.next() }; m }
            val last = index == 11
            val income = if (last) 50_330L else 50_000L
            val expense = if (last) 3_640L else 3_000L
            val text = "${month.year}/${month.month.toString().padStart(2, '0')}"
            MonthBarItem(
                "${(month.year % 100)}/${month.month.toString().padStart(2, '0')}", income, expense,
                "$text 收入 NT$ ${"%,d".format(income)}", "$text 支出 NT$ ${"%,d".format(expense)}",
            )
        },
        null,
    )

    val line = LineChartState(
        (0 until 12).map { index ->
            val month = YearMonth(2025, 11).let { start -> var m = start; repeat(index) { m = m.next() }; m }
            val value = 50_000L + index * 1_076L
            NetAssetItem(
                "${(month.year % 100)}/${month.month.toString().padStart(2, '0')}", value,
                "${month.year}/${month.month.toString().padStart(2, '0')} 淨資產 NT$ ${"%,d".format(value)}",
            )
        }.dropLast(1) + NetAssetItem("26/10", 61_840, "2026/10 淨資產 NT$ 61,840"),
        null,
    )

    val charts = MonthlyChartsState("2026/10", expenseRing, incomeRing, bars, line)
    val chartsPage = MonthlyChartsPageState(october, charts, ChartType.EXPENSE, null)
    val noChartsPage = MonthlyChartsPageState(october, null, ChartType.EXPENSE, null)

    /** The state of the switch in the shown view with nothing loading. */
    fun switch(view: MonthlyView, loads: Map<MonthlyView, Int> = emptyMap()) = MonthlyViewSwitchState(view, october, loads)

    /** The charts of a month with no record of a type, no bars, and no account (frame `stage-4 月份圖表 無資料`). */
    val emptyCharts = MonthlyChartsState(
        "2026/10",
        RingChartState(emptyList(), "NT$ 0", "本月無資料"), RingChartState(emptyList(), "NT$ 0", "本月無資料"),
        BarChartState(bars.items.map { it.copy(income = 0, expense = 0) }, "近 12 個月無資料"),
        LineChartState(emptyList(), "無資料"),
    )
}

/**
 * The screen decisions that the stage-4 month page adds (月度檢視-月份清單.md 篩選, 紀錄清單, 情境, 圖表, 窄版呈現; frames `stage-4 月份清單 ...` and
 * `stage-4 月份圖表 ...`): which rows, tags, and lines a card holds, which parts the page shows for a state of the switch, and the figures that
 * the charts get. The rules behind them (totals, order, percentages, loading and failure of the models) are tested in `:shared`.
 */
class MonthlyStage4SectionsTest {
    private val failure = ActionOutcome.Failure("查詢失敗，請重新操作。")

    private fun items(
        switch: MonthlyViewSwitchState = MonthFrames.switch(MonthlyView.LIST),
        list: MonthlyPageState = MonthFrames.listPage,
        charts: MonthlyChartsPageState = MonthFrames.chartsPage,
    ) = monthPageItems(switch, list, charts)

    private fun keys(items: List<MonthPageItem>) = items.map { it.key }

    // ---- 紀錄清單: the rows of the frame ----

    @Test
    fun aPaymentRowHasTheTagPaymentNoAccountLineAndTheAmountInTheNormalTextColour() {
        val card = monthRecordCard(MonthFrames.payment)

        assertEquals("活存甲 → 信用卡丁", card.title)
        assertEquals(listOf(MonthTag("繳款", MonthTagKind.Payment)), card.tags)
        assertEquals(listOf("2026/10/20", "商店 - · 備註 -"), card.summary)
        assertEquals(listOf(MonthText("NT$ 2,000", MonthTextRole.AmountFirst, AmountRole.ByType)), card.amountLines)
        assertEquals(TransactionType.TRANSFER, card.type)
    }

    @Test
    fun theTagOfAPaymentIsAnotherColourThanTheTagOfATransfer() {
        val scheme = tealFinanceColorScheme(false)
        val extra = tealFinanceExtraColors(false)

        assertEquals(extra.warning, monthTagColors(MonthTagKind.Payment, scheme, extra).text)
        assertEquals(extra.warning, monthTagColors(MonthTagKind.Payment, scheme, extra).outline)
        assertEquals(scheme.primary, monthTagColors(MonthTagKind.Transfer, scheme, extra).text)
        assertNotEquals(monthTagColors(MonthTagKind.Payment, scheme, extra), monthTagColors(MonthTagKind.Transfer, scheme, extra))
    }

    @Test
    fun theTagOfATransferStaysATransferTagWhenTheRowIsNotAPayment() {
        val card = monthRecordCard(MonthFrames.transferWithFee)

        assertEquals(listOf(MonthTag("轉帳", MonthTagKind.Transfer)), card.tags)
    }

    @Test
    fun aTransferWithAFeeHasTheFeeLineUnderTheAmountInTheMutedSecondStyle() {
        val card = monthRecordCard(MonthFrames.transferWithFee)

        assertEquals(
            listOf(
                MonthText("NT$ 3,000", MonthTextRole.AmountFirst, AmountRole.ByType),
                MonthText("手續費 NT$ 15", MonthTextRole.AmountSecond, AmountRole.Muted),
            ),
            card.amountLines,
        )
    }

    @Test
    fun theFeeLineComesAfterTheAmountInOfATransferBetweenTwoCurrencies() {
        val item = MonthFrames.transferWithFee.copy(amountText = "NT$ 3,152", secondAmountText = "USD 100.00", feeText = "手續費 USD 1.50")

        val lines = monthRecordCard(item).amountLines.map { it.text }

        assertEquals(listOf("NT$ 3,152", "USD 100.00", "手續費 USD 1.50"), lines)
    }

    @Test
    fun aRowWithoutAFeeHasNoFeeLine() {
        assertEquals(1, monthRecordCard(MonthFrames.salary).amountLines.size)
        assertEquals(1, monthRecordCard(MonthFrames.payment).amountLines.size)
    }

    @Test
    fun aForeignCardExpenseShowsTheForeignAmountThenTheCreditedAmountAndTheNameOfTheCard() {
        val card = monthRecordCard(MonthFrames.foreignCardExpense)

        assertEquals(listOf("JPY 10,000", "NT$ 2,155"), card.amountLines.map { it.text })
        assertEquals(MonthTextRole.AmountSecond, card.amountLines[1].style)
        assertEquals(listOf("2026/10/10", "信用卡丁", "商店 - · 備註 -"), card.summary)
        assertEquals(listOf(MonthTag("支出", MonthTagKind.Expense)), card.tags)
    }

    @Test
    fun aRefundIsAnIncomeCardWithTheNameOfTheCard() {
        val card = monthRecordCard(MonthFrames.refund)

        assertEquals(listOf(MonthTag("收入", MonthTagKind.Income)), card.tags)
        assertEquals(listOf("2026/10/12", "信用卡丁", "商店 - · 備註 -"), card.summary)
    }

    @Test
    fun theCardOfACashRewardIsAnIncomeCardOfTheCategoryCardReward() {
        val card = monthRecordCard(MonthFrames.rewardOfDinner)

        assertEquals("信用卡回饋", card.title)
        assertEquals(listOf(MonthTag("收入", MonthTagKind.Income)), card.tags)
        assertEquals(listOf("NT$ 8"), card.amountLines.map { it.text })
    }

    // ---- 篩選: what the page shows for a state of the switch ----

    @Test
    fun theListViewShowsTheFilterThenTheTablesTheLabelAndOneCardForEachRow() {
        val shown = items()

        assertEquals(
            listOf("filter", "table-EXPENSE", "table-INCOME", "label") + MonthFrames.rows.map { "record-${it.id}" },
            keys(shown),
        )
    }

    @Test
    fun theFilterHoldsTheMonthOfTheSwitchAndTheViewThatIsShown() {
        assertEquals(MonthPageItem.Filter("2026/10", MonthlyView.LIST), items().first())
        assertEquals(MonthPageItem.Filter("2026/10", MonthlyView.CHARTS), items(switch = MonthFrames.switch(MonthlyView.CHARTS)).first())
    }

    @Test
    fun theFilterShowsTheMonthOfTheSwitchAndNotTheMonthOfAStalePage() {
        val other = MonthFrames.listPage.copy(month = YearMonth(2026, 8))

        val filter = items(list = other).first() as MonthPageItem.Filter

        assertEquals("2026/10", filter.monthText)
    }

    @Test
    fun whileTheListViewLoadsTheAreaIsTheTwoLoadingCardsOfTheFrame() {
        val shown = items(switch = MonthFrames.switch(MonthlyView.LIST, mapOf(MonthlyView.LIST to 1)))

        assertEquals(listOf("filter", "skeleton-list"), keys(shown))
        assertEquals(
            MonthPageItem.Skeleton("skeleton-list", listOf(SkeletonCard("分類月度合計"), SkeletonCard("紀錄清單"))),
            shown.last(),
        )
    }

    @Test
    fun theListViewShowsLoadingWhenTheSwitchLoadsItEvenThoughTheListHoldsRowsOfTheEarlierVisit() {
        val shown = items(switch = MonthFrames.switch(MonthlyView.LIST, mapOf(MonthlyView.LIST to 2)), list = MonthFrames.listPage)

        assertEquals(listOf("filter", "skeleton-list"), keys(shown))
    }

    @Test
    fun theListViewShowsLoadingWhileTheListModelLoadsEvenBeforeTheSwitchSaysSo() {
        val shown = items(list = MonthFrames.listPage.copy(loading = true, content = null))

        assertEquals(listOf("filter", "skeleton-list"), keys(shown))
    }

    @Test
    fun aFirstFailureOfTheListShowsOnlyTheFilter() {
        val shown = items(list = MonthlyPageState(MonthFrames.october, loading = false, content = null, message = failure))

        assertEquals(listOf("filter"), keys(shown))
    }

    @Test
    fun aMonthWithoutRecordsShowsTheNoDataCardUnderTheFilter() {
        val empty = MonthFrames.listPage.copy(content = MonthlyState("2026/10", emptyList(), emptyList(), emptyList()))

        val shown = items(list = empty)

        assertEquals(listOf("filter", "empty"), keys(shown))
        assertEquals(MonthListItem.Empty("本月無資料"), (shown.last() as MonthPageItem.OfList).item)
    }

    @Test
    fun aFailedListQueryAfterAGoodOneKeepsTheRowsOfTheLastQuery() {
        val kept = MonthFrames.listPage.copy(message = failure)

        assertEquals(keys(items()), keys(items(list = kept)))
    }

    @Test
    fun theChartsViewWhileItLoadsShowsTheThreeLoadingCardsAndTheTypeSwitchInTheFirst() {
        val shown = items(switch = MonthFrames.switch(MonthlyView.CHARTS, mapOf(MonthlyView.CHARTS to 3)), charts = MonthFrames.noChartsPage)

        assertEquals(listOf("filter", "skeleton-charts"), keys(shown))
        assertEquals(
            MonthPageItem.Skeleton(
                "skeleton-charts",
                listOf(SkeletonCard("分類收支佔比", ChartType.EXPENSE), SkeletonCard("近 12 個月收支"), SkeletonCard("淨資產走勢")),
            ),
            shown.last(),
        )
    }

    @Test
    fun theLoadingCardOfTheRingHoldsTheTypeThatWasSelected() {
        val income = MonthFrames.noChartsPage.copy(type = ChartType.INCOME)

        val skeleton = items(switch = MonthFrames.switch(MonthlyView.CHARTS, mapOf(MonthlyView.CHARTS to 3)), charts = income).last() as MonthPageItem.Skeleton

        assertEquals(ChartType.INCOME, skeleton.cards.first().typeToggle)
    }

    @Test
    fun theChartsViewShowsLoadingEvenWhenTheChartsOfAnEarlierLoadAreHeld() {
        val shown = items(switch = MonthFrames.switch(MonthlyView.CHARTS, mapOf(MonthlyView.CHARTS to 4)), charts = MonthFrames.chartsPage)

        assertEquals(listOf("filter", "skeleton-charts"), keys(shown))
    }

    @Test
    fun theChartsViewShowsTheRingTheBarsAndTheLineInThatOrder() {
        val shown = items(switch = MonthFrames.switch(MonthlyView.CHARTS))

        assertEquals(listOf("filter", "ring", "bars", "line"), keys(shown))
        assertEquals(MonthPageItem.RingCard(ChartType.EXPENSE, MonthFrames.expenseRing), shown[1])
    }

    @Test
    fun theRingShowsTheTypeThatIsSelected() {
        val income = MonthFrames.chartsPage.copy(type = ChartType.INCOME)

        val shown = items(switch = MonthFrames.switch(MonthlyView.CHARTS), charts = income)

        assertEquals(MonthPageItem.RingCard(ChartType.INCOME, MonthFrames.incomeRing), shown[1])
    }

    @Test
    fun aFirstFailureOfTheChartsShowsOnlyTheFilter() {
        val shown = items(switch = MonthFrames.switch(MonthlyView.CHARTS), charts = MonthFrames.noChartsPage.copy(message = null))

        assertEquals(listOf("filter"), keys(shown))
    }

    @Test
    fun aFailedChartsLoadAfterAGoodOneKeepsTheChartsOfTheLastLoad() {
        val shown = items(switch = MonthFrames.switch(MonthlyView.CHARTS), charts = MonthFrames.chartsPage.copy(message = UserMessage("查詢失敗，請重新操作。", true, 1)))

        assertEquals(listOf("filter", "ring", "bars", "line"), keys(shown))
    }

    @Test
    fun theChartsViewWhileTheListLoadsInTheBackgroundShowsTheCharts() {
        val shown = items(switch = MonthFrames.switch(MonthlyView.CHARTS, mapOf(MonthlyView.LIST to 5)))

        assertEquals(listOf("filter", "ring", "bars", "line"), keys(shown))
    }

    @Test
    fun theListViewWhileTheChartsLoadInTheBackgroundShowsTheList() {
        val shown = items(switch = MonthFrames.switch(MonthlyView.LIST, mapOf(MonthlyView.CHARTS to 5)))

        assertEquals("table-EXPENSE", shown[1].key)
    }

    @Test
    fun theKeysOfTheTwoLoadingCardsDifferSoNoStateStaysFromTheOtherView() {
        val list = items(switch = MonthFrames.switch(MonthlyView.LIST, mapOf(MonthlyView.LIST to 1)))
        val charts = items(switch = MonthFrames.switch(MonthlyView.CHARTS, mapOf(MonthlyView.CHARTS to 1)))

        assertNotEquals(list.last().key, charts.last().key)
    }

    // ---- 圖表: the figures that the charts get ----

    @Test
    fun theRingPartsHoldTheNameTheAmountTheShareAndTheTapTextOfEachBlockAndTheAmountAsTheWeight() {
        val parts = monthRingParts(MonthFrames.expenseRing)

        assertEquals(6, parts.size)
        assertEquals(ChartPart("餐飲", "NT$ 3,000", "37.0%", 3_000, false, "餐飲 NT$ 3,000 37.0%"), parts.first())
        assertEquals(ChartPart("其他", "NT$ 700", "8.6%", 700, true, "其他 NT$ 700 8.6%"), parts.last())
    }

    @Test
    fun theBarsHoldTheLabelAndTheTwoAmountsAndTheTwoTapTextsOfEachMonth() {
        val bars = monthChartBars(MonthFrames.bars)

        assertEquals(12, bars.size)
        assertEquals(ChartMonthBar("25/11", 50_000, 3_000, "2025/11 收入 NT$ 50,000", "2025/11 支出 NT$ 3,000"), bars.first())
        assertEquals(ChartMonthBar("26/10", 50_330, 3_640, "2026/10 收入 NT$ 50,330", "2026/10 支出 NT$ 3,640"), bars.last())
    }

    @Test
    fun theLinePointsHoldTheLabelTheNetAssetsAndTheTapText() {
        val points = monthLinePoints(MonthFrames.line)

        assertEquals(12, points.size)
        assertEquals(ChartLinePoint("26/10", 61_840, "2026/10 淨資產 NT$ 61,840"), points.last())
    }

    @Test
    fun everyOtherMonthHasALabelAndTheLastMonthAlwaysHasOne() {
        assertEquals(listOf(1, 3, 5, 7, 9, 11), monthAxisLabelIndexes(12))
        assertEquals(listOf(0, 2, 4, 6, 8, 10), monthAxisLabelIndexes(11))
        assertEquals(listOf(0), monthAxisLabelIndexes(1))
        assertEquals(emptyList(), monthAxisLabelIndexes(0))
    }

    @Test
    fun theLinePointsStandBetweenTheLowestAndTheHighestInProportionToTheirValue() {
        assertEquals(listOf(0f, 0.5f, 1f), linePointFractions(listOf(100, 150, 200)))
        assertEquals(listOf(1f, 0.5f, 0f), linePointFractions(listOf(-100, -150, -200)))
        assertEquals(listOf(0f, 0.25f, 1f), linePointFractions(listOf(-100, 0, 300)))
    }

    @Test
    fun aLineOfEqualValuesStandsInTheMiddleAndALineOfNothingHasNoPoint() {
        assertEquals(listOf(0.5f, 0.5f, 0.5f), linePointFractions(listOf(7, 7, 7)))
        assertEquals(listOf(0.5f), linePointFractions(listOf(61_840)))
        assertEquals(emptyList(), linePointFractions(emptyList()))
    }

    @Test
    fun theLinePointsOfTheExtremeValuesOfA64BitIntegerDoNotOverflow() {
        assertEquals(listOf(0f, 0.5f, 1f), linePointFractions(listOf(Long.MIN_VALUE, 0, Long.MAX_VALUE)))
        assertEquals(listOf(0f, 1f), linePointFractions(listOf(Long.MIN_VALUE, Long.MAX_VALUE)))
    }

    @Test
    fun theColoursOfTheExpenseRingAreThePrimaryWarningDangerSuccessAndAHalfPrimaryAndOthersIsMuted() {
        val scheme = tealFinanceColorScheme(false)
        val extra = tealFinanceExtraColors(false)
        val colours = (0 until 5).map { monthRingColor(ChartType.EXPENSE, it, false, scheme, extra) }

        assertEquals(listOf(scheme.primary, extra.warning, scheme.error, extra.success, scheme.primary.copy(alpha = 0.5f)), colours)
        assertEquals(scheme.onSurfaceVariant, monthRingColor(ChartType.EXPENSE, 5, true, scheme, extra))
        assertEquals(scheme.onSurfaceVariant, monthRingColor(ChartType.EXPENSE, 0, true, scheme, extra))
    }

    @Test
    fun theColoursOfTheIncomeRingStartWithSuccessThenPrimaryAndWarning() {
        val scheme = tealFinanceColorScheme(true)
        val extra = tealFinanceExtraColors(true)
        val colours = (0 until 5).map { monthRingColor(ChartType.INCOME, it, false, scheme, extra) }

        assertEquals(listOf(extra.success, scheme.primary, extra.warning, scheme.error, scheme.primary.copy(alpha = 0.5f)), colours)
    }

    @Test
    fun theFilesOfTheMonthPageHoldNoLiteralColourFontSizeOrFontFamily() {
        val found = ThemeOnlyScan.literalsFoundIn(listOf("RecordScreens.kt", "Charts.kt"))
            .filterNot { hit -> ThemeOnlyScan.monthTextStyleLines.any { hit.endsWith(it) } }

        assertEquals(emptyList(), found, "literal colour, font size, or font family:\n${found.joinToString("\n")}")
    }
}

/**
 * What the stage-4 month page draws for each state of its frames (月度檢視-月份清單.md 篩選, 紀錄清單, 圖表, 情境; frames `stage-4 月份清單 ...`,
 * `stage-4 月份圖表 ...`), in light and dark theme. [MonthPageContent] is the page without its state holders, so each state of the frames is drawn
 * from the items that [monthPageItems] gives for it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MonthlyStage4ContentTest {
    // A tall phone: the page shows its cards without scrolling, so every text is in the tree.
    private val phone = Phone(390, 2800, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = layoutComposeRule()

    private var previous = 0
    private var next = 0
    private val views = mutableListOf<MonthlyView>()
    private val types = mutableListOf<ChartType>()
    private val tapped = mutableListOf<String>()

    private fun show(items: List<MonthPageItem>, dark: Boolean = false) {
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                MonthPageContent(
                    items,
                    onPrevious = { previous++ }, onNext = { next++ }, onSelectView = { views += it }, onSelectType = { types += it }, onTapRow = { tapped += it },
                )
            }
        }
        compose.waitForIdle()
        // The filter is the first part of the page: its three texts come first (the month and the two options stand on one row).
        assertEquals(setOf("2026/10", "清單", "圖表"), compose.shownTexts().take(3).toSet(), "the filter comes first. Texts: ${compose.shownTexts()}")
    }

    private fun listItems(list: MonthlyPageState = MonthFrames.listPage) = monthPageItems(MonthFrames.switch(MonthlyView.LIST), list, MonthFrames.noChartsPage)

    private fun chartItems(
        type: ChartType = ChartType.EXPENSE,
        charts: MonthlyChartsState = MonthFrames.charts,
    ) = monthPageItems(MonthFrames.switch(MonthlyView.CHARTS), MonthFrames.listPage, MonthlyChartsPageState(MonthFrames.october, charts, type, null))

    private val chartsLoading = monthPageItems(MonthFrames.switch(MonthlyView.CHARTS, mapOf(MonthlyView.CHARTS to 1)), MonthFrames.listPage, MonthFrames.noChartsPage)

    private fun top(text: String): Float = compose.onAllNodes(hasText(text), useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot.top

    // ---- frame 248:2: the list ----

    @Test
    fun theListDrawsTheFilterTheTablesTheLabelAndTheCardsInTheOrderOfTheFrame() {
        show(listItems())

        compose.assertShownInOrder(
            "支出", "分類", "金額", "購物", "2,155", "合計", "3,640", "收入", "薪資", "50,000", "信用卡回饋", "50,330", "紀錄清單",
            "對帳調整", "NT$ 40", "2026/10/31", "現金乙",
        )
        compose.assertShownInOrder("薪資", "NT$ 50,000", "活存甲", "活存甲 → 信用卡丁", "NT$ 2,000", "繳款", "活存甲 → 現金乙", "NT$ 3,000", "手續費 NT$ 15", "轉帳")
    }

    @Test
    fun theCardsDrawTheNewRowsOfTheFrameTheFeeLineThePaymentAndTheForeignCardAmounts() {
        show(listItems())

        val texts = compose.shownTexts()
        listOf("手續費 NT$ 15", "繳款", "活存甲 → 信用卡丁", "JPY 10,000", "NT$ 2,155", "USD 20.00", "NT$ 630", "信用卡丁", "NT$ 800").forEach {
            assertTrue(it in texts, "the text [$it] of the frame. Texts: $texts")
        }
        assertEquals(3, texts.count { it == "信用卡丁" }, "the name of the card stands in the summary of its three card rows")
        assertTrue(top("手續費 NT$ 15") > top("NT$ 3,000"), "the fee line is under the amount")
        assertTrue(top("NT$ 2,155") > top("JPY 10,000"), "the credited amount is under the foreign amount")
    }

    @Test
    fun theFeeLineAndThePaymentRowAreNotInTheCardsThatHaveNone() {
        show(listItems())

        assertEquals(1, compose.shownTexts().count { it == "手續費 NT$ 15" })
        assertEquals(1, compose.shownTexts().count { it == "繳款" })
    }

    @Test
    fun theFilterHoldsTheMonthTheTwoArrowsAndTheViewSwitchWithTheListSelected() {
        show(listItems())

        assertEquals(1, compose.onAllNodes(hasClickAction() and hasContentDescription("上個月")).fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasContentDescription("下個月")).fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasText("清單")).fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasText("圖表")).fetchSemanticsNodes().size)
        assertTrue(top("2026/10") < top("支出"), "the filter is above the first table")
    }

    @Test
    fun theViewSwitchIsToTheRightOfTheMonthAndItsOptionsAre60By40() {
        show(listItems())

        val list = compose.onAllNodes(hasClickAction() and hasText("清單"))[0].fetchSemanticsNode().boundsInRoot
        val charts = compose.onAllNodes(hasClickAction() and hasText("圖表"))[0].fetchSemanticsNode().boundsInRoot
        val month = compose.onAllNodes(hasText("2026/10"))[0].fetchSemanticsNode().boundsInRoot

        assertTrue(month.right < list.left, "the month is left of the switch")
        assertTrue(list.right <= charts.left + 1f, "清單 is left of 圖表")
        assertEquals(60f, list.width, "an option is 60 wide")
        assertEquals(40f, list.height, "an option is 40 high")
    }

    @Test
    fun theViewSwitchMarksTheOptionOfTheShownViewAsSelectedAndFillsItWithThePrimaryColour() {
        show(listItems())
        compose.onNode(hasClickAction() and hasText("清單")).assertIsSelected()
        compose.onNode(hasClickAction() and hasText("圖表")).assertIsNotSelected()
        val scheme = tealFinanceColorScheme(false)
        val list = compose.onNode(hasClickAction() and hasText("清單")).fetchSemanticsNode().boundsInRoot
        val charts = compose.onNode(hasClickAction() and hasText("圖表")).fetchSemanticsNode().boundsInRoot
        val bitmap = drawn()

        assertEquals(scheme.primary.toArgb(), bitmap.getPixel((list.left + 30f).toInt(), (list.top + 4f).toInt()), "the selected option is filled")
        assertEquals(scheme.surface.toArgb(), bitmap.getPixel((charts.left + 30f).toInt(), (charts.top + 4f).toInt()), "the other option is not")
    }

    @Test
    fun theViewSwitchOfTheChartsViewMarksTheChartsOption() {
        show(chartItems())

        compose.onNode(hasClickAction() and hasText("圖表")).assertIsSelected()
        compose.onNode(hasClickAction() and hasText("清單")).assertIsNotSelected()
    }

    @Test
    fun theTypeSwitchMarksTheOptionOfTheShownTypeAsSelected() {
        show(chartItems(type = ChartType.INCOME))

        compose.onNode(hasClickAction() and hasText("收入")).assertIsSelected()
        compose.onNode(hasClickAction() and hasText("支出")).assertIsNotSelected()
    }

    @Test
    fun theOptionsOfTheTypeSwitchAre58By32() {
        show(chartItems())

        val expense = compose.onNode(hasClickAction() and hasText("支出")).fetchSemanticsNode().boundsInRoot
        assertEquals(58f, expense.width)
        assertEquals(32f, expense.height)
    }

    @Test
    fun aTapOnTheChartsOptionAsksForTheChartsViewAndATapOnTheSelectedOptionAsksForTheListView() {
        show(listItems())

        compose.onNode(hasClickAction() and hasText("圖表")).performClick()
        compose.onNode(hasClickAction() and hasText("清單")).performClick()

        assertEquals(listOf(MonthlyView.CHARTS, MonthlyView.LIST), views)
    }

    @Test
    fun theArrowsAskForThePreviousAndTheNextMonthOnce() {
        show(listItems())

        compose.onNode(hasClickAction() and hasContentDescription("上個月")).performClick()
        compose.onNode(hasClickAction() and hasContentDescription("下個月")).performClick()
        compose.onNode(hasClickAction() and hasContentDescription("下個月")).performClick()

        assertEquals(1, previous)
        assertEquals(2, next)
    }

    @Test
    fun aTapOnACardGivesTheIdOfItsRowOnce() {
        show(listItems())

        compose.onNode(hasClickAction() and hasText("活存甲 → 信用卡丁")).performClick()
        compose.onAllNodes(hasClickAction() and hasText("NT$ 8"))[0].performClick()

        assertEquals(listOf("i", "c"), tapped)
    }

    @Test
    fun theListUnderTheDarkSchemeDrawsTheSameTexts() {
        show(listItems(), dark = true)

        compose.assertShownInOrder("支出", "購物", "收入", "紀錄清單", "對帳調整", "活存甲 → 信用卡丁", "手續費 NT$ 15")
    }

    // ---- frame 252:178: the Loading of the list ----

    @Test
    fun theListLoadingDrawsTheFilterAndTheTwoCardsWithTheWordLoadingAndNoOtherText() {
        show(monthPageItems(MonthFrames.switch(MonthlyView.LIST, mapOf(MonthlyView.LIST to 1)), MonthFrames.listPage, MonthFrames.noChartsPage))

        compose.assertShownInOrder("分類月度合計", "Loading…", "紀錄清單", "Loading…")
        assertEquals(2, compose.shownTexts().count { it == "Loading…" })
        compose.assertNotShown("載入中", "支出", "收入", "購物", "本月無資料")
        assertEquals(7, compose.shownTexts().size, "the filter (3) and the two cards (2 each): ${compose.shownTexts()}")
    }

    @Test
    fun theFirstOpenOfTheListDrawsTheLoadingCardsOfTheFrame() {
        val items = monthPageItems(MonthFrames.switch(MonthlyView.LIST, mapOf(MonthlyView.LIST to 1)), MonthlyPageState(MonthFrames.october, true, null, null), MonthFrames.noChartsPage)

        show(items)

        compose.assertShownInOrder("分類月度合計", "Loading…", "紀錄清單", "Loading…")
    }

    @Test
    fun theLoadingCardsOfTheListAreFilledWithThreeBarsEach() {
        show(monthPageItems(MonthFrames.switch(MonthlyView.LIST, mapOf(MonthlyView.LIST to 1)), MonthFrames.listPage, MonthFrames.noChartsPage))

        val cards = compose.onAllNodes(hasText("Loading…"))
        val first = cards[0].fetchSemanticsNode().boundsInRoot
        val second = cards[1].fetchSemanticsNode().boundsInRoot
        // Frame 252:178: the first card is 152 high and the second starts 12 below it, so the same text of the second card is 164 lower.
        assertEquals(164f, second.top - first.top, "pitch of the cards")
    }

    // ---- frames 248:2 states without rows ----

    @Test
    fun aMonthWithoutRecordsDrawsTheNoDataTextUnderTheFilter() {
        show(listItems(MonthFrames.listPage.copy(content = MonthlyState("2026/10", emptyList(), emptyList(), emptyList()))))

        compose.assertShownInOrder("本月無資料")
        compose.assertNotShown("支出", "紀錄清單", "Loading…")
    }

    @Test
    fun aFirstFailureOfTheListDrawsOnlyTheFilter() {
        show(listItems(MonthlyPageState(MonthFrames.october, false, null, ActionOutcome.Failure("查詢失敗，請重新操作。"))))

        assertEquals(setOf("2026/10", "清單", "圖表"), compose.shownTexts().toSet())
        assertEquals(3, compose.shownTexts().size)
    }

    // ---- frame 251:2: the charts, the expense ----

    @Test
    fun theChartsDrawTheThreeCardsWithTheTitlesTheLegendsAndTheLabelsOfTheFrame() {
        show(chartItems())

        compose.assertShownInOrder(
            "分類收支佔比", "支出", "收入", "餐飲", "NT$ 3,000", "37.0%", "交通", "NT$ 1,500", "18.5%", "購物", "NT$ 1,200", "14.8%",
            "娛樂", "NT$ 900", "11.1%", "醫療", "NT$ 800", "9.9%", "其他", "NT$ 700", "8.6%",
            "近 12 個月收支", "收入", "支出", "26/10", "淨資產走勢", "26/10",
        )
    }

    @Test
    fun theRingDrawsNoTextInItsMiddleBeforeABlockIsTapped() {
        show(chartItems())

        // Each amount shows once (its legend row); a selected block would show it a second time in the middle.
        assertEquals(1, compose.shownTexts().count { it == "NT$ 3,000" })
        assertEquals(1, compose.shownTexts().count { it == "37.0%" })
    }

    @Test
    fun theBarsDrawTheLegendTheLabelOfEveryOtherMonthAndTheLastMonth() {
        show(chartItems())

        val texts = compose.shownTexts()
        listOf("25/12", "26/02", "26/04", "26/06", "26/08", "26/10").forEach { label ->
            assertTrue(texts.count { it == label } >= 1, "the label $label. Texts: $texts")
        }
        assertEquals(0, texts.count { it == "25/11" }, "every other month has no label")
        assertEquals(2, texts.count { it == "26/10" }, "the bars and the line each have the label of the last month")
        assertEquals(2, texts.count { it == "25/12" })
    }

    @Test
    fun theChartsDrawNoDetailBeforeATap() {
        show(chartItems())

        compose.assertNotShown("2026/10 支出 NT$ 3,640", "2026/10 收入 NT$ 50,330", "2026/10 淨資產 NT$ 61,840")
    }

    @Test
    fun theTypeSwitchHasTheOptionsExpenseAndIncomeAndAsksForTheOtherType() {
        show(chartItems())

        compose.onAllNodes(hasClickAction() and hasText("收入"))[0].performClick()
        compose.onAllNodes(hasClickAction() and hasText("支出"))[0].performClick()

        assertEquals(listOf(ChartType.INCOME, ChartType.EXPENSE), types)
    }

    // ---- frame 251:298: the detail ----

    @Test
    fun aTapOnALegendRowShowsTheBlockInTheMiddleOfTheRingWithTheNameTheAmountAndTheShare() {
        show(chartItems())

        compose.onNode(hasClickAction() and hasText("餐飲")).performClick()
        compose.waitForIdle()

        val texts = compose.shownTexts()
        assertEquals(2, texts.count { it == "餐飲" }, "the legend row and the middle. Texts: $texts")
        assertEquals(2, texts.count { it == "NT$ 3,000" })
        assertEquals(2, texts.count { it == "37.0%" })
    }

    @Test
    fun theMiddleOfTheRingHoldsTheNameAboveTheAmountAboveTheShare() {
        show(chartItems())
        compose.onNode(hasClickAction() and hasText("交通")).performClick()
        compose.waitForIdle()

        val ring = compose.onNode(hasContentDescription("分類收支佔比")).fetchSemanticsNode().boundsInRoot
        val inside = compose.onAllNodes(hasText("交通"), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.first { ring.contains(it.center) }
        val amount = compose.onAllNodes(hasText("NT$ 1,500"), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.first { ring.contains(it.center) }
        val share = compose.onAllNodes(hasText("18.5%"), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.first { ring.contains(it.center) }

        assertTrue(inside.bottom <= amount.top + 1f && amount.bottom <= share.top + 1f, "name, amount, and share stand in that order")
    }

    @Test
    fun aTapOnABlockOfTheRingAndATapOnTheLegendRowShowTheSameDetail() {
        show(chartItems())
        val ring = compose.onNode(hasContentDescription("分類收支佔比")).fetchSemanticsNode().boundsInRoot
        val radius = ring.width / 2f
        val angle = 20.0 * PI / 180.0
        val point = androidx.compose.ui.geometry.Offset(ring.center.x + (radius - 14f) * sin(angle).toFloat(), ring.center.y - (radius - 14f) * cos(angle).toFloat())

        compose.onNode(hasContentDescription("分類收支佔比")).performTouchInput { click(point - ring.topLeft) }
        compose.waitForIdle()

        assertEquals(2, compose.shownTexts().count { it == "餐飲" })
    }

    @Test
    fun aTapOnTheHoleOfTheRingClosesTheDetailOfTheBlock() {
        show(chartItems())
        compose.onNode(hasClickAction() and hasText("餐飲")).performClick()
        compose.waitForIdle()
        assertEquals(2, compose.shownTexts().count { it == "NT$ 3,000" })
        val ring = compose.onNode(hasContentDescription("分類收支佔比")).fetchSemanticsNode().boundsInRoot

        compose.onNode(hasContentDescription("分類收支佔比")).performTouchInput { click(ring.center - ring.topLeft) }
        compose.waitForIdle()

        assertEquals(1, compose.shownTexts().count { it == "NT$ 3,000" })
    }

    @Test
    fun aTapOnABarShowsTheMonthTheTypeAndTheAmountAboveTheChart() {
        show(chartItems())

        compose.onNode(hasClickAction() and hasContentDescription("2026/10 支出 NT$ 3,640")).performClick()
        compose.waitForIdle()

        assertEquals(1, compose.shownTexts().count { it == "2026/10 支出 NT$ 3,640" })
        compose.assertNotShown("2026/10 收入 NT$ 50,330")
    }

    @Test
    fun aTapOnAPointOfTheLineShowsTheMonthAndTheNetAssets() {
        show(chartItems())

        compose.onNode(hasClickAction() and hasContentDescription("2026/10 淨資產 NT$ 61,840")).performClick()
        compose.waitForIdle()

        assertEquals(1, compose.shownTexts().count { it == "2026/10 淨資產 NT$ 61,840" })
    }

    @Test
    fun onlyOneDetailShowsAtATimeAndATapElsewhereClosesIt() {
        show(chartItems())
        compose.onNode(hasClickAction() and hasContentDescription("2026/10 支出 NT$ 3,640")).performClick()
        compose.onNode(hasClickAction() and hasContentDescription("2026/10 淨資產 NT$ 61,840")).performClick()
        compose.waitForIdle()

        compose.assertNotShown("2026/10 支出 NT$ 3,640")
        assertEquals(1, compose.shownTexts().count { it == "2026/10 淨資產 NT$ 61,840" })

        compose.onAllNodes(hasText("近 12 個月收支"))[0].performClick()
        compose.waitForIdle()

        compose.assertNotShown("2026/10 淨資產 NT$ 61,840", "2026/10 支出 NT$ 3,640")
    }

    @Test
    fun aDetailClosesWhenTheFiguresChange() {
        val first = mutableStateOfItems(chartItems())
        compose.setContent {
            AccountingAppTheme {
                MonthPageContent(first.value, {}, {}, {}, {}, {})
            }
        }
        compose.waitForIdle()
        compose.onNode(hasClickAction() and hasContentDescription("2026/10 支出 NT$ 3,640")).performClick()
        compose.waitForIdle()
        assertEquals(1, compose.shownTexts().count { it == "2026/10 支出 NT$ 3,640" })

        compose.runOnUiThread { first.value = chartItems(charts = MonthFrames.charts.copy(bars = MonthFrames.bars.copy(items = MonthFrames.bars.items.dropLast(1) + MonthFrames.bars.items.last().copy(expense = 99, expenseTapText = "2026/10 支出 NT$ 99")))) }
        compose.waitForIdle()

        // The selection of the bar is gone, not moved to the new figures: the bar of the same place shows no detail.
        compose.assertNotShown("2026/10 支出 NT$ 3,640", "2026/10 支出 NT$ 99")
    }

    @Test
    fun theSelectedBarIsOutlinedInTheTextColourAndAnotherBarIsNot() {
        show(chartItems())
        compose.onNode(hasClickAction() and hasContentDescription("2026/10 支出 NT$ 3,640")).performClick()
        compose.waitForIdle()
        val scheme = tealFinanceColorScheme(false)
        val selected = compose.onNode(hasClickAction() and hasContentDescription("2026/10 支出 NT$ 3,640")).fetchSemanticsNode().boundsInRoot
        val other = compose.onNode(hasClickAction() and hasContentDescription("2026/10 收入 NT$ 50,330")).fetchSemanticsNode().boundsInRoot
        val bitmap = drawn()

        assertEquals(scheme.onSurface.toArgb(), bitmap.getPixel((selected.left + 1f).toInt(), (selected.bottom - 3f).toInt()), "the outline of the selected bar")
        assertEquals(extraSuccess(), bitmap.getPixel((other.right - 1f - 9f).toInt(), (other.bottom - 3f).toInt()), "the left edge of the other bar has no outline")
    }

    private fun extraSuccess() = tealFinanceExtraColors(false).success.toArgb()

    private fun mutableStateOfItems(items: List<MonthPageItem>) = androidx.compose.runtime.mutableStateOf(items)

    // ---- frame 251:159: the income ----

    @Test
    fun theIncomeTypeDrawsTheRingOfTheIncomeCategoriesWithTheirAmountsAndShares() {
        show(chartItems(type = ChartType.INCOME))

        compose.assertShownInOrder("分類收支佔比", "薪資", "NT$ 50,000", "99.3%", "其他", "NT$ 300", "0.6%", "信用卡回饋", "NT$ 30", "0.1%", "近 12 個月收支")
        compose.assertNotShown("餐飲", "交通")
    }

    // ---- frame 252:72: no data ----

    @Test
    fun theChartsWithNoDataDrawTheTypeSwitchAndTheThreeEmptyTexts() {
        show(chartItems(charts = MonthFrames.emptyCharts))

        compose.assertShownInOrder("分類收支佔比", "支出", "收入", "本月無資料", "近 12 個月收支", "近 12 個月無資料", "淨資產走勢", "無資料")
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasText("收入")).fetchSemanticsNodes().size, "the type switch is the only control with the text 收入")
        assertEquals(1, compose.shownTexts().count { it == "收入" }, "the empty bars card has no legend")
    }

    @Test
    fun aChartWithNoDataDrawsNoLabelsAndNoDetail() {
        show(chartItems(charts = MonthFrames.emptyCharts))

        val texts = compose.shownTexts()
        assertFalse("26/10" in texts)
        // The bars of the empty charts still hold their texts: a card that drew them in spite of its empty text would show this detail.
        assertEquals(0, compose.onAllNodes(hasContentDescription("2026/10 收入 NT$ 50,330")).fetchSemanticsNodes().size)
    }

    @Test
    fun eachChartDrawsItsOwnEmptyStateWhileTheOthersDrawTheirFigures() {
        val onlyLineHasData = MonthFrames.charts.copy(
            expense = RingChartState(emptyList(), "NT$ 0", "本月無資料"),
            bars = BarChartState(MonthFrames.bars.items, "近 12 個月無資料"),
        )

        show(chartItems(charts = onlyLineHasData))

        compose.assertShownInOrder("本月無資料", "近 12 個月無資料", "淨資產走勢", "26/10")
        compose.assertNotShown("無資料")
    }

    // ---- frame 252:4: the Loading of the charts ----

    @Test
    fun theChartsLoadingDrawsTheThreeCardsWithTheWordLoadingAndTheTypeSwitchInTheFirst() {
        show(chartsLoading)

        compose.assertShownInOrder(
            "分類收支佔比", "支出", "收入", "Loading…", "近 12 個月收支", "Loading…", "淨資產走勢", "Loading…",
        )
        assertEquals(3, compose.shownTexts().count { it == "Loading…" })
        compose.assertNotShown("載入中", "餐飲", "本月無資料", "無資料")
    }

    @Test
    fun theTypeSwitchOfTheLoadingCardTakesTaps() {
        show(chartsLoading)

        compose.onAllNodes(hasClickAction() and hasText("收入"))[0].performClick()

        assertEquals(listOf(ChartType.INCOME), types)
    }

    // ---- frame 252:134: the first failure ----

    @Test
    fun aFirstFailureOfTheChartsDrawsOnlyTheFilter() {
        show(monthPageItems(MonthFrames.switch(MonthlyView.CHARTS), MonthFrames.listPage, MonthFrames.noChartsPage))

        assertEquals(setOf("2026/10", "清單", "圖表"), compose.shownTexts().toSet())
        assertEquals(3, compose.shownTexts().size)
    }

    // ---- frame 251:465: the failure with the earlier charts ----

    @Test
    fun theChartsOfTheEarlierLoadStayDrawnAfterAFailedLaterLoad() {
        val failed = MonthFrames.chartsPage.copy(message = UserMessage("查詢失敗，請重新操作。", true, 1))
        show(monthPageItems(MonthFrames.switch(MonthlyView.CHARTS), MonthFrames.listPage, failed))

        compose.assertShownInOrder("分類收支佔比", "餐飲", "近 12 個月收支", "淨資產走勢")
    }

    @Test
    fun theChartsUnderTheDarkSchemeDrawTheSameTexts() {
        show(chartItems(), dark = true)

        compose.assertShownInOrder("分類收支佔比", "餐飲", "NT$ 3,000", "37.0%", "近 12 個月收支", "淨資產走勢")
    }

    // ---- colours ----

    private fun drawn(): Bitmap {
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        return bitmap
    }

    private fun assertBarColours(dark: Boolean) {
        show(chartItems(), dark = dark)
        val scheme = tealFinanceColorScheme(dark)
        val extra = tealFinanceExtraColors(dark)
        val income = compose.onNode(hasClickAction() and hasContentDescription("2026/10 收入 NT$ 50,330")).fetchSemanticsNode().boundsInRoot
        val expense = compose.onNode(hasClickAction() and hasContentDescription("2026/10 支出 NT$ 3,640")).fetchSemanticsNode().boundsInRoot
        val bitmap = drawn()

        // The income bar stands at the right end of the left half of the slot, the expense bar at the left end of the right half (the density is 1).
        assertEquals(extra.success.toArgb(), bitmap.getPixel((income.right - 1f - 4f).toInt(), (income.bottom - 3f).toInt()), "the income bar, dark=$dark")
        assertEquals(scheme.error.toArgb(), bitmap.getPixel((expense.left + 1f + 4f).toInt(), (expense.bottom - 1f).toInt()), "the expense bar, dark=$dark")
        // The income bar of the month is the highest bar (110 high), the expense bar is 8 high: 20 above the baseline only the income bar stands.
        assertEquals(extra.success.toArgb(), bitmap.getPixel((income.right - 1f - 4f).toInt(), (income.bottom - 100f).toInt()), "the income bar is 110 high, dark=$dark")
        assertNotEquals(scheme.error.toArgb(), bitmap.getPixel((expense.left + 1f + 4f).toInt(), (expense.bottom - 20f).toInt()), "the expense bar is 8 high, dark=$dark")
    }

    @Test
    fun theBarsAreSuccessGreenForIncomeAndDangerRedForExpenseUnderTheLightScheme() = assertBarColours(dark = false)

    @Test
    fun theBarsAreSuccessGreenForIncomeAndDangerRedForExpenseUnderTheDarkScheme() = assertBarColours(dark = true)

    private fun assertRingFirstBlock(type: ChartType, dark: Boolean, expected: (ColorScheme, TealFinanceExtraColors) -> Color) {
        show(chartItems(type = type), dark = dark)
        val scheme = tealFinanceColorScheme(dark)
        val extra = tealFinanceExtraColors(dark)
        val ring = compose.onNode(hasContentDescription("分類收支佔比")).fetchSemanticsNode().boundsInRoot
        val radius = ring.width / 2f
        val angle = 12.0 * PI / 180.0
        val x = ring.center.x + (radius - 14f) * sin(angle).toFloat()
        val y = ring.center.y - (radius - 14f) * cos(angle).toFloat()

        val pixel = drawn().getPixel(x.toInt(), y.toInt())

        assertEquals(expected(scheme, extra).toArgb(), pixel, "the first block of the $type ring, dark=$dark")
    }

    @Test
    fun theFirstBlockOfTheExpenseRingIsThePrimaryColourUnderTheLightScheme() {
        assertRingFirstBlock(ChartType.EXPENSE, dark = false) { scheme, _ -> scheme.primary }
    }

    @Test
    fun theFirstBlockOfTheExpenseRingIsThePrimaryColourUnderTheDarkScheme() {
        assertRingFirstBlock(ChartType.EXPENSE, dark = true) { scheme, _ -> scheme.primary }
    }

    @Test
    fun theFirstBlockOfTheIncomeRingIsTheSuccessColour() {
        assertRingFirstBlock(ChartType.INCOME, dark = false) { _, extra -> extra.success }
    }

    @Test
    fun aSelectedLegendRowIsFilledWithTheBorderColourOfTheTheme() {
        show(chartItems())
        compose.onNode(hasClickAction() and hasText("餐飲")).performClick()
        compose.waitForIdle()
        val scheme = tealFinanceColorScheme(false)
        val row = compose.onNode(hasClickAction() and hasText("餐飲")).fetchSemanticsNode().boundsInRoot

        val pixel = drawn().getPixel((row.left + 2f).toInt(), (row.top + row.height / 2f).toInt())

        assertEquals(scheme.outlineVariant.compositeOver(scheme.surface).toArgb(), pixel)
    }

    // ---- the fill of the cards: the surface colour of the theme (style.json: light #FFFFFF, dark #18211F) ----

    /**
     * Draws [items] under the scheme and reads the pixel inside the card, 20 right of the page (the card starts at 16 and has a border of 1), at
     * the height of the first text [texts] of the card. Only the fill of the card colours this pixel; each text starts right of it.
     */
    private fun assertCardFill(dark: Boolean, items: List<MonthPageItem>, vararg texts: String) {
        show(items, dark = dark)
        val surface = if (dark) Color(0xFF18211F) else Color(0xFFFFFFFF)
        val schemeName = if (dark) "dark" else "light"
        val bitmap = drawn()
        texts.forEach { text ->
            val box = compose.onAllNodes(hasText(text), useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
            assertTrue(box.left > 24f, "the text [$text] starts right of the pixel that is read: ${box.left}")
            val y = ((box.top + box.bottom) / 2f).toInt()
            assertEquals(surface.toArgb(), bitmap.getPixel(20, y), "the fill of the card of [$text] under the $schemeName scheme")
        }
    }

    private val noRecordsList = { listItems(MonthFrames.listPage.copy(content = MonthlyState("2026/10", emptyList(), emptyList(), emptyList()))) }
    private val listLoading = { monthPageItems(MonthFrames.switch(MonthlyView.LIST, mapOf(MonthlyView.LIST to 1)), MonthFrames.listPage, MonthFrames.noChartsPage) }

    @Test
    fun theTableCardAndTheRecordCardOfTheListUnderTheLightSchemeAreFilledWithTheSurfaceOfStyleJson() =
        assertCardFill(false, listItems(), "分類", "活存甲 → 信用卡丁", "NT$ 800")

    @Test
    fun theTableCardAndTheRecordCardOfTheListUnderTheDarkSchemeAreFilledWithTheSurfaceOfStyleJson() =
        assertCardFill(true, listItems(), "分類", "活存甲 → 信用卡丁", "NT$ 800")

    @Test
    fun theNoDataCardOfTheListUnderTheLightSchemeIsFilledWithTheSurfaceOfStyleJson() = assertCardFill(false, noRecordsList(), "本月無資料")

    @Test
    fun theNoDataCardOfTheListUnderTheDarkSchemeIsFilledWithTheSurfaceOfStyleJson() = assertCardFill(true, noRecordsList(), "本月無資料")

    @Test
    fun theLoadingCardsOfTheListUnderTheLightSchemeAreFilledWithTheSurfaceOfStyleJson() = assertCardFill(false, listLoading(), "分類月度合計", "紀錄清單")

    @Test
    fun theLoadingCardsOfTheListUnderTheDarkSchemeAreFilledWithTheSurfaceOfStyleJson() = assertCardFill(true, listLoading(), "分類月度合計", "紀錄清單")

    @Test
    fun theThreeCardsOfTheExpenseChartsUnderTheLightSchemeAreFilledWithTheSurfaceOfStyleJson() =
        assertCardFill(false, chartItems(), "分類收支佔比", "近 12 個月收支", "淨資產走勢")

    @Test
    fun theThreeCardsOfTheExpenseChartsUnderTheDarkSchemeAreFilledWithTheSurfaceOfStyleJson() =
        assertCardFill(true, chartItems(), "分類收支佔比", "近 12 個月收支", "淨資產走勢")

    @Test
    fun theThreeCardsOfTheIncomeChartsUnderTheLightSchemeAreFilledWithTheSurfaceOfStyleJson() =
        assertCardFill(false, chartItems(type = ChartType.INCOME), "分類收支佔比", "近 12 個月收支", "淨資產走勢")

    @Test
    fun theThreeCardsOfTheIncomeChartsUnderTheDarkSchemeAreFilledWithTheSurfaceOfStyleJson() =
        assertCardFill(true, chartItems(type = ChartType.INCOME), "分類收支佔比", "近 12 個月收支", "淨資產走勢")

    @Test
    fun theThreeCardsOfTheChartsWithNoDataUnderTheLightSchemeAreFilledWithTheSurfaceOfStyleJson() =
        assertCardFill(false, chartItems(charts = MonthFrames.emptyCharts), "分類收支佔比", "近 12 個月收支", "淨資產走勢")

    @Test
    fun theThreeCardsOfTheChartsWithNoDataUnderTheDarkSchemeAreFilledWithTheSurfaceOfStyleJson() =
        assertCardFill(true, chartItems(charts = MonthFrames.emptyCharts), "分類收支佔比", "近 12 個月收支", "淨資產走勢")

    @Test
    fun theThreeLoadingCardsOfTheChartsUnderTheLightSchemeAreFilledWithTheSurfaceOfStyleJson() =
        assertCardFill(false, chartsLoading, "分類收支佔比", "近 12 個月收支", "淨資產走勢")

    @Test
    fun theThreeLoadingCardsOfTheChartsUnderTheDarkSchemeAreFilledWithTheSurfaceOfStyleJson() =
        assertCardFill(true, chartsLoading, "分類收支佔比", "近 12 個月收支", "淨資產走勢")
}

/** A record repository that fails the read of all records while [failing] is true (a broken file). */
private class FailingReadRecords(private val inner: com.accountingapp.domain.transaction.TransactionRepository) : com.accountingapp.domain.transaction.TransactionRepository {
    var failing = false

    private fun check() {
        if (failing) throw IllegalStateException("read failed")
    }

    override fun get(id: String) = inner.get(id)
    override fun getAll(): List<com.accountingapp.domain.transaction.Transaction> = inner.getAll().also { check() }
    override fun getAllWithItems(): List<com.accountingapp.domain.transaction.Transaction> = inner.getAllWithItems().also { check() }
    override fun save(transaction: com.accountingapp.domain.transaction.Transaction) = inner.save(transaction)
    override fun delete(id: String) = inner.delete(id)
}

/**
 * The state holder of the month page with the switch 清單 / 圖表 (月度檢視-月份清單.md 篩選: 檢視; 情境: 載入與切換月份, 查詢失敗, 點擊紀錄列; 圖表 情境).
 * [MonthlyViewSession] is what the screen forwards to, so each decision here is the one that the screen runs. The records are added by the real
 * services over in-memory repositories.
 */
class MonthlyStage4SessionTest {
    private val today = com.accountingapp.domain.CalendarDate(2026, 11, 21)
    private val november = YearMonth(2026, 11)
    private val october = YearMonth(2026, 10)
    private val september = YearMonth(2026, 9)
    private val accountRepo = com.accountingapp.domain.account.InMemoryAccountRepository()
    private val categoryRepo = com.accountingapp.domain.category.InMemoryCategoryRepository()
    private val transactionRepo = FailingReadRecords(com.accountingapp.domain.transaction.InMemoryTransactionRepository())
    private val storeRepo = com.accountingapp.domain.store.InMemoryStoreRepository()
    private val cardRepo = com.accountingapp.domain.card.InMemoryCardRepository()
    private val paymentRepo = com.accountingapp.domain.card.InMemoryCardPaymentRepository()
    private val pointsRepo = com.accountingapp.domain.points.InMemoryPointsRecordRepository()
    private val categories = com.accountingapp.domain.category.CategoryService(categoryRepo).also { it.ensureFixedCategories() }
    private val food = categories.add(com.accountingapp.domain.category.CategoryType.EXPENSE, "餐飲")
    private val checking = com.accountingapp.domain.account.AccountService(accountRepo, pointsRepo, cardRepo)
        .create("活存甲", com.accountingapp.domain.account.AccountType.CURRENT, 10_000)
    private val card = com.accountingapp.domain.card.CardService(cardRepo, accountRepo).create(
        com.accountingapp.domain.card.CardDraft(
            "信用卡丁", checking.id, rewardRate = com.accountingapp.domain.card.RewardRate.parse("1"), rewardAccountId = checking.id,
        ),
    )
    private val transactions = com.accountingapp.domain.transaction.TransactionService(
        transactionRepo, accountRepo, categoryRepo, stores = storeRepo, cards = cardRepo, payments = paymentRepo, pointsRecords = pointsRepo,
    )
    private val payments = com.accountingapp.domain.card.CardPaymentService(paymentRepo, cardRepo, accountRepo, records = transactionRepo)
    private val keeper = MonthlyPageKeeper()
    private val messages = mutableListOf<Pair<String, Boolean>>()
    private var databaseOpens = true
    private var modelsCreated = 0
    private var listReads = 0
    private var chartsReads = 0
    private var listGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    private var chartsGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /** The gates of the next reads of the charts, one for each read in the order of the starts; a read with no gate left runs at once. */
    private val chartsGates = ArrayDeque<kotlinx.coroutines.CompletableDeferred<Unit>>()

    private fun spend(month: YearMonth, day: Int, amount: Long) = transactions.add(
        com.accountingapp.domain.transaction.TransactionDraft(
            com.accountingapp.domain.transaction.TransactionType.EXPENSE, com.accountingapp.domain.CalendarDate(month.year, month.month, day), amount,
            checking.id, categoryId = food.id,
        ),
    )

    private fun spendByCard(month: YearMonth, day: Int, amount: Long) = transactions.add(
        com.accountingapp.domain.transaction.TransactionDraft(
            com.accountingapp.domain.transaction.TransactionType.EXPENSE, com.accountingapp.domain.CalendarDate(month.year, month.month, day), amount,
            checking.id, categoryId = food.id, cardId = card.id,
        ),
    )

    private fun pay(month: YearMonth, day: Int, amount: Long) =
        payments.add(card.id, com.accountingapp.domain.card.CardPaymentDraft(amount, com.accountingapp.domain.CalendarDate(month.year, month.month, day), checking.id))

    private fun session(reloadKey: Int = 0) = MonthlyViewSession(
        keeper = keeper,
        today = { today },
        createModels = {
            check(databaseOpens) { "database cannot open" }
            modelsCreated++
            MonthlyModels(
                monthlyPageModel(
                    com.accountingapp.domain.monthly.MonthlyService(transactionRepo, categoryRepo, accountRepo, storeRepo, cards = cardRepo, payments = paymentRepo),
                    today = { today },
                ),
                com.accountingapp.presentation.MonthlyChartsPageModel(
                    com.accountingapp.presentation.MonthlyChartsViewModel(
                        com.accountingapp.domain.monthly.MonthlyChartsService(transactionRepo, categoryRepo, accountRepo, cardRepo, paymentRepo, pointsRepo),
                    ),
                    today.yearMonth,
                ),
            )
        },
        readList = {
            listReads++
            listGate?.await()
            it.read()
        },
        readCharts = { charts, month, ticket ->
            chartsReads++
            chartsGate?.await()
            chartsGates.removeFirstOrNull()?.await()
            charts.load(month, ticket)
        },
        onMessage = { text, error -> messages += text to error },
        reloadKey = reloadKey,
    )

    private fun keys(session: MonthlyViewSession) = session.items.map { it.key }

    private suspend fun untilTrue(condition: () -> Boolean) {
        var turns = 0
        while (!condition()) {
            kotlinx.coroutines.yield()
            check(++turns < 1_000) { "the condition did not come" }
        }
    }

    // ---- entry ----

    @Test
    fun theEntryOpensTheListOnTheCurrentMonthOfTheDeviceAndReadsIt() {
        spend(november, 3, 120)
        val session = session()

        kotlinx.coroutines.runBlocking { session.enter(returning = false) }

        assertEquals(MonthlyView.LIST, session.switch.view)
        assertEquals(november, session.switch.month)
        assertEquals(emptyMap(), session.switch.loads)
        assertEquals(listOf("filter", "table-EXPENSE"), keys(session).take(2))
        assertEquals(1, session.listPage.content!!.records.size)
        assertEquals(emptyList(), messages)
        assertEquals(1, listReads)
        assertEquals(0, chartsReads)
    }

    @Test
    fun beforeTheEntryTheListAreaIsTheLoadingCardsOfTheCurrentMonth() {
        val session = session()

        assertEquals(listOf("filter", "skeleton-list"), keys(session))
        assertEquals("2026/11", (session.items.first() as MonthPageItem.Filter).monthText)
    }

    @Test
    fun theListDrawsLoadingWhileItsFirstReadRunsAndThenTheRows() {
        spend(november, 3, 120)
        listGate = kotlinx.coroutines.CompletableDeferred()
        val session = session()

        kotlinx.coroutines.runBlocking {
            val entering = launch { session.enter(returning = false) }
            untilTrue { listReads == 1 }
            assertEquals(listOf("filter", "skeleton-list"), keys(session))
            listGate!!.complete(Unit)
            entering.join()
        }

        assertEquals("table-EXPENSE", keys(session)[1])
    }

    // ---- 篩選: 檢視 ----

    @Test
    fun switchingToTheChartsKeepsTheMonthAndShowsLoadingOfTheChartAreaFirst() {
        spend(october, 15, 80)
        chartsGate = kotlinx.coroutines.CompletableDeferred()
        val session = session()

        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.previous(returning = false)
            val switching = launch { session.selectView(MonthlyView.CHARTS, returning = false) }
            untilTrue { chartsReads == 1 }

            assertEquals(MonthlyView.CHARTS, session.switch.view)
            assertEquals(october, session.switch.month)
            assertEquals(listOf("filter", "skeleton-charts"), keys(session))
            assertEquals("2026/10", (session.items.first() as MonthPageItem.Filter).monthText)

            chartsGate!!.complete(Unit)
            switching.join()
        }

        assertEquals(listOf("filter", "ring", "bars", "line"), keys(session))
        assertEquals(october, session.switch.month)
        assertEquals(emptyMap(), session.switch.loads)
        assertEquals(october, session.charts.month)
    }

    @Test
    fun theChartsShowTheFiguresOfTheMonthOfTheSwitch() {
        spend(october, 15, 80)
        val session = session()

        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.previous(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
        }

        val ring = session.items[1] as MonthPageItem.RingCard
        assertEquals(listOf("餐飲"), ring.ring.blocks.map { it.name })
        assertEquals(listOf("NT$ 80"), ring.ring.blocks.map { it.amountText })
    }

    @Test
    fun theViewThatIsShownIsNotReadAgainWhenItsOptionIsSelectedAgain() {
        val session = session()

        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.selectView(MonthlyView.LIST, returning = false)
        }

        assertEquals(1, listReads)
        assertEquals(0, chartsReads)
    }

    @Test
    fun aMonthSwitchOnTheChartsReadsOnlyTheChartsAndAMonthSwitchOnTheListReadsOnlyTheList() {
        val session = session()

        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            assertEquals(1 to 0, listReads to chartsReads)
            session.previous(returning = false)
            assertEquals(2 to 0, listReads to chartsReads)
            session.selectView(MonthlyView.CHARTS, returning = false)
            assertEquals(2 to 1, listReads to chartsReads)
            session.previous(returning = false)
            assertEquals(2 to 2, listReads to chartsReads)
        }

        assertEquals(september, session.switch.month)
        assertEquals(september, session.charts.month)
    }

    @Test
    fun aStepToTheNextMonthMovesTheShownViewOnAndReadsOnlyThatView() {
        val session = session()

        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.next(returning = false)
            assertEquals(YearMonth(2026, 12), session.switch.month)
            assertEquals(YearMonth(2026, 12), session.listPage.month)
            assertEquals(2 to 0, listReads to chartsReads)
            session.selectView(MonthlyView.CHARTS, returning = false)
            session.next(returning = false)
            assertEquals(YearMonth(2027, 1), session.switch.month)
            assertEquals(YearMonth(2027, 1), session.charts.month)
            assertEquals(2 to 2, listReads to chartsReads)
        }
    }

    @Test
    fun theListShowsTheMonthOfTheChartsWhenTheViewGoesBackToIt() {
        spend(september, 5, 70)
        val session = session()

        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
            session.previous(returning = false)
            session.previous(returning = false)
            session.selectView(MonthlyView.LIST, returning = false)
        }

        assertEquals(MonthlyView.LIST, session.switch.view)
        assertEquals(september, session.switch.month)
        assertEquals(september, session.listPage.month)
        assertEquals(1, session.listPage.content!!.records.size)
        assertEquals("table-EXPENSE", keys(session)[1])
    }

    @Test
    fun theLoadThatStillRunsForTheViewThatIsHiddenIsNotStartedAgainByASwitchOfTheView() {
        spend(november, 3, 120)
        listGate = kotlinx.coroutines.CompletableDeferred()
        val session = session()

        kotlinx.coroutines.runBlocking {
            val entering = launch { session.enter(returning = false) }
            untilTrue { listReads == 1 }
            // A list load that is started a second time waits for the gate again: the timeout ends the test with a failure instead of a hang.
            kotlinx.coroutines.withTimeout(5_000) { session.selectView(MonthlyView.CHARTS, returning = false) }

            assertEquals(1, listReads, "the list load that runs is not started a second time")
            assertEquals(1, chartsReads)

            listGate!!.complete(Unit)
            entering.join()
        }

        assertEquals(1, listReads)
        assertEquals(emptyMap(), session.switch.loads)
    }

    @Test
    fun theListViewWhoseReadIsHeldShowsLoadingAfterTheReturnFromTheChartsEvenThoughItHeldRows() {
        spend(november, 3, 120)
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
            listGate = kotlinx.coroutines.CompletableDeferred()
            val back = launch { session.selectView(MonthlyView.LIST, returning = false) }
            untilTrue { listReads == 2 }

            assertEquals(listOf("filter", "skeleton-list"), keys(session))

            listGate!!.complete(Unit)
            back.join()
        }

        assertEquals("table-EXPENSE", keys(session)[1])
    }

    // ---- 圖表: 類型切換 ----

    @Test
    fun theTypeOfTheRingIsExpenseAtFirstChangesWithoutAReadAndStaysAfterAMonthSwitch() {
        spend(october, 15, 80)
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
        }
        assertEquals(ChartType.EXPENSE, session.charts.type)
        val reads = chartsReads

        session.selectType(ChartType.INCOME)

        assertEquals(ChartType.INCOME, session.charts.type)
        assertEquals(reads, chartsReads)
        assertEquals(ChartType.INCOME, (session.items[1] as MonthPageItem.RingCard).type)
        kotlinx.coroutines.runBlocking { session.previous(returning = false) }
        assertEquals(ChartType.INCOME, session.charts.type)
        assertEquals(ChartType.INCOME, (session.items[1] as MonthPageItem.RingCard).type)
    }

    // ---- 情境: 查詢失敗 ----

    @Test
    fun aFailedChartsLoadAfterAGoodOneKeepsTheChartsGivesTheMessageOnceAndTheSwitchGoesBackToTheLastGoodMonth() {
        spend(october, 15, 80)
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.previous(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
            transactionRepo.failing = true
            session.previous(returning = false)
        }

        assertEquals(listOf("filter", "ring", "bars", "line"), keys(session))
        assertEquals(october, session.switch.month)
        assertEquals(october, session.charts.month)
        assertEquals(listOf("查詢失敗，請重新操作。" to true), messages)
        assertEquals(emptyMap(), session.switch.loads)
    }

    @Test
    fun aSecondFailureWithTheSameTextShowsTheMessageAgain() {
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
            transactionRepo.failing = true
            session.previous(returning = false)
            session.previous(returning = false)
        }

        assertEquals(2, messages.size)
        assertEquals(setOf("查詢失敗，請重新操作。" to true), messages.toSet())
    }

    @Test
    fun theFailureOfTheNewerLoadIsGivenOnceEvenWhenTheOlderLoadEndsAfterItWithTheSameState() {
        val session = session()
        val older = kotlinx.coroutines.CompletableDeferred<Unit>()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
            transactionRepo.failing = true
            chartsGates.addLast(older)
            val first = launch { session.previous(returning = false) }
            untilTrue { chartsReads == 2 }
            val second = launch { session.previous(returning = false) }
            second.join()
            older.complete(Unit)
            first.join()
        }

        assertEquals(listOf("查詢失敗，請重新操作。" to true), messages)
        assertEquals(emptyMap(), session.switch.loads)
        assertEquals(november, session.switch.month)
    }

    @Test
    fun theFirstChartsLoadThatFailsShowsNoChartTheMessageAndTheMonthThatWasAskedFor() {
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            transactionRepo.failing = true
            session.selectView(MonthlyView.CHARTS, returning = false)
        }

        assertEquals(listOf("filter"), keys(session))
        assertEquals(november, session.switch.month)
        assertEquals(listOf("查詢失敗，請重新操作。" to true), messages)
        assertEquals(emptyMap(), session.switch.loads)
    }

    @Test
    fun aMonthSwitchAfterAFirstChartsFailureRetriesAndShowsTheChartsWithoutAMessage() {
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            transactionRepo.failing = true
            session.selectView(MonthlyView.CHARTS, returning = false)
            transactionRepo.failing = false
            session.previous(returning = false)
        }

        assertEquals(listOf("filter", "ring", "bars", "line"), keys(session))
        assertEquals(october, session.switch.month)
        assertEquals(1, messages.size)
    }

    @Test
    fun theFirstListReadThatFailsShowsOnlyTheFilterTheMessageAndTheCurrentMonth() {
        transactionRepo.failing = true
        val session = session()

        kotlinx.coroutines.runBlocking { session.enter(returning = false) }

        assertEquals(listOf("filter"), keys(session))
        assertEquals(november, session.switch.month)
        assertEquals(listOf("查詢失敗，請重新操作。" to true), messages)
        assertEquals(emptyMap(), session.switch.loads)
    }

    @Test
    fun aFailedListReadAfterAGoodOneKeepsTheRowsAndTheSwitchGoesBackToTheLastGoodMonth() {
        spend(november, 3, 120)
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            transactionRepo.failing = true
            session.previous(returning = false)
        }

        assertEquals(november, session.switch.month)
        assertEquals("table-EXPENSE", keys(session)[1])
        assertEquals(listOf("查詢失敗，請重新操作。" to true), messages)
    }

    @Test
    fun aDatabaseThatCannotOpenGivesTheFilterAndTheMessageAndAStepAfterwardsTriesTheEntryAgain() {
        databaseOpens = false
        val session = session()
        kotlinx.coroutines.runBlocking { session.enter(returning = false) }
        assertEquals(listOf("filter"), keys(session))
        assertEquals(listOf("查詢失敗，請重新操作。" to true), messages)
        assertEquals(emptyMap(), session.switch.loads)

        databaseOpens = true
        kotlinx.coroutines.runBlocking { session.previous(returning = false) }

        assertEquals(1, modelsCreated)
        assertEquals(october, session.switch.month)
        assertEquals(listOf("filter", "empty"), keys(session))
        assertEquals(1, messages.size)
    }

    @Test
    fun aDatabaseThatCannotOpenWhileTheChartsAreAskedForGivesTheMessageAndNoLoadStaysOpen() {
        databaseOpens = false
        val session = session()

        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
        }

        assertEquals(listOf("filter"), keys(session))
        assertEquals(emptyMap(), session.switch.loads)
        assertEquals(MonthlyView.CHARTS, session.switch.view)
    }

    @Test
    fun anErrorOutsideTheModelDuringAChartsReadGivesTheMessageAndEndsTheLoading() {
        val session = MonthlyViewSession(
            keeper = keeper, today = { today },
            createModels = {
                MonthlyModels(
                    monthlyPageModel(com.accountingapp.domain.monthly.MonthlyService(transactionRepo, categoryRepo, accountRepo, storeRepo), today = { today }),
                    com.accountingapp.presentation.MonthlyChartsPageModel(
                        com.accountingapp.presentation.MonthlyChartsViewModel(
                            com.accountingapp.domain.monthly.MonthlyChartsService(transactionRepo, categoryRepo, accountRepo, cardRepo, paymentRepo, pointsRepo),
                        ),
                        today.yearMonth,
                    ),
                )
            },
            readList = { it.read() },
            readCharts = { _, _, _ -> throw IllegalStateException("the database closed") },
            onMessage = { text, error -> messages += text to error },
            reloadKey = 0,
        )

        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
        }

        assertEquals(listOf("查詢失敗，請重新操作。" to true), messages)
        assertEquals(emptyMap(), session.switch.loads)
        assertEquals(november, session.switch.month)
    }

    @Test
    fun aCancelledChartsReadShowsNoMessageAndStaysLoading() {
        val session = session()
        chartsGate = kotlinx.coroutines.CompletableDeferred()

        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            val switching = launch { session.selectView(MonthlyView.CHARTS, returning = false) }
            untilTrue { chartsReads == 1 }
            switching.cancel()
            switching.join()
        }

        assertEquals(emptyList(), messages)
        assertEquals(listOf("filter", "skeleton-charts"), keys(session))
    }

    // ---- 情境: 點擊紀錄列 ----

    @Test
    fun aTapOnARecordRowOpensTheRecordAndReturnsToTheMonthInView() {
        val record = spend(october, 15, 80)
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.previous(returning = false)
        }

        assertEquals(com.accountingapp.presentation.MonthTap.OpenRecord(record.id, october), session.tap(record.id))
    }

    @Test
    fun aTapOnAPaymentRowOpensThePaymentEditAndReturnsToTheMonthInView() {
        spendByCard(october, 5, 800)
        val payment = pay(october, 20, 2_000)
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.previous(returning = false)
        }

        assertEquals(com.accountingapp.presentation.MonthTap.OpenPayment(payment.id, october), session.tap(payment.id))
    }

    @Test
    fun aTapOnACashRewardRowGivesTheMessageAndOpensNothingAndASecondTapGivesItAgain() {
        spendByCard(october, 5, 800)
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.previous(returning = false)
        }
        val reward = session.listPage.content!!.records.first { it.isCashReward }

        val first = session.tap(reward.id) as com.accountingapp.presentation.MonthTap.Message
        val second = session.tap(reward.id) as com.accountingapp.presentation.MonthTap.Message

        assertEquals("此筆為信用卡回饋，請至消費紀錄修改。", first.message.text)
        assertFalse(first.message.isError)
        assertNotEquals(first.message.serial, second.message.serial)
        assertEquals(october, session.switch.month)
    }

    @Test
    fun aTapOnARowStartsNothingWhileTheChartsViewIsShown() {
        val record = spend(november, 3, 120)
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
        }

        assertEquals(com.accountingapp.presentation.MonthTap.Ignored, session.tap(record.id))
    }

    @Test
    fun aTapOnARowStartsNothingForARowThatIsNotInTheList() {
        val session = session()
        kotlinx.coroutines.runBlocking { session.enter(returning = false) }

        assertEquals(com.accountingapp.presentation.MonthTap.Ignored, session.tap("missing"))
    }

    @Test
    fun aTapBeforeTheEntryWorkedStartsNothing() {
        assertEquals(com.accountingapp.presentation.MonthTap.Ignored, session().tap("a"))
    }

    @Test
    fun aTapWhileTheListLoadsStartsNothing() {
        val record = spend(november, 3, 120)
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            listGate = kotlinx.coroutines.CompletableDeferred()
            val moving = launch { session.previous(returning = false) }
            untilTrue { listReads == 2 }

            assertEquals(com.accountingapp.presentation.MonthTap.Ignored, session.tap(record.id))

            listGate!!.complete(Unit)
            moving.join()
        }
    }

    // ---- the return from the edit ----

    @Test
    fun theReturnFromTheEditReadsTheMonthThatWasSelectedAndKeepsTheModels() {
        spend(october, 15, 80)
        val first = session()
        kotlinx.coroutines.runBlocking {
            first.enter(returning = false)
            first.previous(returning = false)
        }

        val back = session()
        kotlinx.coroutines.runBlocking { back.enter(returning = true) }

        assertEquals(MonthlyView.LIST, back.switch.view)
        assertEquals(october, back.switch.month)
        assertEquals("table-EXPENSE", keys(back)[1])
        assertEquals(1, modelsCreated)
    }

    @Test
    fun anEntryThatIsNotTheReturnOpensTheListOnTheCurrentMonthAndForgetsTheChartsOfTheEarlierVisit() {
        spend(october, 15, 80)
        val first = session()
        kotlinx.coroutines.runBlocking {
            first.enter(returning = false)
            first.previous(returning = false)
            first.selectView(MonthlyView.CHARTS, returning = false)
            first.selectType(ChartType.INCOME)
        }

        val again = session()
        kotlinx.coroutines.runBlocking { again.enter(returning = false) }

        assertEquals(MonthlyView.LIST, again.switch.view)
        assertEquals(november, again.switch.month)
        assertEquals(ChartType.EXPENSE, again.charts.type)
        assertEquals(null, again.charts.content)
    }

    @Test
    fun aLaterReloadKeyReadsOnlyTheViewThatIsShownAndTheFirstKeyEntersThePage() {
        val session = session(reloadKey = 7)
        kotlinx.coroutines.runBlocking {
            session.onReloadKey(7, returning = false)
            assertEquals(1 to 0, listReads to chartsReads)
            session.onReloadKey(7, returning = false)
            assertEquals(1 to 0, listReads to chartsReads)
            session.onReloadKey(8, returning = false)
            assertEquals(2 to 0, listReads to chartsReads)
            session.selectView(MonthlyView.CHARTS, returning = false)
            session.onReloadKey(9, returning = false)
            assertEquals(2 to 2, listReads to chartsReads)
        }
    }

    @Test
    fun aReloadReadsTheNewRecordsOfTheMonthInView() {
        spend(november, 3, 120)
        val session = session()
        kotlinx.coroutines.runBlocking { session.enter(returning = false) }
        assertEquals(1, session.listPage.content!!.records.size)

        spend(november, 4, 30)
        kotlinx.coroutines.runBlocking { session.onReloadKey(1, returning = false) }

        assertEquals(2, session.listPage.content!!.records.size)
    }

    @Test
    fun aReloadOfTheChartsViewReadsTheChangedFigures() {
        spend(november, 3, 120)
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            session.selectView(MonthlyView.CHARTS, returning = false)
        }
        assertEquals("NT$ 120", (session.items[1] as MonthPageItem.RingCard).ring.blocks.single().amountText)

        spend(november, 4, 30)
        kotlinx.coroutines.runBlocking { session.onReloadKey(1, returning = false) }

        assertEquals(listOf("NT$ 150"), (session.items[1] as MonthPageItem.RingCard).ring.blocks.map { it.amountText })
    }

    @Test
    fun twoMonthSwitchesInARowShowTheLastMonthWhateverTheOrderOfTheEnds() {
        val session = session()
        kotlinx.coroutines.runBlocking {
            session.enter(returning = false)
            listGate = kotlinx.coroutines.CompletableDeferred()
            val first = launch { session.previous(returning = false) }
            untilTrue { listReads == 2 }
            val second = launch { session.previous(returning = false) }
            untilTrue { listReads == 3 }
            listGate!!.complete(Unit)
            first.join()
            second.join()
        }

        assertEquals(september, session.switch.month)
        assertEquals(september, session.listPage.month)
        assertEquals(emptyMap(), session.switch.loads)
        assertEquals(listOf("filter", "empty"), keys(session))
    }
}

/**
 * The stage-4 month page in the whole app, over the real database (月度檢視-月份清單.md 篩選, 紀錄清單, 情境, 圖表; 月度檢視.md 頁面). The records are saved
 * with the services of the app; the page is opened with taps on the bottom bar, as the user does.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MonthlyStage4AppTest : ReconciliationCatchUpScreenTest() {
    private fun seed(block: (com.accountingapp.data.AccountingServices) -> Unit) = kotlinx.coroutines.runBlocking { app.db(block) }

    private fun waitAfterIdle(text: String) = compose.waitUntilAfterIdle(WAIT_MS) { shows(text) }

    private lateinit var cashId: String
    private lateinit var cardId: String
    private lateinit var paymentIdOfLastMonth: String

    private fun date(month: YearMonth, day: Int) = com.accountingapp.domain.CalendarDate(month.year, month.month, day)

    /** 活存甲 and 現金乙, a card 信用卡丁 with a reward of 1 %, a card expense of 800 (reward 8), a transfer of 3,000 with the fee 15, and a payment of 2,000, all today; a payment of 700 in the last month. */
    private fun seedTheFrame() = seed { s ->
        accountId = s.accounts.create("活存甲", com.accountingapp.domain.account.AccountType.CURRENT, 10_000).id
        cashId = s.accounts.create("現金乙", com.accountingapp.domain.account.AccountType.CASH, 2_000).id
        cardId = s.cards.create(
            com.accountingapp.domain.card.CardDraft("信用卡丁", accountId, rewardRate = com.accountingapp.domain.card.RewardRate.parse("1"), rewardAccountId = accountId),
        ).id
        val dinner = s.categories.list(CategoryType.EXPENSE).first { it.name == "餐飲" }
        s.transactions.add(TransactionDraft(TransactionType.EXPENSE, today, 800, accountId, categoryId = dinner.id, cardId = cardId))
        s.transactions.add(TransactionDraft(TransactionType.TRANSFER, today, 3_000, accountId, toAccountId = cashId, fee = 15))
        s.cardPayments.add(cardId, com.accountingapp.domain.card.CardPaymentDraft(2_000, today, accountId))
        paymentIdOfLastMonth = s.cardPayments.add(cardId, com.accountingapp.domain.card.CardPaymentDraft(700, date(lastMonth, 10), accountId)).id
    }

    private fun openTheMonthPage(dark: Boolean = false) {
        compose.setContent { AccountingAppTheme(dark = dark) { AppRoot(app) } }
        waitForText("新增紀錄")
        tap("月份")
        waitForText("月份清單")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }
    }

    private val monthText = "%d/%02d".format(today.year, today.month)
    private val lastMonthPageText = "%d/%02d".format(lastMonth.year, lastMonth.month)

    @Test
    fun theFirstOpenShowsTheListOfTheCurrentMonthWithTheRowsOfTheFrame() {
        seedTheFrame()

        openTheMonthPage()

        compose.assertShownInOrder("月份清單", "支出", "分類", "金額", "餐飲", "800", "手續費", "15", "合計", "815", "收入", "信用卡回饋", "8", "紀錄清單")
        val texts = compose.shownTexts()
        listOf(monthText, "清單", "圖表").forEach { assertTrue(it in texts, "the filter text [$it]. Texts: $texts") }
        listOf("繳款", "活存甲 → 信用卡丁", "NT$ 2,000", "轉帳", "活存甲 → 現金乙", "NT$ 3,000", "手續費 NT$ 15", "信用卡丁", "NT$ 800").forEach {
            assertTrue(it in texts, "the text [$it] of the frame. Texts: $texts")
        }
        assertFalse("Loading…" in texts)
    }

    @Test
    fun aTapOnAPaymentRowOpensThePaymentEditAndTheReturnShowsTheSameMonthAgain() {
        seedTheFrame()
        openTheMonthPage()
        tap("上個月")
        waitAfterIdle("活存甲 → 信用卡丁")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }
        assertTrue(lastMonthPageText in compose.shownTexts())

        tap("活存甲 → 信用卡丁")
        waitAfterIdle("編輯繳款")

        assertFalse("紀錄清單" in compose.shownTexts(), "the page is the payment edit. Texts: ${compose.shownTexts()}")

        waitAfterIdle("取消")
        tap("取消")
        waitAfterIdle("紀錄清單")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        assertTrue(lastMonthPageText in compose.shownTexts(), "the month that was selected shows again. Texts: ${compose.shownTexts()}")
        assertTrue("NT$ 700" in compose.shownTexts(), "the payment of that month shows. Texts: ${compose.shownTexts()}")
        // The return goes to the month list directly, not through the page of a card (a missing card would leave that page with a message).
        compose.assertNotShown("查詢失敗，請重新操作。")
    }

    @Test
    fun aTapOnACashRewardRowShowsTheMessageAndStaysOnThePage() {
        seedTheFrame()
        openTheMonthPage()

        tap("信用卡回饋")
        waitAfterIdle("此筆為信用卡回饋，請至消費紀錄修改。")

        val texts = compose.shownTexts()
        assertTrue("月份清單" in texts && "紀錄清單" in texts, "the page stays. Texts: $texts")
        assertTrue(monthText in texts)
    }

    @Test
    fun aTapOnARecordRowOpensTheEditOfTheRecord() {
        seedTheFrame()
        openTheMonthPage()

        tap("活存甲 → 現金乙")
        waitAfterIdle("編輯收支紀錄")

        assertFalse("紀錄清單" in compose.shownTexts(), "the page is the edit of the transfer. Texts: ${compose.shownTexts()}")
        assertFalse("編輯繳款" in compose.shownTexts(), "the page is not the payment edit. Texts: ${compose.shownTexts()}")
    }

    @Test
    fun aTapOnTheNextMonthArrowShowsTheNextMonthEvenWhenItHasNoRecordAndTheLastMonthArrowComesBack() {
        seedTheFrame()
        openTheMonthPage()
        val nextMonth = today.yearMonth.next()
        val nextMonthText = "%d/%02d".format(nextMonth.year, nextMonth.month)

        tap("下個月")
        waitAfterIdle(nextMonthText)
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        compose.assertShownInOrder("月份清單", nextMonthText, "本月無資料")
        assertFalse(monthText in compose.shownTexts(), "the month in view is the next one. Texts: ${compose.shownTexts()}")
        compose.assertNotShown("NT$ 800")

        tap("上個月")
        waitAfterIdle(monthText)
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") && shows("NT$ 800") }

        assertFalse(nextMonthText in compose.shownTexts(), "the month in view is the current one again. Texts: ${compose.shownTexts()}")
    }

    @Test
    fun theChartViewShowsTheThreeChartsOfTheSameMonthAndTheListComesBackWithTheSameMonth() {
        seedTheFrame()
        openTheMonthPage()
        tap("上個月")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        tap("圖表")
        waitAfterIdle("分類收支佔比")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        compose.assertShownInOrder("月份清單", "分類收支佔比", "支出", "收入", "近 12 個月收支", "淨資產走勢")
        assertTrue(lastMonthPageText in compose.shownTexts())
        assertEquals(3, compose.shownTexts().count { it == "本月無資料" || it == "近 12 個月收支" || it == "淨資產走勢" })

        tap("清單")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") && shows("紀錄清單") }

        assertTrue(lastMonthPageText in compose.shownTexts())
        assertTrue("NT$ 700" in compose.shownTexts())
        assertFalse("分類收支佔比" in compose.shownTexts())
    }

    @Test
    fun theChartViewOfTheCurrentMonthDrawsTheRingWithTheExpenseCategoryAndItsShare() {
        seedTheFrame()
        openTheMonthPage()

        tap("圖表")
        waitAfterIdle("分類收支佔比")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        compose.assertShownInOrder("分類收支佔比", "餐飲", "NT$ 800", "98.2%", "手續費", "NT$ 15", "1.8%", "近 12 個月收支", "淨資產走勢")
    }

    @Test
    fun theTypeSwitchShowsTheIncomeCategoriesWithoutLeavingTheChartView() {
        seedTheFrame()
        openTheMonthPage()
        tap("圖表")
        waitAfterIdle("分類收支佔比")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        compose.onAllNodes(hasClickAction() and hasText("收入"))[0].performClick()
        compose.waitForIdle()

        compose.assertShownInOrder("分類收支佔比", "信用卡回饋", "NT$ 8", "100.0%", "近 12 個月收支")
        compose.assertNotShown("餐飲")
    }

    @Test
    fun aChartViewOfAnAppWithoutDataDrawsTheThreeEmptyTexts() {
        openTheMonthPage()

        tap("圖表")
        waitAfterIdle("分類收支佔比")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        compose.assertShownInOrder("分類收支佔比", "本月無資料", "近 12 個月收支", "近 12 個月無資料", "淨資產走勢", "無資料")
    }

    @Test
    fun theListDrawsTheChangedRecordsAfterACatchUpMadeARecordWhileThePageIsOpen() {
        seedTheFrame()
        openTheMonthPage()
        assertTrue("NT$ 800" in compose.shownTexts())

        aCatchUpRunThatSavesARecordToday(450)
        waitAfterIdle("已補建 1 筆週期紀錄。")
        compose.waitUntilAfterIdle(WAIT_MS) { shows("NT$ 450") }

        assertTrue("NT$ 450" in compose.shownTexts(), "the new record shows. Texts: ${compose.shownTexts()}")
        assertTrue("1,265" in compose.shownTexts(), "the total of the expense table takes the new record. Texts: ${compose.shownTexts()}")
    }

    @Test
    fun theChartsDrawTheChangedFiguresAfterACatchUpMadeARecordWhileTheChartViewIsOpen() {
        seedTheFrame()
        openTheMonthPage()
        tap("圖表")
        waitAfterIdle("分類收支佔比")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }
        assertTrue("NT$ 800" in compose.shownTexts())
        assertFalse("NT$ 1,250" in compose.shownTexts())

        aCatchUpRunThatSavesARecordToday(450)
        waitAfterIdle("已補建 1 筆週期紀錄。")
        compose.waitUntilAfterIdle(WAIT_MS) { shows("NT$ 1,250") }

        assertTrue("NT$ 1,250" in compose.shownTexts(), "the ring takes the new record into its block. Texts: ${compose.shownTexts()}")
        assertTrue("餐飲" in compose.shownTexts())
    }

    @Test
    fun theTapOnTheTabOpensTheListAgainOnTheCurrentMonthAfterAVisitToTheChartsOfAnotherMonth() {
        seedTheFrame()
        openTheMonthPage()
        tap("圖表")
        waitAfterIdle("分類收支佔比")
        tap("上個月")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }
        tap("首頁")
        waitForText("新增紀錄")

        tap("月份")
        waitForText("月份清單")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        compose.assertShownInOrder("月份清單", "支出")
        assertTrue(monthText in compose.shownTexts())
        assertFalse("分類收支佔比" in compose.shownTexts())
    }

    @Test
    fun theDarkAppDrawsTheListAndTheChartsWithTheSameTexts() {
        seedTheFrame()
        openTheMonthPage(dark = true)
        compose.assertShownInOrder("月份清單", "支出", "餐飲")
        assertTrue(monthText in compose.shownTexts())

        tap("圖表")
        waitAfterIdle("分類收支佔比")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        compose.assertShownInOrder("分類收支佔比", "餐飲", "近 12 個月收支", "淨資產走勢")
    }

    /** The window of the app drawn into a bitmap (the capture of the compose test waits for a frame that this test environment never draws). */
    private fun drawnWindow(): Bitmap {
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        return bitmap
    }

    /**
     * The pixel 4 from the left edge is left of the cards, so only the background of the page colours it. The pixel 20 from the left edge is
     * inside a card (it starts at 16 and has a border of 1), left of its first text, so only the fill of the card colours it. Both are read at the
     * height of each text of [texts] (the first text of a card), with the values of style.json: light page #F4FAF8 and card #FFFFFF, dark page
     * #0F1514 and card #18211F.
     */
    private fun assertTheColoursOfThePage(dark: Boolean, vararg texts: String) {
        val background = if (dark) Color(0xFF0F1514) else Color(0xFFF4FAF8)
        val surface = if (dark) Color(0xFF18211F) else Color(0xFFFFFFFF)
        val schemeName = if (dark) "dark" else "light"
        val density = compose.density.density
        val bitmap = drawnWindow()
        texts.forEach { text ->
            val box = compose.onAllNodes(hasText(text), useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot
            assertTrue(box.left > 24f * density, "the text [$text] starts right of the pixel that is read: ${box.left}")
            val y = ((box.top + box.bottom) / 2f).toInt()
            assertEquals(background.toArgb(), bitmap.getPixel((4 * density).toInt(), y), "the background of the page at [$text] under the $schemeName scheme")
            assertEquals(surface.toArgb(), bitmap.getPixel((20 * density).toInt(), y), "the fill of the card of [$text] under the $schemeName scheme")
        }
    }

    private fun openTheChartsOfTheMonthPage(dark: Boolean, income: Boolean) {
        seedTheFrame()
        openTheMonthPage(dark = dark)
        tap("圖表")
        waitAfterIdle("分類收支佔比")
        if (income) {
            tap("收入")
            waitAfterIdle("信用卡回饋")
        }
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }
    }

    @Test
    fun theListOfTheMonthPageUnderTheLightSchemeDrawsThePageBackgroundAndTheCardFillOfStyleJson() {
        seedTheFrame()
        openTheMonthPage(dark = false)

        assertTheColoursOfThePage(false, "合計", "活存甲 → 信用卡丁")
    }

    @Test
    fun theListOfTheMonthPageUnderTheDarkSchemeDrawsThePageBackgroundAndTheCardFillOfStyleJson() {
        seedTheFrame()
        openTheMonthPage(dark = true)

        assertTheColoursOfThePage(true, "合計", "活存甲 → 信用卡丁")
    }

    @Test
    fun theExpenseChartsOfTheMonthPageUnderTheLightSchemeDrawThePageBackgroundAndTheCardFillOfStyleJson() {
        openTheChartsOfTheMonthPage(dark = false, income = false)

        assertTheColoursOfThePage(false, "分類收支佔比", "近 12 個月收支", "淨資產走勢")
    }

    @Test
    fun theExpenseChartsOfTheMonthPageUnderTheDarkSchemeDrawThePageBackgroundAndTheCardFillOfStyleJson() {
        openTheChartsOfTheMonthPage(dark = true, income = false)

        assertTheColoursOfThePage(true, "分類收支佔比", "近 12 個月收支", "淨資產走勢")
    }

    @Test
    fun theIncomeChartsOfTheMonthPageUnderTheLightSchemeDrawThePageBackgroundAndTheCardFillOfStyleJson() {
        openTheChartsOfTheMonthPage(dark = false, income = true)

        assertTheColoursOfThePage(false, "分類收支佔比", "近 12 個月收支", "淨資產走勢")
    }

    @Test
    fun theIncomeChartsOfTheMonthPageUnderTheDarkSchemeDrawThePageBackgroundAndTheCardFillOfStyleJson() {
        openTheChartsOfTheMonthPage(dark = true, income = true)

        assertTheColoursOfThePage(true, "分類收支佔比", "近 12 個月收支", "淨資產走勢")
    }

    /** Renames the table [from] of the real database of the app under its open connection, so that the next read of it fails (a broken file). */
    private fun renameTable(from: String, to: String) {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val database = android.database.sqlite.SQLiteDatabase.openDatabase(context.getDatabasePath("accounting.db").path, null, android.database.sqlite.SQLiteDatabase.OPEN_READWRITE)
        try {
            database.execSQL("ALTER TABLE $from RENAME TO $to")
        } finally {
            database.close()
        }
    }

    private fun openTheChartViewAfterBreakingTheCardTable() {
        seedTheFrame()
        openTheMonthPage()
        renameTable("card", "card_unreadable")
        tap("圖表")
        waitAfterIdle("查詢失敗，請重新操作。")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }
    }

    @Test
    fun aFirstChartLoadThatFailsShowsTheQueryFailureMessageAndNoChartAndKeepsTheMonth() {
        openTheChartViewAfterBreakingTheCardTable()

        val texts = compose.shownTexts()
        assertTrue("查詢失敗，請重新操作。" in texts, "the message shows. Texts: $texts")
        assertTrue(monthText in texts, "the switcher keeps the month. Texts: $texts")
        compose.assertNotShown("分類收支佔比", "近 12 個月收支", "淨資產走勢", "Loading…")
    }

    @Test
    fun aMonthSwitchAfterAFirstChartFailureThatWorksAgainShowsTheCharts() {
        openTheChartViewAfterBreakingTheCardTable()
        renameTable("card_unreadable", "card")

        tap("上個月")
        waitAfterIdle("分類收支佔比")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        assertTrue(lastMonthPageText in compose.shownTexts())
        compose.assertShownInOrder("分類收支佔比", "近 12 個月收支", "淨資產走勢")
    }

    @Test
    fun aFailedMonthSwitchOfTheChartsKeepsTheChartsAndGoesBackToTheLastLoadedMonth() {
        seedTheFrame()
        openTheMonthPage()
        tap("圖表")
        waitAfterIdle("分類收支佔比")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }
        renameTable("card", "card_unreadable")

        tap("上個月")
        waitAfterIdle("查詢失敗，請重新操作。")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("Loading…") }

        val texts = compose.shownTexts()
        assertTrue(monthText in texts && lastMonthPageText !in texts, "the switcher is back on the last loaded month. Texts: $texts")
        compose.assertShownInOrder("分類收支佔比", "餐飲", "NT$ 800", "近 12 個月收支", "淨資產走勢")
    }

    /** A catch-up run that saves one expense of [amount] today in the account of the test and ends with one generated record. */
    private fun aCatchUpRunThatSavesARecordToday(amount: Long) {
        val started = app.catchUp.start(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Job() + kotlinx.coroutines.Dispatchers.Default)) {
            app.db { s ->
                s.transactions.add(
                    TransactionDraft(TransactionType.EXPENSE, today, amount, accountId, categoryId = s.categories.list(CategoryType.EXPENSE).first { it.name == "餐飲" }.id),
                )
                CatchUpResult.Done(1)
            }
        }
        assertTrue(started)
    }
}
