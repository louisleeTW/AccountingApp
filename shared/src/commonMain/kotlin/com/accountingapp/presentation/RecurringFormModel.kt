package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.FixedCategories
import com.accountingapp.domain.Amounts
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType

/** The fields that can show a validation message. */
enum class RecurringField { Amount, Account, ToAccount, Category, Rate, AmountIn, Fee, Period, IntervalDays, StartDate, Note, PaymentMethod }

/**
 * What the user typed and picked. [accountId] is the source account of a transfer. A null id or period is "not chosen".
 * The amount is in the currency of that account; [rateText] and [amountInText] are used only when the accounts need
 * them (a foreign account, a transfer between a TWD account and a foreign account, or a transfer between two accounts of one
 * foreign currency with a fee above 0).
 */
data class RecurringForm(
    val type: TransactionType = TransactionType.EXPENSE,
    val amountText: String = "",
    val accountId: String? = null,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val period: RecurringPeriod? = null,
    val startDate: CalendarDate? = null,
    val note: String = "",
    /** 匯率: 1 unit of the foreign currency = this many TWD. Empty when the form shows no rate field. */
    val rateText: String = "",
    /** 轉入金額, in the currency of the target account. Empty when the form shows no such field. */
    val amountInText: String = "",
    /** The calculated 轉入金額 is too big to hold ([amountInText] is then empty): it shows the upper limit message. */
    val amountInOverflow: Boolean = false,
    /** 間隔天數, the N of 每 N 天. Empty for every other cycle: the field is hidden and cleared then. */
    val intervalText: String = "",
    /** 付款方式: the card of an expense rule, or null for 帳戶扣款. Only an expense has one. */
    val cardId: String? = null,
    /** 消費幣別 of a rule with a card: the currency of the amount. TWD without a card. */
    val consumptionCurrency: Currency = Currency.TWD,
    /** 手續費 of a transfer, in the currency of the source account. Empty (or 0) is no fee. Empty for every other type: a type switch clears it. */
    val feeText: String = "",
)

/**
 * The validation messages of a form, by field. A [missing] field is a required field that is not filled: its message
 * is held, and the page draws it only for 金額, 匯率, 轉入金額 and 間隔天數 after the user edited the field (the frames show
 * those four messages; no frame shows a message for another empty field). Save stays off while any message is held.
 * [valueOutOfRange] is true when the TWD value of the amount at the rate does not fit in a 64-bit integer: no
 * message exists for it, and the rule cannot be saved.
 */
