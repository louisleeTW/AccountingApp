package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fee of a transfer rule (週期紀錄.md 使用流程 step 1, 產生規則, 金額與匯率; 週期紀錄-新增編輯.md 欄位說明 手續費, 匯率; decisions D-97, D-98):
 * what the rule stores, what the generated transfer copies at that moment, the rate of two accounts of one foreign currency with a
 * fee, the range of the fee, and the order of the checks.
 */
class RecurringTransferFeeTest {
    private val f = RecurringFixture()
    private val big: Account = f.accounts.create("大戶", AccountType.CURRENT, 50_000)
    private val usd: Account = f.accounts.create(
        "美元", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
    )
    private val usdSavings: Account = f.accounts.create(
        "美元儲蓄", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("30"),
    )
    private val jpy: Account = f.accounts.create(
        "日圓", AccountType.CURRENT, 500_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.2"),
    )
    private val jpySavings: Account = f.accounts.create(
        "日圓儲蓄", AccountType.CURRENT, 0, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.2"),
    )
    private val start = CalendarDate(2027, 3, 1)

    private fun rate(text: String) = ExchangeRate.parse(text)

    private fun transfer(
        from: Account = big,
        to: Account = f.cash,
        amount: Long = 10_000,
        fee: Long = 0,
        rate: ExchangeRate? = null,
        amountIn: Long? = null,
        period: RecurringPeriod = RecurringPeriod.MONTHLY,
        startDate: CalendarDate = start,
    ) = RecurringRuleDraft(
        TransactionType.TRANSFER, amount, from.id, to.id, null, period, startDate, "", rate = rate, amountIn = amountIn, fee = fee,
    )

    private fun generate(draft: RecurringRuleDraft, today: CalendarDate = start): RecurringRule {
        f.today = today
        return f.recurring.create(draft, today).rule
    }

    // ---- Acceptance: NT$ 10,000 with a fee of 30 lowers the source by 10,030 ----

    @Test
    fun aMonthlyTransferRuleOfNt10000WithAFeeOf30GeneratesATransferThatLowersTheSourceBy10030AndRaisesTheTargetBy10000() {
        generate(transfer(amount = 10_000, fee = 30, period = RecurringPeriod.MONTHLY))

        val record = f.records().single()
        assertEquals(TransactionType.TRANSFER, record.type)
        assertEquals(10_000L, record.amount)
        assertEquals(30L, record.fee)
        assertEquals(50_000L - 10_030L, f.balanceOf(big.id))
        assertEquals(2_000L + 10_000L, f.balanceOf(f.cash.id))
    }

    @Test
    fun theSecondMonthlyTransferLowersTheSourceByTheAmountAndTheFeeAgain() {
        generate(transfer(amount = 10_000, fee = 30))

        f.today = CalendarDate(2027, 4, 1)
        f.recurring.catchUp(f.today)

        assertEquals(listOf(30L, 30L), f.records().map { it.fee })
        assertEquals(50_000L - 2 * 10_030L, f.balanceOf(big.id))
    }

    // ---- What the rule stores ----

    @Test
    fun theRuleStoresTheFeeInTheSmallestUnitOfTheSourceCurrency() {
        val saved = generate(transfer(amount = 10_000, fee = 30))

        assertEquals(30L, saved.fee)
        assertEquals(30L, f.recurring.get(saved.id)!!.fee)
        assertEquals(10_000L, saved.amount)
    }

    @Test
    fun aRuleWithoutAFeeStoresNoFeeAndTheGeneratedTransferHasNoFee() {
        val saved = generate(transfer(amount = 1_000))

        assertEquals(0L, saved.fee)
        assertEquals(0L, f.records().single().fee)
        assertEquals(50_000L - 1_000L, f.balanceOf(big.id))
    }

