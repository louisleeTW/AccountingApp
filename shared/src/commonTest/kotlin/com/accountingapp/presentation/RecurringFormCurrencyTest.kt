package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.recurring.RecurringFixture
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The services of the rule form on in-memory storage, three foreign accounts, and a fake rate source. */
internal class RuleFormFixture {
    val fx = RecurringFixture()
    val usd: Account = fx.accounts.create(
        "美元", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
    )
    val usdSavings: Account = fx.accounts.create(
        "美元儲蓄", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("30"),
    )
    val jpy: Account = fx.accounts.create(
        "日圓", AccountType.CURRENT, 500_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.215"),
    )
    val start = CalendarDate(2027, 3, 1)

    var fetchAnswer: () -> RateFetchResult = { RateFetchResult.Success(rate("32.15")) }
    val fetchCalls = mutableListOf<Triple<Currency, CalendarDate, CalendarDate>>()

    fun rate(text: String) = ExchangeRate.parse(text)

    fun model(editId: String? = null) = RecurringFormModel(
        fx.recurring, fx.accounts, fx.categories, today = { fx.today }, editId = editId,
        fetchRate = { currency, date, asOf ->
            fetchCalls += Triple(currency, date, asOf)
            fetchAnswer()
        },
    )

    /** Enters the form and applies both reads, as the screen does. */
    fun opened(editId: String? = null): RecurringFormModel {
        val m = model(editId)
        m.open()
        if (editId != null) assertNull(m.finishRuleRead(m.readRule()))
        m.finishOptionsRead(m.readOptions())
        return m
    }

    /** An open add form of an expense on [account] with the other required fields filled; the amount is [amount]. */
    fun expenseOn(account: Account, amount: String = "30"): RecurringFormModel {
        val m = opened()
        m.selectAccount(account.id)
        m.selectCategory(fx.food.id)
        m.setAmount(amount)
        m.selectPeriod(RecurringPeriod.MONTHLY)
        m.selectStartDate(start)
        return m
    }

    /** An open add form of a transfer with both accounts chosen and the other required fields filled. */
    fun transferForm(from: Account, to: Account, amount: String = "3200"): RecurringFormModel {
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(from.id)
        m.selectToAccount(to.id)
        m.setAmount(amount)
        m.selectPeriod(RecurringPeriod.WEEKLY)
        m.selectStartDate(start)
        return m
    }

    /** One tap on 取得匯率 from the start to the result. */
    fun fetch(m: RecurringFormModel) = runTest {
        val request = assertNotNull(m.beginFetchRate())
        m.finishFetchRate(request, m.performFetchRate(request))
    }

    fun save(m: RecurringFormModel): RecurringSaveOutcome {
        val request = assertNotNull(m.beginSave())
        return m.finishSave(m.performSave(request))
    }

    fun storedRule(): RecurringRule = fx.recurring.list().single()
}

/** The currency fields of the rule form: amount, rate, amount in, 取得匯率, account changes, edit, and save. */
class RecurringFormCurrencyTest {
    private val f = RuleFormFixture()

    private fun RecurringFormModel.error(field: RecurringField): String? = view().errors[field]

    // ---- which fields show ----

    @Test
    fun aTwdExpenseShowsNoRateAndNoAmountIn() {
        val m = f.expenseOn(f.fx.bank)
        val view = m.view()

        assertFalse(view.showsRate)
        assertFalse(view.showsAmountIn)
        assertEquals("TWD", view.amountCurrencyCode)
        assertFalse(view.fetchRateEnabled)
        assertEquals("金額 *", view.amountLabel)
    }

    @Test
    fun aForeignExpenseShowsTheRateItsUnitAndTheCurrencyCodeOfTheAmount() {
        val view = f.expenseOn(f.usd).view()

        assertTrue(view.showsRate)
        assertFalse(view.showsAmountIn)
        assertEquals("USD", view.amountCurrencyCode)
        assertEquals("1 USD = ? 新台幣", view.rateUnitText)
        assertEquals("匯率 *", view.rateLabel)
        assertEquals("請輸入匯率", view.ratePlaceholder)
        assertEquals("取得匯率", view.fetchRateLabel)
        assertEquals("金額 *", view.amountLabel)
        assertEquals("請輸入金額", view.amountPlaceholder)
        assertTrue(view.fetchRateEnabled)
    }

    @Test
    fun aJpyIncomeShowsTheRateForJpy() {
        val m = f.opened()
        m.setType(TransactionType.INCOME)
        m.selectAccount(f.jpy.id)

        val view = m.view()

        assertTrue(view.showsRate)
        assertEquals("JPY", view.amountCurrencyCode)
        assertEquals("1 JPY = ? 新台幣", view.rateUnitText)
    }

    @Test
    fun beforeAnAccountIsChosenNoRateAndNoCurrencyCodeShow() {
        val view = f.opened().view()

        assertFalse(view.showsRate)
        assertFalse(view.showsAmountIn)
        assertNull(view.amountCurrencyCode)
        assertFalse(view.fetchRateEnabled)
    }

    @Test
    fun aTransferFromTwdToAForeignAccountShowsOutAmountRateAndAmountInInTheForeignCurrency() {
        val view = f.transferForm(f.fx.bank, f.usd).view()

        assertTrue(view.showsRate)
        assertTrue(view.showsAmountIn)
        assertEquals("轉出金額 *", view.amountLabel)
        assertEquals("轉入金額 *", view.amountInLabel)
        assertEquals("請輸入轉入金額", view.amountInPlaceholder)
        assertEquals("TWD", view.amountCurrencyCode)
        assertEquals("USD", view.amountInCurrencyCode)
        assertEquals("1 USD = ? 新台幣", view.rateUnitText)
    }

