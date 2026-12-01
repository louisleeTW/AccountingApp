package com.accountingapp.presentation

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.budget.BudgetKind
import com.accountingapp.domain.budget.BudgetRow
import com.accountingapp.domain.budget.BudgetService
import com.accountingapp.domain.budget.BudgetTarget

/** One row of the budget page, with texts ready to show. [remainingText] is `-` for no limit, `超支 n` when overspent. */
data class BudgetRowItem(
    val id: String,
    val name: String,
    val budgetText: String,
    val usedText: String,
    val remainingText: String,
    /** True when the used amount is above the budget: the remaining cell shows the warning style. */
    val overspent: Boolean,
    /** The used share of the budget for the progress bar, from 0 to 1 (full when overspent); null when there is no limit. */
    val progress: Float?,
)

/**
 * What the budget page shows. While [loading], the rows are empty and the page shows a loading indicator in both areas.
 * [accountsEmptyText] and [categoriesEmptyText] are set only after a successful load that found no row.
 */
data class BudgetPageState(
    val month: YearMonth,
    val loading: Boolean,
    val accounts: List<BudgetRowItem>,
    val categories: List<BudgetRowItem>,
    val accountsEmptyText: String?,
    val categoriesEmptyText: String?,
    val message: ActionOutcome?,
) {
    /** The month in the switcher, `yyyy/MM`. */
    val monthText: String get() = month.text()

    /** The page with the loading mask off and the content unchanged, for an error that the model did not catch. */
    fun stopLoading(): BudgetPageState = copy(loading = false)
}

/** The set budget dialog for one target and one month. */
data class BudgetDialog(
    val target: BudgetTarget,
    val month: YearMonth,
    val name: String,
    /** The amount in effect as the field's text; empty when there is no limit, so the user types a new amount. */
    val amountText: String,
    /** The amount in effect as the specification shows it: thousands separators, or `-` for no limit. */
    val defaultText: String,
) {
    val title: String get() = "設定預算"

    /** `名稱（yyyy/MM）`. */
    val subjectText: String
        get() = "$name（${month.text()}）"

    val scopeNote: String get() = "此變更也會套用到之後沒有自己金額的月份"

    /** True when the target has no budget in effect (frame 分類不設限). */
    val hasNoBudget: Boolean get() = defaultText == NO_LIMIT_DISPLAY
}

/**
 * What the set budget dialog shows: the target, the amount field's [text], and whether a save is running.
 * [text] is what the user typed (or the amount in effect at open), so the amount rule checks only it. The `-` of a
 * target with no budget is not text: it is [displayText], a display of the empty value.
 */
data class BudgetDialogState(
    val dialog: BudgetDialog,
    val text: String,
    /** True from the click on 儲存 or 不設限 until the write ends: the dialog shows the saving mask and every control is off. */
    val saving: Boolean,
    /** False at open, true after the first [BudgetPageModel.editAmount]. */
    val edited: Boolean = false,
) {
    /** What the field displays: `-` for the untouched empty field of a target with no budget (with or without focus), else [text]. */
    val displayText: String get() = if (!edited && dialog.hasNoBudget && text.isEmpty()) NO_LIMIT_DISPLAY else text

    /** The display that replaces the empty field value: [displayText] while [text] is empty and the display is not empty, else null. */
    val emptyDisplay: String? get() = displayText.takeIf { text.isEmpty() && it.isNotEmpty() }

    /** The placeholder of the empty field. */
    val placeholder: String get() = "請輸入預算金額"

    /** The red-box message of the field; null when it is empty or valid. */
    val error: String? get() = budgetAmountError(text)

    /** 儲存 is on only when the amount is valid and no save runs. */
    val canSave: Boolean get() = !saving && canSaveBudget(text)

    /** 儲存 keeps its normal colours while the save runs, and takes no tap. */
    val saveButton: SaveButtonLook get() = saveButtonLook(canSaveBudget(text), saving)
}

sealed class BudgetTapResult {
    data class OpenDialog(val dialog: BudgetDialog) : BudgetTapResult()

