package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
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
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.recurring.RecurringFixture
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** The texts of the upper limit of an exchange rate (9,999.999999), shared by the tests of the three forms. */
private object RateLimitTexts {
    /** The limit itself, with and without the thousands comma. */
    val valid = listOf("9999.999999", "9,999.999999")

    /** A text with more than 6 decimals keeps its own message, also at the limit. */
    val tooManyDecimals = listOf("9999.9999991", "10000.0000001")

    /** Above the limit. */
    val above = listOf("10000", "10,000.000000", "9,999,999", "9000000000000", "99999999999999999999")

    const val RECORD_MESSAGE = "匯率不可大於 9,999.999999。"
    const val INVALID_MESSAGE = "匯率須為大於 0 的數字，最多 6 位小數。"
}

class ExchangeRateLimitAccountFormTest {
    private val service = AccountService(InMemoryAccountRepository(), InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val model = AccountFormModel(service)

    private fun form(rate: String, currency: Currency = Currency.USD) = AddAccountForm(
        name = "帳戶", type = AccountType.CASH, balanceText = "10", currency = currency, initialRateText = rate,
    )

    @Test
    fun theMessageOfARateAboveTheLimitNamesTheLimitAndShowsOnTheInitialRateField() {
        assertEquals("初始匯率不可大於 9,999.999999。", AddAccountError.InitialRateTooLarge.message)
        assertEquals(AddAccountField.InitialRate, AddAccountError.InitialRateTooLarge.field)
    }

    @Test
    fun theInitialRateOfTheLimitIsValidForUsdAndJpyAndAllowsSave() {
        for (currency in listOf(Currency.USD, Currency.JPY)) {
            for (text in RateLimitTexts.valid) {
                val validation = form(text, currency).validate()
                assertNull(validation.initialRateError, "$currency $text")
                assertTrue(validation.canSave, "$currency $text")
            }
        }
    }

    @Test
    fun moreThanSixDecimalsKeepsTheMessageOfTooManyDecimalsAtTheLimit() {
        for (text in RateLimitTexts.tooManyDecimals) {
            val validation = form(text).validate()
            assertEquals(AddAccountError.InitialRateTooManyDecimals, validation.initialRateError, text)
            assertFalse(validation.canSave, text)
        }
    }

    @Test
    fun anInitialRateAboveTheLimitGivesItsMessageAndTheSaveStaysOffForUsdAndJpy() {
        for (currency in listOf(Currency.USD, Currency.JPY)) {
            for (text in RateLimitTexts.above) {
                val validation = form(text, currency).validate()
                assertEquals(AddAccountError.InitialRateTooLarge, validation.initialRateError, "$currency $text")
                assertFalse(validation.canSave, "$currency $text")
            }
        }
    }

    @Test
    fun theOtherInitialRateMessagesStayForTheirCases() {
        assertEquals(AddAccountError.InitialRateNotPositive, form("0").validate().initialRateError)
        assertEquals(AddAccountError.InitialRateNotPositive, form("-1").validate().initialRateError)
        assertEquals(AddAccountError.InitialRateTooManyDecimals, form("31.1234567").validate().initialRateError)
        assertEquals("初始匯率需大於 0。", AddAccountError.InitialRateNotPositive.message)
        assertEquals("初始匯率至多六位小數。", AddAccountError.InitialRateTooManyDecimals.message)
    }

    @Test
    fun aNewAccountSavesTheLimitAndAFormAboveItSavesNothing() {
        assertIs<AccountSaveOutcome.Saved>(model.create(form("9,999.999999")), "the form with the rate 9,999.999999 (9999999999 millionths) saves a new account")
        assertEquals(9_999_999_999L, service.list().single().initialRate!!.micros, "the stored rate of the new account is 9999.999999 (9999999999 millionths)")

        val refused = model.create(form("10000").copy(name = "另一個"))

        assertEquals(AccountSaveOutcome.Failed("儲存失敗，請重新操作。"), refused)
        assertEquals(1, service.list(includeArchived = true).size)
    }

    @Test
    fun anEditedAccountSavesTheLimitAndAFormAboveItKeepsTheStoredRate() {
        val created = service.create(
            "美元", AccountType.CURRENT, 10_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
        )

        val refused = model.update(created.id, form("10,000.000000"))
        assertEquals(AccountSaveOutcome.Failed("儲存失敗，請重新操作。"), refused)
        assertEquals(ExchangeRate.parse("31"), service.get(created.id)!!.initialRate)

        assertIs<AccountSaveOutcome.Saved>(model.update(created.id, form("9999.999999")), "the form with the rate 9999.999999 (9999999999 millionths) saves a changed account")
        assertEquals(9_999_999_999L, service.get(created.id)!!.initialRate!!.micros, "the stored rate of the changed account is 9999.999999 (9999999999 millionths)")
    }
}

class ExchangeRateLimitRecordFormTest {
    private val f = RecordFormFixture()

