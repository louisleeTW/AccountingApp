package com.accountingapp.domain.category

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.budget.BudgetService
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.budget.InMemoryBudgetRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.TransactionFormModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fixed categories in the other features (收支分類.md, section 跨功能) and the order of the name checks
 * (收支分類-分類列表.md, 資料表格 and 名稱規則): a fixed category is an ordinary enabled category of its type for records,
 * the record options, the monthly totals, and the category budget.
 */
class FixedCategoryUseTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val budgetRepo = InMemoryBudgetRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo).also {
        it.seedDefaultsIfEmpty()
        it.ensureFixedCategories()
    }
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val monthly = MonthlyService(transactionRepo, categoryRepo, accountRepo, InMemoryStoreRepository())
    private val budgets = BudgetService(budgetRepo, accounts, categories, transactionRepo)
    private val form = TransactionFormModel(transactions, accounts, categories, BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository()))

    private val wallet = accounts.create("錢包", AccountType.CASH, 1_000)
    private val day = CalendarDate(2026, 11, 10)
    private val november = YearMonth(2026, 11)

    private fun fixed(type: CategoryType, name: String) = categories.list(type).first { it.name == name && it.fixed }

    private fun record(type: TransactionType, amount: Long, categoryId: String) =
        transactions.add(TransactionDraft(type, day, amount, accountId = wallet.id, categoryId = categoryId))

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    private fun addTheFourFixedRecords() {
        record(TransactionType.EXPENSE, 30, fixed(CategoryType.EXPENSE, "手續費").id)
        record(TransactionType.EXPENSE, 20, fixed(CategoryType.EXPENSE, "對帳調整").id)
        record(TransactionType.INCOME, 50, fixed(CategoryType.INCOME, "信用卡回饋").id)
        record(TransactionType.INCOME, 10, fixed(CategoryType.INCOME, "對帳調整").id)
    }

    // 跨功能: 收支紀錄

    @Test
    fun recordsOfEachFixedCategoryAreSavedWithThatCategory() {
        addTheFourFixedRecords()

        val saved = transactionRepo.getAll()
        assertEquals(
            listOf(
                Triple(TransactionType.EXPENSE, 30L, fixed(CategoryType.EXPENSE, "手續費").id),
                Triple(TransactionType.EXPENSE, 20L, fixed(CategoryType.EXPENSE, "對帳調整").id),
                Triple(TransactionType.INCOME, 50L, fixed(CategoryType.INCOME, "信用卡回饋").id),
                Triple(TransactionType.INCOME, 10L, fixed(CategoryType.INCOME, "對帳調整").id),
            ),
            saved.map { Triple(it.type, it.amount, it.categoryId!!) },
        )
    }

    @Test
    fun anExpenseWithTheFixedIncomeCategoryIsRefusedAndNoRecordIsStored() {
        val reward = fixed(CategoryType.INCOME, "信用卡回饋")

        assertEquals(DomainError.CategoryTypeMismatch, errorOf { record(TransactionType.EXPENSE, 30, reward.id) })
        assertTrue(transactionRepo.getAll().isEmpty())
    }

    @Test
    fun anIncomeWithAFixedExpenseCategoryIsRefusedAndNoRecordIsStored() {
        val fee = fixed(CategoryType.EXPENSE, "手續費")

        assertEquals(DomainError.CategoryTypeMismatch, errorOf { record(TransactionType.INCOME, 30, fee.id) })
        assertTrue(transactionRepo.getAll().isEmpty())
    }

    @Test
    fun theOptionsOfANewExpenseRecordHoldTheFixedExpenseCategoriesAndNotTheIncomeOnes() {
        val options = form.categoryOptions(TransactionType.EXPENSE).map { it.name }

        assertEquals(2 + CategoryService.DEFAULT_EXPENSE.size, options.size)
        assertEquals((listOf("手續費", "對帳調整") + CategoryService.DEFAULT_EXPENSE).toSet(), options.toSet())
        assertTrue("信用卡回饋" !in options)
        assertEquals(listOf(true, true), form.categoryOptions(TransactionType.EXPENSE).filter { it.name in setOf("手續費", "對帳調整") }.map { it.fixed })
    }

    @Test
    fun theOptionsOfANewIncomeRecordHoldTheFixedIncomeCategoriesAndNotTheExpenseOnes() {
        val options = form.categoryOptions(TransactionType.INCOME).map { it.name }

        assertEquals(2 + CategoryService.DEFAULT_INCOME.size, options.size)
        assertEquals((listOf("信用卡回饋", "對帳調整") + CategoryService.DEFAULT_INCOME).toSet(), options.toSet())
        assertTrue("手續費" !in options)
    }

    // 跨功能: 月度檢視

    @Test
    fun theMonthlyExpenseTotalsHoldTheFixedExpenseCategories() {
        addTheFourFixedRecords()

        val totals = monthly.categoryTotals(november, CategoryType.EXPENSE)

        assertEquals(listOf("手續費" to 30L, "對帳調整" to 20L), totals.rows.map { it.category.name to it.amount })
        assertEquals(50, totals.total)
    }

    @Test
    fun theMonthlyIncomeTotalsHoldTheFixedIncomeCategories() {
        addTheFourFixedRecords()

        val totals = monthly.categoryTotals(november, CategoryType.INCOME)

        assertEquals(listOf("信用卡回饋" to 50L, "對帳調整" to 10L), totals.rows.map { it.category.name to it.amount })
        assertEquals(60, totals.total)
    }

    @Test
    fun theTwoFixedCategoriesNamedLikeEachOtherStaySeparateInTheTotalsOfTheirOwnType() {
        addTheFourFixedRecords()

        val data = monthly.monthData(november)

        assertEquals(
            setOf(fixed(CategoryType.EXPENSE, "手續費").id, fixed(CategoryType.EXPENSE, "對帳調整").id),
            data.expense.rows.map { it.category.id }.toSet(),
        )
        assertEquals(
            setOf(fixed(CategoryType.INCOME, "信用卡回饋").id, fixed(CategoryType.INCOME, "對帳調整").id),
            data.income.rows.map { it.category.id }.toSet(),
        )
        assertEquals(listOf(30L, 20L), data.expense.rows.map { it.amount })
        assertEquals(listOf(50L, 10L), data.income.rows.map { it.amount })
    }

    // 跨功能: 預算管理

    @Test
    fun theCategoryBudgetRowsOfANewMonthHoldTheFixedExpenseCategoriesWithoutAnAmountAndNoIncomeCategory() {
        val rows = budgets.categoryRows(november)

        assertEquals(setOf("手續費", "對帳調整") + CategoryService.DEFAULT_EXPENSE.toSet(), rows.map { it.name }.toSet())
        assertEquals(listOf("手續費", "對帳調整"), rows.take(2).map { it.name })
        assertEquals(listOf(null, null), rows.take(2).map { it.budget })
        assertTrue(rows.none { it.name == "信用卡回饋" })
        assertEquals(CategoryService.DEFAULT_EXPENSE.size + 2, rows.size)
    }

    @Test
    fun theCategoryBudgetOfTheFixedExpenseCategoriesIsSavedAndRead() {
        val fee = fixed(CategoryType.EXPENSE, "手續費")
        val adjust = fixed(CategoryType.EXPENSE, "對帳調整")

        budgets.setAmount(BudgetTarget.category(fee.id), november, 500)
        budgets.setAmount(BudgetTarget.category(adjust.id), november, 800)

        val rows = budgets.categoryRows(november).associateBy { it.targetId }
        assertEquals(500L, rows.getValue(fee.id).budget)
        assertEquals(800L, rows.getValue(adjust.id).budget)
        assertEquals(500L, budgets.effectiveBudget(BudgetTarget.category(fee.id), november))
        assertEquals(800L, budgets.effectiveBudget(BudgetTarget.category(adjust.id), november))
    }

    @Test
    fun theUsedAmountOfAFixedExpenseCategoryCountsItsRecords() {
        val fee = fixed(CategoryType.EXPENSE, "手續費")
        budgets.setAmount(BudgetTarget.category(fee.id), november, 500)
        addTheFourFixedRecords()

        val row = budgets.categoryRows(november).first { it.targetId == fee.id }

        assertEquals(30L, row.used)
        assertEquals(470L, row.remaining)
    }

    @Test
    fun theCategoryBudgetOfAFixedIncomeCategoryIsRefusedAndNoBudgetRowIsStored() {
        val reward = fixed(CategoryType.INCOME, "信用卡回饋")
        val incomeAdjust = fixed(CategoryType.INCOME, "對帳調整")

        assertEquals(DomainError.CategoryTypeMismatch, errorOf { budgets.setAmount(BudgetTarget.category(reward.id), november, 100) })
        assertEquals(DomainError.CategoryTypeMismatch, errorOf { budgets.setUnlimited(BudgetTarget.category(reward.id), november) })
        assertEquals(DomainError.CategoryTypeMismatch, errorOf { budgets.setAmount(BudgetTarget.category(incomeAdjust.id), november, 100) })
        assertTrue(budgetRepo.settingsOf(BudgetTarget.category(reward.id)).isEmpty())
        assertTrue(budgetRepo.settingsOf(BudgetTarget.category(incomeAdjust.id)).isEmpty())
        assertNull(budgets.effectiveBudget(BudgetTarget.category(reward.id), november))
    }

    @Test
    fun aBudgetSavedForAFixedExpenseCategoryIsStoredAsAnAmountOfThatMonth() {
        val fee = fixed(CategoryType.EXPENSE, "手續費")

        budgets.setAmount(BudgetTarget.category(fee.id), november, 500)

        assertEquals(mapOf(november to BudgetSetting.Amount(500)), budgetRepo.settingsOf(BudgetTarget.category(fee.id)))
    }

    // 名稱檢查的順序: 空白、長度、重複

    @Test
    fun theServiceTrimsTheNameBeforeItCountsTheLengthSoAFixedNameWithEighteenSpacesIsADuplicate() {
        val padded = "手續費" + " ".repeat(18)

        assertEquals(21, padded.length)
        assertEquals(DomainError.DuplicateName, errorOf { categories.add(CategoryType.EXPENSE, padded) })
        assertEquals(CategoryService.DEFAULT_EXPENSE.size + 2, categories.list(CategoryType.EXPENSE).size)
    }

    @Test
    fun theServiceRefusesAnEmptyNameBeforeAnyOtherCheck() {
        assertEquals(DomainError.NameRequired, errorOf { categories.add(CategoryType.EXPENSE, "   ") })
        assertEquals(DomainError.NameRequired, errorOf { categories.rename(categories.list(CategoryType.EXPENSE).last().id, "   ") })
    }

    @Test
    fun theServiceChecksTheLengthBeforeTheDuplicateCheck() {
        val longName = "ABCDEFGHIJKLMNOPQRSTU"
        categoryRepo.save(Category("category-long", CategoryType.EXPENSE, longName, createdOrder = 99))

        assertEquals(DomainError.NameTooLong, errorOf { categories.add(CategoryType.EXPENSE, longName) })
        assertEquals(DomainError.NameTooLong, errorOf { categories.add(CategoryType.EXPENSE, longName.lowercase()) })
    }

    @Test
    fun theServiceRefusesTwentyOneLettersAndSavesNothing() {
        val before = categoryRepo.getAll()

        assertEquals(DomainError.NameTooLong, errorOf { categories.add(CategoryType.EXPENSE, "ABCDEFGHIJKLMNOPQRSTU") })
        assertEquals(before, categoryRepo.getAll())
    }
}
