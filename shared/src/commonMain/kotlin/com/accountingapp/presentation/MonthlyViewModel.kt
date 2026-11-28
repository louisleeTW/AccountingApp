package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.monthly.CategoryTotals
import com.accountingapp.domain.monthly.MonthRecord
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.transaction.TransactionType
import kotlin.concurrent.Volatile

data class TotalRow(val label: String, val amountText: String)

/** The fixed texts of the month list (frames `stage-3 月份清單 ...`) and the two texts that join data to a fixed word. */
object MonthlyScreenTexts {
    const val TITLE = "月份清單"
    const val PREVIOUS = "上個月"
    const val NEXT = "下個月"
    const val EXPENSE = "支出"
    const val INCOME = "收入"
    const val CATEGORY_HEADER = "分類"
    const val AMOUNT_HEADER = "金額"
    const val RECORDS = "紀錄清單"

    /** The tag of a record that has items: 明細 and the count. */
    fun itemCountTag(itemCountText: String): String = "明細 $itemCountText"

    /** The last summary line of a record card (frames 102:2, 102:186): the separator is U+00B7, not the full-width U+30FB of screens.json. */
    fun storeNoteSummary(storeText: String, noteText: String): String = "商店 $storeText \u00B7 備註 $noteText"
}

/**
 * One row of the record list (月度檢視-月份清單, 紀錄清單). [amountText] is the first line of the amount column and
 * [secondAmountText] the second line, or null when the row has one line: a TWD record has `NT$ 120`; a foreign
 * record has its amount (`JPY 1,000`) and the TWD value of the record (`NT$ 216`); a transfer between a TWD and a
 * foreign account has the amount out and the amount in; a transfer between two accounts of one currency has one amount.
 */
data class RecordItem(
    val id: String,
    val dateText: String,
    val typeLabel: String,
    val categoryText: String,
    val accountText: String,
    /** The name of the store, or `-` (no store, or a transfer). */
    val storeText: String,
    /** The number of line items, or `-` (no line items, or a transfer). */
    val itemCountText: String,
    /** The number of line items; 0 for a record without line items and for a transfer. */
    val itemCount: Int,
    val amountText: String,
    val secondAmountText: String?,
    val noteText: String,
    val type: TransactionType,
) {
    /** True when the record has line items: the card shows the item count tag. */
    val hasItems: Boolean get() = itemCount > 0
}

data class MonthlyState(
    val monthText: String,
    /** Category rows followed by the sum row `合計`; empty when the month has no expense. */
    val expense: List<TotalRow>,
    val income: List<TotalRow>,
    val records: List<RecordItem>,
) {
    val isEmpty: Boolean get() = records.isEmpty()

    /** The text that replaces the expense table when the month has no expense (the other table can still have rows). */
    val expenseEmptyText: String? get() = MonthlyViewModel.NO_DATA_TEXT.takeIf { expense.isEmpty() }

    val incomeEmptyText: String? get() = MonthlyViewModel.NO_DATA_TEXT.takeIf { income.isEmpty() }
}

/** Screen logic of the month list: category totals and the record list of one month. */
class MonthlyViewModel(private val monthly: MonthlyService) {
    fun previous(month: YearMonth) = month.previous()

    fun next(month: YearMonth) = month.next()

    /** Reads the month once. A failed read (also a TWD value that does not fit in a 64-bit integer) throws. */
    fun load(month: YearMonth): MonthlyState {
        val data = monthly.monthData(month)
        return MonthlyState(
            monthText = monthText(month),
            expense = table(data.expense),
            income = table(data.income),
            records = data.records.map(::recordItem),
        )
    }

    private fun recordItem(record: MonthRecord): RecordItem {
        val transaction = record.transaction
        val transfer = transaction.type == TransactionType.TRANSFER
        val amounts = amountLines(record)
        return RecordItem(
            id = transaction.id,
            dateText = formatDate(transaction.date),
            typeLabel = when (transaction.type) {
                TransactionType.EXPENSE -> "支出"
                TransactionType.INCOME -> "收入"
                TransactionType.TRANSFER -> "轉帳"
            },
            categoryText = record.category?.name ?: "-",
            accountText = if (transfer) "${record.account.name} → ${record.toAccount?.name ?: "-"}" else record.account.name,
            storeText = record.storeName ?: "-",
            itemCountText = if (record.itemCount > 0) record.itemCount.toString() else "-",
            itemCount = record.itemCount,
            amountText = amounts.first(),
            secondAmountText = amounts.getOrNull(1),
            noteText = transaction.note.ifEmpty { "-" },
            type = transaction.type,
        )
    }

    /** The lines of the amount column: one, or two for a foreign record and for a transfer between a TWD and a foreign account. */
    private fun amountLines(record: MonthRecord): List<String> {
        val transaction = record.transaction
        val amount = MoneyFormat.format(transaction.amount, record.account.currency)
        return when {
            transaction.type == TransactionType.TRANSFER ->
                listOfNotNull(amount, transaction.amountIn?.let { MoneyFormat.format(it, requireNotNull(record.toAccount).currency) })
            record.account.currency == Currency.TWD -> listOf(amount)
            else -> listOf(amount, TwdFormat.twd(requireNotNull(record.twdValue)))
        }
    }