    private fun errors(m: RecordFormModel) = f.base.validate(m.view().form)

    @Test
    fun aRateOfTheLimitIsValidAndGivesTheTwdValueForUsdAndJpy() {
        val usd = f.expenseForm(f.usd("美元"))
        usd.setAmount("30.00")
        val jpy = f.expenseForm(f.jpy("日圓"))
        jpy.setAmount("100")
        for (text in RateLimitTexts.valid) {
            usd.setRate(text)
            assertNull(usd.view().rateError, text)
            assertTrue(usd.view().canSave, text)
            // 30.00 x 9,999.999999 = 299,999.99997
            assertEquals("NT$ 300,000", usd.view().twdValueText, text)
            jpy.setRate(text)
            assertNull(jpy.view().rateError, text)
            assertTrue(jpy.view().canSave, text)
            // 100 x 9,999.999999 = 999,999.9999
            assertEquals("NT$ 1,000,000", jpy.view().twdValueText, text)
        }
    }

    @Test
    fun moreThanSixDecimalsKeepsItsMessageAtTheLimit() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30.00")

        for (text in RateLimitTexts.tooManyDecimals) {
            m.setRate(text)
            assertEquals(RateLimitTexts.INVALID_MESSAGE, m.view().rateError, text)
            assertFalse(m.view().canSave, text)
        }
    }

    @Test
    fun aRateAboveTheLimitShowsItsMessageAtTheFieldTheTwdValueShowsADashAndSaveStaysOff() {
        for (account in listOf(f.usd("美元"), f.jpy("日圓"))) {
            val m = f.expenseForm(account)
            m.setAmount("30")
            for (text in RateLimitTexts.above) {
                m.setRate(text)
                assertEquals(RateLimitTexts.RECORD_MESSAGE, m.view().rateError, "${account.currency} $text")
                assertEquals(RateLimitTexts.RECORD_MESSAGE, errors(m).rate, "${account.currency} $text")
                assertEquals("-", m.view().twdValueText, "${account.currency} $text")
                assertFalse(m.view().canSave, "${account.currency} $text")
            }
        }
        val incomeAccount = f.usd("美元收入")
        val income = f.opened()
        income.setType(TransactionType.INCOME)
        income.selectAccount(incomeAccount.id)
        income.setRate("10000")
        assertEquals(RateLimitTexts.RECORD_MESSAGE, income.view().rateError)
    }

    @Test
    fun theOtherRateMessagesStayForTheirCases() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30.00")

