package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The fee of a transfer rule in the rule form (週期紀錄-新增編輯.md 欄位說明 手續費, 匯率, 類型, 轉入金額 and 情境 點擊儲存; 週期紀錄.md 金額與匯率;
 * decisions D-97, D-98): where the field shows, its currency code, its messages, the rate of two accounts of one foreign currency with
 * a fee, the account changes, the type switch, the edit, and the save.
 */
class RecurringFormFeeTest {
    private val f = RuleFormFixture()
    private val fx = f.fx

    private fun feeMessage(m: RecurringFormModel) = m.view().errors[RecurringField.Fee]

    private fun rateMessage(m: RecurringFormModel) = m.view().errors[RecurringField.Rate]

    /** An add form of a transfer with no account chosen yet. */
    private fun bareTransfer(): RecurringFormModel {
        val m = f.opened()
        m.setType(TransactionType.TRANSFER)
        return m
    }

    private fun twdForm(amount: String = "10000") = f.transferForm(fx.bank, fx.cash, amount)

    private fun usdPair(amount: String = "100") = f.transferForm(f.usd, f.usdSavings, amount)

    private fun storedRuleOf(draft: RecurringRuleDraft) = fx.recurring.create(draft, fx.today).rule

    // ---- Where the field shows, and its default ----

    @Test
    fun theFeeFieldShowsForATransferOnlyWithItsLabelAndPlaceholderAndNoValueAndNoMessage() {
        val m = f.opened()
        assertFalse(m.view().showsFee, "expense")
        m.setType(TransactionType.INCOME)
        assertFalse(m.view().showsFee, "income")

        m.setType(TransactionType.TRANSFER)

        val view = m.view()
        assertTrue(view.showsFee, "transfer")
        assertEquals("手續費", view.feeLabel)
        assertEquals("選填手續費", view.feePlaceholder)
        assertEquals("", view.feeText)
        assertEquals("", view.form.feeText)
        assertNull(view.errors[RecurringField.Fee])
    }

    @Test
    fun aFreshTransferFormHasAnEmptyFeeAndNoRateFieldAndTheFirstOpenOfAnExpenseFormShowsNoFee() {
        val first = f.opened()
        assertFalse(first.view().showsFee)
        assertEquals("", first.state.form.feeText)

        val m = twdForm()

        assertEquals("", m.state.form.feeText)
        assertFalse(m.view().showsRate)
        assertNull(feeMessage(m))
        assertTrue(m.canSave)
    }

    @Test
    fun theFeeFieldTakesNoInputForAnExpenseOrAnIncome() {
        val expense = f.opened()
        expense.setFee("30")
        assertEquals("", expense.state.form.feeText)

        val income = f.opened()
        income.setType(TransactionType.INCOME)
        income.setFee("30")
        assertEquals("", income.state.form.feeText)
    }

    // ---- The unit: the currency code of the source account ----

    @Test
    fun theCurrencyCodeOfTheFeeIsThatOfTheSourceAccountAndThereIsNoneBeforeASourceIsChosen() {
        val m = bareTransfer()
        assertNull(m.view().feeCurrencyCode)
        assertNull(m.view().feePrefix)

        m.selectAccount(fx.bank.id)
        assertEquals("TWD", m.view().feeCurrencyCode)
        assertNull(m.view().feePrefix, "TWD shows no code before the number")

        m.selectAccount(f.usd.id)
        assertEquals("USD", m.view().feeCurrencyCode)
        assertEquals("USD", m.view().feePrefix)

        m.selectAccount(f.jpy.id)
        assertEquals("JPY", m.view().feePrefix)
    }

    @Test
    fun theCurrencyCodeOfTheFeeFollowsTheSourceAndNotTheTargetAccount() {
        val m = f.transferForm(fx.bank, f.usd)

        assertEquals("TWD", m.view().feeCurrencyCode)
        assertNull(m.view().feePrefix)
    }

    // ---- 欄位說明 手續費: no decimal check before a source account is selected ----

