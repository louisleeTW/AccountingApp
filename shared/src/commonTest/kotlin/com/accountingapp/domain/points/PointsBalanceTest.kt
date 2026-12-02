package com.accountingapp.domain.points

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The balance of a points account does not use the balance formula of the other accounts, and a points account is
 * not in the total assets and is not converted to TWD (specification 帳戶管理, sections 帳戶類型與幣別 and 點數帳戶;
 * decision D-93). Initial-points edits follow the same save rule as the records.
 */
class PointsBalanceTest {
    private val day = CalendarDate(2026, 11, 28)

    @Test
    fun theBalanceServiceGivesThePointsBalanceOfAPointsAccount() {
        val fixture = PointsFixture(initialPoints = 1_234)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 34, day)

        assertEquals(1_200L, fixture.balances.balanceOf(fixture.account.id))
        assertEquals(1_200L, fixture.balances.accountBalanceOf(fixture.account.id).balance)
    }

    @Test
    fun aPointsAccountHasNoTwdValue() {
        val fixture = PointsFixture(initialPoints = 1_234)

        assertEquals(0L, fixture.balances.accountBalanceOf(fixture.account.id).twdValue)
    }

    @Test
    fun aPointsAccountIsNotInTheTotalAssetsAndDoesNotChangeThem() {
        val fixture = PointsFixture(initialPoints = 1_234)
        val cash = fixture.accounts.create("現金", AccountType.CASH, 10_000)
        assertEquals(10_000L, fixture.balances.totalAssets())

        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 34, day)
        fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 999_999_999, day)

        assertEquals(10_000L, fixture.balances.totalAssets())
        assertEquals(listOf(cash.id), fixture.balances.overview().accounts.map { it.account.id })
    }

    @Test
    fun theOverviewWithOnlyAPointsAccountHasNoTotalAndNoAccountRow() {
        val fixture = PointsFixture(initialPoints = 500)

        val overview = fixture.balances.overview()

        assertEquals(0L, overview.totalAssets)
        assertTrue(overview.accounts.isEmpty())
    }

    @Test
    fun theOverviewListsTheActivePointsAccountsApartSortedByNameWithTheirPointsBalance() {
        val fixture = PointsFixture(initialPoints = 500)
        val second = fixture.accounts.create("Alpha 點", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 7)
        val archived = fixture.accounts.create("封存點", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 9)
        fixture.accounts.archive(archived.id)

        val points = fixture.balances.overview().pointsAccounts

        assertEquals(listOf(second.id, fixture.account.id), points.map { it.account.id })
        assertEquals(listOf(7L, 500L), points.map { it.balance })
    }

    @Test
    fun theBalanceOfAnArchivedPointsAccountIsStillTheSumOfItsRecords() {
        val fixture = PointsFixture(initialPoints = 100)
        fixture.points.add(fixture.account.id, PointsRecordType.INCREASE, 20, day)
        fixture.accounts.archive(fixture.account.id)

        assertEquals(120L, fixture.balances.balanceOf(fixture.account.id))
    }

    @Test
    fun theTransactionsOfOtherAccountsDoNotChangeThePointsBalance() {
        val fixture = PointsFixture(initialPoints = 100)
        val cash = fixture.accounts.create("現金", AccountType.CASH, 10_000)
        val categoryRepository = InMemoryCategoryRepository()
        val food = CategoryService(categoryRepository).add(CategoryType.EXPENSE, "餐飲")
        val transactions = TransactionService(
            fixture.transactionRepository,
            fixture.accountRepository,
            categoryRepository,
            stores = InMemoryStoreRepository(),
        )
        transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 300, accountId = cash.id, categoryId = food.id))

        assertEquals(100L, fixture.balances.balanceOf(fixture.account.id))
        assertEquals(9_700L, fixture.balances.totalAssets())
    }

    @Test
    fun thePointsBalanceDoesNotUseTheInitialBalanceOfTheAccount() {
        val fixture = PointsFixture(initialPoints = 100)

        assertEquals(0L, fixture.account.initialBalance)
        assertEquals(100L, fixture.balance())
    }

    @Test
    fun theBalanceOfAMissingAccountStillFailsWithAccountNotFound() {
        val fixture = PointsFixture()

        assertEquals(DomainError.AccountNotFound, errorOf { fixture.balances.balanceOf("account-99") })
    }

    // ---- an edit of the initial points follows the same save rule ----

    @Test
    fun loweringTheInitialPointsFrom10To2WhenTheBalanceIs5WithOneDecreaseOf5IsRefused() {
        val fixture = PointsFixture(initialPoints = 10)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 5, day)
        assertEquals(5L, fixture.balance())

        assertEquals(
            DomainError.PointsBalanceBelowZero,
            errorOf { fixture.accounts.update(fixture.account.id, "信用卡點數", 0, pointsUnit = "點", initialPoints = 2) },
        )

        assertEquals(10L, fixture.accounts.get(fixture.account.id)!!.initialPoints)
        assertEquals(5L, fixture.balance())
    }

    @Test
    fun loweringTheInitialPointsToTheExactDecreaseGivesBalanceZeroAndIsAllowedButOnePointLessIsRefused() {
        val fixture = PointsFixture(initialPoints = 10)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 5, day)

        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.accounts.update(fixture.account.id, "信用卡點數", 0, pointsUnit = "點", initialPoints = 4) })
        fixture.accounts.update(fixture.account.id, "信用卡點數", 0, pointsUnit = "點", initialPoints = 5)

        assertEquals(0L, fixture.balance())
    }

    @Test
    fun anInitialPointsEditAtMinus5FollowsTheSameRowsAsTheRecords() {
        val fixture = PointsFixture(initialPoints = 10)
        fixture.seed(PointsRecordType.DECREASE, 15)
        assertEquals(-5L, fixture.balance())

        // Lower: -6 and -9 are below 0 and lower than before.
        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.accounts.update(fixture.account.id, "信用卡點數", 0, pointsUnit = "點", initialPoints = 9) })
        // The same initial points: the balance stays -5.
        fixture.accounts.update(fixture.account.id, "新名稱", 0, pointsUnit = "哩", initialPoints = 10)
        assertEquals(-5L, fixture.balance())
        // Higher: -2 is below 0 but higher than before.
        fixture.accounts.update(fixture.account.id, "新名稱", 0, pointsUnit = "哩", initialPoints = 13)
        assertEquals(-2L, fixture.balance())
        // Higher than the decrease: balance 5.
        fixture.accounts.update(fixture.account.id, "新名稱", 0, pointsUnit = "哩", initialPoints = 20)
        assertEquals(5L, fixture.balance())
    }

    @Test
    fun anEditOfTheNameOrTheUnitOnlyDoesNotCheckTheBalanceRule() {
        val fixture = PointsFixture(initialPoints = 10)
        fixture.seed(PointsRecordType.DECREASE, 15)

        val updated = fixture.accounts.update(fixture.account.id, "改名", 0, pointsUnit = "分", initialPoints = 10)

        assertEquals("改名", updated.name)
        assertEquals("分", updated.pointsUnit)
        assertEquals(-5L, fixture.balance())
    }

    @Test
    fun theInitialPointsChecksComeBeforeTheBalanceRule() {
        val fixture = PointsFixture(initialPoints = 10)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 5, day)

        assertEquals(DomainError.InitialPointsOutOfRange, errorOf { fixture.accounts.update(fixture.account.id, "信用卡點數", 0, pointsUnit = "點", initialPoints = -1) })
        assertEquals(DomainError.PointsUnitRequired, errorOf { fixture.accounts.update(fixture.account.id, "信用卡點數", 0, pointsUnit = " ", initialPoints = 2) })
        assertEquals(DomainError.PointsUnitTooLong, errorOf { fixture.accounts.update(fixture.account.id, "信用卡點數", 0, pointsUnit = "哩哩哩哩哩哩", initialPoints = 2) })
        fixture.accounts.create("另一個", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
        assertEquals(DomainError.DuplicateName, errorOf { fixture.accounts.update(fixture.account.id, "另一個", 0, pointsUnit = "點", initialPoints = 2) })
    }

    @Test
    fun theBalanceRuleOfTheInitialPointsCountsTheCardRewardsToo() {
        val fixture = PointsFixture(initialPoints = 10)
        fixture.seed(PointsRecordType.INCREASE, 5, origin = PointsRecordOrigin.CARD_REWARD)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 12, day)
        assertEquals(3L, fixture.balance())
        assertEquals(3L, fixture.balances.balanceOf(fixture.account.id))

        // With the reward: 3 -> 0 is lower but not below 0, so it is allowed. Without the reward it would be -2 -> -5 and refused.
        fixture.accounts.update(fixture.account.id, "信用卡點數", 0, pointsUnit = "點", initialPoints = 7)
        assertEquals(0L, fixture.balance())
        // With the reward: 0 -> -1 is refused.
        assertEquals(DomainError.PointsBalanceBelowZero, errorOf { fixture.accounts.update(fixture.account.id, "信用卡點數", 0, pointsUnit = "點", initialPoints = 6) })
        assertEquals(7L, fixture.accounts.get(fixture.account.id)!!.initialPoints)
    }

    @Test
    fun theBalanceRuleOfTheInitialPointsIgnoresTheRecordsOfAnotherPointsAccount() {
        val fixture = PointsFixture(initialPoints = 10)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 5, day)
        val other = fixture.accounts.create("另一個", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        fixture.points.add(other.id, PointsRecordType.INCREASE, 100, day)

        assertEquals(
            DomainError.PointsBalanceBelowZero,
            errorOf { fixture.accounts.update(fixture.account.id, "信用卡點數", 0, pointsUnit = "點", initialPoints = 2) },
        )

        assertEquals(10L, fixture.accounts.get(fixture.account.id)!!.initialPoints)
    }

    @Test
    fun eachPointsAccountHasTheBalanceOfItsOwnRecordsOnly() {
        val fixture = PointsFixture(initialPoints = 10)
        fixture.points.add(fixture.account.id, PointsRecordType.DECREASE, 5, day)
        val other = fixture.accounts.create("另一個", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 0)
        fixture.points.add(other.id, PointsRecordType.INCREASE, 100, day)

        assertEquals(5L, fixture.balances.balanceOf(fixture.account.id))
        assertEquals(100L, fixture.balances.accountBalanceOf(other.id).balance)
        assertEquals(
            mapOf(fixture.account.id to 5L, other.id to 100L),
            fixture.balances.overview().pointsAccounts.associate { it.account.id to it.balance },
        )
    }

    @Test
    fun theBalanceRuleHelpRefusesOnlyALowerBalanceBelowZero() {
        assertTrue(PointsBalance.refuses(before = 5, after = -1))
        assertTrue(PointsBalance.refuses(before = 0, after = -1))
        assertTrue(PointsBalance.refuses(before = -5, after = -6))
        assertEquals(false, PointsBalance.refuses(before = 5, after = 0))
        assertEquals(false, PointsBalance.refuses(before = -5, after = -5))
        assertEquals(false, PointsBalance.refuses(before = -5, after = -2))
        assertEquals(false, PointsBalance.refuses(before = 5, after = 9))
    }
}
