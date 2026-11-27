package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    private val service = AccountService(InMemoryAccountRepository())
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
        assertIs<AccountSaveOutcome.Saved>(model.create(form("9,999.999999")))
        assertEquals(9_999_999_999L, service.list().single().initialRate!!.micros)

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

        assertIs<AccountSaveOutcome.Saved>(model.update(created.id, form("9999.999999")))
        assertEquals(9_999_999_999L, service.get(created.id)!!.initialRate!!.micros)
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
        assertNull(m.view().rateError)
        assertTrue(m.view().canSave)
        assertIs<SaveOutcome.Saved>(f.save(m))
        assertEquals(9_999_999_999L, f.transactionRepo.get(saved.id)!!.rate!!.micros)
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
        assertNull(m.error(RecurringField.Rate))
        assertTrue(m.canSave)
        assertIs<RecurringSaveOutcome.Saved>(f.save(m))
        assertEquals(9_999_999_999L, f.storedRule().rate!!.micros)
    }
}

/** The result that the user must see: an account with the largest balance at the largest rate does not fail a page. */
class ExchangeRateLimitPagesTest {
    private val accountRepo = InMemoryAccountRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo)
    private val list = AccountListModel(accounts, BalanceService(accountRepo, transactionRepo))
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
}
