package com.accountingapp.presentation

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardAccountRules
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.money.AmountParse
import com.accountingapp.domain.money.AmountProblem
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.money.parseAmount

/** The fields of the card form that can show a validation message. */
enum class CardField { Name, BoundAccount, ClosingDay, DueDay, RewardRate, RewardAccount, InitialUnpaid }

/**
 * What the user typed and picked. A null account id is "not chosen". [dueDayText] only counts while [closingDayText]
 * has a value, and [rewardAccountId] only while [rewardRateText] has one (信用卡-新增編輯.md 欄位說明).
 */
data class CardForm(
    val name: String = "",
    val boundAccountId: String? = null,
    val closingDayText: String = "",
    val dueDayText: String = "",
    val rewardRateText: String = "",
    val rewardAccountId: String? = null,
    val initialUnpaidText: String = "0",
) {
    /** 繳款截止日 shows only while 結帳日 has a value. */
    val showsDueDay: Boolean get() = closingDayText.isNotBlank()

    /** 回饋帳戶 shows only while 回饋率 has a value. */
    val showsRewardAccount: Boolean get() = rewardRateText.isNotBlank()

    /** 初始未繳金額 is shown with thousands separators (`2,000`) when it is a plain whole number; any other text shows as typed. */
    val initialUnpaidShown: String get() = groupedWholeNumber(initialUnpaidText)
}

private val plainWholeNumber = Regex("""^(0|[1-9]\d*)$""")

internal fun groupedWholeNumber(text: String): String {
    val digits = text.replace(",", "")
    if (!plainWholeNumber.matches(digits)) return text
    return digits.reversed().chunked(3).joinToString(",").reversed()
}

/**
 * The result of checking a form. [errors] are messages that always show. [missing] are required fields that are not
 * filled: a select holds its message and shows it after the user touched the field, the name has no message.
 */
data class CardFormCheck(val errors: Map<CardField, String>, val missing: Map<CardField, String?>) {
    val isValid: Boolean get() = errors.isEmpty() && missing.isEmpty()
}

/** One entry of a drop-down list: the id of the account and its name. */
data class CardOption(val id: String, val label: String)

/** A group of the reward account list: [title] and the accounts of the group by name. */
data class CardOptionGroup(val title: String, val options: List<CardOption>)

/**
 * What the form holds. [cardLoading] is true while the card of an edit is read (the form area shows the loading
 * indicator). [saving] is the mask over the form. [touched] are the select fields that the user opened and left
 * without a choice. [nameTaken] is true after a save found that another card has the name; it stays until the name changes.
 */
data class CardFormState(
    val cardLoading: Boolean,
    val form: CardForm,
    val options: LoadState,
    val saving: Boolean,
    val discardDialogOpen: Boolean,
    val touched: Set<CardField> = emptySet(),
    val nameTaken: Boolean = false,
)

/**
 * Everything the card form screen draws, taken from [CardFormModel.view] after each change. It is an immutable value,
 * so Compose can compare it and redraw every field, message, option list and the save state at once.
 */
data class CardFormView(
    val title: String,
    val state: CardFormState,
    /** The message drawn under each field. */
    val errors: Map<CardField, String>,
    val canSave: Boolean,
    val boundOptions: List<CardOption>,
    /** The reward account list: the group 新台幣帳戶 and the group 點數帳戶, each by name; a group without account is left out. */
    val rewardGroups: List<CardOptionGroup>,
    /** The drop-downs show a loading icon while the options are read. */
    val optionsLoading: Boolean,
    /** The error above the form after a failed read of the options, with [retryLabel] as its button. */
    val optionsError: String?,
    val retryLabel: String,
    val boundFieldEnabled: Boolean,
    val rewardFieldEnabled: Boolean,
    /** The hint under the bound account field when no account can be bound, with [addAccountLinkLabel] as its link. */
    val noBindableHint: String?,
    val addAccountLinkLabel: String,
) {
    val form: CardForm get() = state.form
    val cardLoading: Boolean get() = state.cardLoading
    val saving: Boolean get() = state.saving
    val discardDialogOpen: Boolean get() = state.discardDialogOpen
    val showsDueDay: Boolean get() = form.showsDueDay
    val showsRewardAccount: Boolean get() = form.showsRewardAccount

    /** The text that the initial unpaid amount field draws: thousands separators for a plain whole number. */
    val initialUnpaidShown: String get() = form.initialUnpaidShown

    /** 儲存 keeps its normal colours while the save runs, and takes no tap. */
    val saveLook: SaveButtonLook get() = saveButtonLook(canSave, saving)
}

