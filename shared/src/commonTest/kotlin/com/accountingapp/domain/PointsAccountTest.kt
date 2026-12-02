package com.accountingapp.domain

import com.accountingapp.domain.account.Account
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The account type 點數 (specification 帳戶管理, sections 帳戶類型與幣別 and 點數帳戶, decisions D-92 and D-93). */
class PointsAccountTest {
    private val service = AccountService(InMemoryAccountRepository(), InMemoryPointsRecordRepository(), InMemoryCardRepository())

    private fun createPoints(
        name: String = "航空哩程",
        unit: String? = "哩",
        points: Long? = 1_200,
    ): Account = service.create(name = name, type = AccountType.POINTS, initialBalance = 0, pointsUnit = unit, initialPoints = points)

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException> { block() }.error

    @Test
    fun aPointsAccountKeepsItsNameUnitAndInitialPoints() {
        val account = createPoints()

        assertEquals("航空哩程", account.name)
        assertEquals(AccountType.POINTS, account.type)
        assertEquals("哩", account.pointsUnit)
        assertEquals(1_200L, account.initialPoints)
        assertFalse(account.archived)
        assertEquals(account, service.get(account.id))
    }

    @Test
    fun aPointsAccountHasNoBalanceRateDateInterestMinimumBalanceOrInitialRate() {
        val account = createPoints()

        assertEquals(0L, account.initialBalance)
        assertNull(account.maturityDate)
        assertNull(account.interestRate)
        assertNull(account.minimumBalance)
        assertNull(account.initialRate)
    }

    @Test
    fun theInitialPointsDefaultToZeroWhenNoneIsGiven() {
        assertEquals(0L, createPoints(points = null).initialPoints)
    }

    @Test
    fun theUnitIsTrimmedOnSave() {
        assertEquals("哩", createPoints(name = "A", unit = "  哩 ").pointsUnit)
    }

    @Test
    fun aMissingOrSpacesOnlyUnitIsRequired() {
        assertEquals(DomainError.PointsUnitRequired, errorOf { createPoints(unit = null) })
        assertEquals(DomainError.PointsUnitRequired, errorOf { createPoints(unit = "") })
        assertEquals(DomainError.PointsUnitRequired, errorOf { createPoints(unit = "   ") })
        assertEquals(DomainError.PointsUnitRequired, errorOf { createPoints(unit = "　") })
        assertTrue(service.list(includeArchived = true).isEmpty())
    }

    @Test
    fun aUnitOfFiveCharactersIsAcceptedAndSixIsRefused() {
        assertEquals("哩哩哩哩哩", createPoints(name = "五字", unit = "哩哩哩哩哩").pointsUnit)
        assertEquals("哩哩哩哩哩", createPoints(name = "五字加空白", unit = " 哩哩哩哩哩 ").pointsUnit)

        assertEquals(DomainError.PointsUnitTooLong, errorOf { createPoints(name = "六字", unit = "哩哩哩哩哩哩") })
        assertEquals(DomainError.PointsUnitTooLong, errorOf { createPoints(name = "六字加空白", unit = " 哩哩哩哩哩哩 ") })
        assertEquals(2, service.list().size)
    }

    @Test
    fun theInitialPointsRangeIsZeroToNineHundredNinetyNineMillion() {
        assertEquals(0L, createPoints(name = "零", points = 0).initialPoints)
        assertEquals(999_999_999L, createPoints(name = "上限", points = 999_999_999).initialPoints)

        assertEquals(DomainError.InitialPointsOutOfRange, errorOf { createPoints(name = "負一", points = -1) })
        assertEquals(DomainError.InitialPointsOutOfRange, errorOf { createPoints(name = "超過", points = 1_000_000_000) })
        assertEquals(2, service.list().size)
    }

    @Test
    fun aPointsAccountIgnoresTheFieldsThatItDoesNotHave() {
        val account = service.create(
            name = "點",
            type = AccountType.POINTS,
            initialBalance = 500,
            maturityDate = CalendarDate(2027, 1, 1),
            interestRate = InterestRate.parse("1.5"),
            minimumBalance = 100,
            currency = Currency.USD,
            initialRate = ExchangeRate.parse("31"),
            pointsUnit = "點",
            initialPoints = 7,
        )

        assertEquals(0L, account.initialBalance)
        assertNull(account.maturityDate)
        assertNull(account.interestRate)
        assertNull(account.minimumBalance)
        assertNull(account.initialRate)
        assertEquals(Currency.TWD, account.currency)
        assertEquals(7L, account.initialPoints)
    }

    @Test
    fun anotherTypeKeepsNoUnitAndNoInitialPoints() {
        for ((index, type) in listOf(AccountType.CURRENT, AccountType.FIXED_DEPOSIT, AccountType.CASH).withIndex()) {
            val account = service.create("帳戶$index", type, 100, pointsUnit = "哩", initialPoints = 5)

            assertNull(account.pointsUnit)
            assertNull(account.initialPoints)
            assertEquals(100L, account.initialBalance)
        }
    }

