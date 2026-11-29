package com.accountingapp.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.accountingapp.presentation.PastItemsState
import com.accountingapp.presentation.RecordFormModel
import com.accountingapp.presentation.RecordFormView
import com.accountingapp.presentation.StoreFormModel
import com.accountingapp.presentation.StoreFormState
import com.accountingapp.presentation.StorePickerState
import com.accountingapp.presentation.StoreSort
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The rows of the card parts of the record form, in the order that the frames draw them (`stage-4 新增紀錄 刷卡支出 外幣 已填寫`): 付款方式
 * and 消費幣別 after 帳戶, 入帳金額 after 匯率 and 取得匯率, 回饋 and 重新計算 after 分類. The rule of each row (which account, type,
 * card, and category show it) lives in [RecordFormView]; the screen only draws the rows that the view says show.
 */
internal enum class RecordCardRow { PaymentMethod, ConsumptionCurrency, Credited, Reward, Recalculate }

/** The card rows that [view] shows, in drawing order. */
internal fun recordCardRows(view: RecordFormView): List<RecordCardRow> = buildList {
    if (view.showsPaymentMethod) add(RecordCardRow.PaymentMethod)
    if (view.showsConsumptionCurrency) add(RecordCardRow.ConsumptionCurrency)
    if (view.showsCredited) add(RecordCardRow.Credited)
    if (view.showsReward) add(RecordCardRow.Reward)
    if (view.showsRecalculate) add(RecordCardRow.Recalculate)
}

/**
 * The rows that follow 轉入帳戶 on a transfer, in the order of the frames (`stage-4 新增紀錄 轉帳 手續費 外幣轉新台幣 已填寫`, `stage-4 新增紀錄 轉帳 同一種外幣 手續費 需填匯率`):
 * 匯率 with 取得匯率, 轉入金額, and 手續費 last. The rule of each row (which accounts and which fee show it) lives in [RecordFormView]; the screen
 * only draws the rows that the view says show. A form that is not a transfer has none.
 */
internal enum class RecordTransferRow { Rate, AmountIn, Fee }

/** The transfer rows that [view] shows, in drawing order. */
internal fun recordTransferRows(view: RecordFormView): List<RecordTransferRow> = buildList {
    if (!view.showsToAccount) return@buildList
    if (view.showsRate) add(RecordTransferRow.Rate)
    if (view.showsAmountIn) add(RecordTransferRow.AmountIn)
    if (view.showsFee) add(RecordTransferRow.Fee)
}

/**
 * What the fee field draws (frames `stage-4 新增紀錄 轉帳 手續費 空白`, `... 已填寫`, `... 驗證錯誤 含小數`): the label and placeholder of `:shared`, the typed
 * text, the currency code of the source account at the end of the field (none before a source account is chosen), and the message under it.
 */
internal data class RecordFeeField(val label: String, val placeholder: String, val text: String, val unit: String?, val error: String?)

/** The fee field of [view], or null when the form is not a transfer. */
internal fun recordFeeField(view: RecordFormView): RecordFeeField? =
    if (view.showsFee) RecordFeeField(view.feeLabel, view.feePlaceholder, view.feeText, view.feeCurrencyCode, view.feeError) else null

/**
 * What 重新計算 does and says (the frames `stage-4 新增紀錄 刷卡支出 外幣 已填寫` and `stage-4 編輯紀錄 已入帳回饋 該卡沒有回饋率`): it takes a
 * tap only when the view says so, and the title of a button that is off is the state description that the view holds (none while the
 * card has a rate and 入帳金額 is not valid).
 */
internal data class RecalculateLook(val label: String, val enabled: Boolean, val disabledTitle: String?)

internal fun recalculateLook(view: RecordFormView) =
    RecalculateLook(view.recalculateLabel, view.recalculateEnabled, view.recalculateDisabledTitle.takeUnless { view.recalculateEnabled })

/**
 * What the record form screen draws: the form, the open dialogs, and the add store dialog, each an immutable value that a model hands
 * out. [publish] puts every new value here after each call of a model, so each edit changes a Compose state that the body reads
 * (a state that is the same value draws nothing new). [choosing] is the sort option that the user picked and whose position is still
 * requested.
 *
 * The steps "call the model, then show its state" are functions of this class, so a test runs the same steps as the screen. A message
 * of the add store dialog goes to [show] once.
 */
internal class RecordFormScreenState(private val show: (String, Boolean) -> Unit = { _, _ -> }) {
    private val addStoreMessages = MessageRelay(show)

    var view by mutableStateOf<RecordFormView?>(null)
        private set
    var picker by mutableStateOf<StorePickerState?>(null)
        private set
    var pastItems by mutableStateOf<PastItemsState?>(null)
        private set
    var addStore by mutableStateOf<StoreFormState?>(null)
        private set
    var choosing by mutableStateOf<StoreSort?>(null)

