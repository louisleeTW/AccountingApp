package com.accountingapp.presentation

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardPaymentService
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.money.AmountParse
import com.accountingapp.domain.money.AmountProblem
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.parseAmount
import com.accountingapp.domain.reconciliation.ReconciliationService

/** The fields of the payment form that can show a validation message. */
enum class PaymentField { Amount, Account, Note }

/** How the form opens: an add for the card of the card page, or an edit of an existing payment. */
sealed class PaymentFormEntry {
    data class Add(val cardId: String) : PaymentFormEntry()

    data class Edit(val paymentId: String) : PaymentFormEntry()
}

/**
 * The page that opened the form, and so the page that the form returns to (and that reloads): the card page, or the month
 * list of [MonthList.month] (an edit of a payment row of the month list). An add always comes from the card page.
 */
sealed class PaymentFormOrigin {
    data object CardPage : PaymentFormOrigin()

    data class MonthList(val month: YearMonth) : PaymentFormOrigin()
}

/** The page that a form of [entry] returns to: an add always comes from the card page, an edit returns to the page that opened it ([origin]). */
fun paymentFormReturnPage(entry: PaymentFormEntry, origin: PaymentFormOrigin): PaymentFormOrigin =
    if (entry is PaymentFormEntry.Add) PaymentFormOrigin.CardPage else origin

/** What the user typed and picked. A null account id is "not chosen". */
data class PaymentForm(
    val amountText: String,
    val date: CalendarDate,
    val accountId: String?,
    val note: String,
) {
    /** 金額 is shown with thousands separators (`3,500`) when it is a plain whole number; any other text shows as typed. */
    val amountShown: String get() = groupedWholeNumber(amountText)

    /** The counter under the note: its length over the limit (`0 / 100`). */
    val noteCounter: String get() = "${note.length} / ${CardPaymentService.MAX_NOTE_LENGTH}"

    /** The text of the amount as it is compared with the original: no spaces around it, no thousands separators. */
    internal val plainAmount: String get() = amountText.trim().replace(",", "")
}

/**
 * What the form holds. [entryLoading] is true while the payment of an edit is read (the form area shows the loading
 * indicator). [saving] is the mask over the form. [touched] are the fields whose required message may show: the amount
 * after the user typed in it or left it, the account after the user opened it and left it without a choice. [message] is the
 * failure of the last save that kept the form open.
 */
data class PaymentFormState(
    val entryLoading: Boolean,
    val cardName: String,
    val form: PaymentForm,
    val options: LoadState,
    val saving: Boolean,
    val discardDialogOpen: Boolean,
    /** The lines of the minimum balance dialog while it is open. */
    val minimumLines: List<MinimumBalanceLine>? = null,
    val deleteDialog: RecordDeleteState? = null,
    val touched: Set<PaymentField> = emptySet(),
    val message: UserMessage? = null,
    /** The reminder for a reconciled month while it is open (after a save or a delete that touches such a month), else null. */
    val reconciled: ReconciledReminder? = null,
)

/**
 * Everything the payment form screen draws, taken from [PaymentFormModel.view] after each change. It is an immutable
 * value, so Compose can compare it and redraw every field, message, dialog and the save state at once.
 */
data class PaymentFormView(
    val title: String,
    val state: PaymentFormState,
    /** The message drawn under each field. */
    val errors: Map<PaymentField, String>,
    val canSave: Boolean,
    /** The drop-down entries by name; the current account of an edit stays while it is archived and chosen. */
    val accountOptions: List<RecordOption>,
    /** The name of the chosen account, or null when none is chosen. */
    val accountLabel: String?,
    /** The drop-down shows a loading icon while the options are read. */
    val optionsLoading: Boolean,
    /** The error above the form after a failed read of the options, with [retryLabel] as its button. */
    val optionsError: String?,
    val retryLabel: String,
    val accountFieldEnabled: Boolean,
    /** 刪除 shows only on an edit. */
    val showsDelete: Boolean,
    val deleteEnabled: Boolean,
    val minimumDialog: MinimumDialogView?,
    val deleteDialog: DeleteDialogView?,
    /** The reminder for a reconciled month (over the form, or over the delete dialog), or null when it is closed. */
    val reconciledDialog: ReconciledDialogView? = null,
) {
    val form: PaymentForm get() = state.form
    val cardName: String get() = state.cardName
    val entryLoading: Boolean get() = state.entryLoading
    val saving: Boolean get() = state.saving
    val discardDialogOpen: Boolean get() = state.discardDialogOpen
    val message: UserMessage? get() = state.message

    /** The text that the amount field draws: thousands separators for a plain whole number. */
    val amountShown: String get() = form.amountShown

    /** The date as the field shows it: yyyy/MM/dd. */
    val dateText: String get() = formatDate(form.date)

    /** The title of the `arrow_back` icon. */
    val backTitle: String get() = PaymentFormTexts.BACK_TITLE

    /** 儲存 keeps its normal colours while the save runs, and takes no tap. */
    val saveLook: SaveButtonLook get() = saveButtonLook(canSave, saving)

    /** The disabled 儲存 shows no title (the document says so). */
    val saveTitle: String? get() = null

    /** The buttons of the delete dialog take no tap while the delete runs. */
    val deleteButtonLook: DialogButtonLook get() = dialogButtonLook(state.deleteDialog?.deleting == true)
}

