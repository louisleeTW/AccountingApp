package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.budget.ReadCountingTransactionRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The month list with foreign accounts, stores and line items (月度檢視-月份清單: 分類月度合計, 紀錄清單, 情境). Each record
 * adds the TWD value that its own rate gives; transfers are never in a category total.
 */
class MonthlyStage3Test {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val storeRepo = InMemoryStoreRepository()
    private val transactionRepo = ReadCountingTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = storeRepo)
    private val stores = StoreService(storeRepo, transactionRepo)
    private val monthly = MonthlyViewModel(MonthlyService(transactionRepo, categoryRepo, accountRepo, storeRepo))

    private val october = YearMonth(2026, 10)
    private val november = YearMonth(2026, 11)

    private val bank: Account = accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, 0)
    private val cash: Account = accounts.create("隨身現金", AccountType.CASH, 0)
    private val yenCash: Account = accounts.create("日本旅遊現金", AccountType.CASH, 0, currency = Currency.JPY, initialRate = rate("0.2155"))
    private val usd: Account = accounts.create("美元活存帳戶", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = rate("31.00"))
    private val oldUsd: Account = accounts.create("舊美元帳戶", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = rate("30.00"))
    private val food: Category = categories.add(CategoryType.EXPENSE, "餐飲")
    private val traffic: Category = categories.add(CategoryType.EXPENSE, "交通")
    private val shopping: Category = categories.add(CategoryType.EXPENSE, "購物")
    private val salary: Category = categories.add(CategoryType.INCOME, "薪資")

    private fun rate(text: String) = ExchangeRate.parse(text)

    private fun expense(
        month: YearMonth,
        day: Int,
        amount: Long,
        account: Account,
        category: Category,
        rateText: String? = null,
        storeId: String? = null,
        items: List<LineItem> = emptyList(),
        note: String = "",
    ) = transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, CalendarDate(month.year, month.month, day), amount, account.id, categoryId = category.id,
            note = note, rate = rateText?.let(::rate), lineItems = items, storeId = storeId,
        ),
    )

    /**
     * An expense whose stored rate is 9,000,000,000 (above 9,999.999999): the services refuse such a rate, so the record gets
     * it straight in the repository, as a database can hold it.
     */
    private fun storedExpenseAtAHugeRate(month: YearMonth, day: Int, amount: Long, account: Account, category: Category) {
        val saved = expense(month, day, amount, account, category, rateText = "1")
        transactionRepo.save(saved.copy(rate = ExchangeRate.ofMicros(9_000_000_000_000_000L)))
    }

    private fun income(month: YearMonth, day: Int, amount: Long, account: Account, rateText: String? = null) = transactions.add(
        TransactionDraft(
            TransactionType.INCOME, CalendarDate(month.year, month.month, day), amount, account.id, categoryId = salary.id, rate = rateText?.let(::rate),
        ),
    )

    private fun transfer(month: YearMonth, day: Int, amount: Long, from: Account, to: Account, rateText: String? = null, amountIn: Long? = null) =
        transactions.add(
            TransactionDraft(
                TransactionType.TRANSFER, CalendarDate(month.year, month.month, day), amount, from.id, toAccountId = to.id,
                rate = rateText?.let(::rate), amountIn = amountIn,
            ),
        )

    private fun store(name: String): Store = stores.add(StoreDraft(name))

    /** The 7 records of the calculation example of 分類月度合計; record 7 is in the yen account. */
    private fun addCalculationExample() {
        expense(october, 3, 120, bank, food)
        expense(october, 15, 80, bank, food)
        expense(october, 31, 50, bank, traffic)
        income(october, 25, 50_000, bank)
        transfer(october, 20, 3_000, bank, cash)
        expense(november, 1, 70, bank, food)
        expense(october, 12, 1_000, yenCash, food, rateText = "0.2155")
    }

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    private fun RecordItem.amounts() = listOfNotNull(amountText, secondAmountText)

    // ---- 分類月度合計 ----

    @Test
    fun theCalculationExampleGivesFood416Traffic50Total466AndSalary50000() {
        addCalculationExample()

        val state = monthly.load(october)

        assertEquals(listOf("餐飲" to "416", "交通" to "50", "合計" to "466"), state.expense.map { it.label to it.amountText })
        assertEquals(listOf("薪資" to "50,000", "合計" to "50,000"), state.income.map { it.label to it.amountText })
    }

    @Test
    fun aRecordOfAnotherMonthIsNotInTheTotalsOfThisMonth() {
        addCalculationExample()

        val state = monthly.load(november)

        assertEquals(listOf("餐飲" to "70", "合計" to "70"), state.expense.map { it.label to it.amountText })
        assertTrue(state.income.isEmpty())
    }

    @Test
    fun theTotalOfAForeignRecordIsTheSumOfItsOwnRoundedValuesAndNeverConvertedAgain() {
        // JPY 1 at 0.5 is 0.5, rounded half up to 1: three records give 3, where the sum 1.5 would give 2.
        expense(october, 1, 1, yenCash, food, rateText = "0.5")
        expense(october, 2, 1, yenCash, food, rateText = "0.5")
        expense(october, 3, 1, yenCash, food, rateText = "0.5")

        val state = monthly.load(october)

        assertEquals(listOf("餐飲" to "3", "合計" to "3"), state.expense.map { it.label to it.amountText })
    }

    @Test
    fun eachRecordKeepsItsOwnRateAndNotTheLatestRateOfTheAccount() {
        expense(october, 1, 10_000, usd, food, rateText = "30.00")
        expense(october, 2, 10_000, usd, food, rateText = "32.00")

        val state = monthly.load(october)

        assertEquals(listOf("餐飲" to "6,200", "合計" to "6,200"), state.expense.map { it.label to it.amountText })
    }

    @Test
    fun aForeignIncomeRecordAddsItsTwdValueToTheIncomeTable() {
        income(november, 10, 200_000, usd, rateText = "30.00")

        val state = monthly.load(november)

        assertEquals(listOf("薪資" to "60,000", "合計" to "60,000"), state.income.map { it.label to it.amountText })
        assertTrue(state.expense.isEmpty())
    }

    @Test
    fun aRecordWithLineItemsCountsOnceWithItsOneCategoryAndItsAmount() {
        val items = listOf(LineItem("拿鐵", 60, 1, 0), LineItem("蛋糕", 80, 1, 20))
        expense(october, 3, 120, bank, food, items = items)

        val state = monthly.load(october)

        assertEquals(listOf("餐飲" to "120", "合計" to "120"), state.expense.map { it.label to it.amountText })
    }

    @Test
    fun aForeignRecordWithLineItemsCountsTheTwdValueOfItsAmount() {
        val items = listOf(LineItem("牛奶", 1_000, 2, 0), LineItem("肉", 3_000, 1, 500))
        expense(november, 22, 4_500, usd, shopping, rateText = "30.00", items = items)

        val state = monthly.load(november)

        assertEquals(listOf("購物" to "1,350", "合計" to "1,350"), state.expense.map { it.label to it.amountText })
    }

    @Test
    fun transfersOfEveryKindAreInNoCategoryTotal() {
        transfer(october, 1, 3_000, bank, cash)
        transfer(october, 2, 3_152, bank, usd, rateText = "31.52", amountIn = 10_000)
        transfer(october, 3, 5_000, usd, oldUsd)

        val state = monthly.load(october)

        assertTrue(state.expense.isEmpty() && state.income.isEmpty())
        assertEquals(3, state.records.size)
    }

    @Test
    fun aDisabledCategoryStillShowsItsNameWhenTheMonthHasRecords() {
        expense(october, 1, 200, bank, food)
        categories.disable(food.id)

        val state = monthly.load(october)

        assertEquals(listOf("餐飲" to "200", "合計" to "200"), state.expense.map { it.label to it.amountText })
        assertEquals("餐飲", state.records.single().categoryText)
    }

    @Test
    fun theRowsSortByAmountDescendingThenNameAscendingAndEqualAmountsKeepTheNameOrder() {
        expense(october, 1, 100, bank, traffic)
        expense(october, 2, 100, bank, food)
        expense(october, 3, 100, bank, shopping)
        expense(october, 4, 500, yenCash, shopping, rateText = "0.2")

        val rows = monthly.load(october).expense.map { it.label to it.amountText }

        // 購物 is 100 + 100 (the yen record is 500 x 0.2); the two rows of 100 follow by name ascending.
        assertEquals(listOf("購物" to "200", "交通" to "100", "餐飲" to "100", "合計" to "400"), rows)
    }

    @Test
    fun aTotalThatDoesNotFitIn64BitsIsAnErrorAndNeverAWrappedNumber() {
        storedExpenseAtAHugeRate(november, 5, 99_999_999_999, usd, food)
        storedExpenseAtAHugeRate(november, 6, 99_999_999_999, usd, food)

        assertEquals(DomainError.TwdValueOutOfRange, errorOf { monthly.load(november) })
    }

    @Test
    fun theTotalRowOfTwoCategoriesThatDoNotFitTogetherIsAnError() {
        storedExpenseAtAHugeRate(november, 5, 99_999_999_999, usd, food)
        storedExpenseAtAHugeRate(november, 6, 99_999_999_999, usd, shopping)

        assertEquals(DomainError.TwdValueOutOfRange, errorOf { monthly.load(november) })
    }

    @Test
    fun aForeignRecordRoundedToZeroTwdStillShowsItsRowAndItsCategoryWithZeroWhileOneRoundedToOneShowsOne() {
        val euroA = accounts.create("歐元現金A", AccountType.CASH, 1_000, currency = Currency.EUR, initialRate = rate("35.00"))
        val euroB = accounts.create("歐元現金B", AccountType.CASH, 1_000, currency = Currency.EUR, initialRate = rate("35.00"))
        // EUR 0.01 at 49.99 is 0.4999, rounded half up to 0; at 50.00 it is 0.5, rounded half up to 1.
        expense(october, 5, 1, euroA, food, rateText = "49.99")
        expense(october, 6, 1, euroB, traffic, rateText = "50.00")

        val state = monthly.load(october)

        assertEquals(listOf("EUR 0.01", "NT$ 1"), state.records[0].amounts())
        assertEquals(listOf("EUR 0.01", "NT$ 0"), state.records[1].amounts())
        assertEquals(listOf("交通" to "1", "餐飲" to "0", "合計" to "1"), state.expense.map { it.label to it.amountText })
    }

    @Test
    fun recordsWithLineItemsCountOnceInTheCategoryTableOfTwdAndUsdRecords() {
        val twdItems = listOf(LineItem("拿鐵", 100, 2, 0), LineItem("蛋糕", 200, 1, 0), LineItem("牛奶", 100, 2, 0))
        val usdItems = listOf(LineItem("麵包", 1_000, 1, 0), LineItem("咖啡豆", 2_000, 1, 0))
        expense(october, 5, 600, bank, food, items = twdItems)
        expense(october, 6, 3_000, usd, food, rateText = "31.00", items = usdItems)

        val state = monthly.load(october)

        assertEquals(listOf("餐飲" to "1,530", "合計" to "1,530"), state.expense.map { it.label to it.amountText })
    }

    // ---- 紀錄清單: the columns 類型, 商店, 明細 and 金額 ----

    @Test
    fun aTwdRecordShowsNtDollarsAndNoSecondLine() {
        expense(october, 3, 120, bank, food)

        val row = monthly.load(october).records.single()

        assertEquals(listOf("NT$ 120"), row.amounts())
        assertNull(row.secondAmountText)
    }

    @Test
    fun aYenRecordShowsTheYenAmountAndItsTwdValueOnASecondLine() {
        expense(october, 12, 1_000, yenCash, food, rateText = "0.2155")

        val row = monthly.load(october).records.single()

        assertEquals(listOf("JPY 1,000", "NT$ 216"), row.amounts())
    }

    @Test
    fun aDollarRecordShowsTwoDecimalsAndItsTwdValueOnASecondLine() {
        expense(november, 22, 123_456, usd, shopping, rateText = "30.00")
        income(november, 10, 200_000, usd, rateText = "30.00")

        val rows = monthly.load(november).records

        assertEquals(listOf("USD 1,234.56", "NT$ 37,037"), rows[0].amounts())
        assertEquals(listOf("USD 2,000.00", "NT$ 60,000"), rows[1].amounts())
    }

    @Test
    fun aTransferFromTwdToAForeignAccountShowsTheAmountOutThenTheAmountIn() {
        transfer(november, 18, 3_152, bank, usd, rateText = "31.52", amountIn = 10_000)

        val row = monthly.load(november).records.single()

        assertEquals(listOf("NT$ 3,152", "USD 100.00"), row.amounts())
        assertEquals("玉山銀行活存帳戶 → 美元活存帳戶", row.accountText)
        assertEquals("-", row.categoryText)
    }

    @Test
    fun aTransferFromAForeignAccountToTwdShowsTheForeignAmountThenTheTwdAmount() {
        transfer(november, 15, 10_000, usd, bank, rateText = "31.00", amountIn = 3_100)

        val row = monthly.load(november).records.single()

        assertEquals(listOf("USD 100.00", "NT$ 3,100"), row.amounts())
    }

    @Test
    fun aTransferBetweenTwoAccountsOfOneForeignCurrencyShowsOnlyThatAmount() {
        transfer(november, 28, 5_000, usd, oldUsd)

        val row = monthly.load(november).records.single()

        assertEquals(listOf("USD 50.00"), row.amounts())
        assertNull(row.secondAmountText)
    }

    @Test
    fun aTransferBetweenTwoTwdAccountsShowsOneAmountWithNtDollars() {
        transfer(october, 20, 3_000, bank, cash)

        val row = monthly.load(october).records.single()

        assertEquals(listOf("NT$ 3,000"), row.amounts())
    }

    @Test
    fun theStoreAndTheItemCountOfARecordAreShownAndARecordWithoutThemShowsDashes() {
        val starbucks = store("星巴克")
        expense(october, 3, 120, bank, food, storeId = starbucks.id, items = listOf(LineItem("拿鐵", 60, 1, 0), LineItem("蛋糕", 60, 1, 0)), note = "早餐")
        expense(october, 4, 80, bank, food)

        val rows = monthly.load(october).records

        assertEquals(listOf("-", "-"), listOf(rows[0].storeText, rows[0].itemCountText))
        assertEquals(listOf("星巴克", "2"), listOf(rows[1].storeText, rows[1].itemCountText))
        assertEquals("早餐", rows[1].noteText)
    }

    @Test
    fun aRecordKnowsWhetherItHasLineItemsFromTheirCountNotFromTheText() {
        expense(october, 3, 120, bank, food, items = listOf(LineItem("拿鐵", 60, 1, 0), LineItem("蛋糕", 60, 1, 0)))
        expense(october, 4, 80, bank, food)
        transfer(october, 20, 3_000, bank, cash)

        val rows = monthly.load(october).records

        // Newest first: the transfer (20th), the record without items (4th), the record with two items (3rd).
        assertEquals(listOf(0, 0, 2), rows.map { it.itemCount })
        assertEquals(listOf(false, false, true), rows.map { it.hasItems })
    }

    @Test
    fun aRecordWithOneItemShowsOneAndARecordWithAStoreAndNoItemsShowsADashForTheCount() {
        val shop = store("小吃店")
        expense(october, 3, 100, bank, food, storeId = shop.id, items = listOf(LineItem("麵", 100, 1, 0)))
        expense(october, 4, 90, bank, food, storeId = shop.id)

        val rows = monthly.load(october).records

        assertEquals(listOf("小吃店", "-"), listOf(rows[0].storeText, rows[0].itemCountText))
        assertEquals(listOf("小吃店", "1"), listOf(rows[1].storeText, rows[1].itemCountText))
        // One line item is enough for the item count tag: the boundary of hasItems is 1, not 2.
        assertEquals(listOf(0, 1), rows.map { it.itemCount })
        assertEquals(listOf(false, true), rows.map { it.hasItems })
    }

    @Test
    fun aTransferShowsADashForTheStoreAndForTheItemCount() {
        transfer(october, 20, 3_000, bank, cash)

        val row = monthly.load(october).records.single()

        assertEquals(listOf("-", "-"), listOf(row.storeText, row.itemCountText))
    }

    @Test
    fun aDisabledStoreStillShowsItsName() {
        val shop = store("好市多")
        expense(october, 3, 100, bank, food, storeId = shop.id)
        stores.disable(shop.id)

        assertEquals("好市多", monthly.load(october).records.single().storeText)
    }

    @Test
    fun aRenamedStoreShowsTheNewNameOnItsOldRecords() {
        val shop = store("星巴克")
        expense(october, 3, 100, bank, food, storeId = shop.id)
        stores.update(shop.id, StoreDraft("星巴克 信義店"))

        assertEquals("星巴克 信義店", monthly.load(october).records.single().storeText)
    }

    @Test
    fun theRecordOfAnArchivedAccountIsStillShownWithTheNameOfTheAccount() {
        expense(october, 3, 100, oldUsd, food, rateText = "30.00")
        accounts.archive(oldUsd.id)

        val row = monthly.load(october).records.single()

        assertEquals("舊美元帳戶", row.accountText)
        assertEquals(listOf("USD 1.00", "NT$ 30"), row.amounts())
    }

    @Test
    fun theRowsAreSortedByDateDescendingThenByTheNewestAddedFirst() {
        addCalculationExample()
        expense(october, 31, 10, bank, traffic)

        val rows = monthly.load(october).records

        assertEquals(
            listOf("2026/10/31", "2026/10/31", "2026/10/25", "2026/10/20", "2026/10/15", "2026/10/12", "2026/10/03"),
            rows.map { it.dateText },
        )
        assertEquals(listOf("NT$ 10", "NT$ 50"), rows.take(2).map { it.amountText })
    }

    @Test
    fun anExpenseRowShowsTheTypeExpenseAndAnIncomeRowShowsTheTypeIncomeWithTheirAmounts() {
        expense(october, 5, 1_200, bank, food, note = "Lunch")
        income(october, 6, 1_000, usd, rateText = "31.456789")

        val rows = monthly.load(october).records

        assertEquals(listOf("收入", "支出"), rows.map { it.typeLabel })
        assertEquals(listOf("USD 10.00", "NT$ 315"), rows[0].amounts())
        assertEquals(listOf("NT$ 1,200"), rows[1].amounts())
        assertEquals("Lunch", rows[1].noteText)
        assertEquals(listOf("-", "-"), listOf(rows[1].storeText, rows[1].itemCountText))
    }

    @Test
    fun recordsWithLineItemsShowTheirItemCounts() {
        val twdItems = listOf(LineItem("拿鐵", 100, 2, 0), LineItem("蛋糕", 200, 1, 0), LineItem("牛奶", 100, 2, 0))
        val usdItems = listOf(LineItem("麵包", 1_000, 1, 0), LineItem("咖啡豆", 2_000, 1, 0))
        expense(october, 5, 600, bank, food, items = twdItems)
        expense(october, 6, 3_000, usd, food, rateText = "31.00", items = usdItems)

        val state = monthly.load(october)

        assertEquals(listOf("2", "3"), state.records.map { it.itemCountText })
    }

    // ---- reads ----

    @Test
    fun aLoadReadsTheRecordsOnceWithTheirItemsWhateverTheNumberOfRows() {
        val shop = store("好市多")
        repeat(12) { expense(october, it + 1, 10L + it, bank, food, storeId = shop.id, items = listOf(LineItem("a", 10L + it, 1, 0))) }
        expense(october, 20, 1_000, yenCash, traffic, rateText = "0.2155")
        transfer(october, 21, 100, bank, cash)
        transactionRepo.resetCounts()

        val state = monthly.load(october)

        assertEquals(14, state.records.size)
        assertEquals(1, transactionRepo.readsWithItems)
        assertEquals(0, transactionRepo.plainReads)
    }

    // ---- 情境: 載入與切換月份 ----

    private fun pageAt(day: CalendarDate = CalendarDate(2026, 11, 15)) = MonthlyPageModel(monthly) { day }

    @Test
    fun enteringThePageIsLoadingTheCurrentMonthWithNoRows() {
        val page = pageAt()

        val state = page.open()

        assertTrue(state.loading)
        assertEquals(november, state.month)
        assertEquals("2026/11", state.monthText)
        assertNull(state.content)
        assertNull(state.message)
    }

    @Test
    fun aGoodQueryShowsTheRowsOfTheMonthWithoutAMessage() {
        addCalculationExample()
        val page = pageAt(CalendarDate(2026, 10, 15))
        page.open()

        val state = page.load()

        assertFalse(state.loading)
        assertEquals(october, state.month)
        assertEquals(monthly.load(october), state.content)
        assertNull(state.message)
    }

    @Test
    fun aMonthWithoutRecordsGivesAnEmptyContentThatShowsTheNoDataText() {
        val page = pageAt()
        page.open()

        val state = page.load()

        val content = requireNotNull(state.content)
        assertTrue(content.isEmpty)
        assertEquals("本月無資料", MonthlyViewModel.NO_DATA_TEXT)
        assertEquals("本月無資料", content.expenseEmptyText)
        assertEquals("本月無資料", content.incomeEmptyText)
    }

    @Test
    fun aMonthWithOnlyExpensesShowsTheNoDataTextForTheIncomeTableOnly() {
        expense(october, 3, 120, bank, food)
        val page = pageAt(CalendarDate(2026, 10, 15))
        page.open()

        val content = requireNotNull(page.load().content)

        assertNull(content.expenseEmptyText)
        assertEquals("本月無資料", content.incomeEmptyText)
    }

    @Test
    fun aMonthWithOnlyIncomeShowsTheNoDataTextForTheExpenseTableOnly() {
        income(october, 25, 50_000, bank)
        val page = pageAt(CalendarDate(2026, 10, 15))
        page.open()

        val content = requireNotNull(page.load().content)

        assertEquals("本月無資料", content.expenseEmptyText)
        assertNull(content.incomeEmptyText)
    }

    @Test
    fun switchingTheMonthLoadsThatMonthAndAcrossYearsToo() {
        addCalculationExample()
        val page = pageAt(CalendarDate(2026, 10, 15))
        page.open()
        page.load()

        val next = page.nextMonth()
        assertTrue(next.loading)
        assertEquals(november, next.month)
        assertNull(next.content)
        assertEquals(monthly.load(november), page.load().content)

        val previous = pageAt(CalendarDate(2027, 1, 5))
        previous.open()
        assertEquals(YearMonth(2026, 12), previous.previousMonth().month)
    }

    @Test
    fun aFailedQueryAfterAGoodOneKeepsTheEarlierRowsAndTheEarlierMonthAndGivesTheErrorMessage() {
        addCalculationExample()
        val page = pageAt(CalendarDate(2026, 10, 15))
        page.open()
        val good = page.load()
        page.nextMonth()
        transactionRepo.failReads = true

        val state = page.load()

        assertFalse(state.loading)
        assertEquals(october, state.month)
        assertEquals("2026/10", state.monthText)
        assertEquals(good.content, state.content)
        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun theFirstQueryAfterEnteringThatFailsShowsNoRowsTheMessageAndTheCurrentMonth() {
        addCalculationExample()
        val page = pageAt(CalendarDate(2026, 10, 15))
        page.open()
        transactionRepo.failReads = true

        val state = page.load()

        assertFalse(state.loading)
        assertNull(state.content)
        assertEquals(october, state.month)
        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun afterAFirstFailureASwitchThatFailsAgainStaysOnTheCurrentMonthAndOneThatWorksShowsTheRows() {
        addCalculationExample()
        val page = pageAt(CalendarDate(2026, 10, 15))
        page.open()
        transactionRepo.failReads = true
        page.load()

        page.nextMonth()
        val failedAgain = page.load()
        assertEquals(october, failedAgain.month)
        assertNull(failedAgain.content)
        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), failedAgain.message)

        transactionRepo.failReads = false
        page.reload()
        val worked = page.load()
        assertEquals(october, worked.month)
        assertEquals(monthly.load(october), worked.content)
        assertNull(worked.message)
    }

    @Test
    fun aQueryThatWorksAfterAFailureReplacesTheRowsAndClearsTheMessage() {
        addCalculationExample()
        val page = pageAt(CalendarDate(2026, 10, 15))
        page.open()
        page.load()
        page.nextMonth()
        transactionRepo.failReads = true
        page.load()
        transactionRepo.failReads = false

        page.nextMonth()
        val state = page.load()

        assertEquals(november, state.month)
        assertEquals(monthly.load(november), state.content)
        assertNull(state.message)
    }

    @Test
    fun enteringThePageAgainStartsWithoutTheRowsOfTheEarlierVisit() {
        addCalculationExample()
        val page = pageAt(CalendarDate(2026, 10, 15))
        page.open()
        page.load()
        transactionRepo.failReads = true

        page.open()
        val state = page.load()

        assertNull(state.content)
        assertEquals(october, state.month)
        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun aReloadReadsTheMonthInViewAgainAndKeepsItsRowsWhenTheReadFails() {
        val page = pageAt(CalendarDate(2026, 10, 15))
        page.open()
        page.load()
        expense(october, 3, 120, bank, food)

        assertTrue(page.reload().loading)
        val fresh = page.load()
        assertEquals(1, fresh.content?.records?.size)

        page.reload()
        transactionRepo.failReads = true
        val failed = page.load()
        assertEquals(fresh.content, failed.content)
        assertEquals(october, failed.month)
        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), failed.message)
    }

    @Test
    fun aCancelledQueryIsNoFailureAndGivesNoMessage() {
        val cancelling = MonthlyPageModel(MonthlyViewModel(MonthlyService(CancellingRecords(), categoryRepo, accountRepo, storeRepo))) {
            CalendarDate(2026, 10, 15)
        }
        cancelling.open()

        assertFailsWith<CancellationException> { cancelling.load() }
        assertNull(cancelling.state.message)
    }

    @Test
    fun anOlderReadThatEndsAfterANewerSwitchFinishedIsDropped() {
        addCalculationExample()
        val hooked = HookedRecords(transactionRepo)
        val page = MonthlyPageModel(MonthlyViewModel(MonthlyService(hooked, categoryRepo, accountRepo, storeRepo))) {
            CalendarDate(2026, 10, 15)
        }
        page.open()
        // While the read of 2026/10 runs, the user taps 下個月 and the read of 2026/11 ends first.
        hooked.onRead = {
            page.nextMonth()
            page.load()
        }

        val late = page.load()

        assertFalse(late.loading)
        assertEquals(november, late.month)
        assertEquals(monthly.load(november), late.content)
        assertEquals(late, page.state)
        assertNull(late.message)
    }

    @Test
    fun anOlderReadThatEndsWhileANewerSwitchIsStillLoadingChangesNothing() {
        addCalculationExample()
        val hooked = HookedRecords(transactionRepo)
        val page = MonthlyPageModel(MonthlyViewModel(MonthlyService(hooked, categoryRepo, accountRepo, storeRepo))) {
            CalendarDate(2026, 10, 15)
        }
        page.open()
        hooked.onRead = { page.nextMonth() }

        val late = page.load()

        assertTrue(late.loading)
        assertEquals(november, late.month)
        assertNull(late.content)
        assertEquals(monthly.load(november), page.load().content)
        assertEquals(november, page.state.month)
    }

    @Test
    fun anOlderReadThatFailsAfterANewerSwitchStartedGivesNoMessage() {
        val hooked = HookedRecords(transactionRepo)
        val page = MonthlyPageModel(MonthlyViewModel(MonthlyService(hooked, categoryRepo, accountRepo, storeRepo))) {
            CalendarDate(2026, 10, 15)
        }
        page.open()
        hooked.onRead = {
            page.nextMonth()
            transactionRepo.failReads = true
        }

        val late = page.load()
        transactionRepo.failReads = false

        assertTrue(late.loading)
        assertNull(late.message)
        assertEquals(november, page.load().month)
    }

    /** A record repository that runs one action when the next read starts, as a tap that comes while a read runs. */
    private class HookedRecords(private val inner: TransactionRepository) : TransactionRepository by inner {
        var onRead: (() -> Unit)? = null

        override fun getAllWithItems(): List<Transaction> {
            val hook = onRead
            onRead = null
            hook?.invoke()
            return inner.getAllWithItems()
        }
    }

    /** A record repository whose read is cancelled, as when the user leaves the page while it runs. */
    private class CancellingRecords : TransactionRepository by InMemoryTransactionRepository() {
        override fun getAllWithItems(): List<Transaction> = throw CancellationException("left the page")
    }
}
