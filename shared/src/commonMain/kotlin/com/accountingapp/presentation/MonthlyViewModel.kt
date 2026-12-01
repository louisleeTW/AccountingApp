package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.fail
import com.accountingapp.domain.reconciliation.ReconciliationService
import com.accountingapp.domain.reconciliation.ReconciliationStatus
import com.accountingapp.domain.systemToday
import com.accountingapp.domain.monthly.CategoryShare
import com.accountingapp.domain.monthly.CategoryTotals
import com.accountingapp.domain.monthly.MonthData
import com.accountingapp.domain.monthly.MonthPayment
import com.accountingapp.domain.monthly.MonthRecord
import com.accountingapp.domain.monthly.MonthlyChartsService
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.money.TwdSum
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

    /** The word before the fee of a transfer: `手續費 NT$ 15`. */
    const val FEE_LABEL = "手續費"

    /** The type of a payment row. */
    const val PAYMENT_TYPE = "繳款"

    /** The message of a tap on a cash reward row (月度檢視-月份清單 情境: 點擊紀錄列; the text is an assumption of the specification). */
    const val CARD_REWARD_TAP_MESSAGE = "此筆為信用卡回饋，請至消費紀錄修改。"

    /** The title of the Loading card of the category totals while the view 清單 loads (frame `stage-4 月份清單 Loading (切換檢視)`). */
    const val TOTALS_LOADING_TITLE = "分類月度合計"

    /** The text of a Loading card of the month page: the word of the frames, with the ellipsis U+2026. */
    const val LOADING_TEXT = "Loading…"

    /** The tag of a record that has items: 明細 and the count. */
    fun itemCountTag(itemCountText: String): String = "明細 $itemCountText"

    /** The last summary line of a record card (frames 102:2, 102:186): the separator is U+00B7, not the full-width U+30FB of screens.json. */
    fun storeNoteSummary(storeText: String, noteText: String): String = "商店 $storeText \u00B7 備註 $noteText"
}

