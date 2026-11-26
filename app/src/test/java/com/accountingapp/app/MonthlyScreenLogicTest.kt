package com.accountingapp.app

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.MonthlyPageModel
import com.accountingapp.presentation.MonthlyViewModel
import com.accountingapp.presentation.MonthlyPageState
import com.accountingapp.presentation.MonthlyState
import com.accountingapp.presentation.RecordItem
import com.accountingapp.presentation.TotalRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * What the month list draws (月度檢視-月份清單: 分類月度合計, 紀錄清單, 情境, 窄版呈現; frames `stage-3 月份清單 ...`). The composable
 * forwards these decisions: its fixed texts, the area under the month switcher, the two tables, and the text lines of a card.
 */
class MonthlyScreenLogicTest {
    private val october = YearMonth(2026, 10)

    private fun modelFor(today: CalendarDate) = MonthlyPageModel(
        MonthlyViewModel(
            MonthlyService(InMemoryTransactionRepository(), InMemoryCategoryRepository(), InMemoryAccountRepository(), InMemoryStoreRepository()),
        ),
        today = { today },
    )

    private fun item(
        type: TransactionType = TransactionType.EXPENSE,
        category: String = "餐飲",
        account: String = "隨身現金",
        store: String = "-",
        itemCount: String = "-",
        amount: String = "NT$ 80",
        second: String? = null,
        note: String = "-",
        date: String = "2026/10/15",
    ) = RecordItem(
        id = "r",
        dateText = date,
        typeLabel = when (type) {
            TransactionType.EXPENSE -> "支出"
            TransactionType.INCOME -> "收入"
            TransactionType.TRANSFER -> "轉帳"
        },
        categoryText = if (type == TransactionType.TRANSFER) "-" else category,
        accountText = account,
        storeText = store,
        itemCountText = itemCount,
        amountText = amount,
        secondAmountText = second,
        noteText = note,
        type = type,
    )

    private fun state(records: List<RecordItem> = listOf(item()), expense: List<TotalRow> = emptyList(), income: List<TotalRow> = emptyList()) =
        MonthlyState("2026/10", expense, income, records)

    private fun page(content: MonthlyState?, loading: Boolean = false, message: ActionOutcome.Failure? = null) =
        MonthlyPageState(october, loading, content, message)

    // ---- the texts of the page (frames 102:2, 130:2) ----

    @Test
    fun theFixedTextsAreTheTextsOfTheFrame() {
        assertEquals("月份清單", MonthlyScreenTexts.TITLE)
        assertEquals("上個月", MonthlyScreenTexts.PREVIOUS)
        assertEquals("下個月", MonthlyScreenTexts.NEXT)
        assertEquals("支出", MonthlyScreenTexts.EXPENSE)
        assertEquals("收入", MonthlyScreenTexts.INCOME)
        assertEquals("分類", MonthlyScreenTexts.CATEGORY_HEADER)
        assertEquals("金額", MonthlyScreenTexts.AMOUNT_HEADER)
        assertEquals("紀錄清單", MonthlyScreenTexts.RECORDS)
    }

    // ---- the area under the switcher (情境) ----

    @Test
    fun whileTheMonthLoadsTheAreaIsTheLoadingCard() {
        assertEquals(MonthBody.Loading, monthBody(page(content = null, loading = true)))
    }

    @Test
    fun aMonthWithRecordsDrawsItsContent() {
        val content = state()

        val body = monthBody(page(content))

        assertIs<MonthBody.Content>(body)
        assertSame(content, body.state)
    }

    @Test
    fun aMonthWithoutRecordsDrawsTheTextNoDataInTheArea() {
        val body = monthBody(page(state(records = emptyList())))

        assertEquals(MonthBody.Empty("本月無資料"), body)
    }

    @Test
    fun theFirstQueryThatFailedDrawsNoRowsAndNoLoadingCard() {
        val failed = page(content = null, message = ActionOutcome.Failure("查詢失敗，請重新操作。"))

        assertEquals(MonthBody.Nothing, monthBody(failed))
    }