    @Test
    fun aTransferFromAForeignAccountToTwdShowsTheCurrencyCodeOfTheSourceBesideTheOutAmount() {
        val view = f.transferForm(f.jpy, f.fx.bank).view()

        assertTrue(view.showsRate)
        assertTrue(view.showsAmountIn)
        assertEquals("轉出金額 *", view.amountLabel)
        assertEquals("JPY", view.amountCurrencyCode)
        assertEquals("TWD", view.amountInCurrencyCode)
        assertEquals("1 JPY = ? 新台幣", view.rateUnitText)
    }

    @Test
    fun aTransferInOneCurrencyShowsNeitherTheRateNorTheAmountIn() {
        listOf(f.fx.bank to f.fx.cash, f.usd to f.usdSavings).forEach { (from, to) ->
            val view = f.transferForm(from, to).view()

            assertFalse(view.showsRate, from.name)
            assertFalse(view.showsAmountIn, from.name)
            assertEquals("金額 *", view.amountLabel, from.name)
            assertFalse(view.fetchRateEnabled, from.name)
        }
    }

    @Test
    fun aTransferBetweenTwoDifferentForeignCurrenciesShowsTheUnsupportedMessageAndNoRate() {
        val m = f.transferForm(f.usd, f.jpy)
        val view = m.view()

        assertFalse(view.showsRate)
        assertFalse(view.showsAmountIn)
        assertEquals("不支援兩種不同外幣之間的轉帳。", m.error(RecurringField.ToAccount))
        assertFalse(m.canSave)
        assertNull(m.beginSave())
    }

    @Test
    fun theUnsupportedMessageGoesAwayWhenTheTargetIsChangedToAnAccountOfTheSameCurrency() {
        val m = f.transferForm(f.usd, f.jpy)

        m.selectToAccount(f.usdSavings.id)

        assertNull(m.error(RecurringField.ToAccount))
        assertFalse(m.view().showsRate)
        assertTrue(m.canSave)
    }

    // ---- 金額 messages by currency ----

    @Test
    fun aTwdAccountTakesWholeAmountsFrom1To999999999() {
        val m = f.expenseOn(f.fx.bank)

        listOf("0", "-5", "1.5", "abc").forEach { text ->
            m.setAmount(text)
            assertEquals("金額須為大於 0 的整數。", m.error(RecurringField.Amount), text)
        }
        listOf("1000000000", "99999999999999999999").forEach { text ->
            m.setAmount(text)
            assertEquals("金額不可超過 999,999,999。", m.error(RecurringField.Amount), text)
        }
        listOf("1", "999999999", "999,999,999").forEach { text ->
            m.setAmount(text)
            assertNull(m.error(RecurringField.Amount), text)
        }
    }

    @Test
    fun aJpyAccountTakesWholeAmountsLikeTwd() {
        val m = f.expenseOn(f.jpy)

        listOf("0", "1200.5", "x").forEach { text ->
            m.setAmount(text)
            assertEquals("金額須為大於 0 的整數。", m.error(RecurringField.Amount), text)
        }
        m.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999。", m.error(RecurringField.Amount))
        m.setAmount("12,000")
        assertNull(m.error(RecurringField.Amount))
    }

    @Test
    fun aUsdAccountTakesAmountsFrom0point01To999999999point99WithAtMostTwoDecimals() {
        val m = f.expenseOn(f.usd)

        listOf("0", "0.00", "0.001", "30.123", "-1", "abc").forEach { text ->
            m.setAmount(text)
            assertEquals("金額須為大於 0 的數字，最多 2 位小數。", m.error(RecurringField.Amount), text)
        }
        listOf("1000000000", "1000000000.00", "999999999.995").forEach { text ->
            m.setAmount(text)
            assertNotNull(m.error(RecurringField.Amount), text)
        }
        m.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999.99。", m.error(RecurringField.Amount))
        listOf("0.01", "30", "30.5", "999999999.99", "1,234.56").forEach { text ->
            m.setAmount(text)
            assertNull(m.error(RecurringField.Amount), text)
        }
    }

    @Test
    fun theFormatIsCheckedBeforeTheRangeForAUsdAmount() {
        val m = f.expenseOn(f.usd)

        m.setAmount("1000000000.123")

        assertEquals("金額須為大於 0 的數字，最多 2 位小數。", m.error(RecurringField.Amount))
    }

    @Test
    fun withNoAccountTheDecimalPlacesOfTheAmountAreNotChecked() {
        val m = f.opened()

        m.setAmount("1.5")
        assertNull(m.error(RecurringField.Amount))
        m.setAmount("30.123")
        assertNull(m.error(RecurringField.Amount))
        m.setAmount("0")
        assertEquals("金額須為大於 0 的整數。", m.error(RecurringField.Amount))
        m.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999。", m.error(RecurringField.Amount))
    }

    @Test
    fun theAmountIsCheckedAgainByTheCurrencyOfTheNewAccount() {
        val m = f.expenseOn(f.usd, amount = "30.12")
        assertNull(m.error(RecurringField.Amount))

        m.selectAccount(f.fx.bank.id)

        assertEquals("金額須為大於 0 的整數。", m.error(RecurringField.Amount))
        assertEquals("30.12", m.state.form.amountText)
        m.selectAccount(f.usd.id)
        assertNull(m.error(RecurringField.Amount))
    }

    @Test
    fun theOutAmountOfATransferFollowsTheCurrencyOfTheSourceAccount() {
        val fromUsd = f.transferForm(f.usd, f.fx.bank, amount = "100.123")
        assertEquals("金額須為大於 0 的數字，最多 2 位小數。", fromUsd.error(RecurringField.Amount))

        val fromTwd = f.transferForm(f.fx.bank, f.usd, amount = "3200.5")
        assertEquals("金額須為大於 0 的整數。", fromTwd.error(RecurringField.Amount))
    }