    @Test
    fun beforeASourceAccountIsSelectedTheDecimalsOfTheFeeAreNotChecked() {
        val m = bareTransfer()

        m.setFee("1.5")
        assertNull(feeMessage(m), "1.5")
        m.setFee("12.345")
        assertNull(feeMessage(m), "12.345")
        m.setFee("0.001")
        assertNull(feeMessage(m), "0.001")
        m.setFee("999999999")
        assertNull(feeMessage(m), "limit")
        m.setFee("")
        assertNull(feeMessage(m), "empty")
    }

    @Test
    fun beforeASourceAccountIsSelectedAFeeBelowZeroAndAFeeAboveTheLimitStillShowTheirMessages() {
        val m = bareTransfer()

        m.setFee("-1")
        assertEquals("手續費須為 0 或大於 0 的整數。", feeMessage(m), "below 0")
        m.setFee("1000000000")
        assertEquals("手續費不可超過 999,999,999。", feeMessage(m), "above the limit")
    }

    // ---- 欄位說明 手續費: a recheck after a source change ----

    @Test
    fun aFeeOf1Point5IsCheckedAgainWhenTheSourceAccountIsChosenAndWhenItChanges() {
        val m = bareTransfer()
        m.setFee("1.5")
        assertNull(feeMessage(m), "no source")

        m.selectAccount(fx.bank.id)
        assertEquals("手續費須為 0 或大於 0 的整數。", feeMessage(m), "TWD source")

        m.selectAccount(f.usd.id)
        assertNull(feeMessage(m), "USD source takes 2 decimals")

        m.selectAccount(f.jpy.id)
        assertEquals("手續費須為 0 或大於 0 的整數。", feeMessage(m), "JPY source")

        m.selectAccount(f.usdSavings.id)
        assertNull(feeMessage(m), "USD source again")
    }

    @Test
    fun aFeeWithThreeDecimalsGetsTheDecimalMessageAsSoonAsAnUsdSourceIsChosen() {
        val m = bareTransfer()
        m.setFee("1.234")

        m.selectAccount(f.usd.id)

        assertEquals("手續費須為 0 或大於 0 的數字，最多 2 位小數。", feeMessage(m))
    }

    // ---- 欄位說明 手續費: the messages and the range, per currency ----

    @Test
    fun aFeeOf1Point5OnATwdSourceShowsTheIntegerMessage() {
        val m = twdForm()

        m.setFee("1.5")

        assertEquals("手續費須為 0 或大於 0 的整數。", feeMessage(m))
        assertFalse(m.canSave)
    }

    @Test
    fun aTwdOrYenFeeBelowZeroOrWithDecimalsShowsTheIntegerMessage() {
        val twd = twdForm()
        val yen = f.transferForm(f.jpy, fx.bank, "1000")
        for (text in listOf("-1", "-0.5", "1.5", "0.1", "10.0")) {
            twd.setFee(text)
            assertEquals("手續費須為 0 或大於 0 的整數。", feeMessage(twd), "TWD $text")
            yen.setFee(text)
            assertEquals("手續費須為 0 或大於 0 的整數。", feeMessage(yen), "JPY $text")
        }
    }

    @Test
    fun anUsdFeeBelowZeroOrWithMoreThanTwoDecimalsShowsTheDecimalMessage() {
        val m = f.transferForm(f.usd, fx.bank, "100")

        for (text in listOf("-1", "-0.01", "1.234", "0.001")) {
            m.setFee(text)
            assertEquals("手續費須為 0 或大於 0 的數字，最多 2 位小數。", feeMessage(m), text)
        }
    }

    @Test
    fun aFeeAbove999999999ShowsTheUpperLimitMessageInEveryCurrency() {
        val twd = twdForm()
        val yen = f.transferForm(f.jpy, fx.bank, "1000")
        val usd = f.transferForm(f.usd, fx.bank, "100")

        twd.setFee("1000000000")
        yen.setFee("1000000000")
        usd.setFee("1000000000")
        usd.setFee("999999999.01")
        assertEquals("手續費不可超過 999,999,999。", feeMessage(twd), "TWD")
        assertEquals("手續費不可超過 999,999,999。", feeMessage(yen), "JPY")
        assertEquals("手續費不可超過 999,999,999。", feeMessage(usd), "USD 999,999,999.01")
        usd.setFee("1000000000")
        assertEquals("手續費不可超過 999,999,999。", feeMessage(usd), "USD 1,000,000,000")
    }

