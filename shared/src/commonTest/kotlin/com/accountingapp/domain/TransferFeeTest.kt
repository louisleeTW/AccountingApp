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
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.domain.transaction.toTransaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The optional fee of a transfer (收支紀錄.md 紀錄類型, 匯率與新台幣價值, 跨幣別轉帳, 轉帳手續費, 存款下限確認, 計算範例;
 * 帳戶管理.md 帳戶類型與幣別, 跨功能; D-96, D-97): the range, the balances, the TWD value, the rate of a transfer between two
 * accounts of one foreign currency, the minimum-balance check, and the order of the checks.
 */
class TransferFeeTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = InMemoryStoreRepository())
    private val balances = BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())
    private val monthly = MonthlyService(transactionRepo, categoryRepo, accountRepo, InMemoryStoreRepository())

    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val salary = categories.add(CategoryType.INCOME, "薪資")
    private val day = CalendarDate(2026, 11, 21)

    private fun rate(text: String) = ExchangeRate.parse(text)

    private fun twd(name: String, balance: Long, minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum)

    private fun foreign(name: String, currency: Currency, balance: Long, initialRate: String = "31.00", minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum, currency = currency, initialRate = rate(initialRate))

    private fun transfer(
        from: Account,
        to: Account,
        amount: Long,
        fee: Long = 0,
        rateText: String? = null,
        amountIn: Long? = null,
        date: CalendarDate = day,
    ) = TransactionDraft(
        TransactionType.TRANSFER, date, amount, from.id, toAccountId = to.id, rate = rateText?.let(::rate), amountIn = amountIn, fee = fee,
    )

    private fun balanceOf(account: Account) = balances.balanceOf(account.id)

    /** The record that a save would write, as the form builds it for the minimum-balance check. */
    private fun recordOf(draft: TransactionDraft, id: String = "preview"): Transaction = draft.toTransaction(id = id, createdOrder = 0)

    // ---- The default and the part of the record ----

    @Test
    fun aTransferDraftWithoutAFeeHasTheFee0() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)

        assertEquals(0L, transfer(from, to, 1_000).fee)
    }

    @Test
    fun aTransferSavedWithoutAFeeHasTheFee0AndMovesOnlyTheAmount() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)

        val saved = transactions.add(transfer(from, to, 1_000))

        assertEquals(0L, saved.fee)
        assertEquals(9_000L, balanceOf(from))
        assertEquals(3_000L, balanceOf(to))
    }

    @Test
    fun theFeeIsPartOfTheTransferRecordAndMakesNoSecondRecord() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)

        val saved = transactions.add(transfer(from, to, 1_000, fee = 15))

        assertEquals(15L, saved.fee)
        assertEquals(15L, transactions.get(saved.id)!!.fee)
        assertEquals(listOf(saved.id), transactionRepo.getAll().map { it.id })
        assertEquals(TransactionType.TRANSFER, transactionRepo.getAll().single().type)
    }

    // ---- The balances (計算範例, 帳戶類型與幣別) ----

    @Test
    fun aTransferOf1000WithTheFee15LeavesTheSourceAccountAt8985AndTheTargetAt3000() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)

        transactions.add(transfer(from, to, 1_000, fee = 15))

        assertEquals(8_985L, balanceOf(from))
        assertEquals(3_000L, balanceOf(to))
    }

    @Test
    fun theTargetAccountRisesByTheAmountInOnlyAndTheFeeDoesNotChangeIt() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)
        transactions.add(transfer(from, to, 1_000))
        val without = balanceOf(to)

        transactions.add(transfer(from, to, 1_000, fee = 999))

        assertEquals(without + 1_000L, balanceOf(to))
    }

    @Test
    fun aFeeBetweenTwoTwdAccountsLowersTheTotalAssetsByTheFeeAndATransferWithoutFeeKeepsThem() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)
        assertEquals(12_000L, balances.totalAssets())

        transactions.add(transfer(from, to, 1_000))
        assertEquals(12_000L, balances.totalAssets())

        transactions.add(transfer(from, to, 1_000, fee = 15))
        assertEquals(11_985L, balances.totalAssets())
    }

    @Test
    fun theExampleTableOfTheFeeRowsGivesTheBalancesOfBothTransfers() {
        val bank = twd("活存", 10_000)
        val cash = twd("現金", 2_000)
        val usd = foreign("美元", Currency.USD, 50_000, "31.00")

        transactions.add(transfer(bank, cash, 1_000, fee = 15))
        assertEquals(8_985L, balanceOf(bank))

        val saved = transactions.add(transfer(usd, bank, 10_000, fee = 100, rateText = "32.15", amountIn = 3_215))
        assertEquals(12_200L, balanceOf(bank))
        assertEquals(39_900L, balanceOf(usd))
        assertEquals(32L, saved.feeTwdValue(Currency.USD))
    }

    @Test
    fun aTransferOfUsd100At3215WithTheFeeUsd1LeavesTheUsdAccountAt399AndGivesTheFeeTheTwdValue32() {
        val bank = twd("活存", 8_985)
        val usd = foreign("美元", Currency.USD, 50_000, "31.00")

        val saved = transactions.add(transfer(usd, bank, 10_000, fee = 100, rateText = "32.15", amountIn = 3_215))

        assertEquals(39_900L, balanceOf(usd))
        assertEquals(12_200L, balanceOf(bank))
        assertEquals(32L, saved.feeTwdValue(Currency.USD))
        assertEquals(32L, balances.feeTwdValueOf(saved))
    }

    @Test
    fun aTransferFromATwdAccountToAForeignAccountTakesTheFeeInTwdAndTheTargetGetsTheAmountIn() {
        val bank = twd("活存", 10_000)
        val usd = foreign("美元", Currency.USD, 50_000)

        transactions.add(transfer(bank, usd, 3_215, fee = 15, rateText = "32.15", amountIn = 10_000))

        assertEquals(10_000L - 3_215L - 15L, balanceOf(bank))
        assertEquals(60_000L, balanceOf(usd))
    }

    @Test
    fun theFeeOfAJpyAccountIsAWholeNumberOfYenAndLowersTheBalanceByYen() {
        val jpy = foreign("日圓", Currency.JPY, 100_000, "0.2150")
        val bank = twd("活存", 0)

        transactions.add(transfer(jpy, bank, 10_000, fee = 100, rateText = "0.2150", amountIn = 2_150))

        assertEquals(89_900L, balanceOf(jpy))
        assertEquals(2_150L, balanceOf(bank))
    }

    // ---- The edit and the delete ----

    @Test
    fun anEditThatChangesTheFeeChangesTheBalanceOfTheSourceByTheDifferenceAndKeepsTheRecord() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)
        val saved = transactions.add(transfer(from, to, 1_000, fee = 15))

        val edited = transactions.edit(saved.id, transfer(from, to, 1_000, fee = 40))

        assertEquals(saved.id, edited.id)
        assertEquals(40L, transactions.get(saved.id)!!.fee)
        assertEquals(8_960L, balanceOf(from))
        assertEquals(3_000L, balanceOf(to))
        assertEquals(1, transactionRepo.getAll().size)
    }

    @Test
    fun anEditThatClearsTheFeeGivesBackTheFee() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)
        val saved = transactions.add(transfer(from, to, 1_000, fee = 15))

        transactions.edit(saved.id, transfer(from, to, 1_000, fee = 0))

        assertEquals(0L, transactions.get(saved.id)!!.fee)
        assertEquals(9_000L, balanceOf(from))
    }

    @Test
    fun anEditThatAddsAFeeToATransferWithoutOneLowersTheSourceByTheFee() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)
        val saved = transactions.add(transfer(from, to, 1_000))

        transactions.edit(saved.id, transfer(from, to, 1_000, fee = 15))

        assertEquals(8_985L, balanceOf(from))
    }

    @Test
    fun aDeleteGivesBackTheAmountAndTheFeeToTheSourceAccount() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)
        val saved = transactions.add(transfer(from, to, 1_000, fee = 15))

        transactions.delete(saved.id)

        assertEquals(10_000L, balanceOf(from))
        assertEquals(2_000L, balanceOf(to))
    }

    @Test
    fun aRefusedEditKeepsTheStoredFee() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 2_000)
        val saved = transactions.add(transfer(from, to, 1_000, fee = 15))

        assertEquals(DomainError.FeeOutOfRange, errorOf { transactions.edit(saved.id, transfer(from, to, 1_000, fee = 1_000_000_000)) })

        assertEquals(15L, transactions.get(saved.id)!!.fee)
        assertEquals(8_985L, balanceOf(from))
    }

    // ---- The range (D-97: 0 to 999,999,999 in the currency and the decimals of the source account) ----

    @Test
    fun aFeeOf0IsNoFeeAndTheLargestTwdFeeIsAccepted() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 0)

        assertEquals(0L, transactions.add(transfer(from, to, 1, fee = 0)).fee)
        assertEquals(999_999_999L, transactions.add(transfer(from, to, 1, fee = 999_999_999)).fee)
    }

    @Test
    fun aTwdFeeAbove999999999IsRefused() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 0)

        assertEquals(DomainError.FeeOutOfRange, errorOf { transactions.add(transfer(from, to, 1, fee = 1_000_000_000)) })
        assertTrue(transactionRepo.getAll().isEmpty())
    }

    @Test
    fun aFeeBelow0IsRefused() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 0)

        assertEquals(DomainError.FeeOutOfRange, errorOf { transactions.add(transfer(from, to, 1, fee = -1)) })
    }

    @Test
    fun theFeeOfAnIntegerForeignCurrencyIsAtMost999999999InWholeUnits() {
        val jpy = foreign("日圓", Currency.JPY, 0, "0.2150")
        val jpy2 = foreign("日圓二", Currency.JPY, 0, "0.2150")

        assertEquals(999_999_999L, transactions.add(transfer(jpy, jpy2, 1, fee = 999_999_999, rateText = "0.2150")).fee)
        assertEquals(DomainError.FeeOutOfRange, errorOf { transactions.add(transfer(jpy, jpy2, 1, fee = 1_000_000_000, rateText = "0.2150")) })
    }

    // D-97 and the field 手續費 say "0 to 999,999,999" with the decimals of the currency: the upper limit is 999,999,999.00 in
    // every currency, not the amount limit 999,999,999.99 (decision of the manager, QA round 1, INVAL-001).
    @Test
    fun theFeeOfADecimalForeignCurrencyIsAtMost999999999Point00InCents() {
        val usd = foreign("美元", Currency.USD, 0)
        val usd2 = foreign("美元二", Currency.USD, 0)

        assertEquals(99_999_999_900L, transactions.add(transfer(usd, usd2, 1, fee = 99_999_999_900, rateText = "31.80")).fee)
        assertEquals(DomainError.FeeOutOfRange, errorOf { transactions.add(transfer(usd, usd2, 1, fee = 99_999_999_901, rateText = "31.80")) })
        assertEquals(DomainError.FeeOutOfRange, errorOf { transactions.add(transfer(usd, usd2, 1, fee = 99_999_999_999, rateText = "31.80")) })
        assertEquals(DomainError.FeeOutOfRange, errorOf { transactions.add(transfer(usd, usd2, 1, fee = 100_000_000_000, rateText = "31.80")) })
    }

    @Test
    fun aRefusedUsdFeeAbove999999999Point00SavesNoRecordAndKeepsTheBalances() {
        val usdA = foreign("美元甲", Currency.USD, 50_000)
        val usdB = foreign("美元乙", Currency.USD, 50_000)

        val error = errorOf { transactions.add(transfer(usdA, usdB, 1_000, fee = 99_999_999_901, rateText = "31.80")) }

        assertEquals(DomainError.FeeOutOfRange, error)
        assertTrue(transactionRepo.getAll().isEmpty())
        assertEquals(50_000L, balanceOf(usdA))
        assertEquals(50_000L, balanceOf(usdB))
    }

    @Test
    fun aNegativeUsdFeeIsRefusedAndSavesNoRecord() {
        val usdA = foreign("美元甲", Currency.USD, 50_000)
        val usdB = foreign("美元乙", Currency.USD, 50_000)

        val error = errorOf { transactions.add(transfer(usdA, usdB, 1_000, fee = -1, rateText = "31.80")) }

        assertEquals(DomainError.FeeOutOfRange, error)
        assertTrue(transactionRepo.getAll().isEmpty())
        assertEquals(50_000L, balanceOf(usdA))
        assertEquals(50_000L, balanceOf(usdB))
    }

    @Test
    fun anEditToAUsdFeeAbove999999999Point00IsRefusedAndKeepsTheStoredFee() {
        val usdA = foreign("美元甲", Currency.USD, 50_000)
        val usdB = foreign("美元乙", Currency.USD, 50_000)
        val saved = transactions.add(transfer(usdA, usdB, 1_000, fee = 150, rateText = "31.80"))

        val error = errorOf { transactions.edit(saved.id, transfer(usdA, usdB, 1_000, fee = 99_999_999_901, rateText = "31.80")) }

        assertEquals(DomainError.FeeOutOfRange, error)
        assertEquals(150L, transactions.get(saved.id)!!.fee)
        assertEquals(50_000L - 1_000L - 150L, balanceOf(usdA))
    }

    @Test
    fun anEditToTheLargestUsdFee999999999Point00IsAccepted() {
        val usdA = foreign("美元甲", Currency.USD, 50_000)
        val usdB = foreign("美元乙", Currency.USD, 50_000)
        val saved = transactions.add(transfer(usdA, usdB, 1_000, fee = 150, rateText = "31.80"))

        transactions.edit(saved.id, transfer(usdA, usdB, 1_000, fee = 99_999_999_900, rateText = "31.80"))

        assertEquals(99_999_999_900L, transactions.get(saved.id)!!.fee)
    }

    @Test
    fun aFeeAbove999999999WholeUnitsIsRefusedForAForeignSourceToATwdTarget() {
        val usd = foreign("美元", Currency.USD, 0)
        val bank = twd("活存", 0)

        assertEquals(
            DomainError.FeeOutOfRange,
            errorOf { transactions.add(transfer(usd, bank, 100, fee = 100_000_000_000, rateText = "32.15", amountIn = 32)) },
        )
    }

    @Test
    fun theLargestUsdFeeAtTheLargestRateKeepsItsTwdValueInsideTheRange() {
        val usd = foreign("美元", Currency.USD, 0)
        val usd2 = foreign("美元二", Currency.USD, 0)

        // 999,999,999 x 9,999.999999 = 9,999,999,989,000.000001, rounded half up.
        val saved = transactions.add(transfer(usd, usd2, 1, fee = 99_999_999_900, rateText = "9999.999999"))

        assertEquals(9_999_999_989_000L, balances.feeTwdValueOf(saved))
    }

    @Test
    fun theLargestTwdFeeIsNotCutAtTheBalancesAndKeepsItsTwdValue() {
        val zero = twd("零", 0)
        val cash = twd("現金", 0)

        val saved = transactions.add(transfer(zero, cash, 1, fee = 999_999_999))

        assertEquals(-1_000_000_000L, balanceOf(zero))
        assertEquals(1L, balanceOf(cash))
        assertEquals(999_999_999L, balances.feeTwdValueOf(saved))
    }

    @Test
    fun theLargestUsdFeeIsNotCutAtTheBalancesOfTheTwoUsdAccounts() {
        val usdA = foreign("美元甲", Currency.USD, 0)
        val usdB = foreign("美元乙", Currency.USD, 0)

        val saved = transactions.add(transfer(usdA, usdB, 100, fee = 99_999_999_900, rateText = "9999.999999"))

        assertEquals(99_999_999_900L, saved.fee)
        assertEquals(-100_000_000_000L, balanceOf(usdA))
        assertEquals(100L, balanceOf(usdB))
        assertEquals(9_999_999_989_000L, balances.feeTwdValueOf(saved))
    }

    // ---- A fee only on a transfer ----

    @Test
    fun anExpenseOrAnIncomeWithAFeeIsRefused() {
        val bank = twd("活存", 10_000)

        assertEquals(
            DomainError.FeeNotAllowed,
            errorOf { transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 100, bank.id, categoryId = food.id, fee = 5)) },
        )
        assertEquals(
            DomainError.FeeNotAllowed,
            errorOf { transactions.add(TransactionDraft(TransactionType.INCOME, day, 100, bank.id, categoryId = salary.id, fee = 5)) },
        )
        assertTrue(transactionRepo.getAll().isEmpty())
    }

    @Test
    fun anExpenseAndAnIncomeWithoutAFeeHaveTheFee0() {
        val bank = twd("活存", 10_000)

        val expense = transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 100, bank.id, categoryId = food.id))
        val income = transactions.add(TransactionDraft(TransactionType.INCOME, day, 100, bank.id, categoryId = salary.id))

        assertEquals(0L, expense.fee)
        assertEquals(0L, income.fee)
        assertEquals(0L, balances.feeTwdValueOf(expense))
    }

    // ---- The TWD value of the fee ----

    @Test
    fun theTwdValueOfTheFeeOfATwdSourceIsTheFeeItselfAlsoForATransferToAForeignAccount() {
        val bank = twd("活存", 10_000)
        val usd = foreign("美元", Currency.USD, 50_000)

        val saved = transactions.add(transfer(bank, usd, 3_215, fee = 15, rateText = "32.15", amountIn = 10_000))

        assertEquals(15L, saved.feeTwdValue(Currency.TWD))
        assertEquals(15L, balances.feeTwdValueOf(saved))
    }

    @Test
    fun theTwdValueOfTheFeeOfATwdTransferIsTheFee() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 0)

        assertEquals(15L, balances.feeTwdValueOf(transactions.add(transfer(from, to, 1_000, fee = 15))))
    }

    @Test
    fun theTwdValueOfAForeignFeeIsTheFeeTimesTheRateRoundedHalfUpSoUsd1At3250Gives33AndAt3249Gives32() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val bank = twd("活存", 0)

        val half = transactions.add(transfer(usd, bank, 10_000, fee = 100, rateText = "32.50", amountIn = 3_250))
        val below = transactions.add(transfer(usd, bank, 10_000, fee = 100, rateText = "32.49", amountIn = 3_249))

        assertEquals(33L, balances.feeTwdValueOf(half))
        assertEquals(32L, balances.feeTwdValueOf(below))
    }

    @Test
    fun theTwdValueOfAnIntegerForeignFeeIsTheYenTimesTheRateRoundedHalfUp() {
        val jpy = foreign("日圓", Currency.JPY, 100_000, "0.2150")
        val bank = twd("活存", 0)

        val saved = transactions.add(transfer(jpy, bank, 10_000, fee = 100, rateText = "0.2150", amountIn = 2_150))

        assertEquals(22L, balances.feeTwdValueOf(saved))
    }

    @Test
    fun theTwdValueOfTheFeeOfATransferBetweenTwoUsdAccountsUsesTheRateOfThatTransfer() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val usd2 = foreign("美元二", Currency.USD, 0)

        val saved = transactions.add(transfer(usd, usd2, 10_000, fee = 100, rateText = "31.80"))

        assertEquals(32L, balances.feeTwdValueOf(saved))
        assertEquals(39_900L, balanceOf(usd))
        assertEquals(10_000L, balanceOf(usd2))
    }

    @Test
    fun aForeignTransferWithoutAFeeHasTheFeeTwdValue0AndNeedsNoRateForIt() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val usd2 = foreign("美元二", Currency.USD, 0)

        val saved = transactions.add(transfer(usd, usd2, 10_000))

        assertNull(saved.rate)
        assertEquals(0L, saved.feeTwdValue(Currency.USD))
        assertEquals(0L, balances.feeTwdValueOf(saved))
    }

    @Test
    fun theFeeTwdValueOfARecordOfAnUnknownAccountIsRefusedAsAnUnknownAccount() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 0)
        val saved = transactions.add(transfer(from, to, 1_000, fee = 15))

        assertEquals(DomainError.AccountNotFound, errorOf { balances.feeTwdValueOf(saved.copy(accountId = "missing")) })
    }

    // ---- A transfer between two accounts of one foreign currency (匯率與新台幣價值, 跨幣別轉帳, 轉帳手續費) ----

    @Test
    fun aTransferBetweenTwoUsdAccountsWithAFeeOfUsd1AndNoRateIsRefused() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val usd2 = foreign("美元二", Currency.USD, 0)

        assertEquals(DomainError.RecordRateRequired, errorOf { transactions.add(transfer(usd, usd2, 10_000, fee = 100)) })

        assertTrue(transactionRepo.getAll().isEmpty())
        assertEquals(50_000L, balanceOf(usd))
    }

    @Test
    fun aTransferBetweenTwoUsdAccountsWithAFeeOfUsd1AndTheRate3180SavesAndTheRateIsTheLatestRateOfBothAccounts() {
        val usd = foreign("美元", Currency.USD, 50_000, "31.00")
        val usd2 = foreign("美元二", Currency.USD, 10_000, "29.00")

        val saved = transactions.add(transfer(usd, usd2, 10_000, fee = 100, rateText = "31.80"))

        assertEquals(rate("31.80"), saved.rate)
        assertNull(saved.amountIn)
        assertEquals(rate("31.80"), balances.latestRateOf(usd.id))
        assertEquals(rate("31.80"), balances.latestRateOf(usd2.id))
        assertEquals(39_900L, balanceOf(usd))
        assertEquals(20_000L, balanceOf(usd2))
        // The value of both accounts follows the new latest rate: 399.00 x 31.80 and 200.00 x 31.80.
        assertEquals(12_688L, balances.accountBalanceOf(usd.id).twdValue)
        assertEquals(6_360L, balances.accountBalanceOf(usd2.id).twdValue)
    }

    @Test
    fun theRateOfTheFeeTransferIsTheLatestRateOnlyWhenItsDateAndSaveTimeAreTheLatest() {
        val usd = foreign("美元", Currency.USD, 50_000, "31.00")
        val usd2 = foreign("美元二", Currency.USD, 10_000, "29.00")
        transactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 25), 100, usd.id, categoryId = food.id, rate = rate("30.00")),
        )

        transactions.add(transfer(usd, usd2, 10_000, fee = 100, rateText = "31.80", date = CalendarDate(2026, 11, 20)))

        assertEquals(rate("30.00"), balances.latestRateOf(usd.id))
        assertEquals(rate("31.80"), balances.latestRateOf(usd2.id))
    }

    @Test
    fun aTransferBetweenTwoUsdAccountsWithAFeeOf0AndNoRateSavesWithoutARate() {
        val usd = foreign("美元", Currency.USD, 50_000, "31.00")
        val usd2 = foreign("美元二", Currency.USD, 0, "29.00")

        val saved = transactions.add(transfer(usd, usd2, 10_000))

        assertNull(saved.rate)
        assertEquals(rate("31.00"), balances.latestRateOf(usd.id))
        assertEquals(rate("29.00"), balances.latestRateOf(usd2.id))
    }

    @Test
    fun aTransferBetweenTwoUsdAccountsWithAFeeOf0AndARateIsStillRefused() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val usd2 = foreign("美元二", Currency.USD, 0)

        assertEquals(DomainError.RecordRateNotAllowed, errorOf { transactions.add(transfer(usd, usd2, 10_000, rateText = "31.80")) })
    }

    @Test
    fun theRateOfAFeeTransferAbove9999Point999999IsRefusedAndTheLimitItselfIsAccepted() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val usd2 = foreign("美元二", Currency.USD, 0)
        val tooLarge = transfer(usd, usd2, 10_000, fee = 100).copy(rate = ExchangeRate.ofMicros(ExchangeRate.MAX_MICROS + 1))

        assertEquals(DomainError.ExchangeRateTooLarge, errorOf { transactions.add(tooLarge) })

        val atLimit = transactions.add(transfer(usd, usd2, 10_000, fee = 100, rateText = "9999.999999"))
        assertEquals(ExchangeRate.MAX_MICROS, atLimit.rate!!.micros)
    }

    @Test
    fun theRateOfAFeeTransferCanHaveSixDecimalsAndTheSmallestRateIsAccepted() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val usd2 = foreign("美元二", Currency.USD, 0)

        val saved = transactions.add(transfer(usd, usd2, 10_000, fee = 100, rateText = "0.000001"))

        assertEquals(1L, saved.rate!!.micros)
        assertEquals(0L, balances.feeTwdValueOf(saved))
    }

    @Test
    fun aFeeTransferBetweenTwoJpyAccountsNeedsARateToo() {
        val jpy = foreign("日圓", Currency.JPY, 100_000, "0.2150")
        val jpy2 = foreign("日圓二", Currency.JPY, 0, "0.2150")

        assertEquals(DomainError.RecordRateRequired, errorOf { transactions.add(transfer(jpy, jpy2, 1_000, fee = 10)) })
        assertEquals(rate("0.2050"), transactions.add(transfer(jpy, jpy2, 1_000, fee = 10, rateText = "0.2050")).rate)
    }

    @Test
    fun aFeeTransferBetweenTwoTwdAccountsTakesNoRate() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 0)

        assertEquals(DomainError.RecordRateNotAllowed, errorOf { transactions.add(transfer(from, to, 1_000, fee = 15, rateText = "1.00")) })
        assertNull(transactions.add(transfer(from, to, 1_000, fee = 15)).rate)
    }

    @Test
    fun aFeeTransferBetweenTwoUsdAccountsTakesNoAmountIn() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val usd2 = foreign("美元二", Currency.USD, 0)

        assertEquals(DomainError.AmountInNotAllowed, errorOf { transactions.add(transfer(usd, usd2, 10_000, fee = 100, rateText = "31.80", amountIn = 10_000)) })
    }

    @Test
    fun aFeeTransferBetweenTwoDifferentForeignCurrenciesIsStillNotSupported() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val eur = foreign("歐元", Currency.EUR, 0)

        assertEquals(DomainError.UnsupportedTransfer, errorOf { transactions.add(transfer(usd, eur, 10_000, fee = 100, rateText = "31.80", amountIn = 10_000)) })
    }

    @Test
    fun aFeeTransferFromAForeignAccountToATwdAccountStillNeedsItsRateAndAmountIn() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val bank = twd("活存", 0)

        assertEquals(DomainError.RecordRateRequired, errorOf { transactions.add(transfer(usd, bank, 10_000, fee = 100)) })
        assertEquals(DomainError.AmountInRequired, errorOf { transactions.add(transfer(usd, bank, 10_000, fee = 100, rateText = "32.15")) })
    }

    // ---- The minimum-balance check (存款下限確認) ----

    @Test
    fun aTransferOfNt1990WithTheFee15FromAnAccountOf3000WithTheMinimum1000ReportsABreachWithTheBalanceAfter995() {
        val from = twd("活存", 3_000, minimum = 1_000)
        val to = twd("現金", 0)

        val breaches = balances.minimumBalanceBreaches(null, recordOf(transfer(from, to, 1_990, fee = 15)))

        assertEquals(listOf(from.id), breaches.map { it.account.id })
        assertEquals(995L, breaches.single().balanceAfter)
    }

    @Test
    fun theSameTransferWithoutTheFeeLeavesTheBalanceAt1010AndReportsNoBreach() {
        val from = twd("活存", 3_000, minimum = 1_000)
        val to = twd("現金", 0)

        assertEquals(emptyList(), balances.minimumBalanceBreaches(null, recordOf(transfer(from, to, 1_990))))
    }

    @Test
    fun aTransferWhoseAmountOutPlusTheFeeLeavesExactlyTheMinimumReportsNoBreach() {
        val from = twd("活存", 3_000, minimum = 1_000)
        val to = twd("現金", 0)

        assertEquals(emptyList(), balances.minimumBalanceBreaches(null, recordOf(transfer(from, to, 1_985, fee = 15))))
        assertEquals(999L, balances.minimumBalanceBreaches(null, recordOf(transfer(from, to, 1_985, fee = 16))).single().balanceAfter)
    }

    @Test
    fun theTargetAccountOfAFeeTransferIsNeverReportedBecauseItsBalanceRises() {
        val from = twd("活存", 3_000, minimum = 1_000)
        val to = twd("現金", 0, minimum = 5_000)

        val breaches = balances.minimumBalanceBreaches(null, recordOf(transfer(from, to, 1_990, fee = 15)))

        assertEquals(listOf(from.id), breaches.map { it.account.id })
    }

    @Test
    fun theBreachOfAForeignSourceUsesTheAmountPlusTheFeeInThatCurrencyAndNotTwd() {
        val usd = foreign("美元", Currency.USD, 5_000, minimum = 1_000)
        val usd2 = foreign("美元二", Currency.USD, 0)

        assertEquals(emptyList(), balances.minimumBalanceBreaches(null, recordOf(transfer(usd, usd2, 4_000, rateText = null))))
        val breaches = balances.minimumBalanceBreaches(null, recordOf(transfer(usd, usd2, 4_000, fee = 1, rateText = "31.80")))

        assertEquals(999L, breaches.single().balanceAfter)
    }

    @Test
    fun anEditThatRaisesTheFeeAndTakesTheBalanceBelowTheMinimumReportsABreachForTheChangeOnly() {
        val from = twd("活存", 10_000, minimum = 1_000)
        val to = twd("現金", 0)
        val saved = transactions.add(transfer(from, to, 8_990, fee = 5))

        val raised = recordOf(transfer(from, to, 8_990, fee = 20), saved.id)
        val same = recordOf(transfer(from, to, 8_990, fee = 5), saved.id)

        assertEquals(990L, balances.minimumBalanceBreaches(saved, raised).single().balanceAfter)
        assertEquals(emptyList(), balances.minimumBalanceBreaches(saved, same))
    }

    @Test
    fun anEditThatLowersTheFeeOfAnAccountThatIsAlreadyBelowTheMinimumReportsNoBreach() {
        val from = twd("活存", 10_000, minimum = 1_000)
        val to = twd("現金", 0)
        val saved = transactions.add(transfer(from, to, 9_500, fee = 100))

        assertEquals(emptyList(), balances.minimumBalanceBreaches(saved, recordOf(transfer(from, to, 9_500, fee = 50), saved.id)))
    }

    @Test
    fun theRecordThatTheServiceSavesGivesTheSameBreachAsThePreviewOfTheDraft() {
        val from = twd("活存", 3_000, minimum = 1_000)
        val to = twd("現金", 0)
        val draft = transfer(from, to, 1_990, fee = 15)
        val preview = balances.minimumBalanceBreaches(null, recordOf(draft))

        transactions.add(draft)

        assertEquals(995L, balanceOf(from))
        assertEquals(995L, preview.single().balanceAfter)
    }

    // ---- The amount of the transfer counts in no report ----

    @Test
    fun theAmountOfATransferWithAFeeCountsInNoMonthlyTotal() {
        categories.ensureFixedCategories()
        val from = twd("活存", 10_000)
        val to = twd("現金", 0)
        transactions.add(transfer(from, to, 1_000, fee = 15))

        val expense = monthly.categoryTotals(YearMonth(2026, 11), CategoryType.EXPENSE).total
        val income = monthly.categoryTotals(YearMonth(2026, 11), CategoryType.INCOME).total

        // Stage 4 (D-96): only the fee of 15 counts, as an expense of 手續費; the amount of 1,000 counts nowhere.
        assertEquals(15L, expense)
        assertEquals(0L, income)
    }

    // ---- The order of the checks ----

    @Test
    fun theAmountIsCheckedBeforeTheFee() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 0)

        assertEquals(DomainError.AmountOutOfRange, errorOf { transactions.add(transfer(from, to, 0, fee = -1)) })
    }

    @Test
    fun theTargetAccountIsCheckedBeforeTheFee() {
        val from = twd("活存", 10_000)

        assertEquals(DomainError.SameTransferAccounts, errorOf { transactions.add(transfer(from, from, 1_000, fee = -1)) })
    }

    @Test
    fun theFeeRangeIsCheckedBeforeTheRateOfTheFee() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val usd2 = foreign("美元二", Currency.USD, 0)

        assertEquals(DomainError.FeeOutOfRange, errorOf { transactions.add(transfer(usd, usd2, 10_000, fee = 100_000_000_000)) })
    }

    @Test
    fun theFeeRangeIsCheckedBeforeTheSupportOfTheCurrencyPair() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val eur = foreign("歐元", Currency.EUR, 0)

        assertEquals(DomainError.FeeOutOfRange, errorOf { transactions.add(transfer(usd, eur, 10_000, fee = -1, rateText = "31.80", amountIn = 10_000)) })
    }

    @Test
    fun theRateOfTheFeeIsCheckedBeforeTheAmountIn() {
        val usd = foreign("美元", Currency.USD, 50_000)
        val usd2 = foreign("美元二", Currency.USD, 0)

        assertEquals(DomainError.RecordRateRequired, errorOf { transactions.add(transfer(usd, usd2, 10_000, fee = 100, amountIn = 10_000)) })
    }

    @Test
    fun aFeeOnAnExpenseIsRefusedBeforeTheCategoryIsRequired() {
        val bank = twd("活存", 10_000)

        assertEquals(
            DomainError.FeeNotAllowed,
            errorOf { transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 100, bank.id, fee = 5)) },
        )
    }

    @Test
    fun theCheckOfADraftReportsTheFeeErrorsAsTheSaveDoes() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 0)
        val usd = foreign("美元", Currency.USD, 50_000)
        val usd2 = foreign("美元二", Currency.USD, 0)

        assertEquals(DomainError.FeeOutOfRange, errorOf { transactions.check(transfer(from, to, 1, fee = -1)) })
        assertEquals(DomainError.RecordRateRequired, errorOf { transactions.check(transfer(usd, usd2, 1, fee = 100)) })
        transactions.check(transfer(from, to, 1, fee = 15))
        transactions.check(transfer(usd, usd2, 1, fee = 100, rateText = "31.80"))
    }

    // ---- The generated records of a recurring rule copy the fee that the draft carries ----

    @Test
    fun aPreparedRecurringTransferCopiesTheFeeOfItsDraftAndAPreparedExpenseHasNone() {
        val from = twd("活存", 10_000)
        val to = twd("現金", 0)

        val prepared = transactions.prepareRecurring(
            listOf(
                transfer(from, to, 1_000, fee = 15),
                TransactionDraft(TransactionType.EXPENSE, day, 100, from.id, categoryId = food.id, fee = 9),
            ),
        )

        assertEquals(listOf(15L, 0L), prepared.map { it.fee })
    }
}
