package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The transfer between a TWD account and a foreign account: 轉出金額, 匯率, 轉入金額, the account changes, and 取得匯率. */
class RecordFormTransferTest {
    private val f = RecordFormFixture()

    private fun errors(m: RecordFormModel) = f.base.validate(m.view().form)

    // ---- Which fields show ----

    @Test
    fun aTransferFromTwdToUsdShowsTheOutAmountLabelTheRateAndTheAmountIn() {
        val view = f.transferForm(f.twd("活存"), f.usd("美元")).view()

        assertEquals("轉出金額 *", view.amountLabel)
        assertEquals("TWD", view.amountCurrencyCode)
        assertTrue(view.showsRate)
        assertEquals("1 USD = ? 新台幣", view.rateUnitText)
        assertTrue(view.showsAmountIn)
        assertEquals("轉入金額 *", view.amountInLabel)
        assertEquals("請輸入轉入金額", view.amountInPlaceholder)
        assertEquals("USD", view.amountInCurrencyCode)
        assertTrue(view.fetchRateEnabled)
        assertFalse(view.showsTwdValue)
    }

    @Test
    fun aTransferFromUsdToTwdShowsTheOutAmountInUsdAndTheAmountInInTwd() {
        val view = f.transferForm(f.usd("美元"), f.twd("活存")).view()

        assertEquals("轉出金額 *", view.amountLabel)
        assertEquals("USD", view.amountCurrencyCode)
        assertEquals("1 USD = ? 新台幣", view.rateUnitText)
        assertEquals("TWD", view.amountInCurrencyCode)
        assertTrue(view.showsAmountIn)
    }

    @Test
    fun aTransferBetweenTwoAccountsOfOneCurrencyHasOneAmountAndNoRate() {
        listOf(f.twd("活存") to f.twd("現金"), f.usd("美元一") to f.usd("美元二")).forEach { (from, to) ->
            val view = f.transferForm(from, to).view()

            assertEquals("金額 *", view.amountLabel)
            assertFalse(view.showsRate)
            assertFalse(view.showsAmountIn)
            assertFalse(view.fetchRateEnabled)
            assertNull(view.toAccountError)
        }
    }

    // ---- 轉入金額 is calculated ----

    @Test
    fun theAmountInIsUsd100ForNt3215At32point15() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3,215")
        assertEquals("", m.view().form.amountInText)
        m.setRate("32.15")