    /** The row cannot be set. The page reloads (call [BudgetPageModel.load]) and then shows [message] as an error. */
    data class Rejected(val message: String) : BudgetTapResult()
}

sealed class BudgetSaveResult {
    /** The dialog closes and the page reloads (call [BudgetPageModel.load]); [outcome] shows after the reload. */
    data class Closed(val outcome: ActionOutcome) : BudgetSaveResult()

    /** The write failed: the dialog stays open with its input and shows [message] as an error. */
    data class StayOpen(val message: String) : BudgetSaveResult()

    /** The amount text is not valid. The dialog keeps Save disabled, so the user cannot reach this. */
    data class FieldError(val message: String) : BudgetSaveResult()
}

sealed class BudgetAmountInput {
    data object Empty : BudgetAmountInput()
    data object Invalid : BudgetAmountInput()
    data class Valid(val amount: Long) : BudgetAmountInput()
}

private fun YearMonth.text() = "${year.toString().padStart(4, '0')}/${month.toString().padStart(2, '0')}"

private const val NO_LIMIT_DISPLAY = "-"
private const val BUDGET_AMOUNT_ERROR = "預算金額須為 1 至 999,999,999 的整數。"
private val digitsOnly = Regex("""\d+""")

/** The amount field of the dialog: blank is empty; anything but an integer from 1 to 999,999,999 is invalid. */
fun parseBudgetAmount(text: String): BudgetAmountInput {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return BudgetAmountInput.Empty
    if (!digitsOnly.matches(trimmed)) return BudgetAmountInput.Invalid
    val amount = trimmed.toLongOrNull() ?: return BudgetAmountInput.Invalid
    return if (amount in 1..Amounts.MAX_INPUT) BudgetAmountInput.Valid(amount) else BudgetAmountInput.Invalid
}

/** The red-box message of the amount field; null when the field is empty or valid. */
fun budgetAmountError(text: String): String? =
    if (parseBudgetAmount(text) == BudgetAmountInput.Invalid) BUDGET_AMOUNT_ERROR else null

/** Save is disabled, with no message, when the amount is empty or invalid. */
fun canSaveBudget(text: String): Boolean = parseBudgetAmount(text) is BudgetAmountInput.Valid

/**
 * Screen logic of the budget page and its set budget dialog. It has no Android types and does no waiting by itself:
 * [open], [previousMonth], [nextMonth], and a rejected tap or a closed dialog set [state] to loading, and the caller
 * then calls [load] (on the IO thread) to get the content.
 */
