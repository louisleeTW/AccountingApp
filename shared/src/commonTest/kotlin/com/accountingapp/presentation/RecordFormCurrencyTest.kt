package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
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

/**
 * The stores, the services, and a fake rate source for the tests of the record form of foreign accounts.
 * [fetchAnswer] is what the fake source answers; [fetchCalls] holds every request that it got.
 */
internal class RecordFormFixture {
    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val transactionRepo = InMemoryTransactionRepository()
    val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    val categories = CategoryService(categoryRepo)

    /** A clock that never moves: the service alone must make each save later than the one before. */
    val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = InMemoryStoreRepository())
    val balances = BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())
    val today = CalendarDate(2026, 11, 21)

    /** The stage-1 logic that holds validation and save, read from the services. */
    val base = TransactionFormModel(transactions, accounts, categories, balances)

    var fetchAnswer: () -> RateFetchResult = { RateFetchResult.Success(rate("32.15")) }
    val fetchCalls = mutableListOf<Triple<Currency, CalendarDate, CalendarDate>>()

    val food: Category = categories.add(CategoryType.EXPENSE, "餐飲")
    val salary: Category = categories.add(CategoryType.INCOME, "薪資")

    fun rate(text: String) = ExchangeRate.parse(text)

    fun twd(name: String, balance: Long = 0, minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum)

    fun foreign(name: String, currency: Currency, balanceMinor: Long = 0, minimumMinor: Long? = null, initialRate: String = "32.00"): Account =
        accounts.create(
            name, AccountType.CURRENT, balanceMinor, minimumBalance = minimumMinor, currency = currency, initialRate = rate(initialRate),
        )

    fun usd(name: String, balanceMinor: Long = 0, minimumMinor: Long? = null) = foreign(name, Currency.USD, balanceMinor, minimumMinor)

    fun jpy(name: String, balance: Long = 0, minimum: Long? = null) = foreign(name, Currency.JPY, balance, minimum, initialRate = "0.215")

    fun newModel(editId: String? = null) = RecordFormModel(
        transactions, accounts, categories, balances, { today }, editId,
        fetchRate = { currency, date, asOf ->
            fetchCalls += Triple(currency, date, asOf)
            fetchAnswer()
        },
    )

    /** Opens the form and applies both reads, as the screen does. */
    fun opened(editId: String? = null): RecordFormModel {
        val m = newModel(editId)
        m.open()
        if (editId != null) assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())
        return m
    }

    /** An open add form of an expense with the account chosen. */
    fun expenseForm(account: Account): RecordFormModel {
        val m = opened()
        m.selectAccount(account.id)
        m.selectCategory(food.id)
        return m
    }

    /** An open add form of a transfer with both accounts chosen. */
    fun transferForm(from: Account, to: Account): RecordFormModel {
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(from.id)
        m.selectToAccount(to.id)
        return m
    }

    /** One tap on 取得匯率 from the start to the result. */
    fun fetch(m: RecordFormModel) = runTest {
        val request = assertNotNull(m.beginFetchRate())
        m.finishFetchRate(request, m.performFetchRate(request))
    }

    /** Saves the form as the screen does and returns the outcome. */
    fun save(m: RecordFormModel): SaveOutcome {
        val request = assertNotNull(m.beginSave())
        return m.finishSave(m.performSave(request))
    }
}

/** The currency fields of the record form of an expense or income: amount, rate, TWD value, 取得匯率, account changes, and the dialog. */
class RecordFormCurrencyTest {
    private val f = RecordFormFixture()

    private fun errors(m: RecordFormModel) = f.base.validate(m.view().form)

    // ---- 金額 by the currency of the account ----

