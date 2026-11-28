package com.accountingapp.domain

import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AccountMinimumBalanceTest {
    private val repository = InMemoryAccountRepository()
    private val service = AccountService(repository, InMemoryPointsRecordRepository(), InMemoryCardRepository())

    @Test
    fun newAccountHasNoMinimumBalanceWhenNoneIsGiven() {
        val account = service.create("錢包", AccountType.CASH, 0)

        assertNull(account.minimumBalance)
        assertNull(repository.get(account.id)!!.minimumBalance)
    }

    @Test
    fun minimumBalanceIsStoredForEveryAccountType() {
        val current = service.create("活存", AccountType.CURRENT, 0, minimumBalance = 5_000)
        val fixed = service.create("定存", AccountType.FIXED_DEPOSIT, 0, minimumBalance = 20_000)
        val cash = service.create("現金", AccountType.CASH, 0, minimumBalance = 100)

        assertEquals(5_000L, repository.get(current.id)!!.minimumBalance)
        assertEquals(20_000L, repository.get(fixed.id)!!.minimumBalance)
        assertEquals(100L, repository.get(cash.id)!!.minimumBalance)
    }

    @Test
    fun minimumBalanceAcceptsZeroAndTheUpperLimit() {
        val zero = service.create("零", AccountType.CASH, 0, minimumBalance = 0)
        val max = service.create("上限", AccountType.CASH, 0, minimumBalance = 999_999_999)

        assertEquals(0L, zero.minimumBalance)
        assertEquals(999_999_999L, max.minimumBalance)
    }

    @Test
    fun minimumBalanceOutsideZeroToNineNineNineMillionIsRejectedOnCreateAndUpdate() {
        val account = service.create("錢包", AccountType.CASH, 0)

        val negative = assertFailsWith<DomainException> { service.create("A", AccountType.CASH, 0, minimumBalance = -1) }
        val tooBig = assertFailsWith<DomainException> { service.create("B", AccountType.CASH, 0, minimumBalance = 1_000_000_000) }
        val onUpdate = assertFailsWith<DomainException> { service.update(account.id, "錢包", 0, minimumBalance = -5) }

        assertEquals(DomainError.MinimumBalanceOutOfRange, negative.error)
        assertEquals(DomainError.MinimumBalanceOutOfRange, tooBig.error)
        assertEquals(DomainError.MinimumBalanceOutOfRange, onUpdate.error)
        assertEquals(1, service.list().size)
        assertNull(repository.get(account.id)!!.minimumBalance)
    }

    @Test
    fun updateChangesAndClearsTheMinimumBalance() {
        val account = service.create("錢包", AccountType.CASH, 0, minimumBalance = 1_000)

        service.update(account.id, "錢包", 0, minimumBalance = 2_500)
        assertEquals(2_500L, repository.get(account.id)!!.minimumBalance)

        service.update(account.id, "錢包", 0, minimumBalance = null)
        assertNull(repository.get(account.id)!!.minimumBalance)
    }

    @Test
    fun minimumBalanceStaysWithTheAccountAfterRenameArchiveAndRestore() {
        val account = service.create("錢包", AccountType.CASH, 0, minimumBalance = 1_000)

        service.update(account.id, "新錢包", 0, minimumBalance = 1_000)
        service.archive(account.id)
        service.unarchive(account.id)

        val saved = repository.get(account.id)!!
        assertEquals("新錢包", saved.name)
        assertEquals(1_000L, saved.minimumBalance)
    }
}
