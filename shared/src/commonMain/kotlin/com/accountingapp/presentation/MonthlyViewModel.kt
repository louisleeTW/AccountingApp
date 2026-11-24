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

/** One account of the home page. [belowMinimum] is true when its balance is below its minimum balance. */
data class HomeAccount(
    val name: String,
    val typeLabel: String,
    val balanceText: String,
    val belowMinimum: Boolean = false,
    val id: String = "",
) {
    /** Hint text of the warning mark; null when the mark is not shown. */
    val warningHint: String? get() = if (belowMinimum) AccountRow.BELOW_MINIMUM_HINT else null
}

data class HomeState(val totalText: String, val accounts: List<HomeAccount>) {
    val isEmpty: Boolean get() = accounts.isEmpty()
}

/** What the account area of the home page shows (frames of 首頁總覽-首頁). */
sealed class HomeBody {
    /** The Loading card: the first load, or the catch-up of the app start. */
    data object Loading : HomeBody()

    /** The first load failed and nothing was shown before: skeleton rows. */
    data object Unavailable : HomeBody()

    data class Empty(val message: String) : HomeBody()
    data class Accounts(val rows: List<HomeAccount>) : HomeBody()
}

/** The total assets text and the account area, for one moment of the page. */
data class HomeView(val totalText: String, val body: HomeBody)

/**
 * Picks what the home page shows. The earlier content stays while a reload runs and after a failed load.
 * [holdLoading] is true while the catch-up of the app start runs: the area stays Loading until it ends.
 */
fun homeView(state: HomeState?, loading: Boolean, loadFailed: Boolean, holdLoading: Boolean): HomeView = when {
    holdLoading -> HomeView(HomeModel.NO_TOTAL_TEXT, HomeBody.Loading)
    state != null -> HomeView(
        state.totalText,
        if (state.isEmpty) HomeBody.Empty(HomeModel.EMPTY_TEXT) else HomeBody.Accounts(state.accounts),
    )
    loading -> HomeView(HomeModel.NO_TOTAL_TEXT, HomeBody.Loading)
    loadFailed -> HomeView(HomeModel.NO_TOTAL_TEXT, HomeBody.Unavailable)
    else -> HomeView(HomeModel.NO_TOTAL_TEXT, HomeBody.Loading)
}

/** A pull to refresh starts a read only when no read runs and the catch-up of the app start does not hold the home. */
fun acceptsHomeRefresh(loading: Boolean, holdLoading: Boolean): Boolean = !loading && !holdLoading

/** Screen logic of the home overview: total assets and the balance of each active account, with the warning mark. */
class HomeModel(private val accountList: AccountListModel) {
    fun load(): HomeState {
        val state = accountList.load(showArchived = false)
        return HomeState(
            state.totalText,
            state.rows.map { HomeAccount(it.name, it.typeLabel, it.balanceText, it.belowMinimum, it.id) },
        )
    }

    companion object {
        const val EMPTY_TEXT = "尚無帳戶，請先新增帳戶"

        /** The total assets before a load has ended (frames Loading and 載入失敗). */
        const val NO_TOTAL_TEXT = "—"
    }
}
