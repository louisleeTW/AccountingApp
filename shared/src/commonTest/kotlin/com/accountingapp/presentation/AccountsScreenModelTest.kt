package com.accountingapp.presentation

import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AccountsScreenModelTest {
    private val service = AccountService(InMemoryAccountRepository())
    private val model = AccountsScreenModel(service)

    @Test
    fun addedAccountIsSavedAndShownInTheListSortedByName() {
        model.add(name = "錢包", type = AccountType.CASH, balanceText = "500")

        val result = model.add(name = " 玉山活存 ", type = AccountType.CURRENT, balanceText = "-1,200")

        val saved = assertIs<AddAccountResult.Saved>(result)
        assertEquals("玉山活存", saved.account.name)
        assertEquals(-1_200, saved.account.initialBalance)
        assertEquals(
            listOf(
                AccountListItem(saved.account.id, "玉山活存", "活存", "-1,200"),
                AccountListItem(service.list().last().id, "錢包", "隨身現金", "500"),
            ),
            model.accounts(),
        )
    }

    @Test
    fun blankBalanceIsRequiredAndNothingIsSaved() {
        val result = model.add(name = "錢包", type = AccountType.CASH, balanceText = "  ")

        assertEquals(AddAccountResult.Invalid(AddAccountError.BalanceRequired), result)
        assertTrue(model.accounts().isEmpty())
    }

    @Test
    fun decimalBalanceIsRejectedWithTheIntegerMessage() {
        val result = model.add(name = "錢包", type = AccountType.CASH, balanceText = "10.5")

        assertEquals(AddAccountResult.Invalid(AddAccountError.BalanceNotInteger), result)
        assertEquals("金額需為整數。", AddAccountError.BalanceNotInteger.message)
        assertTrue(model.accounts().isEmpty())
    }

    @Test
    fun outOfRangeBalanceIsRejectedWithTheRangeMessage() {
        val result = model.add(name = "錢包", type = AccountType.CASH, balanceText = "1000000000")

        assertEquals(AddAccountResult.Invalid(AddAccountError.BalanceOutOfRange), result)
        assertEquals("金額需介於 -999,999,999 與 999,999,999 之間。", AddAccountError.BalanceOutOfRange.message)
    }

    @Test
    fun nameErrorsFromTheDomainAreShownWithTheSpecMessages() {
        model.add(name = "錢包", type = AccountType.CASH, balanceText = "0")

        assertEquals(AddAccountResult.Invalid(AddAccountError.NameRequired), model.add("  ", AccountType.CASH, "0"))
        assertEquals(AddAccountResult.Invalid(AddAccountError.NameTooLong), model.add("a".repeat(21), AccountType.CASH, "0"))
        assertEquals(AddAccountResult.Invalid(AddAccountError.DuplicateName), model.add("錢包", AccountType.CURRENT, "0"))
        assertEquals("此帳戶名稱已存在。", AddAccountError.DuplicateName.message)
        assertEquals("名稱最多 20 字。", AddAccountError.NameTooLong.message)
        assertEquals(1, model.accounts().size)
    }
}
