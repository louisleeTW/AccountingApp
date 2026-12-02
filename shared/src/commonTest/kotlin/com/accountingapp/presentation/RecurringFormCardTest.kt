package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.recurring.CardRuleWorld
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RuleBlocker
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The card payment of the rule form (週期紀錄-新增編輯.md 欄位說明 金額, 付款方式, 消費幣別, 匯率, 取得匯率, 入帳金額 and 情境): the field and its
 * options, the consumption currency, 入帳金額, the checks of the amount and the rate, 取得匯率, and the scenarios of a save with a card.
 */
class RecurringFormCardTest {
    private val w = CardRuleWorld()
    private val start = CalendarDate(2027, 3, 1)

    private var fetchAnswer: () -> RateFetchResult = { RateFetchResult.Success(ExchangeRate.parse("32.15")) }
    private val fetchCalls = mutableListOf<Triple<Currency, CalendarDate, CalendarDate>>()

    private fun model(editId: String? = null, cards: CardService? = w.cards) = RecurringFormModel(
        w.recurring, w.accounts, w.categories, today = { w.today }, editId = editId,
        fetchRate = { currency, date, asOf ->
            fetchCalls += Triple(currency, date, asOf)
            fetchAnswer()
        },
        cards = cards,
    )

    private fun opened(editId: String? = null): RecurringFormModel {
        val m = model(editId)
        m.open()
        if (editId != null) assertNull(m.finishRuleRead(m.readRule()))
        m.finishOptionsRead(m.readOptions())
        return m
    }

    /** An open add form of an expense on 活存 with the category, the cycle and the start date filled; no amount, no card. */
    private fun addForm(account: Account = w.bank): RecurringFormModel {
        val m = opened()
        m.selectAccount(account.id)
        m.selectCategory(w.food.id)
        m.selectPeriod(RecurringPeriod.MONTHLY)
        m.selectStartDate(start)
        return m
    }

    /** An add form with [card] chosen as the payment method, in [currency], with [amount] and (foreign) [rate] typed. */
    private fun cardForm(card: Card, currency: Currency = Currency.TWD, amount: String = "1200", rate: String? = null): RecurringFormModel {
        val m = addForm()
        m.selectPaymentMethod(card.id)
        if (currency != Currency.TWD) m.selectConsumptionCurrency(currency)
        m.setAmount(amount)
        rate?.let(m::setRate)
        return m
    }

    private fun RecurringFormModel.saveNow(): RecurringSaveOutcome {
        val request = assertNotNull(beginSave())
        return finishSave(performSave(request))
    }

    private fun labels(options: List<RecurringOption>) = options.map { it.label }

    private fun storedRule(): RecurringRule = w.recurring.list().single()

    private fun fetch(m: RecurringFormModel) = runTest {
        val request = assertNotNull(m.beginFetchRate())
        m.finishFetchRate(request, m.performFetchRate(request))
    }

    // ---- 付款方式: when it shows, its options and its default ----

    @Test
    fun theFieldIsHiddenWhileTheSelectedAccountHasNoActiveCardAndThePaymentIsTheAccountDebit() {
        val m = addForm()

        val view = m.view()
        assertFalse(view.showsPaymentMethod)
        assertEquals(emptyList(), view.paymentMethodOptions)
        assertEquals(RecordFormModel.ACCOUNT_DEBIT_ID, view.paymentMethodId)
        assertNull(m.state.form.cardId)
        assertFalse(view.showsConsumptionCurrency)
    }

    @Test
    fun theFieldIsHiddenBeforeAnAccountIsChosenEvenWhenCardsExist() {
        w.card("玉山")
        val m = opened()

        assertFalse(m.view().showsPaymentMethod)
    }

    @Test
    fun anActiveCardOfTheSelectedAccountShowsTheFieldWithAccountDebitFirstAndTheCardsByNameAscending() {
        w.card("Beta")
        w.card("alpha")
        w.card("gamma", bound = w.otherBank)
        w.card("zeta").also { w.cards.archive(it.id) }
        val m = addForm()

        val view = m.view()
        assertTrue(view.showsPaymentMethod)
        assertEquals("付款方式 *", view.paymentMethodLabel)
        assertEquals(listOf("帳戶扣款", "alpha", "Beta"), labels(view.paymentMethodOptions))
        assertEquals(RecordFormModel.ACCOUNT_DEBIT_ID, view.paymentMethodOptions.first().id)
        assertEquals(RecordFormModel.ACCOUNT_DEBIT_ID, view.paymentMethodId)
        assertEquals("帳戶扣款", view.paymentMethodName)
        assertTrue(view.paymentMethodEnabled)
        assertNull(view.paymentMethodHint)
    }

    @Test
    fun theOptionsFollowTheSelectedAccount() {
        w.card("玉山")
        w.card("國泰", bound = w.otherBank)
        val m = addForm()
        assertEquals(listOf("帳戶扣款", "玉山"), labels(m.view().paymentMethodOptions))

        m.selectAccount(w.otherBank.id)

        assertEquals(listOf("帳戶扣款", "國泰"), labels(m.view().paymentMethodOptions))
    }

    @Test
    fun theFieldIsNotShownForAnIncomeAndForATransfer() {
        w.card("玉山")
        val m = opened()
        m.setType(TransactionType.INCOME)
        m.selectAccount(w.bank.id)
        assertFalse(m.view().showsPaymentMethod)

        m.setType(TransactionType.TRANSFER)
        m.selectAccount(w.bank.id)
        assertFalse(m.view().showsPaymentMethod)
    }

    @Test
    fun choosingACardGivesTheConsumptionCurrencyNewTaiwanDollarsWithTheElevenOptionsAndNoRate() {
        val card = w.card("玉山")
        val m = addForm()

        m.selectPaymentMethod(card.id)

        val view = m.view()
        assertEquals(card.id, view.paymentMethodId)
        assertEquals("玉山", view.paymentMethodName)
        assertTrue(view.showsConsumptionCurrency)
        assertEquals("消費幣別 *", view.consumptionCurrencyLabel)
        assertEquals(Currency.TWD, view.consumptionCurrency)
        assertEquals(
            listOf("新台幣", "USD", "JPY", "EUR", "CNY", "HKD", "KRW", "GBP", "AUD", "SGD", "THB"),
            labels(view.consumptionCurrencyOptions),
        )
        assertEquals(Currency.entries.map { it.name }, view.consumptionCurrencyOptions.map { it.id })
        assertFalse(view.showsRate)
        assertFalse(view.showsCredited)
        assertTrue(view.consumptionCurrencyEnabled)
    }

