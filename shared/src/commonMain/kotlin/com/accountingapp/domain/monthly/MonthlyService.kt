package com.accountingapp.domain.monthly

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.money.TwdSum
import com.accountingapp.domain.store.StoreRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

/** [amount] is the sum of the TWD values of the records of the category. */
data class CategoryTotal(val category: Category, val amount: Long)

/** The per-category totals of one month for one type, and the sum of all rows. */
data class CategoryTotals(val rows: List<CategoryTotal>, val total: Long)

/**
 * One record of the month list with what its row needs. [twdValue] is the TWD value that the record itself holds
 * (its amount, or its amount times its own rate); null for a transfer, which has none. [itemCount] is 0 for a record
 * without line items and for a transfer. [toAccount] is set for a transfer only. [storeName] is the current name of
 * the store, also when the store is disabled; null when the record has no store.
 */
data class MonthRecord(
    val transaction: Transaction,
    val category: Category?,
    val account: Account,
    val toAccount: Account?,
    val storeName: String?,
    val itemCount: Int,
    val twdValue: Long?,
)

/** Everything of one month: both category tables and the record rows, read together. */
data class MonthData(val expense: CategoryTotals, val income: CategoryTotals, val records: List<MonthRecord>)

/** A record belongs to a month when its date is from the first to the last day of that month. */
class MonthlyService(
    private val transactions: TransactionRepository,
    private val categories: CategoryRepository,
    private val accounts: AccountRepository,
    private val stores: StoreRepository,
) {
    /** All income, expense, and transfer records of the month: date descending, then newest added first. */
    fun transactionsIn(month: YearMonth): List<Transaction> = sorted(transactions.getAll().filter { it.date in month })

    /**
     * Sums the TWD values of the records of the month by category. Transfers are left out, categories without records
     * are left out, and disabled categories are kept. Rows sort by amount descending, then name ascending.
     */
    fun categoryTotals(month: YearMonth, type: CategoryType): CategoryTotals {
        val inMonth = transactions.getAll().filter { it.date in month }
        val values = twdValues(inMonth, accountsById())
        return totalsOf(inMonth, values, type, categoriesById())
    }

    /**
     * Both category tables and the record rows of the month. The records are read once, with their line items, and the
     * accounts, categories, and stores are read once each, whatever the number of rows.
     */
    fun monthData(month: YearMonth): MonthData {
        val inMonth = transactions.getAllWithItems().filter { it.date in month }
        val accountsById = accountsById()
        val categoriesById = categoriesById()
        val values = twdValues(inMonth, accountsById)
        val storeNames = if (inMonth.any { it.storeId != null }) stores.getAll().associate { it.id to it.name } else emptyMap()
        val rows = sorted(inMonth).map { record ->
            MonthRecord(
                transaction = record,
                category = record.categoryId?.let(categoriesById::get),
                account = account(record.accountId, accountsById),
                toAccount = record.toAccountId?.let { account(it, accountsById) },
                storeName = record.storeId?.let(storeNames::get),
                itemCount = record.lineItems.size,
                twdValue = values[record.id],
            )
        }
        return MonthData(
            expense = totalsOf(inMonth, values, CategoryType.EXPENSE, categoriesById),
            income = totalsOf(inMonth, values, CategoryType.INCOME, categoriesById),
            records = rows,
        )
    }

    private fun sorted(records: List<Transaction>): List<Transaction> =
        records.sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.createdOrder })

    private fun accountsById(): Map<String, Account> = accounts.getAll().associateBy { it.id }

    private fun categoriesById(): Map<String, Category> = categories.getAll().associateBy { it.id }

    private fun account(id: String, accountsById: Map<String, Account>): Account = accountsById[id] ?: fail(DomainError.AccountNotFound)

    /** The TWD value of each expense and income, by record id: the amount for a TWD account, else the exact conversion by the rate of the record. */
    private fun twdValues(records: List<Transaction>, accountsById: Map<String, Account>): Map<String, Long> =
        records.filter { it.type != TransactionType.TRANSFER }.associate {
            it.id to TwdConversion.toTwd(it.amount, account(it.accountId, accountsById).currency, it.rate)
        }

    private fun totalsOf(
        inMonth: List<Transaction>,
        values: Map<String, Long>,
        type: CategoryType,
        categoriesById: Map<String, Category>,
    ): CategoryTotals {
        val recordType = if (type == CategoryType.EXPENSE) TransactionType.EXPENSE else TransactionType.INCOME
        val rows = inMonth
            .filter { it.type == recordType }
            .groupBy { requireNotNull(it.categoryId) }
            .mapNotNull { (categoryId, records) ->
                categoriesById[categoryId]?.let { CategoryTotal(it, TwdSum.of(records.map { record -> values.getValue(record.id) })) }
            }
            .sortedWith(compareByDescending<CategoryTotal> { it.amount }.thenBy { it.category.name })
        return CategoryTotals(rows, TwdSum.of(rows.map { it.amount }))
    }
}
