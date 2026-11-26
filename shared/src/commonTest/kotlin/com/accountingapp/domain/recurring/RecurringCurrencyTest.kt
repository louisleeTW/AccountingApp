package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The foreign currency values of a recurring rule: what it stores, and what the records that it generates copy. */
class RecurringCurrencyTest {
    private val f = RecurringFixture()
    private val usd: Account = f.accounts.create(
        "美元", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
    )
    private val jpy: Account = f.accounts.create(
        "日圓", AccountType.CURRENT, 500_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.2"),
    )
    private val usdSavings: Account = f.accounts.create(
        "美元儲蓄", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("30"),
    )
    private val start = CalendarDate(2027, 3, 1)

    private fun rate(text: String) = ExchangeRate.parse(text)

    private fun CalendarDate.plusDays(days: Int): CalendarDate = calendarDateOfEpochDay(toEpochDay() + days)

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    private fun usdExpense(
        amount: Long = 1_250,
        rate: ExchangeRate? = rate("31.5"),
        period: RecurringPeriod = RecurringPeriod.DAILY,
        note: String = "午餐",
    ) = RecurringRuleDraft(
        TransactionType.EXPENSE, amount, usd.id, null, f.food.id, period, start, note, rate = rate,
    )

    /** A transfer from the TWD account `活存` to the USD account: NT$ 3,200 out, rate 32, USD 100.00 in. */
    private fun twdToUsd(amount: Long = 3_200, rate: ExchangeRate? = rate("32"), amountIn: Long? = 10_000, note: String = "") =
        RecurringRuleDraft(
            TransactionType.TRANSFER, amount, f.bank.id, usd.id, null, RecurringPeriod.DAILY, start, note,
            rate = rate, amountIn = amountIn,
        )

    private fun usdToTwd(amount: Long = 10_000, rate: ExchangeRate? = rate("32"), amountIn: Long? = 3_200) =
        RecurringRuleDraft(
            TransactionType.TRANSFER, amount, usd.id, f.bank.id, null, RecurringPeriod.DAILY, start,
            rate = rate, amountIn = amountIn,
        )

    private fun catchUp(on: CalendarDate) {
        f.today = on
        f.recurring.catchUp(on)
    }

    // ---- the values that a rule stores (金額與匯率) ----

