package com.accountingapp.domain

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.recurring.RecurringFixture
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * The upper limit of an exchange rate (9,999.999999) in the services that take a rate for a new or changed account, record,
 * or recurring rule. A rate above the limit can only reach a service as a value that was built without the text rule
 * (`ExchangeRate.ofMicros`), so each test builds one on purpose.
 */
class ExchangeRateLimitTest {
    private val f = RecurringFixture()
    private val day = CalendarDate(2027, 2, 20)

    private val limit = ExchangeRate.parse("9999.999999")
    private val aboveLimit = ExchangeRate.ofMicros(ExchangeRate.MAX_MICROS + 1)
    private val tooLarge = DomainError.ExchangeRateTooLarge

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    private fun foreign(name: String, currency: Currency, balance: Long = 0, rate: ExchangeRate = ExchangeRate.parse("31")): Account =
        f.accounts.create(name, AccountType.CURRENT, balance, currency = currency, initialRate = rate)

    private fun expense(account: Account, amount: Long, rate: ExchangeRate?) =
        TransactionDraft(TransactionType.EXPENSE, day, amount, account.id, categoryId = f.food.id, rate = rate)

    private fun income(account: Account, amount: Long, rate: ExchangeRate?) =
        TransactionDraft(TransactionType.INCOME, day, amount, account.id, categoryId = f.salary.id, rate = rate)

    // ---- accounts ----

    @Test
    fun anAccountIsCreatedWithTheInitialRateOfTheLimitAndNotWithOneAboveIt() {
        val saved = foreign("美元", Currency.USD, rate = limit)

        assertEquals(9_999_999_999L, saved.initialRate!!.micros)
        assertEquals(tooLarge, errorOf { foreign("日圓", Currency.JPY, rate = aboveLimit) })
        assertEquals(listOf(saved), f.accounts.list(includeArchived = true).filter { it.currency != Currency.TWD })
    }

    @Test
    fun anAccountIsChangedToTheInitialRateOfTheLimitAndNotToOneAboveIt() {
        val usd = foreign("美元", Currency.USD, 10_000)

        assertEquals(tooLarge, errorOf { f.accounts.update(usd.id, "美元", 10_000, initialRate = aboveLimit) })
        assertEquals(ExchangeRate.parse("31"), f.accounts.get(usd.id)!!.initialRate)
        val changed = f.accounts.update(usd.id, "美元", 10_000, initialRate = limit)

        assertEquals(limit, changed.initialRate)
    }

    // ---- records ----

    @Test
    fun anExpenseOrIncomeAtTheLimitIsSavedAndOneAboveItIsRefusedWithNothingSaved() {
        val usd = foreign("美元", Currency.USD)

        assertEquals(tooLarge, errorOf { f.transactions.add(expense(usd, 100, aboveLimit)) })
        assertEquals(tooLarge, errorOf { f.transactions.add(income(usd, 100, aboveLimit)) })
        assertEquals(emptyList(), f.transactionRepo.getAll())
        val saved = f.transactions.add(expense(usd, 100, limit))

        assertEquals(limit, saved.rate)
        assertEquals(10_000L, f.balances.twdValueOf(saved))
    }

    @Test
    fun editingARecordToARateAboveTheLimitIsRefusedAndKeepsTheStoredRecord() {
        val usd = foreign("美元", Currency.USD)
        val saved = f.transactions.add(expense(usd, 100, ExchangeRate.parse("32")))

        assertEquals(tooLarge, errorOf { f.transactions.edit(saved.id, expense(usd, 100, aboveLimit)) })
        assertEquals(ExchangeRate.parse("32"), f.transactionRepo.get(saved.id)!!.rate)
        assertEquals(limit, f.transactions.edit(saved.id, expense(usd, 100, limit)).rate)
    }

