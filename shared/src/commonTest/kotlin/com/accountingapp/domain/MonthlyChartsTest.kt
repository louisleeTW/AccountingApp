package com.accountingapp.domain

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardPaymentService
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.monthly.MonthlyChartData
import com.accountingapp.domain.monthly.MonthlyChartsService
import com.accountingapp.domain.monthly.RingShares
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.points.PointsService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The data that the tests of the three month charts share: real repositories and services, the accounts, the card, and the records
 * of 計算範例二 (月度檢視-月份清單.md), and the ring example of 2026/09. An account or the card is created when a test first uses it,
 * so a test that never touches one has a database without it.
 */
class ChartsFixture {
    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val transactionRepo = InMemoryTransactionRepository()
    val cardRepo = InMemoryCardRepository()
    val paymentRepo = InMemoryCardPaymentRepository()
    val storeRepo = InMemoryStoreRepository()
    val pointsRepo = InMemoryPointsRecordRepository()
    val accounts = AccountService(accountRepo, pointsRepo, cardRepo)
    val categories = CategoryService(categoryRepo).also { it.ensureFixedCategories() }
    val cards = CardService(cardRepo, accountRepo)
    val transactions = TransactionService(
        transactionRepo, accountRepo, categoryRepo, stores = storeRepo, cards = cardRepo, payments = paymentRepo, pointsRecords = pointsRepo,
    )
    val payments = CardPaymentService(paymentRepo, cardRepo, accountRepo, records = transactionRepo)
    val points = PointsService(pointsRepo, accountRepo)

    val checking: Account by lazy { accounts.create("活存甲", AccountType.CURRENT, 10_000) }
    val cash: Account by lazy { accounts.create("現金乙", AccountType.CASH, 2_000) }
    val usd: Account by lazy { accounts.create("美元丙", AccountType.CURRENT, 10_000, currency = Currency.USD, initialRate = rate("31.00")) }
    val jpy: Account by lazy { accounts.create("日圓丁", AccountType.CURRENT, 500_000, currency = Currency.JPY, initialRate = rate("0.2000")) }
    val pointsAccount: Account by lazy { accounts.create("點數戊", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0) }
    val card: Card by lazy {
        cards.create(CardDraft("信用卡丁", checking.id, rewardRate = RewardRate.parse("1"), rewardAccountId = checking.id))
    }

    fun service(
        transactions: TransactionRepository = transactionRepo,
        categories: CategoryRepository = categoryRepo,
        accounts: AccountRepository = accountRepo,
        cards: CardRepository = cardRepo,
        payments: CardPaymentRepository = paymentRepo,
    ) = MonthlyChartsService(transactions, categories, accounts, cards, payments, pointsRepo)

    fun load(month: YearMonth): MonthlyChartData = service().load(month)

    fun rate(text: String) = ExchangeRate.parse(text)

    fun date(month: YearMonth, day: Int) = CalendarDate(month.year, month.month, day)

    fun category(type: CategoryType, name: String): Category =
        categoryRepo.getAll().firstOrNull { it.type == type && it.name == name } ?: categories.add(type, name)

    fun accountRecord(
        type: TransactionType,
        month: YearMonth,
        day: Int,
        amount: Long,
        account: Account,
        categoryName: String,
        rateText: String? = null,
    ): Transaction {
        val categoryType = if (type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        val category = category(categoryType, categoryName)
        return transactions.add(TransactionDraft(type, date(month, day), amount, account.id, categoryId = category.id, rate = rateText?.let(::rate)))
    }

    fun expense(month: YearMonth, day: Int, amount: Long, categoryName: String, account: Account = checking, rateText: String? = null) =
        accountRecord(TransactionType.EXPENSE, month, day, amount, account, categoryName, rateText)

    fun income(month: YearMonth, day: Int, amount: Long, categoryName: String, account: Account = checking, rateText: String? = null) =
        accountRecord(TransactionType.INCOME, month, day, amount, account, categoryName, rateText)

    fun cardExpense(
        month: YearMonth,
        day: Int,
        amount: Long,
        categoryName: String,
        currency: Currency = Currency.TWD,
        rateText: String? = null,
        twdAmount: Long? = null,
    ): Transaction = transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, date(month, day), amount, checking.id, categoryId = category(CategoryType.EXPENSE, categoryName).id,
            cardId = card.id, consumptionCurrency = currency, rate = rateText?.let(::rate), twdAmount = twdAmount,
        ),
    )

    fun refund(month: YearMonth, day: Int, amount: Long, categoryName: String): Transaction = transactions.add(
        TransactionDraft(
            TransactionType.INCOME, date(month, day), amount, checking.id, categoryId = category(CategoryType.INCOME, categoryName).id,
            cardId = card.id,
        ),
    )

    fun transfer(month: YearMonth, day: Int, amount: Long, from: Account, to: Account, fee: Long = 0): Transaction =
        transactions.add(TransactionDraft(TransactionType.TRANSFER, date(month, day), amount, from.id, toAccountId = to.id, fee = fee))

    fun pay(month: YearMonth, day: Int, amount: Long, on: Card = card, from: Account = checking): CardPayment =
        payments.add(on.id, CardPaymentDraft(amount, date(month, day), from.id, ""))

    /** The records A to L of 計算範例二, in an order that is not the order of the dates; L belongs to 2026/11. */
    fun addExampleTwo() {
        val october = YearMonth(2026, 10)
        income(october, 25, 50_000, "薪資") // A
        cardExpense(october, 5, 800, "餐飲") // B, with its reward C of 8
        cardExpense(october, 10, 10_000, "購物", Currency.JPY, "0.2155", twdAmount = 2_155) // D, with its reward E of 22
        refund(october, 12, 300, "其他") // F
        expense(october, 12, 2_000, "交通", usd, "31.50") // G
        transfer(october, 20, 3_000, checking, cash, fee = 15) // H
        pay(october, 20, 2_000) // I
        expense(october, 31, 40, "對帳調整", cash) // J
        points.add(pointsAccount.id, PointsRecordType.INCREASE, 500, date(october, 15)) // K
        expense(YearMonth(2026, 11), 3, 1_000, "交通", usd, "32.00") // L
    }

    /** The ring example of 2026/09: 8,100 of expenses in seven categories, plus a record on each side of the month that must not count. */
    fun addSeptemberRingExample() {
        val september = YearMonth(2026, 9)
        listOf("其他" to 300L, "餐飲" to 3_000L, "居家" to 400L, "交通" to 1_500L, "醫療" to 800L, "購物" to 1_200L, "娛樂" to 900L)
            .forEachIndexed { index, (name, amount) -> expense(september, index + 1, amount, name) }
        expense(YearMonth(2026, 8), 31, 777, "餐飲")
        expense(YearMonth(2026, 10), 1, 777, "餐飲")
    }
}

