package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.money.AmountParse
import com.accountingapp.domain.money.AmountProblem
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.money.parseAmount
import com.accountingapp.domain.reconciliation.ReconciliationAmountKind
import com.accountingapp.domain.reconciliation.ReconciliationLimits
import com.accountingapp.domain.reconciliation.ReconciliationRow
import com.accountingapp.domain.reconciliation.ReconciliationService
import com.accountingapp.domain.reconciliation.ReconciliationStatus
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import kotlin.concurrent.Volatile
import kotlin.math.absoluteValue

/** The fixed texts of the reconciliation page and its three dialogs (每月對帳-對帳.md). */
object ReconciliationPageTexts {
    /** The title of the `arrow_back` icon. */
    const val BACK_TITLE = "返回"

    /** The titles of the two month icons; the title of a disabled `chevron_right` is not shown. */
    const val PREVIOUS_MONTH_TITLE = "上個月"
    const val NEXT_MONTH_TITLE = "下個月"

    const val ACCOUNT_KIND = "帳戶"
    const val CARD_KIND = "信用卡"

    /** The amount, the difference, or the date of a column that has none. */
    const val NO_VALUE = "-"

    const val STATUS_UNRECONCILED = "未對帳"
    const val STATUS_RECONCILED = "已對帳"

    const val EMPTY = "尚無可對帳的帳戶或信用卡"
    const val DIFFERENCE_TOO_LARGE_HINT = "差額過大，請以一般紀錄分次調整。"

    const val DIALOG_CANCEL = "取消"
    const val DIALOG_CONFIRM = "確認"

    const val INPUT_TITLE = "輸入實際金額"
    const val INPUT_PLACEHOLDER = "請輸入實際金額"
    const val INPUT_SAVE = "儲存"
    const val ADJUSTMENT_TITLE = "建立調整紀錄"
    const val CANCEL_TITLE = "取消對帳"

    /** The names of the actual amount (欄位名稱). */
    const val LABEL_ACCOUNT_BALANCE = "月底實際餘額"
    const val LABEL_CARD_STATEMENT = "帳單金額"
    const val LABEL_CARD_END_UNPAID = "月底未繳金額"

    const val INPUT_OUT_OF_RANGE_INTEGER = "金額需介於 -999,999,999 與 999,999,999 之間。"
    const val INPUT_OUT_OF_RANGE_DECIMAL = "金額需介於 -999,999,999.99 與 999,999,999.99 之間。"
    const val INPUT_NOT_INTEGER = "金額需為整數。"
    const val INPUT_TOO_MANY_DECIMALS = "金額至多兩位小數。"

    const val SAVE_FAILED = "儲存失敗，請重新操作。"
    const val CREATE_FAILED = "建立失敗，請重新操作。"
    const val CANCEL_FAILED = "取消對帳失敗，請重新操作。"

    fun fieldLabel(kind: ReconciliationAmountKind): String = when (kind) {
        ReconciliationAmountKind.ACCOUNT_BALANCE -> LABEL_ACCOUNT_BALANCE
        ReconciliationAmountKind.CARD_STATEMENT -> LABEL_CARD_STATEMENT
        ReconciliationAmountKind.CARD_END_UNPAID -> LABEL_CARD_END_UNPAID
    }

    /** `yyyy/MM`. */
    fun monthText(month: YearMonth): String = "${month.year.toString().padStart(4, '0')}/${month.month.toString().padStart(2, '0')}"

    // 輸入實際金額
    fun inputArchived(name: String): String = "輸入失敗，此對象($name)已封存。"

    fun saveArchived(name: String): String = "儲存失敗，此對象($name)已封存。"

    fun reconciled(name: String): String = "對帳成功，此對象($name)已對帳。"

    fun actualSaved(name: String): String = "儲存成功，此對象($name)的實際金額已儲存。"

    // 建立調整紀錄
    fun createArchived(name: String): String = "建立失敗，此對象($name)已封存。"

    fun createNoDifference(name: String): String = "建立失敗，此對象($name)已沒有差額。"

    fun createDifferenceChanged(name: String): String = "建立失敗，此對象($name)的差額已改變，請重新確認。"

    fun adjustmentCreated(name: String): String = "建立成功，此對象($name)的調整紀錄已建立，並已對帳。"

    // 取消對帳
    fun cancelArchived(name: String): String = "取消對帳失敗，此對象($name)已封存。"

