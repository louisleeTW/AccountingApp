package com.accountingapp.domain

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
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountServiceTest {
    private val service = AccountService(InMemoryAccountRepository(), InMemoryPointsRecordRepository(), InMemoryCardRepository())

    @Test
    fun createdAccountIsActiveTwdWithTrimmedName() {
        val account = service.create(name = "  玉山活存 ", type = AccountType.CURRENT, initialBalance = 10_000)

        assertEquals("玉山活存", account.name)
        assertEquals(AccountType.CURRENT, account.type)
        assertEquals(Currency.TWD, account.currency)
        assertEquals(10_000, account.initialBalance)
        assertEquals(false, account.archived)
        assertEquals(account, service.get(account.id))
    }

    @Test
    fun allThreeAccountTypesCanBeCreated() {
        service.create("活存", AccountType.CURRENT, 0)
        service.create("定存", AccountType.FIXED_DEPOSIT, 0)
        service.create("現金", AccountType.CASH, 0)

        assertEquals(
            setOf(AccountType.CURRENT, AccountType.FIXED_DEPOSIT, AccountType.CASH),
            service.list(includeArchived = true).map { it.type }.toSet(),
        )
    }

    @Test
    fun blankNameIsRejected() {
        val error = assertFailsWith<DomainException> { service.create("   ", AccountType.CASH, 0) }

        assertEquals(DomainError.NameRequired, error.error)
    }

    @Test
    fun nameLongerThanTwentyCharactersIsRejected() {
        val error = assertFailsWith<DomainException> { service.create("a".repeat(21), AccountType.CASH, 0) }

        assertEquals(DomainError.NameTooLong, error.error)
        service.create("a".repeat(20), AccountType.CASH, 0)
    }

    @Test
    fun duplicateNameIgnoresCaseAndSpacesAndIncludesArchivedAccounts() {
        val wallet = service.create("Wallet", AccountType.CASH, 0)
        service.archive(wallet.id)

        val error = assertFailsWith<DomainException> { service.create(" wallet ", AccountType.CURRENT, 0) }

        assertEquals(DomainError.DuplicateName, error.error)
    }

    @Test
    fun initialBalanceMustBeWithinInputRange() {
        service.create("下限", AccountType.CASH, -999_999_999)
        service.create("上限", AccountType.CASH, 999_999_999)

        val error = assertFailsWith<DomainException> { service.create("超出", AccountType.CASH, 1_000_000_000) }

        assertEquals(DomainError.AmountOutOfRange, error.error)
    }

    @Test
    fun fixedDepositKeepsMaturityDateAndRateAsNotes() {
        val account = service.create(
            name = "一年定存",
            type = AccountType.FIXED_DEPOSIT,
            initialBalance = 100_000,
            maturityDate = CalendarDate(2027, 10, 30),
            interestRate = InterestRate.parse("1.75"),
        )

        assertEquals(CalendarDate(2027, 10, 30), account.maturityDate)
        assertEquals("1.75", account.interestRate.toString())
        assertEquals(100_000, account.initialBalance)
    }

    @Test
    fun maturityDateAndRateAreOptionalForFixedDeposit() {
        val account = service.create("定存", AccountType.FIXED_DEPOSIT, 0)

        assertNull(account.maturityDate)
        assertNull(account.interestRate)
    }

    @Test
    fun nonFixedDepositDropsMaturityDateAndRate() {
        val account = service.create(
            name = "活存",
            type = AccountType.CURRENT,
            initialBalance = 0,
            maturityDate = CalendarDate(2027, 1, 1),
            interestRate = InterestRate.parse("1"),
        )

        assertNull(account.maturityDate)
        assertNull(account.interestRate)
    }

    @Test
    fun interestRateAllowsZeroToHundredWithTwoDecimals() {
        assertEquals("0", InterestRate.parse("0").toString())
        assertEquals("100", InterestRate.parse("100").toString())
        assertEquals("1.5", InterestRate.parse("1.50").toString())
        assertEquals(DomainError.RateOutOfRange, assertFailsWith<DomainException> { InterestRate.parse("100.01") }.error)
        assertEquals(DomainError.RateOutOfRange, assertFailsWith<DomainException> { InterestRate.parse("-1") }.error)
        assertEquals(DomainError.RateTooManyDecimals, assertFailsWith<DomainException> { InterestRate.parse("1.234") }.error)
    }

    @Test
    fun updateChangesNameAndNotesButNotType() {
        val account = service.create("定存", AccountType.FIXED_DEPOSIT, 5_000)

        val updated = service.update(
            id = account.id,
            name = "台銀定存",
            initialBalance = 6_000,
            maturityDate = CalendarDate(2027, 5, 1),
            interestRate = InterestRate.parse("2"),
        )

        assertEquals("台銀定存", updated.name)
        assertEquals(AccountType.FIXED_DEPOSIT, updated.type)
        assertEquals(6_000, updated.initialBalance)
        assertEquals(CalendarDate(2027, 5, 1), service.get(account.id)?.maturityDate)
    }

    @Test
    fun updateStoresTheInterestRateOfAUsdFixedDepositAndReadsItBack() {
        val account = service.create(
            "Edit USD", AccountType.FIXED_DEPOSIT, 10_000,
            currency = Currency.USD, initialRate = ExchangeRate.parse("31.00"),
        )

        service.update(
            id = account.id,
            name = "Edit USD",
            initialBalance = 12_050,
            maturityDate = CalendarDate(2028, 1, 31),
            interestRate = InterestRate.parse("2.25"),
            minimumBalance = 5_025,
            initialRate = ExchangeRate.parse("31.50"),
        )

        val stored = service.get(account.id)!!
        assertEquals("2.25", stored.interestRate.toString())
        assertEquals(CalendarDate(2028, 1, 31), stored.maturityDate)
        assertEquals(12_050L, stored.initialBalance)
        assertEquals(5_025L, stored.minimumBalance)
        assertEquals(ExchangeRate.parse("31.50"), stored.initialRate)
        assertEquals(Currency.USD, stored.currency)
    }

    @Test
    fun updateReplacesAnEarlierInterestRateWithTheNewOne() {
        val account = service.create(
            "定存", AccountType.FIXED_DEPOSIT, 5_000, interestRate = InterestRate.parse("1.5"),
        )

        service.update(account.id, "定存", 5_000, interestRate = InterestRate.parse("2.25"))

        assertEquals("2.25", service.get(account.id)!!.interestRate.toString())
    }

    @Test
    fun updateMayKeepOwnNameButNotTakeAnotherAccountName() {
        val a = service.create("A", AccountType.CASH, 0)
        service.create("B", AccountType.CASH, 0)

        service.update(a.id, name = "a", initialBalance = 0)
        val error = assertFailsWith<DomainException> { service.update(a.id, name = "b", initialBalance = 0) }

        assertEquals(DomainError.DuplicateName, error.error)
    }

    @Test
    fun updateRefusedForADuplicateNameWithOtherCaseAndSpacesKeepsTheStoredAccount() {
        val storeA = service.create("Store A", AccountType.CURRENT, 1_200)
        val storeB = service.create("Store B", AccountType.CURRENT, 2_500, minimumBalance = 300)

        val error = assertFailsWith<DomainException> {
            service.update(storeB.id, name = " store a ", initialBalance = 9_999, minimumBalance = 777)
        }

        assertEquals(DomainError.DuplicateName, error.error)
        val stored = service.get(storeB.id)!!
        assertEquals("Store B", stored.name)
        assertEquals(2_500L, stored.initialBalance)
        assertEquals(300L, stored.minimumBalance)
        assertEquals(storeB, stored)
        assertEquals(storeA, service.get(storeA.id))
    }

    @Test
    fun updateRefusedForTheNameOfAUsdFixedDepositKeepsTheStoredAccountAndTheOtherAccount() {
        val editUsd = service.create(
            "Edit USD", AccountType.FIXED_DEPOSIT, 10_000,
            currency = Currency.USD, initialRate = ExchangeRate.parse("31.00"),
        )
        val storeB = service.create("Store B", AccountType.CURRENT, 2_500, minimumBalance = 300)

        val error = assertFailsWith<DomainException> {
            service.update(storeB.id, name = " EDIT usd ", initialBalance = 2_500, minimumBalance = 300)
        }

        assertEquals(DomainError.DuplicateName, error.error)
        assertEquals("Store B", service.get(storeB.id)!!.name)
        assertEquals(storeB, service.get(storeB.id))
        assertEquals(editUsd, service.get(editUsd.id))
    }

    @Test
    fun updateChangesTheNameBalanceAndMinimumBalanceOfATwdAccount() {
        val storeA = service.create("Store A", AccountType.CURRENT, 1_200)

        service.update(storeA.id, name = "Store B", initialBalance = 2_500, minimumBalance = 300)

        val stored = service.get(storeA.id)!!
        assertEquals("Store B", stored.name)
        assertEquals(2_500L, stored.initialBalance)
        assertEquals(300L, stored.minimumBalance)
        assertEquals(Currency.TWD, stored.currency)
    }

    @Test
    fun updateOfAnArchivedAccountIsRefusedAndTheStoredAccountStays() {
        val account = service.create("Old Store", AccountType.CASH, 700, minimumBalance = 50)
        val archived = service.archive(account.id)

        val error = assertFailsWith<DomainException> {
            service.update(account.id, name = "New Name", initialBalance = 1, minimumBalance = null)
        }

        assertEquals(DomainError.AccountArchived, error.error)
        assertEquals(archived, service.get(account.id))
        assertEquals("Old Store", service.get(account.id)!!.name)
    }

    @Test
    fun archivedAccountCannotBeEdited() {
        val account = service.create("舊帳戶", AccountType.CASH, 0)
        service.archive(account.id)

        val error = assertFailsWith<DomainException> { service.update(account.id, "新名稱", 0) }

        assertEquals(DomainError.AccountArchived, error.error)
    }

    @Test
    fun missingAccountCannotBeEdited() {
        val error = assertFailsWith<DomainException> { service.update("missing", "x", 0) }

        assertEquals(DomainError.AccountNotFound, error.error)
    }

    @Test
    fun archiveAndUnarchiveFollowTheStateRules() {
        val account = service.create("帳戶", AccountType.CASH, 300)

        assertTrue(service.archive(account.id).archived)
        assertEquals(DomainError.AccountArchived, assertFailsWith<DomainException> { service.archive(account.id) }.error)
        assertEquals(false, service.unarchive(account.id).archived)
        assertEquals(DomainError.AccountNotArchived, assertFailsWith<DomainException> { service.unarchive(account.id) }.error)
        assertEquals(300, service.get(account.id)?.initialBalance)
    }

    @Test
    fun listHidesArchivedByDefaultAndSortsActiveFirstThenByName() {
        val c = service.create("C", AccountType.CASH, 0)
        service.create("B", AccountType.CASH, 0)
        service.create("A", AccountType.CASH, 0)
        service.archive(c.id)
        val z = service.create("Z", AccountType.CASH, 0)
        service.archive(z.id)

        assertEquals(listOf("A", "B"), service.list().map { it.name })
        assertEquals(listOf("A", "B", "C", "Z"), service.list(includeArchived = true).map { it.name })
    }

    @Test
    fun failingBeforeUnarchiveHookStopsTheRestore() {
        val repository = InMemoryAccountRepository()
        val seed = AccountService(repository, InMemoryPointsRecordRepository(), InMemoryCardRepository()).create("帳戶", AccountType.CASH, 0).also { AccountService(repository, InMemoryPointsRecordRepository(), InMemoryCardRepository()).archive(it.id) }
        val failing = AccountService(repository, InMemoryPointsRecordRepository(), InMemoryCardRepository(), beforeUnarchive = { throw IllegalStateException("write failed") })

        assertFailsWith<IllegalStateException> { failing.unarchive(seed.id) }

        assertEquals(true, repository.get(seed.id)?.archived)
    }

    @Test
    fun beforeUnarchiveHookRunsOnlyAfterTheChecksPass() {
        val calls = mutableListOf<String>()
        val hooked = AccountService(InMemoryAccountRepository(), InMemoryPointsRecordRepository(), InMemoryCardRepository(), beforeUnarchive = { calls += it })
        val account = hooked.create("帳戶", AccountType.CASH, 0)

        assertFailsWith<DomainException> { hooked.unarchive(account.id) }
        assertFailsWith<DomainException> { hooked.unarchive("missing") }
        assertEquals(emptyList(), calls)
        hooked.archive(account.id)
        hooked.unarchive(account.id)
        assertEquals(listOf(account.id), calls)
    }
}
