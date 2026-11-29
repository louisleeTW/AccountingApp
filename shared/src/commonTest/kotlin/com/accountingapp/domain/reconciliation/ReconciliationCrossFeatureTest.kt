package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.budget.BudgetService
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.budget.InMemoryBudgetRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 每月對帳.md 跨功能 and 收支紀錄.md 固定分類的紀錄: an adjustment record is an ordinary record. It shows in the month list and in the totals
 * of its category, an expense adjustment counts in the budget of its account and of the category 對帳調整 (a card expense counts on the
 * bound account), an income adjustment counts in no budget, and the user can edit and delete it. The month is 2026/10, today is 2026/11/05.
 * 活存 (initial 10,000, account budget 5,000) has the actual amount 9,900, 現金 (initial 0) 70, and 玉山卡 (bound to 活存, 結帳日 15,
 * initial unpaid 0) 100; the category budget of 對帳調整 is 1,000.
 */
class ReconciliationCrossFeatureTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)
    private val bank = world.current("活存", 10_000)
    private val cash = world.cash("現金", 0)
    private val yushan = world.card(bank, "玉山卡", closingDay = 15, initialUnpaid = 0)
    private val monthly = MonthlyService(
        world.transactionRepo, world.categoryRepo, world.accountRepo, world.storeRepo, cards = world.cardRepo, payments = world.paymentRepo,
    )
    private val budgets = BudgetService(InMemoryBudgetRepository(), world.accounts, world.categories, world.transactionRepo)
    private val adjustmentExpense = world.adjustmentCategory(CategoryType.EXPENSE)
    private val adjustmentIncome = world.adjustmentCategory(CategoryType.INCOME)

    private lateinit var bankAdjustment: Transaction
    private lateinit var cashAdjustment: Transaction
    private lateinit var yushanAdjustment: Transaction

    init {
        budgets.setAmount(BudgetTarget.account(bank.id), october, 5_000)
        budgets.setAmount(BudgetTarget.category(adjustmentExpense.id), october, 1_000)
        world.saveActual(bank, october, 9_900)
        world.saveActual(cash, october, 70)
        world.saveActual(yushan, october, 100)
        bankAdjustment = world.adjust(world.target(bank), october, -100)
        cashAdjustment = world.adjust(world.target(cash), october, 70)
        yushanAdjustment = world.adjust(world.target(yushan), october, 100)
    }

    private fun accountRow(id: String) = budgets.accountRows(october).single { it.targetId == id }

    private fun categoryRow(id: String) = budgets.categoryRows(october).single { it.targetId == id }

    // ---- the month list and the totals ----

    @Test
    fun theMonthListOfOctoberHoldsTheThreeAdjustmentRecordsOfTheCategoryAdjustment() {
        val records = monthly.monthData(october).records

        assertEquals(3, records.size)
        assertEquals(listOf("對帳調整"), records.map { it.category?.name }.distinct())
        assertEquals(
            setOf(
                listOf(TransactionType.EXPENSE, 100L, day(2026, 10, 31), "活存", null),
                listOf(TransactionType.INCOME, 70L, day(2026, 10, 31), "現金", null),
                listOf(TransactionType.EXPENSE, 100L, day(2026, 10, 15), "活存", yushan.id),
            ),
            records.map { listOf(it.transaction.type, it.transaction.amount, it.transaction.date, it.account.name, it.transaction.cardId) }.toSet(),
        )
    }

    @Test
    fun theMonthTotalsShowTheExpenseAdjustment200AndTheIncomeAdjustment70() {
        val expense = monthly.categoryTotals(october, CategoryType.EXPENSE)
        val income = monthly.categoryTotals(october, CategoryType.INCOME)

        assertEquals(listOf("對帳調整" to 200L), expense.rows.map { it.category.name to it.amount })
        assertEquals(adjustmentExpense.id, expense.rows.single().category.id)
        assertEquals(200L, expense.total)
        assertEquals(listOf("對帳調整" to 70L), income.rows.map { it.category.name to it.amount })
        assertEquals(adjustmentIncome.id, income.rows.single().category.id)
        assertEquals(70L, income.total)
    }

    // ---- the budgets ----

    @Test
    fun theAccountBudgetOfTheBankCountsTheExpenseAndTheCardExpenseOnTheBoundAccount() {
        val row = accountRow(bank.id)

        assertEquals(5_000L, row.budget)
        assertEquals(200L, row.used)
        assertEquals(4_800L, row.remaining)
    }

    @Test
    fun theCategoryBudgetOfTheAdjustmentCountsTheExpenseAndTheCardExpense() {
        val row = categoryRow(adjustmentExpense.id)

        assertEquals(1_000L, row.budget)
        assertEquals(200L, row.used)
        assertEquals(800L, row.remaining)
    }

    @Test
    fun theIncomeAdjustmentOfTheCashAccountCountsInNoBudget() {
        assertEquals(0L, accountRow(cash.id).used)
        assertEquals(200L, budgets.accountRows(october).sumOf { it.used })
        assertEquals(200L, budgets.categoryRows(october).sumOf { it.used })
        assertTrue(budgets.categoryRows(october).none { it.targetId == adjustmentIncome.id })
    }

    // ---- edit and delete ----

    @Test
    fun theEditOfTheExpenseAdjustmentTo120IsAcceptedAndTheCategoryBudgetUsedAmountIs220() {
        world.transactions.edit(bankAdjustment.id, world.draftOf(bankAdjustment).copy(amount = 120))

        assertEquals(120L, world.transactions.get(bankAdjustment.id)!!.amount)
        assertEquals(220L, categoryRow(adjustmentExpense.id).used)
        assertEquals(780L, categoryRow(adjustmentExpense.id).remaining)
        assertEquals(220L, accountRow(bank.id).used)
        assertEquals(220L, monthly.categoryTotals(october, CategoryType.EXPENSE).total)
    }

    @Test
    fun theEditOfTheExpenseAdjustmentChangesTheBankFromReconciledToNotReconciled() {
        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))

        world.transactions.edit(bankAdjustment.id, world.draftOf(bankAdjustment).copy(amount = 120))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
        assertEquals(ReconciliationStatus.RECONCILED, world.status(cash, october))
    }

    @Test
    fun theDeleteOfTheIncomeAdjustmentIsAcceptedAndTheIncomeTotalOfTheAdjustmentIs0() {
        world.transactions.delete(cashAdjustment.id)

        assertNull(world.transactions.get(cashAdjustment.id))
        val income = monthly.categoryTotals(october, CategoryType.INCOME)
        assertEquals(emptyList(), income.rows)
        assertEquals(0L, income.total)
    }

    @Test
    fun theDeleteOfTheIncomeAdjustmentChangesTheCashFromReconciledToNotReconciled() {
        assertEquals(ReconciliationStatus.RECONCILED, world.status(cash, october))

        world.transactions.delete(cashAdjustment.id)

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(cash, october))
        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
    }
}