/** The three month charts (月度檢視-月份清單.md 圖表; decisions D-104, D-106): the figures of the ring, the bars, and the line. */
class MonthlyChartsTest {
    private val fx = ChartsFixture()

    private val september = YearMonth(2026, 9)
    private val october = YearMonth(2026, 10)
    private val november = YearMonth(2026, 11)

    private fun MonthlyChartData.ringOf(type: CategoryType) = if (type == CategoryType.EXPENSE) expense else income

    private fun MonthlyChartData.blocks(type: CategoryType) = ringOf(type).blocks.map { Triple(it.name, it.amount, it.percentText) }

    // ---- ring: blocks and percentages ----

    @Test
    fun theRingOf2026_09GivesTheFiveLargestCategoriesAndOthersWithTheDocumentPercentages() {
        fx.addSeptemberRingExample()

        val data = fx.load(september)

        assertEquals(
            listOf(
                Triple("餐飲", 3_000L, "37.0%"),
                Triple("交通", 1_500L, "18.5%"),
                Triple("購物", 1_200L, "14.8%"),
                Triple("娛樂", 900L, "11.1%"),
                Triple("醫療", 800L, "9.9%"),
                Triple("其他", 700L, "8.6%"),
            ),
            data.blocks(CategoryType.EXPENSE),
        )
        assertEquals(8_100L, data.expense.total)
    }

    @Test
    fun theMergedOthersBlockRoundsItsOwnAmountOnceAndNotTheRoundedPercentagesOfItsMembers() {
        listOf("A" to 5_000L, "B" to 3_000L, "C" to 1_000L, "D" to 500L, "E" to 400L, "F" to 7L, "G" to 7L)
            .forEachIndexed { index, (name, amount) -> fx.expense(october, index + 1, amount, name) }

        val blocks = fx.load(october).expense.blocks

        // Total 9,914. 7 / 9,914 = 0.07 % is 0.1 % for each member alone (0.2 % added); 14 / 9,914 = 0.14 % is 0.1 % for the merged block.
        assertEquals(listOf("50.4%", "30.3%", "10.1%", "5.0%", "4.0%", "0.1%"), blocks.map { it.percentText })
        assertEquals(14L, blocks.last().amount)
        assertEquals(1, blocks.last().percentTenths)
    }

    @Test
    fun onlyTheLastBlockOfTheRingExampleIsTheMergedOthersBlockAndItHoldsTheCategoriesAfterTheFifth() {
        fx.addSeptemberRingExample()

        val blocks = fx.load(september).expense.blocks

        assertEquals(listOf(false, false, false, false, false, true), blocks.map { it.isOthers })
        assertEquals(700L, blocks.last().amount) // 居家 400 and 其他 300
    }

    @Test
    fun theRingOf2026_10ForIncomeGivesTheThreeCategoriesOfExampleTwo() {
        fx.addExampleTwo()

        val data = fx.load(october)

        assertEquals(
            listOf(Triple("薪資", 50_000L, "99.3%"), Triple("其他", 300L, "0.6%"), Triple("信用卡回饋", 30L, "0.1%")),
            data.blocks(CategoryType.INCOME),
        )
        assertEquals(50_330L, data.income.total)
    }