    fun cancelNotReconciled(name: String): String = "取消對帳失敗，此對象($name)已是未對帳。"

    fun cancelDone(name: String): String = "取消成功，此對象($name)已改為未對帳。"

    /** The body of 建立調整紀錄 for an account; [typeText] is 收入 or 支出. */
    fun accountAdjustmentBody(name: String, typeText: String, amountText: String, dateText: String): String =
        "是否為帳戶($name)建立調整紀錄？將新增一筆${typeText}紀錄，金額 $amountText，日期 $dateText，分類為「對帳調整」。"

    /** The body of 建立調整紀錄 for a card; [typeText] is 刷卡支出 or 刷退. */
    fun cardAdjustmentBody(name: String, typeText: String, amountText: String, dateText: String): String =
        "是否為信用卡($name)建立調整紀錄？將新增一筆$typeText，金額 $amountText，日期 $dateText，分類為「對帳調整」，不計算回饋。"

    fun cancelBody(name: String, monthText: String): String =
        "是否取消此對象($name)在 $monthText 的對帳？取消後狀態改為未對帳，實際金額與對帳日期保留，已建立的調整紀錄不會刪除。"
}

/** The actions of a row. `edit` and `undo` are icons and [label] is their title; 建立調整紀錄 is a button with text. */
enum class ReconciliationAction(val label: String, val isIcon: Boolean) {
    EDIT("輸入實際金額", true),
    CREATE_ADJUSTMENT("建立調整紀錄", false),
    UNDO("取消對帳", true),
}

/**
 * One line of the table, with texts ready to show. [differenceWarning] is the warning style of a reconciled object whose difference
 * is not 0. [differenceHint] is set only for an unreconciled object whose difference is too large to adjust. [actions] are in display
 * order and are decided at the load.
 */
data class ReconciliationRowItem(
    val key: String,
    val target: ReconciliationTarget,
    val name: String,
    /** The full name, the tooltip of the name column; the column cuts a long name with an ellipsis. */
    val nameTooltip: String,
    /** The second line of the name column: 帳戶 or 信用卡. */
    val kindText: String,
    val compareDateText: String,
    val bookAmountText: String,
    val actualAmountText: String,
    val differenceText: String,
    val differenceWarning: Boolean,
    val differenceHint: String?,
    val statusText: String,
    val reconciled: Boolean,
    val reconcileDateText: String,
    val actions: List<ReconciliationAction>,
)

/** How the text of the actual amount is judged. */
internal sealed interface ActualAmountCheck {
    data class Valid(val minor: Long) : ActualAmountCheck

    data object Blank : ActualAmountCheck

    data class Invalid(val message: String) : ActualAmountCheck
}

/**
 * Checks the actual amount that the user typed, for an object whose amounts are in [currency] (TWD for a card): from -999,999,999 to
 * 999,999,999 whole units, with the two decimals of a decimal currency (.99 more). The format is checked before the range.
 */
internal fun checkActualAmountText(text: String, currency: Currency): ActualAmountCheck {
    val max = ReconciliationLimits.maxActual(currency)
    return when (val parsed = parseAmount(text, currency, -max, max)) {
        AmountParse.Blank -> ActualAmountCheck.Blank
        is AmountParse.Value -> ActualAmountCheck.Valid(parsed.minor)
        is AmountParse.Invalid -> ActualAmountCheck.Invalid(
            when (parsed.problem) {
                AmountProblem.NotInteger -> ReconciliationPageTexts.INPUT_NOT_INTEGER
                AmountProblem.TooManyDecimals -> ReconciliationPageTexts.INPUT_TOO_MANY_DECIMALS
                AmountProblem.OutOfRange ->
                    if (currency.isInteger) ReconciliationPageTexts.INPUT_OUT_OF_RANGE_INTEGER
                    else ReconciliationPageTexts.INPUT_OUT_OF_RANGE_DECIMAL
            },
        )
    }
}

/**
 * The input dialog (size S). [amountText] is the text of the field as typed. While [saving], a mask with a spinner covers the dialog
 * and both buttons take no tap. [message] is the failure of the last save that kept the dialog open.
 */