        assertEquals("請輸入匯率。", errors(m).rate)
        listOf("0", "-1", "abc", "32.1234567").forEach {
            m.setRate(it)
            assertEquals(RateLimitTexts.INVALID_MESSAGE, m.view().rateError, it)
        }
    }

    @Test
    fun anEditedRecordRefusesARateAboveTheLimitAndSavesTheLimit() {
        val usd = f.usd("美元", balanceMinor = 50_000)
        val saved = f.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, f.today, 3_000, usd.id, categoryId = f.food.id, rate = ExchangeRate.parse("32")),
        )
        val m = f.opened(saved.id)

        m.setRate("10000")
        assertEquals(RateLimitTexts.RECORD_MESSAGE, m.view().rateError)
        assertFalse(m.view().canSave)

        m.setRate("9,999.999999")
        assertNull(m.view().rateError, "the rate 9,999.999999 has no message")
        assertTrue(m.view().canSave, "the rate 9,999.999999 lets the save start")
        assertIs<SaveOutcome.Saved>(f.save(m), "the edited record with the rate 9999.999999 (9999999999 millionths) saves")
        assertEquals(9_999_999_999L, f.transactionRepo.get(saved.id)!!.rate!!.micros, "the stored rate of the edited record is 9999.999999 (9999999999 millionths)")
    }

    @Test
    fun aTypedRateAboveTheLimitOfATransferShowsItsMessageAndSaveStaysOff() {
        val intoUsd = f.transferForm(f.twd("活存"), f.usd("美元"))
        intoUsd.setAmount("100,000")
        val outOfUsd = f.transferForm(f.usd("美元二"), f.twd("活存二"))
        outOfUsd.setAmount("10.00")

        for (m in listOf(intoUsd, outOfUsd)) {
            m.setRate("10000")
            assertEquals(RateLimitTexts.RECORD_MESSAGE, m.view().rateError)
            assertFalse(m.view().canSave)
            m.setRate("9999.999999")
            assertNull(m.view().rateError)
        }
    }

    @Test
    fun aRateCalculatedFromTheTwoAmountsOfATransferIsCheckedAgainstTheLimit() {
        val intoUsd = f.transferForm(f.twd("活存"), f.usd("美元"))
        intoUsd.setAmount("100,000")
        val outOfUsd = f.transferForm(f.usd("美元二"), f.twd("活存二"))
        outOfUsd.setAmount("5.00")

        // NT$ 100,000 for USD 5.00 is 20,000.00 and for USD 10.00 exactly 10,000.00, both above the limit.
        intoUsd.setAmountIn("5.00")
        assertEquals("20000.00", intoUsd.view().form.rateText)
        assertEquals(RateLimitTexts.RECORD_MESSAGE, intoUsd.view().rateError)
        assertFalse(intoUsd.view().canSave)
        intoUsd.setAmountIn("10.00")
        assertEquals("10000.00", intoUsd.view().form.rateText)
        assertEquals(RateLimitTexts.RECORD_MESSAGE, intoUsd.view().rateError)
        // USD 10.01 gives 9,990.00999: inside the limit.
        intoUsd.setAmountIn("10.01")
        assertEquals("9990.00999", intoUsd.view().form.rateText)
        assertNull(intoUsd.view().rateError)
        assertTrue(intoUsd.view().canSave)

        outOfUsd.setAmountIn("100,000")
        assertEquals("20000.00", outOfUsd.view().form.rateText)
        assertEquals(RateLimitTexts.RECORD_MESSAGE, outOfUsd.view().rateError)
        assertFalse(outOfUsd.view().canSave)
    }

    @Test
    fun aFetchedRateAboveTheLimitIsPutInTheFieldWithItsMessageAndSaveStaysOff() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(10_000_000_000L)) }

        f.fetch(m)

        val view = m.view()
        assertEquals("10000.00", view.form.rateText)
        assertEquals(RateLimitTexts.RECORD_MESSAGE, view.rateError)
        assertEquals("-", view.twdValueText)
        assertFalse(view.canSave)
        assertNull(view.banner)
    }

    @Test
    fun aFetchedRateOfTheLimitIsValid() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(9_999_999_999L)) }

        f.fetch(m)

        assertEquals("9999.999999", m.view().form.rateText)
        assertNull(m.view().rateError)
        assertTrue(m.view().canSave)
    }

    // ---- case INVAL-006: the steps with the exact values of the case (a USD expense of USD 10.00, a transfer of NT$ 3215) ----

    @Test
    fun step1AFetchedRateOf10000OnAUsdExpenseShowsTheLimitMessageAndNoRecordIsStored() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("10.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(10_000_000_000L)) }

        f.fetch(m)

        val view = m.view()
        // The field shows every rate with two decimals at least, so the fetched 10000 shows as 10000.00.
        assertEquals("10000.00", view.form.rateText)
        assertEquals(RateLimitTexts.RECORD_MESSAGE, view.rateError)
        assertEquals("-", view.twdValueText)
        assertFalse(view.canSave)
        // The save runs when the form lets it start, so the store check below does not depend on the refusal of 儲存.
        val request = m.beginSave()
        if (request != null) m.finishSave(m.performSave(request))
        assertEquals(emptyList(), f.transactionRepo.getAll())
        assertNull(request)
        // The fetch ended and set no fetch failure message.
        assertFalse(view.fetchingRate)
        assertNull(view.state.fetchError)
        assertNull(view.banner)
    }

    @Test
    fun step2AFetchedRateOf10000OnATransferFromTwdToUsdShowsTheLimitMessageAndTheAmountInIsEmpty() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(10_000_000_000L)) }

        f.fetch(m)

        val view = m.view()
        assertEquals("10000.00", view.form.rateText)
        assertEquals(RateLimitTexts.RECORD_MESSAGE, view.rateError)
        assertEquals("", view.form.amountInText)
        assertFalse(view.canSave)
        val request = m.beginSave()
        if (request != null) m.finishSave(m.performSave(request))
        assertEquals(emptyList(), f.transactionRepo.getAll())
        assertNull(request)
        assertFalse(view.fetchingRate)
        assertNull(view.state.fetchError)
        assertNull(view.banner)
    }

    /**
     * The store proof of step 1 alone: 儲存 is pressed on the refused form and the save runs when the form lets it start. The
     * store check comes before the refusal check, so it fails when no later guard stops a rate above the limit.
     */
    @Test
    fun step1ThePressOnSaveOfAFetchedRateOf10000OnAUsdExpenseWritesNoRecord() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("10.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(10_000_000_000L)) }
        f.fetch(m)

        val request = m.beginSave()
        if (request != null) m.finishSave(m.performSave(request))

        assertEquals(emptyList(), f.transactionRepo.getAll())
        assertNull(request)
    }

    /** The store proof of step 2 alone, for the transfer from TWD to USD. */
    @Test
    fun step2ThePressOnSaveOfAFetchedRateOf10000OnATransferFromTwdToUsdWritesNoRecord() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(10_000_000_000L)) }
        f.fetch(m)

        val request = m.beginSave()
        if (request != null) m.finishSave(m.performSave(request))

        assertEquals(emptyList(), f.transactionRepo.getAll())
        assertNull(request)
    }

    @Test
    fun step4AFetchedRateOf9999point999999OnAUsdExpenseIsAcceptedInTheRecordForm() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("10.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(9_999_999_999L)) }

        f.fetch(m)

        val view = m.view()
        assertEquals("9999.999999", view.form.rateText)
        assertNull(view.rateError)
        assertTrue(view.canSave)
    }

    /** The control of steps 1 and 2: the same save path stores a record when the rate is the limit, so an empty store above means a refusal. */
    @Test
    fun aFetchedRateOfTheLimitSavesANewRecordThatHoldsThatRate() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("10.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(9_999_999_999L)) }
        f.fetch(m)

        assertIs<SaveOutcome.Saved>(f.save(m), "a fetched rate of 9999.999999 (9999999999 millionths) saves a new record")

        assertEquals(
            listOf(9_999_999_999L), f.transactionRepo.getAll().map { it.rate!!.micros },
            "the new record holds the rate 9999.999999 (9999999999 millionths)",
        )
    }
}