    @Test
    fun aTwdAccountTakesWholeAmountsFrom1To999999999AndNamesTheLimitsInItsMessages() {
        val m = f.expenseForm(f.twd("活存"))

        listOf("0", "1.5", "-3", "abc", "10.00").forEach {
            m.setAmount(it)
            assertEquals("金額須為大於 0 的整數。", m.view().amountError, "text $it")
        }
        m.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999。", m.view().amountError)
        m.setAmount("999,999,999")
        assertNull(m.view().amountError)
        m.setAmount("1")
        assertNull(m.view().amountError)
        m.setAmount("")
        assertEquals("請輸入金額。", errors(m).amount)
        // Stage 3 (frame 80:542): an amount that the user emptied shows the required message (RecordFormRequiredMessageTest).
        assertEquals("請輸入金額。", m.view().amountError)
    }

    @Test
    fun aJpyAccountTakesWholeAmountsLikeTwd() {
        val m = f.expenseForm(f.jpy("日圓"))
        m.setRate("0.215")

        m.setAmount("1500.5")
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        m.setAmount("0")
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        m.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999。", m.view().amountError)
        m.setAmount("999999999")
        assertNull(m.view().amountError)
        assertEquals("JPY", m.view().amountCurrencyCode)
    }

    @Test
    fun aUsdAccountTakesAmountsFrom0point01To999999999point99WithAtMostTwoDecimals() {
        val m = f.expenseForm(f.usd("美元"))
        m.setRate("32.15")

        listOf("0", "0.00", "0.001", "30.123", "abc", "-1").forEach {
            m.setAmount(it)
            assertEquals("金額須為大於 0 的數字，最多 2 位小數。", m.view().amountError, "text $it")
        }
        m.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999.99。", m.view().amountError)
        m.setAmount("1000000000.00")
        assertEquals("金額不可超過 999,999,999.99。", m.view().amountError)
        listOf("0.01", "30", "30.5", "30.00", "999,999,999.99").forEach {
            m.setAmount(it)
            assertNull(m.view().amountError, "text $it")
        }
        assertEquals("USD", m.view().amountCurrencyCode)
    }

    @Test
    fun anAmountThatDoesNotFitIn64BitsIsTooLargeWhenPositiveAndAFormatErrorWhenNegative() {
        val twd = f.expenseForm(f.twd("活存"))
        twd.setAmount("99999999999999999999")
        assertEquals("金額不可超過 999,999,999。", twd.view().amountError)
        twd.setAmount("-99999999999999999999")
        assertEquals("金額須為大於 0 的整數。", twd.view().amountError)

        val usd = f.expenseForm(f.usd("美元"))
        usd.setAmount("99999999999999999999")
        assertEquals("金額不可超過 999,999,999.99。", usd.view().amountError)
        // The whole part fits in a Long, but the whole part times 100 does not.
        usd.setAmount("99999999999999999")
        assertEquals("金額不可超過 999,999,999.99。", usd.view().amountError)
        usd.setAmount("92,233,720,368,547,759")
        assertEquals("金額不可超過 999,999,999.99。", usd.view().amountError)
        usd.setAmount("-92,233,720,368,547,759")
        assertEquals("金額須為大於 0 的數字，最多 2 位小數。", usd.view().amountError)
        usd.setAmount("-99999999999999999")
        assertEquals("金額須為大於 0 的數字，最多 2 位小數。", usd.view().amountError)
    }

    @Test
    fun theFormatIsCheckedBeforeTheRangeForAUsdAmount() {
        val m = f.expenseForm(f.usd("美元"))

        m.setAmount("1000000000.123")

        assertEquals("金額須為大於 0 的數字，最多 2 位小數。", m.view().amountError)
    }

    @Test
    fun withNoAccountTheDecimalPlacesAreNotChecked() {
        val m = f.opened()

        m.setAmount("1.555")
        assertNull(m.view().amountError)
        m.setAmount("0.001")
        assertNull(m.view().amountError)
        m.setAmount("0")
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        m.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999。", m.view().amountError)
        assertNull(m.view().amountCurrencyCode)
    }

    // ---- 匯率 ----

