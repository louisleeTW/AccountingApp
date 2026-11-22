package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.domain.transaction.toTransaction

enum class FormField { Account, ToAccount, Category }

/** The accounts a form lists: the active ones and those in [keep], by name ascending (收支紀錄.md 可選的帳戶與分類). */
private fun List<Account>.selectableAccounts(keep: Set<String>): List<Account> =
    filter { !it.archived || it.id in keep }.sortedBy { it.name.lowercase() }

/** The categories a form lists: the enabled ones and [keep], in creation order, not grouped (收支紀錄.md 可選的帳戶與分類). */
private fun List<Category>.selectableCategories(keep: String?): List<Category> =
    filter { it.enabled || it.id == keep }.sortedBy { it.createdOrder }

/** What the user typed and picked in the record form. [accountId] is the source account of a transfer. */
data class TransactionForm(
    val type: TransactionType,
    val date: CalendarDate,
    val amountText: String,
    val accountId: String?,
    val toAccountId: String?,
    val categoryId: String?,
    val note: String,
) {
    companion object {
        fun empty(today: CalendarDate) = TransactionForm(TransactionType.EXPENSE, today, "", null, null, null, "")
    }
}

data class TransactionFormErrors(
    val amount: String? = null,
    val account: String? = null,
    val toAccount: String? = null,
    val category: String? = null,
    val note: String? = null,
) {
    val canSave: Boolean get() = amount == null && account == null && toAccount == null && category == null && note == null
}

/**
 * One line of the minimum balance dialog: `帳戶名稱：儲存後餘額 NT$ 800，存款下限 NT$ 1,000`.
 * The three parts are separate so that the screen can draw the name and the balance in different styles.
 */
data class MinimumBalanceLine(val accountName: String, val balanceText: String, val minimumText: String) {
    val text: String get() = "$accountName：$balanceText，$minimumText"
}

sealed class SaveOutcome {
    data class Saved(val message: String) : SaveOutcome()
    /** Nothing was saved: the save lowers these accounts below their minimum balance. The screen asks the user first. */
    data class ConfirmMinimum(val lines: List<MinimumBalanceLine>) : SaveOutcome()
    /** Leave the form and reload the previous page, with an error. */
    data class GoBack(val message: String) : SaveOutcome()
    /** Stay on the form, keep the input, clear the named fields, and show the error. */
    data class Stay(val message: String, val clear: Set<FormField> = emptySet()) : SaveOutcome()
}

sealed class DeleteOutcome {
    data class Deleted(val message: String) : DeleteOutcome()
    data class GoBack(val message: String) : DeleteOutcome()
    data class Failed(val message: String) : DeleteOutcome()
}