class ExchangeRateLimitRuleFormTest {
    private val f = RuleFormFixture()

    private fun RecurringFormModel.error(field: RecurringField): String? = view().errors[field]

    @Test
    fun aRateOfTheLimitIsValidForUsdAndJpyAndAllowsSave() {
        val usd = f.expenseOn(f.usd, amount = "30")
        val jpy = f.expenseOn(f.jpy, amount = "100")
        for (text in RateLimitTexts.valid) {
            for (m in listOf(usd, jpy)) {
                m.setRate(text)
                assertNull(m.error(RecurringField.Rate), text)
                assertFalse(m.check.valueOutOfRange, text)
                assertTrue(m.canSave, text)
            }
        }
    }

    @Test
    fun moreThanSixDecimalsKeepsItsMessageAtTheLimit() {
        val m = f.expenseOn(f.usd)

        for (text in RateLimitTexts.tooManyDecimals) {
            m.setRate(text)
            assertEquals(RateLimitTexts.INVALID_MESSAGE, m.error(RecurringField.Rate), text)
            assertFalse(m.canSave, text)
        }
    }

    @Test
    fun aRateAboveTheLimitShowsItsMessageAtTheFieldAndSaveStaysOff() {
        for (account in listOf(f.usd, f.jpy)) {
            val m = f.expenseOn(account)
            for (text in RateLimitTexts.above) {
                m.setRate(text)
                assertEquals(RateLimitTexts.RECORD_MESSAGE, m.error(RecurringField.Rate), "${account.currency} $text")
                assertFalse(m.canSave, "${account.currency} $text")
                assertNull(m.beginSave(), "${account.currency} $text")
            }
        }
    }

    @Test
    fun theOtherRateMessagesStayForTheirCases() {
        val m = f.expenseOn(f.usd)

        assertEquals("請輸入匯率。", m.check.messages[RecurringField.Rate])
        listOf("0", "-1", "abc", "32.1234567").forEach {
            m.setRate(it)
            assertEquals(RateLimitTexts.INVALID_MESSAGE, m.error(RecurringField.Rate), it)
        }
    }

    @Test
    fun aRateCalculatedFromTheTwoAmountsOfATransferIsCheckedAgainstTheLimit() {
        val m = f.transferForm(f.fx.bank, f.usd, amount = "100000")

        m.setAmountIn("5.00")

        assertEquals("20000.00", m.state.form.rateText)
        assertEquals(RateLimitTexts.RECORD_MESSAGE, m.error(RecurringField.Rate))
        assertFalse(m.canSave)
        m.setAmountIn("10.01")
        assertEquals("9990.00999", m.state.form.rateText)
        assertNull(m.error(RecurringField.Rate))
        assertTrue(m.canSave)
    }

