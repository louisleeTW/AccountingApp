package com.accountingapp.presentation

import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.monthly.CategoryTotals
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.transaction.TransactionType

data class TotalRow(val label: String, val amountText: String)

data class RecordItem(
    val id: String,
    val dateText: String,
    val typeLabel: String,
    val categoryText: String,
    val accountText: String,
    val amountText: String,
    val noteText: String,
    val type: TransactionType,
)

data class MonthlyState(
    val monthText: String,
    /** Category rows followed by the sum row `合計`; empty when the month has no expense. */
    val expense: List<TotalRow>,
    val income: List<TotalRow>,
    val records: List<RecordItem>,
) {
    val isEmpty: Boolean get() = records.isEmpty()
}

/** Screen logic of the month list: category totals and the record list of one month. */
class MonthlyViewModel(
    private val monthly: MonthlyService,
    private val accounts: AccountService,
    private val categories: CategoryService,
) {
    fun previous(month: YearMonth) = month.previous()

    fun next(month: YearMonth) = month.next()

    fun load(month: YearMonth): MonthlyState = MonthlyState(
        monthText = "${month.year}/${month.month.toString().padStart(2, '0')}",
        expense = table(monthly.categoryTotals(month, CategoryType.EXPENSE)),
        income = table(monthly.categoryTotals(month, CategoryType.INCOME)),
        records = monthly.transactionsIn(month).map {
            val from = accountName(it.accountId)
            RecordItem(
                id = it.id,
                dateText = formatDate(it.date),
                typeLabel = when (it.type) {
                    TransactionType.EXPENSE -> "支出"
                    TransactionType.INCOME -> "收入"
                    TransactionType.TRANSFER -> "轉帳"
                },
                categoryText = it.categoryId?.let { id -> categories.get(id)?.name } ?: "-",
                accountText = if (it.type == TransactionType.TRANSFER) "$from → ${accountName(it.toAccountId)}" else from,
                amountText = grouped(it.amount),
                noteText = it.note.ifEmpty { "-" },
                type = it.type,
            )
        },
    )

    private fun accountName(id: String?): String = id?.let { accounts.get(it)?.name } ?: "-"

    private fun table(totals: CategoryTotals): List<TotalRow> =
        if (totals.rows.isEmpty()) emptyList()
        else totals.rows.map { TotalRow(it.category.name, grouped(it.amount)) } + TotalRow("合計", grouped(totals.total))

    private fun grouped(amount: Long) = MoneyFormat.twd(amount).removePrefix("NT$ ")
}

data class HomeAccount(val name: String, val typeLabel: String, val balanceText: String)

data class HomeState(val totalText: String, val accounts: List<HomeAccount>) {
    val isEmpty: Boolean get() = accounts.isEmpty()
}

/** Screen logic of the home overview: total assets and the balance of each active account. */
class HomeModel(private val accountList: AccountListModel) {
    fun load(): HomeState {
        val state = accountList.load(showArchived = false)
        return HomeState(state.totalText, state.rows.map { HomeAccount(it.name, it.typeLabel, it.balanceText) })
    }
}