/** Screen logic of the add and edit form of income, expense, and transfer records. */
class TransactionFormModel(
    private val transactions: TransactionService,
    private val accounts: AccountService,
    private val categories: CategoryService,
    private val balances: BalanceService,
) {
    /** Active accounts, plus the accounts in [keep] (an edited record may keep its archived account). */
    fun accountOptions(keep: Set<String> = emptySet()): List<Account> =
        accounts.list(includeArchived = true).selectableAccounts(keep)

    fun toAccountOptions(form: TransactionForm, keep: Set<String> = emptySet()): List<Account> =
        accountOptions(keep).filter { it.id != form.accountId }

    fun categoryOptions(type: TransactionType, keep: String? = null): List<Category> {
        val categoryType = when (type) {
            TransactionType.EXPENSE -> CategoryType.EXPENSE
            TransactionType.INCOME -> CategoryType.INCOME
            TransactionType.TRANSFER -> return emptyList()
        }
        return categories.list(categoryType).selectableCategories(keep)
    }

    fun switchType(form: TransactionForm, type: TransactionType) =
        form.copy(type = type, accountId = null, toAccountId = null, categoryId = null)

    fun selectFromAccount(form: TransactionForm, id: String?) =
        form.copy(accountId = id, toAccountId = form.toAccountId.takeIf { it != id })

    fun validate(form: TransactionForm): TransactionFormErrors {
        val transfer = form.type == TransactionType.TRANSFER
        return TransactionFormErrors(
            amount = amountTextError(form.amountText, emptyMessage = "請輸入金額"),
            account = if (form.accountId == null) (if (transfer) "請選擇轉出帳戶" else "請選擇帳戶") else null,
            toAccount = if (transfer && (form.toAccountId == null || form.toAccountId == form.accountId)) "請選擇轉入帳戶" else null,
            category = if (!transfer && form.categoryId == null) "請選擇分類" else null,
            note = if (form.note.length > TransactionService.MAX_NOTE_LENGTH) "備註不可超過 100 字。" else null,
        )
    }

    fun load(id: String): TransactionForm? = transactions.get(id)?.let {
        TransactionForm(it.type, it.date, it.amount.toString(), it.accountId, it.toAccountId, it.categoryId, it.note)
    }

    /**
     * Saves by the scenarios of the page document, from the top, and the first match ends it. With [minimumConfirmed]
     * false, a save that takes an account below its minimum balance writes nothing and returns [SaveOutcome.ConfirmMinimum];
     * the user's 仍要儲存 saves again with [minimumConfirmed] true.
     */
    fun save(form: TransactionForm, editingId: String?, minimumConfirmed: Boolean = false): SaveOutcome {
        if (!validate(form).canSave) return SaveOutcome.Stay("儲存失敗，請重新操作。")
        val original = editingId?.let { transactions.get(it) ?: return SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。") }
        val ownAccounts = setOfNotNull(original?.accountId, original?.toAccountId)
        listOf(FormField.Account to form.accountId, FormField.ToAccount to form.toAccountId).forEach { (field, id) ->
            val account = id?.let(accounts::get)
            if (account != null && account.archived && id !in ownAccounts) {
                return SaveOutcome.Stay("儲存失敗，帳戶(${account.name})已封存，請重新選擇。", setOf(field))
            }
        }
        val category = form.categoryId?.let(categories::get)
        if (category != null && !category.enabled && form.categoryId != original?.categoryId) {
            return SaveOutcome.Stay("儲存失敗，分類(${category.name})已停用，請重新選擇。", setOf(FormField.Category))
        }
        val draft = TransactionDraft(
            type = form.type,
            date = form.date,
            amount = parseAmountText(form.amountText)!!,
            accountId = form.accountId,
            toAccountId = form.toAccountId,
            categoryId = form.categoryId,
            note = form.note,
        )
        if (!minimumConfirmed) {
            val lines = minimumBalanceLines(draft, original, editingId)
            if (lines.isNotEmpty()) return SaveOutcome.ConfirmMinimum(lines)
        }
        return try {
            if (editingId == null) {
                transactions.add(draft)
                SaveOutcome.Saved("新增成功，紀錄已儲存。")
            } else {
                transactions.edit(editingId, draft)
                SaveOutcome.Saved("儲存成功，紀錄已更新。")
            }
        } catch (e: DomainException) {
            if (e.error == DomainError.TransactionNotFound) SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。")
            else SaveOutcome.Stay("儲存失敗，請重新操作。")
        }
    }

    private fun minimumBalanceLines(draft: TransactionDraft, original: Transaction?, editingId: String?): List<MinimumBalanceLine> {
        val replacement = draft.toTransaction(id = editingId.orEmpty(), createdOrder = original?.createdOrder ?: 0)
        return balances.minimumBalanceBreaches(original, replacement).map {
            MinimumBalanceLine(
                accountName = it.account.name,
                balanceText = "儲存後餘額 ${MoneyFormat.twd(it.balanceAfter)}",
                minimumText = "存款下限 ${MoneyFormat.twd(requireNotNull(it.account.minimumBalance))}",
            )
        }
    }

    fun delete(id: String): DeleteOutcome {
        if (transactions.get(id) == null) return DeleteOutcome.GoBack("刪除失敗，此紀錄已不存在。")
        return try {
            transactions.delete(id)
            DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。")
        } catch (e: DomainException) {
            DeleteOutcome.Failed("刪除失敗，請重新操作。")
        }
    }
}

// Stage-2 screen logic of the record form: the state that the screen draws and the decisions of its dialogs.

/** How a field looks: normal, with a spinner (its options load), or dimmed (nothing can be chosen). */
enum class FieldLook { Normal, Loading, Dimmed }

/** One entry of a drop-down list or bottom sheet. */
data class RecordOption(val id: String, val label: String)

/** The error box above the form. [retryLabel] is set when the box offers 重試 (a failed read). */
data class RecordBanner(val text: String, val retryLabel: String?)

/** The minimum balance dialog (size S): the title, the sentence, one line per account, and the two buttons. */
data class MinimumDialogView(
    val title: String,
    val body: String,
    val lines: List<MinimumBalanceLine>,
    val backLabel: String,
    val confirmLabel: String,
)

/** The delete dialog (size S). [deleting] is the mask with both buttons off; [error] is the failure under the sentence. */
data class DeleteDialogView(
    val title: String,
    val body: String,
    val cancelLabel: String,
    val confirmLabel: String,
    val deleting: Boolean,
    val error: String?,
)

/** The delete dialog while it is open. */
data class RecordDeleteState(val deleting: Boolean, val error: String?)

/** What the model holds. A change of any value gives the screen a new [RecordFormView]. */
data class RecordFormState(
    /** Add: ready at once. Edit: loading until the record is read. */
    val recordLoad: LoadState,
    val form: TransactionForm,
    val options: LoadState,
    val saving: Boolean,
    val discardDialogOpen: Boolean,
    /** The lines of the open minimum balance dialog, or null when it is closed. */
    val minimumLines: List<MinimumBalanceLine>?,
    val deleteDialog: RecordDeleteState?,
    /** The failure of the last save, drawn as the box above the form until the next edit or save. */
    val saveError: String?,
    /** The target account was cleared because the source was changed to it: its message shows until a target is chosen. */
    val toAccountCleared: Boolean,
)

/**
 * Everything the record form screen draws, taken from [RecordFormModel.view] after each change. It is an immutable
 * value, so Compose compares it and redraws every field, message, dialog, and the save state at once.
 */
data class RecordFormView(
    val state: RecordFormState,
    val title: String,
    val recurringMark: Boolean,
    val banner: RecordBanner?,
    val typeLabel: String,
    val typeEnabled: Boolean,
    val typeDisabledTitle: String?,
    val dateLabel: String,
    val amountLabel: String,
    val amountPlaceholder: String,
    val accountLabel: String,
    val accountPlaceholder: String,
    val toAccountLabel: String,
    val toAccountPlaceholder: String,
    val categoryLabel: String,
    val categoryPlaceholder: String,
    val noteLabel: String,
    val notePlaceholder: String,
    val showsToAccount: Boolean,
    val showsCategory: Boolean,
    val accountOptions: List<RecordOption>,
    val toAccountOptions: List<RecordOption>,
    val categoryOptions: List<RecordOption>,
    val accountLook: FieldLook,
    val categoryLook: FieldLook,
    val accountSheetTitle: String,
    val toAccountSheetTitle: String,
    val categorySheetTitle: String,
    val noAccountsHint: String?,
    val noCategoriesHint: String?,
    val addAccountLinkLabel: String,
    val addCategoryLinkLabel: String,
    val amountError: String?,
    val toAccountError: String?,
    val noteError: String?,
    val noteCounter: String,
    val showsDelete: Boolean,
    val canSave: Boolean,
    val minimumDialog: MinimumDialogView?,
    val deleteDialog: DeleteDialogView?,
) {
    val form: TransactionForm get() = state.form
    val saving: Boolean get() = state.saving
    val discardDialogOpen: Boolean get() = state.discardDialogOpen

    /** True while the form fields can be drawn: the record of an edit is read. */
    val formReady: Boolean get() = state.recordLoad == LoadState.READY

    /** 儲存 keeps its normal colours under the saving mask, and takes no tap. */
    val saveButton: SaveButtonLook get() = saveButtonLook(canSave, saving)
}

sealed class RecordRead {
    data class Found(val record: Transaction) : RecordRead()

    /** The record does not exist any more. */
    data object Gone : RecordRead()

    data object Failed : RecordRead()
}

sealed class RecordOptionsRead {
    data class Loaded(
        val accounts: List<com.accountingapp.domain.account.Account>,
        val expenseCategories: List<Category>,
        val incomeCategories: List<Category>,
    ) : RecordOptionsRead()

    data object Failed : RecordOptionsRead()
}

/** The values of one save, taken when the user taps 儲存 or 仍要儲存 ([minimumConfirmed]). */
data class RecordSaveRequest(val form: TransactionForm, val editId: String?, val minimumConfirmed: Boolean)

enum class RecordCancelResult { Leave, ShowDiscardDialog, Ignored }

/**
 * Screen logic of the stage-2 add and edit form of a record. It has no Android types and does no waiting by itself.
 * Reads, the save and the delete run on the IO thread through [readRecord], [readOptions], [performSave] and
 * [performDelete]; they change no state. Everything else, and the `finish...` calls that apply a result, run on the
 * main thread. The stage-1 rules (validation, options, scenarios of a save) are those of [TransactionFormModel].
 */
class RecordFormModel(
    transactions: TransactionService,
    private val accounts: AccountService,
    categories: CategoryService,
    balances: BalanceService,
    private val today: () -> CalendarDate,
    private val editId: String? = null,
) {
    private val base = TransactionFormModel(transactions, accounts, categories, balances)
    private val transactions = transactions
    private val gate = ActionGate()
    private var original: Transaction? = null
    private var initialForm = TransactionForm.empty(today())
    private var snapshot: RecordOptionsRead.Loaded? = null
    private val categoriesService = categories

    var state: RecordFormState = RecordFormState(
        recordLoad = if (editId == null) LoadState.READY else LoadState.LOADING,
        form = initialForm,
        options = LoadState.LOADING,
        saving = false,
        discardDialogOpen = false,
        minimumLines = null,
        deleteDialog = null,
        saveError = null,
        toAccountCleared = false,
    )
        private set

    /** The immutable value that the screen draws. Take a new one after every change of the model. */
    fun view(): RecordFormView {
        val transfer = state.form.type == TransactionType.TRANSFER
        val errors = base.validate(state.form)
        return RecordFormView(
            state = state,
            title = titleFor(editId),
            recurringMark = original?.recurring == true,
            banner = banner,
            typeLabel = "類型 *",
            typeEnabled = typeEnabled,
            typeDisabledTitle = "建立後不可更改類型".takeIf { editId != null },
            dateLabel = "日期 *",
            amountLabel = "金額 *",
            amountPlaceholder = "請輸入金額",
            accountLabel = if (transfer) "轉出帳戶 *" else "帳戶 *",
            accountPlaceholder = if (transfer) "請選擇轉出帳戶" else "請選擇帳戶",
            toAccountLabel = "轉入帳戶 *",
            toAccountPlaceholder = "請選擇轉入帳戶",
            categoryLabel = "分類 *",
            categoryPlaceholder = "請選擇分類",
            noteLabel = "備註",
            notePlaceholder = "選填備註",
            showsToAccount = transfer,
            showsCategory = !transfer,
            accountOptions = accountOptions,
            toAccountOptions = toAccountOptions,
            categoryOptions = categoryOptions,
            accountLook = look(noAccountsHint != null),
            categoryLook = look(noCategoriesHint != null),
            accountSheetTitle = if (transfer) "選擇轉出帳戶" else "選擇帳戶",
            toAccountSheetTitle = "選擇轉入帳戶",
            categorySheetTitle = "選擇分類",
            noAccountsHint = noAccountsHint,
            noCategoriesHint = noCategoriesHint,
            addAccountLinkLabel = "前往新增帳戶",
            addCategoryLinkLabel = "前往新增分類",
            // As in stage 1, an amount message shows only once something is typed.
            amountError = if (state.form.amountText.isEmpty()) null else errors.amount,
            toAccountError = TO_ACCOUNT_REQUIRED.takeIf { transfer && state.form.toAccountId == null && state.toAccountCleared },
            noteError = errors.note,
            noteCounter = "${state.form.note.length} / ${TransactionService.MAX_NOTE_LENGTH}",
            showsDelete = editId != null,
            canSave = canSave,
            minimumDialog = state.minimumLines?.let {
                MinimumDialogView(MINIMUM_TITLE, MINIMUM_BODY, it, MINIMUM_BACK_LABEL, MINIMUM_CONFIRM_LABEL)
            },
            deleteDialog = state.deleteDialog?.let {
                DeleteDialogView(DELETE_TITLE, DELETE_BODY, DELETE_CANCEL_LABEL, DELETE_CONFIRM_LABEL, it.deleting, it.error)
            },
        )
    }

    // Entry

    /** Enters the form: an edit shows the loading state until [finishRecordRead]; the options always load. */
    fun open() {
        state = state.copy(
            recordLoad = if (editId == null) LoadState.READY else LoadState.LOADING,
            options = LoadState.LOADING,
        )
    }

    /** True while the screen still has to read the record of an edit. */
    val needsRecordRead: Boolean get() = editId != null && state.recordLoad == LoadState.LOADING

    /** True while the screen still has to read the options. */
    val needsOptionsRead: Boolean get() = state.options == LoadState.LOADING

    /** Reads the record of an edit. */
    fun readRecord(): RecordRead {
        val id = editId ?: return RecordRead.Failed
        return try {
            transactions.get(id)?.let { RecordRead.Found(it) } ?: RecordRead.Gone
        } catch (e: Exception) {
            rethrowCancellation(e)
            RecordRead.Failed
        }
    }

    /** Applies the read. Returns the error to show after going back, or null when the form stays. */
    fun finishRecordRead(read: RecordRead): String? = when (read) {
        RecordRead.Gone -> RECORD_GONE_ON_EDIT
        RecordRead.Failed -> {
            state = state.copy(recordLoad = LoadState.FAILED)
            null
        }
        is RecordRead.Found -> {
            val record = read.record
            val form = TransactionForm(
                record.type, record.date, record.amount.toString(), record.accountId, record.toAccountId, record.categoryId, record.note,
            )
            original = record
            initialForm = form
            state = state.copy(recordLoad = LoadState.READY, form = form)
            null
        }
    }

    /** Reads the accounts and categories that the lists show. */
    fun readOptions(): RecordOptionsRead = try {
        RecordOptionsRead.Loaded(
            accounts = accounts.list(includeArchived = true),
            expenseCategories = categoriesService.list(CategoryType.EXPENSE),
            incomeCategories = categoriesService.list(CategoryType.INCOME),
        )
    } catch (e: Exception) {
        rethrowCancellation(e)
        RecordOptionsRead.Failed
    }

    fun finishOptionsRead(read: RecordOptionsRead) {
        when (read) {
            is RecordOptionsRead.Loaded -> {
                snapshot = read
                state = state.copy(options = LoadState.READY)
            }
            RecordOptionsRead.Failed -> state = state.copy(options = LoadState.FAILED)
        }
    }

    /** The click on 重試: what failed loads again (the caller then reads it). False when nothing failed or a save runs. */
    fun tapRetry(): Boolean {
        if (state.saving) return false
        val recordFailed = state.recordLoad == LoadState.FAILED
        val optionsFailed = state.options == LoadState.FAILED
        if (!recordFailed && !optionsFailed) return false
        state = state.copy(
            recordLoad = if (recordFailed) LoadState.LOADING else state.recordLoad,
            options = if (optionsFailed) LoadState.LOADING else state.options,
        )
        return true
    }

    private val banner: RecordBanner?
        get() = when {
            state.recordLoad == LoadState.FAILED || state.options == LoadState.FAILED -> RecordBanner(QUERY_FAILED_MESSAGE, RETRY_LABEL)
            else -> state.saveError?.let { RecordBanner(it, null) }
        }

    // Fields and their options

    private val typeEnabled: Boolean get() = editId == null

    private val optionsReady: Boolean get() = state.options == LoadState.READY && state.recordLoad == LoadState.READY

    /** The accounts of the edited record that the form still has chosen: after another choice, the original leaves the options. */
    private val keptAccountIds: Set<String>
        get() = setOfNotNull(original?.accountId, original?.toAccountId) intersect setOfNotNull(state.form.accountId, state.form.toAccountId)

    /** The active accounts, and the archived accounts that the edited record uses and the form still has chosen. Sorted by name. */
    private val accountOptions: List<RecordOption>
        get() = snapshot?.accounts.orEmpty().selectableAccounts(keptAccountIds).map { RecordOption(it.id, it.name) }

    private val toAccountOptions: List<RecordOption> get() = accountOptions.filter { it.id != state.form.accountId }

    /** The enabled categories of the type in creation order, and the disabled category that the edited record uses and the form still has chosen. */
    private val categoryOptions: List<RecordOption>
        get() {
            val all = when (state.form.type) {
                TransactionType.EXPENSE -> snapshot?.expenseCategories
                TransactionType.INCOME -> snapshot?.incomeCategories
                TransactionType.TRANSFER -> null
            }.orEmpty()
            val keep = original?.categoryId?.takeIf { it == state.form.categoryId }
            return all.selectableCategories(keep).map { RecordOption(it.id, it.name) }
        }

    /** Shown under the account fields when no account can be chosen: none is active (a transfer needs two). */
    private val noAccountsHint: String?
        get() {
            if (!optionsReady || snapshot == null) return null
            val needed = if (state.form.type == TransactionType.TRANSFER) 2 else 1
            return NO_ACCOUNTS_HINT.takeIf { accountOptions.size < needed }
        }

    /** Shown under the category field of an expense or income when no enabled category of the type exists. */
    private val noCategoriesHint: String?
        get() {
            if (!optionsReady || snapshot == null || state.form.type == TransactionType.TRANSFER) return null
            return NO_CATEGORIES_HINT.takeIf { categoryOptions.isEmpty() }
        }

    private fun look(dimmed: Boolean): FieldLook = when {
        state.options == LoadState.LOADING -> FieldLook.Loading
        dimmed -> FieldLook.Dimmed
        else -> FieldLook.Normal
    }

    /** The click on 前往新增帳戶: leaves the form, the input is not kept. Null when the link is not shown. */
    fun tapAddAccountLink(): FormLink? = FormLink.ToAddAccount.takeIf { noAccountsHint != null }

    /** The click on 前往新增分類: leaves the form to the category list with the add dialog on the current type. */
    fun tapAddCategoryLink(): FormLink? {
        if (noCategoriesHint == null) return null
        val type = if (state.form.type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        return FormLink.ToAddCategory(type)
    }

    // Edits of the form

    private val editable: Boolean
        get() = !state.saving && state.recordLoad == LoadState.READY && !dialogOpen

    private val dialogOpen: Boolean get() = state.discardDialogOpen || state.minimumLines != null || state.deleteDialog != null

    private fun change(toAccountCleared: Boolean = false, block: (TransactionForm) -> TransactionForm) {
        if (editable) state = state.copy(form = block(state.form), saveError = null, toAccountCleared = toAccountCleared)
    }

    /** Switching the type clears the account, category, source, and target. Not possible in an edit. */
    fun setType(type: TransactionType) {
        if (!typeEnabled || type == state.form.type) return
        change { base.switchType(it, type) }
    }

    fun setDate(date: CalendarDate) = change(state.toAccountCleared) { it.copy(date = date) }

    fun setAmount(text: String) = change(state.toAccountCleared) { it.copy(amountText = text) }

    fun setNote(text: String) = change(state.toAccountCleared) { it.copy(note = text) }

    /** Choosing the source account clears an equal target; the target then shows its required message. */
    fun selectAccount(id: String) {
        if (accountOptions.none { it.id == id }) return
        val clearsTarget = state.form.type == TransactionType.TRANSFER && state.form.toAccountId == id
        change(toAccountCleared = clearsTarget || state.toAccountCleared) { base.selectFromAccount(it, id) }
    }

    fun selectToAccount(id: String) {
        if (toAccountOptions.none { it.id == id }) return
        change { it.copy(toAccountId = id) }
    }

    fun selectCategory(id: String) {
        if (categoryOptions.none { it.id == id }) return
        change(state.toAccountCleared) { it.copy(categoryId = id) }
    }

    /**
     * Save looks on when every field is valid and filled, the options are read, and an account and a category can be
     * chosen. It stays on under the mask and under a dialog, as the frames draw it; [beginSave] checks both itself.
     */
    private val canSave: Boolean
        get() = optionsReady && noAccountsHint == null && noCategoriesHint == null && base.validate(state.form).canSave

    // Cancel, back arrow and system back

    /** The click on 取消, `arrow_back`, or the system back key. */
    fun tapCancel(): RecordCancelResult {
        if (state.saving || dialogOpen) return RecordCancelResult.Ignored
        if (state.recordLoad != LoadState.READY || state.form == initialForm) return RecordCancelResult.Leave
        state = state.copy(discardDialogOpen = true)
        return RecordCancelResult.ShowDiscardDialog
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
     * The click on 儲存: the mask covers the form until [finishSave]. Null when nothing starts: the form cannot be
     * saved, a save runs, or a save already ended and the screen is leaving.
     */
    fun beginSave(): RecordSaveRequest? {
        if (state.saving || dialogOpen || !canSave || !gate.tryStart()) return null
        state = state.copy(saving = true, saveError = null)
        return RecordSaveRequest(state.form, editId, minimumConfirmed = false)
    }

    /** Saves by the scenarios of the page document (see [TransactionFormModel.save]). */
    fun performSave(request: RecordSaveRequest): SaveOutcome = try {
        base.save(request.form, request.editId, request.minimumConfirmed)
    } catch (e: Exception) {
        rethrowCancellation(e)
        saveFailedOutcome()
    }

    /** The outcome of a failure that no check named, also for an error that the screen caught (the database cannot open). */
    fun saveFailedOutcome(): SaveOutcome = SaveOutcome.Stay(SAVE_FAILED_MESSAGE)

    /**
     * Applies the outcome: the mask ends. A failure that stays clears the fields it names and shows its message above
     * the form; the minimum balance outcome opens the dialog.
     */
    fun finishSave(outcome: SaveOutcome): SaveOutcome {
        gate.finish(
            when (outcome) {
                is SaveOutcome.Saved -> ActionOutcome.Success(outcome.message)
                is SaveOutcome.GoBack -> ActionOutcome.Failure(outcome.message, retryable = false)
                is SaveOutcome.Stay -> ActionOutcome.Failure(outcome.message, retryable = true)
                // The form stays and the user decides in the dialog, so the gate opens again.
                is SaveOutcome.ConfirmMinimum -> ActionOutcome.Failure("", retryable = true)
            },
        )
        var next = state.copy(saving = false)
        when (outcome) {
            is SaveOutcome.Stay -> {
                val form = next.form
                next = next.copy(
                    form = form.copy(
                        accountId = form.accountId.takeUnless { FormField.Account in outcome.clear },
                        toAccountId = form.toAccountId.takeUnless { FormField.ToAccount in outcome.clear },
                        categoryId = form.categoryId.takeUnless { FormField.Category in outcome.clear },
                    ),
                    saveError = outcome.message,
                )
            }
            is SaveOutcome.ConfirmMinimum -> next = next.copy(minimumLines = outcome.lines)
            is SaveOutcome.Saved, is SaveOutcome.GoBack -> Unit
        }
        state = next
        return outcome
    }

    // Minimum balance dialog

    /** 返回修改: the dialog closes, the form stays with its input, nothing is saved. */
    fun tapKeepEditing() {
        if (state.minimumLines != null && !state.saving) state = state.copy(minimumLines = null)
    }

    /**
     * 仍要儲存: the dialog closes and the mask covers the form. The request saves without asking again, by the same
     * scenarios as 儲存. Null when the dialog is not open or a save runs.
     */
    fun tapSaveAnyway(): RecordSaveRequest? {
        if (state.minimumLines == null || state.saving || !gate.tryStart()) return null
        state = state.copy(minimumLines = null, saving = true, saveError = null)
        return RecordSaveRequest(state.form, editId, minimumConfirmed = true)
    }

    // Delete

    /** The click on 刪除 (an edit only): the delete dialog opens. */
    fun tapDelete(): Boolean {
        if (editId == null || state.recordLoad != LoadState.READY || state.saving || dialogOpen) return false
        state = state.copy(deleteDialog = RecordDeleteState(deleting = false, error = null))
        return true
    }

    /** 取消 in the delete dialog. False while the delete runs. */
    fun cancelDelete(): Boolean {
        val dialog = state.deleteDialog ?: return false
        if (dialog.deleting) return false
        state = state.copy(deleteDialog = null)
        return true
    }

    /**
     * 確認 in the delete dialog: the mask covers the dialog and both buttons are off until [finishDelete].
     * Returns the id to delete, or null when nothing starts.
     */
    fun beginDelete(): String? {
        val dialog = state.deleteDialog ?: return null
        val id = editId ?: return null
        if (dialog.deleting || !gate.tryStart()) return null
        state = state.copy(deleteDialog = RecordDeleteState(deleting = true, error = null))
        return id
    }

    /** Deletes by the scenarios of the page document (see [TransactionFormModel.delete]). */
    fun performDelete(id: String): DeleteOutcome = try {
        base.delete(id)
    } catch (e: Exception) {
        rethrowCancellation(e)
        deleteFailedOutcome()
    }

    fun deleteFailedOutcome(): DeleteOutcome = DeleteOutcome.Failed(DELETE_FAILED_MESSAGE)

    /** Applies the outcome: a failure keeps the dialog open with its message; the other outcomes close it. */
    fun finishDelete(outcome: DeleteOutcome): DeleteOutcome {
        gate.finish(
            when (outcome) {
                is DeleteOutcome.Deleted -> ActionOutcome.Success(outcome.message)
                is DeleteOutcome.GoBack -> ActionOutcome.Failure(outcome.message, retryable = false)
                is DeleteOutcome.Failed -> ActionOutcome.Failure(outcome.message, retryable = true)
            },
        )
        state = state.copy(
            deleteDialog = (outcome as? DeleteOutcome.Failed)?.let { RecordDeleteState(deleting = false, error = it.message) },
        )
        return outcome
    }

    companion object {
        const val DISCARD_TITLE = "捨棄變更"
        const val DISCARD_BODY = "尚有未儲存的變更，是否確認離開？"
        const val DISCARD_CANCEL_LABEL = "取消"
        const val DISCARD_CONFIRM_LABEL = "確認"

        const val MINIMUM_TITLE = "餘額低於存款下限"
        const val MINIMUM_BODY = "儲存後，下列帳戶的餘額將低於存款下限，是否仍要儲存？"
        const val MINIMUM_BACK_LABEL = "返回修改"
        const val MINIMUM_CONFIRM_LABEL = "仍要儲存"

        const val DELETE_TITLE = "刪除"
        const val DELETE_BODY = "是否確認刪除此筆紀錄？刪除後無法復原，相關帳戶餘額將重新計算。"
        const val DELETE_CANCEL_LABEL = "取消"
        const val DELETE_CONFIRM_LABEL = "確認"

        /** The text of the recurring mark, drawn after the `repeat` icon. */
        const val RECURRING_MARK_LABEL = "週期"

        const val RETRY_LABEL = "重試"
        const val SAVE_FAILED_MESSAGE = "儲存失敗，請重新操作。"
        private const val DELETE_FAILED_MESSAGE = "刪除失敗，請重新操作。"
        private const val RECORD_GONE_ON_EDIT = "編輯失敗，此紀錄已不存在。"
        private const val TO_ACCOUNT_REQUIRED = "請選擇轉入帳戶"
        private const val NO_ACCOUNTS_HINT = "尚無可用帳戶，請先新增帳戶。"
        private const val NO_CATEGORIES_HINT = "尚無可用分類，請先新增分類。"

        /** The page title for an add (null) or an edit form. */
        fun titleFor(editId: String?): String = if (editId == null) "新增收支紀錄" else "編輯收支紀錄"
    }
}