    @Test
    fun aFetchedRateAboveTheLimitIsPutInTheFieldWithItsMessageAndSaveStaysOff() {
        val m = f.expenseOn(f.usd)
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(10_000_000_000L)) }

        f.fetch(m)

        assertEquals("10000.00", m.state.form.rateText)
        assertEquals(RateLimitTexts.RECORD_MESSAGE, m.error(RecurringField.Rate))
        assertFalse(m.canSave)
    }

    @Test
    fun anEditedRuleRefusesARateAboveTheLimitAndSavesTheLimit() {
        val rule = f.fx.recurring.create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_250, f.usd.id, null, f.fx.food.id, RecurringPeriod.MONTHLY, f.start, "",
                rate = ExchangeRate.parse("31.5"),
            ),
            f.fx.today,
        ).rule
        val m = f.opened(rule.id)

        m.setRate("10000")
        assertEquals(RateLimitTexts.RECORD_MESSAGE, m.error(RecurringField.Rate))
        assertFalse(m.canSave)

        m.setRate("9,999.999999")
        assertNull(m.error(RecurringField.Rate), "the rate 9,999.999999 has no message")
        assertTrue(m.canSave, "the rate 9,999.999999 lets the save start")
        assertIs<RecurringSaveOutcome.Saved>(f.save(m), "the edited rule with the rate 9999.999999 (9999999999 millionths) saves")
        assertEquals(9_999_999_999L, f.storedRule().rate!!.micros, "the stored rate of the edited rule is 9999.999999 (9999999999 millionths)")
    }

    // ---- case INVAL-006, steps 3 and 4: the rule form of a USD expense of USD 10.00 ----

    @Test
    fun step3AFetchedRateOf10000OnAUsdExpenseRuleShowsTheLimitMessageAndNoRuleIsStored() {
        val m = f.expenseOn(f.usd, amount = "10.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(10_000_000_000L)) }

        f.fetch(m)

        assertEquals("10000.00", m.state.form.rateText)
        assertEquals(RateLimitTexts.RECORD_MESSAGE, m.error(RecurringField.Rate))
        assertFalse(m.canSave)
        // The save runs when the form lets it start, so the store check below does not depend on the refusal of 儲存.
        val request = m.beginSave()
        if (request != null) m.finishSave(m.performSave(request))
        assertEquals(emptyList(), f.fx.recurring.list())
        assertNull(request)
        // The fetch ended and set no fetch failure message.
        assertFalse(m.state.fetchingRate)
        assertNull(m.state.fetchError)
        assertNull(m.view().fetchError)
    }

    /** The store proof of step 3 alone: 儲存 is pressed on the refused rule form and the save runs when the form lets it start. */
    @Test
    fun step3ThePressOnSaveOfAFetchedRateOf10000OnAUsdExpenseRuleWritesNoRule() {
        val m = f.expenseOn(f.usd, amount = "10.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(10_000_000_000L)) }
        f.fetch(m)

        val request = m.beginSave()
        if (request != null) m.finishSave(m.performSave(request))

        assertEquals(emptyList(), f.fx.recurring.list())
        assertNull(request)
    }

    @Test
    fun step4AFetchedRateOf9999point999999OnAUsdExpenseRuleIsAcceptedInTheRuleForm() {
        val m = f.expenseOn(f.usd, amount = "10.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(9_999_999_999L)) }

        f.fetch(m)

        assertEquals("9999.999999", m.state.form.rateText)
        assertNull(m.error(RecurringField.Rate))
        assertTrue(m.canSave)
    }

    /** The control of step 3: the same save path stores a rule when the rate is the limit, so an empty store above means a refusal. */
    @Test
    fun aFetchedRateOfTheLimitSavesANewRuleThatHoldsThatRate() {
        val m = f.expenseOn(f.usd, amount = "10.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(9_999_999_999L)) }
        f.fetch(m)

        assertIs<RecurringSaveOutcome.Saved>(f.save(m), "a fetched rate of 9999.999999 (9999999999 millionths) saves a new rule")

        assertEquals(
            listOf(9_999_999_999L), f.fx.recurring.list().map { it.rate!!.micros },
            "the new rule holds the rate 9999.999999 (9999999999 millionths)",
        )
    }
}

/** The result that the user must see: an account with the largest balance at the largest rate does not fail a page. */
class ExchangeRateLimitPagesTest {
    private val accountRepo = InMemoryAccountRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val balances = BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())
    private val list = AccountListModel(accounts, balances)
    private val home = HomeModel(list)

    private fun foreign(name: String, currency: Currency, balance: Long): Account = accounts.create(
        name, AccountType.CURRENT, balance, currency = currency, initialRate = ExchangeRate.parse("9999.999999"),
    )

    @Test
    fun theLargestUsdAndJpyBalancesAtTheLimitLoadInTheAccountListAndTheHomeOverviewWithTheExactTwdValues() {
        foreign("美元", Currency.USD, 99_999_999_999)
        foreign("日圓", Currency.JPY, 999_999_999)

        val state = list.load(showArchived = false)

        // USD 999,999,999.99 x 9,999.999999 = 9,999,999,998,900.00000001; JPY 999,999,999 x 9,999.999999 = 9,999,999,989,000.000001
        assertEquals("約 NT$ 9,999,999,998,900", state.rows.first { it.name == "美元" }.twdValueText)
        assertEquals("約 NT$ 9,999,999,989,000", state.rows.first { it.name == "日圓" }.twdValueText)
        assertEquals("NT$ 19,999,999,987,900", state.totalText)
        assertEquals(state.totalText, home.load().totalText)
    }

    @Test
    fun aRateAboveTheLimitThatWasStoredIsStillReadAsItIsAndTheTwdValueFailsTheLoad() {
        val usd = foreign("美元", Currency.USD, 99_999_999_999)
        accountRepo.save(usd.copy(initialRate = ExchangeRate.ofMicros(9_000_000_000_000_000_000L)))

        val error = assertFailsWith<DomainException> { list.load(showArchived = false) }

        assertEquals(DomainError.TwdValueOutOfRange, error.error)
        // Rates did not exist before stage 3, so a stored rate above the limit has no migration: it is read as it is.
        assertEquals(9_000_000_000_000_000_000L, accountRepo.get(usd.id)!!.initialRate!!.micros)
    }

    // ---- case NORMAL-005: Big USD, Big JPY, and both, each with one income record at the rate 9,999.999999 ----

    private val categoryRepo = InMemoryCategoryRepository()
    private val salary = CategoryService(categoryRepo).add(CategoryType.INCOME, "薪資")
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val limit = ExchangeRate.parse("9999.999999")

    /**
     * `Big USD`: one income of USD 0.01 at the limit that raises the balance to 999,999,999.99, with the initial rate 1.
     * The case names the initial balance 999,999,998.98, but 999,999,998.98 + 0.01 is 999,999,998.99; the expected balance
     * of the case (999,999,999.99) needs the initial balance 999,999,999.98, so the test uses that.
     */
    private fun bigUsd(): Account {
        val account = accounts.create(
            "Big USD", AccountType.CURRENT, 99_999_999_998, currency = Currency.USD, initialRate = ExchangeRate.parse("1"),
        )
        transactions.add(TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 11, 20), 1, account.id, categoryId = salary.id, rate = limit))
        return account
    }

    /** `Big JPY`: initial balance 999,999,998 at the initial rate 1, plus one income of JPY 1 at the limit. */
    private fun bigJpy(): Account {
        val account = accounts.create(
            "Big JPY", AccountType.CURRENT, 999_999_998, currency = Currency.JPY, initialRate = ExchangeRate.parse("1"),
        )
        transactions.add(TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 11, 20), 1, account.id, categoryId = salary.id, rate = limit))
        return account
    }

    @Test
    fun step1BigUsdAloneHasTheExactBalanceTwdValueAndTotalsAndAllLoadsSucceed() {
        val usd = bigUsd()

        val shown = balances.accountBalanceOf(usd.id)
        assertEquals(99_999_999_999L, shown.balance)
        assertEquals(9_999_999_998_900L, shown.twdValue)
        // The three loads give a success result (a TwdValueOutOfRange would be thrown as a DomainException).
        val state = list.load(showArchived = false)
        val overview = balances.overview()
        val total = balances.totalAssets()
        assertEquals("USD 999,999,999.99", state.rows.single().balanceText)
        assertEquals("約 NT$ 9,999,999,998,900", state.rows.single().twdValueText)
        assertEquals(9_999_999_998_900L, total)
        assertEquals(9_999_999_998_900L, overview.totalAssets)
        assertEquals("NT$ 9,999,999,998,900", state.totalText)
        assertEquals("NT$ 9,999,999,998,900", home.load().totalText)
    }

    @Test
    fun step2BigJpyAloneHasTheExactBalanceTwdValueAndTotalsAndAllLoadsSucceed() {
        val jpy = bigJpy()

        val shown = balances.accountBalanceOf(jpy.id)
        assertEquals(999_999_999L, shown.balance)
        assertEquals(9_999_999_989_000L, shown.twdValue)
        val state = list.load(showArchived = false)
        val overview = balances.overview()
        val total = balances.totalAssets()
        assertEquals("JPY 999,999,999", state.rows.single().balanceText)
        assertEquals("約 NT$ 9,999,999,989,000", state.rows.single().twdValueText)
        assertEquals(9_999_999_989_000L, total)
        assertEquals(9_999_999_989_000L, overview.totalAssets)
        assertEquals("NT$ 9,999,999,989,000", state.totalText)
        assertEquals("NT$ 9,999,999,989,000", home.load().totalText)
    }

    @Test
    fun step3BothAccountsTogetherTotalExactlyAndAllLoadsSucceed() {
        val usd = bigUsd()
        val jpy = bigJpy()

        assertEquals(99_999_999_999L, balances.accountBalanceOf(usd.id).balance)
        assertEquals(999_999_999L, balances.accountBalanceOf(jpy.id).balance)
        val state = list.load(showArchived = false)
        val overview = balances.overview()
        val total = balances.totalAssets()
        assertEquals(19_999_999_987_900L, total)
        assertEquals(19_999_999_987_900L, overview.totalAssets)
        assertEquals("NT$ 19,999,999,987,900", state.totalText)
        assertEquals("NT$ 19,999,999,987,900", home.load().totalText)
        assertEquals(listOf("Big JPY", "Big USD"), state.rows.map { it.name }.sorted())
    }
}

