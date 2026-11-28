package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountListModelTest {
    private val accountRepo = InMemoryAccountRepository()
    private val service = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val model = AccountListModel(service, BalanceService(accountRepo, InMemoryTransactionRepository(), InMemoryPointsRecordRepository()))

    @Test
    fun moneyFormatPutsTheMinusSignBeforeNtDollar() {
        assertEquals("NT$ 0", TwdFormat.twd(0))
        assertEquals("NT$ 1,234,567", TwdFormat.twd(1_234_567))
        assertEquals("-NT$ 1,200", TwdFormat.twd(-1_200))
    }

    @Test
    fun theTwdTextIsTheSameAsTheTextOfTheMoneyFormatOfTheDomain() {
        for (amount in listOf(0L, 7L, 999L, 1_000L, -1_200L, 1_234_567L, -999_999_999L)) {
            assertEquals(MoneyFormat.format(amount, Currency.TWD), TwdFormat.twd(amount))
        }
    }

    @Test
    fun emptyListShowsZeroTotalAndNoRows() {
        val state = model.load(showArchived = false)

        assertTrue(state.rows.isEmpty())
        assertEquals("NT$ 0", state.totalText)
    }

    @Test
    fun rowsShowBalanceMaturityAndRateAndTheTotalCountsOnlyActiveAccounts() {
        service.create("錢包", AccountType.CASH, 500)
        service.create("定存", AccountType.FIXED_DEPOSIT, 10_000, CalendarDate(2027, 1, 31), InterestRate.parse("1.5"))
        val old = service.create("舊帳戶", AccountType.CURRENT, -1_200)
        service.archive(old.id)

        val state = model.load(showArchived = false)

        assertEquals(listOf("定存", "錢包"), state.rows.map { it.name })
        assertEquals("2027/01/31、1.5%", state.rows[0].detailText)
        assertEquals("-", state.rows[1].detailText)
        assertEquals("NT$ 10,000", state.rows[0].balanceText)
        assertEquals("NT$ 10,500", state.totalText)
    }

    @Test
    fun archivedAccountsShowAfterActiveOnesWhenToggledAndAreNotInTheTotal() {
        service.create("錢包", AccountType.CASH, 500)
        val old = service.create("A舊帳戶", AccountType.CURRENT, -1_200)
        service.archive(old.id)

        val state = model.load(showArchived = true)

        assertEquals(listOf("錢包", "A舊帳戶"), state.rows.map { it.name })
        assertEquals(listOf(false, true), state.rows.map { it.archived })
        assertEquals("-NT$ 1,200", state.rows[1].balanceText)
        assertEquals("NT$ 500", state.totalText)
    }

    @Test
    fun archiveAndUnarchiveReportTheSpecMessages() {
        val a = service.create("錢包", AccountType.CASH, 0)

        assertEquals(ActionOutcome.Success("封存成功，此帳戶(錢包)已封存。"), model.archive(a.id))
        assertEquals(ActionOutcome.Failure("封存失敗，此帳戶(錢包)已封存。"), model.archive(a.id))
        assertEquals(ActionOutcome.Success("還原成功，此帳戶(錢包)已還原。"), model.unarchive(a.id))
        assertEquals(ActionOutcome.Failure("還原失敗，此帳戶(錢包)已是使用中。"), model.unarchive(a.id))
        assertFalse(service.get(a.id)!!.archived)
    }

    @Test
    fun editCheckRejectsArchivedAndMissingAccounts() {
        val a = service.create("錢包", AccountType.CASH, 0)
        assertEquals(ActionOutcome.Success(""), model.checkEditable(a.id))
        service.archive(a.id)

        assertEquals(ActionOutcome.Failure("編輯失敗，此帳戶(錢包)已封存，無法編輯。"), model.checkEditable(a.id))
        assertEquals(ActionOutcome.Failure("編輯失敗，此帳戶已不存在。"), model.checkEditable("nope"))
    }
}