/** What a row of the record list is: a record (income, expense, or transfer) or a payment (繳款) of a card. */
enum class MonthRowKind { RECORD, PAYMENT }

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
    /**
     * The type of the record. A payment has no type of its own: it is drawn like a transfer (the title is `扣款帳戶 → 信用卡名稱`, no
     * account in the summary), so it carries [TransactionType.TRANSFER]; [rowKind] tells the two apart.
     */
    val type: TransactionType,
    /** The line after the amount of a transfer with a fee: `手續費 NT$ 15`, `手續費 USD 1.50`; null for every other row. */
    val feeText: String? = null,
    val rowKind: MonthRowKind = MonthRowKind.RECORD,
    /** True for the income record that a cash reward posted: a tap on it shows a message and opens nothing. */
    val isCashReward: Boolean = false,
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
            records = rows(data),
        )
    }

    /**
     * The records and the payments of the month in one list: date descending, then created order descending, then save time
     * descending, then a payment before a record (the order of the card page, so the two kinds of one date have one fixed order).
     */
    private fun rows(data: MonthData): List<RecordItem> {
        val ofRecords = data.records.map { SortRow(it.transaction.date, it.transaction.createdOrder, it.transaction.savedAt, false, recordItem(it)) }
        val ofPayments = data.payments.map { SortRow(it.payment.date, it.payment.createdOrder, it.payment.savedAt, true, paymentItem(it)) }
        return (ofRecords + ofPayments)
            .sortedWith(
                compareByDescending<SortRow> { it.date }
                    .thenByDescending { it.createdOrder }
                    .thenByDescending { it.savedAt }
                    .thenByDescending { it.isPayment },
            )
            .map { it.item }
    }

    private class SortRow(val date: CalendarDate, val createdOrder: Long, val savedAt: Long, val isPayment: Boolean, val item: RecordItem)

    private fun paymentItem(row: MonthPayment): RecordItem = RecordItem(
        id = row.payment.id,
        dateText = formatDate(row.payment.date),
        typeLabel = MonthlyScreenTexts.PAYMENT_TYPE,
        categoryText = "-",
        accountText = "${row.account.name} → ${row.card.name}",
        storeText = "-",
        itemCountText = "-",
        itemCount = 0,
        amountText = TwdFormat.twd(row.payment.amount),
        secondAmountText = null,
        noteText = row.payment.note.ifEmpty { "-" },
        type = TransactionType.TRANSFER,
        rowKind = MonthRowKind.PAYMENT,
    )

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
            accountText = if (transfer) "${record.account.name} → ${record.toAccount?.name ?: "-"}" else record.card?.name ?: record.account.name,
            storeText = record.storeName ?: "-",
            itemCountText = if (record.itemCount > 0) record.itemCount.toString() else "-",
            itemCount = record.itemCount,
            amountText = amounts.first(),
            secondAmountText = amounts.getOrNull(1),
            noteText = transaction.note.ifEmpty { "-" },
            type = transaction.type,
            feeText = if (transfer && transaction.fee > 0) "${MonthlyScreenTexts.FEE_LABEL} ${MoneyFormat.format(transaction.fee, record.account.currency)}" else null,
            isCashReward = transaction.isPostedReward,
        )
    }

    /**
     * The lines of the amount column: one, or two for a foreign record (also a foreign card record: the foreign amount, then
     * 入帳金額) and for a transfer between a TWD and a foreign account. The fee of a transfer is a line of its own ([RecordItem.feeText]).
     */
    private fun amountLines(record: MonthRecord): List<String> {
        val transaction = record.transaction
        val currency = transaction.recordCurrency(record.account.currency)
        val amount = MoneyFormat.format(transaction.amount, currency)
        return when {
            transaction.type == TransactionType.TRANSFER ->
                listOfNotNull(amount, transaction.amountIn?.let { MoneyFormat.format(it, requireNotNull(record.toAccount).currency) })
            currency == Currency.TWD -> listOf(amount)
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
     * Reads [month] (the month that the switch 清單 / 圖表 holds): the list shows it when the view returns from 圖表 after a month switch
     * there, so the list never shows another month than the switcher.
     */
    fun show(month: YearMonth): MonthlyPageState = startLoad(month)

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

    private var lastTapMessage: UserMessage? = null

    /**
     * What a tap on a row does (月度檢視-月份清單 情境: 點擊紀錄列). A record opens its edit and a payment opens the payment edit; both
     * return to the month in view. The cash reward row opens nothing and gives a message. A tap while a month loads does nothing.
     */
    fun tap(row: RecordItem): MonthTap {
        if (state.loading) return MonthTap.Ignored
        val month = state.month
        return when {
            row.rowKind == MonthRowKind.PAYMENT -> MonthTap.OpenPayment(row.id, month)
            row.isCashReward -> MonthTap.Message(nextMessage(lastTapMessage, MonthlyScreenTexts.CARD_REWARD_TAP_MESSAGE, isError = false).also { lastTapMessage = it })
            else -> MonthTap.OpenRecord(row.id, month)
        }
    }

    private fun startLoad(month: YearMonth): MonthlyPageState {
        generation++
        pendingMonth = month
        state = loadingState(month)
        return state
    }

    private fun loadingState(month: YearMonth) = MonthlyPageState(month, loading = true, content = null, message = null)
}

/** What a tap on a row of the month list does; [month] is the month that the page shows again when the edit returns. */
sealed class MonthTap {
    data class OpenRecord(val id: String, val month: YearMonth) : MonthTap()

    data class OpenPayment(val id: String, val month: YearMonth) : MonthTap()

    /** The page stays where it is and shows the message. */
    data class Message(val message: UserMessage) : MonthTap()

    /** The tap starts nothing (the month is loading). */
    data object Ignored : MonthTap()
}

/** The two views of the month page (篩選: 檢視). */
enum class MonthlyView(val label: String) {
    LIST("清單"),
    CHARTS("圖表"),
}

/**
 * [month] is the month that both views share. [loads] holds, for each view whose area shows Loading, the ticket of its newest load.
 * Each new load has a new ticket, so each call that starts a load gives a state that differs from the state before it.
 */
data class MonthlyViewSwitchState(val view: MonthlyView, val month: YearMonth, val loads: Map<MonthlyView, Int>) {
    val monthText: String get() = MonthlyViewModel.monthText(month)

    /** The views whose area shows Loading. */
    val loading: Set<MonthlyView> get() = loads.keys

    /** True while the shown view loads. */
    val isLoading: Boolean get() = view in loads
}

/**
 * The state of the switch 清單 / 圖表 (月度檢視-月份清單 篩選: 檢視). The page opens on 清單 and the current month by the device date.
 * Both views share the month: a view switch keeps it, and a month switch reloads only the view that is shown. The view that is shown
 * newly starts with Loading.
 *
 * Contract for the screen: after each call, for each entry (view, ticket) of [MonthlyViewSwitchState.loads] whose ticket is not the
 * ticket of a load that already runs for that view, start a load of that view for [MonthlyViewSwitchState.month] with that ticket.
 * When a load ends, call [settle] with its view, its ticket, and the month that it ended on. A load whose ticket is not in
 * [MonthlyViewSwitchState.loads] any more is stale: its end changes nothing.
 *
 * Transitions (each starts a load with a new ticket where it says "load"):
 * - [open] (and the constructor): view 清單, the current month, load 清單; every earlier load is stale.
 * - [select] the shown view: no change. [select] the other view: show it, same month, load it; a running load of it is stale.
 * - [previousMonth] / [nextMonth]: the month changes, load the shown view; a running load of it is stale; the other view is unchanged.
 * - [reload]: the shown view loads again with the same month (back from an edit, after a catch-up that generated records); a running
 *   load of it is stale; the other view is unchanged.
 * - [settle] with the newest ticket of a view: that view stops loading; the shown view takes the month of the end (on a failed query,
 *   the last month that loaded), and the other view keeps the month. [settle] with any other ticket: no change.
 */
class MonthlyViewSwitch(private val today: () -> CalendarDate) {
    /** The last ticket given out; a ticket only grows, so no old load matches a new one. */
    private var lastTicket = 0

    var state: MonthlyViewSwitchState = entry()
        private set

    /** Enter the page: 清單, the current month, loading. A load that started before is stale from now on. */
    fun open(): MonthlyViewSwitchState = entry().also { state = it }

    /** Shows [view] with the same month and Loading; the view that is shown already does not reload. */
    fun select(view: MonthlyView): MonthlyViewSwitchState {
        if (view == state.view) return state
        state = state.copy(view = view, loads = state.loads + (view to newTicket()))
        return state
    }

    fun previousMonth(): MonthlyViewSwitchState = moveTo(state.month.previous())

    fun nextMonth(): MonthlyViewSwitchState = moveTo(state.month.next())

    /** Loads the shown view again for the same month, with a new ticket (the state differs from the state before). */
    fun reload(): MonthlyViewSwitchState = moveTo(state.month)

    /**
     * Ends the load of [view] that has [ticket] (its value in [MonthlyViewSwitchState.loads] when the load started). A load that is not
     * the newest of its view any more (a month switch, a view switch, or a new entry came after it), or that ended already, changes
     * nothing. [month] is the month that the load ended on: the month asked for, or the last month that loaded after a failed query.
     * The switcher takes it when [view] is the view that is shown; the end of another view changes only its loading.
     */
    fun settle(view: MonthlyView, month: YearMonth, ticket: Int): MonthlyViewSwitchState {
        if (state.loads[view] != ticket) return state
        state = state.copy(month = if (view == state.view) month else state.month, loads = state.loads - view)
        return state
    }

    private fun newTicket(): Int = ++lastTicket

    private fun moveTo(month: YearMonth): MonthlyViewSwitchState {
        state = state.copy(month = month, loads = state.loads + (state.view to newTicket()))
        return state
    }

    private fun entry(): MonthlyViewSwitchState =
        MonthlyViewSwitchState(MonthlyView.LIST, today().yearMonth, mapOf(MonthlyView.LIST to newTicket()))
}

/** The fixed texts of the chart view (月度檢視-月份清單.md 圖表; frames `stage-4 月份圖表 ...`). */
object MonthlyChartTexts {
    const val RING_TITLE = "分類收支佔比"
    const val BARS_TITLE = "近 12 個月收支"
    const val LINE_TITLE = "淨資產走勢"

    /** The empty state of the ring: the selected month has no record of the shown type. */
    const val RING_EMPTY = "本月無資料"

    /** The empty state of the bars: the income and the expense of all 12 months are 0. */
    const val BARS_EMPTY = "近 12 個月無資料"

    /** The empty state of the line: no active account and no active card. */
    const val LINE_EMPTY = "無資料"

    /** The word of the tap text of a point of the line: `2026/10 淨資產 NT$ 61,840`. */
    const val NET_ASSETS = "淨資產"
}

/** The type switch of the ring (類型切換): 支出 is the default. */
enum class ChartType(val label: String) {
    EXPENSE("支出"),
    INCOME("收入"),
}

/**
 * One block of the ring and of its legend. [tapText] is what a tap shows: name, amount, and percentage (`餐飲 NT$ 3,000 37.0%`).
 * [percentTenths] is the share in tenths of a percent for the drawing (370 is 37.0 %).
 */
data class RingBlockItem(
    val name: String,
    val amount: Long,
    val amountText: String,
    val percentTenths: Int,
    val percentText: String,
    val isOthers: Boolean,
    val tapText: String,
)

/** The ring of one type. [emptyText] is set, and [blocks] is empty, when the month has no record of the type. */
data class RingChartState(val blocks: List<RingBlockItem>, val totalText: String, val emptyText: String?)

/** The two bars of one month. [label] is `yy/MM`; [incomeTapText] is `2026/10 收入 NT$ 50,330`. */
data class MonthBarItem(
    val label: String,
    val income: Long,
    val expense: Long,
    val incomeTapText: String,
    val expenseTapText: String,
)

data class BarChartState(val items: List<MonthBarItem>, val emptyText: String?)

/** One point of the line. [label] is `yy/MM`; [tapText] is `2026/10 淨資產 NT$ 61,840` (`-NT$ 1,200` when negative). */
data class NetAssetItem(val label: String, val netAssets: Long, val tapText: String)

data class LineChartState(val points: List<NetAssetItem>, val emptyText: String?)

/** The three charts of one month, ready to draw. The ring of the other type is held too, so the type switch needs no read. */
data class MonthlyChartsState(
    val monthText: String,
    val expense: RingChartState,
    val income: RingChartState,
    val bars: BarChartState,
    val line: LineChartState,
) {
    fun ring(type: ChartType): RingChartState = if (type == ChartType.EXPENSE) expense else income
}

/** Screen logic of the chart view: the texts and the empty states of the three charts of one month. */
class MonthlyChartsViewModel(private val charts: MonthlyChartsService) {
    /** Reads the three charts once. A failed read throws. */
    fun load(month: YearMonth): MonthlyChartsState {
        val data = charts.load(month)
        return MonthlyChartsState(
            monthText = MonthlyViewModel.monthText(month),
            expense = ring(data.expense),
            income = ring(data.income),
            bars = BarChartState(
                items = data.bars.map { bar ->
                    val text = MonthlyViewModel.monthText(bar.month)
                    MonthBarItem(
                        label = label(bar.month),
                        income = bar.income,
                        expense = bar.expense,
                        incomeTapText = "$text ${ChartType.INCOME.label} ${TwdFormat.twd(bar.income)}",
                        expenseTapText = "$text ${ChartType.EXPENSE.label} ${TwdFormat.twd(bar.expense)}",
                    )
                },
                emptyText = MonthlyChartTexts.BARS_EMPTY.takeIf { data.barsAreEmpty },
            ),
            line = LineChartState(
                points = data.netAssets.map {
                    NetAssetItem(
                        label = label(it.month),
                        netAssets = it.netAssets,
                        tapText = "${MonthlyViewModel.monthText(it.month)} ${MonthlyChartTexts.NET_ASSETS} ${TwdFormat.twd(it.netAssets)}",
                    )
                },
                emptyText = MonthlyChartTexts.LINE_EMPTY.takeIf { data.netAssets.isEmpty() },
            ),
        )
    }

    private fun ring(share: CategoryShare) = RingChartState(
        blocks = share.blocks.map {
            val amountText = TwdFormat.twd(it.amount)
            RingBlockItem(it.name, it.amount, amountText, it.percentTenths, it.percentText, it.isOthers, "${it.name} $amountText ${it.percentText}")
        },
        totalText = TwdFormat.twd(share.total),
        emptyText = MonthlyChartTexts.RING_EMPTY.takeIf { share.isEmpty },
    )

    /** The label of a month on the axis: `yy/MM`. */
    private fun label(month: YearMonth): String = "${(month.year % 100).toString().padStart(2, '0')}/${month.month.toString().padStart(2, '0')}"
}

/**
 * What the chart view holds between loads. [month] is the month that the switcher shows after the last load ended: the loaded month, or
 * the last month that loaded after a failed query; after a first failure, the month that was asked for. [content] is null until a
 * load succeeded in this visit. [message] is the query failure of the last load, else null.
 */
data class MonthlyChartsPageState(
    val month: YearMonth,
    val content: MonthlyChartsState?,
    val type: ChartType,
    val message: UserMessage?,
) {
    val monthText: String get() = MonthlyViewModel.monthText(month)

    /** The ring of the shown type, or null while no chart is held. */
    val ring: RingChartState? get() = content?.ring(type)
}

/** What the area of the three charts shows: Loading, the charts, or nothing (the first load failed). */
sealed class ChartsBody {
    data object Loading : ChartsBody()

    data class Charts(val state: MonthlyChartsState, val type: ChartType) : ChartsBody() {
        val ring: RingChartState get() = state.ring(type)
    }

    /** The first load of the visit failed and no chart was shown before: no chart, only the error message. */
    data object Unavailable : ChartsBody()
}

/** Picks what the chart area shows: [loading] (from [MonthlyViewSwitchState.loading] of the view 圖表) wins; else the held charts, else nothing. */
fun chartsBody(state: MonthlyChartsPageState, loading: Boolean): ChartsBody = when {
    loading -> ChartsBody.Loading
    state.content != null -> ChartsBody.Charts(state.content, state.type)
    else -> ChartsBody.Unavailable
}

/**
 * Screen logic of the query of the chart view (月度檢視-月份清單 圖表, 情境: 載入與切換月份). The three charts load together in one call of
 * [load]. A query that fails keeps the charts of the last good query and its month; when there is none (the first load of the visit), it
 * shows no chart and keeps the month that was asked for. Both give the query failure message. The type switch of the ring needs no load:
 * [selectType] changes only the type, and the type stays through month switches and failures until [open].
 *
 * The screen calls [load] on the IO thread with the ticket of the load that [MonthlyViewSwitchState.loads] gave for the view 圖表, and then
 * [MonthlyViewSwitch.settle] with the month of the returned state. A load whose ticket is not the newest that started, or that started
 * before the last [open], applies nothing and gives no message: the newer load decides.
 *
 * State: visit, newestTicket, lastGood (month and charts of the last good load of this visit), and the page state. Transitions:
 *  - open(m): visit + 1, newestTicket 0, lastGood none; page state = month m, no charts, type 支出, no message.
 *  - selectType(t): only the type changes.
 *  - end of the newest load of this visit, good: lastGood = the loaded month; month and charts taken; message null.
 *  - end of the newest load of this visit, failed: message with the next serial; with lastGood, its month and charts; else the asked
 *    month and no charts.
 *  - end of a load with an older ticket, or of an earlier visit: nothing changes and no message, whatever the result.
 */
class MonthlyChartsPageModel(
    private val charts: MonthlyChartsViewModel,
    initialMonth: YearMonth,
) {
    /** The month and the charts of the last good load. */
    private var lastGood: Pair<YearMonth, MonthlyChartsState>? = null
    private var lastMessage: UserMessage? = null

    /** Counts the visits: a load of an earlier visit applies nothing. */
    @Volatile private var visit = 0

    /** The newest ticket that a load started with. */
    @Volatile private var newestTicket = 0

    @Volatile var state: MonthlyChartsPageState = MonthlyChartsPageState(initialMonth, content = null, type = ChartType.EXPENSE, message = null)
        private set

    /** Enter the page: no charts of an earlier visit, no message, the type 支出, and [month] on the switcher. */
    fun open(month: YearMonth): MonthlyChartsPageState {
        visit++
        // A new [MonthlyViewSwitch] counts its tickets from 1 again, so the tickets of the earlier visit must not decide this visit.
        newestTicket = 0
        lastGood = null
        state = MonthlyChartsPageState(month, content = null, type = ChartType.EXPENSE, message = null)
        return state
    }

    /** Shows the ring of [type] from the charts that are held; reads nothing. */
    fun selectType(type: ChartType): MonthlyChartsPageState {
        state = state.copy(type = type)
        return state
    }

    /**
     * Reads the three charts of [month]. A cancelled read is thrown again. A read that ends after a newer load started (a switch while it
     * ran), or after [open], changes nothing: the state before is returned.
     */
    fun load(month: YearMonth, ticket: Int): MonthlyChartsPageState {
        val inVisit = visit
        if (ticket > newestTicket) newestTicket = ticket
        val loaded = try {
            charts.load(month)
        } catch (e: Exception) {
            rethrowCancellation(e)
            null
        }
        if (inVisit != visit || ticket != newestTicket) return state
        state = if (loaded != null) {
            lastGood = month to loaded
            state.copy(month = month, content = loaded, message = null)
        } else {
            val message = nextMessage(lastMessage, QUERY_FAILED_MESSAGE, isError = true).also { lastMessage = it }
            val good = lastGood
            state.copy(month = good?.first ?: month, content = good?.second, message = message)
        }
        return state
    }
}

/**
 * One account of the home page. [belowMinimum] is true when its balance is below its minimum balance. [isPoints] is true for a
 * points account, which shows in the group 點數 with a points balance (`1,234 點`), no second line, no warning, and no card amount.
 */
data class HomeAccount(
    val name: String,
    val typeLabel: String,
    /** The balance in the currency of the account: `NT$ 10,000`, `USD 100.00`. */
    val balanceText: String,
    val belowMinimum: Boolean = false,
    val id: String = "",
    /** The second line of a foreign account: `約 NT$ 3,100`. Null for a TWD account, which shows no second line. */
    val twdValueText: String? = null,
    val isPoints: Boolean = false,
    /**
     * The unpaid sum of the active cards bound to the account: `NT$ 1,343`, `-NT$ 200` for an overpaid sum. Null when the account has
     * no active card, so the row shows nothing.
     */
    val cardUnpaidText: String? = null,
) {
    /** Hint text of the warning mark; null when the mark is not shown. */
    val warningHint: String? get() = if (belowMinimum) AccountRow.BELOW_MINIMUM_HINT else null

    /** The line that the row shows for the cards: `信用卡未繳 NT$ 12,800`; null when [cardUnpaidText] is null. */
    val cardUnpaidLine: String? get() = cardUnpaidText?.let { "${HomeModel.CARD_UNPAID_LABEL} $it" }
}

/**
 * What one load of the home reads. [creditCardUnpaidText] is the sum of the unpaid amounts of the cards that are not archived, and
 * [netAssetsText] is the total assets minus it (both TWD). [pointsGroupTitle] is 點數 when a points row shows, else null.
 * [lastMonthUnreconciled] is true when an object of the last month is 未對帳 (the hint 上個月尚未對帳 shows).
 */
data class HomeState(
    val totalText: String,
    val accounts: List<HomeAccount>,
    val creditCardUnpaidText: String = TwdFormat.twd(0),
    val netAssetsText: String = totalText,
    val pointsGroupTitle: String? = null,
    val lastMonthUnreconciled: Boolean = false,
) {
    val isEmpty: Boolean get() = accounts.isEmpty()
}

/** What the account area of the home page shows (frames of 首頁總覽-首頁). */
sealed class HomeBody {
    /** The Loading card: the first load, or the catch-up of the app start. */
    data object Loading : HomeBody()

    /** The first load failed and nothing was shown before: no total, no label, no list. */
    data object Unavailable : HomeBody()

    data class Empty(val message: String) : HomeBody()

    /** The rows in display order: the other accounts, then the points accounts. [pointsGroupTitle] is the title of the group, null without a points row. */
    data class Accounts(val rows: List<HomeAccount>, val pointsGroupTitle: String? = null) : HomeBody() {
        val otherRows: List<HomeAccount> get() = rows.filter { !it.isPoints }
        val pointsRows: List<HomeAccount> get() = rows.filter { it.isPoints }
    }
}

/**
 * The three figures, the hint, and the account area, for one moment of the page. While nothing is loaded the three figures read
 * [HomeModel.NO_TOTAL_TEXT] and [showsUnreconciledHint] is false.
 */
data class HomeView(
    val totalText: String,
    val body: HomeBody,
    val creditCardUnpaidText: String = HomeModel.NO_TOTAL_TEXT,
    val netAssetsText: String = HomeModel.NO_TOTAL_TEXT,
    val showsUnreconciledHint: Boolean = false,
)

/**
 * Picks what the home page shows. The earlier content stays while a reload runs and after a failed load.
 * [holdLoading] is true while the catch-up of the app start runs: the area stays Loading until it ends.
 */
fun homeView(state: HomeState?, loading: Boolean, loadFailed: Boolean, holdLoading: Boolean): HomeView = when {
    holdLoading -> unloadedHomeView(HomeBody.Loading)
    state != null -> HomeView(
        totalText = state.totalText,
        body = if (state.isEmpty) HomeBody.Empty(HomeModel.EMPTY_TEXT) else HomeBody.Accounts(state.accounts, state.pointsGroupTitle),
        creditCardUnpaidText = state.creditCardUnpaidText,
        netAssetsText = state.netAssetsText,
        showsUnreconciledHint = state.lastMonthUnreconciled,
    )
    loading -> unloadedHomeView(HomeBody.Loading)
    loadFailed -> unloadedHomeView(HomeBody.Unavailable)
    else -> unloadedHomeView(HomeBody.Loading)
}

private fun unloadedHomeView(body: HomeBody) = HomeView(HomeModel.NO_TOTAL_TEXT, body)

/** A pull to refresh starts a read only when no read runs and the catch-up of the app start does not hold the home. */
fun acceptsHomeRefresh(loading: Boolean, holdLoading: Boolean): Boolean = !loading && !holdLoading

/**
 * Screen logic of the home overview: total assets, the unpaid amount of the cards, the net assets, the balance of each active
 * account with the unpaid sum of its cards and the warning mark, the group 點數, and the hint 上個月尚未對帳.
 *
 * [cardUnpaid] gives the unpaid amount of each card; without it no card counts. [reconciliation] gives the status of the objects
 * of the last month; without it the hint never shows. [today] gives the date of the device: the last month is the month before it.
 */
class HomeModel(
    private val accountList: AccountListModel,
    private val cardUnpaid: CardUnpaidService? = null,
    private val reconciliation: ReconciliationService? = null,
    private val today: () -> CalendarDate = ::systemToday,
) {
    /** Reads the home once. A read that fails (also a sum that does not fit in a 64-bit integer) throws. */
    fun load(): HomeState {
        val state = accountList.load(showArchived = false)
        val date = today()
        val activeCards = cardUnpaid?.all(date).orEmpty().filter { !it.card.archived }
        val creditCardUnpaid = TwdSum.of(activeCards.map { it.unpaid })
        val unpaidOfAccount = activeCards.groupBy({ it.card.boundAccountId }) { it.unpaid }
        val lastMonth = date.yearMonth.previous()
        return HomeState(
            totalText = state.totalText,
            accounts = state.rows.map { row ->
                val unpaidAmounts = unpaidOfAccount[row.id].takeIf { !row.isPoints }
                HomeAccount(
                    name = row.name,
                    typeLabel = row.typeLabel,
                    balanceText = row.balanceText,
                    belowMinimum = row.belowMinimum,
                    id = row.id,
                    twdValueText = row.twdValueText,
                    isPoints = row.isPoints,
                    cardUnpaidText = unpaidAmounts?.let { TwdFormat.twd(TwdSum.of(it)) },
                )
            },
            creditCardUnpaidText = TwdFormat.twd(creditCardUnpaid),
            netAssetsText = TwdFormat.twd(minus(state.totalAssets, creditCardUnpaid)),
            pointsGroupTitle = state.pointsGroupTitle,
            lastMonthUnreconciled = reconciliation?.rows(lastMonth).orEmpty().any { it.status == ReconciliationStatus.UNRECONCILED },
        )
    }

    /** [a] minus [b]; a result that does not fit in a 64-bit integer fails like every other sum of the home. */
    private fun minus(a: Long, b: Long): Long {
        if (b == Long.MIN_VALUE) fail(DomainError.TwdValueOutOfRange)
        return TwdSum.add(a, -b)
    }

    companion object {
        const val EMPTY_TEXT = "尚無帳戶，請先新增帳戶"

        /** The three figures before a load has ended (frames Loading and 載入失敗). */
        const val NO_TOTAL_TEXT = "—"

        const val TOTAL_LABEL = "總資產"
        const val CARD_UNPAID_LABEL = "信用卡未繳"
        const val NET_ASSETS_LABEL = "淨資產"

        /** The title of the group of the points accounts. */
        const val POINTS_GROUP_TITLE = AccountListState.POINTS_GROUP_TITLE

        /** The hint that opens the page 對帳 (頁面操作 上個月尚未對帳). */
        const val UNRECONCILED_HINT = "上個月尚未對帳"
    }
}