    @Test
    fun aFailedQueryAfterAGoodOneKeepsTheEarlierContent() {
        val content = state()
        val kept = page(content, message = ActionOutcome.Failure("查詢失敗，請重新操作。"))

        val body = monthBody(kept)

        assertIs<MonthBody.Content>(body)
        assertSame(content, body.state)
    }

    // ---- the two tables (frame 102:2) ----

    @Test
    fun aTableDrawsTheCategoryRowsThenTheSumRowAsTheLastRow() {
        val rows = listOf(TotalRow("餐飲", "416"), TotalRow("交通", "50"), TotalRow("合計", "466"))

        val table = totalsTable(TransactionType.EXPENSE, rows, emptyText = null)

        assertEquals("支出", table.title)
        assertEquals(listOf(TotalRow("餐飲", "416"), TotalRow("交通", "50")), table.categoryRows)
        assertEquals(TotalRow("合計", "466"), table.sumRow)
        assertNull(table.emptyText)
    }

    @Test
    fun theIncomeTableHasTheIncomeTitleAndItsOwnSumRow() {
        val table = totalsTable(TransactionType.INCOME, listOf(TotalRow("薪資", "50,000"), TotalRow("合計", "50,000")), emptyText = null)

        assertEquals("收入", table.title)
        assertEquals(listOf(TotalRow("薪資", "50,000")), table.categoryRows)
        assertEquals(TotalRow("合計", "50,000"), table.sumRow)
    }

    @Test
    fun aTableWithoutRowsDrawsTheNoDataTextAndNoSumRow() {
        val table = totalsTable(TransactionType.INCOME, emptyList(), emptyText = "本月無資料")

        assertTrue(table.categoryRows.isEmpty())
        assertNull(table.sumRow)
        assertEquals("本月無資料", table.emptyText)
    }

    @Test
    fun aMonthWithOnlyExpensesGivesTheIncomeTableTheNoDataText() {
        val content = state(expense = listOf(TotalRow("餐飲", "80"), TotalRow("合計", "80")))

        val income = totalsTable(TransactionType.INCOME, content.income, content.incomeEmptyText)
        val expense = totalsTable(TransactionType.EXPENSE, content.expense, content.expenseEmptyText)

        assertEquals("本月無資料", income.emptyText)
        assertNull(expense.emptyText)
    }

    // ---- a record card (frames 102:2, 102:186) ----

    @Test
    fun anExpenseCardHasTheCategoryAsTitleTheTypeTagAndTheSummaryLines() {
        val card = monthRecordCard(item(store = "路邊早餐店", note = "-"))

        assertEquals("餐飲", card.title)
        assertEquals(listOf(MonthTag("支出", MonthTagKind.Expense)), card.tags)
        assertEquals(listOf("2026/10/15", "隨身現金", "商店 路邊早餐店 · 備註 -"), card.summary)
        assertEquals(listOf("NT$ 80"), card.amountLines)
        assertEquals(TransactionType.EXPENSE, card.type)
    }

    @Test
    fun anIncomeCardHasTheIncomeTag() {
        val card = monthRecordCard(item(type = TransactionType.INCOME, category = "薪資", account = "玉山銀行活存帳戶", amount = "NT$ 50,000"))

        assertEquals("薪資", card.title)
        assertEquals(listOf(MonthTag("收入", MonthTagKind.Income)), card.tags)
        assertEquals(listOf("2026/10/15", "玉山銀行活存帳戶", "商店 - · 備註 -"), card.summary)
    }