    @Test
    fun theRingOf2026_10ForExpenseGivesTheFiveCategoriesOfExampleTwoWithoutOthers() {
        fx.addExampleTwo()

        val data = fx.load(october)

        assertEquals(
            listOf(
                Triple("購物", 2_155L, "59.2%"),
                Triple("餐飲", 800L, "22.0%"),
                Triple("交通", 630L, "17.3%"),
                Triple("對帳調整", 40L, "1.1%"),
                Triple("手續費", 15L, "0.4%"),
            ),
            data.blocks(CategoryType.EXPENSE),
        )
        assertEquals(3_640L, data.expense.total)
    }

    @Test
    fun aMonthWithFiveCategoriesOrFewerHasNoOthersBlock() {
        listOf("A" to 50L, "B" to 40L, "C" to 30L, "D" to 20L, "E" to 10L).forEachIndexed { index, (name, amount) ->
            fx.expense(october, index + 1, amount, name)
        }

        val five = fx.load(october).expense.blocks
        assertEquals(listOf("A", "B", "C", "D", "E"), five.map { it.name })
        assertTrue(five.none { it.isOthers })

        val fresh = ChartsFixture()
        fresh.expense(october, 1, 50, "A")
        fresh.expense(october, 2, 40, "B")
        assertEquals(listOf("A", "B"), fresh.load(october).expense.blocks.map { it.name })
        assertTrue(fresh.load(october).expense.blocks.none { it.isOthers })
    }

    @Test
    fun aMonthWithSixCategoriesMergesTheSmallestIntoOthers() {
        listOf("A" to 60L, "B" to 50L, "C" to 40L, "D" to 30L, "E" to 20L, "F" to 10L).forEachIndexed { index, (name, amount) ->
            fx.expense(october, index + 1, amount, name)
        }

        val blocks = fx.load(october).expense.blocks

        assertEquals(listOf("A", "B", "C", "D", "E", "其他"), blocks.map { it.name })
        assertEquals(10L, blocks.last().amount)
        assertTrue(blocks.last().isOthers)
    }

    @Test
    fun theBlocksSortByAmountDescendingAndTheCutAfterTheFifthFollowsThatOrder() {
        // Added in a mixed order, so neither the creation order nor the order of the amounts is the sort order.
        listOf("G" to 10L, "B" to 50L, "D" to 30L, "A" to 60L, "C" to 40L, "F" to 5L, "E" to 20L).forEachIndexed { index, (name, amount) ->
            fx.expense(october, index + 1, amount, name)
        }

        val blocks = fx.load(october).expense.blocks

        assertEquals(listOf("A", "B", "C", "D", "E", "其他"), blocks.map { it.name })
        assertEquals(listOf(60L, 50L, 40L, 30L, 20L, 15L), blocks.map { it.amount })
    }

    @Test
    fun categoriesWithTheSameAmountSortByNameAscendingAndTheEarlierNameIsKeptAtTheFifthPlace() {
        // Six categories with the same amount, created in the order C, B, A, F, E, D: the fifth place is a tie with the sixth.
        listOf("C", "B", "A", "F", "E", "D").forEachIndexed { index, name -> fx.expense(october, index + 1, 100, name) }

        val blocks = fx.load(october).expense.blocks

        assertEquals(listOf("A", "B", "C", "D", "E", "其他"), blocks.map { it.name })
        assertEquals(100L, blocks.last().amount) // F
    }

    @Test
    fun aRealCategoryNamedOthersInTheFirstFiveIsABlockOfItsOwnBesideTheMergedOthersBlock() {
        listOf("其他" to 900L, "A" to 800L, "B" to 700L, "C" to 600L, "D" to 500L, "E" to 400L, "F" to 300L)
            .forEachIndexed { index, (name, amount) -> fx.expense(october, index + 1, amount, name) }

        val blocks = fx.load(october).expense.blocks

        assertEquals(listOf("其他", "A", "B", "C", "D", "其他"), blocks.map { it.name })
        assertEquals(listOf(false, false, false, false, false, true), blocks.map { it.isOthers })
        assertEquals(700L, blocks.last().amount)
    }

    @Test
    fun theMergedOthersBlockStaysLastEvenWhenItIsLargerThanTheFifthBlock() {
        listOf("A" to 100L, "B" to 90L, "C" to 80L, "D" to 70L, "E" to 60L, "F" to 55L, "G" to 54L)
            .forEachIndexed { index, (name, amount) -> fx.expense(october, index + 1, amount, name) }

        val blocks = fx.load(october).expense.blocks

        assertEquals(listOf("A", "B", "C", "D", "E", "其他"), blocks.map { it.name })
        assertEquals(109L, blocks.last().amount)
    }

    @Test
    fun theRingOfAMonthCountsTheRecordsFromTheFirstToTheLastDayOnly() {
        fx.addSeptemberRingExample() // 2026/08/31 and 2026/10/01 hold 777 each

        val data = fx.load(september)

        assertEquals(8_100L, data.expense.total)
        assertEquals(3_000L, data.expense.blocks.first().amount)
    }

