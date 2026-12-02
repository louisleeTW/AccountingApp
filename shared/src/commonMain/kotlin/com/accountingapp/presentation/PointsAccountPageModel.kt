package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.points.PointsBalance
import com.accountingapp.domain.points.PointsFormat
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.points.PointsService
import kotlin.concurrent.Volatile

/** The fixed texts of the points account page and its dialogs (帳戶管理-點數帳戶.md). */
object PointsPageTexts {
    const val BACK = "返回"

    /** The label of the balance card (frames 214:103, 214:236). */
    const val BALANCE_LABEL = "目前餘額"
    const val ADD = "增加"
    const val REDUCE = "減少"

    /** The columns of the table; the last one holds the icons `edit` and `delete`. */
    val COLUMNS = listOf("日期", "類型", "點數", "備註", "動作")
    const val EMPTY = "尚無點數紀錄。"
    const val INCREASE = "增加"
    const val DECREASE = "減少"

    /** The note that the table shows for a record that a credit card reward posted. */
    const val CARD_REWARD_NOTE = "信用卡回饋"

    /** The note of a record that has none. */
    const val NO_NOTE = "-"

    const val ADD_INCREASE_TITLE = "增加點數"
    const val ADD_DECREASE_TITLE = "減少點數"
    const val EDIT_INCREASE_TITLE = "編輯增加紀錄"
    const val EDIT_DECREASE_TITLE = "編輯減少紀錄"
    const val POINTS_LABEL = "點數 *"
    const val POINTS_PLACEHOLDER = "請輸入點數"
    const val DATE_LABEL = "日期 *"
    const val DATE_PLACEHOLDER = "yyyy/MM/dd"
    const val NOTE_LABEL = "備註"
    const val NOTE_PLACEHOLDER = "選填備註"
    const val CANCEL = "取消"
    const val SAVE = "儲存"
    const val POINTS_OUT_OF_RANGE = "點數需介於 1 與 999,999,999 之間。"
    const val POINTS_NOT_INTEGER = "點數需為整數。"
    const val NOTE_TOO_LONG = "備註不可超過 100 字。"

    const val DISCARD_TITLE = "捨棄變更"
    const val DISCARD_BODY = "尚有未儲存的變更，是否確認離開？"
    const val DISCARD_CANCEL = "取消"
    const val DISCARD_CONFIRM = "確認"

    const val DELETE_TITLE = "刪除"
    const val DELETE_BODY = "是否確認刪除此筆點數紀錄？刪除後無法復原，點數餘額將重新計算。"
    const val DELETE_CANCEL = "取消"
    const val DELETE_CONFIRM = "確認"

    const val ADD_SUCCESS = "新增成功，點數紀錄已建立。"
    const val SAVE_SUCCESS = "儲存成功，點數紀錄已更新。"
    const val DELETE_SUCCESS = "刪除成功，點數紀錄已被刪除。"
    const val SAVE_BELOW_ZERO = "儲存失敗，點數餘額不可低於 0。"
    const val SAVE_FAILED = "儲存失敗，請重新操作。"
    const val DELETE_BELOW_ZERO = "刪除失敗，點數餘額不可低於 0。"
    const val DELETE_FAILED = "刪除失敗，請重新操作。"
    const val ACCOUNT_NOT_FOUND = "查看失敗，此帳戶已不存在。"
    const val ACCOUNT_NOT_POINTS = "查看失敗，此帳戶不是點數帳戶。"

    /** `新增失敗，此帳戶(航空哩程)已封存。` for [verb] 新增, 編輯, 刪除 or 儲存. */
    fun archived(verb: String, accountName: String): String = "${verb}失敗，此帳戶($accountName)已封存。"

    /** `編輯失敗，此點數紀錄已不存在。` for [verb] 編輯, 刪除 or 儲存. */
    fun recordGone(verb: String): String = "${verb}失敗，此點數紀錄已不存在。"
}