data class ReconciliationInputDialog(
    val target: ReconciliationTarget,
    val objectName: String,
    val month: YearMonth,
    val currency: Currency,
    val fieldLabel: String,
    /** `名稱（yyyy/MM）`. */
    val objectLine: String,
    /** `帳面金額（比對日 yyyy/MM/dd）`. */
    val bookLine: String,
    val amountText: String,
    val saving: Boolean,
    val message: UserMessage?,
) {
    val title: String get() = ReconciliationPageTexts.INPUT_TITLE
    val placeholder: String get() = ReconciliationPageTexts.INPUT_PLACEHOLDER
    val cancelLabel: String get() = ReconciliationPageTexts.DIALOG_CANCEL
    val saveLabel: String get() = ReconciliationPageTexts.INPUT_SAVE

    private val check: ActualAmountCheck get() = checkActualAmountText(amountText, currency)

    /** The validation message under the field; null for an empty field and for a valid text. */
    val error: String? get() = (check as? ActualAmountCheck.Invalid)?.message

    /** The amount in the smallest unit of the currency, or null while the field is empty or has a message. */
    val parsedAmount: Long? get() = (check as? ActualAmountCheck.Valid)?.minor

    /** 儲存 takes a tap only when the field holds a valid amount. */
    val canSave: Boolean get() = parsedAmount != null
    val saveLook: SaveButtonLook get() = saveButtonLook(canSave, saving)
    val buttonLook: DialogButtonLook get() = dialogButtonLook(saving)
}

/** The adjustment dialog (size S). [expectedDifference] is the difference that the body shows; the create succeeds only for it. */
data class ReconciliationAdjustmentDialog(
    val target: ReconciliationTarget,
    val objectName: String,
    val month: YearMonth,
    val expectedDifference: Long,
    val body: String,
    val saving: Boolean,
    val message: UserMessage?,
) {
    val title: String get() = ReconciliationPageTexts.ADJUSTMENT_TITLE
    val cancelLabel: String get() = ReconciliationPageTexts.DIALOG_CANCEL
    val confirmLabel: String get() = ReconciliationPageTexts.DIALOG_CONFIRM
    val buttonLook: DialogButtonLook get() = dialogButtonLook(saving)
}

/** The cancel dialog (size S). */
data class ReconciliationCancelDialog(
    val target: ReconciliationTarget,
    val objectName: String,
    val month: YearMonth,
    val saving: Boolean,
    val message: UserMessage?,
) {
    val title: String get() = ReconciliationPageTexts.CANCEL_TITLE
    val body: String get() = ReconciliationPageTexts.cancelBody(objectName, ReconciliationPageTexts.monthText(month))
    val cancelLabel: String get() = ReconciliationPageTexts.DIALOG_CANCEL
    val confirmLabel: String get() = ReconciliationPageTexts.DIALOG_CONFIRM
    val buttonLook: DialogButtonLook get() = dialogButtonLook(saving)
}

/**
 * What the page shows. While [loading], the table area shows a loading indicator and holds no row. [nextMonthTitle] is null while
 * `chevron_right` is disabled (the selected month is the current month): a disabled icon shows no title. [emptyText] is set only after a
 * successful load that found no object.
 */
data class ReconciliationPageState(
    val month: YearMonth,
    /** `yyyy/MM`. */
    val monthText: String,
    val previousMonthTitle: String,
    val nextMonthEnabled: Boolean,
    val nextMonthTitle: String?,
    val loading: Boolean,
    val rows: List<ReconciliationRowItem>,
    val emptyText: String?,
    val message: UserMessage?,
    val inputDialog: ReconciliationInputDialog?,
    val adjustmentDialog: ReconciliationAdjustmentDialog?,
    val cancelDialog: ReconciliationCancelDialog?,
)

/** What a successful read of a month gave. */
private data class ReconciliationContent(val month: YearMonth, val rows: List<ReconciliationRowItem>)

/** The row of an object as a tap reads it again. */
private sealed interface FreshRow {
    data class Found(val row: ReconciliationRow) : FreshRow

    /** The object is not listed any more: it was archived. */
    data object Archived : FreshRow

    /** The read failed; the page shows the query failure. */
    data object Failed : FreshRow
}