    @Test
    fun theRingCountsTheForeignRecordByItsOwnRateRoundedHalfUp() {
        // 計算範例 of 月份清單: JPY 1,000 at 0.2155 is 216; with 120, 80, and 50 the month holds 466 of expenses.
        fx.expense(october, 3, 120, "餐飲")
        fx.expense(october, 15, 80, "餐飲")
        fx.expense(october, 31, 50, "交通")
        fx.expense(YearMonth(2026, 11), 1, 70, "餐飲")
        fx.expense(october, 12, 1_000, "餐飲", fx.jpy, "0.2155")

        val data = fx.load(october)

        assertEquals(listOf(Triple("餐飲", 416L, "89.3%"), Triple("交通", 50L, "10.7%")), data.blocks(CategoryType.EXPENSE))
        assertEquals(466L, data.expense.total)
    }

    @Test
    fun aMonthWithNoRecordOfATypeHasAnEmptyRingForThatTypeOnly() {
        fx.income(october, 25, 50_000, "薪資")

        val data = fx.load(october)

        assertTrue(data.expense.isEmpty)
        assertEquals(0L, data.expense.total)
        assertFalse(data.income.isEmpty)
        assertEquals(1, data.income.blocks.size)
    }

    @Test
    fun aMonthWithNoRecordAtAllHasAnEmptyRingForBothTypes() {
        fx.expense(november, 1, 100, "餐飲")

        val data = fx.load(october)

        assertTrue(data.expense.isEmpty)
        assertTrue(data.income.isEmpty)
    }

    @Test
    fun aTransferAndAPaymentMakeNoBlockOfTheRing() {
        fx.addExampleTwo()

        val names = fx.load(october).expense.blocks.map { it.name }

        // The transfer H counts only by its fee (手續費) and the payment I counts nowhere.
        assertEquals(listOf("購物", "餐飲", "交通", "對帳調整", "手續費"), names)
    }

    // ---- ring: the percentage ----

    @Test
    fun thePercentageIsRoundedHalfUpToOneDecimal() {
        // 1 / 16 = 6.25 %, 3 / 16 = 18.75 %, 5 / 10,000 = 0.05 %: each ends on the half of the last place and goes up.
        assertEquals(63, RingShares.percentTenths(1, 16))
        assertEquals(188, RingShares.percentTenths(3, 16))
        // 1 / 8 = 12.5 % needs no rounding.
        assertEquals(125, RingShares.percentTenths(1, 8))
        assertEquals(1, RingShares.percentTenths(5, 10_000))
        // A value below the half goes down.
        assertEquals(0, RingShares.percentTenths(4, 10_000))
        assertEquals(333, RingShares.percentTenths(1, 3))
        assertEquals(667, RingShares.percentTenths(2, 3))
        assertEquals(370, RingShares.percentTenths(3_000, 8_100))
    }

    @Test
    fun thePercentageOfTheWholeTotalIs100AndTheTextHasOneDecimal() {
        assertEquals(1_000, RingShares.percentTenths(8_100, 8_100))
        assertEquals("100.0%", RingShares.percentText(1_000))
        assertEquals("0.0%", RingShares.percentText(0))
        assertEquals("0.5%", RingShares.percentText(5))
        assertEquals("6.3%", RingShares.percentText(63))
        assertEquals("37.0%", RingShares.percentText(370))
    }

    @Test
    fun thePercentageOfAnAmountOfZeroOrOfATotalOfZeroIsZero() {
        assertEquals(0, RingShares.percentTenths(0, 100))
        assertEquals(0, RingShares.percentTenths(0, 0))
        assertEquals(0, RingShares.percentTenths(5, 0))
    }

    @Test
    fun thePercentageDoesNotOverflowForAmountsNearTheLimitOfA64BitInteger() {
        assertEquals(333, RingShares.percentTenths(3_000_000_000_000_000_000, 9_000_000_000_000_000_000))
        assertEquals(500, RingShares.percentTenths(Long.MAX_VALUE / 2, Long.MAX_VALUE))
        assertEquals(1_000, RingShares.percentTenths(Long.MAX_VALUE - 1, Long.MAX_VALUE))
        assertEquals(1_000, RingShares.percentTenths(Long.MAX_VALUE, Long.MAX_VALUE))
        assertEquals(0, RingShares.percentTenths(1, Long.MAX_VALUE))
    }

    // ---- bars ----

    @Test
    fun theBarsOf2026_10GiveTheIncomeAndTheExpenseOfExampleTwo() {
        fx.addExampleTwo()

        val last = fx.load(october).bars.last()

        assertEquals(october, last.month)
        assertEquals(50_330L, last.income)
        assertEquals(3_640L, last.expense)
    }

    @Test
    fun theBarsAreTheSelectedMonthAndTheElevenMonthsBeforeItInOrder() {
        val months = fx.load(october).bars.map { it.month }

        assertEquals(12, months.size)
        assertEquals(
            listOf(
                YearMonth(2025, 11), YearMonth(2025, 12), YearMonth(2026, 1), YearMonth(2026, 2), YearMonth(2026, 3), YearMonth(2026, 4),
                YearMonth(2026, 5), YearMonth(2026, 6), YearMonth(2026, 7), YearMonth(2026, 8), YearMonth(2026, 9), YearMonth(2026, 10),
            ),
            months,
        )
    }

    @Test
    fun theBarsOfAMarchStartInTheAprilOfTheYearBefore() {
        val months = fx.load(YearMonth(2026, 3)).bars.map { it.month }

        assertEquals(YearMonth(2025, 4), months.first())
        assertEquals(YearMonth(2026, 3), months.last())
        assertEquals(12, months.size)
    }

