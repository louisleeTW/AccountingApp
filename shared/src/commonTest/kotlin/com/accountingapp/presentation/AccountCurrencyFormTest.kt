package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountCurrencyFormTest {
    private val service = AccountService(InMemoryAccountRepository(), InMemoryPointsRecordRepository(), InMemoryCardRepository())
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
        // Every option shows the code and the Chinese name of the currency, so a user who does not know a code can pick it.
        assertEquals(
            listOf(
                "TWD（新台幣）", "USD（美元）", "JPY（日圓）", "EUR（歐元）", "CNY（人民幣）", "HKD（港幣）",
                "KRW（韓元）", "GBP（英鎊）", "AUD（澳幣）", "SGD（新加坡幣）", "THB（泰銖）",
            ),
            accountCurrencyOptions.map(::currencyOptionLabel),
        )
        assertEquals(Currency.TWD, AddAccountForm().currency)
        assertEquals("", AddAccountForm().initialRateText)
    }

    @Test
    fun aNewEmptyFormStartsWithBalanceZeroAndNoVisibleRateFieldForTwd() {
        val form = AddAccountForm()

        assertEquals("0", form.balanceText)
        assertEquals(Currency.TWD, form.currency)
        assertFalse(form.showsInitialRate)
    }

    @Test
    fun eachOfTheTenForeignCurrenciesShowsAnEmptyRateFieldAndTwdHidesItAgain() {
        val foreign = listOf(
            Currency.USD, Currency.JPY, Currency.EUR, Currency.CNY, Currency.HKD,
            Currency.KRW, Currency.GBP, Currency.AUD, Currency.SGD, Currency.THB,
        )
        var current = AddAccountForm()

        for (currency in foreign) {
            current = current.withCurrency(currency)
            assertTrue(current.showsInitialRate, "rate field of $currency")
            assertEquals("", current.initialRateText, "rate value of $currency")
        }
        current = current.withCurrency(Currency.TWD)

        assertFalse(current.showsInitialRate)
        assertEquals("", current.initialRateText)
        assertEquals(foreign, accountCurrencyOptions.filter { it != Currency.TWD })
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

    @Test
    fun theTypeAndCurrencyFieldsAreDisabledWithTheirTitlesOnEditAndEnabledWhenAdding() {
        assertFalse(accountTypeEnabled(isEdit = true))
        assertEquals("建立後不可更改類型", accountTypeDisabledTitle(isEdit = true))
        assertFalse(accountCurrencyEnabled(isEdit = true))
        assertEquals("建立後不可更改幣別", accountCurrencyDisabledTitle(isEdit = true))
        assertTrue(accountTypeEnabled(isEdit = false))
        assertNull(accountTypeDisabledTitle(isEdit = false))
        assertTrue(accountCurrencyEnabled(isEdit = false))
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
    fun anInitialRateMessageDisablesTheSaveAndAValidRateEnablesItForUsdAndJpy() {
        val cases = listOf(Currency.USD to "10.00", Currency.JPY to "10")
        for ((currency, balance) in cases) {
            for (rate in listOf("0", "0.000000", "-31")) {
                val validation = form(currency, balance, rate).validate()
                assertEquals(AddAccountError.InitialRateNotPositive, validation.initialRateError, "$currency $rate")
                assertFalse(validation.canSave, "$currency $rate")
            }
            for (rate in listOf("31.1234567", "0.0000001")) {
                val validation = form(currency, balance, rate).validate()
                assertEquals(AddAccountError.InitialRateTooManyDecimals, validation.initialRateError, "$currency $rate")
                assertFalse(validation.canSave, "$currency $rate")
            }
            val valid = form(currency, balance, "31.5").validate()
            assertNull(valid.initialRateError, "$currency 31.5")
            assertTrue(valid.canSave, "$currency 31.5")
        }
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
    fun editOfAUsdFixedDepositLoadsItsValuesAndKeepsTheTypeCurrencyAndRateAfterASaveWithOtherValues() {
        val created = service.create(
            "Edit USD", AccountType.FIXED_DEPOSIT, 10_000,
            maturityDate = CalendarDate(2027, 12, 31), interestRate = InterestRate.parse("1.5"),
            currency = Currency.USD, initialRate = ExchangeRate.parse("31.00"),
        )

        val loaded = assertIs<AccountEditLoad.Form>(model.loadForEdit(created.id)).form
        assertEquals(Currency.USD, loaded.currency)
        assertEquals(AccountType.FIXED_DEPOSIT, loaded.type)
        assertEquals("100.00", loaded.balanceText)
        assertEquals("31.00", loaded.initialRateText)
        val outcome = model.update(
            created.id,
            loaded.copy(type = AccountType.CURRENT, currency = Currency.JPY, initialRateText = "31.00"),
        )

        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(Edit USD)已更新。"), outcome)
        val saved = service.get(created.id)!!
        assertEquals(AccountType.FIXED_DEPOSIT, saved.type)
        assertEquals(Currency.USD, saved.currency)
        assertEquals(10_000L, saved.initialBalance)
        assertEquals("31.00", saved.initialRate.toString())
    }

    @Test
    fun editOfAUsdFixedDepositStoresTheInterestRateAndTheOtherFieldsOfTheForm() {
        val created = service.create(
            "Edit USD", AccountType.FIXED_DEPOSIT, 10_000,
            currency = Currency.USD, initialRate = ExchangeRate.parse("31.00"),
        )
        val loaded = assertIs<AccountEditLoad.Form>(model.loadForEdit(created.id)).form
        assertEquals("", loaded.interestRateText)

        val outcome = model.update(
            created.id,
            loaded.copy(
                balanceText = "120.50", initialRateText = "31.50", maturityDate = CalendarDate(2028, 1, 31),
                interestRateText = "2.25", minimumBalanceText = "50.25",
            ),
        )

        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(Edit USD)已更新。"), outcome)
        val saved = service.get(created.id)!!
        assertEquals("2.25", saved.interestRate.toString())
        assertEquals(CalendarDate(2028, 1, 31), saved.maturityDate)
        assertEquals(12_050L, saved.initialBalance)
        assertEquals(5_025L, saved.minimumBalance)
        assertEquals(ExchangeRate.parse("31.50"), saved.initialRate)
        assertEquals(Currency.USD, saved.currency)
        val reloaded = assertIs<AccountEditLoad.Form>(model.loadForEdit(created.id)).form
        assertEquals("2.25", reloaded.interestRateText)
    }

    @Test
    fun editOfAFixedDepositKeepsTheStoredInterestRateWhenTheFormIsSavedWithoutChangingIt() {
        val created = service.create(
            "定存", AccountType.FIXED_DEPOSIT, 10_000,
            maturityDate = CalendarDate(2027, 12, 31), interestRate = InterestRate.parse("2.25"),
        )
        val loaded = assertIs<AccountEditLoad.Form>(model.loadForEdit(created.id)).form
        assertEquals("2.25", loaded.interestRateText)

        model.update(created.id, loaded.copy(name = "定存二"))

        assertEquals("2.25", service.get(created.id)!!.interestRate.toString())
    }

    // ---- every account type takes a foreign currency ----

    @Test
    fun everyAccountTypeSavesWithAForeignCurrencyAndReadsBackWithItsValues() {
        val current = AddAccountForm(
            name = "Cur EUR", type = AccountType.CURRENT, balanceText = "10.50",
            currency = Currency.EUR, initialRateText = "34.5",
        )
        val fixed = AddAccountForm(
            name = "Fix JPY", type = AccountType.FIXED_DEPOSIT, balanceText = "100000",
            maturityDate = CalendarDate(2027, 12, 31), interestRateText = "1.5",
            currency = Currency.JPY, initialRateText = "0.215",
        )
        val cash = AddAccountForm(
            name = "Cash KRW", type = AccountType.CASH, balanceText = "50000",
            currency = Currency.KRW, initialRateText = "0.0235",
        )

        val outcomes = listOf(current, fixed, cash).map { model.create(it) }

        assertEquals(
            listOf(
                AccountSaveOutcome.Saved("新增成功，帳戶(Cur EUR)已建立。"),
                AccountSaveOutcome.Saved("新增成功，帳戶(Fix JPY)已建立。"),
                AccountSaveOutcome.Saved("新增成功，帳戶(Cash KRW)已建立。"),
            ),
            outcomes,
        )
        val saved = service.list(includeArchived = true).associateBy { it.name }
        val eur = saved.getValue("Cur EUR")
        val jpy = saved.getValue("Fix JPY")
        val krw = saved.getValue("Cash KRW")
        assertEquals(listOf(AccountType.CURRENT, Currency.EUR, 1_050L), listOf(eur.type, eur.currency, eur.initialBalance))
        assertEquals(ExchangeRate.parse("34.5"), eur.initialRate)
        assertEquals(listOf(AccountType.FIXED_DEPOSIT, Currency.JPY, 100_000L), listOf(jpy.type, jpy.currency, jpy.initialBalance))
        assertEquals(ExchangeRate.parse("0.215"), jpy.initialRate)
        assertEquals(CalendarDate(2027, 12, 31), jpy.maturityDate)
        assertEquals("1.5", jpy.interestRate.toString())
        assertEquals(listOf(AccountType.CASH, Currency.KRW, 50_000L), listOf(krw.type, krw.currency, krw.initialBalance))
        assertEquals(ExchangeRate.parse("0.0235"), krw.initialRate)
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