    @Test
    fun aRuleOfAnotherTypeKeepsNoFeeEvenWhenTheDraftHoldsAFeeOf30() {
        val expense = RecurringRuleDraft(TransactionType.EXPENSE, 100, big.id, null, f.food.id, RecurringPeriod.MONTHLY, start, fee = 30)
        val income = RecurringRuleDraft(TransactionType.INCOME, 100, big.id, null, f.salary.id, RecurringPeriod.MONTHLY, start, fee = 30)

        val savedExpense = generate(expense)
        val savedIncome = f.recurring.create(income, start).rule

        assertEquals(0L, savedExpense.fee)
        assertEquals(0L, savedIncome.fee)
        assertEquals(listOf(0L, 0L), f.records().map { it.fee })
        assertEquals(50_000L - 100L + 100L, f.balanceOf(big.id))
    }

    @Test
    fun theFeeOfAForeignSourceIsInTheCurrencyOfTheSourceAccountWithItsDecimals() {
        generate(transfer(from = usd, to = f.bank, amount = 10_000, fee = 150, rate = rate("32"), amountIn = 3_200))

        val record = f.records().single()
        assertEquals(150L, record.fee)
        assertEquals(100_000L - 10_000L - 150L, f.balanceOf(usd.id))
    }

    @Test
    fun aRuleOfAYenSourceTakesAWholeYenFee() {
        generate(transfer(from = jpy, to = jpySavings, amount = 10_000, fee = 220, rate = rate("0.215")))

        assertEquals(220L, f.records().single().fee)
        assertEquals(500_000L - 10_000L - 220L, f.balanceOf(jpy.id))
        assertEquals(10_000L, f.balanceOf(jpySavings.id))
    }

    // ---- 產生規則: the generated transfer copies the fee at that moment ----

    @Test
    fun theGeneratedTransferCopiesTheFeeOfTheRuleAtThatMomentAndAnEarlierTransferKeepsItsFee() {
        val daily = RecurringPeriod.DAILY
        val rule = generate(transfer(amount = 10_000, fee = 30, period = daily, startDate = f.today), today = f.today)
        assertEquals(30L, f.records().single().fee)

        f.recurring.update(rule.id, transfer(amount = 10_000, fee = 50, period = daily, startDate = rule.startDate), f.today)
        f.today = CalendarDate(2027, 2, 21)
        f.recurring.catchUp(f.today)

        assertEquals(listOf(date(2027, 2, 20), date(2027, 2, 21)), f.recordDates())
        assertEquals(listOf(30L, 50L), f.records().map { it.fee })
    }

    @Test
    fun anEditThatRemovesTheFeeMakesTheLaterTransfersFeeFree() {
        val rule = generate(transfer(amount = 10_000, fee = 30))

        f.recurring.update(rule.id, transfer(amount = 10_000, fee = 0), f.today)
        f.today = CalendarDate(2027, 4, 1)
        f.recurring.catchUp(f.today)

        assertEquals(listOf(30L, 0L), f.records().map { it.fee })
        assertEquals(0L, f.recurring.get(rule.id)!!.fee)
    }

    @Test
    fun aCatchUpOfSeveralDueDatesCopiesTheFeeIntoEachTransferInTheOrderOfTheDates() {
        val rule = f.recurring.create(transfer(amount = 1_000, fee = 30, period = RecurringPeriod.DAILY, startDate = CalendarDate(2027, 3, 1)), f.today).rule
        assertEquals(30L, rule.fee)

        f.today = CalendarDate(2027, 3, 3)
        f.recurring.catchUp(f.today)

        assertEquals(listOf(date(2027, 3, 1), date(2027, 3, 2), date(2027, 3, 3)), f.recordDates())
        assertEquals(listOf(30L, 30L, 30L), f.records().map { it.fee })
        assertEquals(50_000L - 3 * 1_030L, f.balanceOf(big.id))
    }

    @Test
    fun theTransferThatASaveGeneratesAtOnceCopiesTheFee() {
        f.today = start

        val result = f.recurring.create(transfer(amount = 10_000, fee = 30, startDate = start), f.today)

        assertEquals(1, result.generated)
        assertEquals(30L, f.records().single().fee)
    }

    @Test
    fun theGeneratedTransferWithAFeeIsAnOrdinaryRecordWithTheRecurringMark() {
        generate(transfer(amount = 10_000, fee = 30))

        val record = f.records().single()
        assertTrue(record.recurring)
        assertNull(record.categoryId)
        assertNull(record.storeId)
        assertEquals(emptyList(), record.lineItems)
        assertEquals(f.cash.id, record.toAccountId)
    }