    /** Takes a new value of everything that the model shows. A new add store dialog counts its messages from 1 again. */
    fun publish(model: RecordFormModel?) {
        view = model?.view()
        picker = model?.storePicker?.state
        pastItems = model?.pastItems?.state
        val add = model?.storePicker?.addForm?.state
        if (addStore == null && add != null) addStoreMessages.reset()
        addStore = add
        addStoreMessages.offer(add?.message)
    }

    /** One edit of the form: the model changes, then its new state goes to the screen. */
    fun edit(model: RecordFormModel, edit: RecordFormModel.() -> Unit) {
        model.edit()
        publish(model)
    }

    // --- 選擇商店 ---

    fun openStorePicker(model: RecordFormModel): Boolean {
        val opened = model.openStorePicker() != null
        publish(model)
        return opened
    }

    /** The choice of a sort option: false when nothing starts, else the sheet shows the wait of the distance order. */
    fun beginSort(model: RecordFormModel, sort: StoreSort): Boolean {
        val picker = model.storePicker ?: return false
        if (!picker.beginSort(sort)) return false
        choosing = sort
        publish(model)
        return true
    }

    /** The request that [beginSort] started; the result runs in [context] and its state shows after it. */
    suspend fun completeSort(model: RecordFormModel, context: CoroutineContext = EmptyCoroutineContext) {
        val picker = model.storePicker ?: return
        try {
            withContext(context) { picker.completeSort() }
        } finally {
            choosing = null
            publish(model)
        }
    }

    fun tapStore(model: RecordFormModel, id: String): Boolean {
        val chosen = model.storePicker?.tapStore(id) ?: false
        publish(model)
        return chosen
    }

    fun cancelStorePicker(model: RecordFormModel): Boolean {
        val closed = model.storePicker?.cancel() ?: false
        publish(model)
        return closed
    }

    // --- 新增商店 ---

    fun openAddStore(model: RecordFormModel): Boolean {
        val opened = model.storePicker?.tapAddStore() != null
        publish(model)
        return opened
    }

    /** One edit of the open add store dialog. */
    fun editAddStore(model: RecordFormModel, edit: StoreFormModel.() -> Unit) {
        model.storePicker?.addForm?.edit()
        publish(model)
    }

    /** The tap on 使用目前位置: false when nothing starts, else the dialog shows the wait. */
    fun beginLocate(model: RecordFormModel): Boolean {
        val form = model.storePicker?.addForm ?: return false
        if (!form.beginLocate()) return false
        publish(model)
        return true
    }

    /** The request of the position that [beginLocate] started; the result runs in [context] and its state shows after it. */
    suspend fun locate(model: RecordFormModel, context: CoroutineContext = EmptyCoroutineContext) {
        val form = model.storePicker?.addForm ?: return
        try {
            withContext(context) { form.locate() }
        } finally {
            publish(model)
        }
    }

    fun cancelAddStore(model: RecordFormModel): Boolean {
        val closed = model.storePicker?.cancelAddStore() ?: false
        publish(model)
        return closed
    }

    /**
     * The tap on 儲存 of the add dialog: the dialog shows the save, [runner] saves (off the main thread), then the screen shows the
     * result: a saved store is chosen and both dialogs close; a failure keeps the dialog open with its message.
     */
    suspend fun saveNewStore(model: RecordFormModel, runner: BlockingRunner) {
        val picker = model.storePicker ?: return
        if (!picker.beginSaveNewStore()) return
        publish(model)
        try {
            runner.run { picker.saveNewStore() }
        } finally {
            publish(model)
        }
    }

    // --- 從過去品項帶入 ---

    fun openPastItems(model: RecordFormModel): Boolean {
        val opened = model.openPastItems() != null
        publish(model)
        return opened
    }

    /** Reads the items of the open sheet through [runner] (off the main thread); the sheet shows the wait before and the rows after. */
    suspend fun loadPastItems(model: RecordFormModel, runner: BlockingRunner) {
        val items = model.pastItems ?: return
        if (!items.needsLoad) return
        try {
            runner.run { items.load() }
        } finally {
            publish(model)
        }
    }

    /** The tap on 重試: false when the read did not fail, else the sheet shows the wait and the caller reads again. */
    fun retryPastItems(model: RecordFormModel): Boolean {
        val retried = model.pastItems?.tapRetry() ?: false
        publish(model)
        return retried
    }

    fun togglePastItem(model: RecordFormModel, key: String): Boolean {
        val changed = model.pastItems?.toggle(key) ?: false
        publish(model)
        return changed
    }

    fun bringInPastItems(model: RecordFormModel): Boolean {
        val closed = model.pastItems?.bringIn() ?: false
        publish(model)
        return closed
    }

    fun cancelPastItems(model: RecordFormModel): Boolean {
        val closed = model.pastItems?.cancel() ?: false
        publish(model)
        return closed
    }
}