    @Test
    fun theBarsOfAFutureMonthEndWithThatMonth() {
        val months = fx.load(YearMonth(2027, 6)).bars.map { it.month }

        assertEquals(YearMonth(2026, 7), months.first())
        assertEquals(YearMonth(2027, 6), months.last())
    }

    @Test
    fun theMonthsWithoutARecordHaveIncomeAndExpenseOfZero() {
        fx.addExampleTwo()

        val bars = fx.load(october).bars

        assertTrue(bars.dropLast(1).all { it.income == 0L && it.expense == 0L })
    }

    @Test
    fun eachBarHoldsTheIncomeAndTheExpenseOfItsOwnMonth() {
        // The expense of the nth month of the window is 100 + n, the income is 1,000 + n.
        val first = YearMonth(2025, 11)
        var month = first
        for (n in 0 until 12) {
            fx.expense(month, 15, 100L + n, "餐飲")
            fx.income(month, 16, 1_000L + n, "薪資")
            month = month.next()
        }

        val bars = fx.load(october).bars

        assertEquals((0 until 12).map { 100L + it }, bars.map { it.expense })
        assertEquals((0 until 12).map { 1_000L + it }, bars.map { it.income })
    }

    @Test
    fun theFirstDayOfTheFirstMonthAndTheLastDayOfTheSelectedMonthCountAndTheDaysOutsideDoNot() {
        fx.expense(YearMonth(2025, 10), 31, 1_000, "餐飲") // one day before the window
        fx.expense(YearMonth(2025, 11), 1, 11, "餐飲") // first day of the window
        fx.expense(october, 31, 22, "餐飲") // last day of the window
        fx.expense(november, 1, 1_000, "餐飲") // one day after the window
        fx.income(YearMonth(2025, 10), 31, 1_000, "薪資")
        fx.income(YearMonth(2025, 11), 1, 33, "薪資")
        fx.income(october, 31, 44, "薪資")
        fx.income(november, 1, 1_000, "薪資")

        val bars = fx.load(october).bars

        assertEquals(11L, bars.first().expense)
        assertEquals(33L, bars.first().income)
        assertEquals(22L, bars.last().expense)
        assertEquals(44L, bars.last().income)
        assertEquals(33L, bars.sumOf { it.expense })
        assertEquals(77L, bars.sumOf { it.income })
    }

    @Test
    fun aTransferFeeAndAnAdjustmentCountInTheExpenseBarAndARewardAndARefundInTheIncomeBar() {
        // Each kind of record alone in its own month, so that no other record can give the same value.
        fx.transfer(YearMonth(2026, 7), 5, 3_000, fx.checking, fx.cash, fee = 15)
        fx.expense(YearMonth(2026, 8), 5, 40, "對帳調整", fx.cash)
        fx.cardExpense(YearMonth(2026, 9), 5, 800, "餐飲")
        fx.refund(october, 12, 300, "其他")

        val bars = fx.load(october).bars.associateBy { it.month }

        // The transfer counts only by its fee, and the transfer itself counts in no bar.
        assertEquals(0L, bars.getValue(YearMonth(2026, 7)).income)
        assertEquals(15L, bars.getValue(YearMonth(2026, 7)).expense)
        assertEquals(0L, bars.getValue(YearMonth(2026, 8)).income)
        assertEquals(40L, bars.getValue(YearMonth(2026, 8)).expense)
        // A card expense is an expense of 800 and its reward of 1 % is an income of 8.
        assertEquals(8L, bars.getValue(YearMonth(2026, 9)).income)
        assertEquals(800L, bars.getValue(YearMonth(2026, 9)).expense)
        // A refund of a card record is an income and no expense.
        assertEquals(300L, bars.getValue(october).income)
        assertEquals(0L, bars.getValue(october).expense)
    }

    @Test
    fun theBarsAreEmptyOnlyWhenTheIncomeAndTheExpenseOfAllTwelveMonthsAreZero() {
        assertTrue(fx.load(october).barsAreEmpty)

        fx.expense(YearMonth(2025, 11), 1, 5, "餐飲")
        assertFalse(fx.load(october).barsAreEmpty)
    }

    @Test
    fun aRecordOneMonthBeforeTheWindowOrAfterItLeavesTheBarsEmpty() {
        fx.expense(YearMonth(2025, 10), 15, 5, "餐飲")
        fx.income(november, 15, 5, "薪資")

        assertTrue(fx.load(october).barsAreEmpty)
    }

    @Test
    fun aWindowWithOnlyIncomeIsNotEmpty() {
        fx.income(october, 31, 5, "薪資")

        assertFalse(fx.load(october).barsAreEmpty)
    }

    // ---- line ----

    @Test
    fun theLinePointOf2026_10GivesTotalAssets62495AndUnpaid655AndNetAssets61840() {
        fx.addExampleTwo()

        val point = fx.load(october).netAssets.last()

        assertEquals(october, point.month)
        assertEquals(62_495L, point.totalAssets)
        assertEquals(655L, point.cardUnpaid)
        assertEquals(61_840L, point.netAssets)
    }