/** The action icons of a row, in display order. [label] is the tooltip. */
enum class PointsRecordAction(val label: String) {
    EDIT("編輯"),
    DELETE("刪除"),
}

/** One record of the table, with texts ready to show. The full [noteTooltip] is the tooltip of the note. */
data class PointsRecordRow(
    val id: String,
    /** `yyyy/MM/dd`. */
    val dateText: String,
    /** 增加 or 減少; a card reward is 增加. */
    val typeText: String,
    /** For the colour of the points: an increase or a decrease. */
    val isIncrease: Boolean,
    /** `+#,##0 點` for an increase, `-#,##0 點` for a decrease (the unit of the account). */
    val pointsText: String,
    /** The note, `信用卡回饋` for a card reward, `-` when there is none. */
    val noteText: String,
    val noteTooltip: String,
    /** `edit` and `delete` of a manual record of an active account; none for a card reward or an archived account. */
    val actions: List<PointsRecordAction>,
) {
    /** The first line of the card: the date and the type with a dot between them, `2026/11/18 · 減少` (frame 214:103). */
    val titleText: String get() = "$dateText · $typeText"
}

/** What the user typed in the record dialog. */
data class PointsRecordInput(val pointsText: String, val date: CalendarDate, val note: String)

/**
 * The add and edit dialog of a points record (size M). Every field is a value, so a screen that holds this state in a
 * Compose state redraws after each edit. [recordId] is null when a record is added. While [saving], a mask with a spinner
 * covers the dialog. [message] is the failure of the last save; the dialog stays open with the [input] then.
 */
data class PointsRecordDialogState(
    val recordId: String?,
    val type: PointsRecordType,
    val unit: String,
    val input: PointsRecordInput,
    /** The values of the dialog when it opened: the defaults of an add, or the values of the record. */
    val initial: PointsRecordInput,
    val saving: Boolean,
    /** True while the discard dialog (捨棄變更) is open above this dialog. */
    val discardOpen: Boolean,
    val message: UserMessage?,
) {
    val isAdd: Boolean get() = recordId == null

    val title: String
        get() = when {
            isAdd && type == PointsRecordType.INCREASE -> PointsPageTexts.ADD_INCREASE_TITLE
            isAdd -> PointsPageTexts.ADD_DECREASE_TITLE
            type == PointsRecordType.INCREASE -> PointsPageTexts.EDIT_INCREASE_TITLE
            else -> PointsPageTexts.EDIT_DECREASE_TITLE
        }

    private val parsedPoints: ParsedRecordPoints get() = parseRecordPoints(input.pointsText)

    /** The message under the points field; empty text gives none (the save button is off instead). */
    val pointsError: String?
        get() = (parsedPoints as? ParsedRecordPoints.Error)?.message

    val noteError: String?
        get() = if (input.note.length > MAX_NOTE_LENGTH) PointsPageTexts.NOTE_TOO_LONG else null

    /** The fields are filled and show no message. */
    private val isValid: Boolean get() = parsedPoints is ParsedRecordPoints.Value && noteError == null

    /** 儲存 takes a tap: the points are filled, no field shows a message, and no save runs. */
    val canSave: Boolean get() = isValid && !saving && !discardOpen

    val saveLook: SaveButtonLook get() = saveButtonLook(isValid, saving)

    /** The disabled 儲存 shows no title (the document says so). */
    val saveTitle: String? get() = null

    /** 取消 and the close of the dialog take no tap while the save runs. */
    val canCancel: Boolean get() = !saving

    /** The points of the input; null while the text is empty or shows a message. */
    internal val points: Long? get() = (parsedPoints as? ParsedRecordPoints.Value)?.points

    internal val changed: Boolean get() = input != initial

    private companion object {
        const val MAX_NOTE_LENGTH = 100
    }
}

/**
 * The delete dialog (size S). While [saving], a mask with a spinner covers it and both buttons take no tap. [message] is the
 * failure of the last delete that kept the dialog open.
 */