    @Test
    fun theLowerAndUpperLimitsThemselvesAreValidInEveryCurrency() {
        val twd = twdForm()
        val usd = f.transferForm(f.usd, fx.bank, "100")
        val yen = f.transferForm(f.jpy, fx.bank, "1000")

        for (text in listOf("", "0", "30", "999999999")) {
            twd.setFee(text)
            assertNull(feeMessage(twd), "TWD '$text'")
            yen.setFee(text)
            assertNull(feeMessage(yen), "JPY '$text'")
        }
        for (text in listOf("", "0", "0.00", "1.5", "1.50", "0.01", "999999999", "999999999.00")) {
            usd.setFee(text)
            assertNull(feeMessage(usd), "USD '$text'")
        }
    }

    @Test
    fun theMessageOfTheFeeShowsAtOnceAndAnEmptyFeeHasNone() {
        val m = twdForm()
        assertNull(feeMessage(m))

        m.setFee("1.5")
        assertEquals("手續費須為 0 或大於 0 的整數。", feeMessage(m))
        m.setFee("")
        assertNull(feeMessage(m))
        assertTrue(m.canSave)
    }

    @Test
    fun aFormWithAMessageOfTheFeeCannotBeSavedAndSavesAgainOnceTheFeeIsCorrected() {
        val m = twdForm()
        m.setFee("1.5")

        assertFalse(m.canSave)
        assertNull(m.beginSave())

        m.setFee("30")
        assertTrue(m.canSave)
        assertNotNull(m.beginSave())
    }

    @Test
    fun theTextsOfTheFeeAreThoseOfTheRecordForm() {
        assertEquals("手續費須為 0 或大於 0 的整數。", RecordFeeTexts.INTEGER_INVALID)
        assertEquals("手續費須為 0 或大於 0 的數字，最多 2 位小數。", RecordFeeTexts.DECIMAL_INVALID)
        assertEquals("手續費不可超過 999,999,999。", RecordFeeTexts.TOO_LARGE)
        assertEquals("手續費", RecordFeeTexts.FEE_LABEL)
        assertEquals("選填手續費", RecordFeeTexts.FEE_PLACEHOLDER)
    }

    // ---- 欄位說明 類型: a type switch clears the fee ----

    @Test
    fun aTypeSwitchClearsTheFeeTheAccountsAndTheRate() {
        val m = usdPair()
        m.setFee("1.00")
        m.setRate("31.8")

        m.setType(TransactionType.EXPENSE)

        assertEquals("", m.state.form.feeText)
        assertEquals("", m.state.form.rateText)
        assertNull(m.state.form.accountId)
        assertNull(m.state.form.toAccountId)
        m.setType(TransactionType.TRANSFER)
        assertEquals("", m.view().feeText, "the fee does not come back")
        assertNull(feeMessage(m))
    }

    @Test
    fun aTypeSwitchClearsAFeeThatShowsAMessage() {
        val m = twdForm()
        m.setFee("1.5")
        assertEquals("手續費須為 0 或大於 0 的整數。", feeMessage(m))

        m.setType(TransactionType.INCOME)
        m.setType(TransactionType.TRANSFER)

        assertNull(feeMessage(m))
        assertEquals("", m.state.form.feeText)
    }

    // ---- 欄位說明 匯率: two accounts of one foreign currency with a fee ----

    @Test
    fun twoUsdAccountsWithNoFeeShowNoRateField() {
        val m = usdPair()

        assertFalse(m.view().showsRate)
        assertFalse(m.view().showsAmountIn)
        assertTrue(m.canSave)
    }

    @Test
    fun aFeeOfEmptyOrZeroKeepsTheRateFieldHiddenForTwoUsdAccounts() {
        val m = usdPair()

        for (text in listOf("", "0", "0.0", "0.00", " 0 ")) {
            m.setFee(text)
            assertFalse(m.view().showsRate, "'$text'")
        }
    }