    @Test
    fun theRateFieldShowsOnlyForAForeignAccountWithTheUnitOfItsCurrency() {
        val twd = f.expenseForm(f.twd("活存")).view()
        val usd = f.expenseForm(f.usd("美元")).view()
        val jpy = f.expenseForm(f.jpy("日圓")).view()

        assertFalse(twd.showsRate)
        assertFalse(twd.showsTwdValue)
        assertNull(twd.rateUnitText)
        assertTrue(usd.showsRate)
        assertTrue(usd.showsTwdValue)
        assertEquals("1 USD = ? 新台幣", usd.rateUnitText)
        assertEquals("1 JPY = ? 新台幣", jpy.rateUnitText)
        assertEquals("匯率 *", usd.rateLabel)
        assertEquals("請輸入匯率", usd.ratePlaceholder)
        assertEquals("取得匯率", usd.fetchRateLabel)
    }

    @Test
    fun eachRateMessageShowsForItsConditionForUsdJpyAndAnIncome() {
        listOf(f.usd("美元"), f.jpy("日圓")).forEach { account ->
            val m = f.expenseForm(account)
            m.setAmount("100")

            assertEquals("請輸入匯率。", errors(m).rate)
            assertNull(m.view().rateError)
            listOf("0", "0.0000001", "-1", "abc", "32.1234567", "9999.9999991").forEach {
                m.setRate(it)
                assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", m.view().rateError, "text $it")
                assertFalse(m.view().canSave)
            }
            listOf("0.000001", "32.123456", "32", "9,999.999999").forEach {
                m.setRate(it)
                assertNull(m.view().rateError, "text $it")
            }
        }
        val incomeAccount = f.usd("美元收入")
        val income = f.opened()
        income.setType(TransactionType.INCOME)
        income.selectAccount(incomeAccount.id)
        income.setRate("0")
        assertEquals("匯率須為大於 0 的數字，最多 6 位小數。", income.view().rateError)
    }

    @Test
    fun anExpenseOfAForeignAccountCannotBeSavedWithoutAValidRate() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30.00")
        assertFalse(m.view().canSave)

        m.setRate("32.15")