/** The texts of the card form (信用卡-新增編輯.md: 欄位說明, 情境, 捨棄變更 Dialog). */
object CardFormTexts {
    const val ADD_TITLE = "新增信用卡"
    const val EDIT_TITLE = "編輯信用卡"

    const val NAME_LABEL = "名稱 *"
    const val NAME_PLACEHOLDER = "請輸入信用卡名稱"
    const val BOUND_ACCOUNT_LABEL = "綁定帳戶 *"
    const val BOUND_ACCOUNT_PLACEHOLDER = "請選擇綁定帳戶"
    const val CLOSING_DAY_LABEL = "結帳日"
    const val CLOSING_DAY_PLACEHOLDER = "選填，1 至 31"
    const val DUE_DAY_LABEL = "繳款截止日"
    const val DUE_DAY_PLACEHOLDER = "選填，1 至 31"
    const val REWARD_RATE_LABEL = "回饋率"
    const val REWARD_RATE_PLACEHOLDER = "選填，例如 1.5"
    const val REWARD_ACCOUNT_LABEL = "回饋帳戶 *"
    const val REWARD_ACCOUNT_PLACEHOLDER = "請選擇回饋帳戶"
    const val INITIAL_UNPAID_LABEL = "初始未繳金額"
    const val INITIAL_UNPAID_PLACEHOLDER = "請輸入初始未繳金額"
    const val CANCEL = "取消"
    const val SAVE = "儲存"

    /** The title of the `arrow_back` icon. */
    const val BACK_TITLE = "返回"

    /** The titles of the bottom sheets of the two drop-downs (frames 200:215 and 200:263). */
    const val BOUND_SHEET_TITLE = "選擇綁定帳戶"
    const val REWARD_SHEET_TITLE = "選擇回饋帳戶"

    const val CASH_GROUP_TITLE = "新台幣帳戶"
    const val POINTS_GROUP_TITLE = "點數帳戶"

    const val NAME_TOO_LONG = "名稱最多 20 字。"
    const val NAME_TAKEN = "此信用卡名稱已存在。"
    const val BOUND_ACCOUNT_REQUIRED = "請選擇綁定帳戶。"
    const val CLOSING_DAY_INVALID = "結帳日需為 1 到 31 的整數。"
    const val DUE_DAY_INVALID = "繳款截止日需為 1 到 31 的整數。"
    const val REWARD_RATE_OUT_OF_RANGE = "回饋率需大於 0 且不超過 100。"
    const val REWARD_RATE_TOO_MANY_DECIMALS = "回饋率至多兩位小數。"
    const val REWARD_ACCOUNT_REQUIRED = "請選擇回饋帳戶。"
    const val INITIAL_UNPAID_OUT_OF_RANGE = "初始未繳金額需介於 0 與 999,999,999 之間。"
    const val INITIAL_UNPAID_NOT_INTEGER = "初始未繳金額需為整數。"

    const val QUERY_FAILED = QUERY_FAILED_MESSAGE
    const val RETRY = "重試"
    const val NO_BINDABLE_ACCOUNT_HINT = "尚無可綁定的帳戶，請先新增新台幣活存帳戶。"
    const val ADD_ACCOUNT_LINK = "前往新增帳戶"
    const val SAVE_FAILED = "儲存失敗，請重新操作。"