    @Test
    fun theLineHasTwelvePointsFromTheEleventhMonthBeforeToTheSelectedMonth() {
        fx.checking

        val months = fx.load(october).netAssets.map { it.month }

        assertEquals(12, months.size)
        assertEquals(YearMonth(2025, 11), months.first())
        assertEquals(october, months.last())
        assertEquals(months.sorted(), months)
    }

    @Test
    fun theLinePointOf2026_09HoldsOnlyTheInitialValuesAndTheInitialRateOfTheForeignAccount() {
        fx.addExampleTwo()

        val point = fx.load(october).netAssets.single { it.month == september }

        // 10,000 + 2,000 + USD 100.00 x the initial rate 31.00; the first record with a rate (G) is dated 2026/10/12.
        assertEquals(15_100L, point.totalAssets)
        assertEquals(0L, point.cardUnpaid)
        assertEquals(15_100L, point.netAssets)
    }

    @Test
    fun theLinePointOf2026_11TakesTheRecordOfNovemberAndItsRate() {
        fx.addExampleTwo()

        val point = fx.load(november).netAssets.last()

        // 美元丙: USD 100.00 - 20.00 - 10.00 = USD 70.00 x the latest rate 32.00 (record L) = 2,240; 活存甲 55,015; 現金乙 4,960.
        assertEquals(62_215L, point.totalAssets)
        assertEquals(655L, point.cardUnpaid)
        assertEquals(61_560L, point.netAssets)
    }

    @Test
    fun theLinePointOf2026_10IgnoresTheRecordOfNovemberAndKeepsTheRateOfRecordG() {
        fx.addExampleTwo()

        val seenFromOctober = fx.load(october).netAssets.last()
        val seenFromNovember = fx.load(november).netAssets.first { it.month == YearMonth(2026, 10) }

        assertEquals(seenFromOctober, seenFromNovember)
        assertEquals(62_495L, seenFromNovember.totalAssets)
    }

    @Test
    fun theLinePointsAfterTheLastRecordKeepTheLastValue() {
        fx.addExampleTwo()

        val points = fx.load(YearMonth(2027, 2)).netAssets

        assertEquals(12, points.size)
        assertEquals(listOf(61_560L), points.filter { it.month >= november }.map { it.netAssets }.distinct())
    }

    @Test
    fun aRecordOnTheLastDayOfTheMonthCountsInThatPointAndOneOnTheNextDayDoesNot() {
        fx.expense(october, 31, 40, "餐飲", fx.cash) // J-like: counts in 2026/10
        fx.expense(november, 1, 1_000, "餐飲", fx.cash) // counts from 2026/11

        val points = fx.load(november).netAssets

        assertEquals(1_960L, points.single { it.month == october }.totalAssets)
        assertEquals(960L, points.single { it.month == november }.totalAssets)
        assertEquals(2_000L, points.single { it.month == september }.totalAssets)
    }

    @Test
    fun theRateOfARecordOnTheLastDayOfTheMonthIsTheLatestRateOfThatPointAndTheRateOfTheNextDayIsNot() {
        val cashT = fx.accounts.create("Cash T", AccountType.CASH, 2_000)
        val dollarU = fx.accounts.create("Dollar U", AccountType.CURRENT, 1_000, currency = Currency.USD, initialRate = fx.rate("30.00"))
        fx.expense(october, 31, 100, "餐飲", cashT)
        fx.expense(november, 1, 200, "餐飲", cashT)
        fx.expense(october, 31, 100, "交通", dollarU, "31.00") // USD 1.00 at the rate 31.00 on the last day
        fx.expense(november, 1, 100, "交通", dollarU, "33.00") // USD 1.00 at the rate 33.00 on the first day of the next month

        val points = fx.load(november).netAssets

        // 2,000 + USD 10.00 x the initial rate 30.00.
        assertEquals(2_300L, points.single { it.month == september }.totalAssets)
        // 1,900 + USD 9.00 x 31.00: the record of 10/31 counts, and its rate is the latest rate of the point.
        assertEquals(2_179L, points.single { it.month == october }.totalAssets)
        // 1,700 + USD 8.00 x 33.00.
        assertEquals(1_964L, points.single { it.month == november }.totalAssets)
    }

    @Test
    fun aRecordOnTheLastDayOfDecemberCountsInThePointOfDecemberAndOneOnTheFirstOfJanuaryDoesNot() {
        val cashY = fx.accounts.create("Cash Y", AccountType.CASH, 1_000)
        fx.expense(YearMonth(2026, 12), 31, 10, "餐飲", cashY)
        fx.expense(YearMonth(2027, 1), 1, 5, "餐飲", cashY)

        val points = fx.load(YearMonth(2027, 1)).netAssets

        assertEquals(YearMonth(2026, 12), points[points.lastIndex - 1].month)
        assertEquals(990L, points.single { it.month == YearMonth(2026, 12) }.totalAssets)
        assertEquals(985L, points.single { it.month == YearMonth(2027, 1) }.totalAssets)
        assertEquals(1_000L, points.single { it.month == YearMonth(2026, 11) }.totalAssets)
    }

