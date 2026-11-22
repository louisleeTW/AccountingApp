package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType

/** The fields that can show a validation message. */
enum class RecurringField { Amount, Account, ToAccount, Category, Period, StartDate, Note }

/** What the user typed and picked. [accountId] is the source account of a transfer. A null id or period is "not chosen". */
data class RecurringForm(
    val type: TransactionType = TransactionType.EXPENSE,
    val amountText: String = "",
    val accountId: String? = null,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val period: RecurringPeriod? = null,
    val startDate: CalendarDate? = null,
    val note: String = "",
)

/**
 * The validation messages of a form, by field. A [missing] field is a required field that is not filled: its message
 * is held, but the page does not draw it (the frames show no message for an empty required field), and save stays off.
 */
data class RecurringFormCheck(val messages: Map<RecurringField, String>, val missing: Set<RecurringField>)

/** One entry of a drop-down list. */
data class RecurringOption(val id: String, val label: String)

enum class LoadState { LOADING, FAILED, READY }

/**
 * What the form shows. [ruleLoading] is true while the rule of an edit is read (the form area shows the loading
 * indicator). [saving] is the mask over the form.
 */
data class RecurringFormState(
    val ruleLoading: Boolean,
    val form: RecurringForm,
    val options: LoadState,
    val saving: Boolean,
    val discardDialogOpen: Boolean,
)

/**
 * Everything the form screen draws, taken from [RecurringFormModel.view] after each change. It is an immutable value,
 * so Compose can compare it and redraw every field, message, hint, option list, and the save state at once.
 */
data class RecurringFormView(
    val state: RecurringFormState,
    val optionsError: String?,
    val retryLabel: String,
    val typeEnabled: Boolean,
    val typeDisabledTitle: String?,
    val accountLabel: String,
    val accountPlaceholder: String,
    val showsToAccount: Boolean,
    val showsCategory: Boolean,
    val accountOptions: List<RecurringOption>,
    val toAccountOptions: List<RecurringOption>,
    val categoryOptions: List<RecurringOption>,
    val periodOptions: List<RecurringOption>,
    val accountFieldEnabled: Boolean,
    val categoryFieldEnabled: Boolean,
    val optionsLoading: Boolean,
    val accountHint: String?,
    val toAccountHint: String?,
    val categoryHint: String?,
    val noAccountsHint: String?,
    val noCategoriesHint: String?,
    val addAccountLinkLabel: String,
    val addCategoryLinkLabel: String,
    val startDateEnabled: Boolean,
    val startDateDisabledTitle: String?,
    /** The message drawn under each field (a required field that is not filled has none). */
    val errors: Map<RecurringField, String>,
    val canSave: Boolean,
) {
    val form: RecurringForm get() = state.form
    val saving: Boolean get() = state.saving
    val discardDialogOpen: Boolean get() = state.discardDialogOpen

    /** 儲存 keeps its normal colours while the save runs, and takes no tap. */
    val saveButton: SaveButtonLook get() = saveButtonLook(canSave, saving)
}

sealed class RecurringRuleRead {
    data class Found(val rule: RecurringRule) : RecurringRuleRead()

    /** The form cannot open: go back to the list and show [message] as an error. */
    data class Leave(val message: String) : RecurringRuleRead()
}

sealed class RecurringOptionsRead {
    data class Loaded(
        val accounts: List<Account>,
        val expenseCategories: List<Category>,
        val incomeCategories: List<Category>,
    ) : RecurringOptionsRead()

    data object Failed : RecurringOptionsRead()
}

/** The values of one save, taken when the user taps save. */
data class RecurringSaveRequest(val form: RecurringForm, val editId: String?)

sealed class RecurringSaveOutcome {
    /** Return to the list and show [message] as a success. */
    data class Saved(val message: String) : RecurringSaveOutcome()

    /** Return to the list (it reloads) and show [message] as an error. */
    data class GoBack(val message: String) : RecurringSaveOutcome()

    /** Stay on the form, keep the input except the fields in [clear], and show [message] as an error. */
    data class Stay(val message: String, val clear: Set<RecurringField> = emptySet()) : RecurringSaveOutcome()
}

enum class RecurringCancelResult { Leave, ShowDiscardDialog, Ignored }