    @Test
    fun aFeeOf1Point00ShowsTheRateFieldForTwoUsdAccountsAndTheRuleCannotBeSavedWithoutIt() {
        val m = usdPair()

        m.setFee("1.00")

        val view = m.view()
        assertTrue(view.showsRate)
        assertEquals("1 USD = ? 新台幣", view.rateUnitText)
        assertEquals("匯率 *", view.rateLabel)
        assertEquals("請輸入匯率", view.ratePlaceholder)
        assertTrue(view.fetchRateEnabled)
        assertFalse(view.showsAmountIn, "one currency has no amount in")
        assertEquals("", view.form.rateText)
        assertFalse(m.canSave)
        assertNull(m.beginSave())
    }

    @Test
    fun theRequiredMessageOfTheRateShowsAfterTheUserEditedTheRateField() {
        val m = usdPair()
        m.setFee("1.00")
        assertNull(rateMessage(m), "no message before the user edits the field")

        m.setRate("")

        assertEquals("請輸入匯率。", rateMessage(m))
        assertFalse(m.canSave)
    }

    @Test
    fun theRateFieldThatAppearsAgainAfterTheFeeWentBackIsEmptyAndShowsNoMessage() {
        val m = usdPair()
        m.setFee("1.00")
        m.setRate("")
        assertEquals("請輸入匯率。", rateMessage(m))

        m.setFee("")
        m.setFee("2.00")

        assertTrue(m.view().showsRate)
        assertEquals("", m.state.form.rateText)
        assertNull(rateMessage(m))
        assertFalse(m.canSave)
    }

    @Test
    fun theRateOfAFeeRuleHasTheMessagesOfTheRateAndTheUpperLimit() {
        val m = usdPair()
        m.setFee("1.00")

        m.setRate("0")
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", rateMessage(m), "0")
        m.setRate("1.1234567")
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", rateMessage(m), "7 decimals")
        m.setRate("10000")
        assertEquals("匯率不可大於 9,999.999999。", rateMessage(m), "above the limit")
        m.setRate("9999.999999")
        assertNull(rateMessage(m), "the limit itself")
        m.setRate("31.8")
        assertNull(rateMessage(m))
        assertTrue(m.canSave)
    }

    @Test
    fun aFeeBackToEmptyOrZeroHidesTheRateFieldAndClearsIt() {
        for (back in listOf("", "0", "0.00")) {
            val m = usdPair()
            m.setFee("1.00")
            m.setRate("31.8")
            assertEquals("31.8", m.state.form.rateText)

            m.setFee(back)

            assertFalse(m.view().showsRate, "'$back'")
            assertEquals("", m.state.form.rateText, "'$back'")
            assertNull(rateMessage(m), "'$back'")
            assertTrue(m.canSave, "'$back'")
        }
    }

    @Test
    fun aFeeThatChangesBetweenTwoValuesAboveZeroKeepsTheRate() {
        val m = usdPair()
        m.setFee("1.00")
        m.setRate("31.8")

        m.setFee("2.50")

        assertTrue(m.view().showsRate)
        assertEquals("31.8", m.state.form.rateText)
    }

    @Test
    fun aFeeOfThreeDecimalsAboveZeroAsksForTheRateAndShowsItsOwnMessage() {
        val m = usdPair()

        m.setFee("1.234")

        assertTrue(m.view().showsRate)
        assertEquals("手續費須為 0 或大於 0 的數字，最多 2 位小數。", feeMessage(m))
        assertFalse(m.canSave)
    }

    @Test
    fun twoYenAccountsWithAFeeAskForTheRateToo() {
        val yen = f.jpy
        val yenSavings = fx.accounts.create("日圓二", AccountType.CURRENT, 0, currency = Currency.JPY, initialRate = f.rate("0.2"))
        val m = f.transferForm(yen, yenSavings, "10000")
        assertFalse(m.view().showsRate)

        m.setFee("220")

        assertTrue(m.view().showsRate)
        assertEquals("1 JPY = ? 新台幣", m.view().rateUnitText)
        assertFalse(m.canSave)
    }

    @Test
    fun twoTwdAccountsWithAFeeShowNoRateField() {
        val m = twdForm()

        m.setFee("30")

        assertFalse(m.view().showsRate)
        assertTrue(m.canSave)
    }

