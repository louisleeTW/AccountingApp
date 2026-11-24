package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.account.InterestRate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AccountFormModelTest {
    private val service = AccountService(InMemoryAccountRepository())
    private val model = AccountFormModel(service)

    @Test
    fun createReportsTheSuccessMessageWithTheAccountName() {
        val outcome = model.create(AddAccountForm(name = " 錢包 ", type = AccountType.CASH, balanceText = "500"))

        assertEquals(AccountSaveOutcome.Saved("新增成功，帳戶(錢包)已建立。"), outcome)
        assertEquals(500, service.list().single().initialBalance)
    }

    @Test
    fun duplicateNameIsAFieldErrorForCreateAndEdit() {
        service.create("錢包", AccountType.CASH, 0)
        val other = service.create("銀行", AccountType.CURRENT, 0)

        assertEquals(
            AccountSaveOutcome.NameError("此帳戶名稱已存在。"),
            model.create(AddAccountForm(name = "錢包", type = AccountType.CASH)),
        )
        assertEquals(
            AccountSaveOutcome.NameError("此帳戶名稱已存在。"),
            model.update(other.id, AddAccountForm(name = "錢包", type = AccountType.CURRENT)),
        )
    }

    @Test
    fun loadForEditPrefillsTheFormIncludingFixedDepositFields() {
        val a = service.create("定存", AccountType.FIXED_DEPOSIT, 10_000, CalendarDate(2027, 1, 31), InterestRate.parse("1.5"))

        val loaded = assertIs<AccountEditLoad.Form>(model.loadForEdit(a.id))

        assertEquals(
            AddAccountForm("定存", AccountType.FIXED_DEPOSIT, "10000", CalendarDate(2027, 1, 31), "1.5"),
            loaded.form,
        )
    }

    @Test
    fun loadForEditRejectsArchivedAndMissingAccounts() {
        val a = service.create("錢包", AccountType.CASH, 0)
        service.archive(a.id)

        assertEquals(AccountEditLoad.Rejected("編輯失敗，此帳戶(錢包)已封存，無法編輯。"), model.loadForEdit(a.id))
        assertEquals(AccountEditLoad.Rejected("編輯失敗，此帳戶已不存在。"), model.loadForEdit("nope"))
    }

    @Test
    fun updateSavesChangesAndKeepsTheType() {
        val a = service.create("定存", AccountType.FIXED_DEPOSIT, 100, null, null)

        val outcome = model.update(
            a.id,
            AddAccountForm("新定存", AccountType.CASH, "200", CalendarDate(2028, 2, 29), "2"),
        )

        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(新定存)已更新。"), outcome)
        val saved = service.get(a.id)!!
        assertEquals(AccountType.FIXED_DEPOSIT, saved.type)
        assertEquals(200, saved.initialBalance)
        assertEquals(CalendarDate(2028, 2, 29), saved.maturityDate)
    }

    @Test
    fun updateOfAnArchivedAccountGoesBackWithTheSpecMessage() {
        val a = service.create("錢包", AccountType.CASH, 0)
        val archived = service.archive(a.id)

        assertEquals(
            AccountSaveOutcome.GoBack("儲存失敗，此帳戶(錢包)已封存，無法編輯。"),
            model.update(a.id, AddAccountForm(name = "新", type = AccountType.CASH, balanceText = "999", minimumBalanceText = "50")),
        )
        assertEquals(archived, service.get(a.id))
    }

    @Test
    fun failedCreateReportsTheRetryMessageAndKeepsTheFormAndStoredData() {
        val form = AddAccountForm(name = "錢包", type = AccountType.CASH, balanceText = "abc", minimumBalanceText = "100")

        val outcome = model.create(form)

        assertEquals(AccountSaveOutcome.Failed("儲存失敗，請重新操作。"), outcome)
        assertEquals(AddAccountForm(name = "錢包", type = AccountType.CASH, balanceText = "abc", minimumBalanceText = "100"), form)
        assertEquals(emptyList(), service.list(includeArchived = true))
    }

    @Test
    fun failedUpdateReportsTheRetryMessageAndKeepsTheFormAndStoredAccount() {
        val a = service.create("錢包", AccountType.CASH, 500, minimumBalance = 100)
        val form = AddAccountForm(name = "新錢包", type = AccountType.CASH, balanceText = "200", minimumBalanceText = "-1")

        val outcome = model.update(a.id, form)

        assertEquals(AccountSaveOutcome.Failed("儲存失敗，請重新操作。"), outcome)
        assertEquals(AddAccountForm(name = "新錢包", type = AccountType.CASH, balanceText = "200", minimumBalanceText = "-1"), form)
        assertEquals(a, service.get(a.id))
    }
}