/**
 * Logic of the reconciliation page and its three dialogs (每月對帳.md, 每月對帳-對帳.md). It has no Android types.
 *
 * [open] enters the page, on the month before the month of today, and [load] reads it (call [load] off the main thread). A month
 * switch ([tapPreviousMonth], [tapNextMonth]) starts a read in the same way. Every other action reads again inside its own call, so the
 * state after it already shows the reloaded page. A tap that starts a write first calls its `begin` function (false: nothing may start,
 * for example a second tap while the first runs), so that the screen shows the mask before the write runs; then it calls the function
 * that does the write. The state decides every refusal: while the page loads, a dialog is open, or a write runs, no tap starts anything.
 * Call the `tap` and `begin` functions from one thread (the main thread of the screen).
 *
 * The three taps on a row (`edit`, 建立調整紀錄, `undo`) read the row again: the table shows the state of the last load, but the
 * checks of the scenarios and the numbers of the dialog are those of now. Their scenarios run from the top and the first match ends them.
 * A scenario that fails leaves the user on the page and reloads it. A failed write that the user can try again keeps the dialog open.
 */
class ReconciliationPageModel(
    private val service: ReconciliationService,
    private val today: () -> CalendarDate,
) {
    @Volatile private var pendingLoad = false

    /** The month that opens the page in this visit. A page that never loaded shows it again after a failed read. */
    private var visitMonth: YearMonth = defaultMonth()

    /** The last read of this visit that succeeded; a failed read shows it again. */
    private var lastContent: ReconciliationContent? = null

    /** The last posted message, shown or not: the serial of the next one counts on from it. */
    private var lastPosted: UserMessage? = null

    var state: ReconciliationPageState = enteredState(visitMonth)
        private set

    /** True while a read waits for [load]. */
    val needsLoad: Boolean get() = pendingLoad

    /**
     * True when a tap on a month icon, `edit`, 建立調整紀錄, or `undo` starts something: the page is loaded (a read that waits for [load]
     * is the loading state), no dialog is open, and no write runs (a write runs only inside an open dialog). A tap that finds it false
     * starts nothing and shows no message.
     */
    val acceptsTaps: Boolean
        get() = !(state.loading || state.inputDialog != null || state.adjustmentDialog != null || state.cancelDialog != null)

    /** Enters the page: loading, on the default month (the month before the month of today). Nothing of an earlier visit is kept. */
    fun open(): ReconciliationPageState {
        visitMonth = defaultMonth()
        lastContent = null
        pendingLoad = true
        state = enteredState(visitMonth)
        return state
    }

    /**
     * Reads the month of the page. A failed read shows the content of the last successful read of this visit with the query failure, and
     * the month of that content; with no earlier success it shows no row and the default month. Does nothing when no read waits.
     */
    fun load(): ReconciliationPageState {
        if (!pendingLoad) return state
        state = readInto(state, state.month, successMessage = null)
        pendingLoad = false
        return state
    }

    /**
     * The end of a catch-up that made records: a record of a recurring rule can change the amounts of the selected month and set a
     * reconciled month back to not reconciled, so the page reads that month again (call it off the main thread). The month stays, the
     * rows stay on the screen while the read runs, and no message is posted; a failed read keeps the rows of the last read with the
     * query failure. Refused (the state is returned as it is) while the page loads or a dialog is open: a dialog keeps its input, a
     * running save, cancel, or create is not disturbed. A refused reload is not lost: it waits ([takeWaitingReload]) until the running
     * action ends. A reload that reads takes a reload that waited.
     */
    fun reloadAfterCatchUp(): ReconciliationPageState {
        if (!acceptsTaps) {
            reloadWaiting = true
            return state
        }
        reloadWaiting = false
        reload(null, isError = false)
        return state
    }

    /** True while a reload was asked and is not read yet. One flag: many asks give one reload. */
    @Volatile private var reloadWaiting = false

    /**
     * A reload is asked while the screen runs a tap that reads first (the screen does not call the model while that read runs): it waits
     * until [takeWaitingReload].
     */
    fun askReload() {
        reloadWaiting = true
    }

    /**
     * The end of an action (a load, a tap, a write, a dialog that closes): true when a reload waits and the page takes taps now. The
     * reload is then taken, and the caller reads with [reloadAfterCatchUp]; false keeps it waiting.
     */
    fun takeWaitingReload(): Boolean {
        if (!reloadWaiting || !acceptsTaps) return false
        reloadWaiting = false
        return true
    }

    /** The tap on `arrow_back` or the system back key: the user returns to the home page, in every situation. */
    fun tapBack(): Boolean = true

    // --- the month switcher ---

    /** The tap on `chevron_left`: the page shows the month before the selected one, loading. Refused while a tap is refused. */
    fun tapPreviousMonth(): ReconciliationPageState = switchTo(state.month.previous())

    /** The tap on `chevron_right`: the next month, never after the current month. Refused while a tap is refused. */
    fun tapNextMonth(): ReconciliationPageState {
        if (!acceptsTaps || state.month >= today().yearMonth) return state
        return switchTo(state.month.next())
    }

    private fun switchTo(month: YearMonth): ReconciliationPageState {
        if (!acceptsTaps) return state
        pendingLoad = true
        state = withMonth(state, month).copy(loading = true, rows = emptyList(), emptyText = null, message = null)
        return state
    }

    // --- the taps on a row ---

    /** The tap on `edit`: the input dialog for an active object, or the error and a reload for an object that is archived now. */
    fun tapEdit(key: String): ReconciliationPageState {
        val item = itemOfTap(key) ?: return state
        when (val fresh = freshRowOf(item)) {
            FreshRow.Failed -> Unit
            FreshRow.Archived -> reload(ReconciliationPageTexts.inputArchived(item.name), isError = true)
            is FreshRow.Found -> state = state.copy(inputDialog = inputDialogOf(fresh.row), message = null)
        }
        return state
    }

    /**
     * The tap on 建立調整紀錄. The scenarios run from the top: the object is archived, the difference is 0 or there is no actual amount,
     * else the dialog opens with the difference of now.
     */
    fun tapCreateAdjustment(key: String): ReconciliationPageState {
        val item = itemOfTap(key) ?: return state
        when (val fresh = freshRowOf(item)) {
            FreshRow.Failed -> Unit
            FreshRow.Archived -> reload(ReconciliationPageTexts.createArchived(item.name), isError = true)
            is FreshRow.Found -> {
                val difference = fresh.row.difference
                if (difference == null || difference == 0L) {
                    reload(ReconciliationPageTexts.createNoDifference(fresh.row.name), isError = true)
                } else {
                    state = state.copy(adjustmentDialog = adjustmentDialogOf(fresh.row, difference), message = null)
                }
            }
        }
        return state
    }

    /**
     * The tap on `undo`. The scenarios run from the top: the object is archived, the month is not reconciled, else the dialog opens.
     */
    fun tapUndo(key: String): ReconciliationPageState {
        val item = itemOfTap(key) ?: return state
        when (val fresh = freshRowOf(item)) {
            FreshRow.Failed -> Unit
            FreshRow.Archived -> reload(ReconciliationPageTexts.cancelArchived(item.name), isError = true)
            is FreshRow.Found ->
                if (fresh.row.status != ReconciliationStatus.RECONCILED) {
                    reload(ReconciliationPageTexts.cancelNotReconciled(fresh.row.name), isError = true)
                } else {
                    state = state.copy(
                        cancelDialog = ReconciliationCancelDialog(
                            target = fresh.row.target,
                            objectName = fresh.row.name,
                            month = fresh.row.month,
                            saving = false,
                            message = null,
                        ),
                        message = null,
                    )
                }
        }
        return state
    }

    // --- the input dialog ---

    /** Types in the field. Does nothing while the save runs. */
    fun setActualText(text: String): ReconciliationPageState {
        val dialog = state.inputDialog ?: return state
        if (dialog.saving) return state
        state = state.copy(inputDialog = dialog.copy(amountText = text))
        return state
    }

    /** 取消: the dialog closes and the actual amount stays. Does nothing while the save runs. */
    fun dismissInput(): ReconciliationPageState {
        val dialog = state.inputDialog ?: return state
        if (dialog.saving) return state
        state = state.copy(inputDialog = null)
        return state
    }

    /**
     * The tap on 儲存: the mask covers the dialog until [save] ends. False when no dialog is open, the field is empty or has a message,
     * or a save already runs.
     */
    fun beginSave(): Boolean {
        val dialog = state.inputDialog ?: return false
        if (dialog.saving || !dialog.canSave) return false
        state = state.copy(inputDialog = dialog.copy(saving = true, message = null))
        return true
    }

    /**
     * Saves the actual amount. The scenarios run from the top: the object is archived (the dialog closes, the page reloads, the error),
     * the write fails (the dialog stays open with its input, the mask ends, and 儲存 can be tapped again), the difference is 0 (the
     * dialog closes, the month is reconciled, the page reloads, the reconciled message), else the amount is saved (the dialog closes,
     * the month stays unreconciled, the page reloads, the saved message). Does nothing when [beginSave] did not start a save.
     */
    fun save(): ReconciliationPageState {
        val dialog = state.inputDialog ?: return state
        if (!dialog.saving) return state
        val amount = dialog.parsedAmount ?: return keepInput(dialog, ReconciliationPageTexts.SAVE_FAILED)
        try {
            val row = service.saveActual(dialog.target, dialog.month, amount, today())
            reload(
                if (row.status == ReconciliationStatus.RECONCILED) ReconciliationPageTexts.reconciled(dialog.objectName)
                else ReconciliationPageTexts.actualSaved(dialog.objectName),
                isError = false,
            )
        } catch (e: DomainException) {
            if (isArchived(e.error)) {
                reload(ReconciliationPageTexts.saveArchived(dialog.objectName), isError = true)
            } else {
                keepInput(dialog, ReconciliationPageTexts.SAVE_FAILED)
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            keepInput(dialog, ReconciliationPageTexts.SAVE_FAILED)
        }
        return state
    }

    private fun keepInput(dialog: ReconciliationInputDialog, text: String): ReconciliationPageState {
        state = state.copy(inputDialog = dialog.copy(saving = false, message = post(text, isError = true)))
        return state
    }

    // --- the adjustment dialog ---

    /** 取消: the dialog closes and no record is created. Does nothing while the create runs. */
    fun dismissAdjustment(): ReconciliationPageState {
        val dialog = state.adjustmentDialog ?: return state
        if (dialog.saving) return state
        state = state.copy(adjustmentDialog = null)
        return state
    }

    /** The tap on 確認: the mask covers the dialog until [adjust] ends. False when no dialog is open or a create already runs. */
    fun beginAdjust(): Boolean {
        val dialog = state.adjustmentDialog ?: return false
        if (dialog.saving) return false
        state = state.copy(adjustmentDialog = dialog.copy(saving = true, message = null))
        return true
    }

    /**
     * Creates the adjustment record. The scenarios run from the top: the object is archived, the difference is not the one that the
     * dialog shows (also a month that is reconciled or whose difference is too large now: the dialog no longer holds), each closing
     * the dialog, reloading the page, and showing the error; the write fails (the dialog stays open, the mask ends, 確認 can be tapped
     * again); else the record is created, the month is reconciled, the dialog closes, the page reloads, and the created message shows.
     * Does nothing when [beginAdjust] did not start a create.
     */
    fun adjust(): ReconciliationPageState {
        val dialog = state.adjustmentDialog ?: return state
        if (!dialog.saving) return state
        try {
            service.createAdjustment(dialog.target, dialog.month, dialog.expectedDifference, today())
            reload(ReconciliationPageTexts.adjustmentCreated(dialog.objectName), isError = false)
        } catch (e: DomainException) {
            when {
                isArchived(e.error) -> reload(ReconciliationPageTexts.createArchived(dialog.objectName), isError = true)
                isDifferenceChanged(e.error) ->
                    reload(ReconciliationPageTexts.createDifferenceChanged(dialog.objectName), isError = true)
                else -> keepAdjustment(dialog)
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            keepAdjustment(dialog)
        }
        return state
    }

    private fun keepAdjustment(dialog: ReconciliationAdjustmentDialog) {
        state = state.copy(
            adjustmentDialog = dialog.copy(saving = false, message = post(ReconciliationPageTexts.CREATE_FAILED, isError = true)),
        )
    }

    // --- the cancel dialog ---

    /** 取消: the dialog closes and the status stays. Does nothing while the cancel runs. */
    fun dismissCancel(): ReconciliationPageState {
        val dialog = state.cancelDialog ?: return state
        if (dialog.saving) return state
        state = state.copy(cancelDialog = null)
        return state
    }

    /** The tap on 確認: the mask covers the dialog until [undo] ends. False when no dialog is open or a cancel already runs. */
    fun beginUndo(): Boolean {
        val dialog = state.cancelDialog ?: return false
        if (dialog.saving) return false
        state = state.copy(cancelDialog = dialog.copy(saving = true, message = null))
        return true
    }

    /**
     * Sets the month back to unreconciled. The scenarios run from the top: the object is archived, the month is not reconciled (the
     * dialog closes, the page reloads, the error), the write fails (the dialog stays open, the mask ends, 確認 can be tapped again),
     * else the month is unreconciled (the dialog closes, the page reloads, the success message). Does nothing when [beginUndo] did not
     * start a cancel.
     */
    fun undo(): ReconciliationPageState {
        val dialog = state.cancelDialog ?: return state
        if (!dialog.saving) return state
        try {
            service.cancel(dialog.target, dialog.month)
            reload(ReconciliationPageTexts.cancelDone(dialog.objectName), isError = false)
        } catch (e: DomainException) {
            when {
                isArchived(e.error) -> reload(ReconciliationPageTexts.cancelArchived(dialog.objectName), isError = true)
                e.error == DomainError.ReconciliationNotReconciled ->
                    reload(ReconciliationPageTexts.cancelNotReconciled(dialog.objectName), isError = true)
                else -> keepCancel(dialog)
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            keepCancel(dialog)
        }
        return state
    }

    private fun keepCancel(dialog: ReconciliationCancelDialog) {
        state = state.copy(cancelDialog = dialog.copy(saving = false, message = post(ReconciliationPageTexts.CANCEL_FAILED, isError = true)))
    }

    // --- the scenarios of the services ---

    private fun isArchived(error: DomainError): Boolean = error == DomainError.AccountArchived || error == DomainError.CardArchived

    /**
     * The difference that the dialog shows no longer holds: it is not the difference of now, or the month is reconciled, or the
     * difference is above 999,999,999 now. The page document names the first; the other two are the same case for the user.
     */
    private fun isDifferenceChanged(error: DomainError): Boolean =
        error == DomainError.ReconciliationDifferenceChanged ||
            error == DomainError.ReconciliationAlreadyReconciled ||
            error == DomainError.ReconciliationDifferenceTooLarge

    // --- reading ---

    /** The row that a tap names, or null when the tap is refused or the table holds no such row (the page then reads again). */
    private fun itemOfTap(key: String): ReconciliationRowItem? {
        if (!acceptsTaps) return null
        val item = state.rows.firstOrNull { it.key == key }
        if (item == null) {
            reload(null, isError = false)
            return null
        }
        return item
    }

    /** The row of the object of [item] as it is now. A failed read shows the query failure and stays on the page. */
    private fun freshRowOf(item: ReconciliationRowItem): FreshRow = try {
        service.rows(state.month).firstOrNull { it.target == item.target }?.let(FreshRow::Found) ?: FreshRow.Archived
    } catch (e: Exception) {
        rethrowCancellation(e)
        state = state.copy(message = post(QUERY_FAILED_MESSAGE, isError = true))
        FreshRow.Failed
    }

    /**
     * Closes the dialogs, reads the page again, and then shows [text] ([text] null shows none). A failed read leaves the rows of the last
     * successful read with the query failure.
     */
    private fun reload(text: String?, isError: Boolean) {
        val closed = state.copy(inputDialog = null, adjustmentDialog = null, cancelDialog = null, message = null)
        state = readInto(closed, closed.month, successMessage = text?.let { it to isError })
    }

    private fun readInto(base: ReconciliationPageState, month: YearMonth, successMessage: Pair<String, Boolean>?): ReconciliationPageState {
        val content = try {
            ReconciliationContent(month, service.rows(month).map(::itemOf))
        } catch (e: Exception) {
            rethrowCancellation(e)
            return readFailed(base)
        }
        lastContent = content
        return withMonth(base, month).copy(
            loading = false,
            rows = content.rows,
            emptyText = ReconciliationPageTexts.EMPTY.takeIf { content.rows.isEmpty() },
            message = successMessage?.let { (text, isError) -> post(text, isError) },
            inputDialog = null,
            adjustmentDialog = null,
            cancelDialog = null,
        )
    }

    /** The page after a failed read: the last successful content and its month, or no row and the month of the visit. */
    private fun readFailed(base: ReconciliationPageState): ReconciliationPageState {
        val shown = lastContent
        return withMonth(base, shown?.month ?: visitMonth).copy(
            loading = false,
            rows = shown?.rows.orEmpty(),
            emptyText = ReconciliationPageTexts.EMPTY.takeIf { shown != null && shown.rows.isEmpty() },
            message = post(QUERY_FAILED_MESSAGE, isError = true),
            inputDialog = null,
            adjustmentDialog = null,
            cancelDialog = null,
        )
    }

    // --- texts ---

    private fun itemOf(row: ReconciliationRow): ReconciliationRowItem {
        val currency = row.currency
        val difference = row.difference
        val reconciled = row.status == ReconciliationStatus.RECONCILED
        val tooLarge = !reconciled && row.differenceTooLargeToAdjust
        val hasDifference = difference != null && difference != 0L
        return ReconciliationRowItem(
            key = when (val target = row.target) {
                is ReconciliationTarget.OfAccount -> "account-${target.id}"
                is ReconciliationTarget.OfCard -> "card-${target.id}"
            },
            target = row.target,
            name = row.name,
            nameTooltip = row.name,
            kindText = if (row.target is ReconciliationTarget.OfAccount) ReconciliationPageTexts.ACCOUNT_KIND else ReconciliationPageTexts.CARD_KIND,
            compareDateText = formatDate(row.compareDate),
            bookAmountText = MoneyFormat.format(row.bookAmount, currency),
            actualAmountText = row.actualAmount?.let { MoneyFormat.format(it, currency) } ?: ReconciliationPageTexts.NO_VALUE,
            differenceText = difference?.let { MoneyFormat.format(it, currency) } ?: ReconciliationPageTexts.NO_VALUE,
            differenceWarning = reconciled && hasDifference,
            differenceHint = ReconciliationPageTexts.DIFFERENCE_TOO_LARGE_HINT.takeIf { tooLarge },
            statusText = if (reconciled) ReconciliationPageTexts.STATUS_RECONCILED else ReconciliationPageTexts.STATUS_UNRECONCILED,
            reconciled = reconciled,
            reconcileDateText = row.reconcileDate?.let(::formatDate) ?: ReconciliationPageTexts.NO_VALUE,
            actions = when {
                reconciled -> listOf(ReconciliationAction.UNDO)
                hasDifference && !tooLarge -> listOf(ReconciliationAction.EDIT, ReconciliationAction.CREATE_ADJUSTMENT)
                else -> listOf(ReconciliationAction.EDIT)
            },
        )
    }

    private fun inputDialogOf(row: ReconciliationRow): ReconciliationInputDialog = ReconciliationInputDialog(
        target = row.target,
        objectName = row.name,
        month = row.month,
        currency = row.currency,
        fieldLabel = ReconciliationPageTexts.fieldLabel(row.amountKind),
        objectLine = "${row.name}（${ReconciliationPageTexts.monthText(row.month)}）",
        bookLine = "${MoneyFormat.format(row.bookAmount, row.currency)}（比對日 ${formatDate(row.compareDate)}）",
        amountText = row.actualAmount?.let { MoneyFormat.plain(it, row.currency) }.orEmpty(),
        saving = false,
        message = null,
    )

    private fun adjustmentDialogOf(row: ReconciliationRow, difference: Long): ReconciliationAdjustmentDialog {
        val amountText = MoneyFormat.format(difference.absoluteValue, row.currency)
        val dateText = formatDate(row.compareDate)
        val body = if (row.target is ReconciliationTarget.OfAccount) {
            ReconciliationPageTexts.accountAdjustmentBody(row.name, if (difference > 0) "收入" else "支出", amountText, dateText)
        } else {
            ReconciliationPageTexts.cardAdjustmentBody(row.name, if (difference > 0) "刷卡支出" else "刷退", amountText, dateText)
        }
        return ReconciliationAdjustmentDialog(
            target = row.target,
            objectName = row.name,
            month = row.month,
            expectedDifference = difference,
            body = body,
            saving = false,
            message = null,
        )
    }

    private fun post(text: String, isError: Boolean): UserMessage {
        val posted = nextMessage(lastPosted, text, isError)
        lastPosted = posted
        return posted
    }

    private fun defaultMonth(): YearMonth = today().yearMonth.previous()

    /** [base] on [month], with the switcher of that month: `chevron_right` is on only before the month of today. */
    private fun withMonth(base: ReconciliationPageState, month: YearMonth): ReconciliationPageState {
        val nextEnabled = month < today().yearMonth
        return base.copy(
            month = month,
            monthText = ReconciliationPageTexts.monthText(month),
            nextMonthEnabled = nextEnabled,
            nextMonthTitle = ReconciliationPageTexts.NEXT_MONTH_TITLE.takeIf { nextEnabled },
        )
    }

    private fun enteredState(month: YearMonth): ReconciliationPageState = withMonth(
        ReconciliationPageState(
            month = month,
            monthText = "",
            previousMonthTitle = ReconciliationPageTexts.PREVIOUS_MONTH_TITLE,
            nextMonthEnabled = false,
            nextMonthTitle = null,
            loading = true,
            rows = emptyList(),
            emptyText = null,
            message = null,
            inputDialog = null,
            adjustmentDialog = null,
            cancelDialog = null,
        ),
        month,
    )
}