    @Test
    fun aTransferCardHasTheTwoAccountsAsTitleAndNoAccountLine() {
        val card = monthRecordCard(
            item(type = TransactionType.TRANSFER, account = "玉山銀行活存帳戶 → 隨身現金", amount = "NT$ 3,000", date = "2026/10/20"),
        )

        assertEquals("玉山銀行活存帳戶 → 隨身現金", card.title)
        assertEquals(listOf(MonthTag("轉帳", MonthTagKind.Transfer)), card.tags)
        assertEquals(listOf("2026/10/20", "商店 - · 備註 -"), card.summary)
        assertEquals(listOf("NT$ 3,000"), card.amountLines)
    }

    @Test
    fun aRecordWithItemsHasTheItemCountTagAfterTheTypeTag() {
        val card = monthRecordCard(item(store = "星巴克", itemCount = "2", amount = "NT$ 120", note = "早餐", account = "玉山銀行活存帳戶"))

        assertEquals(listOf(MonthTag("支出", MonthTagKind.Expense), MonthTag("明細 2", MonthTagKind.ItemCount)), card.tags)
        assertEquals("商店 星巴克 · 備註 早餐", card.summary.last())
    }

    @Test
    fun aRecordWithoutItemsHasNoItemCountTag() {
        assertEquals(1, monthRecordCard(item(itemCount = "-")).tags.size)
    }

    @Test
    fun aForeignRecordDrawsTheForeignAmountThenTheTwdValue() {
        val card = monthRecordCard(item(account = "日本旅遊現金", store = "小吃店", amount = "JPY 1,000", second = "NT$ 216"))

        assertEquals(listOf("JPY 1,000", "NT$ 216"), card.amountLines)
    }

    @Test
    fun aTransferBetweenTwdAndAForeignAccountDrawsTheAmountOutThenTheAmountIn() {
        val card = monthRecordCard(
            item(type = TransactionType.TRANSFER, account = "玉山銀行活存帳戶 → 美元活存帳戶", amount = "NT$ 3,152", second = "USD 100.00"),
        )

        assertEquals(listOf("NT$ 3,152", "USD 100.00"), card.amountLines)
    }

    @Test
    fun theNoteIsTheWholeNoteTextOfTheRow() {
        val card = monthRecordCard(item(note = "週末採買"))

        assertEquals("商店 - · 備註 週末採買", card.summary.last())
    }

    // ---- which tag colour (frame tags) ----

    @Test
    fun eachTagKindHasItsOwnColourRole() {
        val roles = MonthTagKind.entries.map { it.role }

        assertEquals(roles.size, roles.toSet().size)
        assertEquals(TagRole.Danger, MonthTagKind.Expense.role)
        assertEquals(TagRole.Success, MonthTagKind.Income.role)
        assertEquals(TagRole.Accent, MonthTagKind.Transfer.role)
        assertEquals(TagRole.Muted, MonthTagKind.ItemCount.role)
    }

    // ---- entering the page (情境: 點擊紀錄列 / 從編輯返回) ----

    @Test
    fun enteringThePageForTheFirstTimeOpensTheCurrentMonth() {
        val keeper = MonthlyPageKeeper()

        assertEquals(MonthEntry.Open, keeper.enter())
    }

    @Test
    fun comingBackFromTheRecordEditReloadsTheMonthThatWasSelected() {
        val keeper = MonthlyPageKeeper()
        keeper.model = modelFor(CalendarDate(2026, 11, 21))
        keeper.leaveForRecord()

        assertEquals(MonthEntry.Reload, keeper.enter())
    }

    @Test
    fun anEntryAfterTheReturnOpensTheCurrentMonthAgain() {
        val keeper = MonthlyPageKeeper()
        keeper.model = modelFor(CalendarDate(2026, 11, 21))
        keeper.leaveForRecord()
        keeper.enter()

        assertEquals(MonthEntry.Open, keeper.enter())
    }

    @Test
    fun aReturnWithoutAKeptModelOpensThePage() {
        val keeper = MonthlyPageKeeper()
        keeper.leaveForRecord()

        assertEquals(MonthEntry.Open, keeper.enter())
        assertNull(keeper.model)
    }
}