    @Test
    fun aTransferBetweenATwdAccountAndAForeignAccountShowsTheRateAndTheAmountInWhateverTheFee() {
        val m = f.transferForm(fx.bank, f.usd, "3200")
        assertTrue(m.view().showsRate)
        assertTrue(m.view().showsAmountIn)

        m.setFee("30")

        assertTrue(m.view().showsRate)
        assertTrue(m.view().showsAmountIn)
        assertEquals("轉出金額 *", m.view().amountLabel)
    }

    @Test
    fun theFetchRateButtonAsksTheRateOfTheCurrencyOfTwoAccountsWithAFee() {
        val m = usdPair()
        m.setFee("1.00")

        f.fetch(m)

        assertEquals(1, f.fetchCalls.size)
        assertEquals(Currency.USD, f.fetchCalls.single().first)
        assertEquals("32.15", m.state.form.rateText)
        assertTrue(m.canSave)
    }

    // ---- 欄位說明 匯率, 轉入帳戶: the account changes with a fee ----

    @Test
    fun anAccountChangeRechecksTheFeeAndNeverChangesItsText() {
        val m = usdPair()
        m.setFee("1.25")
        m.setRate("31.8")

        m.selectAccount(fx.bank.id)

        assertEquals("1.25", m.state.form.feeText)
        assertEquals("手續費須為 0 或大於 0 的整數。", feeMessage(m))
    }

    @Test
    fun aTargetAccountOfAnotherForeignCurrencyClearsTheRateAndHidesTheFieldAndKeepsTheFee() {
        val m = usdPair()
        m.setFee("1.00")
        m.setRate("31.8")

        m.selectToAccount(f.jpy.id)

        assertEquals("", m.state.form.rateText)
        assertFalse(m.view().showsRate)
        assertEquals("不支援兩種不同外幣之間的轉帳。", m.view().errors[RecurringField.ToAccount])
        assertEquals("1.00", m.state.form.feeText)
        assertFalse(m.canSave)
    }

    @Test
    fun aTargetAccountOfTwdKeepsTheRateOfTheSameCurrencyAndCalculatesTheAmountIn() {
        val m = usdPair("100")
        m.setFee("1.00")
        m.setRate("31.8")

        m.selectToAccount(fx.bank.id)

        assertTrue(m.view().showsRate)
        assertTrue(m.view().showsAmountIn)
        assertEquals("31.8", m.state.form.rateText)
        assertEquals("3180", m.state.form.amountInText)
    }

    @Test
    fun aSourceAccountOfTwdAfterAnUsdPairWithAFeeKeepsTheUsdRateOfTheCrossTransfer() {
        val m = usdPair("3180")
        m.setFee("1.00")
        m.setRate("31.8")

        m.selectAccount(fx.bank.id)

        assertTrue(m.view().showsAmountIn)
        assertEquals("31.8", m.state.form.rateText)
    }

    // ---- 點擊儲存: the stored values ----

    @Test
    fun aSaveOfATwdTransferWithAFeeOf30StoresTheFeeAndNoRateAndNoAmountIn() {
        val m = twdForm("10000")
        m.setFee("30")

        val outcome = f.save(m)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則。"), outcome)
        val rule = f.storedRule()
        assertEquals(30L, rule.fee)
        assertEquals(10_000L, rule.amount)
        assertNull(rule.rate)
        assertNull(rule.amountIn)
        assertEquals(TransactionType.TRANSFER, rule.type)
    }

    @Test
    fun aSaveWithNoFeeStoresFee0AndAFeeOf0StoresFee0() {
        val none = twdForm()
        f.save(none)
        assertEquals(0L, f.storedRule().fee)

        val zero = twdForm()
        zero.setFee("0")
        f.save(zero)
        assertEquals(listOf(0L, 0L), fx.recurring.list().map { it.fee })
    }

    @Test
    fun aSaveOfTwoUsdAccountsWithAFeeOf1Point00AndTheRateStoresTheFeeInCentsAndTheRate() {
        val m = usdPair("100")
        m.setFee("1.00")
        m.setRate("31.8")

        val outcome = f.save(m)

        assertIs<RecurringSaveOutcome.Saved>(outcome)
        val rule = f.storedRule()
        assertEquals(100L, rule.fee)
        assertEquals(10_000L, rule.amount)
        assertEquals(f.rate("31.8"), rule.rate)
        assertNull(rule.amountIn)
    }