    @Test
    fun aPausedRuleGeneratesNothingAndTheResumedRuleCopiesItsFeeThen() {
        val rule = generate(transfer(amount = 1_000, fee = 30, period = RecurringPeriod.DAILY, startDate = date(2027, 3, 2)), today = date(2027, 3, 1))
        f.recurring.pause(rule.id)

        f.today = date(2027, 3, 4)
        f.recurring.catchUp(f.today)
        assertEquals(emptyList(), f.records())
        f.recurring.resume(rule.id, f.today)
        f.recurring.catchUp(f.today)

        assertEquals(listOf(date(2027, 3, 4)), f.recordDates())
        assertEquals(listOf(30L), f.records().map { it.fee })
    }

    @Test
    fun aRuleWhoseAccountIsArchivedGeneratesNoTransferAndSoNoFee() {
        val rule = generate(transfer(amount = 1_000, fee = 30, period = RecurringPeriod.DAILY, startDate = date(2027, 3, 2)), today = date(2027, 3, 1))
        f.accounts.archive(f.cash.id)

        f.today = date(2027, 3, 3)
        f.recurring.catchUp(f.today)

        assertEquals(emptyList(), f.records())
        assertEquals(30L, f.recurring.get(rule.id)!!.fee)
    }

    // ---- 金額與匯率: two accounts of one foreign currency ----

    @Test
    fun aRuleBetweenTwoUsdAccountsWithAFeeOf1Point00AndNoRateCannotBeSaved() {
        val error = errorOf { f.recurring.create(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100), start) }