    @Test
    fun aTwdExpenseRuleStoresTheAmountAndNoRate() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, start.plusDays(5), 300), f.today).rule

        assertEquals(300L, rule.amount)
        assertNull(rule.rate)
        assertNull(rule.amountIn)
    }

    @Test
    fun aUsdExpenseRuleStoresTheAmountInCentsAndItsRate() {
        val rule = f.recurring.create(usdExpense(), f.today).rule

        assertEquals(1_250L, rule.amount)
        assertEquals(rate("31.5"), rule.rate)
        assertNull(rule.amountIn)
    }

    @Test
    fun aUsdIncomeRuleStoresTheAmountAndItsRate() {
        val draft = RecurringRuleDraft(
            TransactionType.INCOME, 5_000, usd.id, null, f.salary.id, RecurringPeriod.MONTHLY, start, rate = rate("31.2"),
        )

        val rule = f.recurring.create(draft, f.today).rule

        assertEquals(TransactionType.INCOME, rule.type)
        assertEquals(5_000L, rule.amount)
        assertEquals(rate("31.2"), rule.rate)
    }

    @Test
    fun aJpyRuleStoresWholeYenAndItsRate() {
        val draft = RecurringRuleDraft(
            TransactionType.EXPENSE, 12_000, jpy.id, null, f.food.id, RecurringPeriod.MONTHLY, start, rate = rate("0.215"),
        )

        val rule = f.recurring.create(draft, f.today).rule

        assertEquals(12_000L, rule.amount)
        assertEquals(rate("0.215"), rule.rate)
    }

    @Test
    fun aTransferBetweenTwdAndAForeignAccountStoresTheAmountOutTheRateAndTheAmountIn() {
        val toUsd = f.recurring.create(twdToUsd(), f.today).rule
        val fromUsd = f.recurring.create(usdToTwd(), f.today).rule

        assertEquals(Triple(3_200L, rate("32"), 10_000L), Triple(toUsd.amount, toUsd.rate, toUsd.amountIn))
        assertEquals(Triple(10_000L, rate("32"), 3_200L), Triple(fromUsd.amount, fromUsd.rate, fromUsd.amountIn))
    }

    @Test
    fun aTransferInOneCurrencyStoresTheAmountOnlyForTwdAndForOneForeignCurrency() {
        val twd = f.recurring.create(f.transfer(RecurringPeriod.MONTHLY, start), f.today).rule
        val sameForeign = f.recurring.create(
            RecurringRuleDraft(TransactionType.TRANSFER, 2_550, usd.id, usdSavings.id, null, RecurringPeriod.MONTHLY, start),
            f.today,
        ).rule

        assertEquals(listOf(null, null), listOf(twd.rate, twd.amountIn))
        assertEquals(listOf(2_550L, null, null), listOf(sameForeign.amount, sameForeign.rate, sameForeign.amountIn))
    }

    @Test
    fun aRuleBetweenTwoDifferentForeignCurrenciesCannotBeSaved() {
        val draft = RecurringRuleDraft(
            TransactionType.TRANSFER, 1_000, usd.id, jpy.id, null, RecurringPeriod.DAILY, start, rate = rate("31"), amountIn = 5_000,
        )

        assertEquals(DomainError.UnsupportedTransfer, errorOf { f.recurring.create(draft, f.today) })
        assertEquals(DomainError.UnsupportedTransfer, errorOf { f.recurring.create(draft.copy(rate = null, amountIn = null), f.today) })
        assertTrue(f.recurring.list().isEmpty())
    }

    @Test
    fun aRuleOnAForeignAccountNeedsItsRate() {
        assertEquals(DomainError.RecordRateRequired, errorOf { f.recurring.create(usdExpense(rate = null), f.today) })
        assertEquals(DomainError.RecordRateRequired, errorOf { f.recurring.create(twdToUsd(rate = null), f.today) })
        assertEquals(DomainError.RecordRateRequired, errorOf { f.recurring.create(usdToTwd(rate = null), f.today) })
        assertTrue(f.recurring.list().isEmpty())
    }

    @Test
    fun aCrossCurrencyTransferRuleNeedsItsAmountIn() {
        assertEquals(DomainError.AmountInRequired, errorOf { f.recurring.create(twdToUsd(amountIn = null), f.today) })
        assertEquals(DomainError.AmountInRequired, errorOf { f.recurring.create(usdToTwd(amountIn = null), f.today) })
    }

    @Test
    fun anAmountInThatDoesNotFollowTheAmountAndTheRateIsRefused() {
        assertEquals(DomainError.AmountInMismatch, errorOf { f.recurring.create(twdToUsd(amountIn = 9_000), f.today) })
        assertEquals(DomainError.AmountInMismatch, errorOf { f.recurring.create(usdToTwd(amountIn = 3_000), f.today) })
    }

    @Test
    fun aTwdRuleAndASameCurrencyTransferRuleTakeNoRateAndNoAmountIn() {
        val laterStart = start.plusDays(5)

        assertEquals(
            DomainError.RecordRateNotAllowed,
            errorOf { f.recurring.create(f.expense(RecurringPeriod.DAILY, laterStart).copy(rate = rate("1.5")), f.today) },
        )
        assertEquals(
            DomainError.AmountInNotAllowed,
            errorOf { f.recurring.create(f.expense(RecurringPeriod.DAILY, laterStart).copy(amountIn = 5), f.today) },
        )
        assertEquals(
            DomainError.RecordRateNotAllowed,
            errorOf { f.recurring.create(f.transfer(RecurringPeriod.DAILY, laterStart).copy(rate = rate("1.5")), f.today) },
        )
        assertEquals(
            DomainError.AmountInNotAllowed,
            errorOf { f.recurring.create(f.transfer(RecurringPeriod.DAILY, laterStart).copy(amountIn = 5), f.today) },
        )
        val sameForeign = RecurringRuleDraft(
            TransactionType.TRANSFER, 100, usd.id, usdSavings.id, null, RecurringPeriod.DAILY, laterStart,
        )
        assertEquals(DomainError.RecordRateNotAllowed, errorOf { f.recurring.create(sameForeign.copy(rate = rate("31")), f.today) })
        assertEquals(DomainError.AmountInNotAllowed, errorOf { f.recurring.create(sameForeign.copy(amountIn = 100), f.today) })
    }

    @Test
    fun theAmountOfARuleFollowsTheRangeOfTheCurrencyOfItsAccount() {
        // USD: 0.01 to 999,999,999.99, in cents.
        assertEquals(DomainError.AmountOutOfRange, errorOf { f.recurring.create(usdExpense(amount = 0), f.today) })
        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { f.recurring.create(usdExpense(amount = 100_000_000_000), f.today) },
        )
        // JPY: 1 to 999,999,999 whole yen.
        val jpyRule = RecurringRuleDraft(
            TransactionType.EXPENSE, 999_999_999, jpy.id, null, f.food.id, RecurringPeriod.DAILY, start, rate = rate("0.001"),
        )
        assertEquals(999_999_999L, f.recurring.create(jpyRule, f.today).rule.amount)
        assertEquals(DomainError.AmountOutOfRange, errorOf { f.recurring.create(jpyRule.copy(amount = 1_000_000_000), f.today) })
    }

    @Test
    fun theLargestUsdAmountIsAcceptedWhenItsTwdValueFits() {
        val rule = f.recurring.create(usdExpense(amount = 99_999_999_999, rate = rate("1")), f.today).rule

        assertEquals(99_999_999_999L, rule.amount)
    }

    // ---- the records that a rule generates copy the rate and the amount in ----

    @Test
    fun aUsdRuleGeneratesRecordsOfTheSameAmountAndRate() {
        f.recurring.create(usdExpense(), f.today)

        catchUp(start.plusDays(2))

        val records = f.records()
        assertEquals(3, records.size)
        records.forEach {
            assertEquals(1_250L, it.amount)
            assertEquals(rate("31.5"), it.rate)
            assertNull(it.amountIn)
            assertEquals(usd.id, it.accountId)
            assertTrue(it.recurring)
        }
    }

    @Test
    fun theRecordsKeepTheRateOfTheRuleAlsoAfterTheRateOfTheAccountChanges() {
        f.recurring.create(usdExpense(), f.today)
        catchUp(start)
        f.accounts.update(usd.id, usd.name, usd.initialBalance, initialRate = rate("35"))
        f.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, start, 100, usd.id, categoryId = f.food.id, rate = rate("36"),
            ),
        )

        catchUp(start.plusDays(1))

        val generated = f.records().filter { it.recurring }
        assertEquals(listOf(start, start.plusDays(1)), generated.map { it.date })
        assertEquals(listOf(rate("31.5"), rate("31.5")), generated.map { it.rate })
        assertEquals(rate("31.5"), f.recurring.list().single().rate)
    }

    @Test
    fun aTwdToUsdTransferRuleGeneratesRecordsWithTheSameAmountOutRateAndAmountIn() {
        f.recurring.create(twdToUsd(), f.today)

        catchUp(start.plusDays(1))

        val records = f.records()
        assertEquals(2, records.size)
        records.forEach {
            assertEquals(TransactionType.TRANSFER, it.type)
            assertEquals(f.bank.id, it.accountId)
            assertEquals(usd.id, it.toAccountId)
            assertEquals(3_200L, it.amount)
            assertEquals(rate("32"), it.rate)
            assertEquals(10_000L, it.amountIn)
            assertNull(it.categoryId)
        }
    }

    @Test
    fun aUsdToTwdTransferRuleGeneratesRecordsWithTheSameAmountOutRateAndAmountIn() {
        f.recurring.create(usdToTwd(), f.today)

        catchUp(start)

        val record = f.records().single()
        assertEquals(usd.id, record.accountId)
        assertEquals(f.bank.id, record.toAccountId)
        assertEquals(Triple(10_000L, rate("32"), 3_200L), Triple(record.amount, record.rate, record.amountIn))
    }

    @Test
    fun aRecordOfTheRuleOnItsStartDateCopiesTheRateAtOnce() {
        f.today = start

        val result = f.recurring.create(twdToUsd(), f.today)

        assertEquals(1, result.generated)
        val record = f.records().single()
        assertEquals(Triple(3_200L, rate("32"), 10_000L), Triple(record.amount, record.rate, record.amountIn))
        assertEquals(rate("32"), result.rule.rate)
    }

    @Test
    fun theBalancesAndTheLatestRateFollowTheGeneratedRecords() {
        f.recurring.create(twdToUsd(), f.today)

        catchUp(start.plusDays(1))

        assertEquals(10_000L - 3_200L * 2, f.balanceOf(f.bank.id))
        assertEquals(100_000L + 10_000L * 2, f.balanceOf(usd.id))
        assertEquals(rate("32"), f.balances.latestRateOf(usd.id))
    }

    @Test
    fun aGeneratedRecordHasNoStoreAndNoLineItems() {
        f.recurring.create(usdExpense(), f.today)
        f.recurring.create(twdToUsd(), f.today)

        catchUp(start)

        val records = f.records()
        assertEquals(2, records.size)
        records.forEach {
            assertNull(it.storeId)
            assertEquals(emptyList(), it.lineItems)
            assertEquals(0L, it.receiptDiscount)
        }
    }

    @Test
    fun aUsdIncomeRuleGeneratesRecordsOfTheSameAmountAndRateAlsoAfterTheRateOfTheAccountChanges() {
        f.today = start
        f.recurring.create(
            RecurringRuleDraft(
                TransactionType.INCOME, 10_000, usd.id, null, f.salary.id, RecurringPeriod.DAILY, start, rate = rate("32.15"),
            ),
            f.today,
        )
        f.accounts.update(usd.id, usd.name, usd.initialBalance, initialRate = rate("30"))

        catchUp(start.plusDays(2))

        val records = f.records()
        assertEquals(listOf(start, start.plusDays(1), start.plusDays(2)), records.map { it.date })
        records.forEach {
            assertEquals(TransactionType.INCOME, it.type)
            assertEquals(10_000L, it.amount)
            assertEquals(rate("32.15"), it.rate)
            assertNull(it.amountIn)
            assertEquals(usd.id, it.accountId)
            assertEquals(f.salary.id, it.categoryId)
            assertTrue(it.recurring)
        }
    }

    @Test
    fun aTwdTransferRuleGeneratesRecordsWithNoRateNoAmountInAndNoCategory() {
        f.recurring.create(f.transfer(RecurringPeriod.DAILY, start, 500), f.today)

        catchUp(start.plusDays(1))

        val records = f.records()
        assertEquals(2, records.size)
        records.forEach {
            assertEquals(TransactionType.TRANSFER, it.type)
            assertEquals(f.bank.id, it.accountId)
            assertEquals(f.cash.id, it.toAccountId)
            assertEquals(500L, it.amount)
            assertNull(it.rate)
            assertNull(it.amountIn)
            assertNull(it.categoryId)
            assertTrue(it.recurring)
        }
    }

    @Test
    fun aTransferRuleInOneForeignCurrencyGeneratesRecordsWithNoRateNoAmountInAndNoCategory() {
        f.recurring.create(
            RecurringRuleDraft(TransactionType.TRANSFER, 1_000, usd.id, usdSavings.id, null, RecurringPeriod.DAILY, start),
            f.today,
        )

        catchUp(start.plusDays(1))

        val records = f.records()
        assertEquals(2, records.size)
        records.forEach {
            assertEquals(usd.id, it.accountId)
            assertEquals(usdSavings.id, it.toAccountId)
            assertEquals(1_000L, it.amount)
            assertNull(it.rate)
            assertNull(it.amountIn)
            assertNull(it.categoryId)
            assertTrue(it.recurring)
        }
    }

    @Test
    fun aGeneratedExpenseRecordCopiesTheNoteOfItsRuleWithItsLineBreak() {
        f.today = start
        f.recurring.create(usdExpense(note = "Line 1\nLine 2"), f.today)

        catchUp(start.plusDays(1))

        val records = f.records()
        assertEquals(2, records.size)
        records.forEach {
            assertEquals("Line 1\nLine 2", it.note)
            assertNull(it.storeId)
            assertEquals(emptyList(), it.lineItems)
            assertTrue(it.recurring)
        }
    }

    @Test
    fun aGeneratedTransferRecordCopiesTheNoteOfItsRule() {
        f.today = start
        f.recurring.create(twdToUsd(note = "Move"), f.today)

        catchUp(start.plusDays(1))

        val records = f.records()
        assertEquals(2, records.size)
        records.forEach {
            assertEquals("Move", it.note)
            assertNull(it.storeId)
            assertEquals(emptyList(), it.lineItems)
            assertTrue(it.recurring)
        }
    }

    @Test
    fun aGeneratedRecordIsAnOrdinaryRecordThatCanBeEditedWithItsRate() {
        f.recurring.create(usdExpense(), f.today)
        catchUp(start)
        val record = f.records().single()

        val edited = f.transactions.edit(
            record.id,
            TransactionDraft(
                TransactionType.EXPENSE, record.date, record.amount, usd.id, categoryId = f.food.id, rate = rate("33"),
            ),
        )

        assertEquals(rate("33"), edited.rate)
        assertTrue(edited.recurring)
        assertEquals(rate("31.5"), f.recurring.list().single().rate)
    }

    // ---- editing a rule ----

    @Test
    fun editingTheRateOfARuleChangesOnlyTheRecordsGeneratedAfterTheSave() {
        val rule = f.recurring.create(usdExpense(), f.today).rule
        catchUp(start.plusDays(1))
        val draft = usdExpense(amount = 2_000, rate = rate("30.25"))

        val updated = f.recurring.update(rule.id, draft, f.today).rule
        catchUp(start.plusDays(3))

        assertEquals(Pair(2_000L, rate("30.25")), Pair(updated.amount, updated.rate))
        val records = f.records()
        assertEquals(
            listOf(1_250L to rate("31.5"), 1_250L to rate("31.5"), 2_000L to rate("30.25"), 2_000L to rate("30.25")),
            records.map { it.amount to it.rate },
        )
    }

    @Test
    fun anEditCanChangeATransferRuleToOtherValues() {
        val rule = f.recurring.create(twdToUsd(), f.today).rule

        val updated = f.recurring.update(rule.id, twdToUsd(amount = 6_400, rate = rate("32"), amountIn = 20_000), f.today).rule

        assertEquals(Triple(6_400L, rate("32"), 20_000L), Triple(updated.amount, updated.rate, updated.amountIn))
        assertEquals(DomainError.AmountInMismatch, errorOf { f.recurring.update(rule.id, twdToUsd(amountIn = 1), f.today) })
        assertEquals(DomainError.RecordRateRequired, errorOf { f.recurring.update(rule.id, twdToUsd(rate = null), f.today) })
        assertEquals(Triple(6_400L, rate("32"), 20_000L), f.recurring.get(rule.id)!!.let { Triple(it.amount, it.rate, it.amountIn) })
    }

    @Test
    fun anEditThatMovesARuleToAnotherAccountTakesTheValuesOfThatAccount() {
        val rule = f.recurring.create(usdExpense(), f.today).rule
        val toTwd = f.expense(RecurringPeriod.DAILY, start, 500)

        val updated = f.recurring.update(rule.id, toTwd, f.today).rule

        assertEquals(Triple(500L, null, null), Triple(updated.amount, updated.rate, updated.amountIn))
        assertEquals(
            DomainError.RecordRateNotAllowed,
            errorOf { f.recurring.update(rule.id, toTwd.copy(rate = rate("31")), f.today) },
        )
    }

    @Test
    fun theTypeOfARuleStillCannotChange() {
        val rule = f.recurring.create(usdExpense(), f.today).rule

        assertEquals(
            DomainError.TransactionTypeChanged,
            errorOf { f.recurring.update(rule.id, twdToUsd(), f.today) },
        )
    }

    // ---- rules that exist before the upgrade ----

    @Test
    fun aRuleOfStage2WithNoRateStillGeneratesItsRecordsAsTwdRecords() {
        val old = RecurringRule(
            id = "rule-old", type = TransactionType.EXPENSE, amount = 60, accountId = f.bank.id, categoryId = f.food.id,
            period = RecurringPeriod.DAILY, startDate = start, note = "房租", createdOrder = 1, anchorDate = start,
        )
        f.ruleRepo.save(old)

        catchUp(start.plusDays(2))

        val records = f.records()
        assertEquals(3, records.size)
        records.forEach {
            assertEquals(60L, it.amount)
            assertNull(it.rate)
            assertNull(it.amountIn)
            assertEquals("房租", it.note)
        }
        assertNull(f.recurring.get("rule-old")!!.rate)
    }

    @Test
    fun aTransferRuleOfStage2KeepsGeneratingAndAnEditSavesItAgainAsATwdRule() {
        val old = RecurringRule(
            id = "rule-old", type = TransactionType.TRANSFER, amount = 500, accountId = f.bank.id, toAccountId = f.cash.id,
            period = RecurringPeriod.WEEKLY, startDate = start, createdOrder = 1, anchorDate = start,
        )
        f.ruleRepo.save(old)
        catchUp(start)

        val updated = f.recurring.update("rule-old", f.transfer(RecurringPeriod.WEEKLY, start, 700), f.today).rule

        assertEquals(500L, f.records().single().amount)
        assertEquals(listOf(700L, null, null), listOf(updated.amount, updated.rate, updated.amountIn))
    }

    // ---- the dates of the stage-2 examples do not change for a rule with a rate ----

    @Test
    fun aMonthlyForeignRuleFromJanuary31GivesTheDatesOfTheStage2Example() {
        f.today = CalendarDate(2027, 1, 31)
        f.recurring.create(usdExpense(period = RecurringPeriod.MONTHLY).copy(startDate = CalendarDate(2027, 1, 31)), f.today)

        catchUp(CalendarDate(2027, 4, 30))

        assertEquals(
            listOf(CalendarDate(2027, 1, 31), CalendarDate(2027, 2, 28), CalendarDate(2027, 3, 31), CalendarDate(2027, 4, 30)),
            f.recordDates(),
        )
        assertEquals(listOf(rate("31.5")), f.records().map { it.rate }.distinct())
    }

    @Test
    fun aYearlyForeignRuleFromFebruary29GivesTheDatesOfTheStage2Example() {
        f.today = CalendarDate(2028, 2, 29)
        f.recurring.create(usdExpense(period = RecurringPeriod.YEARLY).copy(startDate = CalendarDate(2028, 2, 29)), f.today)

        catchUp(CalendarDate(2032, 3, 1))

        assertEquals(
            listOf(
                CalendarDate(2028, 2, 29), CalendarDate(2029, 2, 28), CalendarDate(2030, 2, 28),
                CalendarDate(2031, 2, 28), CalendarDate(2032, 2, 29),
            ),
            f.recordDates(),
        )
    }

    @Test
    fun theMonthlyToYearlyEditExampleKeepsItsDatesForAForeignRule() {
        f.today = CalendarDate(2027, 1, 31)
        val rule = f.recurring.create(
            usdExpense(period = RecurringPeriod.MONTHLY).copy(startDate = CalendarDate(2027, 1, 31)), f.today,
        ).rule
        catchUp(CalendarDate(2027, 2, 28))

        f.recurring.update(
            rule.id,
            usdExpense(period = RecurringPeriod.YEARLY, rate = rate("32")).copy(startDate = CalendarDate(2027, 1, 31)),
            f.today,
        )
        catchUp(CalendarDate(2030, 3, 1))

        val dates = f.records().map { it.date }
        assertEquals(
            listOf(
                CalendarDate(2027, 1, 31), CalendarDate(2027, 2, 28), CalendarDate(2028, 2, 28),
                CalendarDate(2029, 2, 28), CalendarDate(2030, 2, 28),
            ),
            dates,
        )
        assertEquals(listOf(rate("31.5"), rate("31.5"), rate("32"), rate("32"), rate("32")), f.records().map { it.rate })
    }

    // ---- a rule that cannot generate ----

    @Test
    fun aForeignRuleOfAnArchivedAccountGeneratesNothingAndKeepsItsRate() {
        val rule = f.recurring.create(usdExpense(), f.today).rule
        f.accounts.archive(usd.id)

        catchUp(start.plusDays(2))

        assertEquals(emptyList<Transaction>(), f.records())
        assertEquals(rate("31.5"), f.recurring.get(rule.id)!!.rate)
    }
}