/**
 * Case DATA-001: the services refuse a rate above the limit for a new or changed account, record, and rule, and store
 * nothing; the limit itself is accepted and reads back. A caller without a form passes a rate that was built without
 * the text rule, so each test builds `10000` (10,000,000,000 millionths) and `9000000000000` with `ExchangeRate.ofMicros`.
 */
class ExchangeRateLimitServicesTest {
    private val f = RecurringFixture()
    private val list = AccountListModel(f.accounts, f.balances)
    private val home = HomeModel(list)
    private val day = CalendarDate(2027, 2, 20)
    private val tooLarge = DomainError.ExchangeRateTooLarge

    private val rate32 = ExchangeRate.parse("32")
    private val limit = ExchangeRate.parse("9999.999999")
    private val tenThousand = ExchangeRate.ofMicros(10_000_000_000L)
    private val reproduction = ExchangeRate.ofMicros(9_000_000_000_000_000_000L)

    // The data of the preconditions.
    private val accUsd = f.accounts.create("Acc USD", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = rate32)
    private val accTwd = f.accounts.create("Acc TWD", AccountType.CURRENT, 100_000)
    private val storedRecord = f.transactions.add(expense(accUsd, 1_000, rate32))
    private val storedRule = f.recurring.create(usdRule(accUsd, rate32), f.today).rule

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    private fun expense(account: Account, amount: Long, rate: ExchangeRate) =
        TransactionDraft(TransactionType.EXPENSE, day, amount, account.id, categoryId = f.food.id, rate = rate)