/** The texts of the payment form (信用卡-繳款.md: 欄位說明, 情境, 刪除 Dialog, 捨棄變更 Dialog; 收支紀錄-新增編輯.md: 存款下限確認 Dialog). */
object PaymentFormTexts {
    const val ADD_TITLE = "繳款"
    const val EDIT_TITLE = "編輯繳款"

    const val CARD_LABEL = "信用卡"
    const val AMOUNT_LABEL = "金額 *"
    const val AMOUNT_PLACEHOLDER = "請輸入繳款金額"
    const val DATE_LABEL = "日期 *"
    const val DATE_PLACEHOLDER = "yyyy/MM/dd"
    const val ACCOUNT_LABEL = "扣款帳戶 *"
    const val ACCOUNT_PLACEHOLDER = "請選擇扣款帳戶"
    const val NOTE_LABEL = "備註"
    const val NOTE_PLACEHOLDER = "選填備註"

    /** The title of the bottom sheet of 扣款帳戶 (frame 202:808). */
    const val ACCOUNT_SHEET_TITLE = "選擇扣款帳戶"
    const val CANCEL = "取消"
    const val SAVE = "儲存"
    const val DELETE = "刪除"

    /** The title of the `arrow_back` icon. */
    const val BACK_TITLE = "返回"

    const val AMOUNT_REQUIRED = "請輸入繳款金額。"
    const val AMOUNT_OUT_OF_RANGE = "繳款金額需介於 1 與 999,999,999 之間。"
    const val AMOUNT_NOT_INTEGER = "繳款金額需為整數。"
    const val ACCOUNT_REQUIRED = "請選擇扣款帳戶。"
    const val NOTE_TOO_LONG = "備註不可超過 100 字。"

    const val QUERY_FAILED = QUERY_FAILED_MESSAGE
    const val RETRY = "重試"
    const val EDIT_PAYMENT_GONE = "編輯失敗，此繳款已不存在。"
    const val SAVE_PAYMENT_GONE = "儲存失敗，此繳款已不存在。"
    const val SAVE_FAILED = "儲存失敗，請重新操作。"
    const val ADD_SUCCESS = "新增成功，繳款已儲存。"
    const val EDIT_SUCCESS = "儲存成功，繳款已更新。"

    const val DELETE_PAYMENT_GONE = "刪除失敗，此繳款已不存在。"
    const val DELETE_FAILED = "刪除失敗，請重新操作。"
    const val DELETE_SUCCESS = "刪除成功，繳款已被刪除。"

    /** `儲存失敗，此信用卡(卡A)已封存，無法繳款。` */
    fun cardArchived(cardName: String): String = "儲存失敗，此信用卡($cardName)已封存，無法繳款。"

    /** `儲存失敗，帳戶(現金)已封存，請重新選擇。` */
    fun accountArchived(accountName: String): String = "儲存失敗，帳戶($accountName)已封存，請重新選擇。"

    const val DISCARD_TITLE = "捨棄變更"
    const val DISCARD_BODY = "尚有未儲存的變更，是否確認離開？"
    const val DISCARD_CANCEL = "取消"
    const val DISCARD_CONFIRM = "確認"

    const val DELETE_TITLE = "刪除"
    const val DELETE_BODY = "是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。"
    const val DELETE_CANCEL = "取消"
    const val DELETE_CONFIRM = "確認"

    /** The minimum balance dialog is the one of the record form (收支紀錄-新增編輯.md 存款下限確認 Dialog). */
    const val MINIMUM_TITLE = RecordFormModel.MINIMUM_TITLE
    const val MINIMUM_BODY = RecordFormModel.MINIMUM_BODY
    const val MINIMUM_BACK = RecordFormModel.MINIMUM_BACK_LABEL
    const val MINIMUM_CONFIRM = RecordFormModel.MINIMUM_CONFIRM_LABEL
}

/** What the read of the entry gave. */
sealed class PaymentRead {
    /** An add: the card, and the default amount (null: the field starts empty). */
    data class Add(val card: Card, val amountDefault: Long?) : PaymentRead()

    /** An edit: the payment, its card, and its deduct account (null when the account cannot be found). */
    data class Edit(val payment: CardPayment, val card: Card, val deductAccount: Account?) : PaymentRead()

    /** The form cannot open: go back and show [message] as an error; [reload] is true when the page before reloads. */
    data class Leave(val message: String, val reload: Boolean) : PaymentRead()
}

/** The form cannot open: go back to [returnTo] and show [message] as an error. The page reloads when [reload] is true. */
data class PaymentExit(val message: String, val returnTo: PaymentFormOrigin, val reload: Boolean)

sealed class PaymentOptionsRead {
    /** The active accounts. */
    data class Loaded(val accounts: List<Account>) : PaymentOptionsRead()

    data object Failed : PaymentOptionsRead()
}

