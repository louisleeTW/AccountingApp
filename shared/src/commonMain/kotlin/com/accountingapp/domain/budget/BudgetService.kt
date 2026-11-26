package com.accountingapp.domain.budget

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.money.TwdSum
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

/**
 * Monthly budgets of accounts and expense categories. The budget in effect for a month is the setting of the
 * latest month that is not later than it: an amount gives that amount, "no limit" or no setting gives no limit.
 * A budget never blocks or warns when a record is saved. Budgets and used amounts are in TWD: a used amount adds the
 * TWD value that each expense record holds (see [Spent]), so the budget of a foreign account is a TWD amount.
 */
class BudgetService(
    private val repository: BudgetRepository,
    private val accounts: AccountService,
    private val categories: CategoryService,
    private val transactions: TransactionRepository,
) {
    /** The budget amount in effect for [month], or null for no limit. */
    fun effectiveBudget(target: BudgetTarget, month: YearMonth): Long? = effective(repository.settingsOf(target), month)

    /** Sets the amount of one month. It then also applies to later months that have no own setting. */
    fun setAmount(target: BudgetTarget, month: YearMonth, amount: Long) {
        checkSettable(target)
        if (amount !in 1..Amounts.MAX_INPUT) fail(DomainError.BudgetAmountOutOfRange)
        repository.save(target, month, BudgetSetting.Amount(amount))
    }

    fun setUnlimited(target: BudgetTarget, month: YearMonth) {
        checkSettable(target)
        repository.save(target, month, BudgetSetting.Unlimited)
    }

    /** Current name of the account or category, or null when it does not exist. */
    fun nameOf(target: BudgetTarget): String? = when (target.kind) {
        BudgetKind.ACCOUNT -> accounts.get(target.id)?.name
        BudgetKind.CATEGORY -> categories.get(target.id)?.name
    }

    /** Both tables of the budget page for one month. The records are read once for both. */
    fun rows(month: YearMonth): BudgetRows {
        val expenses = monthlyExpenses(month)
        return BudgetRows(accountRows(month, expenses), categoryRows(month, expenses))
    }

    /** Active accounts in the order of the account list. Archived accounts keep their settings but are not listed. */
    fun accountRows(month: YearMonth): List<BudgetRow> = accountRows(month, monthlyExpenses(month))

    /** Enabled expense categories in the order of the category list. Used amounts cover all accounts. */
    fun categoryRows(month: YearMonth): List<BudgetRow> = categoryRows(month, monthlyExpenses(month))

    /** [expenses] must be the expense records of [month]; [rows] and the public functions give them. */
    private fun accountRows(month: YearMonth, expenses: List<Spent>): List<BudgetRow> {
        val used = expenses.groupBy { it.transaction.accountId }
        val settings = repository.settingsOfAll(BudgetKind.ACCOUNT)
        return accounts.list().map { account ->
            BudgetRow(
                targetId = account.id,
                name = account.name,
                budget = effective(settings[account.id].orEmpty(), month),
                used = TwdSum.of(used[account.id].orEmpty().map(Spent::twdValue)),
            )
        }
    }

    /** [expenses] must be the expense records of [month]. */
    private fun categoryRows(month: YearMonth, expenses: List<Spent>): List<BudgetRow> {
        val used = expenses.groupBy { it.transaction.categoryId }
        val settings = repository.settingsOfAll(BudgetKind.CATEGORY)
        return categories.list(CategoryType.EXPENSE).filter { it.enabled }.map { category ->
            BudgetRow(
                targetId = category.id,
                name = category.name,
                budget = effective(settings[category.id].orEmpty(), month),
                used = TwdSum.of(used[category.id].orEmpty().map(Spent::twdValue)),
            )
        }
    }

    /** An expense record with its TWD value: the amount for a TWD account, else the amount times the rate of the record. */
    private class Spent(val transaction: Transaction, val twdValue: Long)

    /** The expense records of [month] with their TWD values; the accounts include the archived ones, whose records still count. */
    private fun monthlyExpenses(month: YearMonth): List<Spent> {
        val expenses = transactions.getAll().filter { it.type == TransactionType.EXPENSE && it.date in month }
        val currencies = accounts.list(includeArchived = true).associate { it.id to it.currency }
        return expenses.map {
            val currency = currencies[it.accountId] ?: fail(DomainError.AccountNotFound)
            Spent(it, TwdConversion.toTwd(it.amount, currency, it.rate))
        }
    }

    private fun effective(settings: Map<YearMonth, BudgetSetting>, month: YearMonth): Long? {
        val latest = settings.keys.filter { it <= month }.maxOrNull() ?: return null
        return (settings.getValue(latest) as? BudgetSetting.Amount)?.amount
    }

    /** Fails when the target cannot get a budget: it is missing, an archived account, or a disabled or income category. */
    fun checkSettable(target: BudgetTarget) {
        when (target.kind) {
            BudgetKind.ACCOUNT -> {
                val account = accounts.get(target.id) ?: fail(DomainError.AccountNotFound)
                if (account.archived) fail(DomainError.AccountArchived)
            }
            BudgetKind.CATEGORY -> {
                val category = categories.get(target.id) ?: fail(DomainError.CategoryNotFound)
                if (category.type != CategoryType.EXPENSE) fail(DomainError.CategoryTypeMismatch)
                if (!category.enabled) fail(DomainError.CategoryDisabled)
            }
        }
    }
}