    @Test
    fun aSaveOfTwoUsdAccountsWhoseFeeWentBackToEmptyStoresNoRateAndNoFee() {
        val m = usdPair("100")
        m.setFee("1.00")
        m.setRate("31.8")
        m.setFee("")

        f.save(m)

        val rule = f.storedRule()
        assertEquals(0L, rule.fee)
        assertNull(rule.rate)
    }

    @Test
    fun aSaveOfAnUsdSourceToTwdStoresTheFeeInCentsTheRateAndTheAmountIn() {
        val m = f.transferForm(f.usd, fx.bank, "100")
        m.setRate("32")
        m.setFee("1.50")

        f.save(m)

        val rule = f.storedRule()
        assertEquals(150L, rule.fee)
        assertEquals(f.rate("32"), rule.rate)
        assertEquals(3_200L, rule.amountIn)
    }

    @Test
    fun aSaveOfATwdSourceToUsdStoresTheTwdFeeTheRateAndTheAmountIn() {
        val m = f.transferForm(fx.bank, f.usd, "3200")
        m.setRate("32")
        m.setFee("30")

        f.save(m)

        val rule = f.storedRule()
        assertEquals(30L, rule.fee)
        assertEquals(f.rate("32"), rule.rate)
        assertEquals(10_000L, rule.amountIn)
    }

    @Test
    fun aSaveOfAYenSourceStoresAWholeYenFee() {
        val yenSavings = fx.accounts.create("日圓二", AccountType.CURRENT, 0, currency = Currency.JPY, initialRate = f.rate("0.2"))
        val m = f.transferForm(f.jpy, yenSavings, "10000")
        m.setFee("220")
        m.setRate("0.215")

        f.save(m)

        assertEquals(220L, f.storedRule().fee)
        assertEquals(f.rate("0.215"), f.storedRule().rate)
    }

    @Test
    fun aSaveThatStartsTodayGeneratesTheTransferWithTheFeeAndSaysSo() {
        val m = twdForm("10000")
        m.setFee("30")
        m.selectStartDate(fx.today)

        val outcome = f.save(m)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則，並產生 1 筆紀錄。"), outcome)
        assertEquals(listOf(30L), fx.records().map { it.fee })
        assertEquals(10_000L - 10_030L, fx.balanceOf(fx.bank.id))
    }

    @Test
    fun aFailedSaveKeepsTheFeeAndTheRateInTheFormAndStoresNothing() {
        val m = usdPair("100")
        m.setFee("1.00")
        m.setRate("31.8")
        fx.accounts.archive(f.usdSavings.id)

        val outcome = f.save(m)

        assertEquals("儲存失敗，帳戶(美元儲蓄)已封存，請重新選擇。", (outcome as RecurringSaveOutcome.Stay).message)
        assertEquals("1.00", m.state.form.feeText)
        assertEquals("31.8", m.state.form.rateText)
        assertNull(m.state.form.toAccountId)
        assertEquals(emptyList(), fx.recurring.list())
    }

    @Test
    fun theArchivedAccountIsCheckedBeforeTheWriteSoTheFeeIsNeverStoredForIt() {
        val m = twdForm()
        m.setFee("30")
        fx.accounts.archive(fx.cash.id)

        val outcome = f.save(m)

        assertIs<RecurringSaveOutcome.Stay>(outcome)
        assertEquals(emptyList(), fx.recurring.list())
        assertEquals(emptyList(), fx.records())
    }

    // ---- 編輯: the stored fee shows and saves ----

    private fun storedTwdRule(fee: Long = 30) = storedRuleOf(
        RecurringRuleDraft(TransactionType.TRANSFER, 10_000, fx.bank.id, fx.cash.id, null, RecurringPeriod.MONTHLY, f.start, fee = fee),
    )

    @Test
    fun theEditFormOfARuleWithAFeeShowsTheFeeWithoutSeparators() {
        val rule = storedTwdRule(fee = 1_234)

        val m = f.opened(rule.id)

        assertEquals("1234", m.state.form.feeText)
        assertEquals("1234", m.view().feeText)
        assertEquals("TWD", m.view().feeCurrencyCode)
        assertNull(feeMessage(m))
        assertTrue(m.canSave)
    }

