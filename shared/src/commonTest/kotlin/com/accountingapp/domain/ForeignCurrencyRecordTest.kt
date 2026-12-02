package com.accountingapp.domain

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The rate, the amount in, the save time and the TWD value of a record, and what they do to balances and total assets. */
class ForeignCurrencyRecordTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)

    /** A clock that never moves: the service alone must make each save later than the one before. */
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = InMemoryStoreRepository())
    private val balances = BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())

    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val salary = categories.add(CategoryType.INCOME, "薪資")
    private val day = CalendarDate(2026, 11, 21)

    private fun parseRate(text: String) = ExchangeRate.parse(text)

    private fun twdAccount(name: String, balance: Long = 0, minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum)

    private fun foreignAccount(
        name: String,
        currency: Currency,
        balance: Long,
        initialRate: String,
        minimum: Long? = null,
    ): Account = accounts.create(
        name, AccountType.CURRENT, balance, minimumBalance = minimum, currency = currency, initialRate = parseRate(initialRate),
    )

    /** A foreign account whose stored initial rate is [micros], as it can be in a database; the services refuse a rate above 9,999.999999. */
    private fun storedAccount(name: String, currency: Currency, balance: Long, micros: Long): Account {
        val account = foreignAccount(name, currency, balance, "1.00")
        return account.copy(initialRate = ExchangeRate.ofMicros(micros)).also(accountRepo::save)
    }

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    private fun expense(account: Account, amount: Long, rateText: String?, date: CalendarDate = day) = TransactionDraft(
        TransactionType.EXPENSE, date, amount, account.id, categoryId = food.id, rate = rateText?.let(::parseRate),
    )

    private fun income(account: Account, amount: Long, rateText: String?, date: CalendarDate = day) = TransactionDraft(
        TransactionType.INCOME, date, amount, account.id, categoryId = salary.id, rate = rateText?.let(::parseRate),
    )

    private fun transfer(from: Account, to: Account, amount: Long, rateText: String? = null, amountIn: Long? = null) =
        TransactionDraft(
            TransactionType.TRANSFER, day, amount, from.id, toAccountId = to.id, rate = rateText?.let(::parseRate), amountIn = amountIn,
        )

    /** A transfer whose amount in was edited: the rate is the TWD amount divided by the foreign amount. */
    private fun transferWithRecalculatedRate(from: Account, to: Account, amount: Long, amountIn: Long): TransactionDraft {
        val twdOut = from.currency == Currency.TWD
        val recalculated = if (twdOut) TwdConversion.rateOf(amount, amountIn, to.currency) else TwdConversion.rateOf(amountIn, amount, from.currency)
        return TransactionDraft(TransactionType.TRANSFER, day, amount, from.id, toAccountId = to.id, rate = recalculated, amountIn = amountIn)
    }

    // ---- The example table of the TWD value of a foreign account ----

    @Test
    fun theTwdValueExampleTableGivesEachLatestRateBalanceValueAndTotal() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 10_000, "31.00")
        fun row(): List<String> = listOf(
            balances.latestRateOf(usd.id).toString(),
            balances.balanceOf(usd.id).toString(),
            balances.accountBalanceOf(usd.id).twdValue.toString(),
            balances.totalAssets().toString(),
        )
        assertEquals(listOf("31.00", "10000", "3100", "13100"), row())

        val a = transactions.add(expense(usd, 2_000, "31.50", CalendarDate(2026, 11, 10)))
        assertEquals(listOf("31.50", "8000", "2520", "12520"), row())

        transactions.add(income(usd, 1_000, "30.00", CalendarDate(2026, 11, 5)))
        assertEquals(listOf("31.50", "9000", "2835", "12835"), row())

        transactions.add(expense(usd, 500, "31.80", CalendarDate(2026, 11, 10)))
        assertEquals(listOf("31.80", "8500", "2703", "12703"), row())

        transactions.edit(a.id, expense(usd, 2_000, "31.20", CalendarDate(2026, 11, 10)))
        assertEquals(listOf("31.20", "8500", "2652", "12652"), row())

        transactions.add(expense(usd, 1_500, "32.00", CalendarDate(2026, 12, 5)))
        assertEquals(listOf("32.00", "7000", "2240", "12240"), row())
        assertEquals(10_000L, balances.balanceOf(bank.id))
    }

    @Test
    fun theNegativeExampleGivesMinusNt538ForMinusJpy2500AndNt538ForJpy2500() {
        val negative = foreignAccount("日圓負", Currency.JPY, -2_500, "0.2150")
        val positive = foreignAccount("日圓正", Currency.JPY, 2_500, "0.2150")

        assertEquals(-538L, balances.accountBalanceOf(negative.id).twdValue)
        assertEquals(538L, balances.accountBalanceOf(positive.id).twdValue)
    }

    @Test
    fun theValueOfAnAccountWithBalanceZeroIsZero() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")

        assertEquals(0L, balances.accountBalanceOf(usd.id).twdValue)
    }

    @Test
    fun theValueUsesTheWholeBalanceTimesTheLatestRateAndNotTheSumOfRecordValues() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        // Each of the three records is USD 0.01 at 32.15: 0.3215 rounds to 0 each, so the record values sum to 0.
        repeat(3) { transactions.add(income(usd, 1, "32.15")) }

        // The whole balance USD 0.03 x 32.15 = 0.9645 rounds to 1.
        assertEquals(3L, balances.balanceOf(usd.id))
        assertEquals(1L, balances.accountBalanceOf(usd.id).twdValue)
        transactions.add(income(usd, 997, "32.15"))
        // balance USD 10.00 x 32.15 = 321.5 -> 322
        assertEquals(322L, balances.accountBalanceOf(usd.id).twdValue)
    }

    // ---- The latest rate ----

    @Test
    fun theLatestRateIsTheInitialRateWhenNoRecordHasARate() {
        val bank = twdAccount("活存", 100)
        val usd = foreignAccount("美元", Currency.USD, 100, "31.00")
        transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 10, bank.id, categoryId = food.id))

        assertEquals(parseRate("31.00"), balances.latestRateOf(usd.id))
        assertNull(balances.latestRateOf(bank.id))
    }

    @Test
    fun theRecordWithTheLatestDateWinsEvenWhenItWasSavedFirst() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        transactions.add(income(usd, 100, "33.00", CalendarDate(2026, 11, 20)))
        transactions.add(income(usd, 100, "30.00", CalendarDate(2026, 11, 1)))

        assertEquals(parseRate("33.00"), balances.latestRateOf(usd.id))
    }

    @Test
    fun onTheSameDateTheLaterSaveWinsAndAnEditCountsAsALaterSave() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val first = transactions.add(income(usd, 100, "31.50"))
        val second = transactions.add(income(usd, 100, "31.80"))
        assertEquals(parseRate("31.80"), balances.latestRateOf(usd.id))

        transactions.edit(first.id, income(usd, 100, "31.20"))
        assertEquals(parseRate("31.20"), balances.latestRateOf(usd.id))

        transactions.edit(second.id, income(usd, 100, "31.90"))
        assertEquals(parseRate("31.90"), balances.latestRateOf(usd.id))
    }

    @Test
    fun aRecordWithAFutureDateCounts() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        transactions.add(income(usd, 100, "32.00", CalendarDate(2099, 1, 1)))
        transactions.add(income(usd, 100, "30.00", CalendarDate(2026, 11, 20)))

        assertEquals(parseRate("32.00"), balances.latestRateOf(usd.id))
    }

    @Test
    fun theRatesOfAnotherForeignAccountDoNotCount() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val eur = foreignAccount("歐元", Currency.EUR, 0, "35.00")
        transactions.add(income(eur, 100, "36.00"))

        assertEquals(parseRate("31.00"), balances.latestRateOf(usd.id))
        assertEquals(parseRate("36.00"), balances.latestRateOf(eur.id))
    }

    @Test
    fun aTwdToForeignTransferCountsForTheForeignAccountAsARecordWithARate() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        transactions.add(income(usd, 100, "31.50", CalendarDate(2026, 11, 1)))

        transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 10_000))

        assertEquals(parseRate("32.15"), balances.latestRateOf(usd.id))
        assertNull(balances.latestRateOf(bank.id))
    }

    @Test
    fun aForeignToTwdTransferCountsForTheForeignAccountToo() {
        val bank = twdAccount("活存", 0)
        val usd = foreignAccount("美元", Currency.USD, 10_000, "31.00")
        transactions.add(income(usd, 100, "31.50", CalendarDate(2026, 11, 1)))

        transactions.add(transfer(usd, bank, 1_000, rateText = "32.40", amountIn = 324))

        assertEquals(parseRate("32.40"), balances.latestRateOf(usd.id))
    }

    @Test
    fun deletingTheNewestRecordBringsBackThePreviousRate() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        transactions.add(income(usd, 100, "31.50", CalendarDate(2026, 11, 1)))
        val newest = transactions.add(income(usd, 100, "32.50", CalendarDate(2026, 11, 2)))

        transactions.delete(newest.id)

        assertEquals(parseRate("31.50"), balances.latestRateOf(usd.id))
    }

    @Test
    fun theLatestRateFollowsTheRecordsThatCarryARateThroughAllSavesAndDeletes() {
        val main = twdAccount("Main TWD", 10_000)
        val usd = foreignAccount("Main USD", Currency.USD, 10_000, "31.00")
        val other = foreignAccount("Other USD", Currency.USD, 0, "30.00")
        fun latest(): String? = balances.latestRateOf(usd.id)?.toString()
        assertEquals("31.00", latest())

        val rateTransfer = transactions.add(transfer(main, usd, 3_240, rateText = "32.40", amountIn = 10_000).copy(date = CalendarDate(2026, 11, 12)))
        assertEquals("32.40", latest())

        // A transfer between two USD accounts has no rate, and a TWD record has none: the latest rate does not move.
        transactions.add(transfer(usd, other, 1_000).copy(date = CalendarDate(2026, 11, 20)))
        assertEquals("32.40", latest())
        transactions.add(expense(main, 50, null, CalendarDate(2026, 11, 20)))
        assertEquals("32.40", latest())
        assertEquals("30.00", balances.latestRateOf(other.id).toString())

        val usdExpense = transactions.add(expense(usd, 500, "32.10", CalendarDate(2026, 11, 12)))
        assertEquals("32.10", latest())
        val usdToTwdTransfer = transactions.add(transfer(usd, main, 1_000, rateText = "32.60", amountIn = 326).copy(date = CalendarDate(2026, 11, 15)))
        assertEquals("32.60", latest())
        val latestIncome = transactions.add(income(usd, 100, "33.00", CalendarDate(2026, 12, 5)))
        assertEquals("33.00", latest())

        transactions.delete(latestIncome.id)
        assertEquals("32.60", latest())
        transactions.delete(usdToTwdTransfer.id)
        assertEquals("32.10", latest())
        transactions.delete(usdExpense.id)
        assertEquals("32.40", latest())
        transactions.delete(rateTransfer.id)
        assertEquals("31.00", latest())
        assertNull(balances.latestRateOf(main.id))
    }

    @Test
    fun aSameCurrencyTransferDoesNotChangeTheLatestRateOfAnAccountThatHasARatedRecord() {
        val usd = foreignAccount("美元一", Currency.USD, 10_000, "31.00")
        val other = foreignAccount("美元二", Currency.USD, 0, "30.00")
        transactions.add(income(usd, 100, "32.40", CalendarDate(2026, 11, 1)))

        transactions.add(transfer(usd, other, 1_000).copy(date = CalendarDate(2026, 11, 20)))

        assertEquals(parseRate("32.40"), balances.latestRateOf(usd.id))
        assertEquals(parseRate("30.00"), balances.latestRateOf(other.id))
    }

    // ---- The second table of the calculation examples ----

    @Test
    fun theCalculationExampleWithItemsAndACrossCurrencyTransferGivesTheListedBalances() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 50_000, "32.00")
        assertEquals(10_000L to 50_000L, balances.balanceOf(bank.id) to balances.balanceOf(usd.id))

        val spend = transactions.add(expense(usd, 3_000, "32.15"))
        assertEquals(965L, balances.twdValueOf(spend))
        assertEquals(10_000L to 47_000L, balances.balanceOf(bank.id) to balances.balanceOf(usd.id))

        val amountIn = TwdConversion.fromTwd(3_215, Currency.USD, parseRate("32.15"))
        assertEquals(10_000L, amountIn)
        val moved = transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = amountIn))
        assertEquals(6_785L to 57_000L, balances.balanceOf(bank.id) to balances.balanceOf(usd.id))

        val recalculated = TwdConversion.rateOf(3_215, 9_950, Currency.USD)!!
        assertEquals("32.311558", recalculated.toString())
        transactions.edit(moved.id, TransactionDraft(
            TransactionType.TRANSFER, day, 3_215, bank.id, toAccountId = usd.id, rate = recalculated, amountIn = 9_950,
        ))
        assertEquals(6_785L to 56_950L, balances.balanceOf(bank.id) to balances.balanceOf(usd.id))
        assertEquals(recalculated, balances.latestRateOf(usd.id))
    }

    @Test
    fun theFirstCalculationExampleStillGivesItsBalancesAndTotalAssets() {
        val bank = twdAccount("活存", 10_000)
        val cash = twdAccount("現金", 2_000)
        fun row() = Triple(balances.balanceOf(bank.id), balances.balanceOf(cash.id), balances.totalAssets())
        assertEquals(Triple(10_000L, 2_000L, 12_000L), row())

        val spend = transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 500, bank.id, categoryId = food.id))
        assertEquals(Triple(9_500L, 2_000L, 11_500L), row())
        transactions.add(transfer(bank, cash, 1_000))
        assertEquals(Triple(8_500L, 3_000L, 11_500L), row())
        transactions.edit(spend.id, TransactionDraft(TransactionType.EXPENSE, day, 300, bank.id, categoryId = food.id))
        assertEquals(Triple(8_700L, 3_000L, 11_700L), row())
        transactions.delete(spend.id)
        assertEquals(Triple(9_000L, 3_000L, 12_000L), row())
    }

    @Test
    fun theTwdValueOfARecordIsTheAmountForATwdAccountAndAmountTimesRateForAForeignAccount() {
        val bank = twdAccount("活存", 0)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val jpy = foreignAccount("日圓", Currency.JPY, 0, "0.2150")

        assertEquals(1_234L, balances.twdValueOf(transactions.add(expense(bank, 1_234, null))))
        assertEquals(965L, balances.twdValueOf(transactions.add(expense(usd, 3_000, "32.15"))))
        assertEquals(538L, balances.twdValueOf(transactions.add(income(jpy, 2_500, "0.2150"))))
    }

    @Test
    fun aTransferHasNoTwdValue() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val moved = transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 10_000))

        assertNull(balances.twdValueOf(moved))
    }

    // ---- Records and rates ----

    @Test
    fun aForeignExpenseOrIncomeNeedsARate() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")

        assertEquals(DomainError.RecordRateRequired, errorOf { transactions.add(expense(usd, 100, null)) })
        assertEquals(DomainError.RecordRateRequired, errorOf { transactions.add(income(usd, 100, null)) })
        assertEquals(emptyList(), transactionRepo.getAll())
    }

    @Test
    fun aTwdExpenseOrIncomeHasNoRate() {
        val bank = twdAccount("活存", 0)

        assertEquals(DomainError.RecordRateNotAllowed, errorOf { transactions.add(expense(bank, 100, "1.00")) })
        assertEquals(DomainError.RecordRateNotAllowed, errorOf { transactions.add(income(bank, 100, "1.00")) })
        assertEquals(emptyList(), transactionRepo.getAll())
    }

    @Test
    fun anExpenseHasNoAmountIn() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")

        val error = errorOf {
            transactions.add(expense(usd, 100, "31.00").copy(amountIn = 100))
        }

        assertEquals(DomainError.AmountInNotAllowed, error)
    }

    @Test
    fun aSavedForeignRecordKeepsItsRateAndAnEditChangesIt() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val added = transactions.add(expense(usd, 100, "31.50"))

        val edited = transactions.edit(added.id, expense(usd, 100, "32.123456"))

        assertEquals(parseRate("31.50"), added.rate)
        assertEquals(parseRate("32.123456"), edited.rate)
        assertEquals(edited, transactions.get(added.id))
    }

    @Test
    fun aRecordMovedToAnotherAccountIsCheckedByTheCurrencyOfTheNewAccount() {
        val bank = twdAccount("活存", 0)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val added = transactions.add(expense(bank, 100, null))

        assertEquals(DomainError.RecordRateRequired, errorOf { transactions.edit(added.id, expense(usd, 100, null)) })
        val moved = transactions.edit(added.id, expense(usd, 100, "31.00"))
        assertEquals(usd.id, moved.accountId)
        assertEquals(parseRate("31.00"), moved.rate)
    }

    // ---- Amount limits by currency ----

    @Test
    fun theAmountLimitFollowsTheCurrencyOfTheAccount() {
        val bank = twdAccount("活存", 0)
        val usd = foreignAccount("美元", Currency.USD, 0, "1.00")
        val jpy = foreignAccount("日圓", Currency.JPY, 0, "1.00")

        transactions.add(expense(bank, 999_999_999, null))
        transactions.add(expense(jpy, 999_999_999, "1.00"))
        transactions.add(expense(usd, 99_999_999_999, "1.00"))
        transactions.add(expense(usd, 1, "1.00"))

        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(expense(bank, 1_000_000_000, null)) })
        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(expense(jpy, 1_000_000_000, "1.00")) })
        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(expense(usd, 100_000_000_000, "1.00")) })
        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(expense(usd, 0, "1.00")) })
        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(expense(jpy, -5, "1.00")) })
    }

    @Test
    fun theLargestAmountAtARateAboveTheLimitIsRefusedAndSavesNothing() {
        val usd = foreignAccount("美元", Currency.USD, 0, "1.00")
        val aboveLimit = ExchangeRate.ofMicros(9_000_000_000_000_000_000L)

        val error = errorOf { transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 99_999_999_999, usd.id, categoryId = food.id, rate = aboveLimit)) }

        assertEquals(DomainError.ExchangeRateTooLarge, error)
        assertEquals(emptyList(), transactionRepo.getAll())
    }

    @Test
    fun theLargestAmountAtTheLargestRateWhoseProductWrapsA64BitIntegerSavesWithTheExactValue() {
        val usd = foreignAccount("美元", Currency.USD, 0, "1.00")

        val saved = transactions.add(expense(usd, 99_999_999_999, "9999.999999"))

        // 99,999,999,999 cents x 9,999,999,999 millionths is about 1e21: it wraps a 64-bit product.
        assertEquals(9_999_999_998_900L, balances.twdValueOf(saved))
    }

    // ---- Transfers ----

    @Test
    fun aTransferBetweenUsdAndJpyAccountsIsRefusedWhateverTheValues() {
        val usd = foreignAccount("美元", Currency.USD, 10_000, "31.00")
        val jpy = foreignAccount("日圓", Currency.JPY, 10_000, "0.2150")

        assertEquals(DomainError.UnsupportedTransfer, errorOf { transactions.add(transfer(usd, jpy, 1_000)) })
        assertEquals(
            DomainError.UnsupportedTransfer,
            errorOf { transactions.add(transfer(usd, jpy, 1_000, rateText = "0.2150", amountIn = 4_651)) },
        )
        assertEquals(DomainError.UnsupportedTransfer, errorOf { transactions.add(transfer(jpy, usd, 1_000)) })
        assertEquals(emptyList(), transactionRepo.getAll())
    }

    @Test
    fun aTransferBetweenTwoUsdAccountsSavesWithOneAmountAndNoRate() {
        val first = foreignAccount("美元一", Currency.USD, 10_000, "31.00")
        val second = foreignAccount("美元二", Currency.USD, 0, "31.00")

        val moved = transactions.add(transfer(first, second, 2_500))

        assertNull(moved.rate)
        assertNull(moved.amountIn)
        assertEquals(7_500L, balances.balanceOf(first.id))
        assertEquals(2_500L, balances.balanceOf(second.id))
    }

    @Test
    fun aSameCurrencyTransferRefusesARateAndAnAmountIn() {
        val first = foreignAccount("美元一", Currency.USD, 10_000, "31.00")
        val second = foreignAccount("美元二", Currency.USD, 0, "31.00")
        val bank = twdAccount("活存", 1_000)
        val cash = twdAccount("現金", 0)

        assertEquals(DomainError.RecordRateNotAllowed, errorOf { transactions.add(transfer(first, second, 100, rateText = "1.00")) })
        assertEquals(DomainError.AmountInNotAllowed, errorOf { transactions.add(transfer(first, second, 100, amountIn = 100)) })
        assertEquals(DomainError.RecordRateNotAllowed, errorOf { transactions.add(transfer(bank, cash, 100, rateText = "1.00")) })
        assertEquals(DomainError.AmountInNotAllowed, errorOf { transactions.add(transfer(bank, cash, 100, amountIn = 100)) })
    }

    @Test
    fun aTransferBetweenTwdAccountsStillMovesOneAmountAndKeepsTotalAssets() {
        val bank = twdAccount("活存", 5_000)
        val cash = twdAccount("現金", 1_000)

        transactions.add(transfer(bank, cash, 1_500))

        assertEquals(3_500L, balances.balanceOf(bank.id))
        assertEquals(2_500L, balances.balanceOf(cash.id))
        assertEquals(6_000L, balances.totalAssets())
    }

    @Test
    fun aTwdToForeignTransferLosesTheAmountOutAndGainsTheAmountIn() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")

        val moved = transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 10_000))

        assertEquals(3_215L, moved.amount)
        assertEquals(10_000L, moved.amountIn)
        assertEquals(parseRate("32.15"), moved.rate)
        assertEquals(6_785L, balances.balanceOf(bank.id))
        assertEquals(10_000L, balances.balanceOf(usd.id))
    }

    @Test
    fun aForeignToTwdTransferLosesTheForeignAmountAndGainsTheTwdAmountIn() {
        val bank = twdAccount("活存", 0)
        val usd = foreignAccount("美元", Currency.USD, 10_000, "31.00")

        transactions.add(transfer(usd, bank, 1_000, rateText = "32.40", amountIn = 324))

        assertEquals(9_000L, balances.balanceOf(usd.id))
        assertEquals(324L, balances.balanceOf(bank.id))
    }

    @Test
    fun aCrossCurrencyTransferNeedsARateAndAnAmountIn() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")

        assertEquals(DomainError.RecordRateRequired, errorOf { transactions.add(transfer(bank, usd, 100, amountIn = 100)) })
        assertEquals(DomainError.AmountInRequired, errorOf { transactions.add(transfer(bank, usd, 100, rateText = "31.00")) })
        assertEquals(DomainError.RecordRateRequired, errorOf { transactions.add(transfer(usd, bank, 100, amountIn = 100)) })
        assertEquals(DomainError.AmountInRequired, errorOf { transactions.add(transfer(usd, bank, 100, rateText = "31.00")) })
    }

    // ---- The amount in must agree with the amount out and the rate ----

    @Test
    fun aTwdToForeignTransferWithAnAmountInThatIsNeitherTheConvertedAmountNorBehindTheRateIsRefusedAndSavesNothing() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")

        val error = errorOf { transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 50_000)) }

        assertEquals(DomainError.AmountInMismatch, error)
        assertEquals(emptyList(), transactionRepo.getAll())
        assertEquals(10_000L, balances.totalAssets() - balances.accountBalanceOf(usd.id).twdValue)
        assertEquals(10_000L, balances.totalAssets())
        assertEquals(0L, balances.balanceOf(usd.id))
    }

    @Test
    fun aForeignToTwdTransferWithAnAmountInThatIsNeitherTheConvertedAmountNorBehindTheRateIsRefused() {
        val bank = twdAccount("活存", 0)
        val usd = foreignAccount("美元", Currency.USD, 10_000, "31.00")

        assertEquals(DomainError.AmountInMismatch, errorOf { transactions.add(transfer(usd, bank, 1_000, rateText = "32.40", amountIn = 500)) })
        assertEquals(DomainError.AmountInMismatch, errorOf { transactions.add(transfer(usd, bank, 1_000, rateText = "32.40", amountIn = 323)) })
        assertEquals(DomainError.AmountInMismatch, errorOf { transactions.add(transfer(usd, bank, 1_000, rateText = "32.40", amountIn = 325)) })
        assertEquals(emptyList(), transactionRepo.getAll())
    }

    @Test
    fun anAmountInOneUnitAwayFromTheConvertedAmountIsRefusedWhenTheRateIsNotRecalculated() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val jpy = foreignAccount("日圓", Currency.JPY, 0, "0.2150")

        assertEquals(DomainError.AmountInMismatch, errorOf { transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 9_999)) })
        assertEquals(DomainError.AmountInMismatch, errorOf { transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 10_001)) })
        assertEquals(DomainError.AmountInMismatch, errorOf { transactions.add(transfer(bank, jpy, 1_000, rateText = "0.2150", amountIn = 4_652)) })
        assertEquals(emptyList(), transactionRepo.getAll())
    }

    @Test
    fun aTransferWithTheConvertedAmountInSavesInBothDirectionsAndForJpy() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 10_000, "31.00")
        val jpy = foreignAccount("日圓", Currency.JPY, 0, "0.2150")

        transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 10_000))
        transactions.add(transfer(usd, bank, 1_000, rateText = "32.40", amountIn = 324))
        transactions.add(transfer(bank, jpy, 1_000, rateText = "0.2150", amountIn = 4_651))

        assertEquals(3, transactionRepo.getAll().size)
    }

    @Test
    fun aTransferWithAnEditedAmountInAndTheRecalculatedRateSavesInBothDirections() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 10_000, "31.00")

        val recalculatedIn = TwdConversion.rateOf(3_215, 9_950, Currency.USD)!!
        val into = transactions.add(
            TransactionDraft(TransactionType.TRANSFER, day, 3_215, bank.id, toAccountId = usd.id, rate = recalculatedIn, amountIn = 9_950),
        )
        val recalculatedOut = TwdConversion.rateOf(330, 1_000, Currency.USD)!!
        val out = transactions.add(
            TransactionDraft(TransactionType.TRANSFER, day, 1_000, usd.id, toAccountId = bank.id, rate = recalculatedOut, amountIn = 330),
        )

        assertEquals("32.311558", into.rate.toString())
        assertEquals("33.00", out.rate.toString())
        assertEquals(2, transactionRepo.getAll().size)
    }

    @Test
    fun anAmountInThatWasEditedButKeepsTheOldRateIsRefused() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 10_000, "31.00")

        assertEquals(DomainError.AmountInMismatch, errorOf { transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 9_950)) })
        assertEquals(DomainError.AmountInMismatch, errorOf { transactions.add(transfer(usd, bank, 1_000, rateText = "32.40", amountIn = 330)) })
        assertEquals(emptyList(), transactionRepo.getAll())
    }

    @Test
    fun editingATransferToAnAmountInThatDisagreesIsRefusedAndKeepsTheStoredRecord() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val moved = transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 10_000))

        val error = errorOf { transactions.edit(moved.id, transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 50_000)) }

        assertEquals(DomainError.AmountInMismatch, error)
        assertEquals(moved, transactions.get(moved.id))
        assertEquals(10_000L, balances.balanceOf(usd.id))
    }

    @Test
    fun theCheckOfADraftRefusesADisagreeingAmountInToo() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")

        assertEquals(DomainError.AmountInMismatch, errorOf { transactions.check(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 50_000)) })
        transactions.check(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 10_000))
    }

    @Test
    fun theAmountInOfARangeErrorIsReportedBeforeAMismatch() {
        val bank = twdAccount("活存", 0)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")

        assertEquals(DomainError.AmountInOutOfRange, errorOf { transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 100_000_000_000)) })
        assertEquals(DomainError.AmountInOutOfRange, errorOf { transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 0)) })
    }

    @Test
    fun theAmountInLimitFollowsTheCurrencyOfTheTargetAccount() {
        val bank = twdAccount("活存", 0)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val jpy = foreignAccount("日圓", Currency.JPY, 0, "0.2150")

        transactions.add(transferWithRecalculatedRate(bank, usd, 999_999_999, amountIn = 99_999_999_999))
        transactions.add(transferWithRecalculatedRate(bank, jpy, 999_999_999, amountIn = 999_999_999))
        transactions.add(transferWithRecalculatedRate(usd, bank, 99_999_999_999, amountIn = 999_999_999))
        transactions.add(transferWithRecalculatedRate(bank, usd, 99, amountIn = 1))

        assertEquals(DomainError.AmountInOutOfRange, errorOf { transactions.add(transfer(bank, usd, 100, rateText = "1", amountIn = 100_000_000_000)) })
        assertEquals(DomainError.AmountInOutOfRange, errorOf { transactions.add(transfer(bank, jpy, 100, rateText = "1", amountIn = 1_000_000_000)) })
        assertEquals(DomainError.AmountInOutOfRange, errorOf { transactions.add(transfer(usd, bank, 100, rateText = "1", amountIn = 1_000_000_000)) })
        assertEquals(DomainError.AmountInOutOfRange, errorOf { transactions.add(transfer(bank, usd, 100, rateText = "1", amountIn = 0)) })
    }

    @Test
    fun theAmountOutLimitFollowsTheCurrencyOfTheSourceAccount() {
        val bank = twdAccount("活存", 0)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")

        transactions.add(transfer(usd, bank, 99_999_999_999, rateText = "0.000001", amountIn = 1_000))
        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { transactions.add(transfer(usd, bank, 100_000_000_000, rateText = "1", amountIn = 1)) },
        )
        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { transactions.add(transfer(bank, usd, 1_000_000_000, rateText = "1", amountIn = 1)) },
        )
    }

    @Test
    fun editingATransferChangesBothSidesAndKeepsTheTypeRule() {
        val bank = twdAccount("活存", 10_000)
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val moved = transactions.add(transfer(bank, usd, 3_215, rateText = "32.15", amountIn = 10_000))

        val edited = transactions.edit(moved.id, transfer(bank, usd, 3_000, rateText = "32.00", amountIn = 9_375))

        assertEquals(7_000L, balances.balanceOf(bank.id))
        assertEquals(9_375L, balances.balanceOf(usd.id))
        assertEquals(edited, transactions.get(moved.id))
        assertEquals(DomainError.TransactionTypeChanged, errorOf { transactions.edit(moved.id, expense(usd, 100, "31.00")) })
    }

    // ---- Save time ----

    @Test
    fun theSaveTimeIsSetWhenARecordIsAddedAndEachLaterSaveIsLater() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")

        val first = transactions.add(income(usd, 100, "31.00"))
        val second = transactions.add(income(usd, 100, "31.00"))

        assertEquals(5_000L, first.savedAt)
        assertEquals(5_001L, second.savedAt)
    }

    @Test
    fun editingARecordUpdatesItsSaveTimeAndKeepsItsCreationOrder() {
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val first = transactions.add(income(usd, 100, "31.00"))
        val second = transactions.add(income(usd, 100, "31.00"))

        val edited = transactions.edit(first.id, income(usd, 200, "31.00"))

        assertEquals(5_002L, edited.savedAt)
        assertEquals(first.createdOrder, edited.createdOrder)
        assertEquals(edited.savedAt, transactions.get(first.id)!!.savedAt)
        assertTrue(edited.savedAt > second.savedAt)
    }

    @Test
    fun theSaveTimeFollowsTheClockWhenTheClockMovesForward() {
        var now = 1_000L
        val service = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { now }, stores = InMemoryStoreRepository())
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val first = service.add(income(usd, 100, "31.00"))
        now = 9_000L

        val second = service.add(income(usd, 100, "31.00"))

        assertEquals(1_000L, first.savedAt)
        assertEquals(9_000L, second.savedAt)
    }

    @Test
    fun theSaveTimeStillRisesWhenTheClockGoesBack() {
        var now = 9_000L
        val service = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { now }, stores = InMemoryStoreRepository())
        val usd = foreignAccount("美元", Currency.USD, 0, "31.00")
        val first = service.add(income(usd, 100, "31.00"))
        now = 100L

        val second = service.add(income(usd, 100, "31.00"))

        assertEquals(9_001L, second.savedAt)
        assertTrue(second.savedAt > first.savedAt)
    }

    @Test
    fun recordsPreparedForARecurringRunGetRisingSaveTimes() {
        val bank = twdAccount("活存", 0)
        val drafts = listOf(
            TransactionDraft(TransactionType.EXPENSE, day, 10, bank.id, categoryId = food.id),
            TransactionDraft(TransactionType.EXPENSE, day, 20, bank.id, categoryId = food.id),
        )

        val prepared = transactions.prepareRecurring(drafts)

        assertEquals(listOf(5_000L, 5_001L), prepared.map { it.savedAt })
    }

    // ---- Minimum balance in the account currency ----

    @Test
    fun theUsdRowOfTheMinimumBalanceExampleIsABreachAndComparesInUsd() {
        val usd = foreignAccount("美元", Currency.USD, 5_000, "32.00", minimum = 1_000)
        val spend = Transaction("new", TransactionType.EXPENSE, day, 4_001, usd.id, categoryId = food.id, createdOrder = 1, rate = parseRate("32.00"))

        val breaches = balances.minimumBalanceBreaches(null, spend)

        assertEquals(listOf(usd.id), breaches.map { it.account.id })
        assertEquals(999L, breaches.single().balanceAfter)
    }

    @Test
    fun anExpenseThatLeavesExactlyTheUsdMinimumIsNoBreach() {
        val usd = foreignAccount("美元", Currency.USD, 5_000, "32.00", minimum = 1_000)
        val spend = Transaction("new", TransactionType.EXPENSE, day, 4_000, usd.id, categoryId = food.id, createdOrder = 1, rate = parseRate("32.00"))

        assertEquals(emptyList(), balances.minimumBalanceBreaches(null, spend))
    }

    @Test
    fun theTwdRowsOfTheMinimumBalanceExampleGiveTheListedResults() {
        val bank = twdAccount("活存", 3_000, minimum = 1_000)
        fun spend(amount: Long) = Transaction("new", TransactionType.EXPENSE, day, amount, bank.id, categoryId = food.id, createdOrder = 1)

        assertEquals(emptyList(), balances.minimumBalanceBreaches(null, spend(2_000)))
        assertEquals(999L, balances.minimumBalanceBreaches(null, spend(2_001)).single().balanceAfter)
    }

    @Test
    fun aTransferOutOfAForeignAccountComparesTheForeignBalanceAndTheTwdSideIsNotLowered() {
        val bank = twdAccount("活存", 100, minimum = 50)
        val usd = foreignAccount("美元", Currency.USD, 5_000, "32.00", minimum = 1_000)
        val moved = Transaction(
            "new", TransactionType.TRANSFER, day, 4_500, usd.id, toAccountId = bank.id, createdOrder = 1,
            rate = parseRate("32.00"), amountIn = 1_440,
        )

        val breaches = balances.minimumBalanceBreaches(null, moved)

        assertEquals(listOf(usd.id), breaches.map { it.account.id })
        assertEquals(500L, breaches.single().balanceAfter)
    }

    @Test
    fun aTransferIntoAForeignAccountUsesTheAmountInNotTheAmountOut() {
        val bank = twdAccount("活存", 10_000, minimum = 9_000)
        val usd = foreignAccount("美元", Currency.USD, 0, "32.00", minimum = 1_000)
        val moved = Transaction(
            "new", TransactionType.TRANSFER, day, 3_200, bank.id, toAccountId = usd.id, createdOrder = 1,
            rate = parseRate("32.00"), amountIn = 10_000,
        )

        val breaches = balances.minimumBalanceBreaches(null, moved)

        assertEquals(listOf(bank.id), breaches.map { it.account.id })
        assertEquals(6_800L, breaches.single().balanceAfter)
    }

    // ---- Total assets and overflow ----

    @Test
    fun theTotalAssetsAreTheTwdBalancesPlusTheTwdValuesOfTheShownForeignAccounts() {
        twdAccount("活存", 10_000)
        foreignAccount("美元", Currency.USD, 10_000, "31.00")
        val hidden = foreignAccount("歐元", Currency.EUR, 10_000, "35.00")
        accounts.archive(hidden.id)

        val overview = balances.overview()

        assertEquals(13_100L, overview.totalAssets)
        assertEquals(listOf(3_100L, 10_000L), overview.accounts.map { it.twdValue }.sorted())
    }

    @Test
    fun theTotalAssetsAddTheRoundedTwdValueOfEachForeignAccountIncludingANegativeOne() {
        twdAccount("Main TWD", 10_000)
        val a = foreignAccount("JPY A", Currency.JPY, 1_000, "0.2155")
        val b = foreignAccount("JPY B", Currency.JPY, 1_000, "0.2155")
        val c = foreignAccount("JPY C", Currency.JPY, 0, "0.2150")
        transactions.add(expense(c, 2_500, "0.2150"))
        val old = foreignAccount("USD Old", Currency.USD, 10_000, "31.00")
        accounts.archive(old.id)

        // 215.5 rounds up to 216 for each account; the sum of the shown values is 432, not the 431 of the exact sum.
        assertEquals(216L, balances.accountBalanceOf(a.id).twdValue)
        assertEquals(216L, balances.accountBalanceOf(b.id).twdValue)
        assertEquals(-538L, balances.accountBalanceOf(c.id).twdValue)
        assertEquals(9_894L, balances.totalAssets())

        // Without JPY C the shown values add up to 432 and the exact values to 431, so this total tells the two sums apart.
        accounts.archive(c.id)
        assertEquals(10_432L, balances.totalAssets())
        accounts.unarchive(c.id)

        accounts.unarchive(old.id)
        assertEquals(12_994L, balances.totalAssets())

        listOf(a, b, c, old).forEach { accounts.archive(it.id) }
        assertEquals(10_000L, balances.totalAssets())
    }

    @Test
    fun aTwdValueOutOfRangeOfOneAccountIsAnErrorOfTheOverview() {
        storedAccount("美元", Currency.USD, 99_999_999_999, 9_000_000_000_000_000_000L)

        assertEquals(DomainError.TwdValueOutOfRange, errorOf { balances.overview() })
        assertEquals(DomainError.TwdValueOutOfRange, errorOf { balances.totalAssets() })
    }

    @Test
    fun aTotalThatIsAboveTheLimitIsAnErrorAndNeverAWrappedNegativeSum() {
        // Each account is worth 99,999,999,999 cents x 6,000,000,000 = 5,999,999,999,940,000,000; two of them wrap a 64-bit sum.
        storedAccount("美元一", Currency.USD, 99_999_999_999, 6_000_000_000_000_000L)
        storedAccount("美元二", Currency.USD, 99_999_999_999, 6_000_000_000_000_000L)

        assertEquals(DomainError.TwdValueOutOfRange, errorOf { balances.totalAssets() })
    }
}