    private fun table(totals: CategoryTotals): List<TotalRow> =
        if (totals.rows.isEmpty()) emptyList()
        else totals.rows.map { TotalRow(it.category.name, grouped(it.amount)) } + TotalRow("合計", grouped(totals.total))

    private fun grouped(amount: Long) = TwdFormat.twd(amount).removePrefix("NT$ ")

    companion object {
        /** The text of a category table or of the whole page when the month has no record of that kind. */
        const val NO_DATA_TEXT = "本月無資料"

        /** `yyyy/MM`. */
        fun monthText(month: YearMonth): String = "${month.year}/${month.month.toString().padStart(2, '0')}"
    }
}

/**
 * What the month list holds between queries. [month] is the month that the switcher shows: the month being loaded
 * while [loading], else the month of [content]. [content] is null while loading, and after a first query that failed.
 */
data class MonthlyPageState(
    val month: YearMonth,
    val loading: Boolean,
    val content: MonthlyState?,
    val message: ActionOutcome.Failure?,
) {
    val monthText: String get() = MonthlyViewModel.monthText(month)
}

/**
 * Screen logic of the query of the month list (月度檢視-月份清單, 情境: 載入與切換月份). The screen calls [open],
 * [previousMonth], [nextMonth], or [reload], which return the loading state, and then [load] on the IO thread. A query
 * that fails keeps the rows and the month of the last good query; when there is none (the first query after entering
 * the page), it shows no rows and stays on the month of entering. Both give the query failure message.
 */
class MonthlyPageModel(
    private val monthly: MonthlyViewModel,
    private val today: () -> CalendarDate,
) {
    private var settledMonth: YearMonth = today().yearMonth
    private var pendingMonth: YearMonth? = settledMonth
    private var lastContent: MonthlyPageState? = null

    /** Counts the started queries; a read applies its result only when no newer query started meanwhile. */
    @Volatile private var generation = 0

    /** Starts as loading the current month, so a new model is ready for its first [load]. */
    var state: MonthlyPageState = loadingState(settledMonth)
        private set

    /** Enter the page: the current month by the device date, loading, with no rows of an earlier visit. */
    fun open(): MonthlyPageState {
        settledMonth = today().yearMonth
        lastContent = null
        return startLoad(settledMonth)
    }

    fun previousMonth(): MonthlyPageState = startLoad(state.month.previous())

    fun nextMonth(): MonthlyPageState = startLoad(state.month.next())

    /** Reads the month in view again (back from the record edit, or after a catch-up that generated records). */
    fun reload(): MonthlyPageState = startLoad(state.month)

    /**
     * Reads the month that is loading. Does nothing when no query is waiting. A cancelled read is thrown again. A read
     * that ends after a newer query started (a switch or a reload while it ran) changes nothing: the newer query decides.
     */
    fun load(): MonthlyPageState {
        val month = pendingMonth ?: return state
        val ticket = generation
        pendingMonth = null
        val loaded = try {
            MonthlyPageState(month, loading = false, content = monthly.load(month), message = null)
        } catch (e: Exception) {
            rethrowCancellation(e)
            null
        }
        if (ticket != generation) return state
        state = if (loaded != null) {
            settledMonth = month
            lastContent = loaded
            loaded
        } else {
            val failure = ActionOutcome.Failure(QUERY_FAILED_MESSAGE)
            lastContent?.copy(message = failure) ?: loadingState(settledMonth).copy(loading = false, message = failure)
        }
        return state
    }

    private fun startLoad(month: YearMonth): MonthlyPageState {
        generation++
        pendingMonth = month
        state = loadingState(month)
        return state
    }

    private fun loadingState(month: YearMonth) = MonthlyPageState(month, loading = true, content = null, message = null)
}

/** One account of the home page. [belowMinimum] is true when its balance is below its minimum balance. */
data class HomeAccount(
    val name: String,
    val typeLabel: String,
    /** The balance in the currency of the account: `NT$ 10,000`, `USD 100.00`. */
    val balanceText: String,
    val belowMinimum: Boolean = false,
    val id: String = "",
    /** The second line of a foreign account: `約 NT$ 3,100`. Null for a TWD account, which shows no second line. */
    val twdValueText: String? = null,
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

    /** The first load failed and nothing was shown before: no total, no label, no list. */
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
            state.rows.map { HomeAccount(it.name, it.typeLabel, it.balanceText, it.belowMinimum, it.id, it.twdValueText) },
        )
    }

    companion object {
        const val EMPTY_TEXT = "尚無帳戶，請先新增帳戶"

        /** The total assets before a load has ended (frames Loading and 載入失敗). */
        const val NO_TOTAL_TEXT = "—"
    }
}