    @Test
    fun theEditFormOfARuleWithoutAFeeShowsAnEmptyFee() {
        val rule = storedTwdRule(fee = 0)

        val m = f.opened(rule.id)

        assertEquals("", m.state.form.feeText)
        assertTrue(m.view().showsFee)
    }

    @Test
    fun theEditFormOfAnUsdPairWithAFeeShowsTheFeeWithTwoDecimalsAndTheRate() {
        val rule = storedRuleOf(
            RecurringRuleDraft(
                TransactionType.TRANSFER, 10_000, f.usd.id, f.usdSavings.id, null, RecurringPeriod.MONTHLY, f.start,
                rate = f.rate("31.8"), fee = 150,
            ),
        )

        val m = f.opened(rule.id)

        assertEquals("1.50", m.state.form.feeText)
        assertEquals("31.80", m.state.form.rateText, "a stored rate shows with at least two decimals")
        assertTrue(m.view().showsRate)
        assertEquals("USD", m.view().feeCurrencyCode)
        assertNull(rateMessage(m))
        assertTrue(m.canSave)
    }

    @Test
    fun theEditFormOfAnUsdPairWithoutAFeeShowsNoRateField() {
        val rule = storedRuleOf(
            RecurringRuleDraft(TransactionType.TRANSFER, 10_000, f.usd.id, f.usdSavings.id, null, RecurringPeriod.MONTHLY, f.start),
        )

        val m = f.opened(rule.id)

        assertFalse(m.view().showsRate)
        assertEquals("", m.state.form.feeText)
    }

    @Test
    fun anEditFormThatIsNotChangedLeavesAtOnceAndAChangedFeeAsksBeforeLeaving() {
        val rule = storedTwdRule()
        val unchanged = f.opened(rule.id)
        assertEquals(FormCancelResult.Leave, unchanged.tapCancel())

        val changed = f.opened(rule.id)
        changed.setFee("40")
        assertEquals(FormCancelResult.ShowDiscardDialog, changed.tapCancel())
    }

