package com.accountingapp.presentation

import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.Currency
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.money.ExchangeRate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountCurrencyFormTest {
    private val service = AccountService(InMemoryAccountRepository())
    private val model = AccountFormModel(service)

    private fun form(
        currency: Currency = Currency.TWD,
        balance: String = "0",
        rate: String = "",
        minimum: String = "",
    ) = AddAccountForm(
        name = "帳戶",
        type = AccountType.CASH,
        balanceText = balance,
        minimumBalanceText = minimum,
        currency = currency,
        initialRateText = rate,
    )

    // ---- the options and the visible fields ----

    @Test
    fun theDropdownHasTheElevenCurrenciesWithTwdFirstAndDefaultTwd() {
        assertEquals(
            listOf("TWD（新台幣）", "USD", "JPY", "EUR", "CNY", "HKD", "KRW", "GBP", "AUD", "SGD", "THB"),
            accountCurrencyOptions.map(::currencyOptionLabel),
        )
        assertEquals(Currency.TWD, AddAccountForm().currency)
        assertEquals("", AddAccountForm().initialRateText)
    }

    @Test
    fun theInitialRateFieldShowsOnlyForAForeignCurrency() {
        assertFalse(form(Currency.TWD).showsInitialRate)
        assertTrue(form(Currency.USD).showsInitialRate)
        assertTrue(form(Currency.KRW).showsInitialRate)
    }

    @Test
    fun theCurrencyDropdownTitleShowsOnlyOnEdit() {
        assertEquals("建立後不可更改幣別", accountCurrencyDisabledTitle(isEdit = true))
        assertNull(accountCurrencyDisabledTitle(isEdit = false))
    }

    // ---- the balance messages by currency class ----

    @Test
    fun integerCurrencyBalanceMessages() {
        assertEquals(AddAccountError.BalanceNotInteger, form(balance = "10.5").validate().balanceError)
        assertEquals("金額需為整數。", AddAccountError.BalanceNotInteger.message)
        assertEquals(AddAccountError.BalanceOutOfRange, form(balance = "1,000,000,000").validate().balanceError)
        assertEquals(
            "金額需介於 -999,999,999 與 999,999,999 之間。",
            AddAccountError.BalanceOutOfRange.message,
        )
        assertEquals(AddAccountError.BalanceNotInteger, form(Currency.JPY, "100.50", "0.2").validate().balanceError)
        assertEquals(AddAccountError.BalanceNotInteger, form(Currency.KRW, "1.5", "0.02").validate().balanceError)
    }

    @Test
    fun decimalCurrencyBalanceMessages() {
        val tooMany = form(Currency.USD, "10.555", "31").validate()
        val outOfRange = form(Currency.USD, "1,000,000,000.00", "31").validate()

        assertEquals(AddAccountError.BalanceTooManyDecimals, tooMany.balanceError)
        assertEquals("金額至多兩位小數。", AddAccountError.BalanceTooManyDecimals.message)
        assertEquals(AddAccountError.BalanceOutOfRangeDecimal, outOfRange.balanceError)
        assertEquals(
            "金額需介於 -999,999,999.99 與 999,999,999.99 之間。",
            AddAccountError.BalanceOutOfRangeDecimal.message,
        )
        assertFalse(tooMany.canSave)
        assertFalse(outOfRange.canSave)
        assertEquals(AddAccountField.Balance, AddAccountError.BalanceTooManyDecimals.field)
        assertEquals(AddAccountField.Balance, AddAccountError.BalanceOutOfRangeDecimal.field)
    }

    @Test
    fun decimalCurrencyAcceptsTwoDecimalsAndTheEdgesOfTheRange() {
        assertTrue(form(Currency.EUR, "-999,999,999.99", "34").validate().canSave)
        assertTrue(form(Currency.EUR, "999,999,999.99", "34").validate().canSave)
        assertTrue(form(Currency.EUR, "10.5", "34").validate().canSave)
        assertTrue(form(Currency.EUR, "10", "34").validate().canSave)
    }

    // ---- the minimum balance messages by currency class ----

    @Test
    fun integerCurrencyMinimumBalanceMessages() {
        assertEquals(AddAccountError.MinimumBalanceNotInteger, form(minimum = "10.5").validate().minimumBalanceError)
        assertEquals(AddAccountError.MinimumBalanceOutOfRange, form(minimum = "1,000,000,000").validate().minimumBalanceError)
        assertEquals(AddAccountError.MinimumBalanceOutOfRange, form(minimum = "-1").validate().minimumBalanceError)
        assertEquals(AddAccountError.MinimumBalanceNotInteger, form(Currency.JPY, "0", "0.2", "1.5").validate().minimumBalanceError)
        assertEquals("存款下限需為整數。", AddAccountError.MinimumBalanceNotInteger.message)
        assertEquals("存款下限需介於 0 與 999,999,999 之間。", AddAccountError.MinimumBalanceOutOfRange.message)
    }

    @Test
    fun decimalCurrencyMinimumBalanceMessages() {
        val tooMany = form(Currency.USD, "0", "31", "10.555").validate()
        val outOfRange = form(Currency.USD, "0", "31", "1,000,000,000").validate()
        val negative = form(Currency.USD, "0", "31", "-0.01").validate()

        assertEquals(AddAccountError.MinimumBalanceTooManyDecimals, tooMany.minimumBalanceError)
        assertEquals("存款下限至多兩位小數。", AddAccountError.MinimumBalanceTooManyDecimals.message)
        assertEquals(AddAccountError.MinimumBalanceOutOfRangeDecimal, outOfRange.minimumBalanceError)
        assertEquals(AddAccountError.MinimumBalanceOutOfRangeDecimal, negative.minimumBalanceError)
        assertEquals("存款下限需介於 0 與 999,999,999.99 之間。", AddAccountError.MinimumBalanceOutOfRangeDecimal.message)
        assertTrue(form(Currency.USD, "0", "31", "999,999,999.99").validate().canSave)
        assertTrue(form(Currency.USD, "0", "31", "0.5").validate().canSave)
        assertEquals(AddAccountField.MinimumBalance, AddAccountError.MinimumBalanceTooManyDecimals.field)
        assertEquals(AddAccountField.MinimumBalance, AddAccountError.MinimumBalanceOutOfRangeDecimal.field)
    }

    // ---- the initial rate ----

    @Test
    fun initialRateMessages() {
        assertEquals(AddAccountError.InitialRateNotPositive, form(Currency.USD, rate = "0").validate().initialRateError)
        assertEquals(AddAccountError.InitialRateNotPositive, form(Currency.USD, rate = "-1").validate().initialRateError)
        assertEquals(
            AddAccountError.InitialRateTooManyDecimals,
            form(Currency.USD, rate = "31.1234567").validate().initialRateError,
        )
        assertEquals("初始匯率需大於 0。", AddAccountError.InitialRateNotPositive.message)
        assertEquals("初始匯率至多六位小數。", AddAccountError.InitialRateTooManyDecimals.message)
        assertEquals(AddAccountField.InitialRate, AddAccountError.InitialRateNotPositive.field)
        assertEquals(AddAccountField.InitialRate, AddAccountError.InitialRateTooManyDecimals.field)
    }

    @Test
    fun aBlankInitialRateOfAForeignAccountShowsNoMessageButBlocksSave() {
        val validation = form(Currency.USD, rate = "").validate()

        assertNull(validation.initialRateError)
        assertFalse(validation.canSave)
    }

    @Test
    fun aValidRateWithSixDecimalsAllowsSave() {
        assertTrue(form(Currency.USD, "100.00", "31.000000").validate().canSave)
        assertTrue(form(Currency.USD, "100.00", "0.000001").validate().canSave)
    }

    @Test
    fun aTwdFormIgnoresTheRateText() {
        val validation = form(Currency.TWD, rate = "abc").validate()

        assertNull(validation.initialRateError)
        assertTrue(validation.canSave)
    }

    // ---- switching the currency ----

    @Test
    fun switchingFromUsdToTwdHidesTheRateAndDropsItsValue() {
        val usd = form(Currency.USD, balance = "100", rate = "31.00", minimum = "10.50")

        val twd = usd.withCurrency(Currency.TWD)

        assertEquals(Currency.TWD, twd.currency)
        assertEquals("", twd.initialRateText)
        assertFalse(twd.showsInitialRate)
        assertEquals("100", twd.balanceText)
        assertEquals("10.50", twd.minimumBalanceText)
    }

    @Test
    fun switchingToAnotherForeignCurrencyClearsTheRateAndRechecksBalanceAndMinimum() {
        val usd = form(Currency.USD, balance = "100.50", rate = "31.00", minimum = "10.50")

        val jpy = usd.withCurrency(Currency.JPY)
        val validation = jpy.validate()

        assertEquals("", jpy.initialRateText)
        assertTrue(jpy.showsInitialRate)
        assertEquals("100.50", jpy.balanceText)
        assertEquals(AddAccountError.BalanceNotInteger, validation.balanceError)
        assertEquals("金額需為整數。", validation.balanceError!!.message)
        assertEquals(AddAccountError.MinimumBalanceNotInteger, validation.minimumBalanceError)
        assertFalse(validation.canSave)
    }

    @Test
    fun switchingFromTwdToAForeignCurrencyKeepsTheInputsAndLeavesTheRateEmpty() {
        val twd = form(Currency.TWD, balance = "1,200", minimum = "300")

        val usd = twd.withCurrency(Currency.USD)

        assertEquals("", usd.initialRateText)
        assertEquals("1,200", usd.balanceText)
        assertEquals("300", usd.minimumBalanceText)
        assertFalse(usd.validate().canSave)
        assertNull(usd.validate().balanceError)
    }

    @Test
    fun aMessageGoesAwayWhenTheNewCurrencyAcceptsTheInput() {
        val jpy = form(Currency.JPY, balance = "100.50", rate = "0.2")
        assertEquals(AddAccountError.BalanceNotInteger, jpy.validate().balanceError)

        val usd = jpy.withCurrency(Currency.USD)

        assertNull(usd.validate().balanceError)
    }

    @Test
    fun switchingToTheSameCurrencyChangesNothing() {
        val usd = form(Currency.USD, balance = "100", rate = "31.00")

        assertEquals(usd, usd.withCurrency(Currency.USD))
    }

    @Test
    fun changingTheCurrencyCountsAsAChangeOfTheForm() {
        val initial = AddAccountForm(name = "帳戶")

        assertTrue(initial.withCurrency(Currency.USD).hasChangesFrom(initial))
    }

    // ---- create ----

    @Test
    fun usdAccountWithBalance100AndRate31SavesAndReadsBackAfterReload() {
        val outcome = model.create(form(Currency.USD, balance = "100.00", rate = "31.00"))

        assertEquals(AccountSaveOutcome.Saved("新增成功，帳戶(帳戶)已建立。"), outcome)
        val saved = service.list().single()
        assertEquals(Currency.USD, saved.currency)
        assertEquals(10_000L, saved.initialBalance)
        assertEquals(ExchangeRate.parse("31.00"), saved.initialRate)
        val loaded = assertIs<AccountEditLoad.Form>(model.loadForEdit(saved.id))
        assertEquals("100.00", loaded.form.balanceText)
        assertEquals("31.00", loaded.form.initialRateText)
        assertEquals(Currency.USD, loaded.form.currency)
    }

    @Test
    fun foreignAccountMinimumBalanceIsSavedInTheSmallestUnit() {
        model.create(form(Currency.USD, balance = "0", rate = "31", minimum = "50.5"))

        assertEquals(5_050L, service.list().single().minimumBalance)
        val loaded = assertIs<AccountEditLoad.Form>(model.loadForEdit(service.list().single().id))
        assertEquals("50.50", loaded.form.minimumBalanceText)
    }

    @Test
    fun jpyAccountSavesWholeYenAndNoDecimals() {
        model.create(form(Currency.JPY, balance = "12,000", rate = "0.215"))

        val saved = service.list().single()
        assertEquals(12_000L, saved.initialBalance)
        assertEquals("12000", (assertIs<AccountEditLoad.Form>(model.loadForEdit(saved.id))).form.balanceText)
    }

    @Test
    fun aTwdAccountSavesNoRateEvenWhenTheRateTextWasLeftInTheForm() {
        model.create(form(Currency.TWD, balance = "500", rate = "31"))

        assertNull(service.list().single().initialRate)
    }

    @Test
    fun aForeignAccountWithoutARateFailsWithTheRetryMessageAndSavesNothing() {
        val outcome = model.create(form(Currency.USD, balance = "100", rate = ""))

        assertEquals(AccountSaveOutcome.Failed("儲存失敗，請重新操作。"), outcome)
        assertEquals(emptyList(), service.list(includeArchived = true))
    }

    // ---- edit ----

    @Test
    fun editKeepsTheTypeAndTheCurrencyEvenWhenTheFormCarriesOtherValues() {
        val created = service.create(
            "美元", AccountType.CURRENT, 10_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
        )

        val outcome = model.update(
            created.id,
            AddAccountForm(
                name = "美元帳戶",
                type = AccountType.CASH,
                balanceText = "250.75",
                currency = Currency.JPY,
                initialRateText = "30.5",
            ),
        )

        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(美元帳戶)已更新。"), outcome)
        val saved = service.get(created.id)!!
        assertEquals(AccountType.CURRENT, saved.type)
        assertEquals(Currency.USD, saved.currency)
        assertEquals(25_075L, saved.initialBalance)
        assertEquals(ExchangeRate.parse("30.5"), saved.initialRate)
    }

    @Test
    fun editOfAForeignAccountWithoutARateFailsAndKeepsTheStoredAccount() {
        val created = service.create(
            "美元", AccountType.CURRENT, 10_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
        )

        val outcome = model.update(created.id, AddAccountForm(name = "美元", type = AccountType.CURRENT, balanceText = "5"))

        assertEquals(AccountSaveOutcome.Failed("儲存失敗，請重新操作。"), outcome)
        assertEquals(created, service.get(created.id))
    }

    @Test
    fun editLoadShowsAStage2TwdAccountExactlyAsBefore() {
        val created = service.create("錢包", AccountType.CASH, -1_200, minimumBalance = 300)

        val loaded = assertIs<AccountEditLoad.Form>(model.loadForEdit(created.id))

        assertEquals(
            AddAccountForm(name = "錢包", type = AccountType.CASH, balanceText = "-1200", minimumBalanceText = "300"),
            loaded.form,
        )
    }

    @Test
    fun editKeepsTheStage2FieldBehaviorForTheNameAndTheMinimumBalance() {
        val created = service.create("錢包", AccountType.CASH, 500, minimumBalance = 100)

        model.update(created.id, AddAccountForm(name = "新錢包", type = AccountType.CASH, balanceText = "600", minimumBalanceText = ""))

        val saved = service.get(created.id)!!
        assertEquals("新錢包", saved.name)
        assertEquals(600L, saved.initialBalance)
        assertNull(saved.minimumBalance)
        assertEquals(Currency.TWD, saved.currency)
    }
}
