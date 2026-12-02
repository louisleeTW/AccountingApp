package com.accountingapp.app

import com.accountingapp.domain.money.Currency
import com.accountingapp.presentation.RecordFormModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext

/** What a tap or an edit on the card rows of the record form does ([RecordFormSheetActions.cardHandlers]). */
internal class RecordCardHandlers(
    val onPaymentMethod: (String) -> Unit,
    val onConsumptionCurrency: (String) -> Unit,
    val onCredited: (String) -> Unit,
    val onReward: (String) -> Unit,
    val onRecalculate: () -> Unit,
)

/**
 * Every handler of the two sheets and the add store dialog of the record form: what a tap on a sort option, a store, a button, or a
 * row does, and the order of its calls (the sheet shows the wait first, then the read runs, then the sheet shows the result). The
 * composable only passes these handlers on; a test runs the same handlers, as for the store page ([StoreScreenActions]).
 *
 * A read or a write runs in [runner] (off the main thread); [io] is the context of the position request (the permission question
 * needs the main thread of its own).
 */
internal class RecordFormSheetActions(
    private val screen: RecordFormScreenState,
    private val scope: CoroutineScope,
    private val runner: BlockingRunner,
    private val io: CoroutineContext = Dispatchers.IO,
) {
    /** The tap on 從過去品項帶入: the sheet opens with the wait, then the items are read. */
    fun openPastItems(m: RecordFormModel) {
        if (screen.openPastItems(m)) scope.launch { screen.loadPastItems(m, runner) }
    }

    /** The handlers of the open 選擇商店 sheet. */
    fun pickerHandlers(m: RecordFormModel) = StorePickerHandlers(
        onSort = { sort ->
            // The position is requested here; the permission question needs the main thread of its own.
            if (screen.beginSort(m, sort)) scope.launch { screen.completeSort(m, io) }
        },
        onPick = { id -> screen.tapStore(m, id) },
        onAdd = { screen.openAddStore(m) },
        onCancel = { screen.cancelStorePicker(m) },
    )

    /** The handlers of the open add store dialog. */
    fun addStoreHandlers(m: RecordFormModel) = StoreFormHandlers(
        onName = { screen.editAddStore(m) { setName(it) } },
        onNote = { screen.editAddStore(m) { setNote(it) } },
        onLocate = { scope.launch { if (screen.beginLocate(m)) screen.locate(m, io) } },
        onClearLocation = { screen.editAddStore(m) { clearLocation() } },
        onCancel = { screen.cancelAddStore(m) },
        onSave = { scope.launch { screen.saveNewStore(m, runner) } },
    )

    /** The handlers of the open 從過去品項帶入 sheet. */
    fun pastItemsHandlers(m: RecordFormModel) = PastItemsHandlers(
        onToggle = { key -> screen.togglePastItem(m, key) },
        onRetry = { if (screen.retryPastItems(m)) scope.launch { screen.loadPastItems(m, runner) } },
        onBringIn = { screen.bringInPastItems(m) },
        onCancel = { screen.cancelPastItems(m) },
    )

    /**
     * The handlers of the card rows: each change goes to the model and its new state to the screen. An id that is no currency changes
     * nothing (the options of 消費幣別 are the currency codes).
     */
    fun cardHandlers(m: RecordFormModel) = RecordCardHandlers(
        onPaymentMethod = { id -> screen.edit(m) { selectPaymentMethod(id) } },
        onConsumptionCurrency = { code -> Currency.entries.firstOrNull { it.name == code }?.let { c -> screen.edit(m) { selectConsumptionCurrency(c) } } },
        onCredited = { text -> screen.edit(m) { setCredited(text) } },
        onReward = { text -> screen.edit(m) { setReward(text) } },
        onRecalculate = { screen.edit(m) { tapRecalculate() } },
    )
}
