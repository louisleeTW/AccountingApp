package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AddAccountFormTest {
    @Test
    fun completeValidFormCanBeSavedAndShowsNoMessages() {
        val form = AddAccountForm(name = "錢包", type = AccountType.CASH, balanceText = "-1,200")

        val validation = form.validate()

        assertEquals(AddAccountValidation(canSave = true), validation)
    }

    @Test
    fun emptyRequiredFieldsDisableSaveWithoutAMessage() {
        val blankName = AddAccountForm(name = "  ", balanceText = "0").validate()
        val blankBalance = AddAccountForm(name = "錢包", balanceText = "").validate()

        assertEquals(AddAccountValidation(canSave = false), blankName)
        assertEquals(AddAccountValidation(canSave = false), blankBalance)
    }

    @Test
    fun nameLongerThanTwentyCharactersShowsTheMessageUnderTheNameField() {
        val validation = AddAccountForm(name = "a".repeat(21), balanceText = "0").validate()

        assertEquals(AddAccountError.NameTooLong, validation.nameError)
        assertFalse(validation.canSave)
        assertTrue(AddAccountForm(name = " ${"a".repeat(20)} ", balanceText = "0").validate().canSave)
    }

    @Test
    fun balanceErrorsShowTheMessagesUnderTheBalanceField() {
        val decimal = AddAccountForm(name = "錢包", balanceText = "10.5").validate()
        val outOfRange = AddAccountForm(name = "錢包", balanceText = "1,000,000,000").validate()
        val text = AddAccountForm(name = "錢包", balanceText = "abc").validate()

        assertEquals(AddAccountValidation(balanceError = AddAccountError.BalanceNotInteger, canSave = false), decimal)
        assertEquals(AddAccountValidation(balanceError = AddAccountError.BalanceOutOfRange, canSave = false), outOfRange)
        assertEquals(AddAccountError.BalanceNotInteger, text.balanceError)
        assertTrue(AddAccountForm(name = "錢包", balanceText = "-999,999,999").validate().canSave)
    }

    @Test
    fun interestRateErrorsShowTheMessagesUnderTheRateFieldForAFixedDeposit() {
        fun rate(text: String) = AddAccountForm(
            name = "定存",
            type = AccountType.FIXED_DEPOSIT,
            balanceText = "0",
            interestRateText = text,
        ).validate()

        assertEquals(AddAccountValidation(interestRateError = AddAccountError.RateOutOfRange, canSave = false), rate("100.5"))
        assertEquals(AddAccountError.RateOutOfRange, rate("-1").interestRateError)
        assertEquals(AddAccountValidation(interestRateError = AddAccountError.RateTooManyDecimals, canSave = false), rate("1.234"))
        assertEquals(AddAccountValidation(canSave = true), rate("1.65"))
        assertEquals(AddAccountValidation(canSave = true), rate(""))
    }

    @Test
    fun hiddenRateFieldOfOtherTypesIsNotValidated() {
        val validation = AddAccountForm(name = "錢包", type = AccountType.CASH, balanceText = "0", interestRateText = "abc").validate()

        assertNull(validation.interestRateError)
        assertTrue(validation.canSave)
    }

    @Test
    fun manyFieldErrorsAreShownTogether() {
        val validation = AddAccountForm(
            name = "a".repeat(21),
            type = AccountType.FIXED_DEPOSIT,
            balanceText = "1.5",
            maturityDate = CalendarDate(2027, 3, 31),
            interestRateText = "101",
        ).validate()

        assertEquals(
            AddAccountValidation(
                nameError = AddAccountError.NameTooLong,
                balanceError = AddAccountError.BalanceNotInteger,
                interestRateError = AddAccountError.RateOutOfRange,
                canSave = false,
            ),
            validation,
        )
    }

    @Test
    fun eachErrorBelongsToTheFieldThatShowsIt() {
        assertEquals(AddAccountField.Name, AddAccountError.DuplicateName.field)
        assertEquals(AddAccountField.Name, AddAccountError.NameTooLong.field)
        assertEquals(AddAccountField.Balance, AddAccountError.BalanceOutOfRange.field)
        assertEquals(AddAccountField.InterestRate, AddAccountError.RateTooManyDecimals.field)
    }

    @Test
    fun noErrorHasTheCustomMaturityDateFormatMessage() {
        assertTrue(AddAccountError.entries.none { it.message.contains("yyyy/MM/dd") })
    }

    @Test
    fun saveOfTheAccountFormIsDisabledForAnInvalidFormOrANameMessage() {
        val valid = AddAccountForm(name = "錢包", balanceText = "0").validate()
        val blank = AddAccountForm(name = "", balanceText = "0").validate()

        assertEquals(SaveButtonLook.ENABLED, accountSaveButtonLook(valid, nameError = null, saving = false))
        assertEquals(SaveButtonLook.DISABLED, accountSaveButtonLook(blank, nameError = null, saving = false))
        assertEquals(SaveButtonLook.DISABLED, accountSaveButtonLook(valid, nameError = "此名稱已存在。", saving = false))
    }

    @Test
    fun saveOfTheAccountFormKeepsItsNormalColoursButTakesNoTapWhileSaving() {
        val valid = AddAccountForm(name = "錢包", balanceText = "0").validate()

        val look = accountSaveButtonLook(valid, nameError = null, saving = true)

        assertEquals(SaveButtonLook.SAVING, look)
        assertFalse(look.takesTap)
        assertFalse(look.drawnDisabled)
    }
}