    private fun usdRule(account: Account, rate: ExchangeRate) = RecurringRuleDraft(
        TransactionType.EXPENSE, 1_000, account.id, null, f.food.id, RecurringPeriod.DAILY, CalendarDate(2027, 3, 1), "", rate = rate,
    )

    @Test
    fun step1AnAccountIsRefusedWithARateAboveTheLimitOnCreateAndOnChangeAndNothingIsStored() {
        assertEquals(tooLarge, errorOf {
            f.accounts.create("New USD", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = tenThousand)
        })
        assertEquals(tooLarge, errorOf {
            f.accounts.update(accUsd.id, accUsd.name, accUsd.initialBalance, initialRate = tenThousand)
        })

        assertEquals(emptyList(), f.accounts.list(includeArchived = true).filter { it.name == "New USD" })
        assertEquals(32_000_000L, f.accounts.get(accUsd.id)!!.initialRate!!.micros)
    }

    @Test
    fun step2ARecordIsRefusedWithARateAboveTheLimitOnExpenseTransferAndEditAndNothingIsStored() {
        val transfer = TransactionDraft(
            TransactionType.TRANSFER, day, 100_000, accTwd.id, toAccountId = accUsd.id, rate = tenThousand,
            amountIn = TwdConversion.fromTwd(100_000, Currency.USD, tenThousand),
        )

        assertEquals(tooLarge, errorOf { f.transactions.add(expense(accUsd, 1_000, tenThousand)) })
        assertEquals(tooLarge, errorOf { f.transactions.add(transfer) })
        assertEquals(tooLarge, errorOf { f.transactions.edit(storedRecord.id, expense(accUsd, 1_000, tenThousand)) })

        assertEquals(listOf(storedRecord.id), f.transactionRepo.getAll().map { it.id })
        assertEquals(32_000_000L, f.transactionRepo.get(storedRecord.id)!!.rate!!.micros)
    }