    @Test
    fun anEmptyAmountHoldsItsRequiredMessageAndShowsItOnlyAfterTheUserEditedTheField() {
        val m = f.opened()

        assertEquals("請輸入金額。", m.check.messages[RecurringField.Amount])
        assertNull(m.error(RecurringField.Amount))
        m.setAmount("5")
        m.setAmount("")
        assertEquals("請輸入金額。", m.error(RecurringField.Amount))
        assertTrue(RecurringField.Amount in m.check.missing)
    }

    // ---- 匯率 messages ----

    @Test
    fun anEmptyRateHoldsItsRequiredMessageAndShowsItOnlyAfterTheUserEditedTheField() {
        val m = f.expenseOn(f.usd)

        assertEquals("請輸入匯率。", m.check.messages[RecurringField.Rate])
        assertTrue(RecurringField.Rate in m.check.missing)
        assertNull(m.error(RecurringField.Rate))
        assertFalse(m.canSave)
        m.setRate("32")
        m.setRate("")
        assertEquals("請輸入匯率。", m.error(RecurringField.Rate))
    }

    @Test
    fun eachRateMessageShowsForItsConditionForUsdJpyAndAnIncome() {
        val usd = f.expenseOn(f.usd)
        val jpy = f.expenseOn(f.jpy)
        val income = f.opened().also {
            it.setType(TransactionType.INCOME)
            it.selectAccount(f.usd.id)
        }

        listOf(usd, jpy, income).forEach { m ->
            listOf("0", "0.0000001", "-1", "abc", "1.1234567").forEach { text ->
                m.setRate(text)
                assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.error(RecurringField.Rate), text)
                assertFalse(m.canSave)
            }
            listOf("0.000001", "32", "32.123456", "1,000.5").forEach { text ->
                m.setRate(text)
                assertNull(m.error(RecurringField.Rate), text)
            }
        }
        assertTrue(usd.canSave)
        assertTrue(jpy.canSave)
    }

    @Test
    fun aRateAboveTheLargestAcceptedRateGivesTheRateMessage() {
        val m = f.expenseOn(f.usd)

        m.setRate("9000000000001")
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.error(RecurringField.Rate))
        m.setRate("9000000000000")
        assertNull(m.error(RecurringField.Rate))
    }

    @Test
    fun aTwdRuleHasNoRateMessageAndSavesWithoutARate() {
        val m = f.expenseOn(f.fx.bank, amount = "300")

        assertNull(m.check.messages[RecurringField.Rate])
        assertTrue(m.canSave)
    }

    // ---- 轉入金額 ----

    @Test
    fun anEmptyAmountInHoldsItsRequiredMessageAndShowsItOnlyAfterTheUserEditedTheField() {
        val m = f.transferForm(f.fx.bank, f.usd)

        assertEquals("請輸入轉入金額。", m.check.messages[RecurringField.AmountIn])
        assertTrue(RecurringField.AmountIn in m.check.missing)
        assertNull(m.error(RecurringField.AmountIn))
        assertFalse(m.canSave)
        m.setAmountIn("5")
        m.setAmountIn("")
        assertEquals("請輸入轉入金額。", m.error(RecurringField.AmountIn))
    }

    @Test
    fun eachAmountInMessageShowsForItsConditionForTwdJpyAndUsdTargets() {
        val toUsd = f.transferForm(f.fx.bank, f.usd)
        val toJpy = f.transferForm(f.fx.bank, f.jpy)
        val toTwd = f.transferForm(f.usd, f.fx.bank, amount = "100")

        toUsd.setRate("32")
        listOf("0", "100.123", "-1", "abc").forEach { text ->
            toUsd.setAmountIn(text)
            assertEquals("轉入金額須為大於 0 的數字，最多 2 位小數。", toUsd.error(RecurringField.AmountIn), text)
        }
        toUsd.setAmountIn("1000000000.00")
        assertEquals("轉入金額不可超過 999,999,999.99。", toUsd.error(RecurringField.AmountIn))
        toUsd.setAmountIn("0.01")
        assertNull(toUsd.error(RecurringField.AmountIn))

        toJpy.setRate("0.215")
        listOf("0", "640.5", "abc").forEach { text ->
            toJpy.setAmountIn(text)
            assertEquals("轉入金額須為大於 0 的整數。", toJpy.error(RecurringField.AmountIn), text)
        }
        toJpy.setAmountIn("1000000000")
        assertEquals("轉入金額不可超過 999,999,999。", toJpy.error(RecurringField.AmountIn))
        toJpy.setAmountIn("999999999")
        assertNull(toJpy.error(RecurringField.AmountIn))

        toTwd.setRate("32")
        toTwd.setAmountIn("3200.5")
        assertEquals("轉入金額須為大於 0 的整數。", toTwd.error(RecurringField.AmountIn))
        toTwd.setAmountIn("1000000000")
        assertEquals("轉入金額不可超過 999,999,999。", toTwd.error(RecurringField.AmountIn))
        toTwd.setAmountIn("3,200")
        assertNull(toTwd.error(RecurringField.AmountIn))
    }

    @Test
    fun theAmountInIsCalculatedFromTheOutAmountAndTheRate() {
        val toUsd = f.transferForm(f.fx.bank, f.usd, amount = "3215")
        toUsd.setRate("32.15")
        assertEquals("100.00", toUsd.state.form.amountInText)

        val fromUsd = f.transferForm(f.usd, f.fx.bank, amount = "100")
        fromUsd.setRate("32.15")
        assertEquals("3215", fromUsd.state.form.amountInText)

        val toJpy = f.transferForm(f.fx.bank, f.jpy, amount = "138")
        toJpy.setRate("0.215")
        assertEquals("642", toJpy.state.form.amountInText)
    }

    @Test
    fun theAmountInIsCalculatedAgainWhenTheOutAmountOrTheRateChanges() {
        val m = f.transferForm(f.fx.bank, f.usd, amount = "3200")
        m.setRate("32")
        assertEquals("100.00", m.state.form.amountInText)

        m.setAmount("6400")
        assertEquals("200.00", m.state.form.amountInText)
        m.setRate("40")
        assertEquals("160.00", m.state.form.amountInText)
    }

    @Test
    fun theRateIsCalculatedAgainWhenTheAmountInChangesAndBothAmountsAreValid() {
        val m = f.transferForm(f.fx.bank, f.usd, amount = "3215")
        m.setRate("32.15")

        m.setAmountIn("99.50")

        assertEquals("32.311558", m.state.form.rateText)
        assertEquals("99.50", m.state.form.amountInText)
    }

    @Test
    fun theRateStaysWhenTheAmountInIsNotValidOrTheOutAmountIsNotValid() {
        val m = f.transferForm(f.fx.bank, f.usd, amount = "3215")
        m.setRate("32.15")

        m.setAmountIn("abc")
        assertEquals("32.15", m.state.form.rateText)
        m.setAmountIn("100")
        m.setAmount("")
        m.setAmountIn("50")
        assertEquals("32.15", m.state.form.rateText)
    }

    @Test
    fun anOutAmountThatIsNotValidLeavesTheAmountInAsItWas() {
        val m = f.transferForm(f.fx.bank, f.usd, amount = "3200")
        m.setRate("32")

        m.setAmount("3200.5")

        assertEquals("100.00", m.state.form.amountInText)
    }

    // ---- the type and the accounts ----

    @Test
    fun theTypeSwitchClearsTheAccountsTheCategoryTheRateAndTheAmountIn() {
        val m = f.transferForm(f.fx.bank, f.usd)
        m.setRate("32")
        assertEquals("100.00", m.state.form.amountInText)

        m.setType(TransactionType.EXPENSE)

        val form = m.state.form
        assertEquals(listOf(null, null, null), listOf(form.accountId, form.toAccountId, form.categoryId))
        assertEquals(listOf("", "", false), listOf(form.rateText, form.amountInText, form.amountInOverflow))
        assertEquals("3200", form.amountText)
        assertFalse(m.view().showsRate)
    }

    @Test
    fun theTypeSwitchOfAnExpenseWithARateClearsTheRate() {
        val m = f.expenseOn(f.usd)
        m.setRate("32")
        m.selectCategory(f.fx.food.id)

        m.setType(TransactionType.INCOME)

        assertEquals("", m.state.form.rateText)
        assertNull(m.state.form.accountId)
        assertNull(m.state.form.categoryId)
    }

    @Test
    fun anotherAccountOfTheSameForeignCurrencyKeepsTheRate() {
        val m = f.expenseOn(f.usd)
        m.setRate("32")

        m.selectAccount(f.usdSavings.id)

        assertEquals("32", m.state.form.rateText)
    }

    @Test
    fun anAccountOfAnotherForeignCurrencyClearsTheRateAndKeepsTheEnteredAmountWithoutConverting() {
        val m = f.expenseOn(f.usd, amount = "30.5")
        m.setRate("32")

        m.selectAccount(f.jpy.id)

        assertEquals("", m.state.form.rateText)
        assertEquals("30.5", m.state.form.amountText)
    }

    @Test
    fun aTwdAccountHidesTheRateAndClearsIt() {
        val m = f.expenseOn(f.usd)
        m.setRate("32")

        m.selectAccount(f.fx.bank.id)

        assertEquals("", m.state.form.rateText)
        assertFalse(m.view().showsRate)
    }

    @Test
    fun aTransferKeepsRateAndAmountInOnlyForAnotherAccountOfTheSameForeignCurrency() {
        val m = f.transferForm(f.fx.bank, f.usd)
        m.setRate("32")

        m.selectToAccount(f.usdSavings.id)
        assertEquals(listOf("32", "100.00"), listOf(m.state.form.rateText, m.state.form.amountInText))

        m.selectToAccount(f.jpy.id)
        assertEquals(listOf("", ""), listOf(m.state.form.rateText, m.state.form.amountInText))
    }

    @Test
    fun aTransferThatBecomesOneCurrencyOrTwoForeignCurrenciesClearsRateAndAmountIn() {
        val toTwd = f.transferForm(f.fx.bank, f.usd)
        toTwd.setRate("32")
        toTwd.selectToAccount(f.fx.cash.id)
        assertEquals(listOf("", ""), listOf(toTwd.state.form.rateText, toTwd.state.form.amountInText))
        assertFalse(toTwd.view().showsAmountIn)

        val twoForeign = f.transferForm(f.fx.bank, f.usd)
        twoForeign.setRate("32")
        twoForeign.selectAccount(f.jpy.id)
        assertEquals(listOf("", ""), listOf(twoForeign.state.form.rateText, twoForeign.state.form.amountInText))

        val sameForeign = f.transferForm(f.fx.bank, f.usd)
        sameForeign.setRate("32")
        sameForeign.selectAccount(f.usdSavings.id)
        assertEquals(listOf("", ""), listOf(sameForeign.state.form.rateText, sameForeign.state.form.amountInText))
    }

    @Test
    fun aSourceAccountThatBecomesTheTargetClearsTheTargetAndTheCrossFields() {
        val m = f.transferForm(f.fx.bank, f.usd)
        m.setRate("32")

        m.selectAccount(f.usd.id)

        assertNull(m.state.form.toAccountId)
        assertEquals(listOf("", ""), listOf(m.state.form.rateText, m.state.form.amountInText))
    }

    // ---- 取得匯率 ----

    @Test
    fun aTapAsksForTheCurrencyOfTheRateFieldWithTodaysDateAsTheDateAndAsToday() {
        f.fx.today = CalendarDate(2027, 2, 20)
        val m = f.expenseOn(f.usd)
        m.selectStartDate(CalendarDate(2027, 9, 9))

        f.fetch(m)

        assertEquals(listOf(Triple(Currency.USD, CalendarDate(2027, 2, 20), CalendarDate(2027, 2, 20))), f.fetchCalls)
    }

    @Test
    fun aTransferAsksForTheForeignCurrencyOfEitherSide() {
        f.fetch(f.transferForm(f.fx.bank, f.jpy))
        f.fetch(f.transferForm(f.usd, f.fx.bank))

        assertEquals(listOf(Currency.JPY, Currency.USD), f.fetchCalls.map { it.first })
    }

    @Test
    fun aFetchedRateReplacesTheOldRateWithoutAMessage() {
        val m = f.expenseOn(f.usd)
        m.setRate("30")
        f.fetchAnswer = { RateFetchResult.Success(f.rate("32.15")) }

        f.fetch(m)

        assertEquals("32.15", m.state.form.rateText)
        assertNull(m.view().fetchError)
        assertNull(m.error(RecurringField.Rate))
        assertTrue(m.canSave)
    }

    @Test
    fun aFetchedRateKeepsItsSixDecimals() {
        val m = f.expenseOn(f.usd)
        f.fetchAnswer = { RateFetchResult.Success(f.rate("32.311558")) }

        f.fetch(m)

        assertEquals("32.311558", m.state.form.rateText)
    }

    @Test
    fun aFetchedRateOfATransferCalculatesTheAmountIn() {
        val m = f.transferForm(f.fx.bank, f.usd, amount = "3215")
        f.fetchAnswer = { RateFetchResult.Success(f.rate("32.15")) }

        f.fetch(m)

        assertEquals(listOf("32.15", "100.00"), listOf(m.state.form.rateText, m.state.form.amountInText))
    }

    @Test
    fun noConnectionKeepsTheRateAndShowsTheNoNetworkMessage() {
        val m = f.expenseOn(f.usd)
        m.setRate("30")
        f.fetchAnswer = { RateFetchResult.NoNetwork }

        f.fetch(m)

        assertEquals("取得匯率失敗，請檢查網路連線後重試，或手動輸入匯率。", m.view().fetchError)
        assertEquals("30", m.state.form.rateText)
        assertTrue(m.view().fetchRateEnabled)
    }

    @Test
    fun aServiceFailureKeepsTheRateAndShowsTheServiceMessage() {
        val m = f.expenseOn(f.usd)
        m.setRate("30")
        f.fetchAnswer = { RateFetchResult.ServiceFailure }

        f.fetch(m)

        assertEquals("取得匯率失敗，請稍後重試，或手動輸入匯率。", m.view().fetchError)
        assertEquals("30", m.state.form.rateText)
    }

    @Test
    fun noRateForTodayNamesTheCodeAndTodaysDateInYyyySlashMmSlashDd() {
        f.fx.today = CalendarDate(2027, 2, 5)
        val m = f.expenseOn(f.jpy)
        m.setRate("0.2")
        f.fetchAnswer = { RateFetchResult.NoRateForDate }

        f.fetch(m)

        assertEquals("查無 JPY 於 2027/02/05 的匯率，請手動輸入匯率。", m.view().fetchError)
        assertEquals("0.2", m.state.form.rateText)
    }

    @Test
    fun theMessageOfATransferNamesTheForeignCurrencyAndTodaysDate() {
        val m = f.transferForm(f.usd, f.fx.bank)
        f.fetchAnswer = { RateFetchResult.NoRateForDate }

        f.fetch(m)

        assertEquals("查無 USD 於 2027/02/20 的匯率，請手動輸入匯率。", m.view().fetchError)
    }

    @Test
    fun whileTheRequestRunsTheButtonLoadsAndTheAccountFieldsAndSaveAreOff() = runTest {
        val m = f.expenseOn(f.usd)
        m.setRate("32")
        assertTrue(m.canSave)
        assertTrue(m.view().accountFieldEnabled)

        val request = assertNotNull(m.beginFetchRate())
        val during = m.view()

        assertTrue(during.fetchingRate)
        assertFalse(during.fetchRateEnabled)
        assertFalse(during.accountFieldEnabled)
        assertFalse(during.canSave)
        assertNull(m.beginSave())
        assertNull(m.beginFetchRate())

        m.finishFetchRate(request, m.performFetchRate(request))
        val after = m.view()
        assertFalse(after.fetchingRate)
        assertTrue(after.fetchRateEnabled)
        assertTrue(after.accountFieldEnabled)
        assertTrue(after.canSave)
    }

    @Test
    fun theAccountFieldsTakeNoChoiceWhileTheRequestRuns() = runTest {
        val m = f.transferForm(f.fx.bank, f.usd)
        val request = assertNotNull(m.beginFetchRate())

        m.selectAccount(f.fx.cash.id)
        m.selectToAccount(f.jpy.id)

        assertEquals(listOf(f.fx.bank.id, f.usd.id), listOf(m.state.form.accountId, m.state.form.toAccountId))
        m.finishFetchRate(request, RateFetchResult.NoNetwork)
    }

    @Test
    fun aTapTakesNothingWhenNoRateFieldShowsOrASaveRunsOrADialogIsOpen() {
        assertNull(f.expenseOn(f.fx.bank).beginFetchRate())
        assertNull(f.opened().beginFetchRate())
        assertNull(f.transferForm(f.fx.bank, f.fx.cash).beginFetchRate())
        assertNull(f.transferForm(f.usd, f.jpy).beginFetchRate())

        val saving = f.expenseOn(f.usd)
        saving.setRate("32")
        assertNotNull(saving.beginSave())
        assertNull(saving.beginFetchRate())
        assertFalse(saving.view().fetchRateEnabled)

        val dialog = f.expenseOn(f.usd)
        dialog.setRate("32")
        dialog.selectAccount(f.usdSavings.id)
        dialog.setAmount("31")
        assertEquals(FormCancelResult.ShowDiscardDialog, dialog.tapCancel())
        assertNull(dialog.beginFetchRate())
        assertTrue(f.fetchCalls.isEmpty())
    }

    @Test
    fun aResultForAFormThatNoLongerAsksForThatCurrencyChangesNothing() = runTest {
        val m = f.expenseOn(f.usd)
        val request = assertNotNull(m.beginFetchRate())
        m.setType(TransactionType.INCOME)
        m.selectAccount(f.fx.bank.id)

        m.finishFetchRate(request, RateFetchResult.Success(f.rate("40")))

        assertEquals("", m.state.form.rateText)
        assertNull(m.view().fetchError)
        assertFalse(m.view().fetchingRate)
    }

    @Test
    fun theFetchMessageGoesAwayAtTheNextEditOrFetch() {
        val m = f.expenseOn(f.usd)
        f.fetchAnswer = { RateFetchResult.ServiceFailure }
        f.fetch(m)
        assertNotNull(m.view().fetchError)

        m.setRate("32")
        assertNull(m.view().fetchError)

        f.fetch(m)
        assertNotNull(m.view().fetchError)
        f.fetchAnswer = { RateFetchResult.Success(f.rate("33")) }
        f.fetch(m)
        assertNull(m.view().fetchError)
    }

    @Test
    fun aSourceThatThrowsGivesAServiceFailureAndACancellationPassesOn() = runTest {
        val m = f.expenseOn(f.usd)
        f.fetchAnswer = { throw IllegalStateException("boom") }
        val request = assertNotNull(m.beginFetchRate())

        assertEquals(RateFetchResult.ServiceFailure, m.performFetchRate(request))

        f.fetchAnswer = { throw CancellationException("cancelled") }
        assertFailsWith<CancellationException> { m.performFetchRate(request) }
        m.finishFetchRate(request, RateFetchResult.ServiceFailure)
    }

    @Test
    fun aFetchedRateAboveTheLargestRateOfTheFieldShowsWithTheRateMessageAndSaveStaysOff() {
        val m = f.expenseOn(f.usd)
        val huge = ExchangeRate.ofMicros(Long.MAX_VALUE)
        f.fetchAnswer = { RateFetchResult.Success(huge) }

        f.fetch(m)

        assertEquals(huge.toString(), m.state.form.rateText)
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.error(RecurringField.Rate))
        assertFalse(m.canSave)
        assertNull(m.beginSave())
    }

    @Test
    fun aFetchedRateAboveTheFieldLimitInATransferLeavesTheAmountInAsItWas() {
        val m = f.transferForm(f.fx.bank, f.usd, amount = "3200")
        m.setRate("32")
        val huge = ExchangeRate.ofMicros(Long.MAX_VALUE)
        f.fetchAnswer = { RateFetchResult.Success(huge) }

        f.fetch(m)

        assertEquals(huge.toString(), m.state.form.rateText)
        assertEquals("100.00", m.state.form.amountInText)
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.error(RecurringField.Rate))
        assertFalse(m.canSave)
    }

    @Test
    fun aFetchedRateOfTheLargestAcceptedValueAndOfOneMillionthShowsAsIs() {
        val m = f.expenseOn(f.usd)

        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(1)) }
        f.fetch(m)
        assertEquals("0.000001", m.state.form.rateText)
        assertNull(m.error(RecurringField.Rate))

        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(9_000_000_000_000_000_000L)) }
        f.fetch(m)
        assertEquals("9000000000000.00", m.state.form.rateText)
        assertNull(m.error(RecurringField.Rate))
    }

    // ---- save ----

    @Test
    fun aUsdExpenseSavesTheAmountInCentsAndTheRate() {
        val m = f.expenseOn(f.usd, amount = "12.50")
        m.setRate("31.5")

        val outcome = f.save(m)

        assertIs<RecurringSaveOutcome.Saved>(outcome)
        val rule = f.storedRule()
        assertEquals(Triple(1_250L, f.rate("31.5"), null), Triple(rule.amount, rule.rate, rule.amountIn))
        assertEquals(f.usd.id, rule.accountId)
    }

    @Test
    fun aFetchedRateIsSavedWithTheRuleAndTheGeneratedRecordsCopyIt() {
        f.fx.today = f.start
        val m = f.expenseOn(f.usd, amount = "12.50")
        f.fetchAnswer = { RateFetchResult.Success(f.rate("31.5")) }
        f.fetch(m)

        val outcome = f.save(m)

        assertEquals(
            RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則，並產生 1 筆紀錄。"),
            outcome,
        )
        val record = f.fx.records().single()
        assertEquals(Pair(1_250L, f.rate("31.5")), Pair(record.amount, record.rate))
    }

    @Test
    fun aTransferFromTwdToUsdSavesTheAmountOutTheRateAndTheAmountIn() {
        val m = f.transferForm(f.fx.bank, f.usd)
        m.setRate("32")

        assertIs<RecurringSaveOutcome.Saved>(f.save(m))

        val rule = f.storedRule()
        assertEquals(Triple(3_200L, f.rate("32"), 10_000L), Triple(rule.amount, rule.rate, rule.amountIn))
    }

    @Test
    fun aTransferFromJpyToTwdSavesTheWholeYenAndTheAmountInTwd() {
        val m = f.transferForm(f.jpy, f.fx.bank, amount = "10000")
        m.setRate("0.215")

        assertIs<RecurringSaveOutcome.Saved>(f.save(m))

        val rule = f.storedRule()
        assertEquals(Triple(10_000L, f.rate("0.215"), 2_150L), Triple(rule.amount, rule.rate, rule.amountIn))
    }

    @Test
    fun aTransferInOneForeignCurrencySavesTheAmountOnly() {
        val m = f.transferForm(f.usd, f.usdSavings, amount = "25.50")

        assertIs<RecurringSaveOutcome.Saved>(f.save(m))

        val rule = f.storedRule()
        assertEquals(Triple(2_550L, null, null), Triple(rule.amount, rule.rate, rule.amountIn))
    }

    @Test
    fun aTwdRuleSavesNoRateAndNoAmountIn() {
        val m = f.expenseOn(f.fx.bank, amount = "300")

        assertIs<RecurringSaveOutcome.Saved>(f.save(m))

        val rule = f.storedRule()
        assertEquals(Triple(300L, null, null), Triple(rule.amount, rule.rate, rule.amountIn))
    }

    @Test
    fun aTransferThatChangedBackToOneCurrencyDoesNotSaveTheOldRate() {
        val m = f.transferForm(f.fx.bank, f.usd)
        m.setRate("32")
        m.selectToAccount(f.fx.cash.id)

        assertIs<RecurringSaveOutcome.Saved>(f.save(m))

        val rule = f.storedRule()
        assertEquals(listOf(null, null), listOf(rule.rate, rule.amountIn))
    }

    @Test
    fun aRuleWithoutItsRateOrAmountInCannotBeSaved() {
        val noRate = f.expenseOn(f.usd)
        assertFalse(noRate.canSave)
        assertNull(noRate.beginSave())

        val noAmountIn = f.transferForm(f.fx.bank, f.usd)
        noAmountIn.setRate("32")
        noAmountIn.setAmountIn("")
        assertFalse(noAmountIn.canSave)
        assertNull(noAmountIn.beginSave())
    }

    @Test
    fun aTwdValueThatDoesNotFitIn64BitsBlocksSaveWithoutAMessageOrAnException() {
        val m = f.expenseOn(f.usd, amount = "999999999.99")

        m.setRate("9000000000000")

        assertNull(m.error(RecurringField.Amount))
        assertNull(m.error(RecurringField.Rate))
        assertTrue(m.check.valueOutOfRange)
        assertFalse(m.canSave)
        assertNull(m.beginSave())
    }

    @Test
    fun anAmountInEditedAfterTheRateRecalculatesTheRateSoTheRuleSaves() {
        val m = f.transferForm(f.fx.bank, f.usd, amount = "3200")
        m.setRate("32")
        m.setAmountIn("90")
        // The form makes the two amounts and the rate agree: 90 gives a new rate, so the service accepts the save.
        assertEquals("35.555556", m.state.form.rateText)
        assertIs<RecurringSaveOutcome.Saved>(f.save(m))
    }

    // ---- edit ----

    private fun storedUsdRule(): RecurringRule = f.fx.recurring.create(
        RecurringRuleDraft(
            TransactionType.EXPENSE, 1_250, f.usd.id, null, f.fx.food.id, RecurringPeriod.MONTHLY, f.start, "午餐",
            rate = f.rate("31.5"),
        ),
        f.fx.today,
    ).rule

    private fun storedTransferRule(): RecurringRule = f.fx.recurring.create(
        RecurringRuleDraft(
            TransactionType.TRANSFER, 3_200, f.fx.bank.id, f.usd.id, null, RecurringPeriod.WEEKLY, f.start,
            rate = f.rate("32"), amountIn = 10_000,
        ),
        f.fx.today,
    ).rule

    @Test
    fun editShowsTheStoredAmountInTheCurrencyOfTheAccountAndTheStoredRate() {
        val rule = storedUsdRule()
        val m = f.model(rule.id)
        m.open()

        assertNull(m.finishRuleRead(m.readRule()))

        // Before the options are read the form already holds the stored values in their currency.
        assertEquals(listOf("12.50", "31.50"), listOf(m.state.form.amountText, m.state.form.rateText))
        m.finishOptionsRead(m.readOptions())
        assertTrue(m.view().showsRate)
        assertEquals("USD", m.view().amountCurrencyCode)
        assertNull(m.error(RecurringField.Amount))
        assertNull(m.error(RecurringField.Rate))
        assertTrue(m.canSave)
    }

    @Test
    fun editShowsTheStoredOutAmountTheRateAndTheAmountInOfATransfer() {
        val rule = storedTransferRule()

        val m = f.opened(rule.id)

        val form = m.state.form
        assertEquals(listOf("3200", "32.00", "100.00"), listOf(form.amountText, form.rateText, form.amountInText))
        assertTrue(m.view().showsAmountIn)
        assertEquals("USD", m.view().amountInCurrencyCode)
        assertTrue(m.canSave)
    }

    @Test
    fun anEditOfAUsdToTwdTransferShowsTheAmountInTwdWithoutDecimals() {
        val rule = f.fx.recurring.create(
            RecurringRuleDraft(
                TransactionType.TRANSFER, 10_000, f.usd.id, f.fx.bank.id, null, RecurringPeriod.WEEKLY, f.start,
                rate = f.rate("32"), amountIn = 3_200,
            ),
            f.fx.today,
        ).rule

        val form = f.opened(rule.id).state.form

        assertEquals(listOf("100.00", "32.00", "3200"), listOf(form.amountText, form.rateText, form.amountInText))
    }

    @Test
    fun saveOfAnEditUpdatesTheAmountAndTheRateOfTheRule() {
        val rule = storedUsdRule()
        val m = f.opened(rule.id)
        m.setAmount("20")
        m.setRate("30.25")

        val outcome = f.save(m)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), outcome)
        val updated = f.storedRule()
        assertEquals(Pair(2_000L, f.rate("30.25")), Pair(updated.amount, updated.rate))
    }

    @Test
    fun anEditThatMovesTheRuleToATwdAccountClearsTheRateAndSavesATwdRule() {
        val rule = storedUsdRule()
        val m = f.opened(rule.id)

        m.selectAccount(f.fx.bank.id)

        assertEquals("", m.state.form.rateText)
        assertFalse(m.view().showsRate)
        m.setAmount("300")
        assertIs<RecurringSaveOutcome.Saved>(f.save(m))
        val updated = f.storedRule()
        assertEquals(Triple(300L, null, null), Triple(updated.amount, updated.rate, updated.amountIn))
    }

    @Test
    fun anEditedRateMakesTheFormChangedAndAnUntouchedEditFormLeavesAtOnce() {
        val rule = storedUsdRule()
        val untouched = f.opened(rule.id)
        assertEquals(FormCancelResult.Leave, untouched.tapCancel())

        val edited = f.opened(rule.id)
        edited.setRate("32")
        assertEquals(FormCancelResult.ShowDiscardDialog, edited.tapCancel())
    }

    @Test
    fun aRuleOfStage2OpensForEditAsATwdRule() {
        val old = RecurringRule(
            id = "rule-old", type = TransactionType.EXPENSE, amount = 60, accountId = f.fx.bank.id, categoryId = f.fx.food.id,
            period = RecurringPeriod.MONTHLY, startDate = f.start, note = "房租", createdOrder = 1, anchorDate = f.start,
        )
        f.fx.ruleRepo.save(old)

        val m = f.opened("rule-old")

        assertEquals(listOf("60", ""), listOf(m.state.form.amountText, m.state.form.rateText))
        assertFalse(m.view().showsRate)
        assertTrue(m.canSave)
    }
}