    @Test
    fun choosingTheAccountDebitHidesTheConsumptionCurrencyAndGoesBackToNewTaiwanDollarsWithNoRate() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, rate = "32.5")

        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)

        val view = m.view()
        assertNull(m.state.form.cardId)
        assertEquals(RecordFormModel.ACCOUNT_DEBIT_ID, view.paymentMethodId)
        assertFalse(view.showsConsumptionCurrency)
        assertEquals(emptyList(), view.consumptionCurrencyOptions)
        assertEquals(Currency.TWD, m.state.form.consumptionCurrency)
        assertEquals("", m.state.form.rateText)
        assertFalse(view.showsRate)
        assertFalse(view.showsCredited)
        assertNull(view.amountUnitHint)
    }

    @Test
    fun theAmountStaysWhenThePaymentMethodChanges() {
        val card = w.card("玉山")
        val m = addForm()
        m.setAmount("1200")

        m.selectPaymentMethod(card.id)
        assertEquals("1200", m.state.form.amountText)

        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)
        assertEquals("1200", m.state.form.amountText)
    }

    @Test
    fun choosingAnotherCardKeepsTheConsumptionCurrencyAndTheRate() {
        val first = w.card("玉山")
        val second = w.card("國泰")
        val m = cardForm(first, Currency.USD, amount = "30", rate = "32.5")

        m.selectPaymentMethod(second.id)

        assertEquals(second.id, m.state.form.cardId)
        assertEquals(Currency.USD, m.state.form.consumptionCurrency)
        assertEquals("32.5", m.state.form.rateText)
    }

    @Test
    fun anIdThatTheFieldDoesNotOfferChangesNothing() {
        val card = w.card("玉山")
        val other = w.card("國泰", bound = w.otherBank)
        val archived = w.card("舊卡").also { w.cards.archive(it.id) }
        val m = addForm()

        m.selectPaymentMethod(other.id)
        m.selectPaymentMethod(archived.id)
        m.selectPaymentMethod("card-404")

        assertNull(m.state.form.cardId)
        m.selectPaymentMethod(card.id)
        assertEquals(card.id, m.state.form.cardId)
    }

    // ---- 所選帳戶改變 ----

    @Test
    fun anAccountChangeThatDropsTheCardGoesBackToTheAccountDebitWithNewTaiwanDollarsAndNoRateAndKeepsTheOtherInput() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.5")

        m.selectAccount(w.otherBank.id)

        assertNull(m.state.form.cardId)
        assertEquals(Currency.TWD, m.state.form.consumptionCurrency)
        assertEquals("", m.state.form.rateText)
        assertEquals("30", m.state.form.amountText)
        assertEquals(w.food.id, m.state.form.categoryId)
        assertEquals(w.otherBank.id, m.state.form.accountId)
        assertFalse(m.view().showsPaymentMethod)
        assertFalse(m.view().showsConsumptionCurrency)
    }

    @Test
    fun selectingTheSameAccountAgainKeepsTheCardTheCurrencyAndTheRate() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.5")

        m.selectAccount(w.bank.id)

        assertEquals(card.id, m.state.form.cardId)
        assertEquals(Currency.USD, m.state.form.consumptionCurrency)
        assertEquals("32.5", m.state.form.rateText)
    }

    @Test
    fun anEditedRuleWhoseCardWasRebuiltToAnotherAccountKeepsTheCardShownWithoutAHintAndSavesWithIt() {
        val card = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        w.rebind(card, w.otherBank)
        val m = opened(rule.id)

        val view = m.view()
        assertTrue(view.showsPaymentMethod)
        assertEquals(card.id, view.paymentMethodId)
        assertEquals("玉山", view.paymentMethodName)
        assertNull(view.paymentMethodHint)
        assertEquals(listOf("帳戶扣款", "玉山"), labels(view.paymentMethodOptions))
        assertIs<RecurringSaveOutcome.Saved>(m.saveNow())
        assertEquals(card.id, w.recurring.get(rule.id)!!.cardId)
        assertEquals(w.bank.id, w.recurring.get(rule.id)!!.accountId)
    }

    @Test
    fun anEditedRuleWhoseCardWasRebuiltStaysWhenTheAccountChangesToTheAccountOfTheCardAndDropsWhenItChangesToAnotherAccount() {
        val card = w.card("玉山")
        val third = w.accounts.create("第三個活存", AccountType.CURRENT, 0)
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        w.rebind(card, w.otherBank)
        val m = opened(rule.id)

        m.selectAccount(w.otherBank.id)
        assertEquals(card.id, m.state.form.cardId)
        assertEquals(Currency.USD, m.state.form.consumptionCurrency)
        assertEquals("32.50", m.state.form.rateText)

        m.selectAccount(third.id)
        assertNull(m.state.form.cardId)
        assertEquals(Currency.TWD, m.state.form.consumptionCurrency)
        assertEquals("", m.state.form.rateText)
    }

    // ---- 類型 ----

    @Test
    fun switchingTheTypeResetsThePaymentMethodAndTheConsumptionCurrencyAndTheRate() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.5")

        m.setType(TransactionType.INCOME)

        assertNull(m.state.form.cardId)
        assertEquals(Currency.TWD, m.state.form.consumptionCurrency)
        assertEquals("", m.state.form.rateText)
        assertEquals("30", m.state.form.amountText)
        m.setType(TransactionType.EXPENSE)
        m.selectAccount(w.bank.id)
        assertNull(m.state.form.cardId)
        assertEquals(RecordFormModel.ACCOUNT_DEBIT_ID, m.view().paymentMethodId)
    }

    // ---- 消費幣別 ----

    @Test
    fun theRateUnitTextNamesTheForeignCurrencyAndTheNewTaiwanDollarAndShowsAQuestionMarkWithoutARate() {
        assertEquals("1 USD = 32.15 新台幣", RecurringFormTexts.rateUnit(Currency.USD, "32.15"))
        assertEquals("1 JPY = ? 新台幣", RecurringFormTexts.rateUnit(Currency.JPY, null))
    }

    @Test
    fun theUnitOfTheAmountIsTheConsumptionCurrencyAndTheCodeShowsBeforeTheAmountOfAForeignCurrencyOnly() {
        val card = w.card("玉山")
        val m = cardForm(card, amount = "1200")
        assertEquals("單位為消費幣別 新台幣", m.view().amountUnitHint)
        assertNull(m.view().amountPrefix)
        assertEquals("TWD", m.view().amountCurrencyCode)
        assertEquals("金額 *", m.view().amountLabel)

        m.selectConsumptionCurrency(Currency.USD)

        assertEquals("單位為消費幣別 USD", m.view().amountUnitHint)
        assertEquals("USD", m.view().amountPrefix)
        assertEquals("金額 *", m.view().amountLabel)
    }

    @Test
    fun aForeignConsumptionCurrencyShowsTheRateFieldWithTheFetchButtonAndTheCreditedAmount() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30")

        val view = m.view()
        assertTrue(view.showsRate)
        assertEquals("1 USD = ? 新台幣", view.rateUnitText)
        assertEquals("取得匯率", view.fetchRateLabel)
        assertTrue(view.fetchRateEnabled)
        assertTrue(view.showsCredited)
        assertEquals("入帳金額", view.creditedLabel)
        assertFalse(view.showsAmountIn)
    }

    @Test
    fun theCreditedAmountIsTheAmountTimesTheRateRoundedHalfUpAndStaysInstantlyInStepWithBoth() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30.00", rate = "32.15")
        assertEquals("NT$ 965", m.view().creditedText)

        m.setRate("32.5")
        assertEquals("NT$ 975", m.view().creditedText)
        m.setAmount("10")
        assertEquals("NT$ 325", m.view().creditedText)
        m.setAmount("10.05")
        m.setRate("30")
        assertEquals("NT$ 302", m.view().creditedText)
        m.setAmount("10.04")
        assertEquals("NT$ 301", m.view().creditedText)
    }

    @Test
    fun theCreditedAmountShowsADashWhileTheAmountOrTheRateIsEmptyOrNotValid() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "", rate = "")
        assertEquals("-", m.view().creditedText)

        m.setAmount("30")
        assertEquals("-", m.view().creditedText)
        m.setRate("32.15")
        assertEquals("NT$ 965", m.view().creditedText)
        for (badRate in listOf("", "0", "-1", "abc", "1.1234567", "10000")) {
            m.setRate(badRate)
            assertEquals("-", m.view().creditedText, "rate '$badRate'")
        }
        m.setRate("32.15")
        for (badAmount in listOf("", "0", "30.123", "abc")) {
            m.setAmount(badAmount)
            assertEquals("-", m.view().creditedText, "amount '$badAmount'")
        }
    }

    @Test
    fun aCreditedAmountBelow1OrAbove999999999ShowsADashAndTheRuleCannotBeSaved() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.15")
        assertTrue(m.canSave)

        m.setAmount("0.01")
        m.setRate("0.5")
        assertEquals("-", m.view().creditedText)
        assertTrue(m.check.valueOutOfRange)
        assertFalse(m.canSave)

        m.setAmount("999999999.99")
        m.setRate("9999.999999")
        assertEquals("-", m.view().creditedText)
        assertFalse(m.canSave)

        m.setAmount("1")
        m.setRate("1")
        assertEquals("NT$ 1", m.view().creditedText)
        assertTrue(m.canSave)
    }

    @Test
    fun aCreditedAmountOfExactly999999999IsValidAndOneOf1000000000ShowsADashAndCannotBeSaved() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "999999999.49", rate = "1")

        assertEquals("NT$ 999,999,999", m.view().creditedText)
        assertFalse(m.check.valueOutOfRange)
        assertTrue(m.canSave)

        m.setAmount("999999999.50")
        assertEquals("-", m.view().creditedText)
        assertTrue(m.check.valueOutOfRange)
        assertFalse(m.canSave)
    }

    @Test
    fun theUnitTextUnderTheRateDrawsTheValidRateAndAQuestionMarkWhileTheRateIsEmptyOrNotValid() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.15")
        assertEquals("1 USD = 32.15 新台幣", m.view().rateUnitText)

        m.setRate("32.5")
        assertEquals("1 USD = 32.5 新台幣", m.view().rateUnitText)

        m.setRate("")
        assertEquals("1 USD = ? 新台幣", m.view().rateUnitText)

        for (badRate in listOf("0", "1.1234567", "10000", "abc")) {
            m.setRate("32.15")
            m.setRate(badRate)
            assertEquals("1 USD = ? 新台幣", m.view().rateUnitText, "rate text: $badRate")
        }

        m.setRate("9999.999999")
        assertEquals("1 USD = 9999.999999 新台幣", m.view().rateUnitText)
    }

    @Test
    fun aCurrencyChangeToAnotherCurrencyClearsTheRateAndKeepsTheAmount() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.5")

        m.selectConsumptionCurrency(Currency.JPY)

        assertEquals(Currency.JPY, m.state.form.consumptionCurrency)
        assertEquals("", m.state.form.rateText)
        assertEquals("30", m.state.form.amountText)
        assertTrue(m.view().showsRate)
        assertEquals("1 JPY = ? 新台幣", m.view().rateUnitText)
    }

    @Test
    fun aCurrencyChangeToNewTaiwanDollarsClearsTheRateAndHidesTheRateAndTheCreditedAmount() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.5")

        m.selectConsumptionCurrency(Currency.TWD)

        assertEquals("", m.state.form.rateText)
        assertFalse(m.view().showsRate)
        assertFalse(m.view().showsCredited)
        assertEquals(card.id, m.state.form.cardId)
        m.selectConsumptionCurrency(Currency.USD)
        assertEquals("", m.state.form.rateText)
    }

    @Test
    fun theSameCurrencyChosenAgainKeepsTheRate() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.5")

        m.selectConsumptionCurrency(Currency.USD)

        assertEquals("32.5", m.state.form.rateText)
    }

    @Test
    fun aCurrencyChangeChecksTheAmountAgainInTheNewCurrency() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30.5", rate = "32.5")
        assertNull(m.shownError(RecurringField.Amount))

        m.selectConsumptionCurrency(Currency.JPY)

        assertEquals("金額須為大於 0 的整數。", m.shownError(RecurringField.Amount))
        assertFalse(m.canSave)
    }

    // ---- 金額 and 匯率: the messages ----

    @Test
    fun theAmountOfACardRuleIsCheckedInTheConsumptionCurrency() {
        val card = w.card("玉山")

        val usd = cardForm(card, Currency.USD, amount = "30.123", rate = "32.5")
        assertEquals("金額須為大於 0 的數字，最多 2 位小數。", usd.shownError(RecurringField.Amount))
        usd.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999.99。", usd.shownError(RecurringField.Amount))
        usd.setAmount("999999999.99")
        assertNull(usd.shownError(RecurringField.Amount))

        val jpy = cardForm(card, Currency.JPY, amount = "30.5", rate = "0.215")
        assertEquals("金額須為大於 0 的整數。", jpy.shownError(RecurringField.Amount))

        val twd = cardForm(card, amount = "1000000000")
        assertEquals("金額不可超過 999,999,999。", twd.shownError(RecurringField.Amount))
        twd.setAmount("0")
        assertEquals("金額須為大於 0 的整數。", twd.shownError(RecurringField.Amount))
        twd.setAmount("")
        assertEquals("請輸入金額。", twd.check.messages[RecurringField.Amount])
    }

    @Test
    fun theRateOfACardRuleHasTheMessagesOfTheRateAndTheUpperLimit() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30")

        assertEquals("請輸入匯率。", m.check.messages[RecurringField.Rate])
        assertNull(m.shownError(RecurringField.Rate))
        assertFalse(m.canSave)
        m.setRate("10000")
        assertEquals("匯率不可大於 9,999.999999。", m.shownError(RecurringField.Rate))
        m.setRate("1.1234567")
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.shownError(RecurringField.Rate))
        m.setRate("0")
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.shownError(RecurringField.Rate))
        m.setRate("9999.999999")
        assertNull(m.shownError(RecurringField.Rate))
        assertTrue(m.canSave)
        m.setRate("")
        assertEquals("請輸入匯率。", m.shownError(RecurringField.Rate))
    }

    @Test
    fun theSmallestAndTheLargestAmountOfNewTaiwanDollarsAreAcceptedWithNoMessageAndTheRuleCanBeSaved() {
        val card = w.card("玉山")

        for (amount in listOf("1", "999999999")) {
            val m = cardForm(card, amount = amount)

            assertNull(m.shownError(RecurringField.Amount), amount)
            assertNull(m.check.messages[RecurringField.Amount], amount)
            assertTrue(m.canSave, amount)
        }
    }

    @Test
    fun theSmallestAndTheLargestAmountOfJpyAreAcceptedWithNoMessageAndTheRuleCanBeSaved() {
        val card = w.card("玉山")

        val smallest = cardForm(card, Currency.JPY, amount = "1", rate = "1")
        val largest = cardForm(card, Currency.JPY, amount = "999999999", rate = "1")

        assertNull(smallest.shownError(RecurringField.Amount))
        assertTrue(smallest.canSave)
        assertEquals("NT$ 1", smallest.view().creditedText)
        assertNull(largest.shownError(RecurringField.Amount))
        assertTrue(largest.canSave)
        assertEquals("NT$ 999,999,999", largest.view().creditedText)
    }

    @Test
    fun theSmallestAmountOfUsdIsAcceptedWithNoMessageAndTheLargestAmountOfUsdWithTheSmallestRateCanBeSaved() {
        val card = w.card("玉山")

        val smallest = cardForm(card, Currency.USD, amount = "0.01", rate = "100")
        val largest = cardForm(card, Currency.USD, amount = "999999999.99", rate = "0.000001")

        assertNull(smallest.shownError(RecurringField.Amount))
        assertNull(smallest.shownError(RecurringField.Rate))
        assertTrue(smallest.canSave)
        assertNull(largest.shownError(RecurringField.Amount))
        assertNull(largest.shownError(RecurringField.Rate))
        assertTrue(largest.canSave)
    }

    @Test
    fun theLargestAmountOfUsdWithTheSmallestRateOf0Point000001ShowsACreditedAmountOf1000() {
        val card = w.card("玉山")

        val m = cardForm(card, Currency.USD, amount = "999999999.99", rate = "0.000001")

        assertEquals("NT$ 1,000", m.view().creditedText)
        assertNull(m.shownError(RecurringField.Rate))
    }

    @Test
    fun anAmountOf1000UsdWithTheLargestRateOf9999Point999999ShowsACreditedAmountOf10000000() {
        val card = w.card("玉山")

        val m = cardForm(card, Currency.USD, amount = "1000", rate = "9999.999999")

        assertEquals("NT$ 10,000,000", m.view().creditedText)
        assertNull(m.shownError(RecurringField.Rate))
        assertNull(m.shownError(RecurringField.Amount))
        assertTrue(m.canSave)
    }

    @Test
    fun anAmountOf0Point01UsdWithARateOf100ShowsACreditedAmountOf1() {
        val card = w.card("玉山")

        val m = cardForm(card, Currency.USD, amount = "0.01", rate = "100")

        assertEquals("NT$ 1", m.view().creditedText)
    }

    @Test
    fun aRuleWithACardInNewTaiwanDollarsNeedsNoRateAndCanBeSaved() {
        val card = w.card("玉山")
        val m = cardForm(card, amount = "1200")

        assertNull(m.check.messages[RecurringField.Rate])
        assertTrue(m.canSave)
    }

    // ---- 取得匯率 ----

    @Test
    fun fetchingTheRateOfAForeignCardRuleAsksForTheConsumptionCurrencyWithTodayAsTheDateAndFillsTheRateAndTheCreditedAmount() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30")

        fetch(m)

        assertEquals(listOf(Triple(Currency.USD, w.today, w.today)), fetchCalls)
        assertEquals("32.15", m.state.form.rateText)
        assertEquals("NT$ 965", m.view().creditedText)
        assertNull(m.state.fetchError)
        assertTrue(m.canSave)
    }

    @Test
    fun theFetchButtonOfACardRuleInNewTaiwanDollarsIsOffAndNothingStarts() {
        val card = w.card("玉山")
        val m = cardForm(card, amount = "1200")

        assertFalse(m.view().fetchRateEnabled)
        assertNull(m.beginFetchRate())
    }

    @Test
    fun whileTheRateIsFetchedThePaymentMethodAndTheConsumptionCurrencyAndTheSaveAreOffAndTheyTakeNoInput() {
        val card = w.card("玉山")
        val other = w.card("國泰")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.5")

        val request = assertNotNull(m.beginFetchRate())

        val view = m.view()
        assertTrue(view.fetchingRate)
        assertFalse(view.paymentMethodEnabled)
        assertFalse(view.consumptionCurrencyEnabled)
        assertFalse(view.accountFieldEnabled)
        assertFalse(view.canSave)
        m.selectPaymentMethod(other.id)
        m.selectConsumptionCurrency(Currency.JPY)
        assertEquals(card.id, m.state.form.cardId)
        assertEquals(Currency.USD, m.state.form.consumptionCurrency)
        runTest { m.finishFetchRate(request, m.performFetchRate(request)) }
        assertTrue(m.view().paymentMethodEnabled)
        assertTrue(m.view().consumptionCurrencyEnabled)
        assertTrue(m.view().canSave)
    }

    @Test
    fun aFailedFetchKeepsTheRateAndShowsTheMessageOfTheRecordFormWithTodayInIt() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.5")
        fetchAnswer = { RateFetchResult.NoRateForDate }

        fetch(m)

        assertEquals("32.5", m.state.form.rateText)
        assertEquals("查無 USD 於 2027/02/20 的匯率，請手動輸入匯率。", m.state.fetchError)
    }

    // ---- the options: loading, failure ----

    @Test
    fun whileTheOptionsLoadTheFieldOfARuleWithACardShowsOffAndTheOptionsAreEmpty() {
        val card = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        val m = model(rule.id)
        m.open()
        assertNull(m.finishRuleRead(m.readRule()))

        val view = m.view()
        assertTrue(view.optionsLoading)
        assertTrue(view.showsPaymentMethod)
        assertFalse(view.paymentMethodEnabled)
        assertEquals(emptyList(), view.paymentMethodOptions)
        assertNull(view.paymentMethodName)
        assertFalse(view.canSave)
        m.finishOptionsRead(m.readOptions())
        assertTrue(m.view().paymentMethodEnabled)
        assertEquals("玉山", m.view().paymentMethodName)
    }

    @Test
    fun whileTheOptionsLoadTheConsumptionCurrencyOfARuleWithAForeignCardShowsOffAndShowsOnWhenTheyAreRead() {
        val card = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        val m = model(rule.id)
        m.open()
        assertNull(m.finishRuleRead(m.readRule()))

        val loading = m.view()
        assertTrue(loading.optionsLoading)
        assertTrue(loading.showsConsumptionCurrency)
        assertFalse(loading.consumptionCurrencyEnabled)
        m.finishOptionsRead(m.readOptions())
        assertTrue(m.view().consumptionCurrencyEnabled)
    }

    @Test
    fun whileTheOptionsLoadTheAccountFieldOfARuleWithACardShowsOffAndShowsOnWhenTheyAreRead() {
        val card = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        val m = model(rule.id)
        m.open()
        assertNull(m.finishRuleRead(m.readRule()))

        assertTrue(m.view().optionsLoading)
        assertFalse(m.view().accountFieldEnabled)
        m.finishOptionsRead(m.readOptions())
        assertTrue(m.view().accountFieldEnabled)
    }

    @Test
    fun aFailedReadOfTheCardsFailsTheOptionsWithTheQueryMessageAndTheRetryReadsThemAgain() {
        val failing = object : CardRepository {
            var broken = true
            override fun get(id: String): Card? = null
            override fun getAll(): List<Card> = if (broken) throw IllegalStateException("read failed") else emptyList()
            override fun save(card: Card) = Unit
        }
        val m = RecurringFormModel(
            w.recurring, w.accounts, w.categories, today = { w.today }, cards = CardService(failing, w.accountRepo),
        )
        m.open()
        m.finishOptionsRead(m.readOptions())

        assertEquals("查詢失敗，請重新操作。", m.view().optionsError)
        assertEquals("重試", m.view().retryLabel)
        assertFalse(m.canSave)
        assertTrue(m.tapRetry())
        failing.broken = false
        m.finishOptionsRead(m.readOptions())
        assertNull(m.view().optionsError)
    }

    @Test
    fun whileTheOptionsLoadAChangeOfThePaymentMethodOrTheConsumptionCurrencyChangesNothing() {
        val card = w.card("玉山")
        val other = w.card("國泰")
        val rule = w.recurring.create(w.cardRule(card, start = start, amount = 3_000, rate = "32.5"), w.today).rule
        val m = model(rule.id)
        m.open()
        assertNull(m.finishRuleRead(m.readRule()))
        val before = m.state.form

        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)
        m.selectPaymentMethod(other.id)
        m.selectConsumptionCurrency(Currency.JPY)

        assertTrue(m.view().optionsLoading)
        assertEquals(before, m.state.form)
        assertEquals(card.id, m.state.form.cardId)
        assertEquals(Currency.USD, m.state.form.consumptionCurrency)
        assertEquals("32.50", m.state.form.rateText)
    }

    @Test
    fun afterAFailedReadOfTheOptionsAChangeOfThePaymentMethodOrTheConsumptionCurrencyChangesNothingUntilTheRetryReadsThem() {
        val card = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(card, start = start, amount = 3_000, rate = "32.5"), w.today).rule
        val failing = object : CardRepository {
            var broken = true
            override fun get(id: String): Card? = w.cardRepo.get(id)
            override fun getAll(): List<Card> = if (broken) throw IllegalStateException("read failed") else w.cardRepo.getAll()
            override fun save(card: Card) = w.cardRepo.save(card)
        }
        val m = model(rule.id, cards = CardService(failing, w.accountRepo))
        m.open()
        assertNull(m.finishRuleRead(m.readRule()))
        m.finishOptionsRead(m.readOptions())
        assertEquals("查詢失敗，請重新操作。", m.view().optionsError)
        val before = m.state.form

        m.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)
        m.selectConsumptionCurrency(Currency.JPY)

        assertEquals(before, m.state.form)
        failing.broken = false
        assertTrue(m.tapRetry())
        m.finishOptionsRead(m.readOptions())
        m.selectConsumptionCurrency(Currency.JPY)
        assertEquals(Currency.JPY, m.state.form.consumptionCurrency)
    }

    // ---- the edit form of a rule with a card ----

    @Test
    fun anEditOpensWithTheCardTheCurrencyTheRateAndTheAmountOfTheRuleAndShowsTheCreditedAmount() {
        val card = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(card, start = start, note = "訂閱"), w.today).rule

        val m = opened(rule.id)

        val view = m.view()
        assertEquals(card.id, view.paymentMethodId)
        assertEquals("玉山", view.paymentMethodName)
        assertEquals(Currency.USD, view.consumptionCurrency)
        assertEquals("10.00", m.state.form.amountText)
        assertEquals("32.50", m.state.form.rateText)
        assertEquals("NT$ 325", view.creditedText)
        assertEquals("USD", view.amountPrefix)
        assertNull(view.paymentMethodHint)
        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun anEditOfARuleWithAnArchivedCardShowsTheCardWithTheArchivedMarkAndTheHintAndTheOtherOptions() {
        val card = w.card("旅遊卡")
        val active = w.card("日常卡")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        w.cards.archive(card.id)

        val m = opened(rule.id)

        val view = m.view()
        assertTrue(view.showsPaymentMethod)
        assertEquals(card.id, view.paymentMethodId)
        assertEquals("旅遊卡（已封存）", view.paymentMethodName)
        assertEquals("此規則在還原此信用卡或改選其他付款方式前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄", view.paymentMethodHint)
        assertEquals(listOf("帳戶扣款", "旅遊卡（已封存）", "日常卡"), labels(view.paymentMethodOptions))
        assertEquals(card.id, view.paymentMethodOptions[1].id)
        assertEquals(active.id, view.paymentMethodOptions[2].id)
    }

    @Test
    fun anEditOfARuleWhoseOnlyCardIsArchivedStillShowsTheFieldWithTheArchivedNameTheHintTheCurrencyAndTheRate() {
        val card = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        w.cards.archive(card.id)
        assertEquals(emptyList(), w.cardRepo.getAll().filter { !it.archived })

        val m = opened(rule.id)

        val view = m.view()
        assertTrue(view.showsPaymentMethod)
        assertEquals(card.id, view.paymentMethodId)
        assertEquals("玉山（已封存）", view.paymentMethodName)
        assertEquals("此規則在還原此信用卡或改選其他付款方式前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄", view.paymentMethodHint)
        assertEquals(listOf("帳戶扣款", "玉山（已封存）"), labels(view.paymentMethodOptions))
        assertTrue(view.showsConsumptionCurrency)
        assertEquals(Currency.USD, view.consumptionCurrency)
        assertEquals("32.50", m.state.form.rateText)
    }

    @Test
    fun anEditOfARuleWithAnArchivedCardSavesUnchangedWithoutARecordAndKeepsTheCard() {
        val card = w.card("旅遊卡")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        w.cards.archive(card.id)
        val m = opened(rule.id)
        m.setNote("改了備註")

        val outcome = m.saveNow()

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), outcome)
        val stored = w.recurring.get(rule.id)!!
        assertEquals(card.id, stored.cardId)
        assertEquals("改了備註", stored.note)
        assertEquals(emptyList(), w.records())
    }

    @Test
    fun anEditOfARuleWithAnArchivedCardThatStartsTodayGeneratesNoRecordAndSaysSo() {
        val card = w.card("旅遊卡")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        w.cards.archive(card.id)
        w.today = start
        val m = opened(rule.id)
        m.setNote("今天起")

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        assertEquals(emptyList(), w.records())
    }

    @Test
    fun changingTheArchivedCardOfAnEditToAnActiveCardOrToTheAccountDebitRemovesTheHintAndTheArchivedOption() {
        val archived = w.card("旅遊卡")
        val active = w.card("日常卡")
        val rule = w.recurring.create(w.cardRule(archived, start = start), w.today).rule
        w.cards.archive(archived.id)

        val toCard = opened(rule.id)
        toCard.selectPaymentMethod(active.id)
        assertNull(toCard.view().paymentMethodHint)
        assertEquals(listOf("帳戶扣款", "日常卡"), labels(toCard.view().paymentMethodOptions))
        assertEquals(Currency.USD, toCard.state.form.consumptionCurrency)
        assertEquals("32.50", toCard.state.form.rateText)

        val toDebit = opened(rule.id)
        toDebit.selectPaymentMethod(RecordFormModel.ACCOUNT_DEBIT_ID)
        assertNull(toDebit.view().paymentMethodHint)
        assertEquals(listOf("帳戶扣款", "日常卡"), labels(toDebit.view().paymentMethodOptions))
        assertEquals(Currency.TWD, toDebit.state.form.consumptionCurrency)
        assertEquals("", toDebit.state.form.rateText)
        // the amount 10.00 stays and the account currency (TWD) checks it again
        assertEquals("金額須為大於 0 的整數。", toDebit.shownError(RecurringField.Amount))
        assertFalse(toDebit.canSave)
        toDebit.setAmount("500")
        assertIs<RecurringSaveOutcome.Saved>(toDebit.saveNow())
        assertNull(w.recurring.get(rule.id)!!.cardId)
    }

    @Test
    fun aChangeOfTheCardOfAnEditMakesTheFormChangedAndTheDiscardDialogAsks() {
        val card = w.card("玉山")
        val other = w.card("國泰")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        val m = opened(rule.id)

        m.selectPaymentMethod(other.id)
        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
        m.cancelDiscard()
        m.selectPaymentMethod(card.id)
        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    // ---- 點擊儲存 ----

    @Test
    fun aSaveWithACardStoresTheCardTheConsumptionCurrencyTheRateAndTheAmountOfTheConsumptionCurrency() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "10", rate = "32.5")

        val outcome = m.saveNow()

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則。"), outcome)
        val rule = storedRule()
        assertEquals(card.id, rule.cardId)
        assertEquals(Currency.USD, rule.consumptionCurrency)
        assertEquals(1_000L, rule.amount)
        assertEquals(ExchangeRate.parse("32.5"), rule.rate)
        assertEquals(w.bank.id, rule.accountId)
        assertEquals(TransactionType.EXPENSE, rule.type)
        assertEquals(emptyList(), w.records())
    }

    @Test
    fun aSaveWithACardInNewTaiwanDollarsStoresNoRate() {
        val card = w.card("玉山")
        val m = cardForm(card, amount = "1200")

        m.saveNow()

        val rule = storedRule()
        assertEquals(card.id, rule.cardId)
        assertEquals(Currency.TWD, rule.consumptionCurrency)
        assertEquals(1_200L, rule.amount)
        assertNull(rule.rate)
    }

    @Test
    fun aSaveWithoutACardStoresNoCardAndNewTaiwanDollars() {
        w.card("玉山")
        val m = addForm()
        m.setAmount("1200")

        m.saveNow()

        assertNull(storedRule().cardId)
        assertEquals(Currency.TWD, storedRule().consumptionCurrency)
    }

    @Test
    fun aSaveWithAStartDateOfTodayMakesTheCardExpenseAtOnceAndTheSuccessMessageNamesIt() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "10", rate = "32.5")
        m.selectStartDate(w.today)

        val outcome = m.saveNow()

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則，並產生 1 筆紀錄。"), outcome)
        val record = w.cardRecords().single()
        assertEquals(card.id, record.cardId)
        assertEquals(325L, record.twdAmount)
        assertEquals(3L, record.reward)
        assertEquals(w.bank.id, record.accountId)
    }

    @Test
    fun anEditThatStartsTodayWithAUsableCardMakesTheRecordAtOnceAndTheSuccessMessageNamesIt() {
        val card = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        w.today = start
        val m = opened(rule.id)
        m.setNote("今天起")

        val outcome = m.saveNow()

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新，並產生 1 筆紀錄。"), outcome)
        val record = w.cardRecords().single()
        assertEquals(card.id, record.cardId)
        assertEquals(325L, record.twdAmount)
        assertEquals(3L, record.reward)
    }

    @Test
    fun theRuleKeepsNoCreditedAmountSoAnEditOfTheRateChangesTheCreditedAmountOfTheLaterRecords() {
        val card = w.card("玉山", rate = null, reward = null)
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        val m = opened(rule.id)
        m.setRate("33")
        assertEquals("NT$ 330", m.view().creditedText)

        m.saveNow()
        w.today = start
        w.recurring.catchUp(w.today)

        assertEquals(330L, w.cardRecords().single().twdAmount)
    }

    @Test
    fun aCardThatWasArchivedInTheMeantimeStaysInTheFormWithTheExactMessageAndTheAccountDebitAndSavesNothing() {
        val card = w.card("旅遊卡")
        val m = cardForm(card, Currency.USD, amount = "30", rate = "32.5")
        w.cards.archive(card.id)

        val outcome = m.saveNow()

        assertEquals(
            RecurringSaveOutcome.Stay("儲存失敗，信用卡(旅遊卡)已封存，請重新選擇。", setOf(RecurringField.PaymentMethod)),
            outcome,
        )
        assertEquals("儲存失敗，信用卡(旅遊卡)已封存，請重新選擇。", (outcome as RecurringSaveOutcome.Stay).message)
        val form = m.state.form
        assertNull(form.cardId)
        assertEquals(Currency.TWD, form.consumptionCurrency)
        assertEquals("", form.rateText)
        assertEquals("30", form.amountText)
        assertEquals(w.bank.id, form.accountId)
        assertEquals(w.food.id, form.categoryId)
        assertEquals(start, form.startDate)
        assertEquals(RecordFormModel.ACCOUNT_DEBIT_ID, m.view().paymentMethodId)
        assertFalse(m.view().showsConsumptionCurrency)
        assertFalse(m.view().saving)
        assertEquals(emptyList(), w.recurring.list())
    }

    @Test
    fun afterTheCardWasFoundArchivedTheFormIsNotOfferingItAgainAndTheRuleSavesWithTheAccountDebit() {
        val card = w.card("旅遊卡")
        val m = cardForm(card, amount = "1200")
        w.cards.archive(card.id)
        m.saveNow()

        assertFalse(m.view().showsPaymentMethod)
        assertTrue(m.canSave)
        assertEquals(RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則。"), m.saveNow())
        assertNull(storedRule().cardId)
    }

    @Test
    fun aCardThatWasArchivedInTheMeantimeAndIsNotTheOriginalCardOfAnEditStaysWithTheMessageAndTheRuleKeepsItsOldCard() {
        val original = w.card("玉山")
        val other = w.card("旅遊卡")
        val rule = w.recurring.create(w.cardRule(original, start = start), w.today).rule
        val m = opened(rule.id)
        m.selectPaymentMethod(other.id)
        w.cards.archive(other.id)

        val outcome = m.saveNow()

        assertEquals("儲存失敗，信用卡(旅遊卡)已封存，請重新選擇。", assertIs<RecurringSaveOutcome.Stay>(outcome).message)
        assertNull(m.state.form.cardId)
        assertEquals(original.id, w.recurring.get(rule.id)!!.cardId)
    }

    @Test
    fun theOriginalCardOfAnEditThatWasArchivedInTheMeantimeStillSaves() {
        val original = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(original, start = start), w.today).rule
        val m = opened(rule.id)
        w.cards.archive(original.id)
        m.setNote("備註")

        val outcome = m.saveNow()

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), outcome)
        assertEquals(original.id, w.recurring.get(rule.id)!!.cardId)
    }

    @Test
    fun theAccountArchivedInTheMeantimeIsReportedBeforeTheArchivedCardAndOnlyTheAccountIsCleared() {
        val third = w.card("第三卡", bound = w.otherBank)
        val m = addForm(w.otherBank)
        m.selectPaymentMethod(third.id)
        m.setAmount("100")
        w.cards.archive(third.id)
        w.accounts.archive(w.otherBank.id)

        val outcome = m.saveNow()

        assertEquals(
            RecurringSaveOutcome.Stay("儲存失敗，帳戶(另一個活存)已封存，請重新選擇。", setOf(RecurringField.Account)),
            outcome,
        )
        assertEquals(third.id, m.state.form.cardId)
        assertNull(m.state.form.accountId)
    }

    @Test
    fun theCategoryDisabledInTheMeantimeIsReportedBeforeTheArchivedCard() {
        val card = w.card("旅遊卡")
        val m = cardForm(card, amount = "1200")
        w.categories.disable(w.food.id)
        w.cards.archive(card.id)

        val outcome = m.saveNow()

        assertEquals(
            RecurringSaveOutcome.Stay("儲存失敗，分類(餐飲)已停用，請重新選擇。", setOf(RecurringField.Category)),
            outcome,
        )
        assertEquals(card.id, m.state.form.cardId)
        assertNull(m.state.form.categoryId)
    }

    @Test
    fun aRuleThatIsGoneIsReportedBeforeAnArchivedCard() {
        val card = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        val m = opened(rule.id)
        val other = w.card("旅遊卡")
        m.selectPaymentMethod(other.id)
        w.cards.archive(other.id)
        w.recurring.delete(rule.id)

        val outcome = m.saveNow()

        assertEquals(RecurringSaveOutcome.GoBack("儲存失敗，此週期紀錄規則已不存在。"), outcome)
    }

    @Test
    fun aFailedWriteKeepsTheInputAndTheCardAndSaysSo() {
        val card = w.card("玉山")
        val m = cardForm(card, Currency.USD, amount = "10", rate = "32.5")
        m.selectStartDate(w.today)
        w.transactionRepo.failOnSave = true

        val outcome = m.saveNow()

        assertEquals(RecurringSaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
        assertEquals(card.id, m.state.form.cardId)
        assertEquals(Currency.USD, m.state.form.consumptionCurrency)
        assertEquals("32.5", m.state.form.rateText)
        assertEquals("10", m.state.form.amountText)
        assertEquals(emptyList(), w.records())
    }

}

