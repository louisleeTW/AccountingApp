package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The add and edit form of a points account (specification 帳戶管理-新增編輯, headings 欄位說明 and 情境; decisions D-92
 * and D-93). The records and the balance of a points account, and the save refusal for a balance below 0, are not here.
 */
class PointsAccountFormTest {
    private val repository = InMemoryAccountRepository()
    private val service = AccountService(repository, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val model = AccountFormModel(service)

    private fun pointsForm(
        name: String = "航空哩程",
        unit: String = "哩",
        points: String = "1200",
    ) = AddAccountForm(name = name, type = AccountType.POINTS, pointsUnit = unit, initialPointsText = points)

    // ---- type options and the first open of a new form ----

    @Test
    fun theTypeOptionsAreCurrentFixedDepositCashAndPointsInThatOrder() {
        assertEquals(
            listOf(
                AccountType.CURRENT to "活存",
                AccountType.FIXED_DEPOSIT to "定存",
                AccountType.CASH to "隨身現金",
                AccountType.POINTS to "點數",
            ),
            accountTypeOptions,
        )
    }

    @Test
    fun theTypeLabelsOfTheAccountTypesAreTheSameTextEverywhere() {
        assertEquals("點數", accountTypeLabel(AccountType.POINTS))
        assertEquals("活存", accountTypeLabel(AccountType.CURRENT))
        assertEquals("定存", accountTypeLabel(AccountType.FIXED_DEPOSIT))
        assertEquals("隨身現金", accountTypeLabel(AccountType.CASH))
    }

    @Test
    fun theTypeOptionsAreEnabledOnAddAndDisabledOnEditWithTheTitle() {
        assertTrue(accountTypeEnabled(isEdit = false))
        assertNull(accountTypeDisabledTitle(isEdit = false))
        assertFalse(accountTypeEnabled(isEdit = true))
        assertEquals("建立後不可更改類型", accountTypeDisabledTitle(isEdit = true))
    }

    @Test
    fun aNewFormOpensAsAnAccountWithNoUnitAndZeroInitialPointsAndSaveIsDisabled() {
        val form = AddAccountForm()

        assertEquals(AccountType.CURRENT, form.type)
        assertEquals("", form.pointsUnit)
        assertEquals("0", form.initialPointsText)
        assertFalse(form.validate().canSave)
    }

    @Test
    fun aNewPointsFormHasZeroInitialPointsAsTheDefaultAndNeedsOnlyANameAndAUnit() {
        val opened = AddAccountForm(type = AccountType.POINTS)

        assertEquals("0", opened.initialPointsText)
        assertFalse(opened.validate().canSave)
        assertFalse(opened.copy(name = "航空哩程").validate().canSave)
        assertFalse(opened.copy(pointsUnit = "哩").validate().canSave)
        assertTrue(opened.copy(name = "航空哩程", pointsUnit = "哩").validate().canSave)
    }

    @Test
    fun theLabelsOfTheTwoPointsFieldsMarkThemRequired() {
        assertEquals("點數單位 *", AccountFormLabels.PointsUnit)
        assertEquals("初始點數 *", AccountFormLabels.InitialPoints)
    }

    // ---- which fields show for each type ----

    private data class Shown(
        val currency: Boolean,
        val balance: Boolean,
        val initialRate: Boolean,
        val maturityDate: Boolean,
        val interestRate: Boolean,
        val minimumBalance: Boolean,
        val pointsUnit: Boolean,
        val initialPoints: Boolean,
    )

    private fun shownBy(form: AddAccountForm) = Shown(
        currency = form.showsCurrency,
        balance = form.showsBalance,
        initialRate = form.showsInitialRate,
        maturityDate = form.showsMaturityDate,
        interestRate = form.showsInterestRate,
        minimumBalance = form.showsMinimumBalance,
        pointsUnit = form.showsPointsUnit,
        initialPoints = form.showsInitialPoints,
    )

    @Test
    fun aPointsAccountShowsOnlyTheNameTheTypeTheUnitAndTheInitialPoints() {
        assertEquals(
            Shown(false, false, false, false, false, false, true, true),
            shownBy(AddAccountForm(type = AccountType.POINTS, currency = Currency.USD)),
        )
    }

    @Test
    fun everyOtherTypeHidesTheUnitAndTheInitialPoints() {
        assertEquals(Shown(true, true, false, false, false, true, false, false), shownBy(AddAccountForm(type = AccountType.CURRENT)))
        assertEquals(Shown(true, true, false, true, true, true, false, false), shownBy(AddAccountForm(type = AccountType.FIXED_DEPOSIT)))
        assertEquals(Shown(true, true, false, false, false, true, false, false), shownBy(AddAccountForm(type = AccountType.CASH)))
    }

    @Test
    fun theInitialRateShowsOnlyForAForeignCurrencyOfAnotherTypeNeverForPoints() {
        for (type in listOf(AccountType.CURRENT, AccountType.FIXED_DEPOSIT, AccountType.CASH)) {
            assertTrue(AddAccountForm(type = type, currency = Currency.USD).showsInitialRate)
            assertFalse(AddAccountForm(type = type, currency = Currency.TWD).showsInitialRate)
        }
        assertFalse(AddAccountForm(type = AccountType.POINTS, currency = Currency.USD).showsInitialRate)
    }

    @Test
    fun switchingToPointsAndBackHidesThePointsFieldsAgain() {
        val current = AddAccountForm(type = AccountType.CURRENT, minimumBalanceText = "500")

        val points = current.copy(type = AccountType.POINTS)
        val back = points.copy(type = AccountType.CURRENT)

        assertTrue(points.showsPointsUnit)
        assertFalse(points.showsMinimumBalance)
        assertFalse(back.showsPointsUnit)
        assertFalse(back.showsInitialPoints)
        assertTrue(back.showsMinimumBalance)
    }

    // ---- validation messages of the unit and the initial points ----

    @Test
    fun aFilledPointsFormIsValidWithNoMessage() {
        assertEquals(AddAccountValidation(canSave = true), pointsForm().validate())
    }

    @Test
    fun aUnitOfSixCharactersShowsTheMessageAndDisablesSave() {
        val validation = pointsForm(unit = "哩哩哩哩哩哩").validate()

        assertEquals(AddAccountError.PointsUnitTooLong, validation.pointsUnitError)
        assertEquals("點數單位最多 5 字。", validation.pointsUnitError?.message)
        assertEquals(AddAccountField.PointsUnit, validation.pointsUnitError?.field)
        assertFalse(validation.canSave)
    }

    @Test
    fun aUnitOfFiveCharactersHasNoMessageEvenWithSpacesAround() {
        assertEquals(AddAccountValidation(canSave = true), pointsForm(unit = "哩哩哩哩哩").validate())
        assertEquals(AddAccountValidation(canSave = true), pointsForm(unit = " 哩哩哩哩哩 ").validate())
    }

    @Test
    fun aUnitOfOnlySpacesOrNothingHasNoMessageButSaveIsDisabled() {
        assertEquals(AddAccountValidation(canSave = false), pointsForm(unit = "   ").validate())
        assertEquals(AddAccountValidation(canSave = false), pointsForm(unit = "").validate())
        assertEquals(AddAccountValidation(canSave = false), pointsForm(unit = "　").validate())
    }

    @Test
    fun theInitialPointsOutsideZeroToNineHundredNinetyNineMillionShowTheRangeMessage() {
        for (text in listOf("-1", "1,000,000,000", "1000000000", "99999999999999999999")) {
            val validation = pointsForm(points = text).validate()

            assertEquals(AddAccountError.InitialPointsOutOfRange, validation.initialPointsError, text)
            assertFalse(validation.canSave, text)
        }
    }

    @Test
    fun anInitialPointsWithADecimalPartShowsTheIntegerMessage() {
        for (text in listOf("10.5", "12.5", "0.1", "1.0", "abc")) {
            val validation = pointsForm(points = text).validate()

            assertEquals(AddAccountError.InitialPointsNotInteger, validation.initialPointsError, text)
            assertEquals("初始點數需為整數。", validation.initialPointsError?.message)
            assertEquals(AddAccountField.InitialPoints, validation.initialPointsError?.field)
            assertFalse(validation.canSave, text)
        }
    }

    @Test
    fun theRangeMessageHasItsTextAndItsField() {
        val validation = pointsForm(points = "-1").validate()

        assertEquals(AddAccountError.InitialPointsOutOfRange, validation.initialPointsError)
        assertEquals("初始點數需介於 0 與 999,999,999 之間。", validation.initialPointsError?.message)
        assertEquals(AddAccountField.InitialPoints, validation.initialPointsError?.field)
        assertEquals(AddAccountError.InitialPointsOutOfRange, pointsForm(points = "1,000,000,000").validate().initialPointsError)
    }

    @Test
    fun theInitialPointsAtTheTwoLimitsAndWithCommasHaveNoMessage() {
        for (text in listOf("0", "999,999,999", "999999999", "1,200", " 12 ")) {
            assertEquals(AddAccountValidation(canSave = true), pointsForm(points = text).validate(), text)
        }
    }

    @Test
    fun aBlankInitialPointsHasNoMessageButSaveIsDisabled() {
        assertEquals(AddAccountValidation(canSave = false), pointsForm(points = "").validate())
        assertEquals(AddAccountValidation(canSave = false), pointsForm(points = "  ").validate())
    }

    @Test
    fun bothPointsFieldsCanShowTheirMessageAtTheSameTimeAsTheNameMessage() {
        val validation = pointsForm(name = "a".repeat(21), unit = "累積點數單位", points = "1000000000").validate()

        assertEquals(AddAccountError.NameTooLong, validation.nameError)
        assertEquals(AddAccountError.PointsUnitTooLong, validation.pointsUnitError)
        assertEquals(AddAccountError.InitialPointsOutOfRange, validation.initialPointsError)
        assertFalse(validation.canSave)
    }

    @Test
    fun theNameStaysRequiredForAPointsAccount() {
        assertEquals(AddAccountValidation(canSave = false), pointsForm(name = "  ").validate())
    }

    @Test
    fun theSaveButtonIsDisabledWhileAShownRequiredFieldIsEmptyOrAShownFieldHasAMessage() {
        fun look(form: AddAccountForm) = accountSaveButtonLook(form.validate(), nameError = null, saving = false)

        assertEquals(SaveButtonLook.ENABLED, look(pointsForm()))
        assertEquals(SaveButtonLook.DISABLED, look(pointsForm(unit = " ")))
        assertEquals(SaveButtonLook.DISABLED, look(pointsForm(points = "")))
        assertEquals(SaveButtonLook.DISABLED, look(pointsForm(unit = "哩哩哩哩哩哩")))
        assertEquals(SaveButtonLook.DISABLED, look(pointsForm(points = "10.5")))
        assertEquals(SaveButtonLook.DISABLED, look(pointsForm(points = "1000000000")))
        assertEquals(SaveButtonLook.DISABLED, accountSaveButtonLook(pointsForm().validate(), nameError = "此帳戶名稱已存在。", saving = false))
        assertEquals(SaveButtonLook.SAVING, accountSaveButtonLook(pointsForm().validate(), nameError = null, saving = true))
    }

    // ---- a hidden field counts for no required check and no validation ----

    @Test
    fun theHiddenFieldsOfAPointsAccountAreNotRequiredAndNotValidated() {
        val form = pointsForm().copy(
            currency = Currency.USD,
            balanceText = "",
            initialRateText = "",
            maturityDate = CalendarDate(2027, 1, 1),
            interestRateText = "200",
            minimumBalanceText = "-5",
        )

        assertEquals(AddAccountValidation(canSave = true), form.validate())
        assertEquals(AddAccountValidation(canSave = true), form.copy(balanceText = "abc", initialRateText = "0").validate())
    }

    @Test
    fun theHiddenPointsFieldsOfAnotherTypeAreNotRequiredAndNotValidated() {
        for (type in listOf(AccountType.CURRENT, AccountType.FIXED_DEPOSIT, AccountType.CASH)) {
            val form = AddAccountForm(name = "帳戶", type = type, pointsUnit = "累積點數單位", initialPointsText = "abc")

            assertEquals(AddAccountValidation(canSave = true), form.validate(), type.name)
            assertEquals(AddAccountValidation(canSave = true), form.copy(pointsUnit = "", initialPointsText = "").validate(), type.name)
        }
    }

    @Test
    fun theFieldsOfAnotherTypeStillBlockSaveWhenShown() {
        assertFalse(AddAccountForm(name = "帳戶", balanceText = "").validate().canSave)
        assertEquals(
            AddAccountError.MinimumBalanceOutOfRange,
            AddAccountForm(name = "帳戶", minimumBalanceText = "1000000000").validate().minimumBalanceError,
        )
    }

    // ---- save results of a new points account ----

    @Test
    fun aNewPointsAccountSavesWithItsUnitAndInitialPointsAndShowsTheCreatedMessage() {
        val outcome = model.create(pointsForm())

        assertEquals(AccountSaveOutcome.Saved("新增成功，帳戶(航空哩程)已建立。"), outcome)
        val account = service.list().single()
        assertEquals(AccountType.POINTS, account.type)
        assertEquals("航空哩程", account.name)
        assertEquals("哩", account.pointsUnit)
        assertEquals(1_200L, account.initialPoints)
        assertNull(account.minimumBalance)
        assertNull(account.initialRate)
        assertNull(account.maturityDate)
        assertNull(account.interestRate)
        assertEquals(0L, account.initialBalance)
    }

    @Test
    fun theUnitAndTheNameAreTrimmedAndTheInitialPointsIgnoreCommasOnSave() {
        val outcome = model.create(pointsForm(name = " 航空哩程 ", unit = " 哩 ", points = "1,200"))

        assertEquals(AccountSaveOutcome.Saved("新增成功，帳戶(航空哩程)已建立。"), outcome)
        assertEquals("哩", service.list().single().pointsUnit)
        assertEquals(1_200L, service.list().single().initialPoints)
    }

    @Test
    fun aNewPointsAccountKeepsTheDefaultInitialPointsOfZero() {
        val outcome = model.create(AddAccountForm(name = "點數", type = AccountType.POINTS, pointsUnit = "點"))

        assertIs<AccountSaveOutcome.Saved>(outcome)
        assertEquals(0L, service.list().single().initialPoints)
    }

    @Test
    fun switchingFromACurrentAccountWithAMinimumBalanceToPointsKeepsNoMinimumBalance() {
        val typed = AddAccountForm(
            name = "航空哩程",
            type = AccountType.CURRENT,
            balanceText = "300",
            minimumBalanceText = "500",
            currency = Currency.USD,
            initialRateText = "31",
        )

        val outcome = model.create(typed.copy(type = AccountType.POINTS, pointsUnit = "哩", initialPointsText = "1200"))

        assertIs<AccountSaveOutcome.Saved>(outcome)
        val account = service.list().single()
        assertNull(account.minimumBalance)
        assertNull(account.initialRate)
        assertEquals(0L, account.initialBalance)
        assertEquals(Currency.TWD, account.currency)
    }

    @Test
    fun switchingFromAFixedDepositWithADateAndARateToPointsDropsThem() {
        val typed = AddAccountForm(
            name = "點數",
            type = AccountType.FIXED_DEPOSIT,
            maturityDate = CalendarDate(2027, 3, 15),
            interestRateText = "1.55",
        )

        model.create(typed.copy(type = AccountType.POINTS, pointsUnit = "點"))

        val account = service.list().single()
        assertNull(account.maturityDate)
        assertNull(account.interestRate)
    }

    @Test
    fun anInvalidHiddenFieldDoesNotStopTheSaveOfAPointsAccount() {
        val form = pointsForm().copy(
            balanceText = "abc",
            interestRateText = "200",
            minimumBalanceText = "-5",
            currency = Currency.USD,
            initialRateText = "0",
        )

        assertIs<AccountSaveOutcome.Saved>(model.create(form))
        assertEquals(AccountType.POINTS, service.list().single().type)
    }

    @Test
    fun switchingFromPointsToAnotherTypeDropsTheUnitAndTheInitialPointsOnSave() {
        val outcome = model.create(pointsForm(name = "現金").copy(type = AccountType.CASH, balanceText = "100"))

        assertIs<AccountSaveOutcome.Saved>(outcome)
        val account = service.list().single()
        assertEquals(AccountType.CASH, account.type)
        assertNull(account.pointsUnit)
        assertNull(account.initialPoints)
        assertEquals(100L, account.initialBalance)
    }

    @Test
    fun aHiddenInvalidRateOfANonFixedAccountDoesNotStopTheSave() {
        val outcome = model.create(
            AddAccountForm(name = "活存", type = AccountType.CURRENT, balanceText = "10", interestRateText = "200"),
        )

        assertIs<AccountSaveOutcome.Saved>(outcome)
        assertNull(service.list().single().interestRate)
    }

    @Test
    fun aHiddenInvalidRateOnEditOfANonFixedAccountDoesNotStopTheSave() {
        val account = service.create("活存", AccountType.CURRENT, 10)

        val outcome = model.update(
            account.id,
            AddAccountForm(name = "活存", type = AccountType.CURRENT, balanceText = "10", interestRateText = "200"),
        )

        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(活存)已更新。"), outcome)
        assertNull(service.get(account.id)!!.interestRate)
    }

    @Test
    fun aDuplicateNameOfAPointsAccountStaysOnTheFormWithTheNameMessage() {
        service.create("航空哩程", AccountType.CASH, 0)

        assertEquals(AccountSaveOutcome.NameError("此帳戶名稱已存在。"), model.create(pointsForm(name = " 航空哩程 ")))
        assertEquals(1, service.list().size)
    }

    @Test
    fun theDuplicateNameIsReportedBeforeAProblemOfTheUnitOrOfTheInitialPoints() {
        service.create("航空哩程", AccountType.CASH, 0)

        assertEquals(
            AccountSaveOutcome.NameError("此帳戶名稱已存在。"),
            model.create(pointsForm(unit = "哩哩哩哩哩哩", points = "-1")),
        )
    }

    @Test
    fun aFailedSaveOfAPointsAccountSaysRetryAndStoresNothing() {
        val failed = AccountSaveOutcome.Failed("儲存失敗，請重新操作。")

        assertEquals(failed, model.create(pointsForm(unit = "哩哩哩哩哩哩")))
        assertEquals(failed, model.create(pointsForm(unit = "  ")))
        assertEquals(failed, model.create(pointsForm(points = "1000000000")))
        assertEquals(failed, model.create(pointsForm(points = "10.5")))
        assertEquals(failed, model.create(pointsForm(points = "")))
        assertTrue(service.list(includeArchived = true).isEmpty())
    }

    @Test
    fun aSecondTapAfterAFailedSaveCanRetryAndSucceedsWhenTheFormIsFixed() {
        val bad = pointsForm(unit = "哩哩哩哩哩哩")
        assertIs<AccountSaveOutcome.Failed>(model.create(bad))

        val outcome = model.create(bad.copy(pointsUnit = "哩"))

        assertEquals(AccountSaveOutcome.Saved("新增成功，帳戶(航空哩程)已建立。"), outcome)
    }

    // ---- edit ----

    private fun storedPoints() = service.create("信用卡點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 1_234)

    @Test
    fun theEditFormOfAPointsAccountOpensWithItsStoredValuesAndTheTypeDisabled() {
        val account = storedPoints()

        val load = model.loadForEdit(account.id)

        val form = assertIs<AccountEditLoad.Form>(load).form
        assertEquals(AccountType.POINTS, form.type)
        assertEquals("信用卡點數", form.name)
        assertEquals("點", form.pointsUnit)
        assertEquals("1234", form.initialPointsText)
        assertTrue(form.showsPointsUnit)
        assertFalse(form.showsCurrency)
        assertFalse(accountTypeEnabled(isEdit = true))
        assertEquals("建立後不可更改類型", accountTypeDisabledTitle(isEdit = true))
        assertEquals(AddAccountValidation(canSave = true), form.validate())
        assertFalse(form.hasChangesFrom(form.copy()))
    }

    @Test
    fun theEditFormOfAPointsAccountWithZeroInitialPointsShowsZero() {
        val account = service.create("零點", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)

        val form = assertIs<AccountEditLoad.Form>(model.loadForEdit(account.id)).form

        assertEquals("0", form.initialPointsText)
    }

    @Test
    fun theUnitCanChangeOnEditAndTheSavedMessageNamesTheAccount() {
        val account = storedPoints()
        val form = assertIs<AccountEditLoad.Form>(model.loadForEdit(account.id)).form

        val outcome = model.update(account.id, form.copy(pointsUnit = " 分 ", initialPointsText = "50"))

        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(信用卡點數)已更新。"), outcome)
        val stored = service.get(account.id)!!
        assertEquals("分", stored.pointsUnit)
        assertEquals(50L, stored.initialPoints)
        assertEquals(AccountType.POINTS, stored.type)
    }

    @Test
    fun aRenameOfAPointsAccountShowsTheNewNameInTheMessage() {
        val account = storedPoints()

        val outcome = model.update(account.id, pointsForm(name = "回饋點數", unit = "點", points = "1234"))

        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(回饋點數)已更新。"), outcome)
        assertEquals("回饋點數", service.get(account.id)!!.name)
    }

    @Test
    fun theTypeOfAPointsAccountCannotChangeOnEdit() {
        val account = storedPoints()

        model.update(account.id, AddAccountForm(name = "信用卡點數", type = AccountType.CASH, balanceText = "100", pointsUnit = "分", initialPointsText = "9"))

        val stored = service.get(account.id)!!
        assertEquals(AccountType.POINTS, stored.type)
        assertEquals("分", stored.pointsUnit)
        assertEquals(9L, stored.initialPoints)
        assertEquals(0L, stored.initialBalance)
        assertEquals(Currency.TWD, stored.currency)
    }

    @Test
    fun theTypeOfAnotherAccountCannotBecomePointsOnEdit() {
        val cash = service.create("現金", AccountType.CASH, 100)

        model.update(cash.id, AddAccountForm(name = "現金", type = AccountType.POINTS, balanceText = "100", pointsUnit = "哩", initialPointsText = "9"))

        val stored = service.get(cash.id)!!
        assertEquals(AccountType.CASH, stored.type)
        assertNull(stored.pointsUnit)
        assertNull(stored.initialPoints)
        assertEquals(100L, stored.initialBalance)
    }

    @Test
    fun anInvalidHiddenFieldDoesNotStopTheEditOfAPointsAccount() {
        val account = storedPoints()

        val outcome = model.update(
            account.id,
            pointsForm(name = "信用卡點數", unit = "點", points = "1234").copy(balanceText = "abc", minimumBalanceText = "-5", interestRateText = "200"),
        )

        assertIs<AccountSaveOutcome.Saved>(outcome)
    }

    @Test
    fun aDuplicateNameOnEditOfAPointsAccountStaysOnTheFormAndKeepsTheStoredAccount() {
        service.create("現金", AccountType.CASH, 0)
        val account = storedPoints()

        val outcome = model.update(account.id, pointsForm(name = "現金", unit = "分", points = "9"))

        assertEquals(AccountSaveOutcome.NameError("此帳戶名稱已存在。"), outcome)
        assertEquals(account, service.get(account.id))
    }

    @Test
    fun theDuplicateNameOnEditIsReportedBeforeAProblemOfTheUnitOrOfTheInitialPoints() {
        service.create("現金", AccountType.CASH, 0)
        val account = storedPoints()

        val outcome = model.update(account.id, pointsForm(name = "現金", unit = "哩哩哩哩哩哩", points = "1.5"))

        assertEquals(AccountSaveOutcome.NameError("此帳戶名稱已存在。"), outcome)
        assertEquals(account, service.get(account.id))
    }

    @Test
    fun aFailedEditOfAPointsAccountSaysRetryAndKeepsTheStoredAccount() {
        val account = storedPoints()
        val failed = AccountSaveOutcome.Failed("儲存失敗，請重新操作。")

        assertEquals(failed, model.update(account.id, pointsForm(name = "信用卡點數", unit = "哩哩哩哩哩哩", points = "1")))
        assertEquals(failed, model.update(account.id, pointsForm(name = "信用卡點數", unit = " ", points = "1")))
        assertEquals(failed, model.update(account.id, pointsForm(name = "信用卡點數", unit = "點", points = "-1")))
        assertEquals(failed, model.update(account.id, pointsForm(name = "信用卡點數", unit = "點", points = "1.5")))
        assertEquals(account, service.get(account.id))
    }

    @Test
    fun anArchivedPointsAccountGoesBackToTheListBeforeTheNameIsChecked() {
        service.create("現金", AccountType.CASH, 0)
        val account = storedPoints()
        service.archive(account.id)

        val outcome = model.update(account.id, pointsForm(name = "現金", unit = " ", points = "-1"))

        assertEquals(AccountSaveOutcome.GoBack("儲存失敗，此帳戶(信用卡點數)已封存，無法編輯。"), outcome)
    }

    @Test
    fun aMissingPointsAccountGoesBackToTheListWithTheMissingMessage() {
        assertEquals(AccountSaveOutcome.GoBack("儲存失敗，此帳戶已不存在。"), model.update("none", pointsForm()))
    }

    @Test
    fun theEditFormOfAnArchivedOrMissingPointsAccountIsRefusedWithTheDocumentTexts() {
        val account = storedPoints()
        service.archive(account.id)

        assertEquals(
            AccountEditLoad.Rejected("編輯失敗，此帳戶(信用卡點數)已封存，無法編輯。"),
            model.loadForEdit(account.id),
        )
        assertEquals(AccountEditLoad.Rejected("編輯失敗，此帳戶已不存在。"), model.loadForEdit("none"))
    }

    // ---- the account list shows the type of a points account ----

    @Test
    fun theAccountListNamesTheTypeOfAPointsAccountAsPoints() {
        val account = storedPoints()
        val balances = BalanceService(repository, InMemoryTransactionRepository(), InMemoryPointsRecordRepository())

        val row = AccountListModel(service, balances).load(showArchived = false).rows.single()

        assertEquals(account.id, row.id)
        assertEquals("點數", row.typeLabel)
    }

    @Test
    fun theScreenModelNamesTheTypeOfAPointsAccountAsPoints() {
        storedPoints()

        assertEquals("點數", AccountsScreenModel(service).accounts().single().typeLabel)
    }
}