    @Test
    fun aTransferBetweenTwdAndForeignAtTheLimitIsSavedAndOneAboveItIsRefusedInBothDirections() {
        val usd = foreign("美元", Currency.USD)

        val intoUsd = TransactionDraft(
            TransactionType.TRANSFER, day, 100_000, f.bank.id, toAccountId = usd.id, rate = aboveLimit,
            amountIn = TwdConversion.fromTwd(100_000, Currency.USD, aboveLimit),
        )
        val outOfUsd = TransactionDraft(
            TransactionType.TRANSFER, day, 1_000, usd.id, toAccountId = f.bank.id, rate = aboveLimit,
            amountIn = TwdConversion.toTwd(1_000, Currency.USD, aboveLimit),
        )
        assertEquals(tooLarge, errorOf { f.transactions.add(intoUsd) })
        assertEquals(tooLarge, errorOf { f.transactions.add(outOfUsd) })
        assertEquals(emptyList(), f.transactionRepo.getAll())
        val atLimit = TransactionDraft(
            TransactionType.TRANSFER, day, 1_000, usd.id, toAccountId = f.bank.id, rate = limit,
            amountIn = TwdConversion.toTwd(1_000, Currency.USD, limit),
        )

        assertEquals(limit, f.transactions.add(atLimit).rate)
    }

    @Test
    fun theCheckOfADraftRefusesARateAboveTheLimitToo() {
        val usd = foreign("美元", Currency.USD)

        assertEquals(tooLarge, errorOf { f.transactions.check(expense(usd, 100, aboveLimit)) })
        f.transactions.check(expense(usd, 100, limit))
    }

    // ---- recurring rules ----

    private fun usdRule(account: Account, rate: ExchangeRate) = RecurringRuleDraft(
        TransactionType.EXPENSE, 100, account.id, null, f.food.id, RecurringPeriod.DAILY, CalendarDate(2027, 3, 1), "", rate = rate,
    )

    @Test
    fun aRuleAtTheLimitIsSavedAndOneAboveItIsRefusedOnCreateAndOnEdit() {
        val usd = foreign("美元", Currency.USD)

        assertEquals(tooLarge, errorOf { f.recurring.create(usdRule(usd, aboveLimit), f.today) })
        assertEquals(emptyList(), f.recurring.list())
        val rule = f.recurring.create(usdRule(usd, limit), f.today).rule
        assertEquals(limit, rule.rate)

        assertEquals(tooLarge, errorOf { f.recurring.update(rule.id, usdRule(usd, aboveLimit), f.today) })
        assertEquals(limit, f.recurring.get(rule.id)!!.rate)
    }

    // ---- stored values and the result that the user sees ----

    @Test
    fun aStoredRateAboveTheLimitIsReadAsItIs() {
        assertEquals(9_000_000_000_000_000_000L, ExchangeRate.ofMicros(9_000_000_000_000_000_000L).micros)
        assertEquals(ExchangeRate.MAX_MICROS + 1, aboveLimit.micros)
    }

    @Test
    fun theLargestUsdBalanceAtTheLimitHasTheExactTwdValueInTheAccountTotalAssetsAndOverview() {
        // USD 999,999,999.99 x 9,999.999999 = 9,999,999,998,900.00000001
        val byInitialRate = foreign("美元", Currency.USD, 99_999_999_999, limit)
        val byRecord = foreign("美元記錄", Currency.USD, 0)
        val saved = f.transactions.add(income(byRecord, 99_999_999_999, limit))

        assertEquals(9_999_999_998_900L, f.balances.twdValueOf(saved))
        assertEquals(9_999_999_998_900L, f.balances.accountBalanceOf(byInitialRate.id).twdValue)
        assertEquals(9_999_999_998_900L, f.balances.accountBalanceOf(byRecord.id).twdValue)
        val overview = f.balances.overview()
        val bankAndCash = 10_000L + 2_000L
        assertEquals(bankAndCash + 2 * 9_999_999_998_900L, overview.totalAssets)
        assertEquals(overview.totalAssets, f.balances.totalAssets())
    }

    @Test
    fun theLargestJpyBalanceAtTheLimitHasTheExactTwdValueInTheAccountTotalAssetsAndOverview() {
        // JPY 999,999,999 x 9,999.999999 = 9,999,999,989,000.000001
        val byInitialRate = foreign("日圓", Currency.JPY, 999_999_999, limit)
        val byRecord = foreign("日圓記錄", Currency.JPY, 0)
        val saved = f.transactions.add(income(byRecord, 999_999_999, limit))

        assertEquals(9_999_999_989_000L, f.balances.twdValueOf(saved))
        assertEquals(9_999_999_989_000L, f.balances.accountBalanceOf(byInitialRate.id).twdValue)
        assertEquals(9_999_999_989_000L, f.balances.accountBalanceOf(byRecord.id).twdValue)
        assertEquals(12_000L + 2 * 9_999_999_989_000L, f.balances.overview().totalAssets)
        assertEquals(f.balances.overview().totalAssets, f.balances.totalAssets())
    }
}
