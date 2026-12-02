package com.accountingapp.domain.budget

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardRecordWorld
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The stage-4 used amounts and rows of the budget page (預算管理.md 計算規則, 跨功能, 後續階段; 預算管理-預算.md 帳戶預算, 分類預算;
 * 帳戶管理.md 每月預算; 收支分類.md 固定分類; D-80, D-91, D-93, D-96, D-108). The month is 2026/11.
 */
class BudgetStage4Test {
    private val world = CardRecordWorld()
    private val budgets = BudgetService(InMemoryBudgetRepository(), world.accounts, world.categories, world.transactionRepository)
    private val november = YearMonth(2026, 11)

    init {
        world.categories.ensureFixedCategories()
    }

    private fun day(month: Int, day: Int, year: Int = 2026) = CalendarDate(year, month, day)

    private fun fixed(type: CategoryType, name: String): Category = world.categories.list(type).first { it.fixed && it.name == name }

    private val fee get() = fixed(CategoryType.EXPENSE, "手續費")
    private val adjustment get() = fixed(CategoryType.EXPENSE, "對帳調整")

    private fun accountRow(id: String, month: YearMonth = november) = budgets.accountRows(month).single { it.targetId == id }

    private fun categoryRow(id: String, month: YearMonth = november) = budgets.categoryRows(month).single { it.targetId == id }

    private fun accountBudget(account: Account, amount: Long) = budgets.setAmount(BudgetTarget.account(account.id), november, amount)

    private fun categoryBudget(category: Category, amount: Long) = budgets.setAmount(BudgetTarget.category(category.id), november, amount)

    private fun expense(account: Account, amount: Long, date: CalendarDate, category: Category = world.food): Transaction =
        world.transactions.add(TransactionDraft(TransactionType.EXPENSE, date, amount, account.id, categoryId = category.id))

    private fun income(account: Account, amount: Long, date: CalendarDate, category: Category = world.salary): Transaction =
        world.transactions.add(TransactionDraft(TransactionType.INCOME, date, amount, account.id, categoryId = category.id))

    private fun transfer(from: Account, to: Account, amount: Long, date: CalendarDate, feeAmount: Long = 0): Transaction =
        world.transactions.add(TransactionDraft(TransactionType.TRANSFER, date, amount, from.id, toAccountId = to.id, fee = feeAmount))