        assertEquals(DomainError.RecordRateRequired, error)
        assertEquals(emptyList(), f.recurring.list())
    }

    @Test
    fun aRuleBetweenTwoUsdAccountsWithAFeeOf1Point00AndTheRate31Point8SavesTheFeeAndTheRate() {
        val saved = generate(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100, rate = rate("31.8")))

        assertEquals(100L, saved.fee)
        assertEquals(rate("31.8"), saved.rate)
        assertNull(saved.amountIn)
        assertEquals(rate("31.8"), f.recurring.get(saved.id)!!.rate)
    }

    @Test
    fun theGeneratedTransferBetweenTwoUsdAccountsCopiesTheFeeAndTheRateOfTheRuleAndFetchesNoRate() {
        generate(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100, rate = rate("31.8")))

        val record = f.records().single()
        assertEquals(100L, record.fee)
        assertEquals(rate("31.8"), record.rate)
        assertNull(record.amountIn)
        assertEquals(100_000L - 10_000L - 100L, f.balanceOf(usd.id))
        assertEquals(10_000L, f.balanceOf(usdSavings.id))
    }

    @Test
    fun aRuleOfUsd100WithAFeeOfUsd1AndTheRate32Point15MakesOneTransferOnItsStartDayThatCopiesFeeAndRateAndTheFeeIsNt32() {
        val usdA = f.accounts.create(
            "美元甲", AccountType.CURRENT, 50_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
        )
        val usdB = f.accounts.create(
            "美元乙", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("30"),
        )
        val day = date(2026, 11, 15)

        generate(transfer(from = usdA, to = usdB, amount = 10_000, fee = 100, rate = rate("32.15"), startDate = day), today = day)

        val record = f.records().single()
        assertEquals(day, record.date)
        assertEquals(TransactionType.TRANSFER, record.type)
        assertEquals(10_000L, record.amount)
        assertEquals(100L, record.fee)
        assertEquals(rate("32.15"), record.rate)
        assertNull(record.amountIn)
        assertEquals(50_000L - 10_000L - 100L, f.balanceOf(usdA.id))
        assertEquals(10_000L, f.balanceOf(usdB.id))
        assertEquals(32L, f.balances.feeTwdValueOf(record))
    }

    @Test
    fun aRateEditOfTheRuleChangesTheRateOfLaterTransfersOnly() {
        val rule = generate(
            transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100, rate = rate("31.8"), startDate = f.today),
            today = f.today,
        )

        f.recurring.update(rule.id, transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100, rate = rate("32.1"), startDate = rule.startDate), f.today)
        f.today = date(2027, 3, 20)
        f.recurring.catchUp(f.today)

        assertEquals(listOf(rate("31.8"), rate("32.1")), f.records().map { it.rate })
    }

    @Test
    fun aRuleBetweenTwoUsdAccountsWithNoFeeStoresNoRateAndARateIsRefused() {
        val saved = generate(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 0))
        assertNull(saved.rate)
        assertNull(f.records().single().rate)

        val error = errorOf { f.recurring.create(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 0, rate = rate("31.8")), start) }
        assertEquals(DomainError.RecordRateNotAllowed, error)
    }

    @Test
    fun aRuleBetweenTwoYenAccountsWithAFeeNeedsTheRateToo() {
        val error = errorOf { f.recurring.create(transfer(from = jpy, to = jpySavings, amount = 10_000, fee = 220), start) }

        assertEquals(DomainError.RecordRateRequired, error)
    }

    @Test
    fun aRuleBetweenTwoTwdAccountsTakesNoRateEvenWithAFeeOf30() {
        val error = errorOf { f.recurring.create(transfer(amount = 10_000, fee = 30, rate = rate("1")), start) }

        assertEquals(DomainError.RecordRateNotAllowed, error)
    }

    @Test
    fun theRateOfAFeeRuleOfOneForeignCurrencyIsAtMost9999Point999999() {
        val saved = generate(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100, rate = rate("9999.999999")))
        assertEquals(rate("9999.999999"), saved.rate)

        val over = ExchangeRate.ofMicros(ExchangeRate.MAX_MICROS + 1)
        val error = errorOf { f.recurring.create(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100, rate = over), start) }
        assertEquals(DomainError.ExchangeRateTooLarge, error)
    }

    @Test
    fun aTransferFromTwdToAForeignAccountKeepsItsRateAndAmountInAndTheFeeIsInTwd() {
        generate(transfer(from = big, to = usd, amount = 3_200, fee = 30, rate = rate("32"), amountIn = 10_000))

        val record = f.records().single()
        assertEquals(30L, record.fee)
        assertEquals(rate("32"), record.rate)
        assertEquals(10_000L, record.amountIn)
        assertEquals(50_000L - 3_200L - 30L, f.balanceOf(big.id))
        assertEquals(100_000L + 10_000L, f.balanceOf(usd.id))
    }

    @Test
    fun aTransferFromAForeignAccountToTwdKeepsItsRateAndAmountInAndTheFeeIsInTheForeignCurrency() {
        generate(transfer(from = usd, to = big, amount = 10_000, fee = 150, rate = rate("32"), amountIn = 3_200))

        val record = f.records().single()
        assertEquals(150L, record.fee)
        assertEquals(10_000L, record.amount)
        assertEquals(rate("32"), record.rate)
        assertEquals(3_200L, record.amountIn)
        assertEquals(100_000L - 10_000L - 150L, f.balanceOf(usd.id))
    }

    @Test
    fun aTransferBetweenTwoDifferentForeignCurrenciesCannotBeSavedWithOrWithoutAFee() {
        assertEquals(
            DomainError.UnsupportedTransfer,
            errorOf { f.recurring.create(transfer(from = usd, to = jpy, amount = 10_000, fee = 100, rate = rate("31")), start) },
        )
        assertEquals(
            DomainError.UnsupportedTransfer,
            errorOf { f.recurring.create(transfer(from = usd, to = jpy, amount = 10_000), start) },
        )
    }

    // ---- 欄位說明 手續費: the range ----

    @Test
    fun aFeeOfExactly999999999WholeUnitsSavesAndOneMoreIsRefusedForTwd() {
        val saved = generate(transfer(amount = 1_000, fee = 999_999_999))
        assertEquals(999_999_999L, saved.fee)

        assertEquals(DomainError.FeeOutOfRange, errorOf { f.recurring.create(transfer(amount = 1_000, fee = 1_000_000_000), start) })
    }

    @Test
    fun theUpperLimitOfTheFeeIs999999999WholeUnitsAlsoForUsdWithItsDecimals() {
        val atLimit = generate(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 99_999_999_900, rate = rate("31.8")))
        assertEquals(99_999_999_900L, atLimit.fee)

        val over = errorOf { f.recurring.create(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 99_999_999_901, rate = rate("31.8")), start) }
        assertEquals(DomainError.FeeOutOfRange, over)
    }

    @Test
    fun aNegativeFeeIsRefused() {
        assertEquals(DomainError.FeeOutOfRange, errorOf { f.recurring.create(transfer(amount = 1_000, fee = -1), start) })
        assertEquals(emptyList(), f.recurring.list())
    }

    @Test
    fun anEditThatTakesTheFeeOutOfRangeIsRefusedAndTheRuleKeepsItsFee() {
        val rule = generate(transfer(amount = 1_000, fee = 30))

        val error = errorOf { f.recurring.update(rule.id, transfer(amount = 1_000, fee = 1_000_000_000), f.today) }

        assertEquals(DomainError.FeeOutOfRange, error)
        assertEquals(30L, f.recurring.get(rule.id)!!.fee)
    }

    // ---- Edit of the fee and of the rate ----

    @Test
    fun anEditCanAddAFeeToARuleThatHadNone() {
        val rule = generate(transfer(amount = 1_000))

        val saved = f.recurring.update(rule.id, transfer(amount = 1_000, fee = 30), f.today).rule

        assertEquals(30L, saved.fee)
        assertEquals(30L, f.recurring.get(rule.id)!!.fee)
    }

    @Test
    fun anEditOfAnUsdPairThatTakesTheFeeToZeroNeedsNoRateAndStoresNone() {
        val rule = generate(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100, rate = rate("31.8")))

        val saved = f.recurring.update(rule.id, transfer(from = usd, to = usdSavings, amount = 10_000, fee = 0), f.today).rule

        assertEquals(0L, saved.fee)
        assertNull(saved.rate)
        assertNull(f.recurring.get(rule.id)!!.rate)
    }

    @Test
    fun anEditOfAnUsdPairWithAnEmptyRateAndAFeeAboveZeroIsRefusedAndTheRuleKeepsItsRate() {
        val rule = generate(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100, rate = rate("31.8")))

        val error = errorOf { f.recurring.update(rule.id, transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100), f.today) }

        assertEquals(DomainError.RecordRateRequired, error)
        assertEquals(rate("31.8"), f.recurring.get(rule.id)!!.rate)
        assertEquals(100L, f.recurring.get(rule.id)!!.fee)
    }

    @Test
    fun anEditThatAddsAFeeToAnUsdPairWithoutARateIsRefusedAndTheRuleKeepsNoFee() {
        val rule = generate(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 0))

        val error = errorOf { f.recurring.update(rule.id, transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100), f.today) }

        assertEquals(DomainError.RecordRateRequired, error)
        assertEquals(0L, f.recurring.get(rule.id)!!.fee)
    }

    // ---- The order of the checks ----

    @Test
    fun theAmountIsCheckedBeforeTheFee() {
        val error = errorOf { f.recurring.create(transfer(amount = 0, fee = -1), start) }

        assertEquals(DomainError.AmountOutOfRange, error)
    }

    @Test
    fun theFeeRangeIsCheckedBeforeTheRateThatTheFeeNeeds() {
        val error = errorOf { f.recurring.create(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 99_999_999_901), start) }

        assertEquals(DomainError.FeeOutOfRange, error)
    }

    @Test
    fun theFeeIsCheckedBeforeTheIntervalAndBeforeTheStartDate() {
        val interval = transfer(amount = 1_000, fee = -1, period = RecurringPeriod.EVERY_N_DAYS).copy(intervalDays = 1)
        assertEquals(DomainError.FeeOutOfRange, errorOf { f.recurring.create(interval, start) })

        val early = transfer(amount = 1_000, fee = -1, startDate = date(2027, 2, 19))
        assertEquals(DomainError.FeeOutOfRange, errorOf { f.recurring.create(early, f.today) })
    }

    @Test
    fun theRateOfTheFeeIsCheckedBeforeTheStartDate() {
        val early = transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100, startDate = date(2027, 2, 19))

        assertEquals(DomainError.RecordRateRequired, errorOf { f.recurring.create(early, f.today) })
    }
}
