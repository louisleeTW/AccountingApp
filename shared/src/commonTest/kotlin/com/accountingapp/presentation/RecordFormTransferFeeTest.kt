package com.accountingapp.presentation

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fee of a transfer in the record form (收支紀錄.md 使用流程 step 13, 轉帳手續費; 收支紀錄-新增編輯.md 表單 欄位「手續費」「匯率」「類型」,
 * 情境「變更帳戶」「修改手續費」, 存款下限確認 Dialog; decisions D-96, D-97): where the field shows, its messages, the rate of two accounts of one
 * foreign currency, the account changes, the edit, and the minimum balance dialog with the amount out plus the fee.
 */
class RecordFormTransferFeeTest {
    private val f = RecordFormFixture()

    private fun errors(m: RecordFormModel) = f.base.validate(m.view().form)

    private fun jpyPair(): Pair<Account, Account> = f.jpy("日圓一") to f.jpy("日圓二")

    private fun usdPair(): Pair<Account, Account> = f.usd("美元一", balanceMinor = 50_000) to f.usd("美元二")

    private fun addTransfer(
        from: Account,
        to: Account,
        amount: Long,
        fee: Long,
        rate: String? = null,
        amountIn: Long? = null,
    ): String {
        f.transactions.add(
            TransactionDraft(
                TransactionType.TRANSFER, f.today, amount, from.id, toAccountId = to.id, fee = fee,
                rate = rate?.let(f::rate), amountIn = amountIn,
            ),
        )
        return f.transactionRepo.getAll().single().id
    }

    // ---- Where the field shows (表單 手續費: 類型為轉帳時顯示) ----

    @Test
    fun theFeeFieldShowsForATransferOnlyWithItsLabelAndPlaceholderAndNoValue() {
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
        assertNull(view.feeError)
    }

    @Test
    fun aFreshTransferFormHasAnEmptyFeeNoMessageAndNoRateAndTheFirstOpenShowsNoFeeForAnExpense() {
        val first = f.opened()
        assertFalse(first.view().showsFee)
        assertEquals("", first.view().form.feeText)

        val m = f.transferForm(f.twd("活存"), f.twd("現金"))

        assertEquals("", m.view().form.feeText)
        assertNull(m.view().feeError)
        assertFalse(m.view().showsRate)
        assertFalse(m.view().canSave)
    }

    @Test
    fun theFeeFieldTakesNoInputOutsideATransfer() {
        val m = f.expenseForm(f.twd("活存"))

        m.setFee("15")

        assertEquals("", m.view().form.feeText)
        assertFalse(m.view().showsFee)
    }

    @Test
    fun theFeeFieldShowsTheCurrencyCodeOfTheSourceAccountAndNoneBeforeASourceIsChosen() {
        val twd = f.twd("活存")
        val usd = f.usd("美元")
        val jpy = f.jpy("日圓")
        val m = f.opened()
        m.setType(TransactionType.TRANSFER)
        assertNull(m.view().feeCurrencyCode)

        m.selectToAccount(twd.id)
        assertNull(m.view().feeCurrencyCode, "the target account does not give the unit")
        m.selectAccount(usd.id)
        assertEquals("USD", m.view().feeCurrencyCode)
        m.selectAccount(jpy.id)
        assertEquals("JPY", m.view().feeCurrencyCode)
        m.selectAccount(twd.id)
        assertEquals("TWD", m.view().feeCurrencyCode)
    }

    @Test
    fun theCurrencyCodeOfTheFeeIsThatOfTheSourceAccountAlsoWhenTheTargetIsAnotherCurrency() {
        assertEquals("USD", f.transferForm(f.usd("美元"), f.twd("活存")).view().feeCurrencyCode)
        assertEquals("TWD", f.transferForm(f.twd("現金"), f.usd("美元二")).view().feeCurrencyCode)
    }

    // ---- 類型: switching the type clears the fee ----

    @Test
    fun aTypeSwitchClearsTheFeeAndItDoesNotComeBack() {
        val m = f.transferForm(f.twd("活存"), f.twd("現金"))
        m.setAmount("100")
        m.setFee("15")
        assertEquals("15", m.view().form.feeText)

        m.setType(TransactionType.EXPENSE)
        assertEquals("", m.view().form.feeText)
        assertEquals("100", m.view().form.amountText, "the amount stays")
        m.setType(TransactionType.TRANSFER)
        assertEquals("", m.view().form.feeText)
        assertEquals("", m.view().feeText)
    }

    @Test
    fun aTypeSwitchToIncomeClearsTheFeeToo() {
        val m = f.transferForm(f.twd("活存"), f.twd("現金"))
        m.setFee("15")

        m.setType(TransactionType.INCOME)

        assertEquals("", m.view().form.feeText)
    }

    @Test
    fun aTypeSwitchClearsTheFeeWithItsRateOfTwoAccountsOfOneForeignCurrency() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setFee("1.00")
        m.setRate("32.15")

        m.setType(TransactionType.EXPENSE)
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(a.id)
        m.selectToAccount(b.id)