    @Test
    fun aPaymentAndACardRecordCountInTheUnpaidAmountOfTheMonthOfTheirDateAndAfter() {
        fx.cardExpense(october, 31, 500, "餐飲")
        fx.pay(november, 1, 200)

        val points = fx.load(november).netAssets

        assertEquals(0L, points.single { it.month == september }.cardUnpaid)
        assertEquals(500L, points.single { it.month == october }.cardUnpaid)
        assertEquals(300L, points.single { it.month == november }.cardUnpaid)
    }

    @Test
    fun aPaymentOnTheLastDayOfTheMonthCountsInThatPointAndOneOnTheNextDayDoesNot() {
        fx.cardExpense(october, 5, 500, "餐飲")
        fx.pay(october, 31, 200)
        fx.pay(november, 1, 100)

        val points = fx.load(november).netAssets

        assertEquals(300L, points.single { it.month == october }.cardUnpaid)
        assertEquals(200L, points.single { it.month == november }.cardUnpaid)
        // The deduct account falls by the payment in the month of the payment as well.
        assertEquals(9_805L, points.single { it.month == october }.totalAssets) // 10,000 + reward 5 - 200
        assertEquals(9_705L, points.single { it.month == november }.totalAssets)
    }

    @Test
    fun anOverpaidCardCountsAsANegativeUnpaidAmountSoItRaisesTheNetAssets() {
        fx.pay(october, 10, 1_000)

        val point = fx.load(october).netAssets.last()

        // 活存甲 10,000 - 1,000 paid = 9,000; the card is overpaid by 1,000, so the unpaid amount is -1,000 and 淨資產 = 9,000 - (-1,000).
        assertEquals(9_000L, point.totalAssets)
        assertEquals(-1_000L, point.cardUnpaid)
        assertEquals(10_000L, point.netAssets)
    }

    @Test
    fun theUnpaidAmountsOfSeveralCardsAreSummedAndAnOverpaidOneLowersTheSum() {
        val second = fx.cards.create(CardDraft("信用卡己", fx.checking.id))
        fx.cardExpense(october, 5, 700, "餐飲")
        fx.pay(october, 6, 1_000, on = second)

        val point = fx.load(october).netAssets.last()

        assertEquals(-300L, point.cardUnpaid) // 700 + (-1,000)
    }

    @Test
    fun theNetAssetsCanBeNegative() {
        fx.cardExpense(october, 5, 25_000, "餐飲")

        val point = fx.load(october).netAssets.last()

        // The card pays a reward of 1 % (250) into 活存甲, which is part of the assets.
        assertEquals(10_250L, point.totalAssets)
        assertEquals(25_000L, point.cardUnpaid)
        assertEquals(-14_750L, point.netAssets)
    }

    @Test
    fun theInitialUnpaidAmountOfACardCountsInEveryPoint() {
        fx.cards.create(CardDraft("信用卡庚", fx.checking.id, initialUnpaid = 400))

        val points = fx.load(october).netAssets

        assertEquals(List(12) { 400L }, points.map { it.cardUnpaid })
    }

    @Test
    fun anArchivedAccountAndItsRecordsAreNotInTheLine() {
        fx.expense(october, 5, 300, "餐飲", fx.cash)
        fx.checking
        fx.accountRepo.save(fx.cash.copy(archived = true))

        val point = fx.load(october).netAssets.last()

        assertEquals(10_000L, point.totalAssets)
    }

    @Test
    fun anArchivedCardIsNotInTheUnpaidAmountOfTheLine() {
        fx.cardExpense(october, 5, 500, "餐飲")
        fx.cardRepo.save(fx.card.copy(archived = true))

        val point = fx.load(october).netAssets.last()

        // The reward of 5 stays in the assets; the unpaid 500 of the archived card does not count.
        assertEquals(0L, point.cardUnpaid)
        assertEquals(10_005L, point.netAssets)
    }

    @Test
    fun anArchivedAccountKeepsItsRecordsInTheRingAndTheBarsButNotInTheLine() {
        fx.checking
        fx.expense(october, 5, 300, "餐飲", fx.cash)
        fx.accountRepo.save(fx.cash.copy(archived = true))

        val data = fx.load(october)

        assertEquals(300L, data.expense.total)
        assertEquals(listOf("餐飲" to 300L), data.expense.blocks.map { it.name to it.amount })
        assertEquals(300L, data.bars.last().expense)
        assertEquals(10_000L, data.netAssets.last().totalAssets)
    }

    @Test
    fun anArchivedCardKeepsItsRecordsInTheRingAndTheBarsButNotInTheUnpaidAmountOfTheLine() {
        fx.cardExpense(october, 5, 500, "餐飲")
        fx.cardRepo.save(fx.card.copy(archived = true))

        val data = fx.load(october)

        assertEquals(500L, data.expense.total)
        assertEquals(listOf("餐飲" to 500L), data.expense.blocks.map { it.name to it.amount })
        assertEquals(500L, data.bars.last().expense)
        assertEquals(0L, data.netAssets.last().cardUnpaid)
    }

