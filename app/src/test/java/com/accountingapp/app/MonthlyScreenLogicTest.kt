package com.accountingapp.app

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionType
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.accountingapp.app.theme.TealFinanceExtraColors
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceExtraColors
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.MonthlyPageModel
import com.accountingapp.presentation.MonthlyViewModel
import com.accountingapp.presentation.MonthlyPageState
import com.accountingapp.presentation.MonthlyScreenTexts
import com.accountingapp.presentation.MonthlyState
import com.accountingapp.presentation.RecordItem
import com.accountingapp.presentation.TotalRow
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.LoadingSite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        itemCount: Int = 0,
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
        itemCountText = if (itemCount > 0) itemCount.toString() else "-",
        itemCount = itemCount,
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

        assertEquals(MonthBody.QueryFailed, monthBody(failed))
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
        val content = state(expense = listOf(TotalRow("餐飲", "416"), TotalRow("交通", "50"), TotalRow("合計", "466")))

        val table = totalsTable(TransactionType.EXPENSE, content)

        assertEquals("支出", table.title)
        assertEquals(listOf(TotalRow("餐飲", "416"), TotalRow("交通", "50")), table.categoryRows)
        assertEquals(TotalRow("合計", "466"), table.sumRow)
        assertNull(table.emptyText)
        assertTrue(table.showsRows)
    }

    @Test
    fun theIncomeTableHasTheIncomeTitleAndItsOwnSumRow() {
        val content = state(
            expense = listOf(TotalRow("餐飲", "80"), TotalRow("合計", "80")),
            income = listOf(TotalRow("薪資", "50,000"), TotalRow("合計", "50,000")),
        )

        val table = totalsTable(TransactionType.INCOME, content)

        assertEquals("收入", table.title)
        assertEquals(listOf(TotalRow("薪資", "50,000")), table.categoryRows)
        assertEquals(TotalRow("合計", "50,000"), table.sumRow)
    }

    @Test
    fun aTableWithoutRowsDrawsTheNoDataTextAndNoSumRowAndNoHeaderRow() {
        val table = totalsTable(TransactionType.INCOME, state(expense = listOf(TotalRow("餐飲", "80"), TotalRow("合計", "80"))))

        assertTrue(table.categoryRows.isEmpty())
        assertNull(table.sumRow)
        assertEquals("本月無資料", table.emptyText)
        assertFalse(table.showsRows)
    }

    @Test
    fun aMonthWithOnlyExpensesGivesOnlyTheIncomeTableTheNoDataText() {
        val content = state(expense = listOf(TotalRow("餐飲", "80"), TotalRow("合計", "80")))

        val income = totalsTable(TransactionType.INCOME, content)
        val expense = totalsTable(TransactionType.EXPENSE, content)

        assertEquals("本月無資料", income.emptyText)
        assertNull(expense.emptyText)
    }

    @Test
    fun aMonthWithOnlyIncomeGivesOnlyTheExpenseTableTheNoDataText() {
        val content = state(income = listOf(TotalRow("薪資", "50,000"), TotalRow("合計", "50,000")))

        assertEquals("本月無資料", totalsTable(TransactionType.EXPENSE, content).emptyText)
        assertNull(totalsTable(TransactionType.INCOME, content).emptyText)
    }

    @Test
    fun theSumAmountOfATableHasTheColourOfItsOwnType() {
        val content = state(
            expense = listOf(TotalRow("餐飲", "466"), TotalRow("合計", "466")),
            income = listOf(TotalRow("薪資", "50,000"), TotalRow("合計", "50,000")),
        )

        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)

            assertEquals(scheme.error, totalsTable(TransactionType.EXPENSE, content).labelAndAmountColours(scheme, extra).last().second)
            assertEquals(extra.success, totalsTable(TransactionType.INCOME, content).labelAndAmountColours(scheme, extra).last().second)
        }
    }

    @Test
    fun theHeaderRowIsMutedAndTheCategoryRowsAndTheSumLabelAreTheNormalTextColour() {
        val content = state(expense = listOf(TotalRow("餐飲", "466"), TotalRow("合計", "466")))

        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val colors = totalsTable(TransactionType.EXPENSE, content).labelAndAmountColours(scheme, tealFinanceExtraColors(dark))

            // Header row, the category row, the sum row: (label colour, amount colour).
            assertEquals(scheme.onSurfaceVariant to scheme.onSurfaceVariant, colors[0])
            assertEquals(scheme.onSurface to scheme.onSurface, colors[1])
            assertEquals(scheme.onSurface, colors[2].first)
            assertEquals(3, colors.size)
        }
    }

    /** The colours of the label and the amount of each row of [this], as the table draws them (header row first, sum row last). */
    private fun TotalsTableView.labelAndAmountColours(scheme: ColorScheme, extra: TealFinanceExtraColors): List<Pair<Color, Color>> =
        parts.filterIsInstance<TotalsPart.Line>().map { monthTextColor(it.label, sumType, scheme, extra) to monthTextColor(it.amount, sumType, scheme, extra) }

    @Test
    fun aTableWithRowsHasItsPartsInTheOrderOfTheFrameWithTheTextStyleAndColourRoleOfEachText() {
        val content = state(expense = listOf(TotalRow("餐飲", "416"), TotalRow("交通", "50"), TotalRow("合計", "466")))

        val parts = totalsTable(TransactionType.EXPENSE, content).parts

        // Frame 102:90 / 102:274: title 16 bold, header 14 muted, rows 16 regular, divider, sum 16 bold (amount in the type colour).
        assertEquals(
            listOf(
                TotalsPart.Text(MonthText("支出", MonthTextRole.TableTitle, AmountRole.Normal)),
                TotalsPart.Line(MonthText("分類", MonthTextRole.TableHeader, AmountRole.Muted), MonthText("金額", MonthTextRole.TableHeader, AmountRole.Muted)),
                TotalsPart.Line(MonthText("餐飲", MonthTextRole.TableRow, AmountRole.Normal), MonthText("416", MonthTextRole.TableRow, AmountRole.Normal)),
                TotalsPart.Line(MonthText("交通", MonthTextRole.TableRow, AmountRole.Normal), MonthText("50", MonthTextRole.TableRow, AmountRole.Normal)),
                TotalsPart.Divider,
                TotalsPart.Line(MonthText("合計", MonthTextRole.TableSum, AmountRole.Normal), MonthText("466", MonthTextRole.TableSum, AmountRole.ByType)),
            ),
            parts,
        )
    }

    @Test
    fun aTableWithoutRowsHasOnlyItsTitleAndTheMutedNoDataText() {
        val parts = totalsTable(TransactionType.INCOME, state(expense = listOf(TotalRow("餐飲", "80"), TotalRow("合計", "80")))).parts

        assertEquals(
            listOf(
                TotalsPart.Text(MonthText("收入", MonthTextRole.TableTitle, AmountRole.Normal)),
                TotalsPart.Text(MonthText("本月無資料", MonthTextRole.TableEmpty, AmountRole.Muted)),
            ),
            parts,
        )
    }

    @Test
    fun aTableThatHasAnEmptyTextIsDrawnWithoutRowsEvenWhenItHasASumRow() {
        // showsRows needs both: no empty text and a sum row.
        val withText = TotalsTableView("支出", emptyList(), TotalRow("合計", "0"), "本月無資料", TransactionType.EXPENSE)
        val withoutSum = TotalsTableView("支出", emptyList(), null, null, TransactionType.EXPENSE)

        assertFalse(withText.showsRows)
        assertFalse(withoutSum.showsRows)
        assertEquals(2, withText.parts.size)
        assertEquals(TotalsPart.Text(MonthText("", MonthTextRole.TableEmpty, AmountRole.Muted)), withoutSum.parts.last())
    }

    // ---- a record card (frames 102:2, 102:186) ----

    @Test
    fun theTitleOfACardIs16MediumInTheNormalColourAndTheSummaryLinesAre14Muted() {
        val card = monthRecordCard(item(store = "好市多", note = "週末採買"))

        assertEquals(MonthText("餐飲", MonthTextRole.CardTitle, AmountRole.Normal), card.titleText)
        assertEquals(
            listOf(
                MonthText("2026/10/15", MonthTextRole.Summary, AmountRole.Muted),
                MonthText("隨身現金", MonthTextRole.Summary, AmountRole.Muted),
                MonthText("商店 好市多 · 備註 週末採買", MonthTextRole.Summary, AmountRole.Muted),
            ),
            card.summaryTexts,
        )
    }

    @Test
    fun aRecordWithOneItemHasTheItemCountTagOne() {
        val card = monthRecordCard(item(itemCount = 1))

        assertEquals(listOf(MonthTag("支出", MonthTagKind.Expense), MonthTag("明細 1", MonthTagKind.ItemCount)), card.tags)
    }

    @Test
    fun anExpenseCardHasTheCategoryAsTitleTheTypeTagAndTheSummaryLines() {
        val card = monthRecordCard(item(store = "路邊早餐店", note = "-"))

        assertEquals("餐飲", card.title)
        assertEquals(listOf(MonthTag("支出", MonthTagKind.Expense)), card.tags)
        assertEquals(listOf("2026/10/15", "隨身現金", "商店 路邊早餐店 · 備註 -"), card.summary)
        assertEquals(listOf(MonthText("NT$ 80", MonthTextRole.AmountFirst, AmountRole.ByType)), card.amountLines)
        assertEquals(TransactionType.EXPENSE, card.type)
    }

    @Test
    fun anIncomeCardHasTheIncomeTag() {
        val card = monthRecordCard(item(type = TransactionType.INCOME, category = "薪資", account = "玉山銀行活存帳戶", amount = "NT$ 50,000"))

        assertEquals("薪資", card.title)
        assertEquals(listOf(MonthTag("收入", MonthTagKind.Income)), card.tags)
        assertEquals(listOf("2026/10/15", "玉山銀行活存帳戶", "商店 - · 備註 -"), card.summary)
        assertEquals(TransactionType.INCOME, card.type)
    }

    @Test
    fun aTransferCardHasTheTwoAccountsAsTitleAndNoAccountLine() {
        val card = monthRecordCard(
            item(type = TransactionType.TRANSFER, account = "玉山銀行活存帳戶 → 隨身現金", amount = "NT$ 3,000", date = "2026/10/20"),
        )

        assertEquals("玉山銀行活存帳戶 → 隨身現金", card.title)
        assertEquals(listOf(MonthTag("轉帳", MonthTagKind.Transfer)), card.tags)
        assertEquals(listOf("2026/10/20", "商店 - · 備註 -"), card.summary)
        assertEquals(listOf(MonthText("NT$ 3,000", MonthTextRole.AmountFirst, AmountRole.ByType)), card.amountLines)
        assertEquals(TransactionType.TRANSFER, card.type)
    }

    @Test
    fun aRecordWithItemsHasTheItemCountTagAfterTheTypeTag() {
        val card = monthRecordCard(item(store = "星巴克", itemCount = 2, amount = "NT$ 120", note = "早餐", account = "玉山銀行活存帳戶"))

        assertEquals(listOf(MonthTag("支出", MonthTagKind.Expense), MonthTag("明細 2", MonthTagKind.ItemCount)), card.tags)
        assertEquals("商店 星巴克 · 備註 早餐", card.summary.last())
    }

    @Test
    fun aRecordWithoutItemsHasNoItemCountTag() {
        assertEquals(1, monthRecordCard(item(itemCount = 0)).tags.size)
    }

    @Test
    fun aForeignRecordDrawsTheForeignAmountThenTheTwdValue() {
        val card = monthRecordCard(item(account = "日本旅遊現金", store = "小吃店", amount = "JPY 1,000", second = "NT$ 216"))

        assertEquals(listOf(MonthText("JPY 1,000", MonthTextRole.AmountFirst, AmountRole.ByType), MonthText("NT$ 216", MonthTextRole.AmountSecond, AmountRole.Muted)), card.amountLines)
    }

    @Test
    fun aTransferBetweenTwdAndAForeignAccountDrawsTheAmountOutThenTheAmountIn() {
        val card = monthRecordCard(
            item(type = TransactionType.TRANSFER, account = "玉山銀行活存帳戶 → 美元活存帳戶", amount = "NT$ 3,152", second = "USD 100.00"),
        )

        assertEquals(listOf(MonthText("NT$ 3,152", MonthTextRole.AmountFirst, AmountRole.ByType), MonthText("USD 100.00", MonthTextRole.TransferIn, AmountRole.Normal)), card.amountLines)
    }

    @Test
    fun theNoteIsTheWholeNoteTextOfTheRow() {
        val card = monthRecordCard(item(note = "週末採買"))

        assertEquals("商店 - · 備註 週末採買", card.summary.last())
    }

    @Test
    fun theSeparatorBetweenTheStoreAndTheNoteIsTheMiddleDotOfTheFrameWithASpaceOnEachSide() {
        val line = monthRecordCard(item(store = "星巴克", note = "早餐")).summary.last()

        // Frames 102:2 and 102:186 (text of 商店 … · 備註 …): U+00B7, not the full-width U+30FB of screens.json.
        assertEquals("商店 星巴克 \u00B7 備註 早餐", line)
        assertFalse("\u30FB" in line)
    }

    @Test
    fun aForeignIncomeDrawsTheForeignAmountInTheIncomeColourThenTheTwdValueMuted() {
        val card = monthRecordCard(item(type = TransactionType.INCOME, account = "美元活存帳戶", amount = "USD 2,000.00", second = "NT$ 60,000"))

        assertEquals(TransactionType.INCOME, card.type)
        assertEquals(listOf(MonthText("USD 2,000.00", MonthTextRole.AmountFirst, AmountRole.ByType), MonthText("NT$ 60,000", MonthTextRole.AmountSecond, AmountRole.Muted)), card.amountLines)
    }

    // ---- the colour of each amount line (frames 102:2, 102:186) ----

    private fun amountColours(card: MonthRecordCard, dark: Boolean) =
        card.amountLines.map { monthTextColor(it, card.type, tealFinanceColorScheme(dark), tealFinanceExtraColors(dark)) }

    @Test
    fun theAmountLinesOfEachKindOfCardHaveTheColoursOfTheFrame() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)
            val expense = monthRecordCard(item(amount = "NT$ 80"))
            val income = monthRecordCard(item(type = TransactionType.INCOME, amount = "NT$ 50,000"))
            val foreignExpense = monthRecordCard(item(amount = "JPY 1,000", second = "NT$ 216"))
            val foreignIncome = monthRecordCard(item(type = TransactionType.INCOME, amount = "USD 2,000.00", second = "NT$ 60,000"))
            val transferWithForeign = monthRecordCard(item(type = TransactionType.TRANSFER, amount = "NT$ 3,152", second = "USD 100.00"))
            val transferSameCurrency = monthRecordCard(item(type = TransactionType.TRANSFER, amount = "NT$ 3,000"))

            assertEquals(listOf(scheme.error), amountColours(expense, dark))
            assertEquals(listOf(extra.success), amountColours(income, dark))
            assertEquals(listOf(scheme.error, scheme.onSurfaceVariant), amountColours(foreignExpense, dark))
            assertEquals(listOf(extra.success, scheme.onSurfaceVariant), amountColours(foreignIncome, dark))
            // Frame 102:186: both lines of a transfer have the normal text colour; the second one is not muted.
            assertEquals(listOf(scheme.onSurface, scheme.onSurface), amountColours(transferWithForeign, dark))
            assertEquals(listOf(scheme.onSurface), amountColours(transferSameCurrency, dark))
        }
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

    @Test
    fun eachTagKindDrawsInTheColourOfTheFrameInBothThemes() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)

            assertEquals(scheme.error, tagColor(MonthTagKind.Expense.role, scheme, extra))
            assertEquals(extra.success, tagColor(MonthTagKind.Income.role, scheme, extra))
            assertEquals(scheme.primary, tagColor(MonthTagKind.Transfer.role, scheme, extra))
            assertEquals(scheme.onSurfaceVariant, tagColor(MonthTagKind.ItemCount.role, scheme, extra))
        }
    }

    // ---- entering the page (情境: 點擊紀錄列 / 從編輯返回) ----

    @Test
    fun enteringThePageForTheFirstTimeOpensTheCurrentMonth() {
        val keeper = MonthlyPageKeeper()

        assertEquals(MonthEntry.Open, keeper.enter(returning = false))
    }

    @Test
    fun comingBackFromTheRecordEditReloadsTheMonthThatWasSelected() {
        val keeper = MonthlyPageKeeper()
        keeper.model = modelFor(CalendarDate(2026, 11, 21))

        assertEquals(MonthEntry.Reload, keeper.enter(returning = true))
    }

    @Test
    fun anEntryThatIsNotTheReturnOpensTheCurrentMonthEvenWhenAModelIsKept() {
        val keeper = MonthlyPageKeeper()
        keeper.model = modelFor(CalendarDate(2026, 11, 21))

        assertEquals(MonthEntry.Open, keeper.enter(returning = false))
        // The keeper holds no signal of its own: the same call gives the same answer.
        assertEquals(MonthEntry.Open, keeper.enter(returning = false))
    }

    @Test
    fun aReturnWithoutAKeptModelOpensThePage() {
        val keeper = MonthlyPageKeeper()

        assertEquals(MonthEntry.Open, keeper.enter(returning = true))
        assertNull(keeper.model)
    }

    // ---- the first load of the page that cannot open the database (情境: 查詢失敗，進入頁面後第一次載入就失敗) ----

    @Test
    fun theStoppedPageOfAFailedEntryHasNoRowsNoLoadingCardTheMessageAndTheGivenMonth() {
        val stopped = entryFailedPage(YearMonth(2026, 11))

        assertEquals(MonthBody.QueryFailed, monthBody(stopped))
        assertEquals("2026/11", stopped.monthText)
        assertEquals("查詢失敗，請重新操作。", stopped.message?.message)
        assertFalse(stopped.loading)
        assertNull(stopped.content)
    }

    // ---- the items of the list, in the order of the frames (102:2, 130:2) ----

    @Test
    fun whileTheMonthLoadsTheListIsTheSwitcherAndTheLoadingCardOfTheBudgetStyleWithoutMargin() {
        assertEquals(
            listOf(MonthListItem.Switcher("2026/10"), MonthListItem.Loading(LoadingSite.Budget, 0.dp)),
            monthListItems(page(content = null, loading = true)),
        )
    }

    @Test
    fun aFirstQueryThatFailedShowsOnlyTheSwitcher() {
        assertEquals(
            listOf(MonthListItem.Switcher("2026/10")),
            monthListItems(page(content = null, message = ActionOutcome.Failure("查詢失敗，請重新操作。"))),
        )
    }

    @Test
    fun aMonthWithoutRecordsShowsTheSwitcherAndTheNoDataCard() {
        assertEquals(
            listOf(MonthListItem.Switcher("2026/10"), MonthListItem.Empty("本月無資料")),
            monthListItems(page(state(records = emptyList()))),
        )
    }

    @Test
    fun aMonthWithRecordsShowsTheSwitcherTheExpenseTableTheIncomeTableTheLabelAndOneCardPerRecord() {
        val first = item(store = "星巴克").copy(id = "a")
        val second = item(type = TransactionType.INCOME, category = "薪資").copy(id = "b")
        val content = state(records = listOf(first, second), expense = listOf(TotalRow("餐飲", "80"), TotalRow("合計", "80")))

        val items = monthListItems(page(content))

        assertEquals(
            listOf(
                MonthListItem.Switcher("2026/10"),
                MonthListItem.Table(totalsTable(TransactionType.EXPENSE, content)),
                MonthListItem.Table(totalsTable(TransactionType.INCOME, content)),
                MonthListItem.Label(MonthText("紀錄清單", MonthTextRole.Label, AmountRole.Muted)),
                MonthListItem.Record("a", monthRecordCard(first)),
                MonthListItem.Record("b", monthRecordCard(second)),
            ),
            items,
        )
        assertEquals(listOf("switcher", "table-EXPENSE", "table-INCOME", "label", "record-a", "record-b"), items.map { it.key })
    }

    @Test
    fun theSwitcherShowsTheMonthOfThePageAlsoWhenAFailedQueryKeptTheEarlierContent() {
        val items = monthListItems(MonthlyPageState(YearMonth(2026, 9), false, state(), ActionOutcome.Failure("查詢失敗，請重新操作。")))

        assertEquals(MonthListItem.Switcher("2026/09"), items.first())
        assertIs<MonthListItem.Record>(items.last())
    }

    @Test
    fun everyItemOfTheListHasItsOwnKey() {
        val loading = monthListItems(page(content = null, loading = true)).map { it.key }
        val failed = monthListItems(page(content = null, message = ActionOutcome.Failure("查詢失敗，請重新操作。"))).map { it.key }
        val empty = monthListItems(page(state(records = emptyList()))).map { it.key }

        assertEquals(listOf("switcher", "loading"), loading)
        assertEquals(listOf("switcher"), failed)
        assertEquals(listOf("switcher", "empty"), empty)
    }

    @Test
    fun theKeysOfTheLoadingAndNoDataItemsDifferFromEveryKeyOfAMonthWithRecords() {
        val content = state(records = listOf(item().copy(id = "a")), expense = listOf(TotalRow("餐飲", "80"), TotalRow("合計", "80")))
        val keys = monthListItems(page(content)).map { it.key } +
            monthListItems(page(content = null, loading = true)).drop(1).map { it.key } +
            monthListItems(page(state(records = emptyList()))).drop(1).map { it.key }

        assertEquals(keys.size, keys.toSet().size, "keys: $keys")
    }

    @Test
    fun theMonthOfTheSwitcherIs16MediumInTheNormalTextColour() {
        val switcher = monthListItems(page(state())).first() as MonthListItem.Switcher

        assertEquals(MonthText("2026/10", MonthTextRole.Switcher, AmountRole.Normal), switcher.text)
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            assertEquals(scheme.onSurface, monthTextColor(switcher.text, null, scheme, tealFinanceExtraColors(dark)))
        }
    }
}