data class RecurringFormCheck(
    val messages: Map<RecurringField, String>,
    val missing: Set<RecurringField>,
    val valueOutOfRange: Boolean = false,
)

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
    /** 取得匯率 runs: the button loads, and the account fields and 儲存 are off until [RecurringFormModel.finishFetchRate]. */
    val fetchingRate: Boolean = false,
    /** The message of the last failed 取得匯率; it goes away at the next edit, fetch or save. */
    val fetchError: String? = null,
    /** The fields that the user edited among 金額, 匯率, 轉入金額 and 間隔天數: an empty one of them shows its required message. */
    val touched: Set<RecurringField> = emptySet(),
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
    /** The code of the currency of the (source) account, drawn beside 金額; null before an account is chosen. */
    val amountCurrencyCode: String? = null,
    /** 轉出金額 for a transfer between a TWD account and a foreign account, else 金額. */
    val amountLabel: String = RecurringFormTexts.AMOUNT_LABEL,
    val amountPlaceholder: String = RecurringFormTexts.AMOUNT_PLACEHOLDER,
    /** The rate field shows with 取得匯率 (an expense or income of a foreign account, or a TWD-foreign transfer). */
    val showsRate: Boolean = false,
    val rateLabel: String = RecurringFormTexts.RATE_LABEL,
    val ratePlaceholder: String = RecurringFormTexts.RATE_PLACEHOLDER,
    /** `1 USD = ? 新台幣`, drawn beside the rate field. */
    val rateUnitText: String? = null,
    val fetchRateLabel: String = RecurringFormTexts.FETCH_RATE_LABEL,
    /** 取得匯率 takes a tap: the rate field shows and nothing else runs. */
    val fetchRateEnabled: Boolean = false,
    val fetchingRate: Boolean = false,
    /** The message of a failed 取得匯率, drawn above the form. */
    val fetchError: String? = null,
    /** 轉入金額 shows for a transfer between a TWD account and a foreign account. */
    val showsAmountIn: Boolean = false,
    val amountInLabel: String = RecurringFormTexts.AMOUNT_IN_LABEL,
    val amountInPlaceholder: String = RecurringFormTexts.AMOUNT_IN_PLACEHOLDER,
    val amountInCurrencyCode: String? = null,
    val typeLabel: String = RecurringFormTexts.TYPE_LABEL,
    val toAccountLabel: String = RecurringFormTexts.TO_ACCOUNT_LABEL,
    val toAccountPlaceholder: String = RecurringFormTexts.TO_ACCOUNT_PLACEHOLDER,
    val categoryLabel: String = RecurringFormTexts.CATEGORY_LABEL,
    val categoryPlaceholder: String = RecurringFormTexts.CATEGORY_PLACEHOLDER,
    val periodLabel: String = RecurringFormTexts.PERIOD_LABEL,
    val periodPlaceholder: String = RecurringFormTexts.PERIOD_PLACEHOLDER,
    /** 間隔天數 shows for the cycle 每 N 天 only. */
    val showsInterval: Boolean = false,
    val intervalLabel: String = RecurringFormTexts.INTERVAL_LABEL,
    val intervalPlaceholder: String = RecurringFormTexts.INTERVAL_PLACEHOLDER,
    val startDateLabel: String = RecurringFormTexts.START_DATE_LABEL,
    val startDatePlaceholder: String = RecurringFormTexts.START_DATE_PLACEHOLDER,
    val noteLabel: String = RecurringFormTexts.NOTE_LABEL,
    val notePlaceholder: String = RecurringFormTexts.NOTE_PLACEHOLDER,
    /** 付款方式 shows for an expense when the account has an active card, or the card of the edited rule is archived or bound to another account. */
    val showsPaymentMethod: Boolean = false,
    val paymentMethodLabel: String = RecurringFormTexts.PAYMENT_METHOD_LABEL,
    /** 帳戶扣款 first (id [RecordFormModel.ACCOUNT_DEBIT_ID]), then the cards by name. Empty while the field does not show or the options are not read. */
    val paymentMethodOptions: List<RecurringOption> = emptyList(),
    /** The id of the chosen option: [RecordFormModel.ACCOUNT_DEBIT_ID] or the id of the card. */
    val paymentMethodId: String = RecordFormModel.ACCOUNT_DEBIT_ID,
    /** The text of the chosen option (the card of an archived card shows `（已封存）`); null while the options are not read and no card is chosen. */
    val paymentMethodName: String? = null,
    /** The field is on when the options are read and no save or 取得匯率 runs; while the options load it shows the loading icon. */
    val paymentMethodEnabled: Boolean = false,
    /** Under the field when the chosen card is archived. */
    val paymentMethodHint: String? = null,
    /** 消費幣別 shows while a card is the payment method. */
    val showsConsumptionCurrency: Boolean = false,
    val consumptionCurrencyLabel: String = RecurringFormTexts.CONSUMPTION_CURRENCY_LABEL,
    val consumptionCurrencyOptions: List<RecurringOption> = emptyList(),
    val consumptionCurrency: Currency = Currency.TWD,
    val consumptionCurrencyEnabled: Boolean = false,
    /** The unit of 金額 while a card is the payment method: `單位為消費幣別 新台幣` or `單位為消費幣別 USD`. */
    val amountUnitHint: String? = null,
    /** 入帳金額 (read-only) shows while a card is the payment method and the consumption currency is foreign. */
    val showsCredited: Boolean = false,
    val creditedLabel: String = RecurringFormTexts.CREDITED_LABEL,
    /** `NT$ 325` = 金額 x 匯率 rounded half up, or `-` while the amount or the rate is empty or not valid. */
    val creditedText: String = RecurringFormTexts.NO_VALUE,
    /** 手續費 shows for a transfer. */
    val showsFee: Boolean = false,
    val feeLabel: String = RecordFeeTexts.FEE_LABEL,
    val feePlaceholder: String = RecordFeeTexts.FEE_PLACEHOLDER,
    /** The text of the field: what the user typed, or the saved fee of an edit; empty for no fee. */
    val feeText: String = "",
    /** The code of the currency of the source account, drawn beside the fee; null before a source account is chosen. */
    val feeCurrencyCode: String? = null,
) {
    val form: RecurringForm get() = state.form
    val saving: Boolean get() = state.saving
    val discardDialogOpen: Boolean get() = state.discardDialogOpen

    /** The code drawn before the amount in the field: the code of a foreign account, none for TWD or before an account is chosen (週期紀錄-新增編輯.md 欄位說明 金額). */
    val amountPrefix: String? get() = amountCurrencyCode?.takeIf { it != Currency.TWD.name }

    /** The code drawn before the fee: the code of a foreign source account, none when the source is TWD or before it is chosen (欄位說明 手續費). */
    val feePrefix: String? get() = feeCurrencyCode?.takeIf { it != Currency.TWD.name }

    /** The code drawn before 轉入金額: the code of a foreign target account, none when the target is TWD (欄位說明 轉入金額). */
    val amountInPrefix: String? get() = amountInCurrencyCode?.takeIf { it != Currency.TWD.name }

    /** 儲存 keeps its normal colours while the save runs, and takes no tap. */
    val saveButton: SaveButtonLook get() = saveButtonLook(canSave, saving)
}

/** The texts of the fields of the rule form (週期紀錄-新增編輯.md 欄位說明); the frames draw the same texts. */
object RecurringFormTexts {
    const val TYPE_LABEL = "類型 *"
    const val TO_ACCOUNT_LABEL = "轉入帳戶 *"
    const val TO_ACCOUNT_PLACEHOLDER = "請選擇轉入帳戶"
    const val CATEGORY_LABEL = "分類 *"
    const val CATEGORY_PLACEHOLDER = "請選擇分類"
    const val PERIOD_LABEL = "週期 *"
    const val PERIOD_PLACEHOLDER = "請選擇週期"
    const val INTERVAL_LABEL = "間隔天數 *"
    const val INTERVAL_PLACEHOLDER = "請輸入間隔天數"
    const val INTERVAL_REQUIRED = "請輸入間隔天數。"
    const val INTERVAL_OUT_OF_RANGE = "間隔天數須為 2 到 365 的整數。"
    const val START_DATE_LABEL = "起始日 *"
    const val START_DATE_PLACEHOLDER = "請選擇起始日"
    const val NOTE_LABEL = "備註"
    const val NOTE_PLACEHOLDER = "選填備註"
    const val AMOUNT_LABEL = "金額 *"
    const val AMOUNT_OUT_LABEL = "轉出金額 *"
    const val AMOUNT_PLACEHOLDER = "請輸入金額"
    const val RATE_LABEL = "匯率 *"
    const val RATE_PLACEHOLDER = "請輸入匯率"
    const val FETCH_RATE_LABEL = "取得匯率"
    const val AMOUNT_IN_LABEL = "轉入金額 *"
    const val AMOUNT_IN_PLACEHOLDER = "請輸入轉入金額"
    const val PAYMENT_METHOD_LABEL = "付款方式 *"
    const val ACCOUNT_DEBIT_LABEL = "帳戶扣款"
    const val CONSUMPTION_CURRENCY_LABEL = "消費幣別 *"
    const val TWD_LABEL = "新台幣"
    const val CREDITED_LABEL = "入帳金額"
    const val NO_VALUE = "-"