    private fun cardExpense(card: Card, account: Account, amount: Long, date: CalendarDate, category: Category = world.food): Transaction =
        world.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, date, amount, account.id, categoryId = category.id, cardId = card.id),
        )

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    // ---- the second example of 計算規則 ----

    /** 現金 budget 5,000; 銀行 10,000; 玉山 bound to 銀行; 餐飲 8,000; 手續費 100; 對帳調整 1,000; the five records of the example. */
    private fun buildSecondExample() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        val yushan = world.card(bank, "玉山")
        accountBudget(cash, 5_000)
        accountBudget(bank, 10_000)
        categoryBudget(world.food, 8_000)
        categoryBudget(fee, 100)
        categoryBudget(adjustment, 1_000)
        transfer(cash, bank, 2_000, day(11, 5), feeAmount = 15)
        cardExpense(yushan, bank, 1_800, day(11, 8))
        world.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day(11, 12), 1_000, bank.id, categoryId = world.food.id, cardId = yushan.id,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.5"), twdAmount = 315,
            ),
        )
        expense(cash, 40, day(11, 30), adjustment)
        world.payments.add(yushan.id, CardPaymentDraft(2_115, day(12, 5), bank.id))
    }

    @Test
    fun secondExampleGivesCash55Remaining4945() {
        buildSecondExample()

        val row = budgets.accountRows(november).single { it.name == "現金" }

        assertEquals(5_000L, row.budget)
        assertEquals(55L, row.used)
        assertEquals(4_945L, row.remaining)
        assertFalse(row.overspent)
    }

    @Test
    fun secondExampleGivesBank2115Remaining7885() {
        buildSecondExample()

        val row = budgets.accountRows(november).single { it.name == "銀行" }

        assertEquals(10_000L, row.budget)
        assertEquals(2_115L, row.used)
        assertEquals(7_885L, row.remaining)
    }

    @Test
    fun secondExampleGivesFood2115Remaining5885() {
        buildSecondExample()

        val row = budgets.categoryRows(november).single { it.name == "餐飲" }

        assertEquals(8_000L, row.budget)
        assertEquals(2_115L, row.used)
        assertEquals(5_885L, row.remaining)
    }

    @Test
    fun secondExampleGivesFee15Remaining85() {
        buildSecondExample()

        val row = budgets.categoryRows(november).single { it.name == "手續費" }

        assertEquals(100L, row.budget)
        assertEquals(15L, row.used)
        assertEquals(85L, row.remaining)
    }

    @Test
    fun secondExampleGivesAdjustment40Remaining960() {
        buildSecondExample()

        val row = budgets.categoryRows(november).single { it.name == "對帳調整" }

        assertEquals(1_000L, row.budget)
        assertEquals(40L, row.used)
        assertEquals(960L, row.remaining)
    }

    @Test
    fun secondExampleHasNoRowForTheCardAndNoOtherAccountAndOnlyTheThreeExpenseCategoryRowsHaveAUsedAmount() {
        buildSecondExample()

        assertEquals(listOf("現金", "銀行"), budgets.accountRows(november).map { it.name }.sorted())
        assertEquals(listOf("手續費", "對帳調整"), budgets.categoryRows(november).take(2).map { it.name })
        assertTrue(budgets.categoryRows(november).none { it.used != 0L && it.name !in setOf("餐飲", "手續費", "對帳調整") })
    }

    @Test
    fun theCardPaymentOfTheSecondExampleInNovemberAddsNothingToAnyRow() {
        buildSecondExample()
        val before = budgets.rows(november)
        val bank = world.accountRepository.getAll().single { it.name == "銀行" }
        val yushan = world.cardRepository.getAll().single()

        world.payments.add(yushan.id, CardPaymentDraft(500, day(11, 20), bank.id))

        assertEquals(before, budgets.rows(november))
    }

    // ---- 帳戶預算的已用金額 ----

    @Test
    fun anAccountUsedAmountIsTheSumOfItsExpensesOfTheMonth() {
        val cash = world.cash("現金", 0)
        expense(cash, 1_200, day(11, 3))
        expense(cash, 300, day(11, 15))

        assertEquals(1_500L, accountRow(cash.id).used)
    }

    @Test
    fun incomeAndTheTransferAmountAreNotInTheUsedAmountOfAnAccount() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        income(cash, 50_000, day(11, 20))
        transfer(cash, bank, 1_000, day(11, 22))

        assertEquals(0L, accountRow(cash.id).used)
        assertEquals(0L, accountRow(bank.id).used)
    }

    @Test
    fun aTransferFeeCountsForTheSourceAccountAndNotForTheTargetAccount() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        transfer(cash, bank, 2_000, day(11, 5), feeAmount = 15)

        assertEquals(15L, accountRow(cash.id).used)
        assertEquals(0L, accountRow(bank.id).used)
    }

    @Test
    fun aTransferFeeAddsToTheExpensesOfTheSourceAccount() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        expense(cash, 100, day(11, 1))
        transfer(cash, bank, 2_000, day(11, 5), feeAmount = 15)
        transfer(cash, bank, 500, day(11, 6), feeAmount = 10)

        assertEquals(125L, accountRow(cash.id).used)
    }

    @Test
    fun aTransferFeeOfTheSmallestAmount1Counts() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        transfer(cash, bank, 2_000, day(11, 5), feeAmount = 1)

        assertEquals(1L, accountRow(cash.id).used)
        assertEquals(1L, categoryRow(fee.id).used)
    }

    @Test
    fun aTransferWithoutAFeeAddsNothing() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        transfer(cash, bank, 2_000, day(11, 5))

        assertEquals(0L, accountRow(cash.id).used)
        assertEquals(0L, categoryRow(fee.id).used)
    }

    @Test
    fun theFeeOfATransferOutOfAForeignAccountIsTheFeeTimesTheRateOfTheRecordRoundedHalfUp() {
        val usd = world.usd("美元", 50_000)
        val bank = world.current("銀行", 0)
        world.transactions.add(
            TransactionDraft(
                TransactionType.TRANSFER, day(11, 7), 10_000, usd.id, toAccountId = bank.id,
                rate = ExchangeRate.parse("32.15"), amountIn = 3_215, fee = 100,
            ),
        )

        // 1.00 USD x 32.15 = 32.15 -> 32; the transfer amount of 100.00 USD is not counted
        assertEquals(32L, accountRow(usd.id).used)
        assertEquals(32L, categoryRow(fee.id).used)
    }

    @Test
    fun theFeeOfATransferIntoAForeignAccountIsAmountInTwdAndCountsForTheTwdSource() {
        val usd = world.usd("美元", 0)
        val bank = world.current("銀行", 0)
        world.transactions.add(
            TransactionDraft(
                TransactionType.TRANSFER, day(11, 7), 3_215, bank.id, toAccountId = usd.id,
                rate = ExchangeRate.parse("32.15"), amountIn = 10_000, fee = 15,
            ),
        )

        assertEquals(15L, accountRow(bank.id).used)
        assertEquals(0L, accountRow(usd.id).used)
    }

    @Test
    fun aForeignAccountExpenseIsTheAmountTimesTheRateOfTheRecordRoundedHalfUp() {
        val usd = world.usd("美元", 50_000)
        world.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day(11, 18), 2_005, usd.id, categoryId = world.food.id, rate = ExchangeRate.parse("31.5"),
            ),
        )

        assertEquals(632L, accountRow(usd.id).used)
        assertEquals(632L, categoryRow(world.food.id).used)
    }

    @Test
    fun aCardExpenseCountsForTheAccountOfTheRecordOnTheDateOfThePurchase() {
        val bank = world.current("銀行", 0)
        val cash = world.cash("現金", 0)
        val card = world.card(bank, "玉山")
        cardExpense(card, bank, 1_800, day(11, 8))

        assertEquals(1_800L, accountRow(bank.id).used)
        assertEquals(0L, accountRow(cash.id).used)
    }

    @Test
    fun aCardExpenseOfAnotherAccountThanTheBoundOneCountsForTheAccountOfTheRecord() {
        val bank = world.current("銀行", 0)
        val cash = world.cash("現金", 0)
        val card = world.card(bank, "玉山")
        cardExpense(card, cash, 700, day(11, 8))

        assertEquals(700L, accountRow(cash.id).used)
        assertEquals(0L, accountRow(bank.id).used)
    }

    @Test
    fun aCardExpenseStaysOnItsAccountWhenTheCardIsBoundToAnotherAccountLater() {
        val bank = world.current("銀行", 0)
        val other = world.current("活存二", 0)
        val card = world.card(bank, "玉山")
        cardExpense(card, bank, 1_800, day(11, 8))

        world.cards.update(card.id, CardDraft(card.name, other.id))

        assertEquals(1_800L, accountRow(bank.id).used)
        assertEquals(0L, accountRow(other.id).used)
    }

    @Test
    fun aCardExpenseInAForeignCurrencyCountsTheCreditedAmountOfTheRecordNotTheForeignAmount() {
        val bank = world.current("銀行", 0)
        val card = world.card(bank, "玉山")
        world.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day(11, 12), 1_000, bank.id, categoryId = world.food.id, cardId = card.id,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.5"), twdAmount = 315,
            ),
        )

        assertEquals(315L, accountRow(bank.id).used)
        assertEquals(315L, categoryRow(world.food.id).used)
    }

    /**
     * A card expense of USD 10.00 with the 入帳金額 [credited], saved straight into the repository. The service refuses a record whose
     * rate and 入帳金額 disagree and one without a rate, so the budget rows must read the 入帳金額 of the record alone: with the rate 31.5
     * a count by amount x rate gives 315 where the record holds 320.
     */
    private fun foreignCardExpense(
        card: Card, account: Account, date: CalendarDate, category: Category, credited: Long, rate: String? = "31.5",
    ): Transaction {
        val record = Transaction(
            id = "foreign-card-${world.transactionRepository.getAll().size}", type = TransactionType.EXPENSE, date = date, amount = 1_000,
            accountId = account.id, categoryId = category.id, createdOrder = 100L + world.transactionRepository.getAll().size,
            rate = rate?.let(ExchangeRate::parse), cardId = card.id, consumptionCurrency = Currency.USD, twdAmount = credited,
        )
        world.transactionRepository.save(record)
        return record
    }

    @Test
    fun aForeignCardExpenseCountsItsCreditedAmountWhenItDiffersFromTheAmountTimesTheRate() {
        val bank = world.current("銀行", 0)
        val card = world.card(bank, "玉山")
        cardExpense(card, bank, 1_800, day(11, 8))
        foreignCardExpense(card, bank, day(11, 12), world.food, credited = 320)

        // USD 10.00 x 31.5 = 315, but the 入帳金額 of the record is 320
        assertEquals(2_120L, accountRow(bank.id).used)
        assertEquals(2_120L, categoryRow(world.food.id).used)
    }

    @Test
    fun aCardExpenseOnAForeignAccountWithoutARateCountsItsCreditedAmountAndTheRowsCanBeRead() {
        val bank = world.current("銀行", 0)
        val cash = world.cash("現金", 0)
        val usd = world.usd("美元", 0)
        val card = world.card(bank, "玉山")
        val transport = world.categories.add(CategoryType.EXPENSE, "交通")
        accountBudget(usd, 1_000)
        cardExpense(card, bank, 1_800, day(11, 8))
        foreignCardExpense(card, bank, day(11, 12), world.food, credited = 320)
        cardExpense(card, cash, 500, day(11, 15), transport)
        val withoutRate = foreignCardExpense(card, usd, day(11, 16), transport, credited = 320, rate = null)

        assertNull(withoutRate.rate)
        val row = accountRow(usd.id)
        assertEquals(1_000L, row.budget)
        assertEquals(320L, row.used)
        assertEquals(680L, row.remaining)
        assertEquals(2_120L, accountRow(bank.id).used)
        assertEquals(500L, accountRow(cash.id).used)
        assertEquals(2_120L, categoryRow(world.food.id).used)
        assertEquals(820L, categoryRow(transport.id).used)
    }

    @Test
    fun aCardRefundIsIncomeAndCountsInNoBudget() {
        val bank = world.current("銀行", 0)
        val card = world.card(bank, "玉山")
        world.addCardExpense(card, bank, 1_800, day(11, 8))
        world.addCardRefund(card, bank, 500, day(11, 9))

        assertEquals(1_800L, accountRow(bank.id).used)
        assertEquals(1_800L, categoryRow(world.food.id).used)
    }

    @Test
    fun aCardPaymentCountsInNoBudgetOfItsMonth() {
        val bank = world.current("銀行", 0)
        val card = world.card(bank, "玉山")
        world.addCardExpense(card, bank, 1_800, day(11, 8))

        world.payments.add(card.id, CardPaymentDraft(1_800, day(11, 20), bank.id))

        assertEquals(1_800L, accountRow(bank.id).used)
        assertEquals(1_800L, categoryRow(world.food.id).used)
    }

    @Test
    fun aCardExpenseBelongsToTheMonthOfThePurchaseAndNotToTheMonthOfThePayment() {
        val bank = world.current("銀行", 0)
        val card = world.card(bank, "玉山")
        cardExpense(card, bank, 1_800, day(10, 31))
        world.payments.add(card.id, CardPaymentDraft(1_800, day(11, 15), bank.id))

        assertEquals(1_800L, accountRow(bank.id, YearMonth(2026, 10)).used)
        assertEquals(0L, accountRow(bank.id, november).used)
    }

    @Test
    fun theFirstAndTheLastDayOfTheMonthCountAndTheDaysAroundItDoNot() {
        val cash = world.cash("現金", 0)
        expense(cash, 1, day(10, 31))
        expense(cash, 10, day(11, 1))
        expense(cash, 100, day(11, 30))
        expense(cash, 1_000, day(12, 1))

        assertEquals(110L, accountRow(cash.id).used)
        assertEquals(1L, accountRow(cash.id, YearMonth(2026, 10)).used)
        assertEquals(1_000L, accountRow(cash.id, YearMonth(2026, 12)).used)
    }

    @Test
    fun aTransferFeeBelongsToTheMonthOfTheDateOfTheTransfer() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        transfer(cash, bank, 2_000, day(11, 30), feeAmount = 15)
        transfer(cash, bank, 2_000, day(12, 1), feeAmount = 7)

        assertEquals(15L, accountRow(cash.id).used)
        assertEquals(7L, accountRow(cash.id, YearMonth(2026, 12)).used)
        assertEquals(15L, categoryRow(fee.id).used)
        assertEquals(7L, categoryRow(fee.id, YearMonth(2026, 12)).used)
    }

    @Test
    fun aFutureRecordCountsInItsMonth() {
        val cash = world.cash("現金", 0)
        expense(cash, 800, day(3, 1, year = 2099))

        assertEquals(800L, accountRow(cash.id, YearMonth(2099, 3)).used)
    }

    // ---- 分類預算的已用金額 ----

    @Test
    fun aCategoryUsedAmountCoversAllAccountsAndTheArchivedOnes() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        val old = world.current("舊卡", 0)
        expense(cash, 1_200, day(11, 3))
        expense(bank, 2_000, day(11, 10))
        expense(old, 500, day(11, 12))
        world.archiveAccount(old)

        assertEquals(3_700L, categoryRow(world.food.id).used)
    }

    @Test
    fun aCardExpenseCountsInItsCategoryByTheCreditedAmount() {
        val bank = world.current("銀行", 0)
        val card = world.card(bank, "玉山")
        cardExpense(card, bank, 1_800, day(11, 8))
        world.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, day(11, 12), 1_000, bank.id, categoryId = world.food.id, cardId = card.id,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.5"), twdAmount = 315,
            ),
        )

        assertEquals(2_115L, categoryRow(world.food.id).used)
    }

    @Test
    fun theTransferFeesOfAllAccountsIncludingAnArchivedSourceCountInTheCategoryFee() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        val old = world.current("舊卡", 0)
        transfer(cash, bank, 2_000, day(11, 5), feeAmount = 15)
        transfer(old, bank, 1_000, day(11, 6), feeAmount = 20)
        world.archiveAccount(old)

        assertEquals(35L, categoryRow(fee.id).used)
    }

    @Test
    fun theCategoryFeeAddsTheExpenseRecordsOfThatCategoryToTheTransferFees() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        transfer(cash, bank, 2_000, day(11, 5), feeAmount = 15)
        expense(cash, 30, day(11, 6), fee)

        assertEquals(45L, categoryRow(fee.id).used)
        assertEquals(45L, accountRow(cash.id).used)
    }

    @Test
    fun aTransferFeeCountsInNoCategoryButTheFee() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        transfer(cash, bank, 2_000, day(11, 5), feeAmount = 15)

        val others = budgets.categoryRows(november).filter { it.targetId != fee.id }
        assertTrue(others.all { it.used == 0L })
    }

    @Test
    fun anAdjustmentExpenseCountsForItsAccountAndTheCategoryAdjustment() {
        val cash = world.cash("現金", 0)
        expense(cash, 40, day(11, 30), adjustment)

        assertEquals(40L, accountRow(cash.id).used)
        assertEquals(40L, categoryRow(adjustment.id).used)
    }

    @Test
    fun anAdjustmentIncomeCountsInNoBudget() {
        val cash = world.cash("現金", 0)
        income(cash, 70, day(11, 30), fixed(CategoryType.INCOME, "對帳調整"))

        assertEquals(0L, accountRow(cash.id).used)
        assertEquals(0L, categoryRow(adjustment.id).used)
    }

    @Test
    fun aCardAdjustmentExpenseIsACardExpenseOfItsAccountAndTheCategoryAdjustment() {
        val bank = world.current("銀行", 0)
        val card = world.card(bank, "玉山")
        cardExpense(card, bank, 100, day(11, 30), adjustment)

        assertEquals(100L, accountRow(bank.id).used)
        assertEquals(100L, categoryRow(adjustment.id).used)
    }

    @Test
    fun aForeignCardAdjustmentExpenseOfAnotherAccountThanTheBoundOneCountsItsCreditedAmountForTheAccountOfTheRecordAndForTheAdjustment() {
        val bank = world.current("銀行", 0)
        val cash = world.cash("現金", 0)
        val card = world.card(bank, "玉山")
        foreignCardExpense(card, cash, day(11, 30), adjustment, credited = 320)

        // USD 10.00 x 31.5 = 315, but the 入帳金額 is 320; the record account is 現金, not the bound account 銀行
        assertEquals(320L, accountRow(cash.id).used)
        assertEquals(0L, accountRow(bank.id).used)
        assertEquals(320L, categoryRow(adjustment.id).used)
    }

    @Test
    fun theRewardIncomeOfACardIsInNoBudget() {
        val bank = world.current("銀行", 0)
        income(bank, 50, day(11, 20), fixed(CategoryType.INCOME, "信用卡回饋"))

        assertEquals(0L, accountRow(bank.id).used)
        assertTrue(budgets.categoryRows(november).none { it.name == "信用卡回饋" })
    }

    @Test
    fun anOverspentRowKeepsTheUsedAmountAndNegativeRemaining() {
        val cash = world.cash("現金", 0)
        accountBudget(cash, 40)
        transfer(cash, world.current("銀行", 0), 100, day(11, 5), feeAmount = 15)
        expense(cash, 40, day(11, 6), adjustment)

        val row = accountRow(cash.id)
        assertEquals(55L, row.used)
        assertEquals(-15L, row.remaining)
        assertTrue(row.overspent)
    }

    // ---- 點數帳戶 ----

    @Test
    fun aPointsAccountIsNotARowOfTheAccountBudget() {
        val cash = world.cash("現金", 0)
        val points = world.points("點數")

        val rows = budgets.accountRows(november)

        assertEquals(listOf(cash.id), rows.map { it.targetId })
        assertTrue(rows.none { it.targetId == points.id })
        assertTrue(budgets.rows(november).accounts.none { it.targetId == points.id })
    }

    @Test
    fun withOnlyAPointsAccountTheAccountBudgetHasNoRow() {
        world.points("點數")

        assertEquals(emptyList(), budgets.accountRows(november))
    }

    @Test
    fun theOtherAccountRowsKeepTheOrderOfTheAccountListAroundAPointsAccount() {
        world.cash("Charlie", 0)
        world.points("Bravo points")
        world.current("Alpha", 0)

        assertEquals(listOf("Alpha", "Charlie"), budgets.accountRows(november).map { it.name })
        assertEquals(world.accounts.list().filter { !it.isPoints }.map { it.id }, budgets.accountRows(november).map { it.targetId })
    }

    @Test
    fun anExpenseOnAPointsAccountCountsInNoCategoryRow() {
        val cash = world.cash("現金", 0)
        val points = world.points("點數")
        expense(cash, 30, day(11, 3))
        expense(points, 500, day(11, 5))

        assertEquals(30L, categoryRow(world.food.id).used)
        assertEquals(30L, accountRow(cash.id).used)
        assertTrue(budgets.accountRows(november).none { it.targetId == points.id })
    }

    @Test
    fun aTransferFeeOnAPointsAccountCountsInNoFeeRowAndNoAccountRow() {
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        val points = world.points("點數")
        transfer(cash, bank, 10, day(11, 2), feeAmount = 5)
        transfer(points, cash, 100, day(11, 6), feeAmount = 20)

        assertEquals(5L, categoryRow(fee.id).used)
        assertEquals(5L, accountRow(cash.id).used)
        assertTrue(budgets.accountRows(november).none { it.targetId == points.id })
    }

    @Test
    fun theRecordsOfAPointsAccountCountInNoRowOfBothTables() {
        val bank = world.current("銀行", 0)
        val points = world.points("點數")
        expense(points, 500, day(11, 5))
        transfer(points, bank, 100, day(11, 6), feeAmount = 20)
        expense(points, 40, day(11, 30), adjustment)

        val rows = budgets.rows(november)

        assertEquals(listOf(0L), rows.accounts.map { it.used })
        assertTrue(rows.categories.all { it.used == 0L })
    }

    @Test
    fun anArchivedAccountIsNotARow() {
        val archived = world.cash("舊現金", 0)
        accountBudget(archived, 900)
        world.accounts.archive(archived.id)

        assertTrue(budgets.accountRows(november).none { it.targetId == archived.id })
    }

    @Test
    fun theSettingOfAnArchivedAccountShowsAgainAfterTheRestore() {
        val archived = world.cash("舊現金", 0)
        accountBudget(archived, 900)
        world.accounts.archive(archived.id)

        world.accounts.unarchive(archived.id)

        assertEquals(900L, accountRow(archived.id).budget)
    }

    // ---- 固定分類的列 ----

    @Test
    fun theFeeAndAdjustmentRowsAreThereWithNoBudgetAndNoUsedAmount() {
        val rows = budgets.categoryRows(november)

        val feeRow = rows.single { it.targetId == fee.id }
        val adjustmentRow = rows.single { it.targetId == adjustment.id }
        assertNull(feeRow.budget)
        assertNull(adjustmentRow.budget)
        assertEquals(0L, feeRow.used)
        assertEquals(0L, adjustmentRow.used)
        assertNull(feeRow.remaining)
        assertNull(adjustmentRow.remaining)
        assertFalse(feeRow.overspent)
    }

    @Test
    fun theFixedExpenseRowsComeFirstInTheOrderOfTheCategoryListAndThenTheOthersByCreation() {
        val first = world.categories.add(CategoryType.EXPENSE, "交通")
        val second = world.categories.add(CategoryType.EXPENSE, "購物")

        val names = budgets.categoryRows(november).map { it.name }

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通", "購物"), names)
        assertEquals(world.categories.list(CategoryType.EXPENSE).filter { it.enabled }.map { it.id }, budgets.categoryRows(november).map { it.targetId })
        assertEquals(listOf(first.id, second.id), budgets.categoryRows(november).map { it.targetId }.takeLast(2))
    }

    @Test
    fun aDisabledCategoryIsNotARowAndTheFixedOnesCannotBeDisabled() {
        val traffic = world.categories.add(CategoryType.EXPENSE, "交通")
        world.categories.disable(traffic.id)

        assertEquals(DomainError.CategoryFixed, errorOf { world.categories.disable(fee.id) })
        assertEquals(DomainError.CategoryFixed, errorOf { world.categories.disable(adjustment.id) })
        assertTrue(budgets.categoryRows(november).none { it.targetId == traffic.id })
        assertTrue(budgets.categoryRows(november).any { it.targetId == fee.id })
        assertTrue(budgets.categoryRows(november).any { it.targetId == adjustment.id })
    }

    @Test
    fun theFixedIncomeCategoriesAreNeverARowAndTakeNoBudget() {
        val reward = fixed(CategoryType.INCOME, "信用卡回饋")
        val incomeAdjustment = fixed(CategoryType.INCOME, "對帳調整")

        assertEquals(DomainError.CategoryTypeMismatch, errorOf { budgets.setAmount(BudgetTarget.category(reward.id), november, 100) })
        assertEquals(DomainError.CategoryTypeMismatch, errorOf { budgets.setUnlimited(BudgetTarget.category(incomeAdjustment.id), november) })
        assertTrue(budgets.categoryRows(november).none { it.targetId == reward.id || it.targetId == incomeAdjustment.id })
    }

    @Test
    fun aBudgetOfAFixedExpenseCategoryIsSetAndShowsInItsRowOfTheMonthAndTheLaterMonths() {
        categoryBudget(fee, 100)
        categoryBudget(adjustment, 1_000)

        assertEquals(100L, categoryRow(fee.id).budget)
        assertEquals(1_000L, categoryRow(adjustment.id).budget)
        assertEquals(100L, categoryRow(fee.id, YearMonth(2027, 2)).budget)
        assertNull(categoryRow(fee.id, YearMonth(2026, 10)).budget)
    }

    @Test
    fun aFixedExpenseCategorySetToUnlimitedShowsNoBudgetAndStillTheUsedAmount() {
        val cash = world.cash("現金", 0)
        categoryBudget(adjustment, 1_000)
        budgets.setUnlimited(BudgetTarget.category(adjustment.id), november)
        expense(cash, 40, day(11, 30), adjustment)

        val row = categoryRow(adjustment.id)
        assertNull(row.budget)
        assertEquals(40L, row.used)
        assertNull(row.remaining)
    }

    // ---- the first open and the upgrade of a category to a fixed one ----

    @Test
    fun atTheFirstOpenOfANewAppTheRowsAreTheFixedAndTheDefaultExpenseCategoriesAndNoAccount() {
        val categories = CategoryService(InMemoryCategoryRepository())
        categories.seedDefaultsIfEmpty()
        categories.ensureFixedCategories()
        val accounts = AccountService(InMemoryAccountRepository(), InMemoryPointsRecordRepository(), InMemoryCardRepository())
        val freshBudgets = BudgetService(InMemoryBudgetRepository(), accounts, categories, InMemoryTransactionRepository())

        val rows = freshBudgets.rows(november)

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通", "購物", "居家", "娛樂", "醫療", "其他"), rows.categories.map { it.name })
        assertTrue(rows.categories.all { it.budget == null && it.used == 0L })
        assertEquals(emptyList(), rows.accounts)
    }

    @Test
    fun anExistingCategoryOfAFixedNameBecomesTheFixedRowAndKeepsItsBudgetAndItsRecords() {
        val stage3World = CardRecordWorld()
        // A stage-3 category of the same name and type: the stage-4 rule keeps a fixed name from being added, so the row is written directly.
        val stage3Fee = Category(id = "old-fee", type = CategoryType.EXPENSE, name = "手續費", createdOrder = 99)
        stage3World.categoryRepository.save(stage3Fee)
        val cash = stage3World.cash("現金", 0)
        val stage3Budgets = BudgetService(InMemoryBudgetRepository(), stage3World.accounts, stage3World.categories, stage3World.transactionRepository)
        stage3Budgets.setAmount(BudgetTarget.category(stage3Fee.id), november, 100)
        stage3World.transactions.add(TransactionDraft(TransactionType.EXPENSE, day(11, 6), 30, cash.id, categoryId = stage3Fee.id))

        stage3World.categories.ensureFixedCategories()

        val row = stage3Budgets.categoryRows(november).first()
        assertEquals(stage3Fee.id, row.targetId)
        assertEquals("手續費", row.name)
        assertEquals(100L, row.budget)
        assertEquals(30L, row.used)
        assertEquals(1, stage3Budgets.categoryRows(november).count { it.name == "手續費" })
    }

    @Test
    fun aTransferFeeStillCountsForTheSourceAccountWhenTheFixedCategoriesAreNotThereYet() {
        val bare = CardRecordWorld()
        val cash = bare.cash("現金", 0)
        val bank = bare.current("銀行", 0)
        val bareBudgets = BudgetService(InMemoryBudgetRepository(), bare.accounts, bare.categories, bare.transactionRepository)
        bare.transactions.add(
            TransactionDraft(TransactionType.TRANSFER, day(11, 5), 2_000, cash.id, toAccountId = bank.id, fee = 15),
        )

        assertEquals(15L, bareBudgets.accountRows(november).single { it.targetId == cash.id }.used)
        assertTrue(bareBudgets.categoryRows(november).all { it.used == 0L })
    }

    @Test
    fun bothTablesReadTheRecordsOnceEvenWithTransfersAndCardRecords() {
        val counting = ReadCountingTransactionRepository(world.transactionRepository)
        val countingBudgets = BudgetService(InMemoryBudgetRepository(), world.accounts, world.categories, counting)
        val cash = world.cash("現金", 0)
        val bank = world.current("銀行", 0)
        val card = world.card(bank, "玉山")
        transfer(cash, bank, 2_000, day(11, 5), feeAmount = 15)
        cardExpense(card, bank, 1_800, day(11, 8))
        counting.resetCounts()

        val rows = countingBudgets.rows(november)

        assertEquals(1, counting.plainReads)
        assertEquals(0, counting.readsWithItems)
        assertEquals(15L, rows.accounts.single { it.targetId == cash.id }.used)
        assertEquals(1_800L, rows.accounts.single { it.targetId == bank.id }.used)
    }
}
