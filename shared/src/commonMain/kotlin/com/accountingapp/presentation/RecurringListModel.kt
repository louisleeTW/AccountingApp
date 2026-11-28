package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.recurring.RecurringStats
import com.accountingapp.domain.recurring.RecurringStatsEntry
import com.accountingapp.domain.recurring.RecurringStatsKind
import com.accountingapp.domain.recurring.RuleBlocker
import com.accountingapp.domain.transaction.TransactionType
import kotlin.concurrent.Volatile

/** The action icons of a row, in display order. [label] is the tooltip. */
enum class RecurringAction(val label: String) {
    EDIT("編輯"),
    PAUSE("暫停"),
    RESUME("恢復"),
    DELETE("刪除"),
}

/** One rule of the list, with texts ready to show. */
data class RecurringRowItem(
    val id: String,
    /** For the colour of the amount: expense, income, or transfer. */
    val type: TransactionType,
    val typeText: String,
    /**
     * `NT$ 12,000` for TWD, the code and the amount for a foreign currency (`USD 1,234.56`, `JPY 12,000`), and
     * `NT$ 3,200 → USD 100.00` (amount out → amount in) for a transfer between a TWD account and a foreign account. A rule
     * with a card shows its consumption currency.
     */
    val amountText: String,
    /** The account name; a transfer shows `source → target`; a rule with a card adds `（card name）`. The full text is the tooltip. */
    val accountText: String,
    /** The category name, `-` for a transfer. */
    val categoryText: String,
    /** 每日, 每週, 每月, 每年, or `每 30 天` for the cycle 每 N 天. */
    val periodText: String,
    val startDateText: String,
    val stateText: String,
    /** The note on one line (line breaks become spaces); `-` when the rule has none. The column cuts a long note with an ellipsis. */
    val noteText: String,
    /** The full note, the tooltip of the column; `-` when the rule has none. */
    val noteTooltip: String,
    /** The reasons why the rule generates no record, one per line; empty when there is none. */
    val reasons: List<String>,
    val actions: List<RecurringAction>,
) {
    /** The lines of the 說明 column: the reasons, or `-` when there is none. */
    val reasonLines: List<String> get() = reasons.ifEmpty { listOf("-") }

    /** The tooltip of the amount: the full amount, which the column cuts with an ellipsis when it is too long. */
    val amountTooltip: String get() = amountText

    /** True when the 說明 column shows reasons (warning colour), false for the `-`. */
    val hasReasons: Boolean get() = reasons.isNotEmpty()
}

/**
 * The delete dialog (size S). While [saving], a mask with a spinner covers it and its buttons are off. [error] is the
 * failure text of a delete that could not write (frame 40:812); it shows inside the dialog only, not as a page message.
 */
data class RecurringDeleteDialog(val ruleId: String, val saving: Boolean, val error: String? = null) {
    val title: String get() = "刪除"
    val body: String get() = "是否確認刪除此週期紀錄規則？已產生的紀錄會保留。"
    val cancelLabel: String get() = "取消"
    val confirmLabel: String get() = "確認"
}

/**
 * What the list page shows. While [loading], the table area shows a loading indicator. [busy] is the mask over the
 * list during pause, resume, and the reload after an action. [emptyText] is set only after a successful load that
 * found no rule. [message] is shown once, as a success or an error. [stats] holds the totals and the chart figures of the page
 * (no counted rule gives [RecurringStats.Empty]); it is null while the page loads and after a failed first read, where the totals
 * and the charts stay blank.
 */
data class RecurringListState(
    val loading: Boolean,
    val busy: Boolean,
    val rows: List<RecurringRowItem>,
    val emptyText: String?,
    val message: ActionOutcome?,
    val deleteDialog: RecurringDeleteDialog?,
    val stats: RecurringStats? = null,
) {
    /** The page with every mask off and the content unchanged, for an error that the model did not catch. */
    fun stopLoading(): RecurringListState = copy(loading = false, busy = false)

    companion object {
        /** The page when it is entered: the table area shows the loading indicator. */
        val Initial = RecurringListState(
            loading = true,
            busy = false,
            rows = emptyList(),
            emptyText = null,
            message = null,
            deleteDialog = null,
        )
    }
}

sealed class RecurringEditResult {
    /** The rule exists: open the form in edit mode for [ruleId]. */
    data class Open(val ruleId: String) : RecurringEditResult()

    /** The list stays and reloads (call [RecurringListModel.load]); [message] shows as an error after the reload. */
    data class Rejected(val message: String) : RecurringEditResult()

    /** The page does not take a tap now (a mask is on, the dialog is open, or a read is waiting): nothing starts. */
    data object Ignored : RecurringEditResult()
}

