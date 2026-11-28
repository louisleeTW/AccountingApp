package com.accountingapp.domain.budget

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.BudgetPageModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** A record repository that counts the reads of the records (with and without line items) and can be told to fail them. */
internal class ReadCountingTransactionRepository(
    private val inner: TransactionRepository = InMemoryTransactionRepository(),
) : TransactionRepository by inner {
    var plainReads = 0
    var readsWithItems = 0
    var failReads = false

    override fun getAll(): List<Transaction> {
        check(!failReads) { "read failed" }
        return inner.getAll().also { plainReads++ }
    }

    override fun getAllWithItems(): List<Transaction> {
        check(!failReads) { "read failed" }
        return inner.getAllWithItems().also { readsWithItems++ }
    }

    fun resetCounts() {
        plainReads = 0
        readsWithItems = 0
    }
}

/**
 * The used amount of an account budget and of a category budget (預算管理, 計算規則): the TWD value of each expense
 * record, which is the amount for a TWD account and the amount times the rate of the record, rounded half up, for a
 * foreign account. No other rate and no second rounding.
 */
class BudgetTwdValueTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = ReadCountingTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val budgets = BudgetService(InMemoryBudgetRepository(), accounts, categories, transactionRepo)
    private val november = YearMonth(2026, 11)

    private fun rate(text: String) = ExchangeRate.parse(text)

    private fun twdAccount(name: String, type: AccountType = AccountType.CASH): Account = accounts.create(name, type, 0)

    private fun usdAccount(name: String, initialRate: String = "31.00"): Account =
        accounts.create(name, AccountType.CURRENT, 0, currency = Currency.USD, initialRate = rate(initialRate))

    private fun expense(
        day: CalendarDate,
        amount: Long,
        account: Account,
        category: Category,
        rateText: String? = null,
        items: List<LineItem> = emptyList(),
    ) = transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, day, amount, account.id, categoryId = category.id, rate = rateText?.let(::rate), lineItems = items,
        ),
    )

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    private fun fixtureOfTheCalculationExample(): Map<String, String> {
        val cash = twdAccount("現金")
        val bank = twdAccount("銀行", AccountType.CURRENT)
        val oldCard = twdAccount("舊卡")
        val usd = usdAccount("美元")
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        val traffic = categories.add(CategoryType.EXPENSE, "交通")
        val salary = categories.add(CategoryType.INCOME, "薪資")
        budgets.setAmount(BudgetTarget.account(cash.id), november, 5_000)
        budgets.setAmount(BudgetTarget.account(usd.id), november, 1_000)
        budgets.setAmount(BudgetTarget.category(food.id), november, 8_000)

        expense(CalendarDate(2026, 11, 3), 1_200, cash, food)
        expense(CalendarDate(2026, 11, 10), 2_000, bank, food)
        expense(CalendarDate(2026, 11, 12), 500, oldCard, food)
        expense(CalendarDate(2026, 11, 15), 300, cash, traffic)
        transactions.add(TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 11, 20), 50_000, cash.id, categoryId = salary.id))
        transactions.add(TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 11, 22), 1_000, cash.id, toAccountId = bank.id))
        expense(CalendarDate(2026, 11, 28), 3_600, cash, food)
        expense(CalendarDate(2026, 12, 1), 800, cash, food)
        expense(CalendarDate(2026, 11, 18), 2_005, usd, food, rateText = "31.5")
        accounts.archive(oldCard.id)
        return mapOf("cash" to cash.id, "bank" to bank.id, "usd" to usd.id, "oldCard" to oldCard.id, "food" to food.id, "traffic" to traffic.id)
    }

    // 計算規則的範例（紀錄 9 是美元紀錄）

    @Test
    fun theCalculationExampleGivesUsd632Used368LeftAndTheOtherRowsTheirListedValues() {
        val ids = fixtureOfTheCalculationExample()

        val rows = budgets.accountRows(november)

        assertEquals(
            listOf(
                BudgetRow(ids.getValue("cash"), "現金", budget = 5_000, used = 5_100),
                BudgetRow(ids.getValue("usd"), "美元", budget = 1_000, used = 632),
                BudgetRow(ids.getValue("bank"), "銀行", budget = null, used = 2_000),
            ),
            rows,
        )
        val usd = rows.first { it.targetId == ids.getValue("usd") }
        assertEquals(368L, usd.remaining)
        assertEquals(-100L, rows.first { it.targetId == ids.getValue("cash") }.remaining)
        assertNull(rows.first { it.targetId == ids.getValue("bank") }.remaining)
    }

    @Test
    fun theCalculationExampleGivesFood7932Used68LeftAcrossAllAccountsIncludingTheArchivedOne() {
        val ids = fixtureOfTheCalculationExample()

        val rows = budgets.categoryRows(november)

        assertEquals(BudgetRow(ids.getValue("food"), "餐飲", budget = 8_000, used = 7_932), rows.first { it.targetId == ids.getValue("food") })
        assertEquals(68L, rows.first { it.targetId == ids.getValue("food") }.remaining)
        assertEquals(BudgetRow(ids.getValue("traffic"), "交通", budget = null, used = 300), rows.first { it.targetId == ids.getValue("traffic") })
        assertEquals(2, rows.size)
    }

    @Test
    fun theArchivedAccountOfTheExampleIsNotListed() {
        val ids = fixtureOfTheCalculationExample()

        val listed = budgets.accountRows(november).map { it.targetId }

        assertEquals(false, ids.getValue("oldCard") in listed)
    }

    @Test
    fun bothTablesOfRowsGiveTheSameValuesAsTheSingleTables() {
        fixtureOfTheCalculationExample()

        val both = budgets.rows(november)

        assertEquals(budgets.accountRows(november), both.accounts)
        assertEquals(budgets.categoryRows(november), both.categories)
    }

    // 外幣帳戶的預算與已用金額都是新台幣金額

    @Test
    fun theBudgetOfAForeignAccountIsATwdAmountThatIsComparedWithTheTwdValueOfItsExpenses() {
        val usd = usdAccount("美元")
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        budgets.setAmount(BudgetTarget.account(usd.id), november, 1_000)
        expense(CalendarDate(2026, 11, 5), 5_000, usd, food, rateText = "31.00")

        val row = budgets.accountRows(november).single()

        // USD 50.00 at 31.00 is NT$ 1,550: above the budget of 1,000 TWD, though 5,000 cents and 50 dollars are not.
        assertEquals(BudgetRow(usd.id, "美元", budget = 1_000, used = 1_550), row)
        assertEquals(550L, -row.remaining!!)
    }

    @Test
    fun eachRecordUsesItsOwnRateAndIsRoundedOnceNotTheirSum() {
        val usd = usdAccount("美元")
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        // USD 0.01 at 50.00 is 0.5, rounded half up to 1. The sum of the two exact values is 1, the sum of the rounded values is 2.
        expense(CalendarDate(2026, 11, 5), 1, usd, food, rateText = "50.00")
        expense(CalendarDate(2026, 11, 6), 1, usd, food, rateText = "50.00")

        assertEquals(2L, budgets.accountRows(november).single().used)
        assertEquals(2L, budgets.categoryRows(november).single().used)
    }

    @Test
    fun theLatestRateOfTheAccountIsNotUsedForAnEarlierRecord() {
        val usd = usdAccount("美元", initialRate = "31.00")
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        expense(CalendarDate(2026, 11, 5), 10_000, usd, food, rateText = "30.00")
        expense(CalendarDate(2026, 11, 6), 10_000, usd, food, rateText = "32.00")

        // 3,000 + 3,200: each record keeps its own rate; the latest rate 32.00 would give 6,400.
        assertEquals(6_200L, budgets.accountRows(november).single().used)
    }

    @Test
    fun aJapaneseYenRecordUsesItsWholeAmountAndNotCents() {
        val jpy = accounts.create("日圓", AccountType.CASH, 0, currency = Currency.JPY, initialRate = rate("0.2155"))
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        expense(CalendarDate(2026, 11, 12), 1_000, jpy, food, rateText = "0.2155")

        assertEquals(216L, budgets.accountRows(november).single().used)
    }

    @Test
    fun incomeAndTransfersOfAForeignAccountAreNotUsed() {
        val usd = usdAccount("美元")
        val cash = twdAccount("現金")
        val salary = categories.add(CategoryType.INCOME, "薪資")
        categories.add(CategoryType.EXPENSE, "餐飲")
        transactions.add(
            TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 11, 5), 10_000, usd.id, categoryId = salary.id, rate = rate("31.00")),
        )
        transactions.add(
            TransactionDraft(
                TransactionType.TRANSFER, CalendarDate(2026, 11, 6), 3_152, cash.id, toAccountId = usd.id, rate = rate("31.52"), amountIn = 10_000,
            ),
        )

        assertEquals(0L, budgets.accountRows(november).first { it.targetId == usd.id }.used)
        assertEquals(0L, budgets.categoryRows(november).single().used)
    }

    @Test
    fun aTwdAccountStillCountsItsAmountAsIs() {
        val cash = twdAccount("現金")
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        expense(CalendarDate(2026, 11, 5), 120, cash, food)

        assertEquals(120L, budgets.accountRows(november).single().used)
    }

    @Test
    fun aRecordOfAnotherMonthIsNotCountedWhateverItsCurrency() {
        val usd = usdAccount("美元")
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        expense(CalendarDate(2026, 10, 31), 10_000, usd, food, rateText = "31.00")
        expense(CalendarDate(2026, 12, 1), 10_000, usd, food, rateText = "31.00")
        expense(CalendarDate(2026, 11, 30), 10_000, usd, food, rateText = "31.00")

        assertEquals(3_100L, budgets.accountRows(november).single().used)
    }

    // 預算頁的文字

    @Test
    fun theBudgetPageShowsTheTwdUsedAndRemainingTextsOfTheCalculationExample() {
        fixtureOfTheCalculationExample()
        val model = BudgetPageModel(budgets, today = { CalendarDate(2026, 11, 15) })

        val state = model.load()

        assertEquals(
            listOf(listOf("現金", "5,000", "5,100", "超支 100"), listOf("美元", "1,000", "632", "368"), listOf("銀行", "不設限", "2,000", "-")),
            state.accounts.map { listOf(it.name, it.budgetText, it.usedText, it.remainingText) }.sortedBy { it[0] },
        )
        assertEquals(
            listOf(listOf("交通", "不設限", "300", "-"), listOf("餐飲", "8,000", "7,932", "68")),
            state.categories.map { listOf(it.name, it.budgetText, it.usedText, it.remainingText) }.sortedBy { it[0] },
        )
    }

    @Test
    fun aValueThatRoundsToZeroAndAValueThatRoundsToOneAreUsedAsZeroAndOneWithTheirRemainingAmounts() {
        val euroA = accounts.create("Euro A", AccountType.CASH, 1_000, currency = Currency.EUR, initialRate = rate("35.00"))
        val euroB = accounts.create("Euro B", AccountType.CASH, 1_000, currency = Currency.EUR, initialRate = rate("35.00"))
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        val traffic = categories.add(CategoryType.EXPENSE, "交通")
        budgets.setAmount(BudgetTarget.category(food.id), november, 100)
        budgets.setAmount(BudgetTarget.category(traffic.id), november, 100)
        // EUR 0.01 at 49.99 is 0.4999, rounded half up to 0; at 50.00 it is 0.5, rounded half up to 1.
        expense(CalendarDate(2026, 11, 5), 1, euroA, food, rateText = "49.99")
        expense(CalendarDate(2026, 11, 6), 1, euroB, traffic, rateText = "50.00")

        val state = BudgetPageModel(budgets, today = { CalendarDate(2026, 11, 15) }).load()

        assertEquals(
            listOf(listOf("交通", "100", "1", "99"), listOf("餐飲", "100", "0", "100")),
            state.categories.map { listOf(it.name, it.budgetText, it.usedText, it.remainingText) }.sortedBy { it[0] },
        )
    }

    @Test
    fun aRecordWithLineItemsIsUsedOnceWithItsAmountAndItsOneCategoryAndItsAccountOnTheBudgetPage() {
        val mainTwd = twdAccount("Main TWD", AccountType.CURRENT)
        val mainUsd = usdAccount("Main USD")
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        categories.add(CategoryType.EXPENSE, "交通")
        budgets.setAmount(BudgetTarget.category(food.id), november, 5_000)
        budgets.setAmount(BudgetTarget.account(mainTwd.id), november, 2_000)
        expense(
            CalendarDate(2026, 11, 5), 600, mainTwd, food,
            items = listOf(LineItem("A", 100, 2, 0), LineItem("B", 200, 1, 0), LineItem("C", 100, 2, 0)),
        )
        expense(
            CalendarDate(2026, 11, 6), 3_000, mainUsd, food, rateText = "31.00",
            items = listOf(LineItem("D", 1_000, 1, 0), LineItem("E", 2_000, 1, 0)),
        )

        val state = BudgetPageModel(budgets, today = { CalendarDate(2026, 11, 15) }).load()

        assertEquals(
            listOf(listOf("Main TWD", "2,000", "600", "1,400"), listOf("Main USD", "不設限", "930", "-")),
            state.accounts.map { listOf(it.name, it.budgetText, it.usedText, it.remainingText) }.sortedBy { it[0] },
        )
        assertEquals(
            listOf(listOf("交通", "不設限", "0", "-"), listOf("餐飲", "5,000", "1,530", "3,470")),
            state.categories.map { listOf(it.name, it.budgetText, it.usedText, it.remainingText) }.sortedBy { it[0] },
        )
    }

    // 超出範圍的加總與讀取次數

    @Test
    fun aUsedAmountThatDoesNotFitIn64BitsIsAnErrorAndNeverAWrappedNumber() {
        val usd = usdAccount("美元")
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        // USD 999,999,999.99 at 9,000,000,000 is 8.99999999991e18 TWD: it fits once and wraps twice. The services refuse
        // a rate above 9,999.999999, so the records get the stored rate straight in the repository, as a database can hold it.
        listOf(CalendarDate(2026, 11, 5), CalendarDate(2026, 11, 6)).forEach {
            val saved = expense(it, 99_999_999_999, usd, food, rateText = "1")
            transactionRepo.save(saved.copy(rate = ExchangeRate.ofMicros(9_000_000_000_000_000L)))
        }

        assertEquals(DomainError.TwdValueOutOfRange, errorOf { budgets.accountRows(november) })
        assertEquals(DomainError.TwdValueOutOfRange, errorOf { budgets.categoryRows(november) })
        assertEquals(DomainError.TwdValueOutOfRange, errorOf { budgets.rows(november) })
    }

    @Test
    fun bothTablesReadTheRecordsOnceWhateverTheNumberOfRowsAndForeignRecords() {
        fixtureOfTheCalculationExample()
        transactionRepo.resetCounts()

        budgets.rows(november)

        assertEquals(1, transactionRepo.plainReads)
        assertEquals(0, transactionRepo.readsWithItems)
    }
}