    const val DISCARD_TITLE = "捨棄變更"
    const val DISCARD_BODY = "尚有未儲存的變更，是否確認離開？"
    const val DISCARD_CANCEL = "取消"
    const val DISCARD_CONFIRM = "確認"
}

/** The page that a form returns to when it cannot open or its save ends in a failure that leaves the form. */
enum class CardFormTarget { CardPage, Accounts }

/** The form cannot open: go back to [target] and show [message] as an error. */
data class CardFormExit(val message: String, val target: CardFormTarget)

sealed class CardRead {
    data class Found(val card: Card) : CardRead()

    /** The form cannot open: go back to [target] and show [message] as an error. */
    data class Leave(val message: String, val target: CardFormTarget) : CardRead()
}

sealed class CardOptionsRead {
    /** The active accounts. */
    data class Loaded(val accounts: List<Account>) : CardOptionsRead()

    data object Failed : CardOptionsRead()
}

/** The values of one save, taken when the user taps 儲存. [editId] is null for a new card. */
data class CardSaveRequest(val form: CardForm, val editId: String?)

sealed class CardSaveOutcome {
    /** Return to the page before the form (it reloads) and show [message] as a success. */
    data class Saved(val message: String) : CardSaveOutcome()

    /** Return to [target] (it reloads) and show [message] as an error. */
    data class GoBack(val message: String, val target: CardFormTarget) : CardSaveOutcome()

    /** Stay on the form, keep the input except the fields in [clear], and show [message] as an error. */
    data class Stay(val message: String, val clear: Set<CardField> = emptySet()) : CardSaveOutcome()

    /** Stay on the form with its input; [message] shows under the name field. */
    data class NameTaken(val message: String) : CardSaveOutcome()
}

/**
 * Screen logic of the add and edit form of a credit card. It has no Android types and does no waiting by itself.
 * Reads and the save run on the IO thread through [readCard], [readOptions] and [performSave]; they change no state.
 * Everything else, and the `finish...` calls that apply a result, run on the main thread.
 */