    @Test
    fun anEditThatChangesTheFeeSavesTheNewFeeAndKeepsTheOldRecordsFee() {
        val rule = storedRuleOf(
            RecurringRuleDraft(TransactionType.TRANSFER, 10_000, fx.bank.id, fx.cash.id, null, RecurringPeriod.MONTHLY, fx.today, fee = 30),
        )
        assertEquals(listOf(30L), fx.records().map { it.fee })
        val m = f.opened(rule.id)
        m.setFee("45")

        val outcome = f.save(m)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), outcome)
        assertEquals(45L, f.storedRule().fee)
        assertEquals(listOf(30L), fx.records().map { it.fee })
    }

    @Test
    fun aSaveOfTheUnchangedEditFormOfATwdRuleWithAFeeOf30KeepsTheFeeAndShowsTheUpdateMessage() {
        val rule = storedRuleOf(
            RecurringRuleDraft(TransactionType.TRANSFER, 10_000, fx.bank.id, fx.cash.id, null, RecurringPeriod.MONTHLY, fx.today, fee = 30),
        )
        assertEquals(listOf(30L), fx.records().map { it.fee })
        val m = f.opened(rule.id)
        assertEquals("30", m.state.form.feeText)
        assertTrue(m.view().showsFee)
        assertTrue(m.canSave)

        val outcome = f.save(m)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), outcome)
        assertEquals(30L, f.storedRule().fee)
        assertNull(f.storedRule().rate)
        assertEquals(10_000L, f.storedRule().amount)
        assertEquals(listOf(30L), fx.records().map { it.fee })
    }

    @Test
    fun aSaveOfTheUnchangedEditFormOfAnUsdPairWithAFeeOfUsd2Point50AndTheRate32Point15KeepsBothAndShowsTheUpdateMessage() {
        val rule = storedRuleOf(
            RecurringRuleDraft(
                TransactionType.TRANSFER, 10_000, f.usd.id, f.usdSavings.id, null, RecurringPeriod.MONTHLY, fx.today,
                rate = f.rate("32.15"), fee = 250,
            ),
        )
        assertEquals(listOf(250L), fx.records().map { it.fee })
        val m = f.opened(rule.id)
        assertEquals("2.50", m.state.form.feeText)
        assertEquals("32.15", m.state.form.rateText)
        assertTrue(m.view().showsRate)
        assertTrue(m.canSave)

        val outcome = f.save(m)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), outcome)
        assertEquals(250L, f.storedRule().fee)
        assertEquals(f.rate("32.15"), f.storedRule().rate)
        assertEquals(listOf(250L), fx.records().map { it.fee })
        assertEquals(emptyList(), f.fetchCalls)
    }

    @Test
    fun theSaveOfARuleBetweenTwoUsdAccountsWithAFeeAndTheRateOfTheRuleFetchesNoRateAndTheGeneratedTransferCopiesTheRate() {
        f.fetchAnswer = { fail("the rate fetch must not be called by a save or a generation") }
        val m = usdPair("100")
        m.selectStartDate(fx.today)
        m.setFee("1.00")
        m.setRate("32.15")

        val outcome = f.save(m)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則，並產生 1 筆紀錄。"), outcome)
        assertEquals(0, f.fetchCalls.size)
        val record = fx.records().single()
        assertEquals(100L, record.fee)
        assertEquals(f.rate("32.15"), record.rate)
    }

    @Test
    fun anEditThatEmptiesTheFeeStoresNoFee() {
        val rule = storedTwdRule(fee = 30)
        val m = f.opened(rule.id)
        m.setFee("")

        f.save(m)

        assertEquals(0L, f.storedRule().fee)
    }

    @Test
    fun anEditOfAnUsdPairThatEmptiesTheFeeHidesTheRateAndStoresNeitherTheFeeNorTheRate() {
        val rule = storedRuleOf(
            RecurringRuleDraft(
                TransactionType.TRANSFER, 10_000, f.usd.id, f.usdSavings.id, null, RecurringPeriod.MONTHLY, f.start,
                rate = f.rate("31.8"), fee = 150,
            ),
        )
        val m = f.opened(rule.id)

        m.setFee("")
        assertFalse(m.view().showsRate)
        assertEquals("", m.state.form.rateText)
        f.save(m)

        assertEquals(0L, f.storedRule().fee)
        assertNull(f.storedRule().rate)
    }

    @Test
    fun anEditThatAddsAFeeToAnUsdPairAsksForTheRateAndSavesItWithTheRate() {
        val rule = storedRuleOf(
            RecurringRuleDraft(TransactionType.TRANSFER, 10_000, f.usd.id, f.usdSavings.id, null, RecurringPeriod.MONTHLY, f.start),
        )
        val m = f.opened(rule.id)

        m.setFee("1.00")
        assertTrue(m.view().showsRate)
        assertFalse(m.canSave)
        m.setRate("31.8")
        f.save(m)

        assertEquals(100L, f.storedRule().fee)
        assertEquals(f.rate("31.8"), f.storedRule().rate)
    }

    @Test
    fun theFeeOfAnEditedRuleIsCheckedAgainstTheCurrencyOfItsStoredSourceAccount() {
        val rule = storedTwdRule()
        val m = f.opened(rule.id)

        m.setFee("1.5")

        assertEquals("手續費須為 0 或大於 0 的整數。", feeMessage(m))
        m.selectAccount(f.usd.id)
        assertNull(feeMessage(m))
    }

    @Test
    fun theTransferWithAFeeGeneratedByAnEditThatStartsTodayCopiesTheNewFee() {
        val rule = storedRuleOf(
            RecurringRuleDraft(TransactionType.TRANSFER, 10_000, fx.bank.id, fx.cash.id, null, RecurringPeriod.MONTHLY, CalendarDate(2027, 3, 1), fee = 30),
        )
        val m = f.opened(rule.id)
        m.setFee("55")
        m.selectStartDate(fx.today)

        val outcome = f.save(m)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新，並產生 1 筆紀錄。"), outcome)
        assertEquals(listOf(55L), fx.records().map { it.fee })
    }
}