/** The rows of the rule list of a rule with a card (週期紀錄-清單.md 資料表格 金額, 帳戶 and 說明). */
class RecurringListCardTest {
    private val w = CardRuleWorld()
    private val model = RecurringListModel(w.recurring, w.accounts, w.categories, today = { w.today }, cards = w.cards)
    private val start = CalendarDate(2027, 3, 1)

    private fun rows(): List<RecurringRowItem> {
        model.open()
        return model.load().rows
    }

    private fun row() = rows().single()

    @Test
    fun theAccountOfARuleWithACardShowsTheAccountNameWithTheCardNameInBrackets() {
        val card = w.card("玉山")
        w.recurring.create(w.cardRule(card, start = start), w.today)

        val row = row()

        assertEquals("活存（玉山）", row.accountText)
    }

    @Test
    fun theAmountOfAForeignCardRuleShowsTheConsumptionCurrencyAndTheTooltipIsTheSameText() {
        val card = w.card("玉山")
        w.recurring.create(w.cardRule(card, start = start), w.today)

        val row = row()

        assertEquals("USD 10.00", row.amountText)
        assertEquals("USD 10.00", row.amountTooltip)
        assertEquals(TransactionType.EXPENSE, row.type)
    }

    @Test
    fun theAmountOfACardRuleInNewTaiwanDollarsShowsNtAndOfAJpyRuleShowsJpyWithNoDecimals() {
        val card = w.card("玉山")
        w.recurring.create(w.cardRule(card, start = start, amount = 1_200, currency = Currency.TWD), w.today)
        w.recurring.create(w.cardRule(card, start = start, amount = 12_000, currency = Currency.JPY, rate = "0.215"), w.today)

        val texts = rows().map { it.amountText }

        assertEquals(listOf("JPY 12,000", "NT$ 1,200"), texts)
    }

