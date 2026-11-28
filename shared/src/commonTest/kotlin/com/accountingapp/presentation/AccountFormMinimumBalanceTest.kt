package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountFormMinimumBalanceTest {
    private val service = AccountService(InMemoryAccountRepository(), InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val model = AccountFormModel(service)

    private fun validate(text: String, type: AccountType = AccountType.CURRENT) =
        // The unit is hidden for every type but points, which needs it to be savable.
        AddAccountForm(name = "帳戶", type = type, balanceText = "0", minimumBalanceText = text, pointsUnit = "點").validate()

    @Test
    fun blankMinimumBalanceIsValidForEveryAccountType() {
        AccountType.entries.forEach { type ->
            assertEquals(AddAccountValidation(canSave = true), validate("", type))
        }
        assertEquals(AddAccountValidation(canSave = true), validate("   "))
    }

    @Test
    fun integersFromZeroToNineNineNineMillionAreValid() {
        assertEquals(AddAccountValidation(canSave = true), validate("0"))
        assertEquals(AddAccountValidation(canSave = true), validate("20000"))
        assertEquals(AddAccountValidation(canSave = true), validate("999,999,999"))
    }

    @Test
    fun outOfRangeValueShowsTheRangeMessageUnderTheMinimumBalanceField() {
        val negative = validate("-500")
        val tooBig = validate("1000000000")

        assertEquals(AddAccountError.MinimumBalanceOutOfRange, negative.minimumBalanceError)
        assertEquals(AddAccountError.MinimumBalanceOutOfRange, tooBig.minimumBalanceError)
        assertFalse(negative.canSave)
        assertFalse(tooBig.canSave)
        assertEquals("存款下限需介於 0 與 999,999,999 之間。", AddAccountError.MinimumBalanceOutOfRange.message)
        assertEquals(AddAccountField.MinimumBalance, AddAccountError.MinimumBalanceOutOfRange.field)
    }

    @Test
    fun decimalValueShowsTheIntegerMessageUnderTheMinimumBalanceField() {
        val decimal = validate("1.5")
        val trailingPoint = validate("100.")
        val text = validate("abc")

        assertEquals(AddAccountError.MinimumBalanceNotInteger, decimal.minimumBalanceError)
        assertEquals(AddAccountError.MinimumBalanceNotInteger, trailingPoint.minimumBalanceError)
        assertEquals(AddAccountError.MinimumBalanceNotInteger, text.minimumBalanceError)
        assertFalse(decimal.canSave)
        assertEquals("存款下限需為整數。", AddAccountError.MinimumBalanceNotInteger.message)
        assertEquals(AddAccountField.MinimumBalance, AddAccountError.MinimumBalanceNotInteger.field)
    }

    @Test
    fun minimumBalanceErrorDoesNotHideTheOtherFieldMessages() {
        val validation = AddAccountForm(name = "a".repeat(21), balanceText = "1.5", minimumBalanceText = "-1").validate()

        assertEquals(AddAccountError.NameTooLong, validation.nameError)
        assertEquals(AddAccountError.BalanceNotInteger, validation.balanceError)
        assertEquals(AddAccountError.MinimumBalanceOutOfRange, validation.minimumBalanceError)
    }

    @Test
    fun createSavesTheMinimumBalanceAndBlankSavesNone() {
        val withValue = model.create(AddAccountForm(name = "活存", type = AccountType.CURRENT, balanceText = "100", minimumBalanceText = "5,000"))
        val blank = model.create(AddAccountForm(name = "現金", type = AccountType.CASH, balanceText = "0", minimumBalanceText = ""))

        assertEquals(AccountSaveOutcome.Saved("新增成功，帳戶(活存)已建立。"), withValue)
        assertIs<AccountSaveOutcome.Saved>(blank)
        assertEquals(5_000L, service.list().first { it.name == "活存" }.minimumBalance)
        assertNull(service.list().first { it.name == "現金" }.minimumBalance)
    }

    @Test
    fun savedMinimumBalanceShowsAgainInTheEditFormAndClearedValueShowsBlank() {
        val account = service.create("定存", AccountType.FIXED_DEPOSIT, 10_000, CalendarDate(2027, 1, 31), null, minimumBalance = 20_000)
        val noLimit = service.create("現金", AccountType.CASH, 0)

        val withValue = assertIs<AccountEditLoad.Form>(model.loadForEdit(account.id))
        val blank = assertIs<AccountEditLoad.Form>(model.loadForEdit(noLimit.id))

        assertEquals("20000", withValue.form.minimumBalanceText)
        assertEquals("", blank.form.minimumBalanceText)
    }

    @Test
    fun editChangesTheMinimumBalance() {
        val account = service.create("活存", AccountType.CURRENT, 0, minimumBalance = 1_000)
        val form = (model.loadForEdit(account.id) as AccountEditLoad.Form).form

        val changed = model.update(account.id, form.copy(minimumBalanceText = "2500"))

        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(活存)已更新。"), changed)
        assertEquals("2500", (model.loadForEdit(account.id) as AccountEditLoad.Form).form.minimumBalanceText)
    }

    @Test
    fun editClearsTheMinimumBalanceWhenTheFieldIsBlank() {
        val account = service.create("活存", AccountType.CURRENT, 0, minimumBalance = 1_000)
        val form = (model.loadForEdit(account.id) as AccountEditLoad.Form).form

        model.update(account.id, form.copy(minimumBalanceText = ""))

        assertNull(service.get(account.id)!!.minimumBalance)
        assertEquals("", (model.loadForEdit(account.id) as AccountEditLoad.Form).form.minimumBalanceText)
    }

    @Test
    fun renamingAnAccountKeepsItsMinimumBalance() {
        val account = service.create("活存", AccountType.CURRENT, 0, minimumBalance = 3_000)
        val form = (model.loadForEdit(account.id) as AccountEditLoad.Form).form

        model.update(account.id, form.copy(name = "薪轉戶"))

        val saved = service.get(account.id)!!
        assertEquals("薪轉戶", saved.name)
        assertEquals(3_000L, saved.minimumBalance)
    }

    @Test
    fun changingTheMinimumBalanceMakesTheFormDifferentFromTheLoadedOneSoCancelAsksToDiscard() {
        val account = service.create("活存", AccountType.CURRENT, 0, minimumBalance = 3_000)
        val loaded = (model.loadForEdit(account.id) as AccountEditLoad.Form).form

        assertFalse(loaded.copy().hasChangesFrom(loaded))
        assertTrue(loaded.copy(minimumBalanceText = "3001").hasChangesFrom(loaded))
        assertTrue(loaded.copy(minimumBalanceText = "").hasChangesFrom(loaded))
        assertFalse(loaded.copy(minimumBalanceText = "3001").copy(minimumBalanceText = "3000").hasChangesFrom(loaded))
    }
}