    @Test
    fun aDisabledCategoryKeepsItsBlockInTheRingAndItsAmountInTheBars() {
        fx.expense(october, 3, 120, "餐飲")
        fx.expense(october, 4, 80, "交通")
        fx.categories.disable(fx.category(CategoryType.EXPENSE, "餐飲").id)

        val data = fx.load(october)

        assertEquals(listOf("餐飲" to 120L, "交通" to 80L), data.expense.blocks.map { it.name to it.amount })
        assertEquals(200L, data.expense.total)
        assertEquals(200L, data.bars.last().expense)
    }

    @Test
    fun aPointsAccountIsNeverInTheTotalAssets() {
        fx.checking
        fx.points.add(fx.pointsAccount.id, PointsRecordType.INCREASE, 5_000, fx.date(october, 3))

        val point = fx.load(october).netAssets.last()

        assertEquals(10_000L, point.totalAssets)
    }

    @Test
    fun theLineHasValuesInEveryPointForAMonthWithoutAnyRecord() {
        fx.checking
        fx.cash

        val points = fx.load(october).netAssets

        assertEquals(List(12) { 12_000L }, points.map { it.netAssets })
    }

    @Test
    fun aTransferBetweenATwdAndAForeignAccountMovesTheLatestRateOfTheForeignAccount() {
        // A transfer with a rate counts for the latest rate of the foreign account (the rule of the account balance).
        fx.usd
        fx.transactions.add(
            TransactionDraft(
                TransactionType.TRANSFER, fx.date(october, 10), 3_150, fx.checking.id, toAccountId = fx.usd.id,
                rate = fx.rate("31.50"), amountIn = 10_000,
            ),
        )

        val point = fx.load(october).netAssets.last()

        // 活存甲 10,000 - 3,150 = 6,850; 美元丙 USD 200.00 x 31.50 = 6,300.
        assertEquals(13_150L, point.totalAssets)
    }

    // ---- line: the empty state ----

    @Test
    fun theLineIsEmptyWithoutAnyAccountAndWithoutAnyCard() {
        assertTrue(fx.load(october).netAssets.isEmpty())
    }

    @Test
    fun theLineIsEmptyWhenEveryAccountAndEveryCardIsArchived() {
        fx.card
        fx.accountRepo.save(fx.checking.copy(archived = true))
        fx.cardRepo.save(fx.card.copy(archived = true))

        assertTrue(fx.load(october).netAssets.isEmpty())
    }

    @Test
    fun theLineIsEmptyWhenThereIsOnlyAPointsAccount() {
        fx.pointsAccount

        assertTrue(fx.load(october).netAssets.isEmpty())
    }

    @Test
    fun theLineHasPointsWhenThereIsOnlyOneActiveAccount() {
        fx.cash

        assertEquals(12, fx.load(october).netAssets.size)
    }

    @Test
    fun theLineHasPointsWhenThereIsOnlyAnActiveCardWhoseBoundAccountIsArchived() {
        fx.cardExpense(october, 5, 500, "餐飲")
        fx.accountRepo.save(fx.checking.copy(archived = true))

        val points = fx.load(october).netAssets

        assertEquals(12, points.size)
        assertEquals(-500L, points.last().netAssets)
    }

    @Test
    fun aNetAssetsSumThatDoesNotFitInA64BitIntegerFailsTheLoad() {
        // The repositories do not check ranges, so a value near the limit can be stored by hand.
        fx.accountRepo.save(
            Account(id = "big", name = "大", type = AccountType.CURRENT, initialBalance = 9_000_000_000_000_000_000),
        )
        fx.cardRepo.save(Card(id = "owe", name = "欠", boundAccountId = "big", initialUnpaid = -9_000_000_000_000_000_000))

        val error = errorOf { fx.load(october) }

        assertEquals(DomainError.TwdValueOutOfRange, error)
    }

    @Test
    fun aCardWithTheSmallestPossibleUnpaidAmountFailsTheLoadInsteadOfShowingAWrongNetAssets() {
        fx.accountRepo.save(Account(id = "a", name = "甲", type = AccountType.CURRENT, initialBalance = 5))
        fx.cardRepo.save(Card(id = "c", name = "乙", boundAccountId = "a", initialUnpaid = Long.MIN_VALUE))

        val error = errorOf { fx.load(october) }

        assertEquals(DomainError.TwdValueOutOfRange, error)
    }

    @Test
    fun theUnpaidAmountsOfTwoCardsThatDoNotFitInA64BitIntegerTogetherFailTheLoad() {
        fx.cardRepo.save(Card(id = "c1", name = "甲", boundAccountId = "a", initialUnpaid = 5_000_000_000_000_000_000))
        fx.cardRepo.save(Card(id = "c2", name = "乙", boundAccountId = "a", initialUnpaid = 5_000_000_000_000_000_000))

        val error = errorOf { fx.load(october) }

        assertEquals(DomainError.TwdValueOutOfRange, error)
    }

    // ---- one read ----

    @Test
    fun theThreeChartsComeFromOneLoadSoAFailingReadFailsAllOfThem() {
        fx.addExampleTwo()
        val failing = object : CardRepository by fx.cardRepo {
            override fun getAll(): List<Card> = throw IllegalStateException("cannot read")
        }

        val result = runCatching { fx.service(cards = failing).load(october) }

        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }
}