/**
 * The last list that a query read. The app keeps one for its whole run, so that a failed query on a later visit of
 * the page can show the rows of the last successful query.
 */
class RecurringListMemory {
    internal var content: RecurringListState? = null
}

/**
 * Screen logic of the recurring rule list and its delete dialog. It has no Android types and does no waiting by
 * itself: [open] and every action that needs a new read set [needsLoad], and the caller then calls [load] (on the IO
 * thread). Pause, resume, and delete run through [beginAction] / [beginDelete] first, so that the screen shows its
 * mask before the write starts and a second tap does nothing.
 */
class RecurringListModel(
    private val rules: RecurringService,
    private val accounts: AccountService,
    private val categories: CategoryService,
    private val today: () -> CalendarDate,
    private val memory: RecurringListMemory = RecurringListMemory(),
    /** The cards of the card rules (their names in 帳戶 and 說明). Null: a list of an earlier stage, which shows no card name. */
    private val cards: CardService? = null,
) {
    // Read by the main thread (taps) while the IO thread runs load().
    @Volatile private var pendingLoad = false
    private var pendingMessage: ActionOutcome? = null

    var state: RecurringListState = RecurringListState.Initial
        private set

    /** True while a read of the rules is waiting for [load]. */
    val needsLoad: Boolean get() = pendingLoad

    /**
     * True when a tap on edit, delete, pause, or resume starts something. False while a mask is on, the delete dialog
     * is open, or a read of the rules waits for [load] or runs inside it: such a tap starts nothing and shows no
     * message.
     */
    val acceptsTaps: Boolean get() = !(state.busy || state.loading || state.deleteDialog != null || pendingLoad)

    /** Enter the page: loading. The content of the last successful read stays in the memory for a failed read. */
    fun open(): RecurringListState {
        pendingLoad = true
        pendingMessage = null
        state = RecurringListState.Initial
        return state
    }

    /**
     * Reads the rules. On failure it shows the content of the last successful read (of this visit or an earlier one),
     * or no rows when nothing loaded before, and shows the query failure. Does nothing when no read is waiting.
     */
    fun load(): RecurringListState {
        if (!pendingLoad) return state
        val message = pendingMessage
        pendingMessage = null
        state = try {
            val list = rules.list()
            val rows = list.map(::item)
            RecurringListState(
                loading = false,
                busy = false,
                rows = rows,
                emptyText = EMPTY.takeIf { rows.isEmpty() },
                message = message,
                deleteDialog = null,
                stats = RecurringStats.of(list.mapNotNull(::statsEntry)),
            ).also { memory.content = it.copy(message = null) }
        } catch (e: Exception) {
            rethrowCancellation(e)
            val failure = ActionOutcome.Failure(QUERY_FAILURE)
            memory.content?.copy(message = failure)
                ?: RecurringListState.Initial.copy(loading = false, message = failure)
        }
        // The read is over: taps are accepted again.
        pendingLoad = false
        return state
    }

    /**
     * A catch-up generated records: the rows show data that the run may have changed, so the list reads again (call
     * [load]) and keeps its rows meanwhile. Returns null and starts nothing while the delete dialog is open (it keeps
     * its input), an action runs, or a read already waits (it reads after the catch-up).
     */
    fun reloadAfterCatchUp(): RecurringListState? {
        if (!acceptsTaps) return null
        pendingLoad = true
        pendingMessage = null
        return state
    }

    /**
     * The click on `edit`: the form opens when the rule exists, else the list reloads with the error. The result is
     * [RecurringEditResult.Ignored] when the page does not take a tap ([acceptsTaps]).
     */
    fun tapEdit(id: String): RecurringEditResult {
        if (!acceptsTaps) return RecurringEditResult.Ignored
        val message = try {
            if (rules.get(id) != null) return RecurringEditResult.Open(id)
            "編輯失敗，此週期紀錄規則已不存在。"
        } catch (e: Exception) {
            rethrowCancellation(e)
            QUERY_FAILURE
        }
        reload(ActionOutcome.Failure(message))
        return RecurringEditResult.Rejected(message)
    }

    /**
     * The click on `pause` or `play_arrow`: the mask covers the list until [load] ends. False when the page does not
     * take a tap ([acceptsTaps]), so a second click does nothing.
     */
    fun beginAction(): Boolean {
        if (!acceptsTaps) return false
        state = state.copy(busy = true, message = null)
        return true
    }

    fun pause(id: String): RecurringListState = change(
        id = id,
        verb = "暫停",
        write = { rules.pause(id) },
        success = "暫停成功，此週期紀錄規則已暫停。",
        stateErrors = mapOf(DomainError.RecurringRuleAlreadyPaused to "暫停失敗，此週期紀錄規則已暫停。"),
    )

    /** Resumes the rule. It generates no record; the due date of today waits for the next catch-up. */
    fun resume(id: String): RecurringListState = change(
        id = id,
        verb = "恢復",
        write = { rules.resume(id, today()) },
        success = "恢復成功，此週期紀錄規則已恢復。",
        stateErrors = mapOf(DomainError.RecurringRuleAlreadyActive to "恢復失敗，此週期紀錄規則已是啟用中。"),
    )

    /**
     * The click on `delete`: the dialog opens when the rule exists, else the list reloads with the error. The page
     * stays as it is when it does not take a tap ([acceptsTaps]).
     */
    fun tapDelete(id: String): RecurringListState {
        if (!acceptsTaps) return state
        val message = try {
            if (rules.get(id) != null) {
                state = state.copy(deleteDialog = RecurringDeleteDialog(id, saving = false), message = null)
                return state
            }
            "刪除失敗，此週期紀錄規則已不存在。"
        } catch (e: Exception) {
            rethrowCancellation(e)
            QUERY_FAILURE
        }
        reload(ActionOutcome.Failure(message))
        return state
    }

    /** 取消: the dialog closes and the rule stays. Does nothing while the delete runs. */
    fun cancelDelete(): RecurringListState {
        val dialog = state.deleteDialog ?: return state
        if (dialog.saving) return state
        state = state.copy(deleteDialog = null)
        return state
    }

    /** The click on 確認: the mask covers the dialog until [confirmDelete] ends. False when a delete already runs. */
    fun beginDelete(): Boolean {
        val dialog = state.deleteDialog ?: return false
        if (dialog.saving) return false
        state = state.copy(deleteDialog = dialog.copy(saving = true, error = null), message = null)
        return true
    }

    /**
     * Deletes the rule. A missing rule or a deleted one closes the dialog and reloads the list (call [load]); a write
     * failure keeps the dialog open without the mask and shows the error inside the dialog.
     */
    fun confirmDelete(): RecurringListState {
        val dialog = state.deleteDialog ?: return state
        try {
            rules.delete(dialog.ruleId)
            reload(ActionOutcome.Success("刪除成功，此週期紀錄規則已被刪除。"))
        } catch (e: DomainException) {
            if (e.error == DomainError.RecurringRuleNotFound) {
                reload(ActionOutcome.Failure("刪除失敗，此週期紀錄規則已不存在。"))
            } else {
                deleteFailed()
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            deleteFailed()
        }
        return state
    }

    /** A delete that the model did not catch (the database cannot open): the mask ends, the dialog stays with the error. */
    fun abortDelete(): RecurringListState {
        deleteFailed()
        return state
    }

    /** An action that the model did not catch (the database cannot open): the mask ends and the error shows. */
    fun abortAction(verb: String): RecurringListState {
        state = state.copy(busy = false, message = ActionOutcome.Failure("${verb}失敗，請重新操作。"))
        return state
    }

    private fun change(
        id: String,
        verb: String,
        write: () -> Unit,
        success: String,
        stateErrors: Map<DomainError, String>,
    ): RecurringListState {
        try {
            write()
            reload(ActionOutcome.Success(success))
        } catch (e: DomainException) {
            val message = when (e.error) {
                DomainError.RecurringRuleNotFound -> "${verb}失敗，此週期紀錄規則已不存在。"
                else -> stateErrors[e.error]
            }
            if (message != null) reload(ActionOutcome.Failure(message)) else writeFailed(verb)
        } catch (e: Exception) {
            rethrowCancellation(e)
            writeFailed(verb)
        }
        return state
    }

    private fun writeFailed(verb: String) {
        state = state.copy(busy = false, message = ActionOutcome.Failure("${verb}失敗，請重新操作。"))
    }

    private fun deleteFailed() {
        state = state.copy(
            deleteDialog = state.deleteDialog?.copy(saving = false, error = DELETE_FAILURE),
            message = null,
        )
    }

    /** The list reads again (call [load]) and then shows [message]. The dialog closes. */
    private fun reload(message: ActionOutcome) {
        pendingLoad = true
        pendingMessage = message
        state = state.copy(deleteDialog = null, message = null)
    }

    private fun item(rule: RecurringRule): RecurringRowItem {
        val account = accountName(rule.accountId)
        val paused = rule.state == RecurringState.PAUSED
        return RecurringRowItem(
            id = rule.id,
            type = rule.type,
            typeText = when (rule.type) {
                TransactionType.EXPENSE -> "支出"
                TransactionType.INCOME -> "收入"
                TransactionType.TRANSFER -> "轉帳"
            },
            amountText = amountText(rule),
            accountText = rule.toAccountId?.let { "$account → ${accountName(it)}" }
                ?: rule.cardId?.let { "$account（${cardName(it)}）" }
                ?: account,
            categoryText = categoryTextOf(rule),
            periodText = when (rule.period) {
                RecurringPeriod.DAILY -> "每日"
                RecurringPeriod.WEEKLY -> "每週"
                RecurringPeriod.MONTHLY -> "每月"
                RecurringPeriod.YEARLY -> "每年"
                RecurringPeriod.EVERY_N_DAYS -> "每 ${rule.intervalDays} 天"
            },
            startDateText = formatDate(rule.startDate),
            stateText = if (paused) "暫停中" else "啟用中",
            noteText = if (rule.note.isBlank()) NO_NOTE else noteLineOf(rule),
            noteTooltip = if (rule.note.isBlank()) NO_NOTE else rule.note,
            reasons = rules.blockers(rule).map {
                when (it) {
                    is RuleBlocker.ArchivedAccount -> "帳戶「${accountName(it.accountId)}」已封存，暫不產生紀錄"
                    is RuleBlocker.DisabledCategory -> "分類「${categoryName(it.categoryId)}」已停用，暫不產生紀錄"
                    is RuleBlocker.ArchivedCard -> "信用卡「${cardName(it.cardId)}」已封存，暫不產生紀錄"
                }
            },
            actions = listOf(
                RecurringAction.EDIT,
                if (paused) RecurringAction.RESUME else RecurringAction.PAUSE,
                RecurringAction.DELETE,
            ),
        )
    }

    /**
     * The rule as a figure of the totals, or null when it does not count: a paused rule, a rule that cannot generate, and a transfer
     * rule without a fee. A transfer counts only with its fee, as an expense, in the currency of the source account.
     */
    private fun statsEntry(rule: RecurringRule): RecurringStatsEntry? {
        if (rule.state != RecurringState.ACTIVE || rules.blockers(rule).isNotEmpty()) return null
        val note = rule.note.takeIf { it.isNotBlank() }?.let { "（${noteLineOf(rule)}）" } ?: ""
        val (kind, amount, currency, name) = when (rule.type) {
            TransactionType.INCOME ->
                StatsFigure(RecurringStatsKind.INCOME, rule.amount, amountCurrencyOf(rule), categoryTextOf(rule))
            TransactionType.EXPENSE ->
                StatsFigure(RecurringStatsKind.EXPENSE, rule.amount, amountCurrencyOf(rule), categoryTextOf(rule))
            TransactionType.TRANSFER -> {
                if (rule.fee <= 0) return null
                StatsFigure(RecurringStatsKind.EXPENSE, rule.fee, currencyOf(rule.accountId), FEE_NAME)
            }
        }
        return RecurringStatsEntry(kind, amount, currency, rule.rate, rule.period, rule.intervalDays, name + note)
    }

    private data class StatsFigure(val kind: RecurringStatsKind, val amount: Long, val currency: Currency, val name: String)

    private fun accountName(id: String): String = accounts.get(id)?.name ?: "-"

    /** An account that cannot be read counts as TWD, the currency of every rule before stage 3. */
    private fun currencyOf(id: String?): Currency = id?.let { accounts.get(it)?.currency } ?: Currency.TWD

    private fun cardName(id: String): String = cards?.get(id)?.name ?: "-"

    /**
     * The amount of the rule in the currency of its account, or in the consumption currency of a rule with a card; a rule with
     * an amount in shows `amount out → amount in`.
     */
    private fun amountText(rule: RecurringRule): String {
        val out = MoneyFormat.format(rule.amount, amountCurrencyOf(rule))
        val amountIn = rule.amountIn ?: return out
        return "$out → ${MoneyFormat.format(amountIn, currencyOf(rule.toAccountId))}"
    }

    private fun categoryName(id: String): String = categories.get(id)?.name ?: "-"

    /** The category of the rule as the page shows it; `-` when the rule has none. */
    private fun categoryTextOf(rule: RecurringRule): String = rule.categoryId?.let(::categoryName) ?: "-"

    /** The note of the rule on one line: each line break is a space. */
    private fun noteLineOf(rule: RecurringRule): String = rule.note.replace(LINE_BREAK, " ")

    /** The currency of `rule.amount`: the consumption currency of a rule with a card, else the currency of its account. */
    private fun amountCurrencyOf(rule: RecurringRule): Currency =
        if (rule.cardId != null) rule.consumptionCurrency else currencyOf(rule.accountId)

    companion object {
        const val QUERY_FAILURE = "查詢失敗，請重新操作。"
        private const val DELETE_FAILURE = "刪除失敗，請重新操作。"
        private const val EMPTY = "尚無週期紀錄"
        private const val NO_NOTE = "-"
        private const val FEE_NAME = "手續費"
        private val LINE_BREAK = Regex("\\r\\n|\\r|\\n")
    }
}