/** The amount column of the rule list: TWD with `NT$`, a foreign amount with its code, and `轉出金額 → 轉入金額` for a TWD-foreign transfer. */
class RecurringListCurrencyTest {
    private val f = RuleFormFixture()

    private fun draft(
        type: TransactionType,
        amount: Long,
        account: Account,
        to: Account? = null,
        rate: String? = null,
        amountIn: Long? = null,
    ) = RecurringRuleDraft(
        type = type, amount = amount, accountId = account.id, toAccountId = to?.id,
        categoryId = (if (type == TransactionType.EXPENSE) f.fx.food.id else if (type == TransactionType.INCOME) f.fx.salary.id else null),
        period = RecurringPeriod.MONTHLY, startDate = f.start, rate = rate?.let(f::rate), amountIn = amountIn,
    )

    private fun rows(vararg drafts: RecurringRuleDraft): List<RecurringRowItem> {
        drafts.forEach { f.fx.recurring.create(it, f.fx.today) }
        val model = RecurringListModel(f.fx.recurring, f.fx.accounts, f.fx.categories, today = { f.fx.today })
        model.open()
        // The newest rule is the first row; the drafts were created in order, so reverse to read them in order.
        return model.load().rows.reversed()
    }

    @Test
    fun aTwdRuleShowsNtDollarAndThousandsSeparators() {
        val row = rows(draft(TransactionType.EXPENSE, 12_000, f.fx.bank)).single()

        assertEquals("NT$ 12,000", row.amountText)
    }