/**
 * The values of one save, taken when the user taps 儲存 or 仍要儲存 ([minimumConfirmed] of the minimum balance dialog, [reconciledConfirmed] of
 * the reminder for a reconciled month). [amount] is the parsed amount of [form].
 */
data class PaymentSaveRequest(
    val form: PaymentForm,
    val entry: PaymentFormEntry,
    val amount: Long,
    val minimumConfirmed: Boolean,
    val reconciledConfirmed: Boolean = false,
)

sealed class PaymentSaveOutcome {
    /** Return to [returnTo] (it reloads) and show [message] as a success. */
    data class Saved(val message: String, val returnTo: PaymentFormOrigin) : PaymentSaveOutcome()

    /** Nothing was saved: the save lowers these accounts below their minimum balance. The screen asks the user first. */
    data class ConfirmMinimum(val lines: List<MinimumBalanceLine>) : PaymentSaveOutcome()

    /** Nothing was saved: the payment touches these objects in a reconciled month. The screen asks the user first (after the minimum balance). */
    data class ConfirmReconciled(val lines: List<ReconciledLine>) : PaymentSaveOutcome()

    /** Return to [returnTo] (it reloads) and show [message] as an error. */
    data class GoBack(val message: String, val returnTo: PaymentFormOrigin) : PaymentSaveOutcome()

    /** Stay on the form, keep the input except the fields in [clear], and show [message] as an error. */
    data class Stay(val message: String, val clear: Set<PaymentField> = emptySet()) : PaymentSaveOutcome()
}

sealed class PaymentDeleteOutcome {
    /** The dialog closes; return to [returnTo] (it reloads) and show [message] as a success. */
    data class Deleted(val message: String, val returnTo: PaymentFormOrigin) : PaymentDeleteOutcome()

    /** Nothing was deleted: the payment touches these objects in a reconciled month. The delete dialog stays open and the screen asks first. */
    data class ConfirmReconciled(val lines: List<ReconciledLine>) : PaymentDeleteOutcome()

    /** The dialog closes; return to [returnTo] (it reloads) and show [message] as an error. */
    data class GoBack(val message: String, val returnTo: PaymentFormOrigin) : PaymentDeleteOutcome()

    /** The dialog stays open and shows [message]; the user can confirm again. */
    data class Failed(val message: String) : PaymentDeleteOutcome()
}

/**
 * Screen logic of the payment form of a credit card (add and edit) and of its discard, minimum balance and delete
 * dialogs. It has no Android types and does no waiting by itself. Reads, the save and the delete run on the IO thread
 * through [readEntry], [readOptions], [performSave] and [performDelete]; they change no state. Everything else, and the
 * `finish...` calls that apply a result, run on the main thread.
 *
 * [today] gives the date of today: the default date of an add, and the day of the unpaid amount of the default amount.
 * [reconciliation] gives the reminder for a reconciled month (a row of the save table and of the delete table): the payment touches its
 * card and its deduct account, before and after an edit. Null: the form shows no such reminder.
 */