class CardFormModel(
    private val cards: CardService,
    private val accounts: AccountService,
    private val editId: String? = null,
) {
    private val gate = ActionGate()
    private var initialForm = CardForm()
    private var snapshot: CardOptionsRead.Loaded? = null

    var state: CardFormState = CardFormState(
        cardLoading = editId != null,
        form = CardForm(),
        options = LoadState.LOADING,
        saving = false,
        discardDialogOpen = false,
    )
        private set

    val title: String get() = titleFor(editId)

    /** The immutable value that the screen draws. Take a new one after every change of the model. */
    fun view(): CardFormView = CardFormView(
        title = title,
        state = state,
        errors = CardField.entries.mapNotNull { field -> shownError(field)?.let { field to it } }.toMap(),
        canSave = canSave,
        boundOptions = boundOptions,
        rewardGroups = rewardGroups,
        optionsLoading = state.options == LoadState.LOADING,
        optionsError = CardFormTexts.QUERY_FAILED.takeIf { state.options == LoadState.FAILED },
        retryLabel = CardFormTexts.RETRY,
        boundFieldEnabled = boundFieldEnabled,
        rewardFieldEnabled = rewardFieldEnabled,
        noBindableHint = noBindableHint,
        addAccountLinkLabel = CardFormTexts.ADD_ACCOUNT_LINK,
    )

    // Entry

    /** Enters the form: an edit shows the loading indicator until [finishCardRead]; the options always load. */
    fun open(): CardFormState {
        state = state.copy(cardLoading = editId != null, options = LoadState.LOADING)
        return state
    }

    /**
     * Reads the card of an edit (the edit icon, or the address of the edit page): an active card opens the form, an
     * archived card or a card that is gone, and a failed read, send the user back with a message.
     */
    fun readCard(): CardRead {
        val id = editId ?: return CardRead.Leave(CardFormTexts.QUERY_FAILED, CardFormTarget.CardPage)
        return try {
            val card = cards.get(id) ?: return CardRead.Leave(CARD_GONE_ON_EDIT, CardFormTarget.Accounts)
            if (card.archived) CardRead.Leave("編輯失敗，此信用卡(${card.name})已封存，無法編輯。", CardFormTarget.CardPage) else CardRead.Found(card)
        } catch (e: Exception) {
            rethrowCancellation(e)
            CardRead.Leave(CardFormTexts.QUERY_FAILED, CardFormTarget.CardPage)
        }
    }

    /** Applies the read of the card. Returns where to go back and the error to show, or null when the form opened. */
    fun finishCardRead(read: CardRead): CardFormExit? = when (read) {
        is CardRead.Leave -> CardFormExit(read.message, read.target)
        is CardRead.Found -> {
            val card = read.card
            val form = CardForm(
                name = card.name,
                boundAccountId = card.boundAccountId,
                closingDayText = card.closingDay?.toString().orEmpty(),
                dueDayText = card.dueDay?.toString().orEmpty(),
                rewardRateText = card.rewardRate?.toString().orEmpty(),
                rewardAccountId = card.rewardAccountId,
                initialUnpaidText = MoneyFormat.plain(card.initialUnpaid, Currency.TWD),
            )
            initialForm = form
            state = state.copy(cardLoading = false, form = form)
            null
        }
    }

    /** Reads the active accounts that the drop-downs show. */
    fun readOptions(): CardOptionsRead = try {
        CardOptionsRead.Loaded(accounts.list(includeArchived = false))
    } catch (e: Exception) {
        rethrowCancellation(e)
        CardOptionsRead.Failed
    }

    fun finishOptionsRead(read: CardOptionsRead) {
        when (read) {
            is CardOptionsRead.Loaded -> {
                snapshot = read
                state = state.copy(options = LoadState.READY)
            }
            CardOptionsRead.Failed -> state = state.copy(options = LoadState.FAILED)
        }
    }

    /** The click on 重試: the options load again (the caller then reads them). False when there is nothing to retry. */
    fun tapRetry(): Boolean {
        if (state.options != LoadState.FAILED || state.saving || state.cardLoading) return false
        state = state.copy(options = LoadState.LOADING)
        return true
    }

    // Options

    private val optionsReady: Boolean get() = state.options == LoadState.READY && !state.cardLoading

    private val loadedAccounts: List<Account> get() = snapshot?.accounts.orEmpty()

    /** The active TWD current accounts, by name. */
    private val boundOptions: List<CardOption>
        get() = loadedAccounts.filter(CardAccountRules::canBind).byName().map { CardOption(it.id, it.name) }

    /** The accounts of a cash reward and of a points reward, by name, in two groups; an empty group is left out. */
    private val rewardGroups: List<CardOptionGroup>
        get() = listOf(
            CardOptionGroup(CardFormTexts.CASH_GROUP_TITLE, loadedAccounts.filter(CardAccountRules::canReceiveCashReward).byName().map { CardOption(it.id, it.name) }),
            CardOptionGroup(CardFormTexts.POINTS_GROUP_TITLE, loadedAccounts.filter(CardAccountRules::canReceivePointsReward).byName().map { CardOption(it.id, it.name) }),
        ).filter { it.options.isNotEmpty() }

    private fun List<Account>.byName(): List<Account> = sortedBy { it.name.lowercase() }

    /** Shown under the bound account field when the options are read and no account can be bound. */
    private val noBindableHint: String?
        get() = CardFormTexts.NO_BINDABLE_ACCOUNT_HINT.takeIf { optionsReady && boundOptions.isEmpty() }

    private val boundFieldEnabled: Boolean get() = optionsReady && noBindableHint == null && !state.saving
    private val rewardFieldEnabled: Boolean get() = optionsReady && !state.saving

    /** The click on 前往新增帳戶: leaves the form, the input is not kept. Null when the link is not shown. */
    fun tapAddAccountLink(): FormLink? = FormLink.ToAddAccount.takeIf { noBindableHint != null && !state.saving }

    // Edits of the form

    private val editable: Boolean get() = !state.saving && !state.cardLoading

    private fun change(block: (CardForm) -> CardForm) {
        if (!editable) return
        state = state.copy(form = block(state.form))
    }

    fun setName(text: String) {
        if (!editable) return
        state = state.copy(form = state.form.copy(name = text), nameTaken = false)
    }

    fun selectBoundAccount(id: String) {
        if (!editable || !boundFieldEnabled || boundOptions.none { it.id == id }) return
        change { it.copy(boundAccountId = id) }
    }

    /** Clearing 結帳日 hides 繳款截止日 and clears its value. */
    fun setClosingDay(text: String) = change {
        it.copy(closingDayText = text, dueDayText = if (text.isBlank()) "" else it.dueDayText)
    }

    /** Takes no input while 繳款截止日 is hidden. */
    fun setDueDay(text: String) = change { if (it.showsDueDay) it.copy(dueDayText = text) else it }

    /** Clearing 回饋率 hides 回饋帳戶 and clears the chosen account. */
    fun setRewardRate(text: String) {
        if (!editable) return
        val cleared = text.isBlank()
        state = state.copy(
            form = state.form.copy(rewardRateText = text, rewardAccountId = if (cleared) null else state.form.rewardAccountId),
            touched = if (cleared) state.touched - CardField.RewardAccount else state.touched,
        )
    }

    /** Takes no choice while 回饋帳戶 is hidden, and only an account of the two groups. */
    fun selectRewardAccount(id: String) {
        if (!editable || !rewardFieldEnabled || !state.form.showsRewardAccount) return
        if (rewardGroups.none { group -> group.options.any { it.id == id } }) return
        change { it.copy(rewardAccountId = id) }
    }

    fun setInitialUnpaid(text: String) = change { it.copy(initialUnpaidText = text) }

    /** The user opened a select and left it without a choice: its required message can show. */
    fun touch(field: CardField) {
        if (!editable) return
        state = state.copy(touched = state.touched + field)
    }

    // Validation

    val check: CardFormCheck get() = check(state.form)

    /**
     * The message that the page draws under [field], or null. A select that is not chosen shows its message only after
     * the user touched it; an empty name has no message.
     */
    fun shownError(field: CardField): String? {
        val current = check
        current.errors[field]?.let { return it }
        if (field == CardField.Name && state.nameTaken) return CardFormTexts.NAME_TAKEN
        return current.missing[field]?.takeIf { field in state.touched }
    }

    /** Save is on when every field is valid and filled, the options are read, an account can be bound, and no save runs. */
    val canSave: Boolean
        get() = !state.saving && optionsReady && noBindableHint == null && check.isValid && !state.nameTaken

    private fun check(form: CardForm): CardFormCheck {
        val errors = linkedMapOf<CardField, String>()
        val missing = linkedMapOf<CardField, String?>()
        val name = form.name.trim()
        if (name.isEmpty()) missing[CardField.Name] = null
        if (name.length > MAX_NAME_LENGTH) errors[CardField.Name] = CardFormTexts.NAME_TOO_LONG
        if (form.boundAccountId == null) missing[CardField.BoundAccount] = CardFormTexts.BOUND_ACCOUNT_REQUIRED
        if (form.closingDayText.isNotBlank() && parseDay(form.closingDayText) == null) {
            errors[CardField.ClosingDay] = CardFormTexts.CLOSING_DAY_INVALID
        }
        if (form.showsDueDay && form.dueDayText.isNotBlank() && parseDay(form.dueDayText) == null) {
            errors[CardField.DueDay] = CardFormTexts.DUE_DAY_INVALID
        }
        if (form.rewardRateText.isNotBlank()) {
            rateMessage(form.rewardRateText)?.let { errors[CardField.RewardRate] = it }
        }
        if (form.showsRewardAccount && form.rewardAccountId == null) {
            missing[CardField.RewardAccount] = CardFormTexts.REWARD_ACCOUNT_REQUIRED
        }
        initialUnpaidMessage(form.initialUnpaidText)?.let { errors[CardField.InitialUnpaid] = it }
        return CardFormCheck(errors, missing)
    }

    private fun rateMessage(text: String): String? = try {
        RewardRate.parse(text)
        null
    } catch (e: DomainException) {
        if (e.error == DomainError.RewardRateTooManyDecimals) CardFormTexts.REWARD_RATE_TOO_MANY_DECIMALS
        else CardFormTexts.REWARD_RATE_OUT_OF_RANGE
    }

    private fun initialUnpaidMessage(text: String): String? =
        when (val parsed = parseAmount(text, Currency.TWD, 0, Amounts.MAX_INPUT)) {
            AmountParse.Blank, is AmountParse.Value -> null
            is AmountParse.Invalid ->
                if (parsed.problem == AmountProblem.OutOfRange) CardFormTexts.INITIAL_UNPAID_OUT_OF_RANGE
                else CardFormTexts.INITIAL_UNPAID_NOT_INTEGER
        }

    // Cancel, back arrow and system back

    /** The click on 取消, `arrow_back`, or the system back key. */
    fun tapCancel(): FormCancelResult {
        if (state.saving || state.discardDialogOpen) return FormCancelResult.Ignored
        if (state.cardLoading || state.form == initialForm) return FormCancelResult.Leave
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
     * The click on 儲存: the mask covers the form until [finishSave]. Null when nothing starts: the form cannot be
     * saved, a save runs, or a save already ended and the screen is leaving.
     */
    fun beginSave(): CardSaveRequest? {
        if (!canSave || !gate.tryStart()) return null
        state = state.copy(saving = true, discardDialogOpen = false)
        return CardSaveRequest(state.form, editId)
    }

    /**
     * Saves by the scenarios of the page document, from the top, and the first match ends it: the card is archived
     * (or gone), an account is archived since the choice, another card has the name, a failed write, then the success.
     */
    fun performSave(request: CardSaveRequest): CardSaveOutcome = try {
        try {
            val draft = draftOf(request.form) ?: return saveFailedOutcome()
            val editing = request.editId
            val saved = if (editing == null) cards.create(draft) else cards.update(editing, draft)
            CardSaveOutcome.Saved(
                if (editing == null) "新增成功，信用卡(${saved.name})已建立。" else "儲存成功，信用卡(${saved.name})已更新。",
            )
        } catch (e: DomainException) {
            outcomeOf(e.error, request)
        }
    } catch (e: Exception) {
        rethrowCancellation(e)
        saveFailedOutcome()
    }

    /** The outcome of a failure that no check named, also for an error that the screen caught (the database cannot open). */
    fun saveFailedOutcome(): CardSaveOutcome = CardSaveOutcome.Stay(CardFormTexts.SAVE_FAILED)

    /** Applies the outcome: the mask ends, and a failure that stays clears the fields it names. */
    fun finishSave(outcome: CardSaveOutcome): CardSaveOutcome {
        gate.finish(
            when (outcome) {
                is CardSaveOutcome.Saved -> ActionOutcome.Success(outcome.message)
                is CardSaveOutcome.GoBack -> ActionOutcome.Failure(outcome.message, retryable = false)
                is CardSaveOutcome.Stay -> ActionOutcome.Failure(outcome.message, retryable = true)
                is CardSaveOutcome.NameTaken -> ActionOutcome.Failure(outcome.message, retryable = true)
            },
        )
        var form = state.form
        var touched = state.touched
        if (outcome is CardSaveOutcome.Stay) {
            // An account that the save found archived is cleared from every field that holds it, and it is not offered again.
            val archivedIds = mutableSetOf<String>()
            if (CardField.BoundAccount in outcome.clear) form.boundAccountId?.let(archivedIds::add)
            if (CardField.RewardAccount in outcome.clear) form.rewardAccountId?.let(archivedIds::add)
            if (form.boundAccountId in archivedIds) {
                form = form.copy(boundAccountId = null)
                touched = touched - CardField.BoundAccount
            }
            if (form.rewardAccountId in archivedIds) {
                form = form.copy(rewardAccountId = null)
                touched = touched - CardField.RewardAccount
            }
            snapshot = snapshot?.let { loaded -> CardOptionsRead.Loaded(loaded.accounts.filter { it.id !in archivedIds }) }
        }
        state = state.copy(form = form, touched = touched, saving = false, nameTaken = state.nameTaken || outcome is CardSaveOutcome.NameTaken)
        return outcome
    }

    private fun outcomeOf(error: DomainError, request: CardSaveRequest): CardSaveOutcome = when (error) {
        DomainError.CardNotFound -> CardSaveOutcome.GoBack(CARD_GONE_ON_SAVE, CardFormTarget.Accounts)
        DomainError.CardArchived -> {
            val name = request.editId?.let(cards::get)?.name
            if (name == null) saveFailedOutcome()
            else CardSaveOutcome.GoBack("儲存失敗，此信用卡($name)已封存，無法編輯。", CardFormTarget.CardPage)
        }
        DomainError.CardBoundAccountArchived -> archivedAccountOutcome(request.form.boundAccountId, CardField.BoundAccount)
        DomainError.CardRewardAccountArchived -> archivedAccountOutcome(request.form.rewardAccountId, CardField.RewardAccount)
        DomainError.DuplicateName -> CardSaveOutcome.NameTaken(CardFormTexts.NAME_TAKEN)
        else -> saveFailedOutcome()
    }

    private fun archivedAccountOutcome(accountId: String?, field: CardField): CardSaveOutcome {
        val name = accountId?.let(accounts::get)?.name ?: return saveFailedOutcome()
        return CardSaveOutcome.Stay("儲存失敗，帳戶($name)已封存，請重新選擇。", setOf(field))
    }

    /** The values of the form as a draft: a hidden field is dropped, an empty initial unpaid amount is 0. Null when a value is invalid. */
    private fun draftOf(form: CardForm): CardDraft? {
        val closingDay = if (form.closingDayText.isBlank()) null else parseDay(form.closingDayText) ?: return null
        val dueDay = if (closingDay == null || form.dueDayText.isBlank()) null else parseDay(form.dueDayText) ?: return null
        val rate = if (form.rewardRateText.isBlank()) null else {
            try {
                RewardRate.parse(form.rewardRateText)
            } catch (e: DomainException) {
                return null
            }
        }
        val unpaid = when (val parsed = parseAmount(form.initialUnpaidText, Currency.TWD, 0, Amounts.MAX_INPUT)) {
            AmountParse.Blank -> 0L
            is AmountParse.Value -> parsed.minor
            is AmountParse.Invalid -> return null
        }
        return CardDraft(
            name = form.name,
            boundAccountId = form.boundAccountId,
            closingDay = closingDay,
            dueDay = dueDay,
            rewardRate = rate,
            rewardAccountId = form.rewardAccountId.takeIf { rate != null },
            initialUnpaid = unpaid,
        )
    }

    private fun parseDay(text: String): Int? {
        val trimmed = text.trim()
        if (!dayPattern.matches(trimmed)) return null
        return trimmed.toInt().takeIf { it in 1..31 }
    }

    companion object {
        private const val MAX_NAME_LENGTH = 20
        private const val CARD_GONE_ON_EDIT = "編輯失敗，此信用卡已不存在。"
        private const val CARD_GONE_ON_SAVE = "儲存失敗，此信用卡已不存在。"
        private val dayPattern = Regex("""^\d{1,9}$""")

        /** The page title for an add (null) or an edit form; the screen needs it before the model exists. */
        fun titleFor(editId: String?): String = if (editId == null) CardFormTexts.ADD_TITLE else CardFormTexts.EDIT_TITLE
    }
}