    @Test
    fun aUsdRuleShowsItsCodeAndTwoDecimals() {
        val row = rows(draft(TransactionType.EXPENSE, 123_456, f.usd, rate = "31.5")).single()

        assertEquals("USD 1,234.56", row.amountText)
    }

    @Test
    fun aJpyRuleShowsItsCodeAndNoDecimals() {
        val row = rows(draft(TransactionType.EXPENSE, 12_000, f.jpy, rate = "0.215")).single()

        assertEquals("JPY 12,000", row.amountText)
    }

    @Test
    fun aTransferFromTwdToUsdShowsTheAmountOutAndTheAmountIn() {
        val row = rows(draft(TransactionType.TRANSFER, 3_200, f.fx.bank, f.usd, rate = "32", amountIn = 10_000)).single()

        assertEquals("NT$ 3,200 → USD 100.00", row.amountText)
    }

    @Test
    fun aTransferFromUsdToTwdAndFromJpyToTwdShowTheForeignAmountFirst() {
        val rows = rows(
            draft(TransactionType.TRANSFER, 10_000, f.usd, f.fx.bank, rate = "32", amountIn = 3_200),
            draft(TransactionType.TRANSFER, 10_000, f.jpy, f.fx.bank, rate = "0.215", amountIn = 2_150),
        )

        assertEquals(listOf("USD 100.00 → NT$ 3,200", "JPY 10,000 → NT$ 2,150"), rows.map { it.amountText })
    }