    /** The hint under 付款方式 while the card of the edited rule is archived. */
    const val CARD_ARCHIVED_HINT = "此規則在還原此信用卡或改選其他付款方式前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄"

    /** The hint under 金額 while a card is the payment method; [currency] is the consumption currency. */
    fun amountUnitHint(currency: Currency) = "單位為消費幣別 ${if (currency == Currency.TWD) TWD_LABEL else currency.name}"
}

sealed class RecurringRuleRead {
    /** [fromCurrency] is the currency of the account of the rule, and [toCurrency] that of the target account of a transfer. */
    data class Found(
        val rule: RecurringRule,
        val fromCurrency: Currency = Currency.TWD,
        val toCurrency: Currency? = null,
    ) : RecurringRuleRead()

    /** The form cannot open: go back to the list and show [message] as an error. */
    data class Leave(val message: String) : RecurringRuleRead()
}

sealed class RecurringOptionsRead {
    data class Loaded(
        val accounts: List<Account>,
        val expenseCategories: List<Category>,
        val incomeCategories: List<Category>,
        /** Every card, an archived one too (the archived card of the edited rule shows with its mark). */
        val cards: List<Card> = emptyList(),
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
    /** The rate source of 取得匯率: the currency, the date (always today), and today. It does its own waiting (at most 15 seconds). */
    private val fetchRate: suspend (Currency, CalendarDate, CalendarDate) -> RateFetchResult =
        { _, _, _ -> RateFetchResult.ServiceFailure },
    /** The cards of 付款方式. Null: the form has no payment method field (a form of an earlier stage). */
    private val cards: CardService? = null,
) {
    private val gate = ActionGate()
    private var original: RecurringRule? = null
    private var initialForm = RecurringForm()
    private var snapshot: RecurringOptionsRead.Loaded? = null

    /** The currency of each account that the form knows: those of the edited rule and of the option lists. */
    private val knownCurrencies = mutableMapOf<String, Currency>()
    private val currencyOf: CurrencyOf = { id -> id?.let(knownCurrencies::get) }

    /** The same lookup from the accounts themselves, for a save (a database read on the IO thread). */
    private val storedCurrencyOf: CurrencyOf = { id -> id?.let(accounts::get)?.currency }

    private val currencies: FormCurrencies get() = RecordFormRules.currenciesOf(state.form.asRecordForm(), currencyOf)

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
        val currencies = currencies
        val fieldsOn = optionsReady && !state.saving && !state.fetchingRate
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
            amountCurrencyCode = currencies.amountCurrency?.name,
            amountLabel = if (currencies.crossTransfer) RecurringFormTexts.AMOUNT_OUT_LABEL else RecurringFormTexts.AMOUNT_LABEL,
            showsRate = currencies.rateCurrency != null,
            rateUnitText = currencies.rateCurrency?.let { "1 ${it.name} = ? 新台幣" },
            fetchRateEnabled = canFetchRate,
            fetchingRate = state.fetchingRate,
            fetchError = state.fetchError,
            showsAmountIn = currencies.crossTransfer,
            amountInCurrencyCode = currencies.toCurrency?.name.takeIf { currencies.crossTransfer },
            showsInterval = state.form.period == RecurringPeriod.EVERY_N_DAYS,
            showsPaymentMethod = showsPaymentMethod,
            paymentMethodOptions = paymentMethodOptions,
            paymentMethodId = state.form.cardId ?: RecordFormModel.ACCOUNT_DEBIT_ID,
            paymentMethodName = paymentMethodName,
            paymentMethodEnabled = fieldsOn,
            paymentMethodHint = RecurringFormTexts.CARD_ARCHIVED_HINT.takeIf { isCardArchived(state.form.cardId) },
            showsConsumptionCurrency = currencies.cardPayment,
            consumptionCurrencyOptions = if (currencies.cardPayment) CONSUMPTION_CURRENCY_OPTIONS else emptyList(),
            consumptionCurrency = state.form.consumptionCurrency,
            consumptionCurrencyEnabled = fieldsOn,
            amountUnitHint = RecurringFormTexts.amountUnitHint(state.form.consumptionCurrency).takeIf { currencies.cardPayment },
            showsCredited = currencies.creditedField,
            creditedText = creditedText(state.form),
            showsFee = transfer,
            feeText = state.form.feeText,
            feeCurrencyCode = currencies.fromCurrency?.name.takeIf { transfer },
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
            rules.get(id)?.let { rule ->
                RecurringRuleRead.Found(
                    rule = rule,
                    fromCurrency = accounts.get(rule.accountId)?.currency ?: Currency.TWD,
                    toCurrency = rule.toAccountId?.let { accounts.get(it)?.currency },
                )
            } ?: RecurringRuleRead.Leave(RULE_GONE_ON_EDIT)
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
            knownCurrencies[rule.accountId] = read.fromCurrency
            rule.toAccountId?.let { knownCurrencies[it] = read.toCurrency ?: Currency.TWD }
            // The stored amounts show in the currency of their account, without separators.
            val amountCurrency = if (rule.cardId != null) rule.consumptionCurrency else read.fromCurrency
            val form = RecurringForm(
                type = rule.type,
                amountText = MoneyFormat.plain(rule.amount, amountCurrency),
                accountId = rule.accountId,
                toAccountId = rule.toAccountId,
                categoryId = rule.categoryId,
                period = rule.period,
                intervalText = rule.intervalDays?.toString().orEmpty(),
                startDate = rule.startDate,
                note = rule.note,
                rateText = rule.rate?.toString().orEmpty(),
                amountInText = rule.amountIn?.let { MoneyFormat.plain(it, read.toCurrency ?: Currency.TWD) }.orEmpty(),
                cardId = rule.cardId,
                consumptionCurrency = rule.consumptionCurrency,
                feeText = rule.fee.takeIf { it > 0 }?.let { MoneyFormat.plain(it, read.fromCurrency) }.orEmpty(),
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
            cards = cards?.list(includeArchived = true).orEmpty(),
        )
    } catch (e: Exception) {
        rethrowCancellation(e)
        RecurringOptionsRead.Failed
    }