data class PointsDeleteDialog(val recordId: String, val saving: Boolean, val message: UserMessage?) {
    val title: String get() = PointsPageTexts.DELETE_TITLE
    val body: String get() = PointsPageTexts.DELETE_BODY
    val cancelLabel: String get() = PointsPageTexts.DELETE_CANCEL
    val confirmLabel: String get() = PointsPageTexts.DELETE_CONFIRM
    val buttonLook: DialogButtonLook get() = dialogButtonLook(saving)
}

/** The page is left: the user goes back to the account list, which shows [message] as an error. */
data class PointsPageLeave(val message: String)

/**
 * What the page shows. While [loading], the table area shows a loading indicator. [hasContent] is true once a read of the
 * account succeeded (in this visit, or in an earlier one that the memory holds). [emptyText] is set only when the last
 * successful read found no record.
 */
data class PointsPageState(
    val loading: Boolean,
    val hasContent: Boolean,
    val title: String,
    /** `1,234 點`, `-5 點`. */
    val balanceText: String,
    val archived: Boolean,
    val rows: List<PointsRecordRow>,
    val emptyText: String?,
    val message: UserMessage?,
    val leave: PointsPageLeave?,
    val recordDialog: PointsRecordDialogState?,
    val deleteDialog: PointsDeleteDialog?,
) {
    /** 增加 and 減少 show only while the account is active. */
    val showsAddAndReduce: Boolean get() = hasContent && !archived
}

/** What a successful read of the page gave. */
internal data class PointsPageContent(
    val title: String,
    val balanceText: String,
    val archived: Boolean,
    val rows: List<PointsRecordRow>,
    val emptyText: String?,
)

/**
 * The last successful read of each points account page. The app keeps one for its whole run, so that a failed read on a
 * later visit of a page can show the rows of the last successful read.
 */
class PointsPageMemory {
    internal val contents = mutableMapOf<String, PointsPageContent>()
}

/**
 * Logic of the points account page and its three dialogs (record, discard, delete). It has no Android types.
 *
 * [open] enters the page and [load] reads it (call [load] off the main thread). A write or a check that finds a stale page
 * reads again inside its own call, so the state after it already shows the reloaded page. A tap that starts a write first
 * calls its `begin` function (false: nothing may start, for example a second tap while the first runs), so the screen shows
 * the mask before the write runs; then it calls the function that does the write. The state decides every refusal: while
 * the page loads, a dialog is open, or a write runs, no tap starts anything. Call the `tap` and `begin` functions from one
 * thread (the main thread of the screen).
 */