        assertTrue(m.view().canSave)
    }

    // ---- 新台幣價值 ----

    @Test
    fun theTwdValueIs965ForUsd30At32point15AndUpdatesWhileTyping() {
        val m = f.expenseForm(f.usd("美元"))

        assertEquals("-", m.view().twdValueText)
        m.setAmount("30.00")
        assertEquals("-", m.view().twdValueText)
        m.setRate("32.15")
        assertEquals("NT$ 965", m.view().twdValueText)
        m.setAmount("30.01")
        assertEquals("NT$ 965", m.view().twdValueText)
        m.setAmount("100")
        assertEquals("NT$ 3,215", m.view().twdValueText)
        m.setRate("32.1")
        assertEquals("NT$ 3,210", m.view().twdValueText)
        assertEquals("新台幣價值", m.view().twdValueLabel)
    }

    @Test
    fun theTwdValueShowsADashWhileTheAmountOrTheRateIsEmptyOrNotValid() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30.00")
        m.setRate("32.15")

        m.setAmount("30.123")
        assertEquals("-", m.view().twdValueText)
        m.setAmount("")
        assertEquals("-", m.view().twdValueText)
        m.setAmount("30.00")
        m.setRate("0")
        assertEquals("-", m.view().twdValueText)
        m.setRate("")
        assertEquals("-", m.view().twdValueText)
        m.setRate("32.1234567")
        assertEquals("-", m.view().twdValueText)
    }

    @Test
    fun theTwdValueRoundsHalfUpAndWorksForJpyAndForAnIncome() {
        val jpy = f.expenseForm(f.jpy("日圓"))
        jpy.setAmount("1,000")
        jpy.setRate("0.215")
        assertEquals("NT$ 215", jpy.view().twdValueText)

        val usd = f.expenseForm(f.usd("美元"))
        usd.setAmount("0.01")
        usd.setRate("50")
        assertEquals("NT$ 1", usd.view().twdValueText)
        usd.setRate("49.99")
        assertEquals("NT$ 0", usd.view().twdValueText)

        val incomeAccount = f.usd("美元收入")
        val income = f.opened()
        income.setType(TransactionType.INCOME)
        income.selectAccount(incomeAccount.id)
        income.setAmount("30.00")
        income.setRate("32.15")
        assertEquals("NT$ 965", income.view().twdValueText)
    }

    @Test
    fun theLargestAmountAtTheLargestRateShowsItsExactTwdValueAndAllowsSave() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("999,999,999.99")
        m.setRate("9999.999999")

        // 999,999,999.99 x 9,999.999999 = 9,999,999,998,900.00000001: it fits in 64 bits, where the product of the cents and the millionths does not.
        assertEquals("NT$ 9,999,999,998,900", m.view().twdValueText)
        assertTrue(m.view().canSave)
        assertNull(m.view().amountError)
        assertNull(m.view().rateError)
    }

    // ---- 變更帳戶 (income and expense rows) ----

    @Test
    fun anotherAccountOfTheSameForeignCurrencyKeepsTheRate() {
        val first = f.usd("美元一")
        val second = f.usd("美元二")
        val m = f.expenseForm(first)
        m.setAmount("30.00")
        m.setRate("32.15")

        m.selectAccount(second.id)

        assertEquals("32.15", m.view().form.rateText)
        assertEquals("NT$ 965", m.view().twdValueText)
    }

    @Test
    fun anAccountOfAnotherForeignCurrencyClearsTheRateAndKeepsTheEnteredAmountWithoutConverting() {
        val usd = f.usd("美元")
        val jpy = f.jpy("日圓")
        val m = f.expenseForm(usd)
        m.setAmount("30.5")
        m.setRate("32.15")

        m.selectAccount(jpy.id)

        val view = m.view()
        assertEquals("", view.form.rateText)
        assertEquals("30.5", view.form.amountText)
        // The decimals of the amount exceed JPY: the field shows its message, the amount stays, and save is off.
        assertEquals("金額須為大於 0 的整數。", view.amountError)
        assertFalse(view.canSave)
        assertTrue(view.showsRate)
    }

    @Test
    fun aTwdAccountHidesTheRateAndTheTwdValueAndTheClearedRateDoesNotComeBack() {
        val usd = f.usd("美元")
        val twd = f.twd("活存")
        val m = f.expenseForm(usd)
        m.setAmount("30.00")
        m.setRate("32.15")

        m.selectAccount(twd.id)

        assertFalse(m.view().showsRate)
        assertFalse(m.view().showsTwdValue)
        assertFalse(m.view().fetchRateEnabled)
        assertEquals("", m.view().form.rateText)
        m.selectAccount(usd.id)
        assertEquals("", m.view().form.rateText)
        assertTrue(m.view().showsRate)
    }

    @Test
    fun aDecimalAmountThatFitsUsdBecomesAMessageAfterTheChangeToTwd() {
        val usd = f.usd("美元")
        val twd = f.twd("活存")
        val m = f.expenseForm(twd)
        m.setAmount("100")

        m.selectAccount(usd.id)

        assertEquals("100", m.view().form.amountText)
        assertNull(m.view().amountError)
        m.setAmount("100.55")
        m.selectAccount(twd.id)
        assertEquals("100.55", m.view().form.amountText)
        assertEquals("金額須為大於 0 的整數。", m.view().amountError)
        assertFalse(m.view().canSave)
    }

    @Test
    fun switchingTheTypeClearsTheRateAndKeepsDateAndAmount() {
        val usd = f.usd("美元")
        val m = f.expenseForm(usd)
        m.setAmount("30.00")
        m.setRate("32.15")
        m.setDate(CalendarDate(2026, 11, 20))

        m.setType(TransactionType.INCOME)
        m.selectAccount(usd.id)

        val form = m.view().form
        assertEquals("", form.rateText)
        assertEquals("30.00", form.amountText)
        assertEquals(CalendarDate(2026, 11, 20), form.date)
    }

    @Test
    fun changingTheDateKeepsTheRateAndDoesNotFetchAgain() {
        val m = f.expenseForm(f.usd("美元"))
        m.setRate("32.15")

        m.setDate(CalendarDate(2026, 11, 1))

        assertEquals("32.15", m.view().form.rateText)
        assertTrue(f.fetchCalls.isEmpty())
    }

    // ---- 取得匯率 ----

    @Test
    fun fetchRateTakesATapOnlyWhenTheRateFieldShows() {
        val twd = f.expenseForm(f.twd("活存"))
        val noAccount = f.opened()
        val usd = f.expenseForm(f.usd("美元"))

        assertFalse(twd.view().fetchRateEnabled)
        assertNull(twd.beginFetchRate())
        assertFalse(noAccount.view().fetchRateEnabled)
        assertNull(noAccount.beginFetchRate())
        assertTrue(usd.view().fetchRateEnabled)
        assertNotNull(usd.beginFetchRate())
    }

    @Test
    fun fetchRateIsOffWhenTheDateIsEmptyOrNotValidAndOnForAValidDate() {
        val usd = Currency.USD
        val validDate = CalendarDate(2026, 11, 26)

        assertFalse(RecordFormRules.fetchRateEnabled(usd, idle = true, date = null))
        assertTrue(RecordFormRules.fetchRateEnabled(usd, idle = true, date = validDate))
        assertFalse(RecordFormRules.fetchRateEnabled(null, idle = true, date = validDate))
        assertFalse(RecordFormRules.fetchRateEnabled(usd, idle = false, date = validDate))
        // The view holds no title of the button, so the "no title" part of the rule has no assertion here.
    }

    @Test
    fun fetchRateTakesNoTapWhileASaveRunsOrTheMinimumDialogIsOpen() {
        val usd = f.usd("美元", balanceMinor = 5_000, minimumMinor = 1_000)
        val saving = f.expenseForm(usd)
        saving.setAmount("10.00")
        saving.setRate("32.15")
        assertTrue(saving.view().fetchRateEnabled)
        assertNotNull(saving.beginSave())

        assertNull(saving.beginFetchRate())
        assertFalse(saving.view().fetchRateEnabled)
        assertFalse(saving.view().fetchingRate)

        val dialog = f.expenseForm(usd)
        dialog.setAmount("42.00")
        dialog.setRate("32.15")
        assertIs<SaveOutcome.ConfirmMinimum>(f.save(dialog))

        assertNull(dialog.beginFetchRate())
        assertFalse(dialog.view().fetchRateEnabled)
        assertFalse(dialog.view().fetchingRate)
    }

    @Test
    fun aSaveEndsTheFailureOfTheLastFetchBeforeTheMinimumDialogOpens() {
        val usd = f.usd("美元", balanceMinor = 5_000, minimumMinor = 1_000)
        val m = f.expenseForm(usd)
        m.setAmount("42.00")
        m.setRate("32.15")
        f.fetchAnswer = { RateFetchResult.ServiceFailure }
        f.fetch(m)
        assertEquals(RecordFormModel.FETCH_SERVICE_FAILURE_MESSAGE, m.view().banner?.text)

        assertIs<SaveOutcome.ConfirmMinimum>(f.save(m))

        assertNull(m.view().banner)
    }

    @Test
    fun whileTheRequestRunsTheButtonLoadsAndDateAccountFieldsAndSaveAreOff() = runTest {
        val usd = f.usd("美元")
        val other = f.usd("美元二")
        val m = f.expenseForm(usd)
        m.setAmount("30.00")
        m.setRate("32.15")
        assertTrue(m.view().canSave)

        val request = assertNotNull(m.beginFetchRate())

        val during = m.view()
        assertTrue(during.fetchingRate)
        assertFalse(during.fetchRateEnabled)
        assertFalse(during.dateEnabled)
        assertFalse(during.accountFieldsEnabled)
        assertFalse(during.canSave)
        assertEquals(SaveButtonLook.DISABLED, during.saveButton)
        assertNull(m.beginSave())
        assertNull(m.beginFetchRate())
        m.setDate(CalendarDate(2026, 1, 1))
        m.selectAccount(other.id)
        assertEquals(f.today, m.view().form.date)
        assertEquals(usd.id, m.view().form.accountId)

        m.finishFetchRate(request, m.performFetchRate(request))

        val after = m.view()
        assertFalse(after.fetchingRate)
        assertTrue(after.fetchRateEnabled)
        assertTrue(after.dateEnabled)
        assertTrue(after.accountFieldsEnabled)
        assertTrue(after.canSave)
    }

    @Test
    fun theRequestHoldsTheCurrencyTheRecordDateAndToday() {
        val m = f.expenseForm(f.jpy("日圓"))
        m.setDate(CalendarDate(2027, 3, 5))

        f.fetch(m)

        assertEquals(listOf(Triple(Currency.JPY, CalendarDate(2027, 3, 5), f.today)), f.fetchCalls)
    }

    @Test
    fun aFetchedRateReplacesTheOldRateAndUpdatesTheTwdValueWithoutAMessage() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30.00")
        m.setRate("31")
        f.fetchAnswer = { RateFetchResult.Success(f.rate("32.15")) }

        f.fetch(m)

        val view = m.view()
        assertEquals("32.15", view.form.rateText)
        assertEquals("NT$ 965", view.twdValueText)
        assertNull(view.banner)
        assertNull(view.rateError)
    }

    @Test
    fun aFetchedRateWithSixDecimalsShowsAllOfThem() {
        val m = f.expenseForm(f.usd("美元"))
        f.fetchAnswer = { RateFetchResult.Success(f.rate("32.311558")) }

        f.fetch(m)

        assertEquals("32.311558", m.view().form.rateText)
        assertNull(m.view().rateError)
    }

    @Test
    fun noConnectionKeepsTheRateAndShowsTheNoNetworkMessage() {
        val m = f.expenseForm(f.usd("美元"))
        m.setRate("31")
        f.fetchAnswer = { RateFetchResult.NoNetwork }

        f.fetch(m)

        assertEquals("31", m.view().form.rateText)
        assertEquals(RecordBanner("取得匯率失敗，請檢查網路連線後重試，或手動輸入匯率。", null), m.view().banner)
    }

    @Test
    fun aServiceFailureKeepsTheRateAndShowsTheServiceMessage() {
        val m = f.expenseForm(f.usd("美元"))
        m.setRate("31")
        f.fetchAnswer = { RateFetchResult.ServiceFailure }

        f.fetch(m)

        assertEquals("31", m.view().form.rateText)
        assertEquals(RecordBanner("取得匯率失敗，請稍後重試，或手動輸入匯率。", null), m.view().banner)
    }

    @Test
    fun noRateForTheDateKeepsTheRateAndNamesTheCodeAndTheRecordDate() {
        val m = f.expenseForm(f.jpy("日圓"))
        m.setRate("0.215")
        m.setDate(CalendarDate(2026, 3, 5))
        f.fetchAnswer = { RateFetchResult.NoRateForDate }

        f.fetch(m)

        assertEquals("0.215", m.view().form.rateText)
        assertEquals(RecordBanner("查無 JPY 於 2026/03/05 的匯率，請手動輸入匯率。", null), m.view().banner)
    }

    @Test
    fun aSourceThatThrowsGivesAServiceFailureAndACancellationPassesOn() = runTest {
        val m = f.expenseForm(f.usd("美元"))
        f.fetchAnswer = { throw IllegalStateException("broken") }
        val request = assertNotNull(m.beginFetchRate())

        assertEquals(RateFetchResult.ServiceFailure, m.performFetchRate(request))
        m.finishFetchRate(request, RateFetchResult.ServiceFailure)

        f.fetchAnswer = { throw CancellationException("cancelled") }
        val second = assertNotNull(m.beginFetchRate())
        assertFailsWith<CancellationException> { m.performFetchRate(second) }
    }

    @Test
    fun theSameMessageShowsAgainAfterASecondFailureAndAnEditOrANewFetchClearsIt() {
        val m = f.expenseForm(f.usd("美元"))
        f.fetchAnswer = { RateFetchResult.NoNetwork }
        f.fetch(m)
        assertNotNull(m.view().banner)

        m.setAmount("5")
        assertNull(m.view().banner)

        f.fetch(m)
        assertNotNull(m.view().banner)
        f.fetchAnswer = { RateFetchResult.Success(f.rate("32.15")) }
        f.fetch(m)
        assertNull(m.view().banner)
    }

    @Test
    fun aFetchedRateAboveTheLargestRateOfTheFieldShowsItWithTheFieldMessageAndSaveStaysOff() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("30.00")
        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(Long.MAX_VALUE)) }

        f.fetch(m)

        val view = m.view()
        assertEquals("9223372036854.775807", view.form.rateText)
        assertEquals("匯率不可大於 9,999.999999。", view.rateError)
        assertEquals("-", view.twdValueText)
        assertFalse(view.canSave)
        assertNull(view.banner)
    }

    @Test
    fun aFetchedRateOfTheLargestAcceptedValueAndOfOneMillionthShowsAsIs() {
        val m = f.expenseForm(f.usd("美元"))
        m.setAmount("1.00")

        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(9_999_999_999L)) }
        f.fetch(m)
        assertEquals("9999.999999", m.view().form.rateText)
        assertNull(m.view().rateError)

        f.fetchAnswer = { RateFetchResult.Success(ExchangeRate.ofMicros(1)) }
        f.fetch(m)
        assertEquals("0.000001", m.view().form.rateText)
        assertNull(m.view().rateError)
        assertEquals("NT$ 0", m.view().twdValueText)
    }

    @Test
    fun aResultForAFormThatNoLongerAsksForThatCurrencyChangesNothing() = runTest {
        val m = f.expenseForm(f.usd("美元"))
        m.setRate("31")
        val request = assertNotNull(m.beginFetchRate())
        m.setType(TransactionType.INCOME)

        m.finishFetchRate(request, RateFetchResult.Success(f.rate("32.15")))

        assertEquals("", m.view().form.rateText)
        assertNull(m.view().banner)
        assertFalse(m.view().fetchingRate)
    }

    // ---- Save, edit, and the minimum balance dialog ----

    @Test
    fun aForeignExpenseSavesTheAmountInCentsAndTheRateAndLowersTheUsdBalance() {
        val usd = f.usd("美元", balanceMinor = 50_000)
        val m = f.expenseForm(usd)
        m.setAmount("30.00")
        m.setRate("32.15")

        val outcome = f.save(m)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), outcome)
        val stored = f.transactionRepo.getAll().single()
        assertEquals(3_000, stored.amount)
        assertEquals(f.rate("32.15"), stored.rate)
        assertNull(stored.amountIn)
        assertEquals(47_000, f.balances.balanceOf(usd.id))
    }

    @Test
    fun aTwdExpenseSavesNoRate() {
        val bank = f.twd("活存", 1_000)
        val m = f.expenseForm(bank)
        m.setAmount("100")

        f.save(m)

        assertNull(f.transactionRepo.getAll().single().rate)
        assertEquals(900, f.balances.balanceOf(bank.id))
    }

    @Test
    fun aForeignIncomeSavesTheRateAndRaisesTheBalance() {
        val usd = f.usd("美元", balanceMinor = 1_000)
        val m = f.opened()
        m.setType(TransactionType.INCOME)
        m.selectAccount(usd.id)
        m.selectCategory(f.salary.id)
        m.setAmount("12.50")
        m.setRate("32.15")

        f.save(m)

        assertEquals(2_250, f.balances.balanceOf(usd.id))
        assertEquals(f.rate("32.15"), f.transactionRepo.getAll().single().rate)
    }

    @Test
    fun editShowsTheStoredAmountAndRateOfAForeignRecordAndTheSaveUpdatesTheSaveTime() {
        val usd = f.usd("美元", balanceMinor = 50_000)
        f.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, f.today, 1_250, usd.id, categoryId = f.food.id, rate = f.rate("32.15")),
        )
        val stored = f.transactionRepo.getAll().single()
        val m = f.opened(stored.id)

        val view = m.view()
        assertEquals("12.50", view.form.amountText)
        assertEquals("32.15", view.form.rateText)
        assertEquals("NT$ 402", view.twdValueText)
        assertEquals("USD", view.amountCurrencyCode)

        m.setRate("33")
        f.save(m)

        val updated = f.transactionRepo.get(stored.id)!!
        assertEquals(f.rate("33"), updated.rate)
        assertTrue(updated.savedAt > stored.savedAt)
    }

    @Test
    fun theDialogLineOfAUsdAccountReadsTheBalanceAfterAndTheMinimumInUsd() {
        val usd = f.usd("帳戶名稱", balanceMinor = 5_000, minimumMinor = 1_000)
        val m = f.expenseForm(usd)
        m.setAmount("42.00")
        m.setRate("32.15")

        val outcome = f.save(m)

        val lines = assertIs<SaveOutcome.ConfirmMinimum>(outcome).lines
        assertEquals(listOf("帳戶名稱：儲存後餘額 USD 8.00，存款下限 USD 10.00"), lines.map { it.text })
        assertEquals("儲存後餘額 USD 8.00", lines.single().balanceText)
        assertEquals("存款下限 USD 10.00", lines.single().minimumText)
        assertTrue(f.transactionRepo.getAll().isEmpty())
        assertEquals(1, m.view().minimumDialog!!.lines.size)
    }

    @Test
    fun aNegativeUsdBalanceAfterTheSaveIsWrittenWithTheSignBeforeUsd() {
        val usd = f.usd("美元", balanceMinor = 1_000, minimumMinor = 1_000)
        val m = f.expenseForm(usd)
        m.setAmount("22.00")
        m.setRate("32.15")

        val outcome = f.save(m)

        assertEquals(listOf("美元：儲存後餘額 -USD 12.00，存款下限 USD 10.00"), assertIs<SaveOutcome.ConfirmMinimum>(outcome).lines.map { it.text })
    }

    @Test
    fun aJpyAccountShowsItsAmountsWithNoDecimalsInTheDialog() {
        val jpy = f.jpy("日圓", balance = 20_000, minimum = 5_000)
        val m = f.expenseForm(jpy)
        m.setAmount("15,500")
        m.setRate("0.215")

        val outcome = f.save(m)

        assertEquals(listOf("日圓：儲存後餘額 JPY 4,500，存款下限 JPY 5,000"), assertIs<SaveOutcome.ConfirmMinimum>(outcome).lines.map { it.text })
    }

    @Test
    fun aUsdBalanceEqualToTheMinimumIsNotBelowIt() {
        val usd = f.usd("美元", balanceMinor = 5_000, minimumMinor = 1_000)
        val m = f.expenseForm(usd)
        m.setAmount("40.00")
        m.setRate("32.15")

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), f.save(m))
    }

    @Test
    fun theDialogListsSeveralForeignAccountsSortedByAccountNameWithEachCurrency() {
        val second = f.usd("B美元", balanceMinor = 20_000, minimumMinor = 21_000)
        val first = f.usd("A美元", balanceMinor = 0, minimumMinor = 100)
        val third = f.usd("C美元", balanceMinor = 10_000)
        // Stored: C sends USD 50.00 to B. The edit moves it: A sends USD 50.00 to C, so B loses what it received.
        f.transactions.add(TransactionDraft(TransactionType.TRANSFER, f.today, 5_000, third.id, toAccountId = second.id))
        val m = f.opened(f.transactionRepo.getAll().single().id)
        m.selectAccount(first.id)
        m.selectToAccount(third.id)

        val outcome = f.save(m)

        assertEquals(
            listOf(
                "A美元：儲存後餘額 -USD 50.00，存款下限 USD 1.00",
                "B美元：儲存後餘額 USD 200.00，存款下限 USD 210.00",
            ),
            assertIs<SaveOutcome.ConfirmMinimum>(outcome).lines.map { it.text },
        )
    }
}