class PaymentFormModel(
    private val payments: CardPaymentService,
    private val cards: CardService,
    private val accounts: AccountService,
    private val unpaid: CardUnpaidService,
    private val balances: BalanceService,
    private val today: () -> CalendarDate,
    private val entry: PaymentFormEntry,
    private val origin: PaymentFormOrigin = PaymentFormOrigin.CardPage,
    private val reconciliation: ReconciliationService? = null,
) {
    private val gate = ActionGate()

    /** Whether the minimum balance dialog was confirmed for the save that runs: the reminder for a reconciled month keeps it. */
    private var minimumConfirmedOfSave = false

    /** Whether the reminder for a reconciled month was confirmed for the save that runs: the minimum balance dialog keeps it. */
    private var reconciledConfirmedOfSave = false

    /** True after an outcome that leaves the form (a save or a delete that ended or went back): no later action starts. */
    private var left = false

    private var initialForm = PaymentForm(amountText = "", date = today(), accountId = null, note = "")
    private var snapshot: PaymentOptionsRead.Loaded? = null

    /** The fields that the user changed: a default that the read of the entry brings never replaces one of them. */
    private val edited = mutableSetOf<PaymentField>()

    /** The deduct account of the payment of an edit, also when it is archived; its name shows while the options load. */
    private var originalAccount: Account? = null

    /** The last posted message, shown or not: the serial of the next one counts on from it. */
    private var lastPosted: UserMessage? = null

    var state: PaymentFormState = PaymentFormState(
        entryLoading = entry is PaymentFormEntry.Edit,
        cardName = "",
        form = initialForm,
        options = LoadState.LOADING,
        saving = false,
        discardDialogOpen = false,
    )
        private set

    val title: String get() = titleFor(entry)

    /** The page that the form returns to: an add always comes from the card page. */
    private val returnTo: PaymentFormOrigin get() = paymentFormReturnPage(entry, origin)

    /** The immutable value that the screen draws. Take a new one after every change of the model. */
    fun view(): PaymentFormView = PaymentFormView(
        title = title,
        state = state,
        errors = PaymentField.entries.mapNotNull { field -> shownError(field)?.let { field to it } }.toMap(),
        canSave = canSave,
        accountOptions = accountOptions,
        accountLabel = accountLabel,
        optionsLoading = state.options == LoadState.LOADING,
        optionsError = PaymentFormTexts.QUERY_FAILED.takeIf { state.options == LoadState.FAILED },
        retryLabel = PaymentFormTexts.RETRY,
        accountFieldEnabled = optionsReady && !state.saving,
        showsDelete = entry is PaymentFormEntry.Edit,
        deleteEnabled = entry is PaymentFormEntry.Edit && !state.entryLoading && !state.saving,
        minimumDialog = state.minimumLines?.let {
            MinimumDialogView(
                title = PaymentFormTexts.MINIMUM_TITLE,
                body = PaymentFormTexts.MINIMUM_BODY,
                lines = it,
                backLabel = PaymentFormTexts.MINIMUM_BACK,
                confirmLabel = PaymentFormTexts.MINIMUM_CONFIRM,
            )
        },
        deleteDialog = state.deleteDialog?.let {
            DeleteDialogView(
                title = PaymentFormTexts.DELETE_TITLE,
                body = PaymentFormTexts.DELETE_BODY,
                cancelLabel = PaymentFormTexts.DELETE_CANCEL,
                confirmLabel = PaymentFormTexts.DELETE_CONFIRM,
                deleting = it.deleting,
                error = it.error,
            )
        },
        reconciledDialog = state.reconciled?.view(),
    )

    // Entry

    /** Enters the form: an edit shows the loading indicator until [finishEntryRead]; an add shows its blank form at once. */
    fun open(): PaymentFormState {
        state = state.copy(entryLoading = entry is PaymentFormEntry.Edit, options = LoadState.LOADING)
        return state
    }

    /**
     * Reads what the entry needs. An add reads the card and the default amount (本期應繳 when it is more than 0, else
     * the unpaid amount when it is more than 0, else none). An edit reads the payment, its card and its deduct account:
     * a payment that is gone, and a failed read, send the user back with a message.
     */
    fun readEntry(): PaymentRead {
        try {
            return when (val current = entry) {
                is PaymentFormEntry.Add -> {
                    val card = cards.get(current.cardId) ?: return PaymentRead.Leave(PaymentFormTexts.QUERY_FAILED, reload = false)
                    PaymentRead.Add(card, defaultAmountOf(card))
                }
                is PaymentFormEntry.Edit -> {
                    val payment = payments.get(current.paymentId)
                        ?: return PaymentRead.Leave(PaymentFormTexts.EDIT_PAYMENT_GONE, reload = true)
                    val card = cards.get(payment.cardId) ?: return PaymentRead.Leave(PaymentFormTexts.QUERY_FAILED, reload = false)
                    PaymentRead.Edit(payment, card, accounts.get(payment.accountId))
                }
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            return PaymentRead.Leave(PaymentFormTexts.QUERY_FAILED, reload = false)
        }
    }

    private fun defaultAmountOf(card: Card): Long? {
        val amounts = unpaid.of(card.id, today())
        val currentDue = amounts.currentDue
        return when {
            currentDue != null && currentDue > 0 -> currentDue
            amounts.unpaid > 0 -> amounts.unpaid
            else -> null
        }
    }

    /**
     * Applies the read of the entry. Returns where to go back and the error to show, or null when the form opened. The
     * default amount and the bound account of an add fill only a field that the user did not change meanwhile.
     */
    fun finishEntryRead(read: PaymentRead): PaymentExit? = when (read) {
        is PaymentRead.Leave -> PaymentExit(read.message, returnTo, read.reload)
        is PaymentRead.Add -> {
            var form = state.form
            var initial = initialForm
            val amountDefault = read.amountDefault
            if (amountDefault != null && PaymentField.Amount !in edited && form.amountText.isEmpty()) {
                form = form.copy(amountText = amountDefault.toString())
                initial = initial.copy(amountText = amountDefault.toString())
            }
            if (PaymentField.Account !in edited && form.accountId == null) {
                form = form.copy(accountId = read.card.boundAccountId)
                initial = initial.copy(accountId = read.card.boundAccountId)
            }
            initialForm = initial
            state = state.copy(cardName = read.card.name, form = form)
            null
        }
        is PaymentRead.Edit -> {
            val payment = read.payment
            val form = PaymentForm(
                amountText = payment.amount.toString(),
                date = payment.date,
                accountId = payment.accountId,
                note = payment.note,
            )
            initialForm = form
            originalAccount = read.deductAccount
            state = state.copy(entryLoading = false, cardName = read.card.name, form = form)
            null
        }
    }

    /** Reads the active accounts that the drop-down shows. */
    fun readOptions(): PaymentOptionsRead = try {
        PaymentOptionsRead.Loaded(accounts.list(includeArchived = false))
    } catch (e: Exception) {
        rethrowCancellation(e)
        PaymentOptionsRead.Failed
    }

    fun finishOptionsRead(read: PaymentOptionsRead) {
        when (read) {
            is PaymentOptionsRead.Loaded -> {
                snapshot = read
                state = state.copy(options = LoadState.READY)
            }
            PaymentOptionsRead.Failed -> state = state.copy(options = LoadState.FAILED)
        }
    }

    /** The click on 重試: the options load again (the caller then reads them). False when there is nothing to retry. */
    fun tapRetry(): Boolean {
        if (state.options != LoadState.FAILED || state.saving || state.entryLoading) return false
        state = state.copy(options = LoadState.LOADING)
        return true
    }

    // Options

    private val optionsReady: Boolean get() = state.options == LoadState.READY && !state.entryLoading

    private fun canDeductFrom(account: Account): Boolean = !account.isPoints && account.currency == Currency.TWD && !account.archived

    /**
     * The active TWD accounts that are not points accounts, by name. The deduct account of an edit stays in the list
     * while it is archived and still chosen; after another choice it is gone.
     */
    private val accountOptions: List<RecordOption>
        get() {
            val active = snapshot?.accounts.orEmpty().filter(::canDeductFrom)
            val kept = originalAccount?.takeIf { it.archived && it.id == state.form.accountId && active.none { a -> a.id == it.id } }
            return (active + listOfNotNull(kept)).sortedBy { it.name.lowercase() }.map { RecordOption(it.id, it.name) }
        }

    private val accountLabel: String?
        get() {
            val id = state.form.accountId ?: return null
            return accountOptions.firstOrNull { it.id == id }?.label ?: originalAccount?.takeIf { it.id == id }?.name
        }

    // Edits of the form

    private val anyDialogOpen: Boolean
        get() = state.discardDialogOpen || state.minimumLines != null || state.deleteDialog != null || state.reconciled != null

    private val editable: Boolean get() = !state.saving && !state.entryLoading && !anyDialogOpen

    /** Applies one edit of the form. [field] is the field of the edit that the defaults of the entry read must not replace, or null. */
    private fun change(field: PaymentField?, block: (PaymentForm) -> PaymentForm) {
        if (!editable) return
        if (field != null) edited += field
        state = state.copy(form = block(state.form))
    }

    /** Typing in the amount lets its required message show when the field ends empty. */
    fun setAmount(text: String) {
        if (!editable) return
        change(PaymentField.Amount) { it.copy(amountText = text) }
        state = state.copy(touched = state.touched + PaymentField.Amount)
    }

    fun setDate(date: CalendarDate) = change(null) { it.copy(date = date) }

    /** Takes only an account of the options, and only once they are read. */
    fun selectAccount(id: String) {
        if (!editable || !optionsReady || accountOptions.none { it.id == id }) return
        change(PaymentField.Account) { it.copy(accountId = id) }
    }

    fun setNote(text: String) = change(PaymentField.Note) { it.copy(note = text) }

    /** The user left a field: the focus left the amount, or a select was opened and left without a choice. Its required message can show. */
    fun touch(field: PaymentField) {
        if (!editable) return
        state = state.copy(touched = state.touched + field)
    }

    // Validation

    private sealed class PaymentAmountCheck {
        data class Valid(val amount: Long) : PaymentAmountCheck()

        data object Missing : PaymentAmountCheck()

        data class Invalid(val message: String) : PaymentAmountCheck()
    }

    private fun amountCheck(text: String): PaymentAmountCheck = when (val parsed = parseAmount(text, Currency.TWD, 1, Amounts.MAX_INPUT)) {
        AmountParse.Blank -> PaymentAmountCheck.Missing
        is AmountParse.Value -> PaymentAmountCheck.Valid(parsed.minor)
        is AmountParse.Invalid ->
            PaymentAmountCheck.Invalid(if (parsed.problem == AmountProblem.OutOfRange) PaymentFormTexts.AMOUNT_OUT_OF_RANGE else PaymentFormTexts.AMOUNT_NOT_INTEGER)
    }

    private val parsedAmount: Long? get() = (amountCheck(state.form.amountText) as? PaymentAmountCheck.Valid)?.amount

    private val noteTooLong: Boolean get() = state.form.note.length > CardPaymentService.MAX_NOTE_LENGTH

    /**
     * The message that the page draws under [field], or null. A message about a wrong value always shows; the required
     * message of the amount shows after the user typed in the field or left it, the one of the account after the user touched it.
     */
    fun shownError(field: PaymentField): String? = when (field) {
        PaymentField.Amount -> when (val check = amountCheck(state.form.amountText)) {
            is PaymentAmountCheck.Invalid -> check.message
            PaymentAmountCheck.Missing -> PaymentFormTexts.AMOUNT_REQUIRED.takeIf { PaymentField.Amount in state.touched }
            is PaymentAmountCheck.Valid -> null
        }
        PaymentField.Account -> PaymentFormTexts.ACCOUNT_REQUIRED.takeIf { state.form.accountId == null && PaymentField.Account in state.touched }
        PaymentField.Note -> PaymentFormTexts.NOTE_TOO_LONG.takeIf { noteTooLong }
    }

    /** Save is on when every field is valid and filled, the options are read, and no save runs. */
    val canSave: Boolean
        get() = !state.saving && optionsReady && parsedAmount != null && state.form.accountId != null && !noteTooLong

    // Cancel, back arrow and system back

    private val changed: Boolean
        get() = state.form.copy(amountText = state.form.plainAmount) != initialForm.copy(amountText = initialForm.plainAmount)

    /** The click on 取消, `arrow_back`, or the system back key. */
    fun tapCancel(): FormCancelResult {
        if (state.saving || anyDialogOpen) return FormCancelResult.Ignored
        if (state.entryLoading || !changed) return FormCancelResult.Leave
        state = state.copy(discardDialogOpen = true)
        return FormCancelResult.ShowDiscardDialog
    }

    /** 取消 in the discard dialog: the dialog closes and the form stays with its input. */
    fun cancelDiscard() {
        state = state.copy(discardDialogOpen = false)
    }

    /** 確認 in the discard dialog: true when the form is left without saving. */
    fun confirmDiscard(): Boolean {
        if (!state.discardDialogOpen || state.saving) return false
        state = state.copy(discardDialogOpen = false)
        return true
    }

    // Save

    /**
     * The click on 儲存: the mask covers the form until [finishSave]. Null when nothing starts: the form cannot be saved,
     * a dialog is open, a save runs, or a save already ended and the screen is leaving.
     */
    fun beginSave(): PaymentSaveRequest? {
        if (left) return null
        val amount = parsedAmount ?: return null
        if (!canSave || anyDialogOpen || !gate.tryStart()) return null
        state = state.copy(saving = true, message = null)
        minimumConfirmedOfSave = false
        reconciledConfirmedOfSave = false
        return PaymentSaveRequest(state.form, entry, amount, minimumConfirmed = false)
    }

    /**
     * Saves by the scenarios of the page document, from the top, and the first match ends it: the payment is gone
     * (edit), the card is archived (add), the chosen account is archived since the choice and is not the account of the
     * payment, the minimum balance dialog (unless [PaymentSaveRequest.minimumConfirmed]), the reminder for a reconciled month
     * (unless [PaymentSaveRequest.reconciledConfirmed]), a failed write, then the success.
     */
    fun performSave(request: PaymentSaveRequest): PaymentSaveOutcome = try {
        saveBy(request)
    } catch (e: Exception) {
        rethrowCancellation(e)
        saveFailedOutcome()
    }

    private fun saveBy(request: PaymentSaveRequest): PaymentSaveOutcome {
        val accountId = request.form.accountId ?: return saveFailedOutcome()
        val draft = CardPaymentDraft(request.amount, request.form.date, accountId, request.form.note)
        val original: CardPayment?
        val cardId: String
        when (val current = request.entry) {
            is PaymentFormEntry.Add -> {
                original = null
                cardId = current.cardId
            }
            is PaymentFormEntry.Edit -> {
                original = payments.get(current.paymentId) ?: return PaymentSaveOutcome.GoBack(PaymentFormTexts.SAVE_PAYMENT_GONE, returnTo)
                cardId = original.cardId
            }
        }
        try {
            payments.check(cardId, draft, original)
        } catch (e: DomainException) {
            return refusedOutcome(e.error, cardId, accountId)
        }
        if (!request.minimumConfirmed) {
            val lines = balances.minimumBalanceBreachesOfPayment(original, accountId, request.amount).map(::minimumBalanceLineOf)
            if (lines.isNotEmpty()) return PaymentSaveOutcome.ConfirmMinimum(lines)
        }
        if (!request.reconciledConfirmed && reconciliation != null) {
            // The payment before and after an edit: the month, the card, and the deduct account are checked on both sides.
            val after = CardPayment(original?.id.orEmpty(), cardId, request.amount, draft.date, accountId, draft.note, createdOrder = 0, savedAt = 0)
            val lines = reconciliation.reconciledByPayments(listOfNotNull(original, after)).map(::reconciledLineOf)
            if (lines.isNotEmpty()) return PaymentSaveOutcome.ConfirmReconciled(lines)
        }
        try {
            if (original == null) payments.add(cardId, draft) else payments.edit(original.id, draft)
        } catch (e: DomainException) {
            return refusedOutcome(e.error, cardId, accountId)
        }
        return PaymentSaveOutcome.Saved(if (original == null) PaymentFormTexts.ADD_SUCCESS else PaymentFormTexts.EDIT_SUCCESS, returnTo)
    }

    /** The outcome of a check that the service refused; an error that no row of the table names is a failed save. */
    private fun refusedOutcome(error: DomainError, cardId: String, accountId: String): PaymentSaveOutcome = when (error) {
        DomainError.PaymentNotFound -> PaymentSaveOutcome.GoBack(PaymentFormTexts.SAVE_PAYMENT_GONE, returnTo)
        DomainError.CardArchived -> cards.get(cardId)?.let { PaymentSaveOutcome.GoBack(PaymentFormTexts.cardArchived(it.name), returnTo) }
            ?: saveFailedOutcome()
        DomainError.AccountArchived -> accounts.get(accountId)
            ?.let { PaymentSaveOutcome.Stay(PaymentFormTexts.accountArchived(it.name), setOf(PaymentField.Account)) }
            ?: saveFailedOutcome()
        else -> saveFailedOutcome()
    }

    /** The outcome of a failure that no check named, also for an error that the screen caught (the database cannot open). */
    fun saveFailedOutcome(): PaymentSaveOutcome = PaymentSaveOutcome.Stay(PaymentFormTexts.SAVE_FAILED)

    /**
     * Applies the outcome: the mask ends. A failure that stays clears the fields it names and shows its message; the
     * minimum balance outcome opens the dialog.
     */
    fun finishSave(outcome: PaymentSaveOutcome): PaymentSaveOutcome {
        if (outcome is PaymentSaveOutcome.Saved || outcome is PaymentSaveOutcome.GoBack) left = true
        gate.finish(
            when (outcome) {
                is PaymentSaveOutcome.Saved -> ActionOutcome.Success(outcome.message)
                is PaymentSaveOutcome.GoBack -> ActionOutcome.Failure(outcome.message, retryable = false)
                is PaymentSaveOutcome.Stay -> ActionOutcome.Failure(outcome.message, retryable = true)
                // The form stays and the user decides in the dialog, so the gate opens again.
                is PaymentSaveOutcome.ConfirmMinimum, is PaymentSaveOutcome.ConfirmReconciled -> ActionOutcome.Failure("", retryable = true)
            },
        )
        var next = state.copy(saving = false)
        when (outcome) {
            is PaymentSaveOutcome.Stay -> {
                var form = next.form
                var touched = next.touched
                if (PaymentField.Account in outcome.clear) {
                    // An account that the save found archived is cleared and is not offered again.
                    form.accountId?.let { archivedId ->
                        snapshot = snapshot?.let { loaded -> PaymentOptionsRead.Loaded(loaded.accounts.filter { it.id != archivedId }) }
                        if (originalAccount?.id == archivedId) originalAccount = null
                    }
                    form = form.copy(accountId = null)
                    touched = touched - PaymentField.Account
                }
                next = next.copy(form = form, touched = touched, message = post(outcome.message))
            }
            is PaymentSaveOutcome.ConfirmMinimum -> next = next.copy(minimumLines = outcome.lines)
            is PaymentSaveOutcome.ConfirmReconciled ->
                next = next.copy(reconciled = ReconciledReminder(outcome.lines, forDelete = false, minimumConfirmed = minimumConfirmedOfSave))
            is PaymentSaveOutcome.Saved, is PaymentSaveOutcome.GoBack -> Unit
        }
        state = next
        return outcome
    }

    private fun post(text: String): UserMessage = nextMessage(lastPosted, text, isError = true).also { lastPosted = it }

    // Minimum balance dialog

    /** 返回修改: the dialog closes, the form stays with its input, nothing is saved. */
    fun tapMinimumBack() {
        if (state.minimumLines != null && !state.saving) state = state.copy(minimumLines = null)
    }

    /**
     * 仍要儲存: the dialog closes and the mask covers the form. The request saves without asking again, by the same
     * scenarios as 儲存 (and keeps the confirmation of the reminder for a reconciled month, when it was given for this save).
     * Null when the dialog is not open or a save runs.
     */
    fun tapMinimumConfirm(): PaymentSaveRequest? {
        if (left || state.minimumLines == null || state.saving) return null
        val amount = parsedAmount ?: return null
        if (!gate.tryStart()) return null
        state = state.copy(minimumLines = null, saving = true, message = null)
        minimumConfirmedOfSave = true
        return PaymentSaveRequest(state.form, entry, amount, minimumConfirmed = true, reconciledConfirmed = reconciledConfirmedOfSave)
    }

    // Reminder for a reconciled month

    /**
     * 返回 in the reminder: the reminder closes. After a save the form stays with its input and nothing is saved; after a delete the
     * delete dialog is the one that shows again and the payment stays.
     */
    fun tapReconciledBack() {
        if (state.reconciled != null && !state.saving) state = state.copy(reconciled = null)
    }

    /**
     * 仍要儲存 in the reminder of a save: the reminder closes and the mask covers the form. The request saves without asking the reminder
     * again (and keeps the confirmation of the minimum balance dialog), by the same scenarios as 儲存. Null when the reminder of a save is
     * not open or a save runs.
     */
    fun tapReconciledSaveAnyway(): PaymentSaveRequest? {
        val reminder = state.reconciled?.takeIf { !it.forDelete } ?: return null
        if (left || state.saving) return null
        val amount = parsedAmount ?: return null
        if (!gate.tryStart()) return null
        state = state.copy(reconciled = null, saving = true, message = null)
        reconciledConfirmedOfSave = true
        return PaymentSaveRequest(state.form, entry, amount, reminder.minimumConfirmed, reconciledConfirmed = true)
    }

    /**
     * 仍要刪除 in the reminder of a delete: the reminder closes and the mask covers the delete dialog. Returns the id of the payment to
     * delete; the delete runs with `reconciledConfirmed` true ([performDelete]). Null when the reminder of a delete is not open or a delete runs.
     */
    fun tapReconciledDeleteAnyway(): String? {
        if (left || state.reconciled?.forDelete != true) return null
        val current = entry as? PaymentFormEntry.Edit ?: return null
        if (!gate.tryStart()) return null
        state = state.copy(reconciled = null, deleteDialog = RecordDeleteState(deleting = true, error = null))
        return current.paymentId
    }

    // Delete

    /** The click on 刪除 (an edit only): the delete dialog opens. */
    fun tapDelete(): Boolean {
        if (left || entry !is PaymentFormEntry.Edit || state.entryLoading || state.saving || anyDialogOpen) return false
        state = state.copy(deleteDialog = RecordDeleteState(deleting = false, error = null))
        return true
    }

    /** 取消 in the delete dialog. False while the delete runs. */
    fun cancelDelete(): Boolean {
        val dialog = state.deleteDialog ?: return false
        if (dialog.deleting || state.reconciled != null) return false
        state = state.copy(deleteDialog = null)
        return true
    }

    /**
     * 確認 in the delete dialog: the mask covers the dialog and both buttons are off until [finishDelete]. Returns the id
     * of the payment to delete, or null when nothing starts.
     */
    fun beginDelete(): String? {
        if (left) return null
        val dialog = state.deleteDialog ?: return null
        val current = entry as? PaymentFormEntry.Edit ?: return null
        if (dialog.deleting || state.reconciled != null || !gate.tryStart()) return null
        state = state.copy(deleteDialog = RecordDeleteState(deleting = true, error = null))
        return current.paymentId
    }

    /**
     * Deletes by the scenarios of the page document, from the top, and the first match ends it: the payment is gone, the reminder for a
     * reconciled month (unless [reconciledConfirmed], which the delete that [tapReconciledDeleteAnyway] started sets), a failed write, then
     * the success. A delete shows no minimum balance dialog, because it raises the balance.
     */
    fun performDelete(id: String, reconciledConfirmed: Boolean = false): PaymentDeleteOutcome = try {
        val reminder = if (reconciledConfirmed || reconciliation == null) {
            emptyList()
        } else {
            val stored = payments.get(id) ?: throw DomainException(DomainError.PaymentNotFound)
            reconciliation.reconciledByPayments(listOf(stored)).map(::reconciledLineOf)
        }
        if (reminder.isNotEmpty()) {
            PaymentDeleteOutcome.ConfirmReconciled(reminder)
        } else {
            payments.delete(id)
            PaymentDeleteOutcome.Deleted(PaymentFormTexts.DELETE_SUCCESS, returnTo)
        }
    } catch (e: DomainException) {
        if (e.error == DomainError.PaymentNotFound) PaymentDeleteOutcome.GoBack(PaymentFormTexts.DELETE_PAYMENT_GONE, returnTo)
        else deleteFailedOutcome()
    } catch (e: Exception) {
        rethrowCancellation(e)
        deleteFailedOutcome()
    }

    /** The outcome of a failure that no check named, also for an error that the screen caught (the database cannot open). */
    fun deleteFailedOutcome(): PaymentDeleteOutcome = PaymentDeleteOutcome.Failed(PaymentFormTexts.DELETE_FAILED)

    /** Applies the outcome: a failure keeps the dialog open with its message; the other outcomes close it. */
    fun finishDelete(outcome: PaymentDeleteOutcome): PaymentDeleteOutcome {
        if (outcome is PaymentDeleteOutcome.Deleted || outcome is PaymentDeleteOutcome.GoBack) left = true
        gate.finish(
            when (outcome) {
                is PaymentDeleteOutcome.Deleted -> ActionOutcome.Success(outcome.message)
                is PaymentDeleteOutcome.GoBack -> ActionOutcome.Failure(outcome.message, retryable = false)
                is PaymentDeleteOutcome.Failed -> ActionOutcome.Failure(outcome.message, retryable = true)
                // The delete dialog stays and the user decides in the reminder, so the gate opens again.
                is PaymentDeleteOutcome.ConfirmReconciled -> ActionOutcome.Failure("", retryable = true)
            },
        )
        state = when (outcome) {
            is PaymentDeleteOutcome.ConfirmReconciled -> state.copy(
                deleteDialog = RecordDeleteState(deleting = false, error = null),
                reconciled = ReconciledReminder(outcome.lines, forDelete = true),
            )
            is PaymentDeleteOutcome.Failed -> state.copy(deleteDialog = RecordDeleteState(deleting = false, error = outcome.message))
            is PaymentDeleteOutcome.Deleted, is PaymentDeleteOutcome.GoBack -> state.copy(deleteDialog = null)
        }
        return outcome
    }

    /**
     * The screen drew the state after a save or a delete that stayed on the form: the next tap can start an action.
     * After an outcome that leaves the form the gate stays closed.
     */
    fun screenShowsNewState() {
        if (!left) gate.screenShowsNewState()
    }

    companion object {
        /** The page title for an add or an edit form; the screen needs it before the model exists. */
        fun titleFor(entry: PaymentFormEntry): String =
            if (entry is PaymentFormEntry.Add) PaymentFormTexts.ADD_TITLE else PaymentFormTexts.EDIT_TITLE
    }
}