class PointsAccountPageModel(
    val accountId: String,
    private val pointsService: PointsService,
    private val accounts: AccountService,
    private val today: () -> CalendarDate,
    private val memory: PointsPageMemory = PointsPageMemory(),
) {
    @Volatile private var pendingLoad = false

    /** The last posted message, shown or not: the serial of the next one counts on from it. */
    private var lastPosted: UserMessage? = null

    var state: PointsPageState = enteredState()
        private set

    /** True while the read of the entry waits for [load]. */
    val needsLoad: Boolean get() = pendingLoad

    /**
     * True when a tap on 增加, 減少, `edit` or `delete` starts something: the page is loaded, it is not left, and no dialog
     * is open. A tap that finds it false starts nothing and shows no message.
     */
    val acceptsTaps: Boolean
        get() = !(state.loading || pendingLoad || state.leave != null || state.recordDialog != null || state.deleteDialog != null)

    /** Enters the page: loading. The rows of the last successful read of the account stay for a failed read. */
    fun open(): PointsPageState {
        pendingLoad = true
        state = enteredState()
        return state
    }

    /**
     * Reads the account and its records. A missing account or an account that is not a points account leaves the page with
     * the message for the list. A failed read keeps the rows of the last successful read and shows the query failure. Does
     * nothing when no read waits.
     */
    fun load(): PointsPageState {
        if (!pendingLoad) return state
        state = readInto(state, successMessage = null)
        pendingLoad = false
        return state
    }

    // --- 點擊增加、減少按鈕 ---

    /** The tap on 增加 ([PointsRecordType.INCREASE]) or 減少 ([PointsRecordType.DECREASE]). */
    fun tapAdd(type: PointsRecordType): PointsPageState {
        if (!acceptsTaps) return state
        val account = readAccount() ?: return state
        if (account.archived) return rejectArchived("新增", account)
        openRecordDialog(
            recordId = null,
            type = type,
            unit = account.pointsUnit.orEmpty(),
            input = PointsRecordInput("", today(), ""),
        )
        return state
    }

    // --- 點擊 edit icon and delete icon ---

    /** The tap on `edit`: the dialog opens filled with the record, or the page reloads with the error. */
    fun tapEdit(recordId: String): PointsPageState {
        if (!acceptsTaps) return state
        val (account, record) = manualRecordOfTap(recordId, "編輯") ?: return state
        openRecordDialog(
            recordId = record.id,
            type = record.type,
            unit = account.pointsUnit.orEmpty(),
            input = PointsRecordInput(record.points.toString(), record.date, record.note),
        )
        return state
    }

    /** The tap on `delete`: the delete dialog opens, or the page reloads with the error. */
    fun tapDelete(recordId: String): PointsPageState {
        if (!acceptsTaps) return state
        val (_, record) = manualRecordOfTap(recordId, "刪除") ?: return state
        state = state.copy(deleteDialog = PointsDeleteDialog(record.id, saving = false, message = null), message = null)
        return state
    }

    // --- the record dialog: fields ---

    /** The text of the points field. Ignored while the save runs or the discard dialog is open. */
    fun setPointsText(text: String) = change { it.copy(pointsText = text) }

    fun setDate(date: CalendarDate) = change { it.copy(date = date) }

    fun setNote(text: String) = change { it.copy(note = text) }

    private fun change(edit: (PointsRecordInput) -> PointsRecordInput) {
        val dialog = state.recordDialog ?: return
        if (dialog.saving || dialog.discardOpen) return
        state = state.copy(recordDialog = dialog.copy(input = edit(dialog.input)))
    }

    // --- the record dialog: cancel and discard ---

    /**
     * 取消, the close of the dialog, or the system back key. A save that runs, or an open discard dialog, takes none of them.
     * A dialog without a change closes; a changed one asks first.
     */
    fun cancelRecordDialog(): FormCancelResult {
        val dialog = state.recordDialog ?: return FormCancelResult.Ignored
        if (dialog.saving || dialog.discardOpen) return FormCancelResult.Ignored
        if (!dialog.changed) {
            state = state.copy(recordDialog = null)
            return FormCancelResult.Leave
        }
        state = state.copy(recordDialog = dialog.copy(discardOpen = true))
        return FormCancelResult.ShowDiscardDialog
    }

    /** 取消 of the discard dialog: it closes and the record dialog stays with its input. */
    fun cancelDiscard(): PointsPageState {
        val dialog = state.recordDialog ?: return state
        if (!dialog.discardOpen) return state
        state = state.copy(recordDialog = dialog.copy(discardOpen = false))
        return state
    }

    /** 確認 of the discard dialog: both dialogs close and nothing is saved. */
    fun confirmDiscard(): PointsPageState {
        val dialog = state.recordDialog ?: return state
        if (!dialog.discardOpen) return state
        state = state.copy(recordDialog = null)
        return state
    }

    // --- the record dialog: save ---

    /** The tap on 儲存: the mask covers the dialog until [save] ends. False when 儲存 is off or a save already runs. */
    fun beginSave(): Boolean {
        val dialog = state.recordDialog ?: return false
        if (!dialog.canSave) return false
        state = state.copy(recordDialog = dialog.copy(saving = true, message = null))
        return true
    }

    /**
     * Writes the record. The checks run in the order of the document: the account is archived, the record of an edit is gone,
     * the balance would be lower than before and below 0, the write fails. The first two close the dialog and reload the page;
     * the last two keep the dialog open with the input, and a second tap can try again. A success closes the dialog and
     * reloads the page. Does nothing when [beginSave] did not start a save.
     */
    fun save(): PointsPageState {
        val dialog = state.recordDialog ?: return state
        if (!dialog.saving) return state
        val amount = dialog.points ?: return keepDialog(dialog, PointsPageTexts.SAVE_FAILED)
        try {
            if (dialog.recordId == null) {
                pointsService.add(accountId, dialog.type, amount, dialog.input.date, dialog.input.note)
            } else {
                pointsService.update(accountId, dialog.recordId, amount, dialog.input.date, dialog.input.note)
            }
            reload(if (dialog.isAdd) PointsPageTexts.ADD_SUCCESS else PointsPageTexts.SAVE_SUCCESS, isError = false)
        } catch (e: DomainException) {
            failedWrite(e, "儲存", belowZero = { keepDialog(dialog, PointsPageTexts.SAVE_BELOW_ZERO) }) {
                keepDialog(dialog, PointsPageTexts.SAVE_FAILED)
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            keepDialog(dialog, PointsPageTexts.SAVE_FAILED)
        }
        return state
    }

    /**
     * The four refusals of a write of the document, for the save and for the delete: the account is archived and the record is
     * gone (both reload the page with the message of the action [verb]), the balance would be below 0, any other failure.
     */
    private inline fun failedWrite(e: DomainException, verb: String, belowZero: () -> Unit, other: () -> Unit) {
        when (e.error) {
            DomainError.AccountArchived -> reload(PointsPageTexts.archived(verb, currentName()), isError = true)
            DomainError.PointsRecordNotFound -> reload(PointsPageTexts.recordGone(verb), isError = true)
            DomainError.PointsBalanceBelowZero -> belowZero()
            else -> other()
        }
    }

    private fun keepDialog(dialog: PointsRecordDialogState, text: String): PointsPageState {
        state = state.copy(recordDialog = dialog.copy(saving = false, message = post(text, isError = true)))
        return state
    }

    // --- the delete dialog ---

    /** 取消 of the delete dialog: it closes and the record stays. Does nothing while the delete runs. */
    fun cancelDelete(): PointsPageState {
        val dialog = state.deleteDialog ?: return state
        if (dialog.saving) return state
        state = state.copy(deleteDialog = null)
        return state
    }

    /** The tap on 確認: the mask covers the dialog until [confirmDelete] ends. False when a delete already runs. */
    fun beginDelete(): Boolean {
        val dialog = state.deleteDialog ?: return false
        if (dialog.saving) return false
        state = state.copy(deleteDialog = dialog.copy(saving = true, message = null))
        return true
    }

    /**
     * Deletes the record. The checks run in the order of the document: the account is archived, the record is gone, the balance
     * would be lower than before and below 0, the write fails. The first two close the dialog and reload the page; the last two
     * end the mask and keep the dialog open, and 確認 can be tapped again. A success closes the dialog and reloads the page.
     * Does nothing when [beginDelete] did not start a delete.
     */
    fun confirmDelete(): PointsPageState {
        val dialog = state.deleteDialog ?: return state
        if (!dialog.saving) return state
        try {
            pointsService.delete(accountId, dialog.recordId)
            reload(PointsPageTexts.DELETE_SUCCESS, isError = false)
        } catch (e: DomainException) {
            failedWrite(e, "刪除", belowZero = { keepDeleteDialog(dialog, PointsPageTexts.DELETE_BELOW_ZERO) }) {
                keepDeleteDialog(dialog, PointsPageTexts.DELETE_FAILED)
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            keepDeleteDialog(dialog, PointsPageTexts.DELETE_FAILED)
        }
        return state
    }

    private fun keepDeleteDialog(dialog: PointsDeleteDialog, text: String) {
        state = state.copy(deleteDialog = dialog.copy(saving = false, message = post(text, isError = true)))
    }

    // --- reading ---

    /** The account of a tap. A failed read shows the query failure and returns null; a page that left returns null. */
    private fun readAccount(): Account? {
        val account = try {
            accounts.get(accountId)
        } catch (e: Exception) {
            rethrowCancellation(e)
            state = state.copy(message = post(QUERY_FAILED_MESSAGE, isError = true))
            return null
        }
        if (account == null || !account.isPoints) {
            // The account is gone or changed its kind: the reload finds it and leaves the page.
            reload(null, isError = true)
            return null
        }
        return account
    }

    /**
     * The account and the manual record of a tap on `edit` or `delete`, checked in the order of the document: the account read,
     * the account is archived, the record is gone. Null when the tap ended in a message or a reload, or on a card reward record.
     */
    private fun manualRecordOfTap(recordId: String, verb: String): Pair<Account, PointsRecord>? {
        val account = readAccount() ?: return null
        if (account.archived) {
            rejectArchived(verb, account)
            return null
        }
        val record = when (val found = lookUp(recordId)) {
            RecordLookup.Failed -> return null
            RecordLookup.Gone -> {
                rejectGone(verb)
                return null
            }
            is RecordLookup.Found -> found.record
        }
        return if (record.origin == PointsRecordOrigin.MANUAL) account to record else null
    }

    /** The record of the account. A failed read shows the query failure and gives [RecordLookup.Failed]. */
    private fun lookUp(recordId: String): RecordLookup {
        val found = try {
            pointsService.list(accountId).firstOrNull { it.id == recordId }
        } catch (e: Exception) {
            rethrowCancellation(e)
            state = state.copy(message = post(QUERY_FAILED_MESSAGE, isError = true))
            return RecordLookup.Failed
        }
        return if (found == null) RecordLookup.Gone else RecordLookup.Found(found)
    }

    private fun rejectArchived(verb: String, account: Account): PointsPageState {
        reload(PointsPageTexts.archived(verb, account.name), isError = true)
        return state
    }

    private fun rejectGone(verb: String): PointsPageState {
        reload(PointsPageTexts.recordGone(verb), isError = true)
        return state
    }

    private fun openRecordDialog(recordId: String?, type: PointsRecordType, unit: String, input: PointsRecordInput) {
        state = state.copy(
            recordDialog = PointsRecordDialogState(
                recordId = recordId,
                type = type,
                unit = unit,
                input = input,
                initial = input,
                saving = false,
                discardOpen = false,
                message = null,
            ),
            message = null,
        )
    }

    /** The name of the account for a message; the page title when the account cannot be read. */
    private fun currentName(): String = try {
        accounts.get(accountId)?.name ?: state.title
    } catch (e: Exception) {
        rethrowCancellation(e)
        state.title
    }

    /**
     * Closes both dialogs, reads the page again, and then shows [text] ([text] null shows none). A failed read keeps the rows
     * and shows the query failure instead.
     */
    private fun reload(text: String?, isError: Boolean) {
        val closed = state.copy(recordDialog = null, deleteDialog = null, message = null)
        state = readInto(closed, successMessage = text?.let { it to isError })
    }

    private fun readInto(base: PointsPageState, successMessage: Pair<String, Boolean>?): PointsPageState {
        val account = try {
            accounts.get(accountId)
        } catch (e: Exception) {
            rethrowCancellation(e)
            return queryFailed(base)
        }
        if (account == null) return base.copy(loading = false, leave = PointsPageLeave(PointsPageTexts.ACCOUNT_NOT_FOUND))
        if (!account.isPoints) return base.copy(loading = false, leave = PointsPageLeave(PointsPageTexts.ACCOUNT_NOT_POINTS))
        val content = try {
            contentOf(account)
        } catch (e: Exception) {
            rethrowCancellation(e)
            return queryFailed(base)
        }
        memory.contents[accountId] = content
        return base.copy(
            loading = false,
            hasContent = true,
            title = content.title,
            balanceText = content.balanceText,
            archived = content.archived,
            rows = content.rows,
            emptyText = content.emptyText,
            message = successMessage?.let { (text, isError) -> post(text, isError) },
            leave = null,
        )
    }

    private fun queryFailed(base: PointsPageState): PointsPageState =
        base.copy(
            loading = false,
            // The last successful read decides the empty text, as it decides the rows that stay.
            emptyText = memory.contents[accountId]?.emptyText,
            message = post(QUERY_FAILED_MESSAGE, isError = true),
        )

    private fun contentOf(account: Account): PointsPageContent {
        val unit = account.pointsUnit.orEmpty()
        val records = pointsService.list(accountId)
        val rows = records.map { row(it, unit, active = !account.archived) }
        return PointsPageContent(
            title = account.name,
            balanceText = PointsFormat.balance(PointsBalance.of(account.initialPoints, records), unit),
            archived = account.archived,
            rows = rows,
            emptyText = PointsPageTexts.EMPTY.takeIf { rows.isEmpty() },
        )
    }

    private fun row(record: PointsRecord, unit: String, active: Boolean): PointsRecordRow {
        val isIncrease = record.type == PointsRecordType.INCREASE
        val reward = record.origin == PointsRecordOrigin.CARD_REWARD
        val note = if (reward) PointsPageTexts.CARD_REWARD_NOTE else record.note.ifEmpty { PointsPageTexts.NO_NOTE }
        return PointsRecordRow(
            id = record.id,
            dateText = formatDate(record.date),
            typeText = if (isIncrease) PointsPageTexts.INCREASE else PointsPageTexts.DECREASE,
            isIncrease = isIncrease,
            pointsText = PointsFormat.signed(record.type, record.points, unit),
            noteText = note,
            noteTooltip = note,
            actions = if (active && !reward) listOf(PointsRecordAction.EDIT, PointsRecordAction.DELETE) else emptyList(),
        )
    }

    private fun post(text: String, isError: Boolean): UserMessage {
        val posted = nextMessage(lastPosted, text, isError)
        lastPosted = posted
        return posted
    }

    private fun enteredState(): PointsPageState {
        val content = memory.contents[accountId]
        return PointsPageState(
            loading = true,
            hasContent = content != null,
            title = content?.title.orEmpty(),
            balanceText = content?.balanceText.orEmpty(),
            archived = content?.archived ?: false,
            rows = content?.rows ?: emptyList(),
            emptyText = null,
            message = null,
            leave = null,
            recordDialog = null,
            deleteDialog = null,
        )
    }

    private sealed interface RecordLookup {
        data class Found(val record: PointsRecord) : RecordLookup
        data object Gone : RecordLookup
        data object Failed : RecordLookup
    }
}

private sealed class ParsedRecordPoints {
    data class Value(val points: Long) : ParsedRecordPoints()
    data object Blank : ParsedRecordPoints()
    data class Error(val message: String) : ParsedRecordPoints()
}

/** From 1 to 999,999,999 whole points; commas are ignored; a decimal part or other text is not an integer. */
private fun parseRecordPoints(text: String): ParsedRecordPoints =
    when (val parsed = parseWholePoints(text, 1)) {
        ParsedWholePoints.Blank -> ParsedRecordPoints.Blank
        is ParsedWholePoints.Value -> ParsedRecordPoints.Value(parsed.points)
        ParsedWholePoints.OutOfRange -> ParsedRecordPoints.Error(PointsPageTexts.POINTS_OUT_OF_RANGE)
        ParsedWholePoints.NotInteger -> ParsedRecordPoints.Error(PointsPageTexts.POINTS_NOT_INTEGER)
    }