/** A link of the form that leaves it without keeping the input. */
sealed class FormLink {
    data object ToAddAccount : FormLink()

    /** The category list opens with the add category dialog on [type]. */
    data class ToAddCategory(val type: CategoryType) : FormLink()
}

/**
 * Screen logic of the add and edit form of a recurring rule. It has no Android types and does no waiting by itself.
 * Reads and the save run on the IO thread through [readRule], [readOptions] and [performSave]; they change no state.
 * Everything else, and the `finish...` calls that apply a result, run on the main thread.
 */
class RecurringFormModel(
    private val rules: RecurringService,
    private val accounts: AccountService,
    private val categories: CategoryService,
    private val today: () -> CalendarDate,
    private val editId: String? = null,
) {
    private val gate = ActionGate()
    private var original: RecurringRule? = null
    private var initialForm = RecurringForm()
    private var snapshot: RecurringOptionsRead.Loaded? = null

    var state: RecurringFormState = RecurringFormState(
        ruleLoading = editId != null,
        form = RecurringForm(),
        options = LoadState.LOADING,
        saving = false,
        discardDialogOpen = false,
    )
        private set

    val title: String get() = titleFor(editId)

    /** The immutable value that the screen draws. Take a new one after every change of the model. */
    fun view(): RecurringFormView {
        val transfer = state.form.type == TransactionType.TRANSFER
        return RecurringFormView(
            state = state,
            optionsError = optionsError,
            retryLabel = retryLabel,
            typeEnabled = typeEnabled,
            typeDisabledTitle = typeDisabledTitle,
            accountLabel = if (transfer) "轉出帳戶 *" else "帳戶 *",
            accountPlaceholder = accountPlaceholder(transfer),
            showsToAccount = transfer,
            showsCategory = !transfer,
            accountOptions = accountOptions,
            toAccountOptions = toAccountOptions,
            categoryOptions = categoryOptions,
            periodOptions = periodOptions,
            accountFieldEnabled = accountFieldEnabled,
            categoryFieldEnabled = categoryFieldEnabled,
            optionsLoading = optionsLoading,
            accountHint = accountHint,
            toAccountHint = toAccountHint,
            categoryHint = categoryHint,
            noAccountsHint = noAccountsHint,
            noCategoriesHint = noCategoriesHint,
            addAccountLinkLabel = addAccountLinkLabel,
            addCategoryLinkLabel = addCategoryLinkLabel,
            startDateEnabled = startDateEnabled,
            startDateDisabledTitle = startDateDisabledTitle,
            errors = RecurringField.entries.mapNotNull { field -> shownError(field)?.let { field to it } }.toMap(),
            canSave = canSave,
        )
    }

    // Entry

    /** Enters the form: an edit shows the loading indicator until [finishRuleRead]; options always load. */
    fun open(): RecurringFormState {
        state = state.copy(ruleLoading = editId != null, options = LoadState.LOADING)
        return state
    }

    /** Reads the rule of an edit. */
    fun readRule(): RecurringRuleRead {
        val id = editId ?: return RecurringRuleRead.Leave(QUERY_FAILED_MESSAGE)
        return try {
            rules.get(id)?.let { RecurringRuleRead.Found(it) } ?: RecurringRuleRead.Leave(RULE_GONE_ON_EDIT)
        } catch (e: Exception) {
            rethrowCancellation(e)
            RecurringRuleRead.Leave(QUERY_FAILED_MESSAGE)
        }
    }

    /** Applies the read of the rule. Returns the error to show after going back to the list, or null when the form opened. */
    fun finishRuleRead(read: RecurringRuleRead): String? = when (read) {
        is RecurringRuleRead.Leave -> read.message
        is RecurringRuleRead.Found -> {
            val rule = read.rule
            val form = RecurringForm(
                type = rule.type,
                amountText = rule.amount.toString(),
                accountId = rule.accountId,
                toAccountId = rule.toAccountId,
                categoryId = rule.categoryId,
                period = rule.period,
                startDate = rule.startDate,
                note = rule.note,
            )
            original = rule
            initialForm = form
            state = state.copy(ruleLoading = false, form = form)
            null
        }
    }

    /** Reads the accounts and categories that the drop-downs show. */
    fun readOptions(): RecurringOptionsRead = try {
        RecurringOptionsRead.Loaded(
            accounts = accounts.list(includeArchived = true),
            expenseCategories = categories.list(CategoryType.EXPENSE),
            incomeCategories = categories.list(CategoryType.INCOME),
        )
    } catch (e: Exception) {
        rethrowCancellation(e)
        RecurringOptionsRead.Failed
    }

    fun finishOptionsRead(read: RecurringOptionsRead) {
        when (read) {
            is RecurringOptionsRead.Loaded -> {
                snapshot = read
                state = state.copy(options = LoadState.READY)
            }
            RecurringOptionsRead.Failed -> state = state.copy(options = LoadState.FAILED)
        }
    }

    /** The error above the form after a failed read of the options, with [retryLabel] as the button. */
    val optionsError: String? get() = QUERY_FAILED_MESSAGE.takeIf { state.options == LoadState.FAILED }
    val retryLabel: String get() = "重試"

    /** The click on 重試: the options load again (the caller then reads them). False when there is nothing to retry. */
    fun tapRetry(): Boolean {
        if (state.options != LoadState.FAILED || state.saving || state.ruleLoading) return false
        state = state.copy(options = LoadState.LOADING)
        return true
    }

    // Fields and their options

    val typeEnabled: Boolean get() = editId == null
    val typeDisabledTitle: String? get() = "建立後不可更改類型".takeIf { editId != null }

    private val startDateLocked: Boolean get() = original?.generated == true
    val startDateEnabled: Boolean get() = !startDateLocked
    val startDateDisabledTitle: String? get() = "已產生紀錄，不可更改起始日".takeIf { startDateLocked }

    val optionsLoading: Boolean get() = state.options == LoadState.LOADING

    /** The account drop-downs are on when the options are read, an account can be chosen, and no save runs. */
    val accountFieldEnabled: Boolean get() = optionsReady && noAccountsHint == null && !state.saving
    val categoryFieldEnabled: Boolean get() = optionsReady && noCategoriesHint == null && !state.saving

    private val optionsReady: Boolean get() = state.options == LoadState.READY && !state.ruleLoading

    private val ownAccountIds: Set<String> get() = setOfNotNull(original?.accountId, original?.toAccountId)

    /** The active accounts, and the archived source account that the edited rule already uses (with the archived mark). */
    val accountOptions: List<RecurringOption>
        get() = snapshot?.accounts.orEmpty().filter { !it.archived || it.id == original?.accountId }.map { accountOption(it) }

    /**
     * The options of the target of a transfer: the active accounts and the archived target account that the edited
     * rule already uses, without the chosen source.
     */
    val toAccountOptions: List<RecurringOption>
        get() = snapshot?.accounts.orEmpty()
            .filter { (!it.archived || it.id == original?.toAccountId) && it.id != state.form.accountId }
            .map { accountOption(it) }

    /** The enabled categories of the type, and the disabled category that the edited rule already uses. */
    val categoryOptions: List<RecurringOption>
        get() = categoriesOfType(state.form.type).filter { it.enabled || it.id == original?.categoryId }.map { categoryOption(it) }

    val periodOptions: List<RecurringOption> = RecurringPeriod.entries.map { RecurringOption(it.name, periodLabel(it)) }

    val accountHint: String? get() = ARCHIVED_ACCOUNT_HINT.takeIf { isArchived(state.form.accountId) }
    val toAccountHint: String? get() = ARCHIVED_ACCOUNT_HINT.takeIf { isArchived(state.form.toAccountId) }
    val categoryHint: String? get() = DISABLED_CATEGORY_HINT.takeIf { isDisabled(state.form.categoryId) }

    /**
     * Shown under the account fields when no account can be chosen: none is active (a transfer needs two). It does not
     * apply while an edited rule still uses an archived account: that field shows the current account.
     */
    val noAccountsHint: String?
        get() {
            val loaded = snapshot?.takeIf { optionsReady } ?: return null
            val active = loaded.accounts.count { !it.archived }
            val needed = if (state.form.type == TransactionType.TRANSFER) 2 else 1
            val keepsArchived = ownAccountIds.any { isArchived(it) }
            return NO_ACCOUNTS_HINT.takeIf { active < needed && !keepsArchived }
        }

    val addAccountLinkLabel: String get() = "前往新增帳戶"

    /** Shown under the category field of an expense or income when no enabled category of the type exists. */
    val noCategoriesHint: String?
        get() {
            if (!optionsReady || state.form.type == TransactionType.TRANSFER) return null
            val enabled = categoriesOfType(state.form.type).any { it.enabled }
            return NO_CATEGORIES_HINT.takeIf { !enabled && !isDisabled(original?.categoryId) }
        }

    val addCategoryLinkLabel: String get() = "前往新增分類"

    /** The click on 前往新增帳戶: leaves the form, the input is not kept. Null when the link is not shown. */
    fun tapAddAccountLink(): FormLink? =
        FormLink.ToAddAccount.takeIf { noAccountsHint != null && !state.saving }

    /** The click on 前往新增分類: leaves the form to the category list with the add dialog on the current type. */
    fun tapAddCategoryLink(): FormLink? {
        if (noCategoriesHint == null || state.saving) return null
        val type = if (state.form.type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        return FormLink.ToAddCategory(type)
    }

    // Edits of the form

    private val editable: Boolean get() = !state.saving && !state.ruleLoading

    private fun change(block: (RecurringForm) -> RecurringForm) {
        if (editable) state = state.copy(form = block(state.form))
    }

    /** Switching the type clears the account, category, source, and target. Not possible in an edit. */
    fun setType(type: TransactionType) {
        if (!typeEnabled || type == state.form.type) return
        change { it.copy(type = type, accountId = null, toAccountId = null, categoryId = null) }
    }

    fun setAmount(text: String) = change { it.copy(amountText = text) }

    fun selectAccount(id: String) {
        if (accountOptions.none { it.id == id }) return
        change { it.copy(accountId = id, toAccountId = it.toAccountId.takeIf { to -> to != id }) }
    }

    fun selectToAccount(id: String) {
        if (toAccountOptions.none { it.id == id }) return
        change { it.copy(toAccountId = id) }
    }

    fun selectCategory(id: String) {
        if (categoryOptions.none { it.id == id }) return
        change { it.copy(categoryId = id) }
    }

    fun selectPeriod(period: RecurringPeriod) = change { it.copy(period = period) }

    /** Ignored while the start date is off (the rule generated a record). */
    fun selectStartDate(date: CalendarDate) {
        if (startDateLocked) return
        change { it.copy(startDate = date) }
    }

    fun setNote(text: String) = change { it.copy(note = text) }

    // Validation

    val check: RecurringFormCheck get() = check(state.form)

    /** The message that the page draws under [field], or null. A required field that is not filled draws none. */
    fun shownError(field: RecurringField): String? = check.let { if (field in it.missing) null else it.messages[field] }

    /** Save is on when every field is valid and filled, the options are read, an account and a category can be chosen. */
    val canSave: Boolean
        get() = !state.saving && optionsReady && noAccountsHint == null && noCategoriesHint == null && check.messages.isEmpty()

    private fun check(form: RecurringForm): RecurringFormCheck {
        val messages = linkedMapOf<RecurringField, String>()
        val missing = linkedSetOf<RecurringField>()
        fun markMissing(field: RecurringField, message: String) {
            messages[field] = message
            missing += field
        }
        val transfer = form.type == TransactionType.TRANSFER
        if (form.amountText.isBlank()) {
            markMissing(RecurringField.Amount, "請輸入金額")
        } else {
            amountTextError(form.amountText)?.let { messages[RecurringField.Amount] = it }
        }
        if (form.accountId == null) markMissing(RecurringField.Account, accountPlaceholder(transfer))
        if (transfer && form.toAccountId == null) markMissing(RecurringField.ToAccount, "請選擇轉入帳戶")
        if (!transfer && form.categoryId == null) markMissing(RecurringField.Category, "請選擇分類")
        if (form.period == null) markMissing(RecurringField.Period, "請選擇週期")
        val start = form.startDate
        if (start == null) {
            markMissing(RecurringField.StartDate, "請選擇起始日")
        } else if (start != original?.startDate && start < today()) {
            // Only a date that the user picked is checked: an edited rule may keep an original date before today.
            messages[RecurringField.StartDate] = "起始日不可早於今天"
        }
        if (form.note.length > TransactionService.MAX_NOTE_LENGTH) messages[RecurringField.Note] = "備註不可超過 100 字"
        return RecurringFormCheck(messages, missing)
    }

    // Cancel, back arrow and system back

    /** The click on 取消, `arrow_back`, or the system back key. */
    fun tapCancel(): RecurringCancelResult {
        if (state.saving || state.discardDialogOpen) return RecurringCancelResult.Ignored
        if (state.ruleLoading || state.form == initialForm) return RecurringCancelResult.Leave
        state = state.copy(discardDialogOpen = true)
        return RecurringCancelResult.ShowDiscardDialog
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
    fun beginSave(): RecurringSaveRequest? {
        if (!canSave || !gate.tryStart()) return null
        state = state.copy(saving = true, discardDialogOpen = false)
        return RecurringSaveRequest(state.form, editId)
    }

    /**
     * Saves by the scenarios of the page document, from the top, and the first match ends it: rule gone, an account
     * archived since the choice, a category disabled since the choice, a failed write, then the success messages.
     */
    fun performSave(request: RecurringSaveRequest): RecurringSaveOutcome {
        val form = request.form
        return try {
            if (check(form).messages.isNotEmpty()) return saveFailedOutcome()
            val stored = request.editId?.let { id -> rules.get(id) ?: return RecurringSaveOutcome.GoBack(RULE_GONE_ON_SAVE) }
            archivedAccountOutcome(form, stored)?.let { return it }
            disabledCategoryOutcome(form, stored)?.let { return it }
            val transfer = form.type == TransactionType.TRANSFER
            val draft = RecurringRuleDraft(
                type = form.type,
                amount = parseAmountText(form.amountText) ?: return saveFailedOutcome(),
                accountId = form.accountId,
                toAccountId = form.toAccountId.takeIf { transfer },
                categoryId = form.categoryId.takeIf { !transfer },
                period = form.period ?: return saveFailedOutcome(),
                startDate = form.startDate ?: return saveFailedOutcome(),
                note = form.note,
            )
            val result = if (stored == null) rules.create(draft, today()) else rules.update(stored.id, draft, today())
            RecurringSaveOutcome.Saved(successMessage(stored == null, result.generated))
        } catch (e: DomainException) {
            if (e.error == DomainError.RecurringRuleNotFound) RecurringSaveOutcome.GoBack(RULE_GONE_ON_SAVE) else saveFailedOutcome()
        } catch (e: Exception) {
            rethrowCancellation(e)
            saveFailedOutcome()
        }
    }

    /** The outcome of a failure that no check named, also for an error that the screen caught (the database cannot open). */
    fun saveFailedOutcome(): RecurringSaveOutcome = RecurringSaveOutcome.Stay(SAVE_FAILED_MESSAGE)

    /** Applies the outcome: the mask ends, and a failure that stays clears the fields it names. */
    fun finishSave(outcome: RecurringSaveOutcome): RecurringSaveOutcome {
        gate.finish(
            when (outcome) {
                is RecurringSaveOutcome.Saved -> ActionOutcome.Success(outcome.message)
                is RecurringSaveOutcome.GoBack -> ActionOutcome.Failure(outcome.message, retryable = false)
                is RecurringSaveOutcome.Stay -> ActionOutcome.Failure(outcome.message, retryable = true)
            },
        )
        var form = state.form
        if (outcome is RecurringSaveOutcome.Stay) {
            form = form.copy(
                accountId = form.accountId.takeUnless { RecurringField.Account in outcome.clear },
                toAccountId = form.toAccountId.takeUnless { RecurringField.ToAccount in outcome.clear },
                categoryId = form.categoryId.takeUnless { RecurringField.Category in outcome.clear },
            )
        }
        state = state.copy(form = form, saving = false)
        return outcome
    }

    private fun archivedAccountOutcome(form: RecurringForm, stored: RecurringRule?): RecurringSaveOutcome.Stay? {
        // Each field keeps only its own stored account: the archived source is not a free choice for the target.
        val chosen = listOf(Triple(RecurringField.Account, form.accountId, stored?.accountId)) +
            listOf(Triple(RecurringField.ToAccount, form.toAccountId, stored?.toAccountId))
                .filter { form.type == TransactionType.TRANSFER }
        for ((field, id, own) in chosen) {
            val account = id?.let(accounts::get) ?: continue
            if (account.archived && id != own) {
                return RecurringSaveOutcome.Stay("儲存失敗，帳戶(${account.name})已封存，請重新選擇。", setOf(field))
            }
        }
        return null
    }

    private fun disabledCategoryOutcome(form: RecurringForm, stored: RecurringRule?): RecurringSaveOutcome.Stay? {
        if (form.type == TransactionType.TRANSFER) return null
        val id = form.categoryId ?: return null
        val category = categories.get(id) ?: return null
        if (category.enabled || id == stored?.categoryId) return null
        return RecurringSaveOutcome.Stay("儲存失敗，分類(${category.name})已停用，請重新選擇。", setOf(RecurringField.Category))
    }

    private fun successMessage(created: Boolean, generated: Int): String = when {
        created && generated > 0 -> "儲存成功，已建立此週期紀錄規則，並產生 $generated 筆紀錄。"
        created -> "儲存成功，已建立此週期紀錄規則。"
        generated > 0 -> "儲存成功，此週期紀錄規則已更新，並產生 $generated 筆紀錄。"
        else -> "儲存成功，此週期紀錄規則已更新。"
    }

    // Helpers

    private fun categoriesOfType(type: TransactionType): List<Category> = when (type) {
        TransactionType.EXPENSE -> snapshot?.expenseCategories.orEmpty()
        TransactionType.INCOME -> snapshot?.incomeCategories.orEmpty()
        TransactionType.TRANSFER -> emptyList()
    }

    private fun isArchived(accountId: String?): Boolean =
        accountId != null && snapshot?.accounts?.firstOrNull { it.id == accountId }?.archived == true

    private fun isDisabled(categoryId: String?): Boolean {
        if (categoryId == null) return false
        val all = snapshot?.let { it.expenseCategories + it.incomeCategories }.orEmpty()
        return all.firstOrNull { it.id == categoryId }?.enabled == false
    }

    private fun accountOption(account: Account) =
        RecurringOption(account.id, if (account.archived) "${account.name}（已封存）" else account.name)

    private fun categoryOption(category: Category) =
        RecurringOption(category.id, if (category.enabled) category.name else "${category.name}（已停用）")

    companion object {
        const val DISCARD_TITLE = "捨棄變更"
        const val DISCARD_BODY = "尚有未儲存的變更，是否確認離開？"
        const val DISCARD_CANCEL_LABEL = "取消"
        const val DISCARD_CONFIRM_LABEL = "確認"

        const val SAVE_FAILED_MESSAGE = "儲存失敗，請重新操作。"
        private const val RULE_GONE_ON_EDIT = "編輯失敗，此週期紀錄規則已不存在。"
        private const val RULE_GONE_ON_SAVE = "儲存失敗，此週期紀錄規則已不存在。"

        private const val NO_ACCOUNTS_HINT = "尚無可用帳戶，請先新增帳戶。"
        private const val NO_CATEGORIES_HINT = "尚無可用分類，請先新增分類。"
        private fun accountPlaceholder(transfer: Boolean) = if (transfer) "請選擇轉出帳戶" else "請選擇帳戶"

        private const val ARCHIVED_ACCOUNT_HINT = "此規則在還原此帳戶或改選其他帳戶前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄"
        private const val DISABLED_CATEGORY_HINT = "此規則在啟用此分類或改選其他分類前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄"

        /** The page title for an add (null) or an edit form; the screen needs it before the model exists. */
        fun titleFor(editId: String?): String = if (editId == null) "新增週期紀錄" else "編輯週期紀錄"

        fun periodLabel(period: RecurringPeriod): String = when (period) {
            RecurringPeriod.DAILY -> "每日"
            RecurringPeriod.WEEKLY -> "每週"
            RecurringPeriod.MONTHLY -> "每月"
            RecurringPeriod.YEARLY -> "每年"
        }
    }
}
