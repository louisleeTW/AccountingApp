package com.accountingapp.presentation

import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.store.PastItem
import kotlin.concurrent.Volatile

/** The fixed texts of the 從過去品項帶入 Dialog (收支紀錄-新增編輯.md 從過去品項帶入 Dialog). */
object PastItemsTexts {
    const val TITLE = "從過去品項帶入"
    const val BRING_IN = "帶入"
    const val CANCEL = "取消"
    const val EMPTY = "此商店尚無可帶入的品項。"
    const val RETRY = RecordFormModel.RETRY_LABEL
}

/**
 * One row of the item list: the name and the unit price of the latest use (`NT$ 92`). [enabled] is false for an
 * unchecked row when the limit is reached; [disabledTitle] is then the title of the row.
 */
data class PastItemRow(
    val key: String,
    val name: String,
    val priceText: String,
    val checked: Boolean,
    val enabled: Boolean,
    val disabledTitle: String?,
)

/**
 * What the dialog shows. While [loading] the list shows a loading indicator; a failed read shows [failedMessage] with
 * the button [retryLabel]; [emptyText] shows when no item can be brought in. 帶入 takes a tap only when [canBringIn].
 */
data class PastItemsState(
    val loading: Boolean,
    val failedMessage: String?,
    val retryLabel: String?,
    val emptyText: String?,
    val rows: List<PastItemRow>,
    val checkedCount: Int,
    val canBringIn: Boolean,
    val closed: Boolean,
)

/**
 * Logic of the 從過去品項帶入 Dialog. The form makes one at each open, so the list is built again each time. [read]
 * gives the past items of the store (a database read: [load] runs it, off the main thread); [currency] is the currency
 * of the selected account, for the price texts; [room] is 100 minus the items that the form has, the most that can be
 * checked. [onClose] gets the checked items in list order on 帶入, or an empty list on 取消; it runs once.
 */
class PastItemsModel(
    private val read: () -> List<PastItem>,
    private val currency: Currency,
    private val room: Int,
    private val onClose: (List<PastItem>) -> Unit,
) {
    @Volatile private var pendingLoad = true
    private var items: List<PastItem> = emptyList()
    private var failed = false
    private var checked: Set<String> = emptySet()
    private var closed = false

    var state: PastItemsState = build()
        private set

    /** True while the read of the items waits for [load]. */
    val needsLoad: Boolean get() = pendingLoad

    /** Reads the items. A failed read shows the message with 重試. Does nothing when no read waits. */
    fun load(): PastItemsState {
        if (!pendingLoad) return state
        try {
            items = read()
            failed = false
        } catch (e: Exception) {
            rethrowCancellation(e)
            items = emptyList()
            failed = true
        }
        pendingLoad = false
        publish()
        return state
    }

    /** The tap on 重試: the list loads again ([needsLoad]). False when the read did not fail. */
    fun tapRetry(): Boolean {
        if (closed || pendingLoad || !failed) return false
        pendingLoad = true
        failed = false
        publish()
        return true
    }

    /** The tap on a row: checks it or unchecks it. A row beyond the limit cannot be checked. False when nothing changed. */
    fun toggle(key: String): Boolean {
        if (closed || pendingLoad || failed || items.none { it.key == key }) return false
        checked = if (key in checked) {
            checked - key
        } else {
            if (checked.size >= room) return false
            checked + key
        }
        publish()
        return true
    }

    /** The tap on 帶入: the dialog closes and the checked items go to the form in list order. False when 帶入 is off. */
    fun bringIn(): Boolean {
        if (!state.canBringIn) return false
        val chosen = items.filter { it.key in checked }
        close(chosen)
        return true
    }

    /** The tap on 取消: the dialog closes and nothing is brought in. */
    fun cancel(): Boolean {
        if (closed) return false
        close(emptyList())
        return true
    }

    private fun close(chosen: List<PastItem>) {
        closed = true
        publish()
        onClose(chosen)
    }

    private fun publish() {
        state = build()
    }

    private fun build(): PastItemsState {
        val full = checked.size >= room
        val rows = items.map {
            val isChecked = it.key in checked
            val enabled = isChecked || !full
            PastItemRow(
                key = it.key,
                name = it.name,
                priceText = MoneyFormat.format(it.unitPrice, currency),
                checked = isChecked,
                enabled = enabled,
                disabledTitle = LineItemTexts.MAX_ITEMS_TITLE.takeIf { !enabled },
            )
        }
        return PastItemsState(
            loading = pendingLoad,
            failedMessage = QUERY_FAILED_MESSAGE.takeIf { failed && !pendingLoad },
            retryLabel = PastItemsTexts.RETRY.takeIf { failed && !pendingLoad },
            emptyText = PastItemsTexts.EMPTY.takeIf { !pendingLoad && !failed && items.isEmpty() },
            rows = rows,
            checkedCount = checked.size,
            canBringIn = !closed && !pendingLoad && !failed && checked.isNotEmpty(),
            closed = closed,
        )
    }
}