    @Test
    fun aTransferInOneCurrencyShowsOneAmount() {
        val rows = rows(
            draft(TransactionType.TRANSFER, 500, f.fx.bank, f.fx.cash),
            draft(TransactionType.TRANSFER, 2_550, f.usd, f.usdSavings),
        )

        assertEquals(listOf("NT$ 500", "USD 25.50"), rows.map { it.amountText })
    }

    @Test
    fun anIncomeRuleShowsTheAmountOfItsAccountCurrency() {
        val row = rows(draft(TransactionType.INCOME, 500_000, f.usd, rate = "31")).single()

        assertEquals("USD 5,000.00", row.amountText)
    }

    @Test
    fun theTooltipIsTheFullAmountAndTheLargestAmountsAreInFull() {
        val rows = rows(
            draft(TransactionType.EXPENSE, 99_999_999_999, f.usd, rate = "1"),
            draft(TransactionType.EXPENSE, 999_999_999, f.fx.bank),
        )

        assertEquals(listOf("USD 999,999,999.99", "NT$ 999,999,999"), rows.map { it.amountText })
        assertEquals(rows.map { it.amountText }, rows.map { it.amountTooltip })
    }

    @Test
    fun aRuleOfStage2ShowsItsTwdAmountWithNtDollar() {
        f.fx.ruleRepo.save(
            RecurringRule(
                id = "rule-old", type = TransactionType.INCOME, amount = 45_000, accountId = f.fx.bank.id,
                categoryId = f.fx.salary.id, period = RecurringPeriod.MONTHLY, startDate = f.start, createdOrder = 1,
                anchorDate = f.start,
            ),
        )
        val model = RecurringListModel(f.fx.recurring, f.fx.accounts, f.fx.categories, today = { f.fx.today })
        model.open()

        assertEquals("NT$ 45,000", model.load().rows.single().amountText)
    }
}
