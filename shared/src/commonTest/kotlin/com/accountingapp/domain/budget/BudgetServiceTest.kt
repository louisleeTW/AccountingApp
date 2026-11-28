package com.accountingapp.domain.budget

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Counts how often the settings of a target are read from the repository. */
private class CountingBudgetRepository(private val inner: BudgetRepository) : BudgetRepository by inner {
    var reads = 0

    override fun settingsOf(target: BudgetTarget): Map<YearMonth, BudgetSetting> =
        inner.settingsOf(target).also { reads++ }

    override fun settingsOfAll(kind: BudgetKind): Map<String, Map<YearMonth, BudgetSetting>> =
        inner.settingsOfAll(kind).also { reads++ }
}

class BudgetServiceTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val budgets = BudgetService(InMemoryBudgetRepository(), accounts, categories, transactionRepo)

    private val cash = accounts.create("現金", AccountType.CASH, 0)
    private val bank = accounts.create("銀行", AccountType.CURRENT, 0)
    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val traffic = categories.add(CategoryType.EXPENSE, "交通")
    private val salary = categories.add(CategoryType.INCOME, "薪資")

    private fun month(year: Int, month: Int) = YearMonth(year, month)

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    private fun accountRow(month: YearMonth, id: String) = budgets.accountRows(month).first { it.targetId == id }

    private fun categoryRow(month: YearMonth, id: String) = budgets.categoryRows(month).first { it.targetId == id }

    // 預算月份規則

    @Test
    fun monthExampleOfTheSpecificationGivesUnlimited5000_3000_Unlimited_2000() {
        val target = BudgetTarget.account(cash.id)
        budgets.setAmount(target, month(2026, 9), 5_000)
        budgets.setAmount(target, month(2026, 11), 3_000)
        budgets.setUnlimited(target, month(2027, 1))
        budgets.setAmount(target, month(2027, 3), 2_000)

        assertNull(budgets.effectiveBudget(target, month(2026, 8)))
        assertEquals(5_000L, budgets.effectiveBudget(target, month(2026, 10)))
        assertEquals(3_000L, budgets.effectiveBudget(target, month(2026, 12)))
        assertNull(budgets.effectiveBudget(target, month(2027, 2)))
        assertEquals(2_000L, budgets.effectiveBudget(target, month(2027, 4)))
    }

    @Test
    fun monthWithItsOwnAmountUsesItAndMonthsBeforeTheFirstSettingHaveNoLimit() {
        val target = BudgetTarget.category(food.id)
        budgets.setAmount(target, month(2026, 9), 5_000)

        assertEquals(5_000L, budgets.effectiveBudget(target, month(2026, 9)))
        assertNull(budgets.effectiveBudget(target, month(2026, 8)))
        assertNull(budgets.effectiveBudget(target, month(2025, 12)))
    }

    @Test
    fun changeOfOneMonthAppliesToLaterMonthsWithoutOwnAmountOnly() {
        val target = BudgetTarget.account(cash.id)
        budgets.setAmount(target, month(2026, 9), 5_000)
        budgets.setAmount(target, month(2026, 11), 3_000)
        budgets.setUnlimited(target, month(2027, 2))

        budgets.setAmount(target, month(2026, 9), 4_000)

        assertEquals(4_000L, budgets.effectiveBudget(target, month(2026, 10)))
        assertEquals(3_000L, budgets.effectiveBudget(target, month(2026, 11)))
        assertEquals(3_000L, budgets.effectiveBudget(target, month(2027, 1)))
        assertNull(budgets.effectiveBudget(target, month(2027, 2)))
        assertNull(budgets.effectiveBudget(target, month(2027, 6)))
    }

    @Test
    fun anyMonthCanBeChangedIncludingPastAndFutureMonths() {
        val target = BudgetTarget.account(cash.id)

        budgets.setAmount(target, month(2020, 1), 100)
        budgets.setAmount(target, month(2099, 12), 900)

        assertEquals(100L, budgets.effectiveBudget(target, month(2026, 11)))
        assertEquals(900L, budgets.effectiveBudget(target, month(2100, 1)))
    }

    @Test
    fun accountAndCategoryBudgetsAreIndependent() {
        budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 5_000)

        assertNull(budgets.effectiveBudget(BudgetTarget.account(bank.id), month(2026, 11)))
        assertNull(budgets.effectiveBudget(BudgetTarget.category(food.id), month(2026, 11)))
    }

    // 預算金額規則

    @Test
    fun amountMustBeAnIntegerFrom1To999999999() {
        val target = BudgetTarget.account(cash.id)

        assertEquals(DomainError.BudgetAmountOutOfRange, errorOf { budgets.setAmount(target, month(2026, 11), 0) })
        assertEquals(DomainError.BudgetAmountOutOfRange, errorOf { budgets.setAmount(target, month(2026, 11), -5) })
        assertEquals(DomainError.BudgetAmountOutOfRange, errorOf { budgets.setAmount(target, month(2026, 11), 1_000_000_000) })
        assertNull(budgets.effectiveBudget(target, month(2026, 11)))

        budgets.setAmount(target, month(2026, 11), 1)
        assertEquals(1L, budgets.effectiveBudget(target, month(2026, 11)))
        budgets.setAmount(target, month(2026, 12), 999_999_999)
        assertEquals(999_999_999L, budgets.effectiveBudget(target, month(2026, 12)))
    }

    // 計算規則

    private fun expense(date: CalendarDate, amount: Long, accountId: String, categoryId: String) =
        transactions.add(TransactionDraft(TransactionType.EXPENSE, date, amount, accountId, categoryId = categoryId))

    @Test
    fun calculationExampleOfTheSpecificationGivesTheSpecifiedRows() {
        val oldCard = accounts.create("舊卡", AccountType.CURRENT, 0)
        expense(CalendarDate(2026, 11, 3), 1_200, cash.id, food.id)
        expense(CalendarDate(2026, 11, 10), 2_000, bank.id, food.id)
        expense(CalendarDate(2026, 11, 12), 500, oldCard.id, food.id)
        expense(CalendarDate(2026, 11, 15), 300, cash.id, traffic.id)
        transactions.add(TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 11, 20), 50_000, cash.id, categoryId = salary.id))
        transactions.add(TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 11, 22), 1_000, cash.id, toAccountId = bank.id))
        expense(CalendarDate(2026, 11, 28), 3_600, cash.id, food.id)
        expense(CalendarDate(2026, 12, 1), 800, cash.id, food.id)
        accounts.archive(oldCard.id)
        budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 5_000)
        budgets.setAmount(BudgetTarget.category(food.id), month(2026, 11), 8_000)

        val accountRows = budgets.accountRows(month(2026, 11))
        val categoryRows = budgets.categoryRows(month(2026, 11))

        assertEquals(
            listOf(
                BudgetRow(cash.id, "現金", budget = 5_000, used = 5_100),
                BudgetRow(bank.id, "銀行", budget = null, used = 2_000),
            ),
            accountRows,
        )
        assertEquals(-100L, accountRows[0].remaining)
        assertEquals(true, accountRows[0].overspent)
        assertNull(accountRows[1].remaining)
        assertEquals(
            listOf(
                BudgetRow(food.id, "餐飲", budget = 8_000, used = 7_300),
                BudgetRow(traffic.id, "交通", budget = null, used = 300),
            ),
            categoryRows,
        )
        assertEquals(700L, categoryRows[0].remaining)
        assertEquals(false, categoryRows[0].overspent)
    }

    @Test
    fun monthWithoutExpensesHasUsedZeroAndRemainingEqualToTheBudget() {
        budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 5_000)

        val row = accountRow(month(2026, 11), cash.id)

        assertEquals(0L, row.used)
        assertEquals(5_000L, row.remaining)
        assertEquals(false, row.overspent)
    }

    @Test
    fun usedEqualToTheBudgetIsNotOverspent() {
        expense(CalendarDate(2026, 11, 3), 5_000, cash.id, food.id)
        budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 5_000)

        val row = accountRow(month(2026, 11), cash.id)

        assertEquals(0L, row.remaining)
        assertEquals(false, row.overspent)
    }

    @Test
    fun recordsOnTheFirstAndLastDayBelongToTheMonthAndFutureDatesCount() {
        expense(CalendarDate(2026, 11, 1), 10, cash.id, food.id)
        expense(CalendarDate(2026, 11, 30), 20, cash.id, food.id)
        expense(CalendarDate(2026, 10, 31), 400, cash.id, food.id)
        expense(CalendarDate(2030, 6, 15), 70, cash.id, food.id)

        assertEquals(30L, accountRow(month(2026, 11), cash.id).used)
        assertEquals(70L, categoryRow(month(2030, 6), food.id).used)
    }

    @Test
    fun budgetOfAMonthWithoutOwnAmountFollowsTheEarlierMonthInTheRows() {
        budgets.setAmount(BudgetTarget.category(food.id), month(2026, 9), 800)

        assertEquals(800L, categoryRow(month(2026, 12), food.id).budget)
        assertNull(categoryRow(month(2026, 8), food.id).budget)
    }

    // 列出的對象

    @Test
    fun accountRowsListActiveAccountsSortedAsTheAccountList() {
        val abc = accounts.create("A帳戶", AccountType.CASH, 0)
        accounts.archive(bank.id)

        assertEquals(accounts.list().map { it.id }, budgets.accountRows(month(2026, 11)).map { it.targetId })
        assertEquals(listOf(abc.id, cash.id), budgets.accountRows(month(2026, 11)).map { it.targetId })
    }

    @Test
    fun categoryRowsListEnabledExpenseCategoriesInTheOrderOfTheCategoryList() {
        categories.disable(food.id)
        val shopping = categories.add(CategoryType.EXPENSE, "購物")

        val ids = budgets.categoryRows(month(2026, 11)).map { it.targetId }

        assertEquals(listOf(traffic.id, shopping.id), ids)
        assertEquals(false, salary.id in ids)
    }

    @Test
    fun archivedAccountKeepsItsBudgetAndShowsItAgainAfterRestore() {
        budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 5_000)

        accounts.archive(cash.id)
        assertEquals(false, cash.id in budgets.accountRows(month(2026, 11)).map { it.targetId })
        accounts.unarchive(cash.id)

        assertEquals(5_000L, accountRow(month(2026, 11), cash.id).budget)
    }

    @Test
    fun disabledCategoryKeepsItsBudgetAndShowsItAgainAfterEnable() {
        budgets.setAmount(BudgetTarget.category(food.id), month(2026, 11), 8_000)

        categories.disable(food.id)
        assertEquals(false, food.id in budgets.categoryRows(month(2026, 11)).map { it.targetId })
        categories.enable(food.id)

        assertEquals(8_000L, categoryRow(month(2026, 11), food.id).budget)
    }

    @Test
    fun renamedAccountAndCategoryKeepTheirBudgetUnderTheNewName() {
        budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 5_000)
        budgets.setAmount(BudgetTarget.category(food.id), month(2026, 11), 8_000)

        accounts.update(cash.id, "錢包", 0)
        categories.rename(food.id, "外食")

        assertEquals(BudgetRow(cash.id, "錢包", 5_000, 0), accountRow(month(2026, 11), cash.id))
        assertEquals(BudgetRow(food.id, "外食", 8_000, 0), categoryRow(month(2026, 11), food.id))
    }

    // 設定時的檢查

    @Test
    fun settingBudgetOfAnArchivedAccountFailsAndKeepsTheStoredBudget() {
        budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 5_000)
        accounts.archive(cash.id)

        assertEquals(DomainError.AccountArchived, errorOf { budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 1) })
        assertEquals(DomainError.AccountArchived, errorOf { budgets.setUnlimited(BudgetTarget.account(cash.id), month(2026, 11)) })
        accounts.unarchive(cash.id)
        assertEquals(5_000L, budgets.effectiveBudget(BudgetTarget.account(cash.id), month(2026, 11)))
    }

    @Test
    fun settingBudgetOfADisabledCategoryFailsAndKeepsTheStoredBudget() {
        budgets.setAmount(BudgetTarget.category(food.id), month(2026, 11), 8_000)
        categories.disable(food.id)

        assertEquals(DomainError.CategoryDisabled, errorOf { budgets.setAmount(BudgetTarget.category(food.id), month(2026, 11), 1) })
        assertEquals(DomainError.CategoryDisabled, errorOf { budgets.setUnlimited(BudgetTarget.category(food.id), month(2026, 11)) })
        categories.enable(food.id)
        assertEquals(8_000L, budgets.effectiveBudget(BudgetTarget.category(food.id), month(2026, 11)))
    }

    @Test
    fun missingTargetsAndIncomeCategoriesCannotHaveABudget() {
        assertEquals(DomainError.AccountNotFound, errorOf { budgets.setAmount(BudgetTarget.account("nope"), month(2026, 11), 1) })
        assertEquals(DomainError.CategoryNotFound, errorOf { budgets.setAmount(BudgetTarget.category("nope"), month(2026, 11), 1) })
        assertEquals(DomainError.CategoryTypeMismatch, errorOf { budgets.setAmount(BudgetTarget.category(salary.id), month(2026, 11), 1) })
    }

    @Test
    fun stateCheckComesBeforeTheAmountCheck() {
        accounts.archive(cash.id)

        assertEquals(DomainError.AccountArchived, errorOf { budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 0) })
    }

    @Test
    fun nameOfGivesTheCurrentNameOfAnAccountOrCategory() {
        assertEquals("現金", budgets.nameOf(BudgetTarget.account(cash.id)))
        assertEquals("餐飲", budgets.nameOf(BudgetTarget.category(food.id)))
        assertNull(budgets.nameOf(BudgetTarget.account("nope")))
    }

    // 儲存紀錄不受預算影響

    @Test
    fun savingARecordIsNeverBlockedByABudget() {
        budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 100)
        budgets.setAmount(BudgetTarget.category(food.id), month(2026, 11), 100)

        val saved = expense(CalendarDate(2026, 11, 3), 5_000, cash.id, food.id)

        assertEquals(5_000L, transactions.get(saved.id)!!.amount)
        assertEquals(true, accountRow(month(2026, 11), cash.id).overspent)
    }

    // 預算金額範圍

    @Test
    fun budgetAmountTypeAcceptsOnly1To999999999() {
        assertEquals(1L, BudgetSetting.Amount(1).amount)
        assertEquals(999_999_999L, BudgetSetting.Amount(999_999_999).amount)
        listOf(0L, -5L, 1_000_000_000L).forEach { value ->
            assertFailsWith<IllegalArgumentException>(value.toString()) { BudgetSetting.Amount(value) }
        }
    }

    @Test
    fun rowsGiveTheSameRowsAsTheTwoTables() {
        budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 100)
        budgets.setAmount(BudgetTarget.category(food.id), month(2026, 11), 200)
        expense(CalendarDate(2026, 11, 3), 150, cash.id, food.id)

        val rows = budgets.rows(month(2026, 11))

        assertEquals(budgets.accountRows(month(2026, 11)), rows.accounts)
        assertEquals(budgets.categoryRows(month(2026, 11)), rows.categories)
        assertEquals(BudgetRow(cash.id, "現金", 100, 150), rows.accounts.first { it.targetId == cash.id })
    }

    @Test
    fun accountRowsAndCategoryRowsCountOnlyTheExpensesOfTheMonth() {
        budgets.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 5_000)
        budgets.setAmount(BudgetTarget.category(food.id), month(2026, 11), 5_000)
        expense(CalendarDate(2026, 11, 3), 30, cash.id, food.id)
        expense(CalendarDate(2026, 10, 31), 400, cash.id, food.id)
        transactions.add(TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 11, 4), 500, cash.id, categoryId = salary.id))

        val account = accountRow(month(2026, 11), cash.id)
        val category = categoryRow(month(2026, 11), food.id)

        assertEquals(30L, account.used)
        assertEquals(30L, category.used)
    }

    // 讀取次數

    @Test
    fun rowsOfBothTablesReadTheSettingsOncePerKindWhateverTheNumberOfRows() {
        val counting = CountingBudgetRepository(InMemoryBudgetRepository())
        val service = BudgetService(counting, accounts, categories, transactionRepo)
        accounts.create("悠遊卡", AccountType.CASH, 0)
        categories.add(CategoryType.EXPENSE, "娛樂")
        service.setAmount(BudgetTarget.account(cash.id), month(2026, 11), 100)
        counting.reads = 0

        service.accountRows(month(2026, 11))
        service.categoryRows(month(2026, 11))

        assertEquals(2, counting.reads)
    }
}
