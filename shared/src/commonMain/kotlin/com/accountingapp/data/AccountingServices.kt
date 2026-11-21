package com.accountingapp.data

import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.budget.BudgetService
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.transaction.TransactionService

/** The domain services of the app, all stored in one SQLDelight database. */
class AccountingServices(database: AccountingDatabase) {
    private val accountRepository = SqlDelightAccountRepository(database)
    private val categoryRepository = SqlDelightCategoryRepository(database)
    private val transactionRepository = SqlDelightTransactionRepository(database)
    private val budgetRepository = SqlDelightBudgetRepository(database)

    val accounts = AccountService(accountRepository)
    val categories = CategoryService(categoryRepository)
    val transactions = TransactionService(transactionRepository, accountRepository, categoryRepository)
    val balances = BalanceService(accountRepository, transactionRepository)
    val monthly = MonthlyService(transactionRepository, categoryRepository)
    val budgets = BudgetService(budgetRepository, accounts, categories, transactionRepository)
}
