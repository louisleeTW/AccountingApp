package com.accountingapp.domain.budget

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.FixedCategories
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.TwdSum
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

/**
 * Monthly budgets of accounts and expense categories. The budget in effect for a month is the setting of the
 * latest month that is not later than it: an amount gives that amount, "no limit" or no setting gives no limit.
 * A budget never blocks or warns when a record is saved. Budgets and used amounts are in TWD: a used amount adds the
 * TWD value that each expense record holds (see [monthlyUsed]), so the budget of a foreign account is a TWD amount.
 * A points account has no budget and is no row.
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
        val used = monthlyUsed(month)
        return BudgetRows(accountRows(month, used), categoryRows(month, used))
    }

    /** Active accounts except points accounts, in the order of the account list. Archived accounts keep their settings but are not listed. */
    fun accountRows(month: YearMonth): List<BudgetRow> = accountRows(month, monthlyUsed(month))

    /** Enabled expense categories, the fixed ones (手續費, 對帳調整) first, in the order of the category list. Used amounts cover all accounts. */
    fun categoryRows(month: YearMonth): List<BudgetRow> = categoryRows(month, monthlyUsed(month))

    /** [used] must be the used amounts of [month]; [rows] and the public functions give them. */
    private fun accountRows(month: YearMonth, used: MonthlyUsed): List<BudgetRow> {
        val settings = repository.settingsOfAll(BudgetKind.ACCOUNT)
        return accounts.list().filter { !it.isPoints }.map { account ->
            BudgetRow(
                targetId = account.id,
                name = account.name,
                budget = effective(settings[account.id].orEmpty(), month),
                used = TwdSum.of(used.byAccount[account.id].orEmpty()),
            )
        }
    }

    /** [used] must be the used amounts of [month]. The fixed category 手續費 also holds the fees of all transfers. */
    private fun categoryRows(month: YearMonth, used: MonthlyUsed): List<BudgetRow> {
        val settings = repository.settingsOfAll(BudgetKind.CATEGORY)
        return categories.list(CategoryType.EXPENSE).filter { it.enabled }.map { category ->
            val fees = if (category.fixed && category.name == FixedCategories.FEE) used.transferFees else emptyList()
            BudgetRow(
                targetId = category.id,
                name = category.name,
                budget = effective(settings[category.id].orEmpty(), month),
                used = TwdSum.of(used.byCategory[category.id].orEmpty() + fees),
            )
        }
    }

    /**
     * The TWD values that count in the budgets of one month, by account and by category. [transferFees] holds the fee of every transfer
     * (all source accounts, archived ones too); the fee of an account is also in its own list in [byAccount].
     */
    private class MonthlyUsed(
        val byAccount: Map<String, List<Long>>,
        val byCategory: Map<String, List<Long>>,
        val transferFees: List<Long>,
    )

    /**
     * Reads the records once. An expense counts its TWD value ([Transaction.twdValue]: the credited amount of a card expense, else the
     * amount at the rate of the record) for its own account and its category; a transfer with a fee counts the TWD value of the fee for
     * its source account. Income, the transfer amount, and a card payment (not a record) count nowhere. The accounts include the
     * archived ones, whose records still count. The records of a points account count in no budget.
     */
    private fun monthlyUsed(month: YearMonth): MonthlyUsed {
        val records = transactions.getAll().filter { it.date in month }
        val accountList = accounts.list(includeArchived = true)
        val currencies = accountList.associate { it.id to it.currency }
        val pointsIds = accountList.filter { it.isPoints }.map { it.id }.toSet()
        fun currencyOf(id: String) = currencies[id] ?: fail(DomainError.AccountNotFound)
        val byAccount = mutableMapOf<String, MutableList<Long>>()
        val byCategory = mutableMapOf<String, MutableList<Long>>()
        val fees = mutableListOf<Long>()
        for (record in records) {
            if (record.accountId in pointsIds) continue
            when (record.type) {
                TransactionType.EXPENSE -> {
                    val value = record.twdValue(currencyOf(record.accountId))
                    byAccount.getOrPut(record.accountId) { mutableListOf() }.add(value)
                    byCategory.getOrPut(requireNotNull(record.categoryId)) { mutableListOf() }.add(value)
                }
                TransactionType.TRANSFER -> if (record.fee > 0) {
                    val value = record.feeTwdValue(currencyOf(record.accountId))
                    byAccount.getOrPut(record.accountId) { mutableListOf() }.add(value)
                    fees.add(value)
                }
                TransactionType.INCOME -> Unit
            }
        }
        return MonthlyUsed(byAccount, byCategory, fees)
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