class BudgetPageModel(
    private val budgets: BudgetService,
    private val today: () -> CalendarDate,
) {
    private var settledMonth: YearMonth = currentMonth()
    private var pendingMonth: YearMonth? = settledMonth
    private var pendingMessage: ActionOutcome? = null
    private var lastContent: BudgetPageState? = null
    private var catchUpPending = false
    private var reloadWaiting = false

    /** Starts as loading the current month, so a new model is ready for its first [load]. */
    var state: BudgetPageState = loadingState(settledMonth)
        private set

    /** The open set budget dialog; null when none is open. */
    var dialogState: BudgetDialogState? = null
        private set

    /** Enter the page: the current month by the device date, loading, with no earlier content. */
    fun open(): BudgetPageState {
        settledMonth = currentMonth()
        lastContent = null
        return startLoad(settledMonth, message = null)
    }

    /**
     * The catch-up of recurring records generated records, so the used amounts of the month in view may have changed:
     * the page loads again (call [load]). A set budget dialog keeps its input, so nothing reloads while it is open: the
     * model remembers the catch-up, and [cancelDialog] returns the loading state when the dialog closes. Nothing reloads
     * while a load is waiting (it reads after the catch-up). Returns null when nothing reloads now.
     */
    fun reloadAfterCatchUp(): BudgetPageState? {
        if (pendingMonth != null) return null
        if (dialogState != null) {
            catchUpPending = true
            return null
        }
        return startLoad(state.month, message = null)
    }

    /**
     * A catch-up reload came while an action of the page runs (a tap, a month switch, an earlier reload): the screen starts no
     * second action, so the model remembers the reload until [takeWaitingReload].
     */
    fun askReload() {
        reloadWaiting = true
    }

    /**
     * True once when a reload was asked by [askReload]: the action ended, and the screen calls [reloadAfterCatchUp] now. Many
     * asks give one reload.
     */
    fun takeWaitingReload(): Boolean = reloadWaiting.also { reloadWaiting = false }

    fun previousMonth(): BudgetPageState = startLoad(state.month.previous(), message = null)

    fun nextMonth(): BudgetPageState = startLoad(state.month.next(), message = null)

    /**
     * Reads the budgets of the month that is loading. On failure it keeps the earlier content and month, or, when
     * nothing loaded before, shows no rows in the current month. Does nothing when no load is waiting.
     */
    fun load(): BudgetPageState {
        val month = pendingMonth ?: return state
        val message = pendingMessage
        pendingMonth = null
        pendingMessage = null
        state = try {
            val rows = budgets.rows(month)
            val accounts = rows.accounts.map(::item)
            val categories = rows.categories.map(::item)
            BudgetPageState(
                month = month,
                loading = false,
                accounts = accounts,
                categories = categories,
                accountsEmptyText = NO_DATA.takeIf { accounts.isEmpty() },
                categoriesEmptyText = NO_DATA.takeIf { categories.isEmpty() },
                message = message,
            ).also {
                settledMonth = month
                lastContent = it.copy(message = null)
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            val failure = ActionOutcome.Failure(QUERY_FAILURE)
            lastContent?.copy(message = failure)
                ?: loadingState(settledMonth).copy(loading = false, message = failure)
        }
        return state
    }

    /**
     * The user typed [typed] in the amount field. The text is kept as typed: a `-` is an invalid amount, whatever
     * the target. Does nothing without an open dialog, or while a save runs.
     */
    fun editAmount(typed: String): BudgetDialogState? {
        val current = dialogState ?: return null
        if (current.saving) return current
        return current.copy(text = typed, edited = true).also { dialogState = it }
    }

    /**
     * 取消: the dialog closes; the budgets stay as they are. Returns the loading state (call [load]) when a catch-up
     * that generated records ended while the dialog was open, so the page shows the new used amounts; else null.
     */
    fun cancelDialog(): BudgetPageState? {
        dialogState = null
        return if (catchUpPending) startLoad(state.month, message = null) else null
    }

    /**
     * The click on 儲存 or 不設限: the dialog state is saving until [saveAmount] or [saveUnlimited] (or [abortSave])
     * ends. False when no dialog is open or a save already runs, so a second click does nothing.
     */
    fun beginSave(): Boolean {
        val current = dialogState ?: return false
        if (current.saving) return false
        dialogState = current.copy(saving = true)
        return true
    }

    /** A save failed outside the model (the database cannot open): saving ends, the input stays, the save failure shows. */
    fun abortSave(): BudgetSaveResult.StayOpen {
        dialogState = dialogState?.copy(saving = false)
        return BudgetSaveResult.StayOpen(SAVE_FAILURE)
    }

    fun tapAccount(id: String): BudgetTapResult = tap(BudgetTarget.account(id))

    fun tapCategory(id: String): BudgetTapResult = tap(BudgetTarget.category(id))

    fun saveAmount(dialog: BudgetDialog, amountText: String): BudgetSaveResult {
        // An invalid text goes to the service as 0, so the archived and disabled checks still come first.
        val amount = (parseBudgetAmount(amountText) as? BudgetAmountInput.Valid)?.amount ?: 0L
        return save(dialog) { budgets.setAmount(dialog.target, dialog.month, amount) }
    }

    fun saveUnlimited(dialog: BudgetDialog): BudgetSaveResult =
        save(dialog) { budgets.setUnlimited(dialog.target, dialog.month) }

    private fun tap(target: BudgetTarget): BudgetTapResult {
        val month = state.month
        return try {
            budgets.checkSettable(target)
            val name = budgets.nameOf(target) ?: return reject(month, SAVE_FAILURE)
            val amount = budgets.effectiveBudget(target, month)
            val dialog = BudgetDialog(
                target = target,
                month = month,
                name = name,
                amountText = amount?.toString() ?: "",
                defaultText = amount?.let(::grouped) ?: NO_LIMIT_DISPLAY,
            )
            dialogState = BudgetDialogState(dialog, dialog.amountText, saving = false)
            BudgetTapResult.OpenDialog(dialog)
        } catch (e: Exception) {
            rethrowCancellation(e)
            reject(month, stateMessage(target, e) ?: SAVE_FAILURE)
        }
    }

    private fun reject(month: YearMonth, message: String): BudgetTapResult {
        startLoad(month, ActionOutcome.Failure(message))
        return BudgetTapResult.Rejected(message)
    }

    private fun save(dialog: BudgetDialog, write: () -> Unit): BudgetSaveResult {
        val result = performSave(dialog, write)
        // Saving ends with every result; the dialog closes (see startLoad) or stays open with its input.
        dialogState = dialogState?.copy(saving = false)
        return result
    }

    private fun performSave(dialog: BudgetDialog, write: () -> Unit): BudgetSaveResult {
        val month = state.month
        return try {
            write()
            val name = nameOrNull(dialog.target) ?: dialog.name
            val outcome = ActionOutcome.Success("設定成功，此對象($name)的預算已更新。")
            startLoad(month, outcome)
            BudgetSaveResult.Closed(outcome)
        } catch (e: DomainException) {
            if (e.error == DomainError.BudgetAmountOutOfRange) return BudgetSaveResult.FieldError(BUDGET_AMOUNT_ERROR)
            val message = stateMessage(dialog.target, e) ?: return BudgetSaveResult.StayOpen(SAVE_FAILURE)
            val outcome = ActionOutcome.Failure(message)
            startLoad(month, outcome)
            BudgetSaveResult.Closed(outcome)
        } catch (e: Exception) {
            rethrowCancellation(e)
            BudgetSaveResult.StayOpen(SAVE_FAILURE)
        }
    }

    /** The message for an archived account or a disabled category; null for any other failure, also when the name cannot be read. */
    private fun stateMessage(target: BudgetTarget, error: Exception): String? {
        val domainError = (error as? DomainException)?.error
        if (domainError != DomainError.AccountArchived && domainError != DomainError.CategoryDisabled) return null
        val name = nameOrNull(target) ?: return null
        return when (domainError) {
            DomainError.AccountArchived -> "設定失敗，此帳戶($name)已封存。"
            else -> "設定失敗，此分類($name)已停用。"
        }
    }

    private fun nameOrNull(target: BudgetTarget): String? =
        try {
            budgets.nameOf(target)
        } catch (e: Exception) {
            rethrowCancellation(e)
            null
        }

    private fun startLoad(month: YearMonth, message: ActionOutcome?): BudgetPageState {
        catchUpPending = false
        pendingMonth = month
        pendingMessage = message
        dialogState = null
        state = loadingState(month)
        return state
    }

    private fun loadingState(month: YearMonth) = BudgetPageState(
        month = month,
        loading = true,
        accounts = emptyList(),
        categories = emptyList(),
        accountsEmptyText = null,
        categoriesEmptyText = null,
        message = null,
    )

    private fun currentMonth(): YearMonth = today().yearMonth

    private fun item(row: BudgetRow) = BudgetRowItem(
        id = row.targetId,
        name = row.name,
        budgetText = row.budget?.let(::grouped) ?: BudgetTexts.UNLIMITED,
        usedText = grouped(row.used),
        remainingText = when {
            row.remaining == null -> "-"
            row.overspent -> "超支 ${grouped(-row.remaining!!)}"
            else -> grouped(row.remaining!!)
        },
        overspent = row.overspent,
        progress = row.budget?.let { budget -> (row.used.toFloat() / budget.toFloat()).coerceIn(0f, 1f) },
    )

    private fun grouped(amount: Long) = TwdFormat.twd(amount).removePrefix("NT$ ")

    companion object {
        const val QUERY_FAILURE = "查詢失敗，請重新操作。"
        const val SAVE_FAILURE = "設定失敗，請重新操作。"
        private const val NO_DATA = "查無資料"
    }
}
