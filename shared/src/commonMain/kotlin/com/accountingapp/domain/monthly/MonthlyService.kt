package com.accountingapp.domain.monthly

import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

data class CategoryTotal(val category: Category, val amount: Long)

/** The per-category totals of one month for one type, and the sum of all rows. */
data class CategoryTotals(val rows: List<CategoryTotal>, val total: Long)

/** A record belongs to a month when its date is from the first to the last day of that month. */
class MonthlyService(
    private val transactions: TransactionRepository,
    private val categories: CategoryRepository,
) {
    /** All income, expense, and transfer records of the month: date descending, then newest added first. */
    fun transactionsIn(month: YearMonth): List<Transaction> =
        transactions.getAll()
            .filter { it.date in month }
            .sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.createdOrder })

    /**
     * Sums the records of the month by category. Transfers are left out, categories without records
     * are left out, and disabled categories are kept. Rows sort by amount descending, then name ascending.
     */
    fun categoryTotals(month: YearMonth, type: CategoryType): CategoryTotals {
        val recordType = if (type == CategoryType.EXPENSE) TransactionType.EXPENSE else TransactionType.INCOME
        val rows = transactions.getAll()
            .filter { it.type == recordType && it.date in month }
            .groupBy { requireNotNull(it.categoryId) }
            .mapNotNull { (categoryId, records) ->
                categories.get(categoryId)?.let { CategoryTotal(it, records.sumOf(Transaction::amount)) }
            }
            .sortedWith(compareByDescending<CategoryTotal> { it.amount }.thenBy { it.category.name })
        return CategoryTotals(rows, rows.sumOf { it.amount })
    }
}