    @Test
    fun theNameIsCheckedBeforeTheUnitAndTheUnitBeforeTheInitialPoints() {
        createPoints(name = "航空哩程")

        assertEquals(DomainError.NameRequired, errorOf { createPoints(name = " ", unit = null, points = -1) })
        assertEquals(DomainError.NameTooLong, errorOf { createPoints(name = "a".repeat(21), unit = null, points = -1) })
        assertEquals(DomainError.DuplicateName, errorOf { createPoints(name = " 航空哩程 ", unit = null, points = -1) })
        assertEquals(DomainError.PointsUnitRequired, errorOf { createPoints(name = "新", unit = " ", points = -1) })
        assertEquals(DomainError.PointsUnitTooLong, errorOf { createPoints(name = "新", unit = "哩哩哩哩哩哩", points = -1) })
        assertEquals(DomainError.InitialPointsOutOfRange, errorOf { createPoints(name = "新", unit = "哩", points = -1) })
    }

    @Test
    fun aPointsAccountNameMustDifferFromEveryOtherAccountIncludingArchivedOnesAndIgnoringCase() {
        service.create("Cash", AccountType.CASH, 0)
        val archived = createPoints(name = "Miles")
        service.archive(archived.id)

        assertEquals(DomainError.DuplicateName, errorOf { createPoints(name = " cash ") })
        assertEquals(DomainError.DuplicateName, errorOf { createPoints(name = "MILES") })
        assertEquals(DomainError.DuplicateName, errorOf { service.create("miles", AccountType.CASH, 0) })
    }

    @Test
    fun editChangesTheNameTheUnitAndTheInitialPointsButNotTheType() {
        val account = createPoints(name = "信用卡點數", unit = "點", points = 1_234)

        val updated = service.update(account.id, name = " 回饋點數 ", initialBalance = 99, pointsUnit = " 分 ", initialPoints = 50)

        assertEquals(AccountType.POINTS, updated.type)
        assertEquals("回饋點數", updated.name)
        assertEquals("分", updated.pointsUnit)
        assertEquals(50L, updated.initialPoints)
        assertEquals(0L, updated.initialBalance)
        assertEquals(updated, service.get(account.id))
    }

    @Test
    fun editKeepsTheNoCurrencyNoRateNoMinimumBalanceShapeOfAPointsAccount() {
        val account = createPoints()

        val updated = service.update(
            account.id,
            name = "航空哩程",
            initialBalance = 500,
            maturityDate = CalendarDate(2027, 1, 1),
            interestRate = InterestRate.parse("2"),
            minimumBalance = 10,
            initialRate = ExchangeRate.parse("31"),
            pointsUnit = "哩",
            initialPoints = 1_200,
        )

        assertEquals(account, updated)
    }

    @Test
    fun editOfAPointsAccountChecksTheUnitAndTheInitialPointsAndKeepsTheStoredAccountOnFailure() {
        val account = createPoints()

        assertEquals(DomainError.PointsUnitRequired, errorOf { service.update(account.id, "航空哩程", 0, pointsUnit = "   ", initialPoints = 1) })
        assertEquals(DomainError.PointsUnitTooLong, errorOf { service.update(account.id, "航空哩程", 0, pointsUnit = "哩哩哩哩哩哩", initialPoints = 1) })
        assertEquals(DomainError.InitialPointsOutOfRange, errorOf { service.update(account.id, "航空哩程", 0, pointsUnit = "哩", initialPoints = -1) })
        assertEquals(DomainError.InitialPointsOutOfRange, errorOf { service.update(account.id, "航空哩程", 0, pointsUnit = "哩", initialPoints = 1_000_000_000) })

        assertEquals(account, service.get(account.id))
    }

    @Test
    fun editChecksTheNameBeforeTheUnitAndTheUnitBeforeTheInitialPoints() {
        val account = createPoints()
        service.create("現金", AccountType.CASH, 0)

        assertEquals(DomainError.DuplicateName, errorOf { service.update(account.id, "現金", 0, pointsUnit = " ", initialPoints = -1) })
        assertEquals(DomainError.PointsUnitRequired, errorOf { service.update(account.id, "新名", 0, pointsUnit = " ", initialPoints = -1) })
        assertEquals(DomainError.InitialPointsOutOfRange, errorOf { service.update(account.id, "新名", 0, pointsUnit = "哩", initialPoints = -1) })
    }

    @Test
    fun editOfAnArchivedOrMissingPointsAccountIsRefusedBeforeAnyFieldCheck() {
        val account = createPoints()
        service.archive(account.id)

        assertEquals(DomainError.AccountArchived, errorOf { service.update(account.id, " ", 0, pointsUnit = " ", initialPoints = -1) })
        assertEquals(DomainError.AccountNotFound, errorOf { service.update("none", " ", 0, pointsUnit = " ", initialPoints = -1) })
    }

    @Test
    fun editOfAnotherTypeIgnoresAUnitAndInitialPoints() {
        val cash = service.create("現金", AccountType.CASH, 100)

        val updated = service.update(cash.id, "現金", 100, pointsUnit = "哩", initialPoints = 5)

        assertNull(updated.pointsUnit)
        assertNull(updated.initialPoints)
    }

    @Test
    fun archiveAndRestoreKeepTheUnitAndTheInitialPoints() {
        val account = createPoints()

        val archived = service.archive(account.id)
        val restored = service.unarchive(account.id)

        assertTrue(archived.archived)
        assertEquals("哩", archived.pointsUnit)
        assertEquals(1_200L, archived.initialPoints)
        assertEquals(account, restored)
    }
}