    @Test
    fun aRuleWithoutACardShowsTheAccountNameAloneAndTheAmountInTheCurrencyOfTheAccount() {
        w.card("玉山")
        w.recurring.create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_200, w.bank.id, null, w.food.id, RecurringPeriod.MONTHLY, start,
            ),
            w.today,
        )

        val row = row()

        assertEquals("活存", row.accountText)
        assertEquals("NT$ 1,200", row.amountText)
        assertEquals(emptyList(), row.reasons)
        assertEquals(listOf("-"), row.reasonLines)
    }

    @Test
    fun anArchivedCardShowsItsReasonInTheDescriptionAndTheAccountColumnKeepsTheCardName() {
        val card = w.card("玉山")
        w.recurring.create(w.cardRule(card, start = start), w.today)
        w.cards.archive(card.id)

        val row = row()

        assertEquals(listOf("信用卡「玉山」已封存，暫不產生紀錄"), row.reasons)
        assertEquals(listOf("信用卡「玉山」已封存，暫不產生紀錄"), row.reasonLines)
        assertTrue(row.hasReasons)
        assertEquals("活存（玉山）", row.accountText)
    }

    @Test
    fun theReasonsOfAnArchivedAccountADisabledCategoryAndAnArchivedCardAreThreeLinesInThatOrder() {
        val card = w.card("玉山")
        w.recurring.create(w.cardRule(card, start = start), w.today)
        w.cards.archive(card.id)
        w.accounts.archive(w.bank.id)
        w.categories.disable(w.food.id)

        val row = row()

        assertEquals(
            listOf("帳戶「活存」已封存，暫不產生紀錄", "分類「餐飲」已停用，暫不產生紀錄", "信用卡「玉山」已封存，暫不產生紀錄"),
            row.reasonLines,
        )
    }

    @Test
    fun theRowsOfAUsdCardRuleATwdCardRuleAndARuleWithoutACardShowTheirCellsAndArchivingTheCardChangesOnlyTheReasonOfTheCardRules() {
        val card = w.card("玉山")
        w.recurring.create(w.cardRule(card, start = start, amount = 1_000, currency = Currency.USD), w.today)
        w.recurring.create(w.cardRule(card, start = start, amount = 1_234, currency = Currency.TWD), w.today)
        w.recurring.create(
            RecurringRuleDraft(TransactionType.EXPENSE, 100, w.bank.id, null, w.food.id, RecurringPeriod.MONTHLY, start),
            w.today,
        )

        fun byAmount() = rows().associateBy { it.amountText }
        val before = byAmount()
        assertEquals(setOf("USD 10.00", "NT$ 1,234", "NT$ 100"), before.keys)
        assertEquals("活存（玉山）", before.getValue("USD 10.00").accountText)
        assertEquals("活存（玉山）", before.getValue("NT$ 1,234").accountText)
        assertEquals("活存", before.getValue("NT$ 100").accountText)
        assertEquals(listOf(listOf("-"), listOf("-"), listOf("-")), before.values.map { it.reasonLines })

        w.cards.archive(card.id)

        val after = byAmount()
        assertEquals(listOf("信用卡「玉山」已封存，暫不產生紀錄"), after.getValue("USD 10.00").reasonLines)
        assertEquals(listOf("信用卡「玉山」已封存，暫不產生紀錄"), after.getValue("NT$ 1,234").reasonLines)
        assertEquals(listOf("-"), after.getValue("NT$ 100").reasonLines)
        assertEquals("活存（玉山）", after.getValue("USD 10.00").accountText)
        assertEquals("活存（玉山）", after.getValue("NT$ 1,234").accountText)
    }

    @Test
    fun aRenamedCardShowsItsNewNameInTheAccountCellOfTheRule() {
        val card = w.card("玉山")
        w.recurring.create(w.cardRule(card, start = start), w.today)
        assertEquals("活存（玉山）", row().accountText)

        w.cards.update(
            card.id,
            CardDraft("玉山Pro", card.boundAccountId, card.closingDay, card.dueDay, card.rewardRate, card.rewardAccountId, card.initialUnpaid),
        )

        assertEquals("活存（玉山Pro）", row().accountText)
    }

    @Test
    fun theReasonOfTheCardGoesAwayWhenTheCardIsRestored() {
        val card = w.card("玉山")
        w.recurring.create(w.cardRule(card, start = start), w.today)
        w.cards.archive(card.id)
        assertTrue(row().hasReasons)

        w.cards.unarchive(card.id)

        assertFalse(row().hasReasons)
        assertEquals(listOf("-"), row().reasonLines)
    }

    @Test
    fun theBlockerOfAnArchivedCardIsTheCardBlockerOfTheService() {
        val card = w.card("玉山")
        val rule = w.recurring.create(w.cardRule(card, start = start), w.today).rule
        w.cards.archive(card.id)

        assertEquals(listOf<RuleBlocker>(RuleBlocker.ArchivedCard(card.id)), w.recurring.blockers(w.recurring.get(rule.id)!!))
    }

    @Test
    fun aListWithoutTheCardServiceShowsTheAccountNameWithADashForTheCardName() {
        val card = w.card("玉山")
        w.recurring.create(w.cardRule(card, start = start), w.today)
        val plain = RecurringListModel(w.recurring, w.accounts, w.categories, today = { w.today })

        plain.open()
        val row = plain.load().rows.single()

        assertEquals("活存（-）", row.accountText)
    }
}