        assertEquals("", m.view().form.feeText)
        assertFalse(m.view().showsRate)
        assertEquals("", m.view().form.rateText)
    }

    // ---- The messages of the field ----

    @Test
    fun aTwdSourceTakesAWholeFeeFrom0AndNamesTheIntegerAndTheLimitInItsMessages() {
        val m = f.transferForm(f.twd("活存"), f.twd("現金"))
        m.setAmount("100")

        listOf("1.5", "10.00", "-1", "-0.5", "abc", "1e3", "--1", ".").forEach {
            m.setFee(it)
            assertEquals("手續費須為 0 或大於 0 的整數。", m.view().feeError, "text $it")
            assertFalse(m.view().canSave, "text $it")
        }
        m.setFee("1000000000")
        assertEquals("手續費不可超過 999,999,999。", m.view().feeError)
        m.setFee("999,999,999")
        assertNull(m.view().feeError)
        listOf("", "0", "00", "15", " 15 ", "1,500").forEach {
            m.setFee(it)
            assertNull(m.view().feeError, "text '$it'")
            assertTrue(m.view().canSave, "text '$it'")
        }
    }

    @Test
    fun aJpyAndAKrwSourceTakeAWholeFeeLikeTwd() {
        listOf(Currency.JPY, Currency.KRW).forEach { currency ->
            val m = f.transferForm(f.foreign("來源${currency.name}", currency), f.foreign("目標${currency.name}", currency))
            m.setAmount("100")
            m.setFee("5")
            m.setRate("0.215")

            m.setFee("1.5")
            assertEquals("手續費須為 0 或大於 0 的整數。", m.view().feeError, currency.name)
            m.setFee("-1")
            assertEquals("手續費須為 0 或大於 0 的整數。", m.view().feeError, currency.name)
            m.setFee("1000000000")
            assertEquals("手續費不可超過 999,999,999。", m.view().feeError, currency.name)
            m.setFee("999999999")
            assertNull(m.view().feeError, currency.name)
        }
    }

    @Test
    fun aUsdSourceTakesAFeeWithAtMostTwoDecimalsAndNamesTheDecimalsAndTheLimitInItsMessages() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)

        listOf("1.234", "0.001", "-0.01", "-1", "abc", "1.2.3").forEach {
            m.setFee(it)
            assertEquals("手續費須為 0 或大於 0 的數字，最多 2 位小數。", m.view().feeError, "text $it")
        }
        m.setFee("1000000000")
        assertEquals("手續費不可超過 999,999,999。", m.view().feeError)
        listOf("", "0", "0.00", "1", "1.5", "1.00", "0.01", "999,999,999", "999999999.00").forEach {
            m.setFee(it)
            assertNull(m.view().feeError, "text '$it'")
        }
    }

    @Test
    fun aDecimalSourceFeeAbove999999999WholeUnitsIsOverTheLimitAlsoWithCents() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)

        listOf("999999999.01", "999,999,999.99", "1000000000.00", "99999999999999999999").forEach {
            m.setFee(it)
            assertEquals("手續費不可超過 999,999,999。", m.view().feeError, "text $it")
        }
    }

    @Test
    fun aFeeAboveWhatAnIntegerHoldsGetsTheLimitMessageForEveryCurrency() {
        val bank = f.twd("活存")
        val m = f.transferForm(bank, f.twd("現金"))

        m.setFee("99999999999999999999")
        assertEquals("手續費不可超過 999,999,999。", m.view().feeError)
        m.setFee("-99999999999999999999")
        assertEquals("手續費須為 0 或大於 0 的整數。", m.view().feeError, "a negative number is a format error, not a limit error")
    }

    @Test
    fun theFormatOfTheFeeIsCheckedBeforeItsRange() {
        val bank = f.twd("活存")
        val m = f.transferForm(bank, f.twd("現金"))
        m.setFee("1000000000.5")
        assertEquals("手續費須為 0 或大於 0 的整數。", m.view().feeError, "TWD")

        val (a, b) = usdPair()
        val usd = f.transferForm(a, b)
        usd.setFee("1000000000.123")
        assertEquals("手續費須為 0 或大於 0 的數字，最多 2 位小數。", usd.view().feeError, "USD")
    }

    @Test
    fun noDecimalCheckBeforeASourceAccountIsChosen() {
        val bank = f.twd("活存")
        val m = f.opened()
        m.setType(TransactionType.TRANSFER)

        listOf("1.5", "1.234", "0.001", "15", "0", "").forEach {
            m.setFee(it)
            assertNull(m.view().feeError, "text '$it'")
        }
        listOf("-1", "-0.5", "abc", ".").forEach {
            m.setFee(it)
            assertEquals("手續費須為 0 或大於 0 的整數。", m.view().feeError, "text $it")
        }
        m.setFee("1000000000")
        assertEquals("手續費不可超過 999,999,999。", m.view().feeError)
        m.setFee("999999999.5")
        assertEquals("手續費不可超過 999,999,999。", m.view().feeError)
        m.setFee("999999999")
        assertNull(m.view().feeError)
        m.setFee("1.5")
        m.selectAccount(bank.id)
        assertEquals("手續費須為 0 或大於 0 的整數。", m.view().feeError, "the choice of a TWD source checks the decimals")
        assertEquals("1.5", m.view().form.feeText)
    }

    @Test
    fun theMessageOfTheFeeIsAFieldMessageThatShowsAtOnceAndLeavesTheOtherFieldsAlone() {
        val m = f.transferForm(f.twd("活存"), f.twd("現金"))
        m.setAmount("100")

        m.setFee("1.5")

        assertEquals("手續費須為 0 或大於 0 的整數。", m.view().feeError)
        assertEquals("手續費須為 0 或大於 0 的整數。", errors(m).fee)
        assertNull(m.view().amountError)
        assertNull(m.view().toAccountError)
        assertFalse(errors(m).canSave)
        assertNull(m.beginSave())
    }

    @Test
    fun anInvalidAmountAndAnInvalidFeeShowTheirOwnMessagesTogetherAndTheAmountMessageStaysWhenTheFeeIsFixed() {
        val m = f.transferForm(f.twd("活存", 10_000), f.twd("現金", 2_000))

        m.setAmount("1.5")
        m.setFee("1.5")

        val both = m.view()
        assertEquals("金額須為大於 0 的整數。", both.amountError)
        assertEquals("手續費須為 0 或大於 0 的整數。", both.feeError)
        assertFalse(both.canSave)
        assertNull(m.beginSave())

        m.setFee("15")

        val feeFixed = m.view()
        assertEquals("金額須為大於 0 的整數。", feeFixed.amountError)
        assertNull(feeFixed.feeError)
        assertFalse(feeFixed.canSave)
        assertNull(m.beginSave())
    }

    @Test
    fun anEmptyFeeAndZeroNeedNoMessageAndAreNoFee() {
        val bank = f.twd("活存", 10_000)
        val m = f.transferForm(bank, f.twd("現金"))
        m.setAmount("100")

        m.setFee("")
        assertNull(m.view().feeError)
        assertTrue(m.view().canSave)
        m.setFee("0")
        assertNull(m.view().feeError)
        assertTrue(m.view().canSave)
    }

    // ---- Two accounts of one foreign currency: the rate follows the fee (情境「修改手續費」) ----

    @Test
    fun typingTheFee1point00BetweenTwoUsdAccountsShowsTheRateWithAnEmptyRateAndClearingTheFeeHidesIt() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        assertFalse(m.view().showsRate)

        m.setFee("1.00")

        val shown = m.view()
        assertTrue(shown.showsRate)
        assertEquals("", shown.form.rateText)
        assertEquals("1 USD = ? 新台幣", shown.rateUnitText)
        assertTrue(shown.fetchRateEnabled)
        assertFalse(shown.showsAmountIn)
        assertEquals("金額 *", shown.amountLabel)
        assertNull(shown.rateError, "the empty rate shows no message until the user types in it")
        m.setFee("")
        assertFalse(m.view().showsRate)
        assertFalse(m.view().fetchRateEnabled)
    }

    @Test
    fun theFeeFromEmptyOr0ToMoreThan0ShowsTheRateAndBackToEmptyOr0HidesItAndClearsTheRate() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setAmount("100.00")

        listOf("" to "1", "0" to "0.01", "0.00" to "5").forEach { (zero, positive) ->
            m.setFee(zero)
            assertFalse(m.view().showsRate, "fee '$zero'")
            m.setFee(positive)
            assertTrue(m.view().showsRate, "fee $positive")
            assertEquals("", m.view().form.rateText, "the rate of fee $positive is empty")
            m.setRate("31.80")
            assertEquals("31.80", m.view().form.rateText)
            m.setFee(zero)
            assertFalse(m.view().showsRate, "fee '$zero' hides it again")
            assertEquals("", m.view().form.rateText, "the rate is cleared with fee '$zero'")
        }
    }

    @Test
    fun aFeeThatStaysAboveZeroKeepsTheRateWhateverTheNewFee() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setFee("1.00")
        m.setRate("31.80")

        m.setFee("2.50")
        assertEquals("31.80", m.view().form.rateText)
        m.setFee("1.234")
        assertTrue(m.view().showsRate, "a fee above 0 with too many decimals still asks for the rate")
        assertEquals("31.80", m.view().form.rateText)
        assertEquals("手續費須為 0 或大於 0 的數字，最多 2 位小數。", m.view().feeError)
    }

    @Test
    fun aFeeThatIsNotAnumberAbove0AsksForNoRate() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)

        listOf("-5", "-0.01", "abc", ".", "-", "0", "0.00", "").forEach {
            m.setFee(it)
            assertFalse(m.view().showsRate, "fee '$it'")
        }
        m.setFee("0.01")
        assertTrue(m.view().showsRate)
    }

    @Test
    fun theFeeBetweenTwoJpyAccountsAsksForTheRateToo() {
        val (a, b) = jpyPair()
        val m = f.transferForm(a, b)

        m.setFee("50")

        assertTrue(m.view().showsRate)
        assertEquals("1 JPY = ? 新台幣", m.view().rateUnitText)
        assertEquals("JPY", m.view().feeCurrencyCode)
    }

    @Test
    fun aFeeBetweenTwoTwdAccountsAsksForNoRate() {
        val m = f.transferForm(f.twd("活存"), f.twd("現金"))

        m.setFee("15")

        assertFalse(m.view().showsRate)
        assertFalse(m.view().fetchRateEnabled)
        assertFalse(m.view().showsAmountIn)
        assertEquals("", m.view().form.rateText)
    }

    @Test
    fun aFeeBetweenTwoDifferentForeignCurrenciesAsksForNoRateAndTheTransferStaysUnsupported() {
        val m = f.transferForm(f.usd("美元"), f.jpy("日圓"))

        m.setFee("1.00")

        assertFalse(m.view().showsRate)
        assertEquals("不支援兩種不同外幣之間的轉帳。", m.view().toAccountError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun theRateOfTheFeeIsRequiredForTheSaveAndTheMessagesAreThoseOfTheRateField() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setAmount("100.00")
        m.setFee("1.00")
        assertFalse(m.view().canSave)
        assertNull(m.beginSave())
        assertEquals("請輸入匯率。", errors(m).rate)

        m.setRate("0")
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.view().rateError)
        m.setRate("1.1234567")
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.view().rateError)
        m.setRate("10000")
        assertEquals("匯率不可大於 9,999.999999。", m.view().rateError)
        assertFalse(m.view().canSave)
        m.setRate("9999.999999")
        assertNull(m.view().rateError)
        assertTrue(m.view().canSave)
        m.setRate("")
        assertEquals("請輸入匯率。", m.view().rateError, "an emptied rate shows the required message")
    }

    @Test
    fun theRateFieldThatTheFeeShowsAgainStartsWithoutTheMessageOfAnEarlierEmptyRate() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setFee("1.00")
        m.setRate("31.80")
        m.setRate("")
        assertEquals("請輸入匯率。", m.view().rateError)

        m.setFee("")
        m.setFee("1.00")

        assertTrue(m.view().showsRate)
        assertNull(m.view().rateError, "the message of the rate shows only after the user types in the field")
    }

    @Test
    fun theFeeDoesNotChangeTheRateAndTheAmountInOfATwdToForeignTransfer() {
        val m = f.transferForm(f.twd("活存"), f.usd("美元"))
        m.setAmount("3215")
        m.setRate("32.15")
        assertEquals("100.00", m.view().form.amountInText)

        m.setFee("50")
        assertEquals("32.15", m.view().form.rateText)
        assertEquals("100.00", m.view().form.amountInText)
        assertTrue(m.view().showsAmountIn)
        assertEquals("轉出金額 *", m.view().amountLabel)
        m.setFee("")
        assertEquals("32.15", m.view().form.rateText, "a cross transfer keeps its rate with no fee")
        assertEquals("100.00", m.view().form.amountInText)
        assertTrue(m.view().showsRate)
    }

    @Test
    fun theFeeOfAUsdToTwdTransferIsInUsdAndDoesNotChangeTheAmountIn() {
        val m = f.transferForm(f.usd("美元", balanceMinor = 50_000), f.twd("活存"))
        m.setAmount("100.00")
        m.setRate("32.15")
        assertEquals("3215", m.view().form.amountInText)

        m.setFee("1.00")

        assertEquals("USD", m.view().feeCurrencyCode)
        assertEquals("3215", m.view().form.amountInText)
        m.setFee("1.234")
        assertEquals("手續費須為 0 或大於 0 的數字，最多 2 位小數。", m.view().feeError)
    }

    @Test
    fun theRateOfTheFeeCanBeFetchedWithTheButtonAndTheFetchFillsOnlyTheRate() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setAmount("100.00")
        m.setFee("1.00")

        f.fetch(m)

        assertEquals(listOf(Triple(Currency.USD, f.today, f.today)), f.fetchCalls)
        assertEquals("32.15", m.view().form.rateText)
        assertEquals("", m.view().form.amountInText)
        assertNull(m.view().rateError)
        assertTrue(m.view().canSave)
    }

    @Test
    fun aFailedFetchOfTheFeeRateKeepsTheEmptyRateAndShowsTheMessageOfTheFetch() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setFee("1.00")
        f.fetchAnswer = { RateFetchResult.NoNetwork }

        f.fetch(m)

        assertEquals("", m.view().form.rateText)
        assertEquals("取得匯率失敗，請檢查網路連線後重試，或手動輸入匯率。", m.view().banner?.text)
    }

    @Test
    fun whileTheRateOfTheFeeIsFetchedTheButtonTheSaveTheDateAndTheAccountFieldsAreOff() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setAmount("100.00")
        m.setFee("1.00")
        m.setRate("31.80")
        assertTrue(m.view().canSave)
        assertTrue(m.view().fetchRateEnabled)

        val request = assertNotNull(m.beginFetchRate())

        val view = m.view()
        assertTrue(view.fetchingRate)
        assertFalse(view.fetchRateEnabled)
        assertFalse(view.canSave)
        assertFalse(view.dateEnabled)
        assertFalse(view.accountFieldsEnabled)
        m.finishFetchRate(request, RateFetchResult.Success(f.rate("32.15")))
        assertEquals("32.15", m.view().form.rateText)
        assertTrue(m.view().canSave)
    }

    @Test
    fun aFetchResultThatArrivesAfterTheFeeWasClearedChangesNothing() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setFee("1.00")
        val request = assertNotNull(m.beginFetchRate())

        m.setFee("")
        m.finishFetchRate(request, RateFetchResult.Success(f.rate("32.15")))

        assertFalse(m.view().showsRate)
        assertEquals("", m.view().form.rateText)
    }

    // ---- 變更帳戶 (each row of the table, with the fee notes) ----

    @Test
    fun aTransferThatChangesToOneForeignCurrencyWithAFeeShowsTheRateEmptyAndClearsTheAmountIn() {
        val usdIn = f.usd("美元入")
        val usdOut = f.usd("美元出", balanceMinor = 50_000)
        val bank = f.twd("活存")
        val m = f.transferForm(usdOut, bank)
        m.setAmount("100.00")
        m.setRate("32.15")
        m.setFee("1.00")
        assertEquals("3215", m.view().form.amountInText)

        m.selectToAccount(usdIn.id)

        val view = m.view()
        assertTrue(view.showsRate)
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.amountInText)
        assertFalse(view.showsAmountIn)
        assertEquals("金額 *", view.amountLabel)
        assertEquals("100.00", view.form.amountText, "the entered amount stays as the amount")
        assertEquals("1.00", view.form.feeText)
        assertFalse(view.canSave)
    }

    @Test
    fun aTransferThatChangesToOneForeignCurrencyWithNoFeeHidesTheRateAndTheAmountInAndClearsThem() {
        val usdIn = f.usd("美元入")
        val usdOut = f.usd("美元出", balanceMinor = 50_000)
        val m = f.transferForm(usdOut, f.twd("活存"))
        m.setAmount("100.00")
        m.setRate("32.15")

        m.selectToAccount(usdIn.id)

        val view = m.view()
        assertFalse(view.showsRate)
        assertFalse(view.showsAmountIn)
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.amountInText)
        assertEquals("金額 *", view.amountLabel)
        assertEquals("100.00", view.form.amountText)
    }

    @Test
    fun aChangeOfTheSourceToAnAccountOfTheTargetCurrencyWithAFeeShowsTheRateEmpty() {
        val bank = f.twd("活存")
        val usdA = f.usd("美元一", balanceMinor = 50_000)
        val usdB = f.usd("美元二")
        val m = f.transferForm(bank, usdB)
        m.setAmount("3215")
        m.setRate("32.15")
        m.setFee("1.00")

        m.selectAccount(usdA.id)

        val view = m.view()
        assertTrue(view.showsRate)
        assertEquals("", view.form.rateText)
        assertEquals("", view.form.amountInText)
        assertFalse(view.showsAmountIn)
        assertEquals("USD", view.feeCurrencyCode)
        assertEquals("3215", view.form.amountText)
    }

    @Test
    fun aChangeToOneForeignCurrencyWithAFeeStartsWithoutTheMessageOfAnEarlierEmptyRate() {
        val (a, b) = usdPair()
        val bank = f.twd("活存")
        val m = f.transferForm(a, bank)
        m.setRate("32.15")
        m.setRate("")
        assertEquals("請輸入匯率。", m.view().rateError)
        m.setFee("1.00")

        m.selectToAccount(b.id)

        assertTrue(m.view().showsRate)
        assertNull(m.view().rateError)
    }

    @Test
    fun aChangeToAnotherAccountOfTheSameForeignCurrencyKeepsTheRateOfTheFee() {
        val (a, b) = usdPair()
        val c = f.usd("美元三")
        val d = f.usd("美元四")
        val m = f.transferForm(a, b)
        m.setFee("1.00")
        m.setRate("31.80")

        m.selectToAccount(c.id)
        assertEquals(c.id, m.view().form.toAccountId)
        assertEquals("31.80", m.view().form.rateText)
        assertTrue(m.view().showsRate)
        m.selectAccount(d.id)
        assertEquals(d.id, m.view().form.accountId)
        assertEquals("31.80", m.view().form.rateText)
    }

    @Test
    fun aChangeOfTheSourceToAnotherForeignCurrencyClearsTheRateOfTheFeeAndTheTransferIsUnsupported() {
        val (a, b) = usdPair()
        val eur = f.foreign("歐元", Currency.EUR)
        val m = f.transferForm(a, b)
        m.setFee("1.00")
        m.setRate("31.80")

        m.selectAccount(eur.id)

        assertFalse(m.view().showsRate)
        assertEquals("", m.view().form.rateText)
        assertEquals("不支援兩種不同外幣之間的轉帳。", m.view().toAccountError)
        assertFalse(m.view().canSave)
        assertEquals("1.00", m.view().form.feeText, "the fee stays")
    }

    @Test
    fun aChangeOfBothAccountsToTwdHidesTheRateOfTheFeeAndClearsItAndKeepsTheFee() {
        val (a, b) = usdPair()
        val bank = f.twd("活存")
        val cash = f.twd("現金")
        val m = f.transferForm(a, b)
        m.setAmount("100")
        m.setFee("15")
        m.setRate("31.80")

        m.selectAccount(bank.id)
        m.selectToAccount(cash.id)
        assertEquals(bank.id, m.view().form.accountId)
        assertEquals(cash.id, m.view().form.toAccountId)

        assertFalse(m.view().showsRate)
        assertEquals("", m.view().form.rateText)
        assertEquals("15", m.view().form.feeText)
        assertEquals("100", m.view().form.amountText)
        assertEquals("TWD", m.view().feeCurrencyCode)
    }

    @Test
    fun aFeeBetweenTwoAccountsOfOneForeignCurrencyThatChangesToATwdTargetKeepsTheRateAndGivesTheAmountIn() {
        val (a, b) = usdPair()
        val bank = f.twd("活存")
        val m = f.transferForm(a, b)
        m.setAmount("100.00")
        m.setFee("1.00")
        m.setRate("32.15")

        m.selectToAccount(bank.id)

        val view = m.view()
        assertTrue(view.showsAmountIn)
        assertEquals("轉出金額 *", view.amountLabel)
        assertEquals("32.15", view.form.rateText, "the foreign currency of the rate does not change")
        assertEquals("3215", view.form.amountInText)
        assertEquals("1.00", view.form.feeText)
    }

    @Test
    fun theSourceAccountChosenAfterTheTargetOfOneForeignCurrencyShowsTheRateOfTheFeeEmpty() {
        val (a, b) = usdPair()
        val m = f.opened()
        m.setType(TransactionType.TRANSFER)
        m.setFee("1.00")
        m.selectToAccount(b.id)
        assertFalse(m.view().showsRate, "no source account yet")

        m.selectAccount(a.id)

        assertTrue(m.view().showsRate)
        assertEquals("", m.view().form.rateText)
    }

    @Test
    fun aNewSourceCurrencyThatDoesNotFitTheDecimalsOfTheFeeShowsItsMessageAndKeepsTheInput() {
        val usdA = f.usd("美元一", balanceMinor = 50_000)
        val usdB = f.usd("美元二")
        val jpy = f.jpy("日圓")
        val bank = f.twd("活存")
        val m = f.transferForm(usdA, usdB)
        m.setAmount("100")
        m.setFee("1.50")
        assertNull(m.view().feeError)

        m.selectAccount(jpy.id)
        assertEquals(jpy.id, m.view().form.accountId)
        assertEquals("1.50", m.view().form.feeText, "the input stays")
        assertEquals("手續費須為 0 或大於 0 的整數。", m.view().feeError)
        assertFalse(m.view().canSave)

        m.selectAccount(bank.id)
        assertEquals(bank.id, m.view().form.accountId)
        assertEquals("1.50", m.view().form.feeText)
        assertEquals("手續費須為 0 或大於 0 的整數。", m.view().feeError)

        m.selectAccount(usdA.id)
        assertEquals("1.50", m.view().form.feeText)
        assertNull(m.view().feeError, "a source that takes the decimals shows no message")
    }

    @Test
    fun theFeeIsNeverConvertedWhenTheAccountsChange() {
        val bank = f.twd("活存")
        val usd = f.usd("美元", balanceMinor = 50_000)
        val m = f.transferForm(bank, f.twd("現金"))
        m.setAmount("100")
        m.setFee("15")

        m.selectAccount(usd.id)
        assertEquals("15", m.view().form.feeText)
        m.selectToAccount(bank.id)
        assertEquals("15", m.view().form.feeText)
        assertEquals("100", m.view().form.amountText)
    }

    @Test
    fun aSourceChangedToTheCurrentTargetClearsTheTargetAndTheFeeStays() {
        val bank = f.twd("活存")
        val cash = f.twd("現金")
        val m = f.transferForm(bank, cash)
        m.setFee("15")

        m.selectAccount(cash.id)

        assertNull(m.view().form.toAccountId)
        assertEquals("15", m.view().form.feeText)
    }

    // ---- Save ----

    @Test
    fun aTransferOf1000WithTheFee15SavesTheFeeAndLeavesTheSourceAt8985AndTheTargetAt1350() {
        val bank = f.twd("活存", 10_000)
        val cash = f.twd("現金", 350)
        val m = f.transferForm(bank, cash)
        m.setAmount("1000")
        m.setFee("15")

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), f.save(m))

        val stored = f.transactionRepo.getAll().single()
        assertEquals(15, stored.fee)
        assertEquals(1000, stored.amount)
        assertNull(stored.rate)
        assertEquals(8_985, f.balances.balanceOf(bank.id))
        assertEquals(1_350, f.balances.balanceOf(cash.id))
    }

    @Test
    fun aTransferWithAnEmptyOrZeroFeeSavesTheFee0() {
        listOf("", "0", " 0 ").forEach { text ->
            val bank = f.twd("活存$text", 10_000)
            val m = f.transferForm(bank, f.twd("現金$text"))
            m.setAmount("1000")
            m.setFee(text)

            f.save(m)

            assertEquals(0, f.transactionRepo.getAll().last().fee, "fee '$text'")
            assertEquals(9_000, f.balances.balanceOf(bank.id), "fee '$text'")
        }
    }

    @Test
    fun theFeeOfAUsdSourceIsSavedInCentsAndOfAJpySourceInYen() {
        val usd = f.usd("美元", balanceMinor = 50_000)
        val usdB = f.usd("美元二")
        val m = f.transferForm(usd, usdB)
        m.setAmount("100.00")
        m.setFee("1.5")
        m.setRate("31.80")
        f.save(m)
        assertEquals(150, f.transactionRepo.getAll().single().fee)
        assertEquals(39_850, f.balances.balanceOf(usd.id))
        assertEquals(10_000, f.balances.balanceOf(usdB.id))

        val jpyA = f.jpy("日圓一", 10_000)
        val jpyB = f.jpy("日圓二")
        val j = f.transferForm(jpyA, jpyB)
        j.setAmount("1,000")
        j.setFee("50")
        j.setRate("0.215")
        f.save(j)
        assertEquals(50, f.transactionRepo.getAll().last().fee)
        assertEquals(8_950, f.balances.balanceOf(jpyA.id))
        assertEquals(1_000, f.balances.balanceOf(jpyB.id))
    }

    @Test
    fun aUsdToTwdTransferWithTheFeeUsd1At3215LeavesUsd399AndTwd12200() {
        // The example table of 收支紀錄.md 計算範例: 活存 is 8,985 after the first transfer with the fee 15.
        val usd = f.usd("美元", balanceMinor = 50_000)
        val bank = f.twd("活存", 8_985)
        val m = f.transferForm(usd, bank)
        m.setAmount("100.00")
        m.setRate("32.15")
        m.setFee("1.00")

        f.save(m)

        val stored = f.transactionRepo.getAll().single()
        assertEquals(100, stored.fee)
        assertEquals(3_215, stored.amountIn)
        assertEquals(f.rate("32.15"), stored.rate)
        assertEquals(39_900, f.balances.balanceOf(usd.id))
        assertEquals(12_200, f.balances.balanceOf(bank.id))
        assertEquals(32, stored.feeTwdValue(Currency.USD))
    }

    @Test
    fun aTransferBetweenTwoUsdAccountsSavesTheRateOfTheFeeAsTheLatestRateOfBoth() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setAmount("100.00")
        m.setFee("1.00")
        m.setRate("31.80")

        assertIs<SaveOutcome.Saved>(f.save(m))

        val stored = f.transactionRepo.getAll().single()
        assertEquals(f.rate("31.80"), stored.rate)
        assertNull(stored.amountIn)
        assertEquals(100, stored.fee)
        assertEquals(32, stored.feeTwdValue(Currency.USD))
        assertEquals(f.rate("31.80"), f.balances.latestRateOf(a.id))
        assertEquals(f.rate("31.80"), f.balances.latestRateOf(b.id))
    }

    @Test
    fun theLargestFeeAtTheLargestRateSaves() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setAmount("1.00")
        m.setFee("999,999,999")
        m.setRate("9999.999999")

        assertIs<SaveOutcome.Saved>(f.save(m))

        assertEquals(99_999_999_900, f.transactionRepo.getAll().single().fee)
    }

    @Test
    fun aFeeThatIsNotValidIsNotSavedAndNothingIsWritten() {
        val bank = f.twd("活存", 10_000)
        val m = f.transferForm(bank, f.twd("現金"))
        m.setAmount("1000")
        m.setFee("1.5")

        assertNull(m.beginSave())
        assertTrue(f.transactionRepo.getAll().isEmpty())
        m.setFee("15")
        assertNotNull(m.beginSave())
    }

    @Test
    fun theStageOneModelCarriesTheFeeIntoTheDraftAndReportsTheSameMessages() {
        val bank = f.twd("活存", 10_000)
        val cash = f.twd("現金")
        val form = TransactionForm(TransactionType.TRANSFER, f.today, "1000", bank.id, cash.id, null, "", feeText = "15")
        assertNull(f.base.validate(form).fee)
        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), f.base.save(form, null))
        assertEquals(15, f.transactionRepo.getAll().single().fee)

        assertEquals("手續費須為 0 或大於 0 的整數。", f.base.validate(form.copy(feeText = "1.5")).fee)
        assertEquals("手續費不可超過 999,999,999。", f.base.validate(form.copy(feeText = "1000000000")).fee)
        assertFalse(f.base.validate(form.copy(feeText = "-1")).canSave)
    }

    @Test
    fun anExpenseOrIncomeFormIgnoresAnyTextInTheFeeField() {
        val bank = f.twd("活存", 10_000)
        val expense = TransactionForm(TransactionType.EXPENSE, f.today, "100", bank.id, null, f.food.id, "", feeText = "abc")
        assertNull(f.base.validate(expense).fee)
        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), f.base.save(expense, null))
        assertEquals(0, f.transactionRepo.getAll().single().fee)
    }

    // ---- The minimum balance dialog uses the amount out plus the fee ----

    @Test
    fun aTransferOfNt1990WithTheFee15From3000WithMinimum1000ShowsTheDialogLineWithTheBalanceAfter995() {
        val bank = f.twd("活存", 3_000, minimum = 1_000)
        val cash = f.twd("現金")
        val m = f.transferForm(bank, cash)
        m.setAmount("1990")
        m.setFee("15")

        val outcome = f.save(m)

        assertEquals(
            listOf("活存：儲存後餘額 NT$ 995，存款下限 NT$ 1,000"),
            assertIs<SaveOutcome.ConfirmMinimum>(outcome).lines.map { it.text },
        )
        assertTrue(f.transactionRepo.getAll().isEmpty(), "nothing is saved before the user confirms")
        val dialog = assertNotNull(m.view().minimumDialog)
        assertEquals("餘額低於存款下限", dialog.title)
        assertEquals(listOf("活存：儲存後餘額 NT$ 995，存款下限 NT$ 1,000"), dialog.lines.map { it.text })
        assertEquals("儲存後餘額 NT$ 995", dialog.lines.single().balanceText)
        assertEquals("返回修改", dialog.backLabel)
        assertEquals("仍要儲存", dialog.confirmLabel)
    }

    @Test
    fun theSameTransferWithoutTheFeeLeavesTheBalanceAt1010AndShowsNoDialog() {
        val bank = f.twd("活存", 3_000, minimum = 1_000)
        val m = f.transferForm(bank, f.twd("現金"))
        m.setAmount("1990")

        assertIs<SaveOutcome.Saved>(f.save(m))

        assertEquals(1_010, f.balances.balanceOf(bank.id))
        assertNull(m.view().minimumDialog)
    }

    @Test
    fun anAmountOutPlusTheFeeThatLeavesExactlyTheMinimumShowsNoDialogAndOneMoreDoes() {
        val bank = f.twd("活存", 3_000, minimum = 1_000)
        val cash = f.twd("現金")
        val exact = f.transferForm(bank, cash)
        exact.setAmount("1985")
        exact.setFee("15")
        assertIs<SaveOutcome.Saved>(f.save(exact))
        assertEquals(1_000, f.balances.balanceOf(bank.id))

        val bank2 = f.twd("活存二", 3_000, minimum = 1_000)
        val over = f.transferForm(bank2, cash)
        over.setAmount("1985")
        over.setFee("16")
        assertEquals(
            listOf("活存二：儲存後餘額 NT$ 999，存款下限 NT$ 1,000"),
            assertIs<SaveOutcome.ConfirmMinimum>(f.save(over)).lines.map { it.text },
        )
    }

    @Test
    fun theUserCanKeepEditingOrSaveAnywayAndTheFeeIsSavedWithIt() {
        val bank = f.twd("活存", 3_000, minimum = 1_000)
        val m = f.transferForm(bank, f.twd("現金"))
        m.setAmount("1990")
        m.setFee("15")
        assertIs<SaveOutcome.ConfirmMinimum>(f.save(m))

        m.tapKeepEditing()
        assertNull(m.view().minimumDialog)
        assertEquals("15", m.view().form.feeText, "the input stays")
        assertTrue(f.transactionRepo.getAll().isEmpty())
        assertIs<SaveOutcome.ConfirmMinimum>(f.save(m))
        val request = assertNotNull(m.tapSaveAnyway())
        assertTrue(request.minimumConfirmed)
        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), m.finishSave(m.performSave(request)))

        assertEquals(15, f.transactionRepo.getAll().single().fee)
        assertEquals(995, f.balances.balanceOf(bank.id))
    }

    @Test
    fun theDialogOfAForeignSourceNamesTheAmountOutPlusTheFeeInThatCurrencyAndNeverTheTarget() {
        val usd = f.usd("美元", balanceMinor = 15_000, minimumMinor = 10_000)
        val bank = f.twd("活存", 0, minimum = 5_000)
        val m = f.transferForm(usd, bank)
        m.setAmount("49.50")
        m.setRate("32.15")
        m.setFee("1.00")

        val outcome = f.save(m)

        assertEquals(
            listOf("美元：儲存後餘額 USD 99.50，存款下限 USD 100.00"),
            assertIs<SaveOutcome.ConfirmMinimum>(outcome).lines.map { it.text },
        )
    }

    @Test
    fun theDialogOfTwoUsdAccountsAddsTheFeeToTheSourceAndListsOnlyTheSource() {
        val usdA = f.usd("美元一", balanceMinor = 15_000, minimumMinor = 10_000)
        val usdB = f.usd("美元二", balanceMinor = 0, minimumMinor = 50_000)
        val m = f.transferForm(usdA, usdB)
        m.setAmount("49.50")
        m.setFee("1.00")
        m.setRate("31.80")

        val outcome = f.save(m)

        assertEquals(
            listOf("美元一：儲存後餘額 USD 99.50，存款下限 USD 100.00"),
            assertIs<SaveOutcome.ConfirmMinimum>(outcome).lines.map { it.text },
        )
    }

    @Test
    fun anArchivedAccountIsRefusedBeforeTheMinimumDialogOfTheSameTransfer() {
        val bank = f.twd("活存", 3_000, minimum = 1_000)
        val cash = f.twd("現金")
        val m = f.transferForm(bank, cash)
        m.setAmount("1990")
        m.setFee("15")
        f.accounts.archive(cash.id)

        val outcome = f.save(m)

        assertEquals(
            SaveOutcome.Stay("儲存失敗，帳戶(現金)已封存，請重新選擇。", setOf(FormField.ToAccount)),
            outcome,
        )
        assertNull(m.view().minimumDialog)
        assertTrue(f.transactionRepo.getAll().isEmpty())
    }

    @Test
    fun aSourceAccountThatWasArchivedBeforeTheSaveIsClearedAndTheFeeStays() {
        val (a, b) = usdPair()
        val m = f.transferForm(a, b)
        m.setAmount("100.00")
        m.setFee("1.00")
        m.setRate("31.80")
        f.accounts.archive(a.id)

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(美元一)已封存，請重新選擇。", setOf(FormField.Account)), outcome)
        val view = m.view()
        assertNull(view.form.accountId)
        assertEquals("1.00", view.feeText)
        assertNull(view.feeCurrencyCode)
        assertNull(view.feeError, "no source account: no decimal check")
        assertTrue(f.transactionRepo.getAll().isEmpty())
    }

    @Test
    fun theFeeIsCheckedBeforeAnythingIsReadForTheSaveAndAnInvalidFeeShowsNoDialog() {
        val bank = f.twd("活存", 3_000, minimum = 1_000)
        val m = f.transferForm(bank, f.twd("現金"))
        m.setAmount("1990")
        m.setFee("15.5")

        assertNull(m.beginSave())
        assertNull(m.view().minimumDialog)
        assertEquals(SaveOutcome.Stay("儲存失敗，請重新操作。"), f.base.save(m.view().form, null))
    }

    // ---- Edit: the form shows the saved fee and keeps it ----

    @Test
    fun editShowsTheSavedFeeWithTheCurrencyOfTheSourceAndEmptyForNoFee() {
        val bank = f.twd("活存", 10_000)
        val cash = f.twd("現金")
        val withFee = addTransfer(bank, cash, 1_000, fee = 15)

        val view = f.opened(withFee).view()

        assertTrue(view.showsFee)
        assertEquals("15", view.feeText)
        assertEquals("TWD", view.feeCurrencyCode)
        assertNull(view.feeError)
        assertFalse(view.showsRate)
    }

    @Test
    fun editShowsATransferWithoutAFeeWithAnEmptyField() {
        val bank = f.twd("活存", 10_000)
        val id = addTransfer(bank, f.twd("現金"), 1_000, fee = 0)

        val view = f.opened(id).view()

        assertEquals("", view.feeText)
        assertEquals("", view.form.feeText)
    }

    @Test
    fun editShowsTheFeeOfAUsdSourceWithTwoDecimalsAndTheRateOfThePair() {
        val (a, b) = usdPair()
        val id = addTransfer(a, b, 10_000, fee = 150, rate = "31.80")

        val view = f.opened(id).view()

        assertEquals("1.50", view.feeText)
        assertEquals("USD", view.feeCurrencyCode)
        assertTrue(view.showsRate)
        assertEquals("31.80", view.form.rateText)
        assertFalse(view.showsAmountIn)
        assertEquals("金額 *", view.amountLabel)
    }

    @Test
    fun editShowsTheFeeRightAfterTheRecordReadAndBeforeTheOptionsAreRead() {
        val bank = f.twd("活存", 10_000)
        val id = addTransfer(bank, f.twd("現金"), 1_000, fee = 15)
        val m = f.newModel(id)
        m.open()
        assertNull(m.finishRecordRead(m.readRecord()))

        val view = m.view()

        assertEquals("15", view.feeText)
        assertEquals("TWD", view.feeCurrencyCode)
        assertTrue(view.showsFee)
        m.finishOptionsRead(m.readOptions())
        assertEquals("15", m.view().feeText)
        assertEquals(TransactionType.TRANSFER, m.view().form.type)
    }

    @Test
    fun anEditThatChangesOnlyTheNoteKeepsTheSavedFee() {
        val bank = f.twd("活存", 10_000)
        val cash = f.twd("現金")
        val id = addTransfer(bank, cash, 1_000, fee = 15)
        val m = f.opened(id)
        m.setNote("改備註")

        assertIs<SaveOutcome.Saved>(f.save(m))

        val updated = f.transactionRepo.get(id)!!
        assertEquals(15, updated.fee)
        assertEquals("改備註", updated.note)
        assertEquals(8_985, f.balances.balanceOf(bank.id))
    }

    @Test
    fun anEditOfAUsdPairKeepsTheFeeAndTheRateOfTheSavedRecord() {
        val (a, b) = usdPair()
        val id = addTransfer(a, b, 10_000, fee = 150, rate = "31.80")
        val m = f.opened(id)
        m.setNote("n")

        assertIs<SaveOutcome.Saved>(f.save(m))

        val updated = f.transactionRepo.get(id)!!
        assertEquals(150, updated.fee)
        assertEquals(f.rate("31.80"), updated.rate)
    }

    @Test
    fun anEditThatChangesTheFeeSavesTheNewFeeAndMovesTheBalance() {
        val bank = f.twd("活存", 10_000)
        val id = addTransfer(bank, f.twd("現金"), 1_000, fee = 15)
        val m = f.opened(id)

        m.setFee("20")
        assertIs<SaveOutcome.Saved>(f.save(m))

        assertEquals(20, f.transactionRepo.get(id)!!.fee)
        assertEquals(8_980, f.balances.balanceOf(bank.id))
    }

    @Test
    fun anEditThatClearsTheFeeSavesTheFee0AndGivesTheFeeBack() {
        val bank = f.twd("活存", 10_000)
        val id = addTransfer(bank, f.twd("現金"), 1_000, fee = 15)
        val m = f.opened(id)

        m.setFee("")
        assertIs<SaveOutcome.Saved>(f.save(m))

        assertEquals(0, f.transactionRepo.get(id)!!.fee)
        assertEquals(9_000, f.balances.balanceOf(bank.id))
    }

    @Test
    fun anEditThatAddsAFeeToATransferWithoutOneSavesIt() {
        val bank = f.twd("活存", 10_000)
        val id = addTransfer(bank, f.twd("現金"), 1_000, fee = 0)
        val m = f.opened(id)

        m.setFee("15")
        assertIs<SaveOutcome.Saved>(f.save(m))

        assertEquals(15, f.transactionRepo.get(id)!!.fee)
        assertEquals(8_985, f.balances.balanceOf(bank.id))
    }

    @Test
    fun anEditThatClearsTheFeeOfAUsdPairHidesTheRateClearsItAndSavesNoRate() {
        val (a, b) = usdPair()
        val id = addTransfer(a, b, 10_000, fee = 150, rate = "31.80")
        val m = f.opened(id)

        m.setFee("")
        assertFalse(m.view().showsRate)
        assertEquals("", m.view().form.rateText)
        assertIs<SaveOutcome.Saved>(f.save(m))

        val updated = f.transactionRepo.get(id)!!
        assertEquals(0, updated.fee)
        assertNull(updated.rate)
    }

    @Test
    fun anEditThatAddsAFeeToAUsdPairNeedsTheRateBeforeTheSave() {
        val (a, b) = usdPair()
        val id = addTransfer(a, b, 10_000, fee = 0)
        val m = f.opened(id)
        assertFalse(m.view().showsRate)

        m.setFee("1.00")
        assertTrue(m.view().showsRate)
        assertEquals("", m.view().form.rateText)
        assertFalse(m.view().canSave)
        m.setRate("31.80")
        assertIs<SaveOutcome.Saved>(f.save(m))

        val updated = f.transactionRepo.get(id)!!
        assertEquals(100, updated.fee)
        assertEquals(f.rate("31.80"), updated.rate)
    }

    @Test
    fun theLoadedFeeIsNoChangeAndAnEditedFeeAsksBeforeTheFormIsLeft() {
        val bank = f.twd("活存", 10_000)
        val id = addTransfer(bank, f.twd("現金"), 1_000, fee = 15)
        val m = f.opened(id)
        assertEquals(FormCancelResult.Leave, m.tapCancel())

        m.setFee("16")
        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
        m.cancelDiscard()
        m.setFee("15")
        assertEquals(FormCancelResult.Leave, m.tapCancel(), "the saved fee typed again is no change")
    }

    @Test
    fun anEditOfATransferKeepsTheTypeDisabledAndTheFeeFieldThatShowsForIt() {
        val bank = f.twd("活存", 10_000)
        val id = addTransfer(bank, f.twd("現金"), 1_000, fee = 15)
        val m = f.opened(id)

        assertFalse(m.view().typeEnabled)
        m.setType(TransactionType.EXPENSE)
        assertEquals("15", m.view().feeText)
        assertEquals(TransactionType.TRANSFER, m.view().form.type)
    }

    @Test
    fun anEditThatRaisesTheFeeBelowTheMinimumShowsTheDialogForTheChangeOnly() {
        val bank = f.twd("活存", 3_000, minimum = 1_000)
        val id = addTransfer(bank, f.twd("現金"), 1_900, fee = 10)
        assertEquals(1_090, f.balances.balanceOf(bank.id))

        val exact = f.opened(id)
        exact.setFee("100")
        assertIs<SaveOutcome.Saved>(f.save(exact))
        assertEquals(1_000, f.balances.balanceOf(bank.id))

        val below = f.opened(id)
        below.setFee("101")
        assertEquals(
            listOf("活存：儲存後餘額 NT$ 999，存款下限 NT$ 1,000"),
            assertIs<SaveOutcome.ConfirmMinimum>(f.save(below)).lines.map { it.text },
        )
        assertEquals(100, f.transactionRepo.get(id)!!.fee, "nothing is saved before the user confirms")
    }

    @Test
    fun anEditThatLowersTheFeeShowsNoDialog() {
        val bank = f.twd("活存", 3_000, minimum = 1_000)
        val id = addTransfer(bank, f.twd("現金"), 1_980, fee = 15)
        assertEquals(1_005, f.balances.balanceOf(bank.id))

        val m = f.opened(id)
        m.setFee("5")

        assertIs<SaveOutcome.Saved>(f.save(m))
        assertEquals(1_015, f.balances.balanceOf(bank.id))
    }

    @Test
    fun anEditOfASourceThatIsAlreadyBelowTheMinimumAsksOnlyWhenTheFeeLowersTheBalanceFurther() {
        val bank = f.twd("活存", 3_000, minimum = 1_000)
        val id = addTransfer(bank, f.twd("現金"), 2_100, fee = 10)
        assertEquals(890, f.balances.balanceOf(bank.id))

        val lower = f.opened(id)
        lower.setFee("5")
        assertIs<SaveOutcome.Saved>(f.save(lower))
        assertEquals(895, f.balances.balanceOf(bank.id))

        val more = f.opened(id)
        more.setFee("20")
        assertEquals(
            listOf("活存：儲存後餘額 NT$ 880，存款下限 NT$ 1,000"),
            assertIs<SaveOutcome.ConfirmMinimum>(f.save(more)).lines.map { it.text },
        )
    }

    // ---- The check of each rule does not change the fields around it ----

    @Test
    fun aTransferThatHasAFeeKeepsItsDateNoteAndAmountWhenTheFeeChanges() {
        val m = f.transferForm(f.twd("活存"), f.twd("現金"))
        m.setAmount("1,000")
        m.setNote("房租")

        m.setFee("15")
        m.setFee("")

        assertEquals("1,000", m.view().form.amountText)
        assertEquals("房租", m.view().form.note)
        assertEquals(f.today, m.view().form.date)
    }

    @Test
    fun theFeeCannotBeTypedWhileTheFormTakesNoInput() {
        val bank = f.twd("活存", 10_000)
        val m = f.transferForm(bank, f.twd("現金"))
        m.setAmount("1000")
        val request = assertNotNull(m.beginSave())

        m.setFee("15")

        assertEquals("", m.view().form.feeText, "the mask covers the form while it saves")
        m.finishSave(m.performSave(request))
    }
}