    @Test
    fun step3TheReproductionRateOf9000000000000IsRefusedNothingIsStoredAndThePagesStillLoad() {
        assertEquals(tooLarge, errorOf { f.transactions.add(expense(accUsd, 99_999_999_999, reproduction)) })

        assertEquals(listOf(storedRecord.id), f.transactionRepo.getAll().map { it.id })
        // The account list, totalAssets, and the overview load with a success result (no TwdValueOutOfRange):
        // Acc USD USD 990.00 x 32 = 31,680, Acc TWD 100,000, and the two accounts of the fixture 10,000 and 2,000.
        val state = list.load(showArchived = false)
        assertEquals(143_680L, f.balances.totalAssets())
        assertEquals(143_680L, f.balances.overview().totalAssets)
        assertEquals("NT$ 143,680", state.totalText)
        assertEquals("NT$ 143,680", home.load().totalText)
    }

    @Test
    fun step4ARuleIsRefusedWithARateAboveTheLimitOnCreateAndOnChangeAndNothingIsStored() {
        assertEquals(tooLarge, errorOf { f.recurring.create(usdRule(accUsd, tenThousand), f.today) })
        assertEquals(tooLarge, errorOf { f.recurring.update(storedRule.id, usdRule(accUsd, tenThousand), f.today) })

        assertEquals(listOf(storedRule.id), f.recurring.list().map { it.id })
        assertEquals(32_000_000L, f.recurring.get(storedRule.id)!!.rate!!.micros)
    }

    @Test
    fun step5TheLimitIsAcceptedByEveryCallAndEveryStoredItemReadsBackWithIt() {
        val account = f.accounts.create(
            "Limit USD", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = ExchangeRate.parse("9999.999999"),
        )
        val record = f.transactions.add(expense(account, 1_000, ExchangeRate.parse("9999.999999")))
        val rule = f.recurring.create(usdRule(account, ExchangeRate.parse("9999.999999")), f.today).rule
        f.transactions.edit(storedRecord.id, expense(accUsd, 1_000, ExchangeRate.parse("9999.999999")))
        f.recurring.update(storedRule.id, usdRule(accUsd, ExchangeRate.parse("9999.999999")), f.today)

        val rateIsLimit = "is 9999.999999 (9999999999 millionths)"
        assertEquals(9_999_999_999L, f.accounts.get(account.id)!!.initialRate!!.micros, "the initial rate of the new account $rateIsLimit")
        assertEquals(9_999_999_999L, f.transactionRepo.get(record.id)!!.rate!!.micros, "the rate of the new record $rateIsLimit")
        assertEquals(9_999_999_999L, f.recurring.get(rule.id)!!.rate!!.micros, "the rate of the new rule $rateIsLimit")
        assertEquals(9_999_999_999L, f.transactionRepo.get(storedRecord.id)!!.rate!!.micros, "the rate of the edited record $rateIsLimit")
        assertEquals(9_999_999_999L, f.recurring.get(storedRule.id)!!.rate!!.micros, "the rate of the changed rule $rateIsLimit")
        assertEquals("9999.999999", f.recurring.get(storedRule.id)!!.rate.toString())
        assertEquals(limit, f.transactionRepo.get(record.id)!!.rate)
    }

    /**
     * Case BOUND-001: the limit is exactly 9,999.999999 on both sides. The limit itself is saved (a limit one millionth
     * lower refuses it), and one millionth above it is refused (a limit of 10,000 accepts it). Each message names the
     * rate, so a failure of a lowered or raised limit shows the value.
     */
    @Test
    fun theLimitIsExactly9999point999999AcceptedAtTheLimitAndRefusedOneMillionthAbove() {
        val oneAbove = ExchangeRate.ofMicros(9_999_999_999L + 1)
        assertEquals(9_999_999_999L, ExchangeRate.MAX_MICROS, "the limit is 9999.999999 (9999999999 millionths)")
        assertEquals(9_999_999_999L, limit.micros, "the text 9999.999999 is 9999999999 millionths")

        // The limit is accepted by the account, the record, and the rule.
        val account = runCatching {
            f.accounts.create("Edge USD", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = limit)
        }.getOrElse { fail("an account with the rate 9999.999999 (9999999999 millionths) is refused: $it") }
        runCatching { f.transactions.add(expense(account, 1_000, limit)) }
            .getOrElse { fail("a record with the rate 9999.999999 (9999999999 millionths) is refused: $it") }
        runCatching { f.recurring.create(usdRule(account, limit), f.today) }
            .getOrElse { fail("a rule with the rate 9999.999999 (9999999999 millionths) is refused: $it") }

        // One millionth above the limit is refused.
        assertEquals(10_000_000_000L, oneAbove.micros, "one millionth above 9999.999999 is 10000.000000")
        assertEquals(tooLarge, errorOf { f.accounts.create("Edge 2", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = oneAbove) })
        assertEquals(tooLarge, errorOf { f.transactions.add(expense(accUsd, 1_000, oneAbove)) })
        assertEquals(tooLarge, errorOf { f.recurring.create(usdRule(accUsd, oneAbove), f.today) })
    }
}