        assertEquals("100.00", m.view().form.amountInText)
        assertEquals("32.15", m.view().form.rateText)
        assertTrue(m.view().canSave)
    }

    @Test
    fun theAmountInWaitsUntilTheOutAmountAndTheRateAreBothValid() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))

        m.setRate("32.15")
        assertEquals("", m.view().form.amountInText)
        m.setAmount("3215.5")
        assertEquals("", m.view().form.amountInText)
        m.setAmount("3215")
        assertEquals("100.00", m.view().form.amountInText)
        m.setRate("32.1234567")
        assertEquals("100.00", m.view().form.amountInText)
    }

    @Test
    fun theAmountInOfAUsdOutAmountIsTheOutAmountTimesTheRateRoundedToWholeTwd() {
        val m = f.transferForm(f.usd("美元"), f.twd("活存"))
        m.setAmount("100.00")
        m.setRate("32.15")
        assertEquals("3215", m.view().form.amountInText)

        m.setAmount("100.50")
        assertEquals("3231", m.view().form.amountInText)
        m.setAmount("100.60")
        assertEquals("3234", m.view().form.amountInText)
    }

    @Test
    fun aJpyOutAmountGivesTheAmountInInWholeTwd() {
        val m = f.transferForm(f.jpy("日圓"), f.twd("活存"))
        m.setAmount("1,000")
        m.setRate("0.215")

        assertEquals("215", m.view().form.amountInText)
    }

    @Test
    fun aTwdOutAmountToJpyGivesWholeJpy() {
        val m = f.transferForm(f.twd("活存"), f.jpy("日圓"))
        m.setAmount("215")
        m.setRate("0.215")

        assertEquals("1000", m.view().form.amountInText)
    }

    @Test
    fun aChangeOfTheOutAmountOrTheRateCalculatesTheAmountInAgainAndOverwritesAnEditedOne() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        m.setRate("32.15")
        m.setAmountIn("99.50")

        // The edit gave the rate 32.311558, so the new amount in is 6430 / 32.311558.
        m.setAmount("6430")
        assertEquals("199.00", m.view().form.amountInText)
        m.setRate("64.3")
        assertEquals("100.00", m.view().form.amountInText)
    }

    // ---- The rate is calculated from an edited amount in ----

    @Test
    fun theRateIs32point311558AfterTheAmountInChangesToUsd99point50() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        m.setRate("32.15")

        m.setAmountIn("99.50")

        assertEquals("32.311558", m.view().form.rateText)
        assertEquals("99.50", m.view().form.amountInText)
        assertNull(m.view().rateError)
        assertTrue(m.view().canSave)
    }

    @Test
    fun anEditedAmountInOfAUsdOutTransferCalculatesTheRateFromTheTwdAmountOverTheUsdAmount() {
        val m = f.transferForm(f.usd("美元"), f.twd("活存"))
        m.setAmount("100.00")
        m.setRate("32.15")

        m.setAmountIn("3,000")

        assertEquals("30.00", m.view().form.rateText)
        assertEquals("3,000", m.view().form.amountInText)
    }

    @Test
    fun theRateStaysWhileTheOutAmountOrTheAmountInIsEmptyOrNotValid() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setRate("32.15")

        m.setAmountIn("99.50")
        assertEquals("32.15", m.view().form.rateText)
        m.setAmount("3215")
        assertEquals("100.00", m.view().form.amountInText)
        m.setAmountIn("100.123")
        assertEquals("32.15", m.view().form.rateText)
        m.setAmountIn("")
        assertEquals("32.15", m.view().form.rateText)
        m.setAmount("")
        m.setAmountIn("99.50")
        assertEquals("32.15", m.view().form.rateText)
    }

    @Test
    fun aRateThatRoundsTo0Shows0WithItsMessageAndSaveIsOff() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("1")
        m.setRate("32.15")

        m.setAmountIn("99,999,999.99")

        val view = m.view()
        assertEquals("0", view.form.rateText)
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", view.rateError)
        assertFalse(view.canSave)
        assertEquals("99,999,999.99", view.form.amountInText)
    }

    // ---- Out-of-range amounts keep their value with the message ----

    @Test
    fun anAmountInAboveTheLimitKeepsTheCalculatedValueWithTheMessageAndSaveIsOff() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("999,999,999")
        m.setRate("0.5")

        val view = m.view()
        assertEquals("1999999998.00", view.form.amountInText)
        assertEquals("轉入金額不可超過 999,999,999.99。", view.amountInError)
        assertFalse(view.canSave)
        assertNull(view.amountError)
    }

    @Test
    fun anAmountInAbove999999999TwdKeepsTheCalculatedValueWithTheTwdMessage() {
        val m = f.transferForm(f.usd("美元"), f.twd("活存"))
        m.setAmount("31,200,000.00")
        m.setRate("32.15")

        val view = m.view()
        assertEquals("1003080000", view.form.amountInText)
        assertEquals("轉入金額不可超過 999,999,999。", view.amountInError)
        assertFalse(view.canSave)
    }

    @Test
    fun anAmountInBelowTheSmallestUnitKeepsTheCalculatedZeroWithTheMessage() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("1")
        m.setRate("1000")

        val view = m.view()
        assertEquals("0.00", view.form.amountInText)
        assertEquals("轉入金額須為大於 0 的數字，最多 2 位小數。", view.amountInError)
        assertFalse(view.canSave)
    }

    @Test
    fun anAmountInThatIsAboveTheLimitOfTheTargetShowsTheUpperLimitMessageAndSaveIsOff() {
        val m = f.transferForm(f.usd("美元"), f.twd("活存"))
        m.setAmount("999,999,999.99")
        m.setRate("9999.999999")

        val view = m.view()
        // USD 999,999,999.99 at the largest rate is NT$ 9,999,999,998,900: it fits in 64 bits, and it is above the limit of the amount.
        assertEquals("9999999998900", view.form.amountInText)
        assertEquals("轉入金額不可超過 999,999,999。", view.amountInError)
        assertFalse(view.canSave)
        m.setRate("32.15")
        assertEquals("轉入金額不可超過 999,999,999。", m.view().amountInError)
        m.setAmount("100.00")
        assertEquals("3215", m.view().form.amountInText)
        assertNull(m.view().amountInError)
        assertTrue(m.view().canSave)
    }

    @Test
    fun eachAmountInMessageShowsForItsConditionForTwdJpyAndUsdTargets() {
        val twdTarget = f.transferForm(f.usd("美元"), f.twd("活存"))
        val jpyTarget = f.transferForm(f.twd("活存二"), f.jpy("日圓"))
        val usdTarget = f.transferForm(f.twd("活存三"), f.usd("美元二"))
        listOf(twdTarget, jpyTarget).forEach { m ->
            assertEquals("請輸入轉入金額。", errors(m).amountIn)
            assertNull(m.view().amountInError)
            listOf("0", "1.5", "-3", "abc").forEach {
                m.setAmountIn(it)
                assertEquals("轉入金額須為大於 0 的整數。", m.view().amountInError, "text $it")
            }
            m.setAmountIn("1000000000")
            assertEquals("轉入金額不可超過 999,999,999。", m.view().amountInError)
            m.setAmountIn("999,999,999")
            assertNull(m.view().amountInError)
        }
        assertEquals("請輸入轉入金額。", errors(usdTarget).amountIn)
        listOf("0", "0.00", "100.123", "abc", "-1").forEach {
            usdTarget.setAmountIn(it)
            assertEquals("轉入金額須為大於 0 的數字，最多 2 位小數。", usdTarget.view().amountInError, "text $it")
        }
        usdTarget.setAmountIn("1000000000.00")
        assertEquals("轉入金額不可超過 999,999,999.99。", usdTarget.view().amountInError)
        usdTarget.setAmountIn("999,999,999.99")
        assertNull(usdTarget.view().amountInError)
    }

    @Test
    fun theOutAmountOfATransferFollowsTheCurrencyOfTheSourceAccount() {
        val fromTwd = f.transferForm(f.twd("活存"), f.usd("美元"))
        fromTwd.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999。", fromTwd.view().amountError)
        fromTwd.setAmount("3215.5")
        assertEquals("金額須為大於 0 的整數。", fromTwd.view().amountError)

        val fromUsd = f.transferForm(f.usd("美元二"), f.twd("現金"))
        fromUsd.setAmount("1000000000.00")
        assertEquals("金額不可超過 999,999,999.99。", fromUsd.view().amountError)
        fromUsd.setAmount("100.123")
        assertEquals("金額須為大於 0 的數字，最多 2 位小數。", fromUsd.view().amountError)
    }

    @Test
    fun theRateMessagesShowForATransferToo() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))

        assertEquals("請輸入匯率。", errors(m).rate)
        m.setRate("32.1234567")
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.view().rateError)
        m.setRate("0")
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.view().rateError)
    }

    // ---- 轉入帳戶 ----

    @Test
    fun twoDifferentForeignCurrenciesShowTheUnsupportedMessageAndSaveIsOff() {
        val m = f.transferForm(f.usd("美元"), f.jpy("日圓"))
        m.setAmount("100.00")

        val view = m.view()
        assertEquals("不支援兩種不同外幣之間的轉帳。", view.toAccountError)
        assertFalse(view.showsRate)
        assertFalse(view.showsAmountIn)
        assertFalse(view.canSave)
        assertEquals("金額 *", view.amountLabel)
        assertNull(m.beginSave())
    }

    @Test
    fun aMissingTargetAccountGivesItsRequiredMessageInValidation() {
        val usd = f.usd("美元")
        val m = f.opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(usd.id)

        assertEquals(usd.id, m.view().form.accountId)
        assertEquals("請選擇轉入帳戶。", errors(m).toAccount)
        val none = f.opened()
        none.setType(TransactionType.TRANSFER)
        assertEquals("請選擇轉出帳戶。", errors(none).account)
    }

    // ---- 變更帳戶 of a transfer, from the top of the table ----

    @Test
    fun twoDifferentForeignCurrenciesClearTheRateAndTheAmountInAndShowTheMessageOnTheTarget() {
        val usd = f.usd("美元")
        val jpy = f.jpy("日圓")
        val m = f.transferForm(f.twd("活存"), usd)
        m.setAmount("3215")
        m.setRate("32.15")
        assertEquals("100.00", m.view().form.amountInText)

        m.selectAccount(jpy.id)

        val view = m.view()
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.amountInText)
        assertFalse(view.showsRate)
        assertFalse(view.showsAmountIn)
        assertEquals("不支援兩種不同外幣之間的轉帳。", view.toAccountError)
        assertFalse(view.canSave)
        assertEquals("3215", view.form.amountText)
    }

    @Test
    fun twoAccountsOfOneForeignCurrencyClearTheRateAndTheAmountInAndTheOutAmountStaysTheAmount() {
        val usd = f.usd("美元")
        val usd2 = f.usd("美元二")
        val m = f.transferForm(f.twd("活存"), usd)
        m.setAmount("100")
        m.setRate("32.15")

        m.selectAccount(usd2.id)

        val view = m.view()
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.amountInText)
        assertEquals("金額 *", view.amountLabel)
        assertEquals("100", view.form.amountText)
        assertFalse(view.showsRate)
        assertNull(view.toAccountError)
    }

    @Test
    fun twoTwdAccountsClearTheRateAndTheAmountInAndKeepTheOutAmount() {
        val twd2 = f.twd("現金")
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        m.setRate("32.15")

        m.selectToAccount(twd2.id)

        val view = m.view()
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.amountInText)
        assertEquals("金額 *", view.amountLabel)
        assertEquals("3215", view.form.amountText)
        assertTrue(view.canSave)
    }

    @Test
    fun anotherForeignCurrencyOfTheTargetClearsTheRateAndTheAmountIn() {
        val jpy = f.jpy("日圓")
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        m.setRate("32.15")

        m.selectToAccount(jpy.id)

        val view = m.view()
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.amountInText)
        assertTrue(view.showsRate)
        assertEquals("1 JPY = ? 新台幣", view.rateUnitText)
        assertEquals("3215", view.form.amountText)
    }

    @Test
    fun anotherForeignCurrencyOfTheSourceClearsTheRateAndTheAmountIn() {
        val jpy = f.jpy("日圓")
        val m = f.transferForm(f.usd("美元"), f.twd("活存"))
        m.setAmount("100.00")
        m.setRate("32.15")

        m.selectAccount(jpy.id)

        assertEquals("", m.view().form.rateText)
        assertEquals("", m.view().form.amountInText)
        assertEquals("1 JPY = ? 新台幣", m.view().rateUnitText)
    }

    @Test
    fun anotherAccountOfTheSameForeignCurrencyKeepsTheRateAndTheAmountIn() {
        val usd2 = f.usd("美元二")
        val twd2 = f.twd("現金")
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        m.setRate("32.15")

        m.selectToAccount(usd2.id)
        assertEquals("32.15", m.view().form.rateText)
        assertEquals("100.00", m.view().form.amountInText)

        m.selectAccount(twd2.id)
        assertEquals("32.15", m.view().form.rateText)
        assertEquals("100.00", m.view().form.amountInText)
        assertEquals("轉出金額 *", m.view().amountLabel)
    }

    @Test
    fun theTargetAccountCannotBeChangedWhileTheRateIsFetchedAndCanAfterIt() = runTest {
        val usd = f.usd("美元")
        val usd2 = f.usd("美元二")
        val m = f.transferForm(f.twd("活存"), usd)
        val request = assertNotNull(m.beginFetchRate())

        m.selectToAccount(usd2.id)

        assertEquals(usd.id, m.view().form.toAccountId)
        m.finishFetchRate(request, m.performFetchRate(request))
        m.selectToAccount(usd2.id)
        assertEquals(usd2.id, m.view().form.toAccountId)
    }

    @Test
    fun whileTheRateOfATransferIsFetchedTheDateBothAccountFieldsAndSaveAreOffAndAreOnAgainAfterIt() = runTest {
        listOf("TWD to USD" to (f.twd("活存") to f.usd("美元")), "USD to TWD" to (f.usd("美元二") to f.twd("現金"))).forEach { (name, accounts) ->
            val (from, to) = accounts
            val m = f.transferForm(from, to)
            m.setAmount(if (from.currency == Currency.TWD) "3215" else "100.00")
            m.setRate("32.15")
            m.selectCategory(f.food.id)
            assertTrue(m.view().canSave, name)
            val before = m.view()
            assertTrue(before.dateEnabled, name)
            assertTrue(before.accountFieldsEnabled, name)

            val request = assertNotNull(m.beginFetchRate(), name)

            val during = m.view()
            assertTrue(during.fetchingRate, name)
            assertFalse(during.dateEnabled, name)
            assertFalse(during.accountFieldsEnabled, name)
            assertFalse(during.canSave, name)
            assertEquals(SaveButtonLook.DISABLED, during.saveButton, name)
            assertNull(m.beginSave(), name)
            m.finishFetchRate(request, m.performFetchRate(request))

            val after = m.view()
            assertFalse(after.fetchingRate, name)
            assertTrue(after.dateEnabled, name)
            assertTrue(after.accountFieldsEnabled, name)
            assertTrue(after.canSave, name)
            assertEquals(SaveButtonLook.ENABLED, after.saveButton, name)
        }
    }

    @Test
    fun loadShowsTheStoredAmountsOfATwdToUsdTransferInTheirOwnCurrencies() {
        val m = f.transferForm(f.twd("活存", balance = 100_000), f.usd("美元"))
        m.setAmount("3215")
        m.setRate("32.15")
        assertIs<SaveOutcome.Saved>(f.save(m))
        val id = f.transactionRepo.getAll().single().id

        val form = assertNotNull(f.base.load(id))

        assertEquals("3215", form.amountText)
        assertEquals("100.00", form.amountInText)
        assertEquals("32.15", form.rateText)
    }

    @Test
    fun loadShowsTheStoredAmountsOfAUsdToTwdTransferInTheirOwnCurrencies() {
        val m = f.transferForm(f.usd("美元", balanceMinor = 100_000), f.twd("活存"))
        m.setAmount("100.00")
        m.setRate("32.15")
        assertIs<SaveOutcome.Saved>(f.save(m))
        val id = f.transactionRepo.getAll().single().id

        val form = assertNotNull(f.base.load(id))

        assertEquals("100.00", form.amountText)
        assertEquals("3215", form.amountInText)
        assertEquals("32.15", form.rateText)
    }

    @Test
    fun theStageOneSourceAccountChangeKeepsTheRateOfTheSameForeignCurrencyAndClearsItOtherwise() {
        val twd = f.twd("活存")
        val usd = f.usd("美元")
        val usd2 = f.usd("美元二")
        val jpy = f.jpy("日圓")
        val form = TransactionForm(TransactionType.EXPENSE, f.today, "30.00", usd.id, null, f.food.id, "", rateText = "32.15")

        assertEquals("32.15", f.base.selectFromAccount(form, usd2.id).rateText)
        assertEquals("", f.base.selectFromAccount(form, jpy.id).rateText)
        assertEquals("", f.base.selectFromAccount(form, twd.id).rateText)
    }

    @Test
    fun theStageOneTargetAccountChangeKeepsTheRateAndTheAmountInOfTheSameForeignCurrencyAndClearsThemOtherwise() {
        val twd = f.twd("活存")
        val usd = f.usd("美元")
        val usd2 = f.usd("美元二")
        val jpy = f.jpy("日圓")
        val form = TransactionForm(
            TransactionType.TRANSFER, f.today, "3215", twd.id, usd.id, null, "", rateText = "32.15", amountInText = "100.00",
        )

        val same = f.base.selectToAccount(form, usd2.id)
        assertEquals("32.15", same.rateText)
        assertEquals("100.00", same.amountInText)
        val other = f.base.selectToAccount(form, jpy.id)
        assertEquals("", other.rateText)
        assertEquals("", other.amountInText)
        val local = f.base.selectToAccount(form, f.twd("現金").id)
        assertEquals("", local.rateText)
        assertEquals("", local.amountInText)
    }

    @Test
    fun theSourceChosenAsTheTargetClearsTheTargetAndWithItTheRateAndTheAmountIn() {
        val usd = f.usd("美元")
        val m = f.transferForm(f.twd("活存"), usd)
        m.setAmount("3215")
        m.setRate("32.15")

        m.selectAccount(usd.id)

        assertNull(m.view().form.toAccountId)
        assertEquals("", m.view().form.rateText)
        assertEquals("", m.view().form.amountInText)
        assertEquals("請選擇轉入帳戶。", m.view().toAccountError)
    }

    @Test
    fun changingTheDateOfATransferKeepsTheRateAndTheAmountIn() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        m.setRate("32.15")

        m.setDate(CalendarDate(2026, 10, 1))

        assertEquals("32.15", m.view().form.rateText)
        assertEquals("100.00", m.view().form.amountInText)
    }

    @Test
    fun switchingToATransferKeepsTheAmountAndClearsTheRate() {
        val usd = f.usd("美元")
        val m = f.expenseForm(usd)
        m.setAmount("30.00")
        m.setRate("32.15")

        m.setType(TransactionType.TRANSFER)

        assertEquals("30.00", m.view().form.amountText)
        assertEquals("", m.view().form.rateText)
    }

    // ---- 取得匯率 of a transfer ----

    @Test
    fun aFetchedRateOfATransferCalculatesTheAmountInWhenTheOutAmountIsValid() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        f.fetchAnswer = { RateFetchResult.Success(f.rate("32.15")) }

        f.fetch(m)

        assertEquals("32.15", m.view().form.rateText)
        assertEquals("100.00", m.view().form.amountInText)
        assertEquals(listOf(Triple(Currency.USD, f.today, f.today)), f.fetchCalls)
    }

    @Test
    fun aFetchedRateKeepsTheAmountInEmptyWhileTheOutAmountIsEmpty() {
        val m = f.transferForm(f.usd("美元"), f.twd("活存"))
        f.fetchAnswer = { RateFetchResult.Success(f.rate("32.15")) }

        f.fetch(m)

        assertEquals("32.15", m.view().form.rateText)
        assertEquals("", m.view().form.amountInText)
        assertEquals(Currency.USD, f.fetchCalls.single().first)
    }

    @Test
    fun theFailureMessagesOfATransferNameTheForeignCurrencyAndKeepTheRateAndTheAmountIn() {
        val m = f.transferForm(f.twd("活存"), f.jpy("日圓"))
        m.setAmount("215")
        m.setRate("0.215")
        f.fetchAnswer = { RateFetchResult.NoRateForDate }

        f.fetch(m)

        assertEquals(RecordBanner("查無 JPY 於 2026/11/21 的匯率，請手動輸入匯率。", null), m.view().banner)
        assertEquals("0.215", m.view().form.rateText)
        assertEquals("1000", m.view().form.amountInText)
    }

    @Test
    fun aFetchedRateAboveTheFieldLimitInATransferLeavesTheAmountInAsItWasWithTheFieldMessage() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        m.setRate("32.15")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(Long.MAX_VALUE)) }

        f.fetch(m)

        assertEquals("9223372036854.775807", m.view().form.rateText)
        assertEquals("匯率不可大於 9,999.999999。", m.view().rateError)
        assertEquals("100.00", m.view().form.amountInText)
        assertFalse(m.view().canSave)
    }

    // ---- Save and edit ----

    @Test
    fun aTwdToUsdTransferSavesTheOutAmountTheAmountInAndTheRateAndMovesBothBalances() {
        val bank = f.twd("活存", 10_000)
        val usd = f.usd("美元", balanceMinor = 50_000)
        val m = f.transferForm(bank, usd)
        m.setAmount("3215")
        m.setRate("32.15")

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), f.save(m))

        val stored = f.transactionRepo.getAll().single()
        assertEquals(3215, stored.amount)
        assertEquals(10_000, stored.amountIn)
        assertEquals(f.rate("32.15"), stored.rate)
        assertEquals(6_785, f.balances.balanceOf(bank.id))
        assertEquals(60_000, f.balances.balanceOf(usd.id))
    }

    @Test
    fun anEditedAmountInSavesTheRecalculatedRateAndTheEditedAmountIn() {
        val bank = f.twd("活存", 10_000)
        val usd = f.usd("美元", balanceMinor = 50_000)
        val m = f.transferForm(bank, usd)
        m.setAmount("3215")
        m.setRate("32.15")
        m.setAmountIn("99.50")

        f.save(m)

        val stored = f.transactionRepo.getAll().single()
        assertEquals(f.rate("32.311558"), stored.rate)
        assertEquals(9_950, stored.amountIn)
        assertEquals(59_950, f.balances.balanceOf(usd.id))
    }

    @Test
    fun aUsdToTwdTransferSavesTheUsdOutAmountAndTheTwdAmountIn() {
        val usd = f.usd("美元", balanceMinor = 50_000)
        val bank = f.twd("活存", 0)
        val m = f.transferForm(usd, bank)
        m.setAmount("100.00")
        m.setRate("32.15")

        f.save(m)

        val stored = f.transactionRepo.getAll().single()
        assertEquals(10_000, stored.amount)
        assertEquals(3215, stored.amountIn)
        assertEquals(40_000, f.balances.balanceOf(usd.id))
        assertEquals(3215, f.balances.balanceOf(bank.id))
    }

    @Test
    fun aTransferOfOneForeignCurrencySavesOneAmountAndNoRate() {
        val a = f.usd("美元一", balanceMinor = 50_000)
        val b = f.usd("美元二")
        val m = f.transferForm(a, b)
        m.setAmount("100.00")

        f.save(m)

        val stored = f.transactionRepo.getAll().single()
        assertNull(stored.rate)
        assertNull(stored.amountIn)
        assertEquals(10_000, f.balances.balanceOf(b.id))
    }

    @Test
    fun editShowsTheStoredOutAmountAmountInAndRateAndTheSaveUpdatesTheSaveTime() {
        val bank = f.twd("活存", 10_000)
        val usd = f.usd("美元", balanceMinor = 50_000)
        f.transactions.add(
            TransactionDraft(
                TransactionType.TRANSFER, f.today, 3215, bank.id, toAccountId = usd.id, rate = f.rate("32.15"), amountIn = 10_000,
            ),
        )
        val stored = f.transactionRepo.getAll().single()
        val m = f.opened(stored.id)

        val view = m.view()
        assertEquals("3215", view.form.amountText)
        assertEquals("100.00", view.form.amountInText)
        assertEquals("32.15", view.form.rateText)
        assertEquals("轉出金額 *", view.amountLabel)
        assertTrue(view.showsAmountIn)

        m.setAmountIn("99.50")
        assertEquals("32.311558", m.view().form.rateText)
        assertIs<SaveOutcome.Saved>(f.save(m))

        val updated = f.transactionRepo.get(stored.id)!!
        assertEquals(9_950, updated.amountIn)
        assertEquals(f.rate("32.311558"), updated.rate)
        assertTrue(updated.savedAt > stored.savedAt)
    }

    @Test
    fun theDialogLineOfAUsdToTwdTransferNamesTheUsdBalanceAfter() {
        val usd = f.usd("美元", balanceMinor = 15_000, minimumMinor = 10_000)
        val bank = f.twd("活存")
        val m = f.transferForm(usd, bank)
        m.setAmount("70.00")
        m.setRate("32.15")

        val outcome = f.save(m)

        assertEquals(
            listOf("美元：儲存後餘額 USD 80.00，存款下限 USD 100.00"),
            assertIs<SaveOutcome.ConfirmMinimum>(outcome).lines.map { it.text },
        )
        assertTrue(f.transactionRepo.getAll().isEmpty())
    }

    @Test
    fun aTwdSourceOfAForeignTransferListsTheTwdLineInTwd() {
        val bank = f.twd("活存", 5_000, minimum = 2_000)
        val usd = f.usd("美元")
        val m = f.transferForm(bank, usd)
        m.setAmount("3215")
        m.setRate("32.15")

        val outcome = f.save(m)

        assertEquals(
            listOf("活存：儲存後餘額 NT$ 1,785，存款下限 NT$ 2,000"),
            assertIs<SaveOutcome.ConfirmMinimum>(outcome).lines.map { it.text },
        )
    }

    @Test
    fun aTransferThatIsNotCompleteCannotBeSavedAndStartsNothing() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        assertNull(m.beginSave())

        m.setRate("32.15")

        assertNotNull(m.beginSave())
    }
}