    fun finishOptionsRead(read: RecurringOptionsRead) {
        when (read) {
            is RecurringOptionsRead.Loaded -> {
                snapshot = read
                read.accounts.forEach { knownCurrencies[it.id] = it.currency }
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

    /** The account drop-downs are on when the options are read, an account can be chosen, and no save or 取得匯率 runs. */
    val accountFieldEnabled: Boolean get() = optionsReady && noAccountsHint == null && !state.saving && !state.fetchingRate
    val categoryFieldEnabled: Boolean get() = optionsReady && noCategoriesHint == null && !state.saving

    private val optionsReady: Boolean get() = state.options == LoadState.READY && !state.ruleLoading

    private val ownAccountIds: Set<String> get() = setOfNotNull(original?.accountId, original?.toAccountId)

    /**
     * The active accounts, and the archived source account that the edited rule already uses (with the archived mark).
     * Never a points account (週期紀錄-新增編輯.md 欄位說明 帳戶).
     */
    val accountOptions: List<RecurringOption>
        get() = snapshot?.accounts.orEmpty()
            .filter { !it.isPoints && (!it.archived || it.id == original?.accountId) }
            .map { accountOption(it) }

    /**
     * The options of the target of a transfer: the active accounts and the archived target account that the edited
     * rule already uses, without the chosen source.
     */
    val toAccountOptions: List<RecurringOption>
        get() = snapshot?.accounts.orEmpty()
            .filter { !it.isPoints && (!it.archived || it.id == original?.toAccountId) && it.id != state.form.accountId }
            .map { accountOption(it) }

    /**
     * The enabled categories of the type, and the disabled category that the edited rule already uses. The fixed
     * categories come first in the order 手續費, 信用卡回饋, 對帳調整, then the others by creation order, not grouped.
     */
    val categoryOptions: List<RecurringOption>
        get() = categoriesOfType(state.form.type)
            .filter { it.enabled || it.id == original?.categoryId }
            .sortedWith(compareBy({ FixedCategories.rankOf(it) ?: Int.MAX_VALUE }, { it.createdOrder }))
            .map { categoryOption(it) }

    val periodOptions: List<RecurringOption> = RecurringPeriod.entries.map { RecurringOption(it.name, periodLabel(it)) }

    val accountHint: String? get() = ARCHIVED_ACCOUNT_HINT.takeIf { isArchived(state.form.accountId) }
    val toAccountHint: String? get() = ARCHIVED_ACCOUNT_HINT.takeIf { isArchived(state.form.toAccountId) }
    val categoryHint: String? get() = DISABLED_CATEGORY_HINT.takeIf { isDisabled(state.form.categoryId) }

    /**
     * Shown under the account fields when no account can be chosen: none is active and not a points account (a transfer
     * needs two). It does not apply while an edited rule still uses an archived account: that field shows the current
     * account.
     */
    val noAccountsHint: String?
        get() {
            val loaded = snapshot?.takeIf { optionsReady } ?: return null
            val active = loaded.accounts.count { !it.archived && !it.isPoints }
            val needed = if (state.form.type == TransactionType.TRANSFER) 2 else 1
            val keepsArchived = ownAccountIds.any { isArchived(it) }
            return NO_ACCOUNTS_HINT.takeIf { active < needed && !keepsArchived }
        }

    val addAccountLinkLabel: String get() = "前往新增帳戶"

    /**
     * The cards that 付款方式 offers: the active cards bound to the chosen account, and the card of the edited rule while the form still
     * has it chosen (archived, or bound to another account), by name ascending. Empty for an income and a transfer.
     */
    private val paymentCards: List<Card>
        get() {
            if (state.form.type != TransactionType.EXPENSE) return emptyList()
            val keep = original?.cardId?.takeIf { it == state.form.cardId }
            return snapshot?.cards.orEmpty()
                .filter { (!it.archived && it.boundAccountId == state.form.accountId) || it.id == keep }
                .sortedBy { it.name.lowercase() }
        }

    /** 付款方式 shows when it has a card to offer; while the options are not read it shows for a rule that has a card (loading, or failed). */
    val showsPaymentMethod: Boolean
        get() = state.form.type == TransactionType.EXPENSE &&
            if (state.options == LoadState.READY) paymentCards.isNotEmpty() else state.form.cardId != null

    /** 帳戶扣款 first, then the cards by name; an archived card shows with the archived mark. */
    val paymentMethodOptions: List<RecurringOption>
        get() = if (!showsPaymentMethod || snapshot == null || state.options != LoadState.READY) {
            emptyList()
        } else {
            listOf(RecurringOption(RecordFormModel.ACCOUNT_DEBIT_ID, RecurringFormTexts.ACCOUNT_DEBIT_LABEL)) + paymentCards.map(::cardOption)
        }

    /** The text of the chosen 付款方式: 帳戶扣款, or the name of the card; null while the options are not read and a card is chosen. */
    val paymentMethodName: String?
        get() {
            val id = state.form.cardId ?: return RecurringFormTexts.ACCOUNT_DEBIT_LABEL
            return snapshot?.cards?.firstOrNull { it.id == id }?.let { cardOption(it).label }
        }

    private fun isCardArchived(cardId: String?): Boolean =
        cardId != null && snapshot?.cards?.firstOrNull { it.id == cardId }?.archived == true

    private fun cardOption(card: Card) = RecurringOption(card.id, if (card.archived) "${card.name}（已封存）" else card.name)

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

    /** Applies [block] to the form. An edit clears the message of the last 取得匯率. [touch] is the field that the user edited. */
    private fun change(touch: RecurringField? = null, block: (RecurringForm) -> RecurringForm) {
        if (!editable) return
        val form = block(state.form)
        state = state.copy(form = form, fetchError = null, touched = touchedAfter(state.form, form, touch))
    }

    /**
     * The touched fields after an edit: the field that the user edited is touched; a field that was filled and is empty
     * now was cleared by the form (an account change, a type switch) and is not touched any more.
     */
    private fun touchedAfter(old: RecurringForm, new: RecurringForm, touch: RecurringField?): Set<RecurringField> {
        val clearedByForm = buildSet {
            if (old.amountText.isNotEmpty() && new.amountText.isEmpty()) add(RecurringField.Amount)
            if (old.rateText.isNotEmpty() && new.rateText.isEmpty()) add(RecurringField.Rate)
            if (old.amountInText.isNotEmpty() && new.amountInText.isEmpty()) add(RecurringField.AmountIn)
            if (old.intervalText.isNotEmpty() && new.intervalText.isEmpty()) add(RecurringField.IntervalDays)
        } - setOfNotNull(touch)
        // A rate field that the fee or an account change starts again is empty and shows no message until the user types in it.
        val restarted = if (rateFieldRestarted(old, new)) setOf(RecurringField.Rate) else emptySet()
        return state.touched - clearedByForm - restarted + setOfNotNull(touch)
    }

    /** The rate field of a transfer with a fee above 0 appears, goes, or changes its meaning, with no rate typed in the new field. */
    private fun rateFieldRestarted(old: RecurringForm, new: RecurringForm): Boolean {
        if (new.rateText.isNotEmpty()) return false
        val before = RecordFormRules.currenciesOf(old.asRecordForm(), currencyOf)
        val after = RecordFormRules.currenciesOf(new.asRecordForm(), currencyOf)
        if (!before.feeNeedsRate && !after.feeNeedsRate) return false
        return before.rateCurrency != after.rateCurrency || before.crossTransfer != after.crossTransfer || before.feeNeedsRate != after.feeNeedsRate
    }

    /** The account fields take no input while 取得匯率 runs. */
    private val fieldsLocked: Boolean get() = state.fetchingRate

    /**
     * Switching the type clears the account, category, source, target, rate, amount in, and 手續費, and 付款方式 and 消費幣別 go back to
     * their defaults (帳戶扣款, 新台幣); the amount stays. Not possible in an edit.
     */
    fun setType(type: TransactionType) {
        if (!typeEnabled || type == state.form.type) return
        change {
            it.copy(
                type = type, accountId = null, toAccountId = null, categoryId = null,
                rateText = "", amountInText = "", amountInOverflow = false,
                cardId = null, consumptionCurrency = Currency.TWD, feeText = "",
            )
        }
    }

    /** The amount (the amount out of a transfer): the amount in follows when both it and the rate are valid. */
    fun setAmount(text: String) = change(RecurringField.Amount) { it.withRecordForm(RecordFormRules.withAmount(it.asRecordForm(), text, currencyOf)) }

    /** The rate: the amount in of a transfer follows. */
    fun setRate(text: String) = change(RecurringField.Rate) { it.withRecordForm(RecordFormRules.withRate(it.asRecordForm(), text, currencyOf)) }

    /**
     * The fee of a transfer: two accounts of one foreign currency show the rate while the fee is above 0, and hide it and clear it when the
     * fee is empty or 0. The amounts are not converted or changed. The field takes no input for another type.
     */
    fun setFee(text: String) {
        if (state.form.type != TransactionType.TRANSFER) return
        change { it.withRecordForm(RecordFormRules.withFee(it.asRecordForm(), text, currencyOf)) }
    }

    /** The amount in of a transfer: the rate is calculated again when both amounts are valid. */
    fun setAmountIn(text: String) =
        change(RecurringField.AmountIn) { it.withRecordForm(RecordFormRules.withAmountIn(it.asRecordForm(), text, currencyOf)) }

    /** A new source account clears an equal target, and clears the rate and the amount in when the foreign currency changes. */
    fun selectAccount(id: String) {
        if (fieldsLocked || accountOptions.none { it.id == id }) return
        change { form ->
            val moved = form.withRecordForm(RecordFormRules.selectFromAccount(form.asRecordForm(), id, currencyOf))
            // The card stays only when it is an active card of the new account (the card of an edited rule that was bound to it);
            // else the payment method goes back to 帳戶扣款 with 新台幣 and no rate (週期紀錄-新增編輯.md 付款方式).
            val card = form.cardId?.let(::cardOf)
            if (card != null && !card.archived && card.boundAccountId == id) {
                moved.copy(cardId = form.cardId, consumptionCurrency = form.consumptionCurrency, rateText = form.rateText)
            } else {
                moved
            }
        }
    }

    /**
     * 變更付款方式: [id] is [RecordFormModel.ACCOUNT_DEBIT_ID] or the id of an offered card; any other id changes nothing. A card gives
     * 消費幣別 新台幣 and an empty rate; 帳戶扣款 hides 消費幣別 and goes back to 新台幣 with no rate; another card keeps the currency and the rate.
     * The field takes no input while 取得匯率 runs, or while the options are not read.
     */
    fun selectPaymentMethod(id: String) {
        if (fieldsLocked || !optionsReady) return
        val cardId = if (id == RecordFormModel.ACCOUNT_DEBIT_ID) null else (paymentCards.firstOrNull { it.id == id } ?: return).id
        change { it.withRecordForm(RecordFormRules.selectPaymentMethod(it.asRecordForm(), cardId, currencyOf)) }
    }

    /** 變更消費幣別: another currency clears the rate; the amount stays (the new currency checks it again). The same currency changes nothing. */
    fun selectConsumptionCurrency(currency: Currency) {
        if (fieldsLocked || !optionsReady) return
        change { it.withRecordForm(RecordFormRules.selectConsumptionCurrency(it.asRecordForm(), currency, currencyOf)) }
    }

    fun selectToAccount(id: String) {
        if (fieldsLocked || toAccountOptions.none { it.id == id }) return
        change { it.withRecordForm(RecordFormRules.selectToAccount(it.asRecordForm(), id, currencyOf)) }
    }

    fun selectCategory(id: String) {
        if (categoryOptions.none { it.id == id }) return
        change { it.copy(categoryId = id) }
    }

    /** Another cycle than 每 N 天 hides 間隔天數 and clears it. */
    fun selectPeriod(period: RecurringPeriod) = change {
        it.copy(period = period, intervalText = it.intervalText.takeIf { period == RecurringPeriod.EVERY_N_DAYS }.orEmpty())
    }

    /** 間隔天數; the field shows for 每 N 天 only, so the text is ignored for another cycle. */
    fun setIntervalDays(text: String) {
        if (state.form.period != RecurringPeriod.EVERY_N_DAYS) return
        change(RecurringField.IntervalDays) { it.copy(intervalText = text) }
    }

    /** Ignored while the start date is off (the rule generated a record). */
    fun selectStartDate(date: CalendarDate) {
        if (startDateLocked) return
        change { it.copy(startDate = date) }
    }

    fun setNote(text: String) = change { it.copy(note = text) }

    // Validation

    val check: RecurringFormCheck get() = check(state.form)

    /**
     * The message that the page draws under [field], or null. A required field that is not filled draws none, except
     * 金額, 匯率, 轉入金額 and 間隔天數 after the user edited the field.
     */
    fun shownError(field: RecurringField): String? {
        val current = check
        val message = current.messages[field] ?: return null
        return message.takeIf { field !in current.missing || field in state.touched }
    }

    /**
     * Save is on when every field is valid and filled, the options are read, an account and a category can be chosen,
     * and no 取得匯率 runs.
     */
    val canSave: Boolean
        get() = !state.saving && !state.fetchingRate && optionsReady && noAccountsHint == null && noCategoriesHint == null &&
            check.messages.isEmpty() && !check.valueOutOfRange

    private fun check(form: RecurringForm, currencyOf: CurrencyOf = this.currencyOf): RecurringFormCheck {
        val messages = linkedMapOf<RecurringField, String>()
        val missing = linkedSetOf<RecurringField>()
        fun markMissing(field: RecurringField, message: String) {
            messages[field] = message
            missing += field
        }
        val transfer = form.type == TransactionType.TRANSFER
        // The amount, the rate, the amount in and the TWD value follow the rules of the record form (收支紀錄-新增編輯.md).
        val record = form.asRecordForm()
        val currencies = RecordFormRules.currenciesOf(record, currencyOf)
        val errors = RecordFormRules.validate(record, currencyOf)
        errors.amount?.let { if (form.amountText.isBlank()) markMissing(RecurringField.Amount, it) else messages[RecurringField.Amount] = it }
        if (form.accountId == null) markMissing(RecurringField.Account, accountPlaceholder(transfer) + REQUIRED_STOP)
        if (transfer && form.toAccountId == null) {
            markMissing(RecurringField.ToAccount, "請選擇轉入帳戶。")
        } else if (currencies.unsupportedTransfer) {
            messages[RecurringField.ToAccount] = RecordFormRules.UNSUPPORTED_TRANSFER
        }
        if (!transfer && form.categoryId == null) markMissing(RecurringField.Category, "請選擇分類。")
        errors.fee?.let { messages[RecurringField.Fee] = it }
        errors.rate?.let { if (form.rateText.isBlank()) markMissing(RecurringField.Rate, it) else messages[RecurringField.Rate] = it }
        errors.amountIn?.let {
            if (form.amountInText.isBlank() && !form.amountInOverflow) markMissing(RecurringField.AmountIn, it)
            else messages[RecurringField.AmountIn] = it
        }
        if (form.period == null) markMissing(RecurringField.Period, "請選擇週期。")
        if (form.period == RecurringPeriod.EVERY_N_DAYS && intervalDaysOf(form.intervalText) == null) {
            if (form.intervalText.isBlank()) markMissing(RecurringField.IntervalDays, RecurringFormTexts.INTERVAL_REQUIRED)
            else messages[RecurringField.IntervalDays] = RecurringFormTexts.INTERVAL_OUT_OF_RANGE
        }
        val start = form.startDate
        if (start == null) {
            markMissing(RecurringField.StartDate, "請選擇起始日。")
        } else if (start != original?.startDate && start < today()) {
            // Only a date that the user picked is checked: an edited rule may keep an original date before today.
            messages[RecurringField.StartDate] = "起始日不可早於今天"
        }
        if (form.note.length > TransactionService.MAX_NOTE_LENGTH) messages[RecurringField.Note] = "備註不可超過 100 字"
        return RecurringFormCheck(messages, missing, valueOutOfRange = errors.valueOutOfRange || creditedOutOfRange(form, currencyOf))
    }

    /**
     * 入帳金額 of a card rule in a foreign currency is the whole TWD amount that each record credits, 1 to 999,999,999. A valid amount
     * and a valid rate that give another value (below 1, or above the limit, or not held in a 64-bit integer) have no message in the
     * document; the rule cannot be saved then and 入帳金額 shows `-`.
     */
    private fun creditedOutOfRange(form: RecurringForm, currencyOf: CurrencyOf): Boolean {
        val inputs = creditedInputs(form, currencyOf) ?: return false
        return creditedOf(inputs.amount, inputs.currency, inputs.rate) == null
    }

    /** The valid amount and the valid rate of a card rule in a foreign currency; null when the form has no 入帳金額 or one of them is not valid. */
    private fun creditedInputs(form: RecurringForm, currencyOf: CurrencyOf): CreditedInputs? {
        val record = form.asRecordForm()
        val currencies = RecordFormRules.currenciesOf(record, currencyOf)
        if (!currencies.creditedField) return null
        val amount = RecordFormRules.amountCheck(record, currencies) as? AmountCheck.Valid ?: return null
        val rate = checkRateText(form.rateText) as? RateCheck.Valid ?: return null
        return CreditedInputs(amount.minor, currencies.consumptionCurrency, rate.rate)
    }

    private class CreditedInputs(val amount: Long, val currency: Currency, val rate: ExchangeRate)

    private fun creditedOf(amount: Long, currency: Currency, rate: ExchangeRate): Long? = try {
        TwdConversion.toTwd(amount, currency, rate).takeIf { it in 1..Amounts.MAX_INPUT }
    } catch (e: DomainException) {
        null
    }

    /** The text of 入帳金額: `NT$ 965` = 金額 x 匯率 rounded half up, or `-` while the amount or the rate is empty or not valid. */
    private fun creditedText(form: RecurringForm): String {
        val inputs = creditedInputs(form, currencyOf) ?: return RecurringFormTexts.NO_VALUE
        val credited = creditedOf(inputs.amount, inputs.currency, inputs.rate) ?: return RecurringFormTexts.NO_VALUE
        return MoneyFormat.format(credited, Currency.TWD)
    }

    // 取得匯率

    /** The foreign currency of the rate field, or null when the form shows none. */
    private val rateCurrency: Currency? get() = currencies.rateCurrency

    /** 取得匯率 takes a tap when the rate field shows and nothing else runs: no save, no dialog, no fetch, the options are read. */
    val canFetchRate: Boolean
        get() = RecordFormRules.fetchRateEnabled(
            rateCurrency, optionsReady && editable && !state.fetchingRate && !state.discardDialogOpen, today(),
        )

    /**
     * The click on 取得匯率: the button shows loading, the account fields and 儲存 are off until [finishFetchRate]. The
     * date is today. Null when nothing starts: no rate field, a fetch runs, a save runs, or the discard dialog is open.
     */
    fun beginFetchRate(): RateFetchRequest? {
        val currency = rateCurrency
        if (currency == null || !canFetchRate) return null
        state = state.copy(fetchingRate = true, fetchError = null)
        return RateFetchRequest(currency, today(), today())
    }

    /** Asks the rate source. It changes no state; a cancellation passes on, and any other failure is a service failure. */
    suspend fun performFetchRate(request: RateFetchRequest): RateFetchResult = try {
        fetchRate(request.rateCurrency, request.date, request.today)
    } catch (e: Exception) {
        rethrowCancellation(e)
        RateFetchResult.ServiceFailure
    }

    /**
     * Applies the result by the rows of 情境「點擊取得匯率」: the controls come back. A rate replaces the field and the
     * amount in of a transfer follows; a failure keeps the rate field as it is and shows its message above the form. A
     * rate above what the field accepts shows in the field with the message of the field, and 儲存 stays off. A result
     * for a form that no longer asks for the currency of the request (the type or an account changed) changes nothing.
     */
    fun finishFetchRate(request: RateFetchRequest, result: RateFetchResult) {
        if (!state.fetchingRate) return
        var next = state.copy(fetchingRate = false)
        if (rateCurrency == request.rateCurrency) {
            next = when (result) {
                is RateFetchResult.Success -> {
                    val form = next.form.withRecordForm(RecordFormRules.withRate(next.form.asRecordForm(), result.rate.toString(), currencyOf))
                    next.copy(form = form, touched = touchedAfter(next.form, form, RecurringField.Rate))
                }
                else -> next.copy(fetchError = RecordFormRules.fetchErrorOf(result, request))
            }
        }
        state = next
    }

    // Cancel, back arrow and system back

    /** The click on 取消, `arrow_back`, or the system back key. */
    fun tapCancel(): FormCancelResult {
        if (state.saving || state.discardDialogOpen) return FormCancelResult.Ignored
        if (state.ruleLoading || state.form == initialForm) return FormCancelResult.Leave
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
    fun beginSave(): RecurringSaveRequest? {
        if (!canSave || !gate.tryStart()) return null
        state = state.copy(saving = true, discardDialogOpen = false, fetchError = null)
        return RecurringSaveRequest(state.form, editId)
    }

    /**
     * Saves by the scenarios of the page document, from the top, and the first match ends it: rule gone, an account
     * archived since the choice, a category disabled since the choice, a card archived since the choice, a failed write, then the
     * success messages.
     */
    fun performSave(request: RecurringSaveRequest): RecurringSaveOutcome {
        val form = request.form
        return try {
            val checked = check(form, storedCurrencyOf)
            if (checked.messages.isNotEmpty() || checked.valueOutOfRange) return saveFailedOutcome()
            val stored = request.editId?.let { id -> rules.get(id) ?: return RecurringSaveOutcome.GoBack(RULE_GONE_ON_SAVE) }
            archivedAccountOutcome(form, stored)?.let { return it }
            disabledCategoryOutcome(form, stored)?.let { return it }
            archivedCardOutcome(form, stored)?.let { return it }
            val transfer = form.type == TransactionType.TRANSFER
            // The amount is in the currency of the account; the rate and the amount in only when the accounts need them.
            val values = RecordFormRules.draftOf(form.asRecordForm(), storedCurrencyOf)
            val draft = RecurringRuleDraft(
                type = form.type,
                amount = values.amount,
                accountId = form.accountId,
                toAccountId = form.toAccountId.takeIf { transfer },
                categoryId = form.categoryId.takeIf { !transfer },
                period = form.period ?: return saveFailedOutcome(),
                intervalDays = intervalDaysOf(form.intervalText).takeIf { form.period == RecurringPeriod.EVERY_N_DAYS },
                startDate = form.startDate ?: return saveFailedOutcome(),
                note = form.note,
                rate = values.rate,
                amountIn = values.amountIn,
                fee = values.fee.takeIf { transfer } ?: 0,
                cardId = form.cardId.takeIf { form.type == TransactionType.EXPENSE },
                consumptionCurrency = form.consumptionCurrency.takeIf { form.cardId != null && form.type == TransactionType.EXPENSE } ?: Currency.TWD,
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
        val before = state.form
        var form = before
        if (outcome is RecurringSaveOutcome.Stay) {
            form = form.copy(
                accountId = form.accountId.takeUnless { RecurringField.Account in outcome.clear },
                toAccountId = form.toAccountId.takeUnless { RecurringField.ToAccount in outcome.clear },
                categoryId = form.categoryId.takeUnless { RecurringField.Category in outcome.clear },
            )
            if (RecurringField.PaymentMethod in outcome.clear) {
                // The card that the save found archived is archived in the options too, so it is not offered again. 付款方式 goes back
                // to 帳戶扣款; the consumption currency and the rate go with the card.
                snapshot = snapshot?.let { read ->
                    read.copy(cards = read.cards.map { if (it.id == before.cardId) it.copy(archived = true) else it })
                }
                form = form.copy(cardId = null, consumptionCurrency = Currency.TWD, rateText = "")
            }
        }
        state = state.copy(form = form, saving = false, touched = touchedAfter(before, form, null))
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

    private fun archivedCardOutcome(form: RecurringForm, stored: RecurringRule?): RecurringSaveOutcome.Stay? {
        if (form.type != TransactionType.EXPENSE) return null
        val id = form.cardId ?: return null
        val card = cards?.get(id) ?: return null
        if (!card.archived || id == stored?.cardId) return null
        return RecurringSaveOutcome.Stay(RecordPaymentTexts.cardArchivedMessage(card.name), setOf(RecurringField.PaymentMethod))
    }

    private fun successMessage(created: Boolean, generated: Int): String = when {
        created && generated > 0 -> "儲存成功，已建立此週期紀錄規則，並產生 $generated 筆紀錄。"
        created -> "儲存成功，已建立此週期紀錄規則。"
        generated > 0 -> "儲存成功，此週期紀錄規則已更新，並產生 $generated 筆紀錄。"
        else -> "儲存成功，此週期紀錄規則已更新。"
    }

    // Helpers

    /** The form as a record form, so that the amount, rate and amount in follow the same rules; the date plays no part. */
    private fun RecurringForm.asRecordForm() = TransactionForm(
        type = type, date = today(), amountText = amountText, accountId = accountId, toAccountId = toAccountId,
        categoryId = categoryId, note = note, rateText = rateText, amountInText = amountInText, amountInOverflow = amountInOverflow,
        cardId = cardId, consumptionCurrency = consumptionCurrency, feeText = feeText,
    )

    private fun RecurringForm.withRecordForm(record: TransactionForm) = copy(
        type = record.type, amountText = record.amountText, accountId = record.accountId, toAccountId = record.toAccountId,
        categoryId = record.categoryId, rateText = record.rateText, amountInText = record.amountInText,
        amountInOverflow = record.amountInOverflow, cardId = record.cardId, consumptionCurrency = record.consumptionCurrency,
        feeText = record.feeText,
    )

    private fun cardOf(id: String): Card? = snapshot?.cards?.firstOrNull { it.id == id }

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

        /** The options of 消費幣別: 新台幣, then the ten foreign currencies, in the order of [Currency]. */
        private val CONSUMPTION_CURRENCY_OPTIONS: List<RecurringOption> = Currency.entries.map {
            RecurringOption(it.name, if (it == Currency.TWD) RecurringFormTexts.TWD_LABEL else it.name)
        }

        private const val RULE_GONE_ON_EDIT = "編輯失敗，此週期紀錄規則已不存在。"
        private const val RULE_GONE_ON_SAVE = "儲存失敗，此週期紀錄規則已不存在。"

        private const val NO_ACCOUNTS_HINT = "尚無可用帳戶，請先新增帳戶。"
        private const val NO_CATEGORIES_HINT = "尚無可用分類，請先新增分類。"
        /** A required-field message is its placeholder text with the final full stop (週期紀錄-新增編輯.md, 欄位說明). */
        private const val REQUIRED_STOP = "。"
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
            RecurringPeriod.EVERY_N_DAYS -> "每 N 天"
        }

        /** N of 每 N 天: an integer from 2 to 365 written with digits only (spaces around it are ignored), else null. */
        fun intervalDaysOf(text: String): Int? {
            val digits = text.trim()
            if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return null
            return digits.toIntOrNull()?.takeIf { it in RecurringService.MIN_INTERVAL_DAYS..RecurringService.MAX_INTERVAL_DAYS }
        }
    }
}
