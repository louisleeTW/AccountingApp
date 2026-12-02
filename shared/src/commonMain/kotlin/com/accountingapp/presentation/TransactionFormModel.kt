package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.balance.MinimumBalanceBreach
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardReward
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.FixedCategories
import com.accountingapp.domain.location.LocationSource
import com.accountingapp.domain.money.AmountLimits
import com.accountingapp.domain.money.AmountParse
import com.accountingapp.domain.money.AmountProblem
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.MoneyFormat
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.money.parseAmount
import com.accountingapp.domain.money.signedAmountTextPattern
import com.accountingapp.domain.rate.RateFetchResult
import com.accountingapp.domain.reconciliation.ReconciledObject
import com.accountingapp.domain.reconciliation.ReconciliationService
import com.accountingapp.domain.store.PastItem
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreEntry
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.LineItems
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.domain.transaction.toTransaction

enum class FormField { Account, ToAccount, Category, Store, Card }

/**
 * The accounts a form lists: the active ones and those in [keep], by name ascending, never a points account (收支紀錄.md
 * 可選的帳戶與分類; a points account takes no part in balances, reports, and budgets).
 */
private fun List<Account>.selectableAccounts(keep: Set<String>): List<Account> =
    filter { !it.isPoints && (!it.archived || it.id in keep) }.sortedBy { it.name.lowercase() }

/**
 * The categories a form lists: the enabled ones and [keep]; the fixed categories first in the order 手續費, 信用卡回饋, 對帳調整,
 * then the others in creation order, not grouped (收支紀錄.md 可選的帳戶與分類).
 */
private fun List<Category>.selectableCategories(keep: String?): List<Category> =
    filter { it.enabled || it.id == keep }.sortedWith(compareBy({ FixedCategories.rankOf(it) ?: Int.MAX_VALUE }, { it.createdOrder }))

/**
 * The cards that the 付款方式 field offers for [accountId]: the active cards bound to the account, and the card [keep] (the card
 * of the edited record, archived or bound to another account), by name ascending (收支紀錄.md 付款方式與信用卡).
 */
private fun List<Card>.selectableCards(accountId: String?, keep: String?): List<Card> =
    filter { (!it.archived && it.boundAccountId == accountId) || it.id == keep }.sortedBy { it.name.lowercase() }

/**
 * What the user typed and picked in the record form. [accountId] is the source account of a transfer. The amount is in
 * the currency of that account; [rateText] and [amountInText] are used only when the accounts need them (see [FormCurrencies]).
 */
data class TransactionForm(
    val type: TransactionType,
    val date: CalendarDate,
    val amountText: String,
    val accountId: String?,
    val toAccountId: String?,
    val categoryId: String?,
    val note: String,
    /** 匯率: 1 unit of the foreign currency = this many TWD. Empty when the form shows no rate field. */
    val rateText: String = "",
    /** 轉入金額, in the currency of the target account. Empty when the form shows no such field. */
    val amountInText: String = "",
    /** The calculated 轉入金額 is too big to hold ([amountInText] is then empty): it shows the upper limit message. */
    val amountInOverflow: Boolean = false,
    /**
     * The line items of an expense or income in the order of adding. With items, [amountText] holds the last calculated
     * amount (the field shows the calculation, not this text) and the user cannot type it.
     */
    val items: List<LineItemForm> = emptyList(),
    /** 整單折扣; "0" while the form has no item. */
    val receiptDiscountText: String = RecordFormRules.RECEIPT_DISCOUNT_DEFAULT,
    /** The store of an expense or income, or null. A transfer has none. */
    val storeId: String? = null,
    /** 付款方式: the card of an expense or income, or null for 帳戶扣款. A transfer has none. */
    val cardId: String? = null,
    /** 消費幣別 of a card record: the currency of the amount, the line items, and 整單折扣. TWD without a card. */
    val consumptionCurrency: Currency = Currency.TWD,
    /** 入帳金額 of a card record in a foreign currency, in TWD. Empty when the form shows no such field. */
    val creditedText: String = "",
    /** 回饋 of a card expense, in the unit of the reward account of the card: the text of the field. Empty while the field is hidden. */
    val rewardText: String = "",
    /**
     * The reward is the user's: typed by the user, or marked so on the saved record. It is not calculated again until 重新計算
     * (收支紀錄-新增編輯.md 欄位「回饋」). It is stored with the record.
     */
    val rewardManual: Boolean = false,
    /** The reward field shows. The record form model sets it by [RewardFormRules]; a form that is not a card expense never has it. */
    val rewardShown: Boolean = false,
    /**
     * The edited record has a posted reward that this form still keeps: the card is the card of the record and the category was not
     * changed to 對帳調整. A card that lost its rate then still shows the saved reward. It stays false once the form leaves them.
     */
    val rewardPosted: Boolean = false,
    /**
     * 手續費 of a transfer, in the currency of the source account: the text of the field. Empty (or 0) is no fee. A form that is no
     * transfer has none: a type switch clears it.
     */
    val feeText: String = "",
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
    val amountIn: String? = null,
    val rate: String? = null,
    /** The TWD value of the amount at the rate does not fit in a 64-bit integer: no message exists for it, and the record cannot be saved. */
    val valueOutOfRange: Boolean = false,
    /** The messages of each line item, in the order of the items; empty when the form shows no item. */
    val lineItems: List<LineItemErrors> = emptyList(),
    val receiptDiscount: String? = null,
    /** The form has items but an item field or 整單折扣 is not complete or valid, so there is no amount yet (the field shows `-`). */
    val amountPending: Boolean = false,
    /** The message of 入帳金額 of a card record in a foreign currency. */
    val credited: String? = null,
    /** The message of the reward field while it shows. */
    val reward: String? = null,
    /** The message of 手續費 of a transfer. */
    val fee: String? = null,
) {
    val canSave: Boolean
        get() = amount == null && account == null && toAccount == null && category == null && note == null &&
            amountIn == null && rate == null && !valueOutOfRange && lineItems.all { it.none } && receiptDiscount == null &&
            !amountPending && credited == null && reward == null && fee == null
}

/**
 * One line item of the form: what the user typed. [key] names the item for the screen and for each change; it stays the
 * same when another item is deleted. A new item has quantity 1 and discount 0.
 */
data class LineItemForm(
    val key: Long,
    val name: String = "",
    val unitPriceText: String = "",
    val quantityText: String = "1",
    val discountText: String = "0",
)

enum class LineItemField { Name, UnitPrice, Quantity, Discount }

/** The messages of the fields of one line item; null for a valid field. A message of an empty field exists before the user edits it. */
data class LineItemErrors(val name: String?, val unitPrice: String?, val quantity: String?, val discount: String?) {
    val none: Boolean get() = name == null && unitPrice == null && quantity == null && discount == null
}

/** The texts of the line item fields of the record form (收支紀錄-新增編輯.md, `明細項目`). */
object LineItemTexts {
    const val NAME_LABEL = "品項名稱 *"
    const val NAME_PLACEHOLDER = "請輸入品項名稱"
    const val UNIT_PRICE_LABEL = "單價 *"
    const val UNIT_PRICE_PLACEHOLDER = "請輸入單價"
    const val QUANTITY_LABEL = "數量 *"
    const val QUANTITY_PLACEHOLDER = "請輸入數量"
    const val DISCOUNT_LABEL = "折扣"
    const val DISCOUNT_PLACEHOLDER = "選填折扣"
    const val SUBTOTAL_LABEL = "小計"
    const val ADD_LABEL = "新增明細項目"
    const val RECEIPT_DISCOUNT_LABEL = "整單折扣"
    const val RECEIPT_DISCOUNT_PLACEHOLDER = "請輸入整單折扣"

    /** Title of the delete button of an item. */
    const val DELETE_ITEM_TITLE = "刪除明細項目"

    /** Title of the add button (and of 從過去品項帶入) at 100 items. */
    const val MAX_ITEMS_TITLE = "最多 100 筆明細項目"

    /** Title of the disabled amount field of a record with items. */
    const val AMOUNT_DISABLED_TITLE = "金額由明細項目計算"

    const val NAME_REQUIRED = "請輸入品項名稱。"
    const val NAME_TOO_LONG = "品項名稱不可超過 50 字。"
    const val UNIT_PRICE_REQUIRED = "請輸入單價。"
    const val QUANTITY_INVALID = "數量須為 1 到 999 的整數。"
    const val DISCOUNT_ABOVE_PRODUCT = "折扣不可大於單價乘以數量。"

    /** The subject words of the amount format messages, and the message of a calculated amount below the minimum. */
    const val UNIT_PRICE_SUBJECT = "單價"
    const val DISCOUNT_SUBJECT = "折扣"
    const val RECEIPT_DISCOUNT_SUBJECT = "整單折扣"

    fun amountBelowMinimum(minimum: String) = "金額須至少為 $minimum，請調整明細項目或整單折扣。"

    /** The title of the item at [position] (1 is the first): `明細項目 1` (frames 76:634, 124:115). */
    fun itemTitle(position: Int) = "明細項目 $position"
}

/** The texts of the store field and of 從過去品項帶入 in the record form (收支紀錄-新增編輯.md `表單`, `儲存`). */
object RecordStoreTexts {
    const val STORE_LABEL = "商店"
    const val STORE_PLACEHOLDER = "選填商店"

    /** Title of the `close` icon in a store field that has a store. */
    const val CLEAR_STORE_TITLE = "清除商店"
    const val PAST_ITEMS_LABEL = "從過去品項帶入"

    /** Title of 從過去品項帶入 while no account or no store is chosen. */
    const val PAST_ITEMS_NEEDS_STORE_TITLE = "請先選擇帳戶與商店"

    /** The message of a save with a store that was disabled after it was selected; [name] is the store name. */
    fun storeDisabledMessage(name: String) = "儲存失敗，商店($name)已停用，請重新選擇。"
}

/** The texts of the payment method, the consumption currency, and 入帳金額 of the record form (收支紀錄-新增編輯.md `表單`, `儲存`). */
object RecordPaymentTexts {
    const val PAYMENT_METHOD_LABEL = "付款方式 *"
    const val ACCOUNT_DEBIT_LABEL = "帳戶扣款"
    const val CONSUMPTION_CURRENCY_LABEL = "消費幣別 *"

    /** The option of the consumption currency TWD; a foreign currency shows its code. */
    const val TWD_LABEL = "新台幣"

    /** The name of the amount field while the consumption currency is foreign. */
    const val FOREIGN_AMOUNT_LABEL = "外幣金額 *"
    const val CREDITED_LABEL = "入帳金額 *"
    const val CREDITED_PLACEHOLDER = "請輸入入帳金額"
    const val CREDITED_REQUIRED = "請輸入入帳金額。"
    const val CREDITED_SUBJECT = "入帳金額"

    /** The titles of the bottom sheets of the two drop-downs on a narrow screen. */
    const val PAYMENT_METHOD_SHEET_TITLE = "付款方式"
    const val CONSUMPTION_CURRENCY_SHEET_TITLE = "消費幣別"

    /** The message of a save with a card that was archived after it was selected; [name] is the card name. */
    fun cardArchivedMessage(name: String) = "儲存失敗，信用卡($name)已封存，請重新選擇。"
}

/** The texts of the reward field and of 重新計算 in the record form (收支紀錄-新增編輯.md `表單`). */
object RecordRewardTexts {
    const val REWARD_LABEL = "回饋 *"
    const val REWARD_PLACEHOLDER = "請輸入回饋"
    const val REWARD_REQUIRED = "請輸入回饋。"
    const val REWARD_INVALID = "回饋須為 0 到 999,999,999 的整數。"
    const val RECALCULATE_LABEL = "重新計算"

    /** Title of 重新計算 while the card has no reward rate. */
    const val NO_RATE_TITLE = "此信用卡沒有回饋率"

    /** The unit of a cash reward: the reward account is a TWD account. A points reward shows the unit of the points account. */
    const val CASH_UNIT = "TWD"
}

/** The texts of the fee field of a transfer in the record form (收支紀錄-新增編輯.md 表單 欄位「手續費」). */
object RecordFeeTexts {
    const val FEE_LABEL = "手續費"
    const val FEE_PLACEHOLDER = "選填手續費"

    /** A source in TWD, JPY, or KRW: a fee below 0 or with decimals. */
    const val INTEGER_INVALID = "手續費須為 0 或大於 0 的整數。"

    /** A source in another currency: a fee below 0 or with more than 2 decimals. */
    const val DECIMAL_INVALID = "手續費須為 0 或大於 0 的數字，最多 2 位小數。"

    /** A fee above 999,999,999 whole units, in every currency. */
    const val TOO_LARGE = "手續費不可超過 999,999,999。"
}

/** One line item as the screen draws it. A message of an empty field shows only after the user edited that field. */
data class LineItemView(
    val key: Long,
    val name: String,
    val unitPrice: String,
    val quantity: String,
    val discount: String,
    val nameError: String?,
    val unitPriceError: String?,
    val quantityError: String?,
    val discountError: String?,
    /** `USD 24.00`, or `-` while the unit price, quantity, or discount is empty or not valid. */
    val subtotalText: String,
)

/** The field of one line item that the user edited, for the messages of empty fields. */
data class LineItemTouch(val key: Long, val field: LineItemField)

/** The 切換為轉帳 dialog (size S). */
data class TransferDialogView(val title: String, val body: String, val cancelLabel: String, val confirmLabel: String)

/**
 * One line of the minimum balance dialog: `帳戶名稱：儲存後餘額 NT$ 800，存款下限 NT$ 1,000`.
 * The three parts are separate so that the screen can draw the name and the balance in different styles.
 */
data class MinimumBalanceLine(val accountName: String, val balanceText: String, val minimumText: String) {
    val text: String get() = "$accountName：$balanceText，$minimumText"
}

/** The line of the minimum balance dialog for one account that a save takes below its minimum balance. */
internal fun minimumBalanceLineOf(breach: MinimumBalanceBreach) = MinimumBalanceLine(
    accountName = breach.account.name,
    balanceText = "儲存後餘額 ${MoneyFormat.format(breach.balanceAfter, breach.account.currency)}",
    minimumText = "存款下限 ${MoneyFormat.format(requireNotNull(breach.account.minimumBalance), breach.account.currency)}",
)

/**
 * One line of the reminder for a reconciled month: `名稱：yyyy/MM`, the name of an account or a card and the reconciled month (收支紀錄-新增編輯.md
 * 已對帳月份提醒 Dialog). The two parts are separate so that the screen can draw them in different styles.
 */
data class ReconciledLine(val objectName: String, val monthText: String) {
    val text: String get() = "$objectName：$monthText"
}

internal fun reconciledLineOf(item: ReconciledObject) = ReconciledLine(item.name, MonthlyViewModel.monthText(item.key.month))

/** The texts of the reminder for a reconciled month (收支紀錄-新增編輯.md 已對帳月份提醒 Dialog 欄位說明; size S). */
object ReconciledReminderTexts {
    const val TITLE = "紀錄所在月份已對帳"
    const val SAVE_BODY = "儲存後，下列帳戶或信用卡在該月份將改為未對帳，是否仍要儲存？"
    const val DELETE_BODY = "刪除後，下列帳戶或信用卡在該月份將改為未對帳，是否仍要刪除？"
    const val BACK_LABEL = "返回"
    const val SAVE_CONFIRM_LABEL = "仍要儲存"
    const val DELETE_CONFIRM_LABEL = "仍要刪除"
}

/** The reminder dialog (size S): the title, the sentence of a save or of a delete, one line per object, and the two buttons. */
data class ReconciledDialogView(
    val title: String,
    val body: String,
    val lines: List<ReconciledLine>,
    val backLabel: String,
    val confirmLabel: String,
)

/**
 * The reminder that is open: its [lines], whether it asks about a delete ([forDelete]; else about a save), and, for a save, whether the
 * minimum balance dialog was confirmed before it ([minimumConfirmed]), so that 仍要儲存 does not ask the minimum balance again.
 */
data class ReconciledReminder(val lines: List<ReconciledLine>, val forDelete: Boolean, val minimumConfirmed: Boolean = false) {
    fun view() = ReconciledDialogView(
        title = ReconciledReminderTexts.TITLE,
        body = if (forDelete) ReconciledReminderTexts.DELETE_BODY else ReconciledReminderTexts.SAVE_BODY,
        lines = lines,
        backLabel = ReconciledReminderTexts.BACK_LABEL,
        confirmLabel = if (forDelete) ReconciledReminderTexts.DELETE_CONFIRM_LABEL else ReconciledReminderTexts.SAVE_CONFIRM_LABEL,
    )
}

sealed class SaveOutcome {
    data class Saved(val message: String) : SaveOutcome()
    /** Nothing was saved: the save lowers these accounts below their minimum balance. The screen asks the user first. */
    data class ConfirmMinimum(val lines: List<MinimumBalanceLine>) : SaveOutcome()
    /** Nothing was saved: the record touches these objects in a reconciled month. The screen asks the user first (after the minimum balance). */
    data class ConfirmReconciled(val lines: List<ReconciledLine>) : SaveOutcome()
    /** Leave the form and reload the previous page, with an error. */
    data class GoBack(val message: String) : SaveOutcome()
    /** Stay on the form, keep the input, clear the named fields, and show the error. */
    data class Stay(val message: String, val clear: Set<FormField> = emptySet()) : SaveOutcome()
}

sealed class DeleteOutcome {
    data class Deleted(val message: String) : DeleteOutcome()
    /** Nothing was deleted: the record touches these objects in a reconciled month. The delete dialog stays open and the screen asks first. */
    data class ConfirmReconciled(val lines: List<ReconciledLine>) : DeleteOutcome()
    data class GoBack(val message: String) : DeleteOutcome()
    data class Failed(val message: String) : DeleteOutcome()
}

/** The currency of an account by its id; null for no account or an unknown one. */
internal typealias CurrencyOf = (String?) -> Currency?

/**
 * What the accounts of a form mean for its currency fields (收支紀錄.md 幣別與金額, 匯率與新台幣價值, 跨幣別轉帳).
 * [fromCurrency] is the currency of [TransactionForm.accountId] and [toCurrency] that of the target account of a transfer.
 */
internal class FormCurrencies(
    val type: TransactionType,
    val fromCurrency: Currency?,
    val toCurrency: Currency?,
    /** The expense or income is paid with a card: its amounts are in [consumptionCurrency], not in the currency of the account. */
    val cardPayment: Boolean = false,
    val consumptionCurrency: Currency = Currency.TWD,
    /** The text of 手續費 of a transfer is a number above 0 (valid or not): two accounts of one foreign currency then need a rate. */
    val feeAboveZero: Boolean = false,
) {
    val transfer: Boolean = type == TransactionType.TRANSFER

    /**
     * The currency of 金額, the line items, and 整單折扣: the consumption currency of a card record, else the currency of the
     * (source) account (收支紀錄.md 幣別與金額). Null before an account is chosen.
     */
    val amountCurrency: Currency? = if (cardPayment) consumptionCurrency else fromCurrency

    /** A card record in a foreign currency has 匯率, 取得匯率, and 入帳金額 (收支紀錄.md 刷卡紀錄的消費幣別). */
    val creditedField: Boolean = cardPayment && consumptionCurrency.isForeign

    /** A transfer between two different foreign currencies: not supported. */
    val unsupportedTransfer: Boolean = transfer && fromCurrency != null && toCurrency != null && fromCurrency != toCurrency &&
        fromCurrency.isForeign && toCurrency.isForeign

    /**
     * A transfer between two accounts of one foreign currency with a fee above 0: it has one amount and 匯率 (收支紀錄.md 轉帳手續費),
     * and no 轉入金額. With no fee, or with a fee of 0, it has no rate.
     */
    val feeNeedsRate: Boolean = transfer && feeAboveZero && fromCurrency != null && fromCurrency == toCurrency && fromCurrency.isForeign

    /**
     * The foreign currency of the rate field, or null when the form has none: an expense or income of a foreign account,
     * a transfer between a TWD account and a foreign account, or a transfer between two accounts of one foreign currency with a fee.
     */
    val rateCurrency: Currency? = when {
        cardPayment -> consumptionCurrency.takeIf { it.isForeign }
        !transfer -> fromCurrency?.takeIf { it.isForeign }
        feeNeedsRate -> fromCurrency
        fromCurrency == null || toCurrency == null || fromCurrency == toCurrency || unsupportedTransfer -> null
        fromCurrency.isForeign -> fromCurrency
        else -> toCurrency
    }

    /** A transfer between a TWD account and a foreign account: it has 轉出金額, 匯率, and 轉入金額. */
    val crossTransfer: Boolean = transfer && rateCurrency != null && !feeNeedsRate
}

/** The result of checking the text of an amount of a line item (unit price, discount, receipt discount). */
internal sealed interface NumberCheck {
    /** The exact value in the smallest unit of the currency of the account. */
    data class Value(val minor: Long) : NumberCheck

    /** The text is a valid number, but no account is chosen, so its value in the smallest unit is not known. */
    data object Unknown : NumberCheck

    data class Invalid(val message: String) : NumberCheck
}

/** The amount that the line items give. */
internal sealed interface LineCalculation {
    data class Amount(val minor: Long) : LineCalculation

    /** An item field or 整單折扣 is not complete or valid, or no account is chosen: there is no amount yet. */
    data object Pending : LineCalculation

    /** A product or the sum does not fit in a 64-bit integer: far above the upper limit. */
    data object Overflow : LineCalculation
}

/** The checks of one line item and the calculation of the amount (收支紀錄.md 明細項目與整單折扣, 收支紀錄-新增編輯.md 明細項目). */
internal object LineItemRules {
    /**
     * [item] is set when every field is valid and the currency is known. [subtotal] needs only a valid unit price, quantity,
     * and discount (the name is not part of it); it is null when one of them is not valid or the subtotal does not fit in 64 bits.
     */
    class ItemCheck(val errors: LineItemErrors, val item: LineItem?, val subtotal: Long?)

    fun check(form: LineItemForm, currency: Currency?): ItemCheck {
        val name = form.name.trim()
        val nameError = when {
            name.isEmpty() -> LineItemTexts.NAME_REQUIRED
            name.length > LineItems.MAX_NAME_LENGTH -> LineItemTexts.NAME_TOO_LONG
            else -> null
        }
        val price = checkUnitPrice(form.unitPriceText, currency)
        val quantity = parseQuantity(form.quantityText)
        var discount = checkNonNegative(form.discountText, currency, LineItemTexts.DISCOUNT_SUBJECT)
        // The discount is compared with unit price x quantity once both are valid. A product that does not fit in 64 bits is above any discount.
        if (discount is NumberCheck.Value && price is NumberCheck.Value && quantity != null) {
            val product = LineItems.productOf(price.minor, quantity)
            if (product != null && discount.minor > product) discount = NumberCheck.Invalid(LineItemTexts.DISCOUNT_ABOVE_PRODUCT)
        }
        val errors = LineItemErrors(
            name = nameError,
            unitPrice = (price as? NumberCheck.Invalid)?.message,
            quantity = LineItemTexts.QUANTITY_INVALID.takeIf { quantity == null },
            discount = (discount as? NumberCheck.Invalid)?.message,
        )
        val priceMinor = (price as? NumberCheck.Value)?.minor
        val discountMinor = (discount as? NumberCheck.Value)?.minor
        val numericItem = if (priceMinor != null && quantity != null && discountMinor != null) {
            LineItem(name, priceMinor, quantity, discountMinor)
        } else {
            null
        }
        return ItemCheck(errors, numericItem.takeIf { nameError == null }, numericItem?.subtotal)
    }

    fun checkReceiptDiscount(text: String, currency: Currency?): NumberCheck = checkNonNegative(text, currency, LineItemTexts.RECEIPT_DISCOUNT_SUBJECT)

    /** The amount of a form with items: the sum of the subtotals minus 整單折扣, when every field is valid and an account is chosen. */
    fun calculate(form: TransactionForm, currency: Currency?): LineCalculation {
        if (currency == null) return LineCalculation.Pending
        val items = form.items.map { check(it, currency).item ?: return LineCalculation.Pending }
        val receiptDiscount = (checkReceiptDiscount(form.receiptDiscountText, currency) as? NumberCheck.Value)?.minor
            ?: return LineCalculation.Pending
        return LineItems.amountOf(items, receiptDiscount)?.let(LineCalculation::Amount) ?: LineCalculation.Overflow
    }

    /** The unit price: required, above 0. A value that does not fit in a 64-bit integer gets the format message (the unit price has no upper limit of its own). */
    private fun checkUnitPrice(text: String, currency: Currency?): NumberCheck {
        val cleaned = text.trim().replace(",", "")
        if (cleaned.isEmpty()) return NumberCheck.Invalid(LineItemTexts.UNIT_PRICE_REQUIRED)
        val formatMessage = amountFormatMessage(LineItemTexts.UNIT_PRICE_SUBJECT, currency ?: Currency.TWD)
        if (currency == null) return if (looseNumber(cleaned)?.positive == true) NumberCheck.Unknown else NumberCheck.Invalid(formatMessage)
        val parsed = parseAmount(text, currency, min = Long.MIN_VALUE, max = Long.MAX_VALUE)
        return if (parsed is AmountParse.Value && parsed.minor >= 1) NumberCheck.Value(parsed.minor) else NumberCheck.Invalid(formatMessage)
    }

    /** A discount or 整單折扣: optional (empty is 0), 0 or more. */
    private fun checkNonNegative(text: String, currency: Currency?, subject: String): NumberCheck {
        val cleaned = text.trim().replace(",", "")
        if (cleaned.isEmpty()) return NumberCheck.Value(0)
        val formatMessage = nonNegativeFormatMessage(subject, currency ?: Currency.TWD)
        if (currency == null) return if (looseNumber(cleaned)?.nonNegative == true) NumberCheck.Unknown else NumberCheck.Invalid(formatMessage)
        val parsed = parseAmount(text, currency, min = Long.MIN_VALUE, max = Long.MAX_VALUE)
        return if (parsed is AmountParse.Value && parsed.minor >= 0) NumberCheck.Value(parsed.minor) else NumberCheck.Invalid(formatMessage)
    }

    /** `折扣須為 0 或大於 0 的整數。` for an integer currency, `折扣須為 0 或大於 0 的數字，最多 2 位小數。` for the others. */
    private fun nonNegativeFormatMessage(subject: String, currency: Currency): String =
        if (currency.isInteger) "${subject}須為 0 或大於 0 的整數。" else "${subject}須為 0 或大於 0 的數字，最多 2 位小數。"

    private class LooseNumber(val positive: Boolean, val nonNegative: Boolean)

    /** No account is chosen, so the decimal places are not checked: only the sign and the zero of a number are read. Null when the text is no number. */
    private fun looseNumber(cleaned: String): LooseNumber? {
        val match = signedAmountTextPattern.matchEntire(cleaned) ?: return null
        val (sign, whole, fraction) = match.destructured
        if (whole.isEmpty() && fraction.isEmpty()) return null
        val zero = whole.all { it == '0' } && fraction.all { it == '0' }
        return LooseNumber(positive = sign.isEmpty() && !zero, nonNegative = sign.isEmpty() || zero)
    }

    /** A whole number from 1 to 999 written with digits only; null otherwise (empty, a sign, a decimal point, any other character, or out of range). */
    private fun parseQuantity(text: String): Int? {
        val digits = text.trim()
        if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return null
        return digits.toIntOrNull()?.takeIf { it in LineItems.MIN_QUANTITY..LineItems.MAX_QUANTITY }
    }
}

/** The result of checking the text of 手續費: the fee in the smallest unit of the source currency (0 for no fee), or the message. */
internal sealed interface FeeCheck {
    /** [minor] is in the smallest unit of the source account; it is 0 while no source account is chosen (the value is not known then). */
    data class Valid(val minor: Long) : FeeCheck

    data class Invalid(val message: String) : FeeCheck
}

/**
 * The rules of 手續費 of a transfer (收支紀錄-新增編輯.md 表單 欄位「手續費」; 收支紀錄.md 轉帳手續費): optional, 0 to 999,999,999 whole
 * units of the source currency, with the decimals of that currency. The format is checked before the range.
 */
internal object FeeRules {
    private const val LIMIT_WHOLE = "999999999"

    /**
     * An empty text is no fee. With a source account ([currency] set): a negative number or a wrong number of decimals gets
     * [RecordFeeTexts.INTEGER_INVALID] (TWD, JPY, KRW) or [RecordFeeTexts.DECIMAL_INVALID]; a fee above 999,999,999 whole units
     * gets [RecordFeeTexts.TOO_LARGE]. With no source account the decimals are not checked and the messages are those of TWD.
     */
    fun check(text: String, currency: Currency?): FeeCheck {
        val cleaned = text.trim().replace(",", "")
        if (cleaned.isEmpty()) return FeeCheck.Valid(0)
        if (currency == null) return checkWithoutAccount(cleaned)
        val formatMessage = if (currency.isInteger) RecordFeeTexts.INTEGER_INVALID else RecordFeeTexts.DECIMAL_INVALID
        return when (val parsed = parseAmount(text, currency, min = Long.MIN_VALUE, max = Long.MAX_VALUE)) {
            AmountParse.Blank -> FeeCheck.Valid(0)
            // A whole part that does not fit in a Long is too large, unless the text is negative.
            is AmountParse.Invalid ->
                FeeCheck.Invalid(if (parsed.problem == AmountProblem.OutOfRange && !cleaned.startsWith("-")) RecordFeeTexts.TOO_LARGE else formatMessage)
            is AmountParse.Value -> when {
                parsed.minor < 0 -> FeeCheck.Invalid(formatMessage)
                parsed.minor > AmountLimits.maxFee(currency) -> FeeCheck.Invalid(RecordFeeTexts.TOO_LARGE)
                else -> FeeCheck.Valid(parsed.minor)
            }
        }
    }

    /** No source account is chosen, so the currency is unknown: a number from 0 up to 999,999,999 passes, with any decimals. */
    private fun checkWithoutAccount(cleaned: String): FeeCheck {
        val match = signedAmountTextPattern.matchEntire(cleaned) ?: return FeeCheck.Invalid(RecordFeeTexts.INTEGER_INVALID)
        val (sign, whole, fraction) = match.destructured
        if (whole.isEmpty() && fraction.isEmpty()) return FeeCheck.Invalid(RecordFeeTexts.INTEGER_INVALID)
        val wholeDigits = whole.trimStart('0')
        val zero = wholeDigits.isEmpty() && fraction.all { it == '0' }
        return when {
            sign.isNotEmpty() && !zero -> FeeCheck.Invalid(RecordFeeTexts.INTEGER_INVALID)
            wholeDigits.length > WHOLE_DIGITS_LIMIT || (wholeDigits == LIMIT_WHOLE && fraction.any { it != '0' }) ->
                FeeCheck.Invalid(RecordFeeTexts.TOO_LARGE)
            else -> FeeCheck.Valid(0)
        }
    }

    /**
     * The text is a number above 0, valid for the source currency or not (a fee of 1.234 USD is above 0 and shows its message). Only
     * such a fee asks two accounts of one foreign currency for a rate; an empty text, 0, a negative number, and no number do not.
     */
    fun isAboveZero(text: String): Boolean {
        val match = signedAmountTextPattern.matchEntire(text.trim().replace(",", "")) ?: return false
        val (sign, whole, fraction) = match.destructured
        if (sign.isNotEmpty() || (whole.isEmpty() && fraction.isEmpty())) return false
        return whole.any { it != '0' } || fraction.any { it != '0' }
    }
}

/** The rules of the record form for foreign accounts. They take the currencies from [CurrencyOf], so they read no database. */
internal object RecordFormRules {
    const val AMOUNT_SUBJECT = "金額"
    const val AMOUNT_IN_SUBJECT = "轉入金額"
    const val AMOUNT_REQUIRED = "請輸入金額。"
    const val AMOUNT_IN_REQUIRED = "請輸入轉入金額。"
    const val ACCOUNT_REQUIRED = "請選擇帳戶。"
    const val FROM_ACCOUNT_REQUIRED = "請選擇轉出帳戶。"
    const val TO_ACCOUNT_REQUIRED = "請選擇轉入帳戶。"
    const val CATEGORY_REQUIRED = "請選擇分類。"
    const val UNSUPPORTED_TRANSFER = "不支援兩種不同外幣之間的轉帳。"

    /**
     * 付款方式 back to 帳戶扣款: no card, the consumption currency TWD, and no rate, no 入帳金額, and no reward (the field is hidden
     * and the user's value and the manual mark go). The one place of this reset.
     */
    fun withoutCard(form: TransactionForm) = RewardFormRules.cleared(
        form.copy(cardId = null, consumptionCurrency = Currency.TWD, rateText = "", creditedText = ""),
    )

    /** The message of a failed 取得匯率 result, or null for a rate. One text for the record form and the rule form. */
    fun fetchErrorOf(result: RateFetchResult, request: RateFetchRequest): String? = when (result) {
        is RateFetchResult.Success -> null
        RateFetchResult.NoNetwork -> RecordFormModel.FETCH_NO_NETWORK_MESSAGE
        RateFetchResult.ServiceFailure -> RecordFormModel.FETCH_SERVICE_FAILURE_MESSAGE
        RateFetchResult.NoRateForDate -> "查無 ${request.rateCurrency.name} 於 ${formatDate(request.date)} 的匯率，請手動輸入匯率。"
    }

    /**
     * 取得匯率 takes a tap when the rate field shows ([rateCurrency] is not null), nothing else runs ([idle]), and the
     * date is set and valid. [date] is null when the date is empty or not valid: the button is off, with no title.
     */
    fun fetchRateEnabled(rateCurrency: Currency?, idle: Boolean, date: CalendarDate?): Boolean =
        rateCurrency != null && idle && date != null

    /** The rate field of a transfer with a fee above 0 appears, goes, or changes its meaning, with no rate typed in the new field. */
    fun rateFieldRestarted(old: TransactionForm, new: TransactionForm, currencyOf: CurrencyOf): Boolean {
        if (new.rateText.isNotEmpty()) return false
        val before = currenciesOf(old, currencyOf)
        val after = currenciesOf(new, currencyOf)
        if (!before.feeNeedsRate && !after.feeNeedsRate) return false
        return before.rateCurrency != after.rateCurrency || before.crossTransfer != after.crossTransfer || before.feeNeedsRate != after.feeNeedsRate
    }

    fun currenciesOf(form: TransactionForm, currencyOf: CurrencyOf) = FormCurrencies(
        form.type,
        currencyOf(form.accountId),
        currencyOf(form.toAccountId.takeIf { form.type == TransactionType.TRANSFER }),
        cardPayment = form.type != TransactionType.TRANSFER && form.cardId != null,
        consumptionCurrency = form.consumptionCurrency,
        feeAboveZero = form.type == TransactionType.TRANSFER && FeeRules.isAboveZero(form.feeText),
    )

    /** The default text of 整單折扣, also the text while the form has no item. */
    const val RECEIPT_DISCOUNT_DEFAULT = "0"

    /** The message text of an amount that the items do not give yet: no message shows, and the form cannot be saved. */
    private const val AMOUNT_PENDING = ""

    /** The form has line items: only an expense or income shows them. */
    fun hasItems(form: TransactionForm): Boolean = form.type != TransactionType.TRANSFER && form.items.isNotEmpty()

    /** With items the amount is calculated from them; else it is the text that the user typed. */
    fun amountCheck(form: TransactionForm, currencies: FormCurrencies): AmountCheck =
        if (hasItems(form)) itemsAmountCheck(form, currencies.amountCurrency)
        else checkAmountText(form.amountText, currencies.amountCurrency, AMOUNT_SUBJECT, AMOUNT_REQUIRED)

    /**
     * The calculated amount against the range of an amount. A calculation that does not fit in a 64-bit integer is above
     * the upper limit. An incomplete item gives no amount yet.
     */
    private fun itemsAmountCheck(form: TransactionForm, currency: Currency?): AmountCheck =
        when (val calculation = LineItemRules.calculate(form, currency)) {
            LineCalculation.Pending -> AmountCheck.Invalid(AMOUNT_PENDING)
            LineCalculation.Overflow -> AmountCheck.Invalid(amountTooLargeMessage(AMOUNT_SUBJECT, requireNotNull(currency)))
            is LineCalculation.Amount -> when {
                calculation.minor < 1 ->
                    AmountCheck.Invalid(LineItemTexts.amountBelowMinimum(MoneyFormat.plain(1, requireNotNull(currency))))
                calculation.minor > AmountLimits.maxInput(requireNotNull(currency)) ->
                    AmountCheck.Invalid(amountTooLargeMessage(AMOUNT_SUBJECT, currency))
                else -> AmountCheck.Valid(calculation.minor)
            }
        }

    /** What the amount field shows: the calculation (`-` while there is none) with items, else the typed text. */
    fun amountFieldText(form: TransactionForm, currencies: FormCurrencies): String {
        if (!hasItems(form)) return form.amountText
        val calculation = LineItemRules.calculate(form, currencies.amountCurrency) as? LineCalculation.Amount ?: return NO_VALUE
        return MoneyFormat.plain(calculation.minor, requireNotNull(currencies.amountCurrency))
    }

    /**
     * 入帳金額 of a card record in a foreign currency: a whole TWD amount from 1 to 999,999,999. An empty text gets
     * [RecordPaymentTexts.CREDITED_REQUIRED]; the messages of a wrong format and of a value above the limit name 入帳金額.
     */
    fun creditedCheck(form: TransactionForm): AmountCheck =
        checkAmountText(form.creditedText, Currency.TWD, RecordPaymentTexts.CREDITED_SUBJECT, RecordPaymentTexts.CREDITED_REQUIRED)

    fun amountInCheck(form: TransactionForm, currencies: FormCurrencies): AmountCheck {
        val target = currencies.toCurrency ?: Currency.TWD
        if (form.amountInOverflow) return AmountCheck.Invalid(amountTooLargeMessage(AMOUNT_IN_SUBJECT, target))
        return checkAmountText(form.amountInText, target, AMOUNT_IN_SUBJECT, AMOUNT_IN_REQUIRED)
    }

    fun validate(form: TransactionForm, currencyOf: CurrencyOf): TransactionFormErrors {
        val currencies = currenciesOf(form, currencyOf)
        val amount = amountCheck(form, currencies)
        val rate = if (currencies.rateCurrency != null) checkRateText(form.rateText) else null
        val amountIn = if (currencies.crossTransfer) amountInCheck(form, currencies) else null
        val credited = if (currencies.creditedField) creditedCheck(form) else null
        val reward = if (form.rewardShown) RewardFormRules.check(form.rewardText) as? RewardCheck.Invalid else null
        val fee = if (currencies.transfer) FeeRules.check(form.feeText, currencies.fromCurrency) as? FeeCheck.Invalid else null
        // A card record in a foreign currency shows its TWD value as 入帳金額, with the message of that field.
        val valueOutOfRange = !currencies.transfer && !currencies.creditedField && amount is AmountCheck.Valid && rate is RateCheck.Valid &&
            twdValue(amount.minor, currencies.amountCurrency, rate.rate) == null
        val withItems = hasItems(form)
        return TransactionFormErrors(
            amount = (amount as? AmountCheck.Invalid)?.message?.takeIf { it != AMOUNT_PENDING },
            account = if (form.accountId == null) (if (currencies.transfer) FROM_ACCOUNT_REQUIRED else ACCOUNT_REQUIRED) else null,
            toAccount = when {
                !currencies.transfer -> null
                form.toAccountId == null || form.toAccountId == form.accountId -> TO_ACCOUNT_REQUIRED
                currencies.unsupportedTransfer -> UNSUPPORTED_TRANSFER
                else -> null
            },
            category = if (!currencies.transfer && form.categoryId == null) CATEGORY_REQUIRED else null,
            note = if (form.note.length > TransactionService.MAX_NOTE_LENGTH) "備註不可超過 100 字。" else null,
            amountIn = (amountIn as? AmountCheck.Invalid)?.message,
            rate = (rate as? RateCheck.Invalid)?.message,
            valueOutOfRange = valueOutOfRange,
            lineItems = if (withItems) form.items.map { LineItemRules.check(it, currencies.amountCurrency).errors } else emptyList(),
            receiptDiscount = if (withItems) {
                (LineItemRules.checkReceiptDiscount(form.receiptDiscountText, currencies.amountCurrency) as? NumberCheck.Invalid)?.message
            } else {
                null
            },
            amountPending = (amount as? AmountCheck.Invalid)?.message == AMOUNT_PENDING,
            credited = (credited as? AmountCheck.Invalid)?.message,
            reward = reward?.message,
            fee = fee?.message,
        )
    }

    /** The TWD value, or null when it does not fit in a 64-bit integer. */
    private fun twdValue(minor: Long, currency: Currency?, rate: ExchangeRate): Long? = try {
        TwdConversion.toTwd(minor, currency ?: Currency.TWD, rate)
    } catch (e: DomainException) {
        null
    }

    /** The text of 新台幣價值: `NT$ 965`, or `-` while the amount or the rate is empty or not valid. */
    fun twdValueText(form: TransactionForm, currencies: FormCurrencies): String {
        val amount = amountCheck(form, currencies) as? AmountCheck.Valid ?: return NO_VALUE
        val rate = checkRateText(form.rateText) as? RateCheck.Valid ?: return NO_VALUE
        val value = twdValue(amount.minor, currencies.amountCurrency, rate.rate) ?: return NO_VALUE
        return MoneyFormat.format(value, Currency.TWD)
    }

    const val NO_VALUE = "-"

    /** The draft to save. The form must pass [validate]. */
    fun draftOf(form: TransactionForm, currencyOf: CurrencyOf): TransactionDraft {
        val currencies = currenciesOf(form, currencyOf)
        val rate = (checkRateText(form.rateText) as? RateCheck.Valid)?.rate.takeIf { currencies.rateCurrency != null }
        val amountIn = (amountInCheck(form, currencies) as? AmountCheck.Valid)?.minor.takeIf { currencies.crossTransfer }
        val items = if (hasItems(form)) form.items.map { requireNotNull(LineItemRules.check(it, currencies.amountCurrency).item) } else emptyList()
        val receiptDiscount = if (items.isEmpty()) 0L else
            (LineItemRules.checkReceiptDiscount(form.receiptDiscountText, currencies.amountCurrency) as NumberCheck.Value).minor
        val credited = (creditedCheck(form) as? AmountCheck.Valid)?.minor.takeIf { currencies.creditedField }
        return TransactionDraft(
            type = form.type,
            date = form.date,
            amount = (amountCheck(form, currencies) as AmountCheck.Valid).minor,
            accountId = form.accountId,
            toAccountId = form.toAccountId,
            categoryId = form.categoryId,
            note = form.note,
            rate = rate,
            amountIn = amountIn,
            lineItems = items,
            receiptDiscount = receiptDiscount,
            storeId = form.storeId.takeIf { form.type != TransactionType.TRANSFER },
            cardId = form.cardId.takeIf { currencies.cardPayment },
            consumptionCurrency = form.consumptionCurrency.takeIf { currencies.cardPayment } ?: Currency.TWD,
            twdAmount = credited,
            reward = RewardFormRules.draftReward(form, currencies),
            rewardManual = form.rewardShown && form.rewardManual,
            fee = if (currencies.transfer) (FeeRules.check(form.feeText, currencies.fromCurrency) as FeeCheck.Valid).minor else 0,
        )
    }

    /**
     * The form of a stored record. The amounts show in the record currency (the consumption currency of a card record, else
     * the currency of the account, [fromCurrency]), without separators.
     */
    fun formOf(record: Transaction, accountCurrency: Currency, toCurrency: Currency?): TransactionForm {
        val fromCurrency = record.recordCurrency(accountCurrency)
        return formOfIn(record, fromCurrency, toCurrency)
    }

    private fun formOfIn(record: Transaction, fromCurrency: Currency, toCurrency: Currency?) = TransactionForm(
        type = record.type,
        date = record.date,
        amountText = MoneyFormat.plain(record.amount, fromCurrency),
        accountId = record.accountId,
        toAccountId = record.toAccountId,
        categoryId = record.categoryId,
        note = record.note,
        rateText = record.rate?.toString().orEmpty(),
        amountInText = record.amountIn?.let { MoneyFormat.plain(it, toCurrency ?: Currency.TWD) }.orEmpty(),
        items = record.lineItems.mapIndexed { index, item ->
            LineItemForm(
                key = index + 1L,
                name = item.name,
                unitPriceText = MoneyFormat.plain(item.unitPrice, fromCurrency),
                quantityText = item.quantity.toString(),
                discountText = MoneyFormat.plain(item.discount, fromCurrency),
            )
        },
        receiptDiscountText = if (record.lineItems.isEmpty()) RECEIPT_DISCOUNT_DEFAULT else MoneyFormat.plain(record.receiptDiscount, fromCurrency),
        storeId = record.storeId,
        cardId = record.cardId,
        consumptionCurrency = record.consumptionCurrency,
        creditedText = record.twdAmount?.let { MoneyFormat.plain(it, Currency.TWD) }.orEmpty(),
        rewardText = if (record.isCardExpense) record.reward.toString() else "",
        rewardManual = record.isCardExpense && record.rewardManual,
        rewardPosted = record.isCardExpense && record.reward > 0,
        feeText = if (record.type == TransactionType.TRANSFER && record.fee > 0) MoneyFormat.plain(record.fee, fromCurrency) else "",
    )

    private val Transaction.isCardExpense: Boolean get() = type == TransactionType.EXPENSE && cardId != null

    // Changes of the form. Each returns the new form with the dependent fields settled.

    /**
     * Switching the type clears the accounts, the category, the payment method with its consumption currency and 入帳金額,
     * the rate with its amount in, and 手續費; date, amount, and note stay.
     * A transfer has no line items and no store: they and 整單折扣 are cleared, and the amount stays as the last calculated
     * one. Between expense and income the items and the store stay.
     */
    fun switchType(form: TransactionForm, type: TransactionType) = withoutCard(form).copy(
        type = type, accountId = null, toAccountId = null, categoryId = null, amountInText = "", amountInOverflow = false, feeText = "",
        items = form.items.takeIf { type != TransactionType.TRANSFER }.orEmpty(),
        receiptDiscountText = if (type == TransactionType.TRANSFER) RECEIPT_DISCOUNT_DEFAULT else form.receiptDiscountText,
        storeId = form.storeId.takeIf { type != TransactionType.TRANSFER },
    )

    /** Switching a new record to a transfer asks first when it has something that the switch clears: line items or a store. */
    fun switchNeedsConfirmation(form: TransactionForm, type: TransactionType): Boolean =
        type == TransactionType.TRANSFER && form.type != TransactionType.TRANSFER && (form.items.isNotEmpty() || form.storeId != null)

    /** Choosing the source account clears an equal target account (收支紀錄-新增編輯.md 情境「變更帳戶」). */
    fun selectFromAccount(form: TransactionForm, id: String?, currencyOf: CurrencyOf): TransactionForm =
        settle(afterAccountChange(form, form.copy(accountId = id, toAccountId = form.toAccountId.takeIf { it != id }), currencyOf), currencyOf)

    fun selectToAccount(form: TransactionForm, id: String?, currencyOf: CurrencyOf): TransactionForm =
        afterAccountChange(form, form.copy(toAccountId = id), currencyOf)

    /**
     * 變更帳戶, from the top of the table: a card payment goes back to 帳戶扣款 with the consumption currency TWD, and the rate and
     * 入帳金額 are cleared (the same account chosen again is no change). Else the rate and the amount in stay only when the form
     * still asks for the rate of the same foreign currency (another account of one foreign currency). A change to two different
     * foreign currencies, to one currency without a fee, to TWD, or to another foreign currency clears both. A transfer with a rate
     * against TWD that changes to two accounts of one foreign currency with a fee starts with an empty rate; the reverse change keeps
     * the rate and calculates the amount in. Entered amounts and the fee are never converted or changed.
     */
    private fun afterAccountChange(old: TransactionForm, new: TransactionForm, currencyOf: CurrencyOf): TransactionForm {
        if (old.cardId != null && old.type != TransactionType.TRANSFER) {
            if (old.accountId == new.accountId) return new
            return withoutCard(new)
        }
        val before = currenciesOf(old, currencyOf)
        val after = currenciesOf(new, currencyOf)
        val kept = after.rateCurrency != null && after.rateCurrency == before.rateCurrency && !(before.crossTransfer && after.feeNeedsRate)
        if (!kept) return new.copy(rateText = "", amountInText = "", amountInOverflow = false)
        return if (!before.crossTransfer && after.crossTransfer) recalculateAmountIn(new, currencyOf) else new
    }

    /**
     * A new 手續費 (情境「修改手續費」): two accounts of one foreign currency show the rate with an empty rate when the fee goes from empty
     * or 0 to above 0, and hide it and clear it when the fee goes back to empty or 0. The amounts are not converted or changed. The
     * caller gives a transfer only (a form of another type has no fee field).
     */
    fun withFee(form: TransactionForm, text: String, currencyOf: CurrencyOf): TransactionForm {
        val edited = form.copy(feeText = text)
        return if (currenciesOf(form, currencyOf).feeNeedsRate == currenciesOf(edited, currencyOf).feeNeedsRate) edited else edited.copy(rateText = "")
    }

    /** A new amount (the amount out of a transfer): the amount in is calculated again when both it and the rate are valid. */
    fun withAmount(form: TransactionForm, text: String, currencyOf: CurrencyOf): TransactionForm =
        if (hasItems(form)) form else recalculateCredited(recalculateAmountIn(form.copy(amountText = text), currencyOf), currencyOf)

    // Line items. Each change gives the new form with the amount text settled on the last calculated amount.

    /** The form with one more blank item (quantity 1, discount 0), or null at 100 items and for a transfer. */
    fun addItem(form: TransactionForm, currencyOf: CurrencyOf): TransactionForm? {
        if (form.type == TransactionType.TRANSFER || form.items.size >= LineItems.MAX_COUNT) return null
        val key = (form.items.maxOfOrNull { it.key } ?: 0L) + 1
        return settle(form.copy(items = form.items + LineItemForm(key)), currencyOf)
    }

    /**
     * The past items that the user brought in, added in the given order after the current items with quantity 1 and
     * discount 0 (the texts are copies: later changes of the past records do not reach them). At most up to 100 items
     * are added. A form without an account has no currency and takes none.
     */
    fun addPastItems(form: TransactionForm, items: List<PastItem>, currencyOf: CurrencyOf): TransactionForm {
        val currency = currenciesOf(form, currencyOf).amountCurrency ?: return form
        if (form.type == TransactionType.TRANSFER) return form
        var key = form.items.maxOfOrNull { it.key } ?: 0L
        val added = items.take(LineItems.MAX_COUNT - form.items.size).map {
            LineItemForm(key = ++key, name = it.name, unitPriceText = MoneyFormat.plain(it.unitPrice, currency))
        }
        if (added.isEmpty()) return form
        return settle(form.copy(items = form.items + added), currencyOf)
    }

    /** Deleting the last item hides 整單折扣 and clears it; the amount text keeps the last calculated amount, and the user can type it. */
    fun removeItem(form: TransactionForm, key: Long, currencyOf: CurrencyOf): TransactionForm {
        val items = form.items.filter { it.key != key }
        if (items.isEmpty()) return form.copy(items = items, receiptDiscountText = RECEIPT_DISCOUNT_DEFAULT)
        return settle(form.copy(items = items), currencyOf)
    }

    fun editItem(form: TransactionForm, key: Long, currencyOf: CurrencyOf, change: (LineItemForm) -> LineItemForm): TransactionForm =
        settle(form.copy(items = form.items.map { if (it.key == key) change(it) else it }), currencyOf)

    fun withReceiptDiscount(form: TransactionForm, text: String, currencyOf: CurrencyOf): TransactionForm =
        settle(form.copy(receiptDiscountText = text), currencyOf)

    /**
     * With items, the amount text takes the calculated amount whenever there is one, so that it is the last calculated amount;
     * 入帳金額 of a card record follows the amount.
     */
    private fun settle(form: TransactionForm, currencyOf: CurrencyOf): TransactionForm {
        if (!hasItems(form)) return form
        val currency = currenciesOf(form, currencyOf).amountCurrency
        val amount = LineItemRules.calculate(form, currency) as? LineCalculation.Amount ?: return form
        return recalculateCredited(form.copy(amountText = MoneyFormat.plain(amount.minor, requireNotNull(currency))), currencyOf)
    }

    /** The items as the screen draws them. A message of an empty field shows only for a field in [touched]. */
    fun itemViews(form: TransactionForm, currency: Currency?, errors: TransactionFormErrors, touched: Set<LineItemTouch>): List<LineItemView> {
        if (!hasItems(form)) return emptyList()
        return form.items.mapIndexed { index, item ->
            val itemErrors = errors.lineItems[index]
            fun shown(message: String?, text: String, field: LineItemField) =
                message.takeIf { text.isNotBlank() || LineItemTouch(item.key, field) in touched }
            LineItemView(
                key = item.key,
                name = item.name,
                unitPrice = item.unitPriceText,
                quantity = item.quantityText,
                discount = item.discountText,
                nameError = shown(itemErrors.name, item.name, LineItemField.Name),
                unitPriceError = shown(itemErrors.unitPrice, item.unitPriceText, LineItemField.UnitPrice),
                quantityError = shown(itemErrors.quantity, item.quantityText, LineItemField.Quantity),
                discountError = itemErrors.discount,
                subtotalText = LineItemRules.check(item, currency).subtotal?.let { MoneyFormat.format(it, requireNotNull(currency)) }
                    ?: RecordFormRules.NO_VALUE,
            )
        }
    }

    /** A new rate: the amount in is calculated again when the amount out and the new rate are valid. */
    fun withRate(form: TransactionForm, text: String, currencyOf: CurrencyOf): TransactionForm =
        recalculateCredited(recalculateAmountIn(form.copy(rateText = text), currencyOf), currencyOf)

    /**
     * A new 入帳金額 of a card record in a foreign currency: the rate is calculated again (入帳金額 / foreign amount, 6 decimals,
     * half up) when the foreign amount and 入帳金額 are both valid; else the rate stays. A rate that rounds to 0 shows 0 with
     * its own message; a rate above the limit shows the limit message.
     */
    fun withCredited(form: TransactionForm, text: String, currencyOf: CurrencyOf): TransactionForm {
        val edited = form.copy(creditedText = text)
        val currencies = currenciesOf(edited, currencyOf)
        if (!currencies.creditedField) return edited
        val amount = (amountCheck(edited, currencies) as? AmountCheck.Valid)?.minor ?: return edited
        val credited = (creditedCheck(edited) as? AmountCheck.Valid)?.minor ?: return edited
        val rate = try {
            TwdConversion.rateOf(credited, amount, currencies.consumptionCurrency)
        } catch (e: DomainException) {
            return edited
        }
        return edited.copy(rateText = rate?.toString() ?: "0")
    }

    /**
     * 入帳金額 of a card record in a foreign currency: foreign amount x rate, rounded half up to a whole TWD. A form that is no
     * such record, or whose amount or rate is not valid, stays as it is. A result below 1 or above 999,999,999 stays in the
     * field, with the message of the field.
     */
    private fun recalculateCredited(form: TransactionForm, currencyOf: CurrencyOf): TransactionForm {
        val currencies = currenciesOf(form, currencyOf)
        if (!currencies.creditedField) return form
        val amount = (amountCheck(form, currencies) as? AmountCheck.Valid)?.minor ?: return form
        val rate = (checkRateText(form.rateText) as? RateCheck.Valid)?.rate ?: return form
        val twd = twdValue(amount, currencies.consumptionCurrency, rate) ?: return form
        return form.copy(creditedText = MoneyFormat.plain(twd, Currency.TWD))
    }

    // Payment method and consumption currency

    /**
     * 變更付款方式 (the options come from the model): from 帳戶扣款 to a card, the consumption currency is TWD, and the rate and
     * 入帳金額 are empty; from a card to 帳戶扣款, the consumption currency, the rate, and 入帳金額 are cleared; from one card to
     * another, everything stays. The entered amount, items, and store always stay (the new currency checks them again).
     */
    fun selectPaymentMethod(form: TransactionForm, cardId: String?, currencyOf: CurrencyOf): TransactionForm {
        if (form.type == TransactionType.TRANSFER || cardId == form.cardId) return form
        val next = if (cardId == null || form.cardId == null) {
            withoutCard(form).copy(cardId = cardId)
        } else {
            form.copy(cardId = cardId)
        }
        return settle(next, currencyOf)
    }

    /**
     * 變更消費幣別 of a card record: a new currency clears the rate and 入帳金額 and keeps the entered amount (the new currency
     * checks it again). The same currency changes nothing. A record without a card has no consumption currency.
     */
    fun selectConsumptionCurrency(form: TransactionForm, currency: Currency, currencyOf: CurrencyOf): TransactionForm {
        if (form.type == TransactionType.TRANSFER || form.cardId == null || currency == form.consumptionCurrency) return form
        return settle(form.copy(consumptionCurrency = currency, rateText = "", creditedText = ""), currencyOf)
    }

    /**
     * A new amount in: the rate is calculated again (TWD amount / foreign amount, 6 decimals, half up) when the amount out
     * and the amount in are both valid; else the rate stays. A rate that rounds to 0 shows 0 with its own message.
     */
    fun withAmountIn(form: TransactionForm, text: String, currencyOf: CurrencyOf): TransactionForm {
        val edited = form.copy(amountInText = text, amountInOverflow = false)
        val currencies = currenciesOf(edited, currencyOf)
        val fromCurrency = currencies.fromCurrency
        val toCurrency = currencies.toCurrency
        if (!currencies.crossTransfer || fromCurrency == null || toCurrency == null) return edited
        val out = (amountCheck(edited, currencies) as? AmountCheck.Valid)?.minor ?: return edited
        val amountIn = (amountInCheck(edited, currencies) as? AmountCheck.Valid)?.minor ?: return edited
        val rate = try {
            if (fromCurrency == Currency.TWD) {
                TwdConversion.rateOf(out, amountIn, toCurrency)
            } else {
                TwdConversion.rateOf(amountIn, out, fromCurrency)
            }
        } catch (e: DomainException) {
            return edited
        }
        return edited.copy(rateText = rate?.toString() ?: "0")
    }

    /**
     * The amount in of a transfer between TWD and a foreign account: TWD / rate for the foreign target, amount x rate
     * for TWD, rounded half up to the target currency. A form that is no such transfer, or whose amount or rate is not valid,
     * stays as it is. A result that does not fit in a 64-bit integer leaves the field empty with its upper limit message.
     */
    private fun recalculateAmountIn(form: TransactionForm, currencyOf: CurrencyOf): TransactionForm {
        val currencies = currenciesOf(form, currencyOf)
        val fromCurrency = currencies.fromCurrency
        val toCurrency = currencies.toCurrency
        if (!currencies.crossTransfer || fromCurrency == null || toCurrency == null) return form
        val out = (amountCheck(form, currencies) as? AmountCheck.Valid)?.minor ?: return form
        val rate = (checkRateText(form.rateText) as? RateCheck.Valid)?.rate ?: return form
        return try {
            val minor = if (fromCurrency == Currency.TWD) {
                TwdConversion.fromTwd(out, toCurrency, rate)
            } else {
                TwdConversion.toTwd(out, fromCurrency, rate)
            }
            form.copy(amountInText = MoneyFormat.plain(minor, toCurrency), amountInOverflow = false)
        } catch (e: DomainException) {
            form.copy(amountInText = "", amountInOverflow = true)
        }
    }
}

/** What the reward field needs from outside the form: the reward rate of a card and whether a category is 對帳調整 (an expense category). */
internal class RewardContext(
    val rateOf: (String) -> RewardRate?,
    val isAdjustment: (String?) -> Boolean,
)

internal sealed interface RewardCheck {
    data class Valid(val value: Long) : RewardCheck

    data class Invalid(val message: String) : RewardCheck
}

/**
 * The reward field and 重新計算 of the record form (收支紀錄-新增編輯.md 欄位「回饋」、「重新計算」, 情境「變更付款方式」、「點擊重新計算」;
 * 信用卡.md 回饋). The value is the reward that the form sends to the reward logic of the record service with the manual mark.
 */
internal object RewardFormRules {
    /** The reward field hidden: no value, no manual mark, and no kept posted reward. */
    fun cleared(form: TransactionForm) = form.copy(rewardText = "", rewardManual = false, rewardShown = false, rewardPosted = false)

    /**
     * The field shows for an expense paid with a card whose category is not 對帳調整, when the card has a rate or the edited record
     * has a posted reward that the form still keeps (a card that lost its rate after the save). A refund and a record paid from the
     * account have none. The category check comes first, so 對帳調整 hides it whatever the card or the saved reward is.
     */
    fun shown(form: TransactionForm, context: RewardContext): Boolean {
        val cardId = form.cardId ?: return false
        if (form.type != TransactionType.EXPENSE || context.isAdjustment(form.categoryId)) return false
        return context.rateOf(cardId) != null || form.rewardPosted
    }

    /** 入帳金額 in New Taiwan dollars when it is valid: the amount of a TWD card record, or 入帳金額 of a foreign one. Else null. */
    fun creditedOf(form: TransactionForm, currencyOf: CurrencyOf): Long? {
        val currencies = RecordFormRules.currenciesOf(form, currencyOf)
        return when {
            currencies.creditedField -> (RecordFormRules.creditedCheck(form) as? AmountCheck.Valid)?.minor
            currencies.cardPayment -> (RecordFormRules.amountCheck(form, currencies) as? AmountCheck.Valid)?.minor
            else -> null
        }
    }

    /**
     * The text of the field: a whole number from 0 to 999,999,999 (spaces around it and commas are ignored). An empty text gets
     * [RecordRewardTexts.REWARD_REQUIRED]; a number below 0, above the limit, with decimals, or no number gets
     * [RecordRewardTexts.REWARD_INVALID].
     */
    fun check(text: String): RewardCheck {
        val invalid = RewardCheck.Invalid(RecordRewardTexts.REWARD_INVALID)
        return when (val parsed = parseAmount(text, Currency.TWD, min = Long.MIN_VALUE, max = Long.MAX_VALUE)) {
            AmountParse.Blank -> RewardCheck.Invalid(RecordRewardTexts.REWARD_REQUIRED)
            is AmountParse.Invalid -> invalid
            is AmountParse.Value -> if (parsed.minor in 0..CardReward.MAX) RewardCheck.Valid(parsed.minor) else invalid
        }
    }

    /**
     * The reward that the draft carries: the value of the field while it shows. A card expense whose field is hidden (a card without
     * a rate, the category 對帳調整, a card that the form left) carries 0, so that the record service deletes a posted reward that the
     * record had. A record that is no card expense carries none.
     */
    fun draftReward(form: TransactionForm, currencies: FormCurrencies): Long? = when {
        form.rewardShown -> (check(form.rewardText) as RewardCheck.Valid).value
        form.type == TransactionType.EXPENSE && currencies.cardPayment -> 0L
        else -> null
    }

    /** The calculation with the rate of the card and the valid 入帳金額, as the text of the field. */
    private fun calculated(credited: Long?, rate: RewardRate): String = credited?.let { CardReward.calculate(it, rate).toString() }.orEmpty()

    /** The user typed in the field: the value is theirs and the form does not calculate it until 重新計算. The same text changes nothing. */
    fun withReward(form: TransactionForm, text: String): TransactionForm =
        if (!form.rewardShown || text == form.rewardText) form else form.copy(rewardText = text, rewardManual = true)

    /**
     * 重新計算 takes a tap when the field shows, the card has a rate, and 入帳金額 is valid. The rate is checked first for the title
     * (see [RecordFormModel]): a card without a rate is off whether 入帳金額 is valid or not.
     */
    fun canRecalculate(form: TransactionForm, context: RewardContext, currencyOf: CurrencyOf): Boolean =
        form.rewardShown && form.cardId?.let(context.rateOf) != null && creditedOf(form, currencyOf) != null

    /** The form after a tap on 重新計算: the calculated value, no longer the user's. Null when the button is off. */
    fun recalculated(form: TransactionForm, context: RewardContext, currencyOf: CurrencyOf): TransactionForm? {
        if (!canRecalculate(form, context, currencyOf)) return null
        val rate = requireNotNull(form.cardId?.let(context.rateOf))
        return form.copy(rewardText = calculated(creditedOf(form, currencyOf), rate), rewardManual = false)
    }

    /**
     * The form of a saved record once the cards are known: the field shows by [shown] with the saved value and the saved mark, or it
     * is hidden and cleared (a card without a rate and no posted reward). Nothing is calculated.
     */
    fun load(form: TransactionForm, context: RewardContext): TransactionForm =
        if (shown(form, context)) form.copy(rewardShown = true) else cleared(form)

    /**
     * The reward after a change of the form from [old] to [new]:
     * - a change of the card ends the posted reward that the form kept;
     * - a field that does not show is hidden and cleared, with the user's value, the mark, and the kept posted reward (so 對帳調整
     *   and another card without a rate end it too, and the field stays hidden in another category or with the first card again);
     * - a field that shows is calculated with the rate of the card when it just appeared, the card changed, or 入帳金額 changed, unless
     *   the value is the user's (a manual value stays) or the card has no rate (the saved reward of a card that lost its rate stays).
     *   An invalid 入帳金額 gives an empty field.
     */
    fun settle(old: TransactionForm, new: TransactionForm, context: RewardContext, currencyOf: CurrencyOf): TransactionForm {
        var form = new
        if (form.cardId != old.cardId) form = form.copy(rewardPosted = false)
        if (!shown(form, context)) return cleared(form)
        val rate = form.cardId?.let(context.rateOf)
        val credited = creditedOf(form, currencyOf)
        val calculatesAgain = !old.rewardShown || form.cardId != old.cardId || credited != creditedOf(old, currencyOf)
        if (rate == null || form.rewardManual || !calculatesAgain) return form.copy(rewardShown = true)
        return form.copy(rewardShown = true, rewardText = calculated(credited, rate))
    }
}

/** Screen logic of the add and edit form of income, expense, and transfer records. */
class TransactionFormModel(
    private val transactions: TransactionService,
    private val accounts: AccountService,
    private val categories: CategoryService,
    private val balances: BalanceService,
    /** The stores of the save check; null for a form that has no store field. */
    private val stores: StoreService? = null,
    /** The cards of the save check; null for a form that has no payment method field. */
    private val cards: CardService? = null,
    /** The reconciliation that the reminder for a reconciled month reads; null for a form that has no such reminder. */
    private val reconciliation: ReconciliationService? = null,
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

    /** The currencies that this model reads from the account service (a database read: call it off the main thread). */
    private val currencyOf: CurrencyOf = { id -> id?.let(accounts::get)?.currency }

    fun switchType(form: TransactionForm, type: TransactionType) = RecordFormRules.switchType(form, type)

    fun selectFromAccount(form: TransactionForm, id: String?) = RecordFormRules.selectFromAccount(form, id, currencyOf)

    fun selectToAccount(form: TransactionForm, id: String?) = RecordFormRules.selectToAccount(form, id, currencyOf)

    fun validate(form: TransactionForm): TransactionFormErrors = RecordFormRules.validate(form, currencyOf)

    fun load(id: String): TransactionForm? = transactions.get(id)?.let {
        RecordFormRules.formOf(it, currencyOf(it.accountId) ?: Currency.TWD, currencyOf(it.toAccountId))
    }

    /**
     * Saves by the scenarios of the page document, from the top, and the first match ends it. With [minimumConfirmed]
     * false, a save that takes an account below its minimum balance writes nothing and returns [SaveOutcome.ConfirmMinimum];
     * the user's 仍要儲存 saves again with [minimumConfirmed] true. After that check, with [reconciledConfirmed] false, a save of a
     * record that touches an object in a reconciled month writes nothing and returns [SaveOutcome.ConfirmReconciled]; the user's
     * 仍要儲存 saves again with [reconciledConfirmed] true.
     */
    fun save(form: TransactionForm, editingId: String?, minimumConfirmed: Boolean = false, reconciledConfirmed: Boolean = false): SaveOutcome {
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
        val cardId = form.cardId.takeIf { form.type != TransactionType.TRANSFER }
        val card = cardId?.let { cards?.get(it) }
        if (card != null && card.archived && cardId != original?.cardId) {
            return SaveOutcome.Stay(RecordPaymentTexts.cardArchivedMessage(card.name), setOf(FormField.Card))
        }
        val storeId = form.storeId
        val store = storeId?.let { stores?.get(it) }
        if (store != null && !store.enabled && storeId != original?.storeId) {
            return SaveOutcome.Stay(RecordStoreTexts.storeDisabledMessage(store.name), setOf(FormField.Store))
        }
        val draft = RecordFormRules.draftOf(form, currencyOf)
        if (!minimumConfirmed) {
            val lines = minimumBalanceLines(draft, original, editingId)
            if (lines.isNotEmpty()) return SaveOutcome.ConfirmMinimum(lines)
        }
        if (!reconciledConfirmed) {
            val lines = reconciliation?.reconciledByRecords(transactions.recordsAffectedBySave(editingId, draft)).orEmpty().map(::reconciledLineOf)
            if (lines.isNotEmpty()) return SaveOutcome.ConfirmReconciled(lines)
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
        return balances.minimumBalanceBreaches(original, replacement).map(::minimumBalanceLineOf)
    }

    /**
     * Deletes by the scenarios of the page document, from the top: the record is gone, the record touches an object in a reconciled month
     * (unless [reconciledConfirmed]), a failed write, then the success.
     */
    fun delete(id: String, reconciledConfirmed: Boolean = false): DeleteOutcome {
        if (transactions.get(id) == null) return DeleteOutcome.GoBack("刪除失敗，此紀錄已不存在。")
        if (!reconciledConfirmed) {
            val lines = reconciliation?.reconciledByRecords(transactions.recordsAffectedByDelete(id)).orEmpty().map(::reconciledLineOf)
            if (lines.isNotEmpty()) return DeleteOutcome.ConfirmReconciled(lines)
        }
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

/**
 * The fields whose required message shows while they are empty. The message shows only after the user typed in the field and left it
 * empty (the frame `stage-3 新增紀錄 轉帳 驗證錯誤 未填`); a form that nobody edited, or a field that the form cleared itself, shows none.
 */
enum class RequiredInput { Amount, Rate, AmountIn, Credited }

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
    /** 取得匯率 runs: its button shows loading, and the date, the account fields, and 儲存 are off. */
    val fetchingRate: Boolean = false,
    /** The failure of the last 取得匯率, drawn as the box above the form until the next edit, fetch, or save. */
    val fetchError: String? = null,
    /** The fields that the user edited and that still hold what the user left (see [RequiredInput]). */
    val touched: Set<RequiredInput> = emptySet(),
    /** The 切換為轉帳 dialog is open: the type has not changed yet. */
    val transferDialogOpen: Boolean = false,
    /** The line item fields that the user edited: only these show the message of an empty field. */
    val touchedItemFields: Set<LineItemTouch> = emptySet(),
    /** The store options load (the store field and 儲存 are off) or failed (the message with 重試 shows under the field). */
    val storeOptions: LoadState = LoadState.READY,
    /** The 選擇商店 Dialog is open: [RecordFormModel.storePicker] holds its logic. */
    val storePickerOpen: Boolean = false,
    /** The 從過去品項帶入 Dialog is open: [RecordFormModel.pastItems] holds its logic. */
    val pastItemsOpen: Boolean = false,
    /** The reminder for a reconciled month while it is open (after a save or a delete that touches such a month), else null. */
    val reconciled: ReconciledReminder? = null,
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
    /** The reminder for a reconciled month (over the form, or over the delete dialog), or null when it is closed. */
    val reconciledDialog: ReconciledDialogView? = null,
    /** The code of the currency of the (source) account, drawn beside 金額; null before an account is chosen. */
    val amountCurrencyCode: String? = null,
    /** 新台幣價值 shows for an expense or income of a foreign account. */
    val showsTwdValue: Boolean = false,
    val twdValueLabel: String = "新台幣價值",
    /** `NT$ 965`, or `-` while the amount or the rate is empty or not valid. */
    val twdValueText: String = RecordFormRules.NO_VALUE,
    /** The rate field shows with 取得匯率 (an expense or income of a foreign account, or a TWD-foreign transfer). */
    val showsRate: Boolean = false,
    val rateLabel: String = "匯率 *",
    val ratePlaceholder: String = "請輸入匯率",
    /** `1 USD = ? 新台幣`, drawn beside the rate field. */
    val rateUnitText: String? = null,
    val rateError: String? = null,
    val fetchRateLabel: String = "取得匯率",
    /** 取得匯率 takes a tap: the rate field shows, the date is set, and nothing else runs. */
    val fetchRateEnabled: Boolean = false,
    val fetchingRate: Boolean = false,
    /** 轉入金額 shows for a transfer between a TWD account and a foreign account. */
    val showsAmountIn: Boolean = false,
    val amountInLabel: String = "轉入金額 *",
    val amountInPlaceholder: String = "請輸入轉入金額",
    val amountInCurrencyCode: String? = null,
    val amountInError: String? = null,
    /** The date field takes input: it is off while 取得匯率 runs. */
    val dateEnabled: Boolean = true,
    /** The account fields take input: they are off while 取得匯率 runs. */
    val accountFieldsEnabled: Boolean = true,
    /** What the amount field shows: the calculation with line items (`-` until every item is valid), else the typed text. */
    val amountFieldText: String = "",
    /** The amount takes input only while the form has no line item. */
    val amountEnabled: Boolean = true,
    /** Title of the disabled amount field: 金額由明細項目計算. */
    val amountDisabledTitle: String? = null,
    /** 明細項目 and 新增明細項目 show for an expense or income. */
    val showsLineItems: Boolean = false,
    val lineItems: List<LineItemView> = emptyList(),
    /** The code of the currency of the account, drawn beside the unit price, discount, and 整單折扣; null before an account is chosen. */
    val lineItemCurrencyCode: String? = null,
    val addLineItemLabel: String = LineItemTexts.ADD_LABEL,
    /** 新增明細項目 is off at 100 items. */
    val addLineItemEnabled: Boolean = true,
    val addLineItemDisabledTitle: String? = null,
    /** 整單折扣 shows while the form has line items. */
    val showsReceiptDiscount: Boolean = false,
    val receiptDiscountLabel: String = LineItemTexts.RECEIPT_DISCOUNT_LABEL,
    val receiptDiscountPlaceholder: String = LineItemTexts.RECEIPT_DISCOUNT_PLACEHOLDER,
    val receiptDiscountText: String = RecordFormRules.RECEIPT_DISCOUNT_DEFAULT,
    val receiptDiscountError: String? = null,
    /** The 切換為轉帳 dialog, or null when it is closed. */
    val transferDialog: TransferDialogView? = null,
    /** 商店 and 從過去品項帶入 show for an expense or income of a form that has a store service. */
    val showsStore: Boolean = false,
    val storeLabel: String = RecordStoreTexts.STORE_LABEL,
    val storePlaceholder: String = RecordStoreTexts.STORE_PLACEHOLDER,
    /** The name of the chosen store, or null (the field shows its placeholder). */
    val storeName: String? = null,
    /** Loading (a spinner) while the store options load; dimmed while they failed. */
    val storeLook: FieldLook = FieldLook.Normal,
    /** The field and its `close` icon take input only when the store options are read. */
    val storeEnabled: Boolean = true,
    /** 查詢失敗，請重新操作。 under the field when the store options failed. */
    val storeError: String? = null,
    /** 重試 under the field, set with [storeError]. */
    val storeRetryLabel: String? = null,
    /** The `close` icon shows in a field that has a store. */
    val showsClearStore: Boolean = false,
    val clearStoreTitle: String = RecordStoreTexts.CLEAR_STORE_TITLE,
    val showsPastItems: Boolean = false,
    val pastItemsLabel: String = RecordStoreTexts.PAST_ITEMS_LABEL,
    /** 從過去品項帶入 is off without an account or a store, at 100 items, and while the store options are not read. */
    val pastItemsEnabled: Boolean = false,
    /** Its title: 請先選擇帳戶與商店 or 最多 100 筆明細項目. */
    val pastItemsDisabledTitle: String? = null,
    val storePickerOpen: Boolean = false,
    val pastItemsOpen: Boolean = false,
    /** 付款方式 shows for an expense or income whose account has an active card (on edit, also the card of the record). */
    val showsPaymentMethod: Boolean = false,
    val paymentMethodLabel: String = RecordPaymentTexts.PAYMENT_METHOD_LABEL,
    /** 帳戶扣款 first (id [RecordFormModel.ACCOUNT_DEBIT_ID]), then the cards by name. Empty while the field does not show. */
    val paymentMethodOptions: List<RecordOption> = emptyList(),
    /** The id of the chosen option: [RecordFormModel.ACCOUNT_DEBIT_ID] or the id of the card. */
    val paymentMethodId: String = RecordFormModel.ACCOUNT_DEBIT_ID,
    /** The text of the chosen option: 帳戶扣款 or the name of the card. */
    val paymentMethodName: String = RecordPaymentTexts.ACCOUNT_DEBIT_LABEL,
    /** The field takes input: it is off while 取得匯率 runs. */
    val paymentMethodEnabled: Boolean = true,
    val paymentMethodSheetTitle: String = RecordPaymentTexts.PAYMENT_METHOD_SHEET_TITLE,
    /** 消費幣別 shows while the payment method is a card. */
    val showsConsumptionCurrency: Boolean = false,
    val consumptionCurrencyLabel: String = RecordPaymentTexts.CONSUMPTION_CURRENCY_LABEL,
    /** 新台幣 and the ten foreign currencies, as the currency list of an account; the id is the currency code. */
    val consumptionCurrencyOptions: List<RecordOption> = emptyList(),
    val consumptionCurrency: Currency = Currency.TWD,
    val consumptionCurrencyEnabled: Boolean = true,
    val consumptionCurrencySheetTitle: String = RecordPaymentTexts.CONSUMPTION_CURRENCY_SHEET_TITLE,
    /** 入帳金額 shows for a card record in a foreign currency, in TWD. */
    val showsCredited: Boolean = false,
    val creditedLabel: String = RecordPaymentTexts.CREDITED_LABEL,
    val creditedPlaceholder: String = RecordPaymentTexts.CREDITED_PLACEHOLDER,
    val creditedCurrencyCode: String? = null,
    val creditedError: String? = null,
    /** 回饋 shows for a card expense whose card has a rate (or whose record keeps a posted reward), not in the category 對帳調整. */
    val showsReward: Boolean = false,
    val rewardLabel: String = RecordRewardTexts.REWARD_LABEL,
    val rewardPlaceholder: String = RecordRewardTexts.REWARD_PLACEHOLDER,
    /** The text of the field: an integer, empty while 入帳金額 is not valid. */
    val rewardText: String = "",
    /**
     * The unit of the reward: `TWD` for a cash reward, the unit of the points account for a points reward. It is the unit of the reward
     * account of the card, or of the account that holds the saved reward of the record when the card has none; null while the field is hidden.
     */
    val rewardUnit: String? = null,
    val rewardError: String? = null,
    /** 重新計算 shows with the reward field. */
    val showsRecalculate: Boolean = false,
    val recalculateLabel: String = RecordRewardTexts.RECALCULATE_LABEL,
    /** 重新計算 takes a tap: the card has a rate and 入帳金額 is valid. */
    val recalculateEnabled: Boolean = false,
    /** 此信用卡沒有回饋率 while the card has no rate (whether 入帳金額 is valid or not); no title while 入帳金額 is not valid and the card has a rate. */
    val recalculateDisabledTitle: String? = null,
    /** 手續費 shows for a transfer. */
    val showsFee: Boolean = false,
    val feeLabel: String = RecordFeeTexts.FEE_LABEL,
    val feePlaceholder: String = RecordFeeTexts.FEE_PLACEHOLDER,
    /** The text of the field: what the user typed, or the saved fee of an edit; empty for no fee. */
    val feeText: String = "",
    /** The code of the currency of the source account, drawn beside the fee; null before a source account is chosen. */
    val feeCurrencyCode: String? = null,
    /** The message of the fee at once (the field is optional, so an empty text has none). */
    val feeError: String? = null,
) {
    val form: TransactionForm get() = state.form
    val saving: Boolean get() = state.saving
    val discardDialogOpen: Boolean get() = state.discardDialogOpen

    /** True while the form fields can be drawn: the record of an edit is read. */
    val formReady: Boolean get() = state.recordLoad == LoadState.READY

    /**
     * The row 取消 / 儲存 shows. While the record of an edit loads, the page shows only the spinner (frame `stage-3 編輯紀錄 載入中`);
     * a failed read keeps the row beside its error box with 重試.
     */
    val showsFormButtons: Boolean get() = state.recordLoad != LoadState.LOADING

    /** 儲存 keeps its normal colours under the saving mask, and takes no tap. */
    val saveButton: SaveButtonLook get() = saveButtonLook(canSave, saving)
}

sealed class RecordRead {
    /** [currency] is the currency of the account of the record, and [toCurrency] that of the target account of a transfer. */
    data class Found(
        val record: Transaction,
        val fromCurrency: Currency = Currency.TWD,
        val toCurrency: Currency? = null,
        /** The store of the record (disabled or not), so that the field shows its name before the store options are read. */
        val store: Store? = null,
        /** The account that holds the reward posted for the record, so that the reward field shows the unit of that account when the card has no reward account any more. */
        val postedRewardAccountId: String? = null,
    ) : RecordRead()

    /** The record does not exist any more. */
    data object Gone : RecordRead()

    data object Failed : RecordRead()
}

sealed class RecordOptionsRead {
    data class Loaded(
        val accounts: List<com.accountingapp.domain.account.Account>,
        val expenseCategories: List<Category>,
        val incomeCategories: List<Category>,
        /** Every card, archived ones too: the options of 付款方式 are picked from them. */
        val cards: List<Card> = emptyList(),
    ) : RecordOptionsRead()

    data object Failed : RecordOptionsRead()
}

/** The stores of the store field (all stores, disabled ones too; the form picks the options from them). */
sealed class StoreOptionsRead {
    data class Loaded(val entries: List<StoreEntry>) : StoreOptionsRead()

    data object Failed : StoreOptionsRead()
}

/** What one tap on 取得匯率 asks: the foreign currency of the rate field, the record date at the tap, and today. */
data class RateFetchRequest(val rateCurrency: Currency, val date: CalendarDate, val today: CalendarDate)

/**
 * The values of one save, taken when the user taps 儲存 or 仍要儲存 ([minimumConfirmed] of the minimum balance dialog,
 * [reconciledConfirmed] of the reminder for a reconciled month).
 */
data class RecordSaveRequest(
    val form: TransactionForm,
    val editId: String?,
    val minimumConfirmed: Boolean,
    val reconciledConfirmed: Boolean = false,
)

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
    /** The rate source of 取得匯率: the currency, the record date, and today. It does its own waiting (at most 15 seconds). */
    private val fetchRate: suspend (Currency, CalendarDate, CalendarDate) -> RateFetchResult =
        { _, _, _ -> RateFetchResult.ServiceFailure },
    /** The stores of the store field. Null: the form has no store field and no 從過去品項帶入 (a stage-2 form). */
    private val stores: StoreService? = null,
    /** The position of the 選擇商店 Dialog's distance order. */
    private val location: LocationSource = NoLocationSource,
    /** The cards of 付款方式. Null: the form has no payment method field (a form of an earlier stage). */
    private val cards: CardService? = null,
    /** The reconciliation that the reminder for a reconciled month reads. Null: the form shows no such reminder (a form of an earlier stage). */
    reconciliation: ReconciliationService? = null,
) {
    private val base = TransactionFormModel(transactions, accounts, categories, balances, stores, cards, reconciliation)
    private val transactions = transactions
    private val gate = ActionGate()
    private var original: Transaction? = null
    private var postedRewardAccountId: String? = null
    private var initialForm = TransactionForm.empty(today())
    private var snapshot: RecordOptionsRead.Loaded? = null
    private val categoriesService = categories

    /** All stores of the last read of the store options (disabled ones too); the options of the field are picked from them. */
    private var storeEntries: List<StoreEntry> = emptyList()

    /** The stores that the form knows by id: the store of the edited record, the read stores, and a new store. */
    private val knownStores = mutableMapOf<String, Store>()

    /** The logic of the 選擇商店 Dialog while it is open. */
    var storePicker: StorePickerModel? = null
        private set

    /** The logic of the 從過去品項帶入 Dialog while it is open. */
    var pastItems: PastItemsModel? = null
        private set

    /** The currency of each account that the form knows: those of the edited record and of the option lists. */
    private val knownCurrencies = mutableMapOf<String, Currency>()
    private val currencyOf: CurrencyOf = { id -> id?.let(knownCurrencies::get) }
    private val currencies: FormCurrencies get() = RecordFormRules.currenciesOf(state.form, currencyOf)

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
        storeOptions = if (stores == null) LoadState.READY else LoadState.LOADING,
    )
        private set

    /** The immutable value that the screen draws. Take a new one after every change of the model. */
    fun view(): RecordFormView {
        val transfer = state.form.type == TransactionType.TRANSFER
        val withItems = RecordFormRules.hasItems(state.form)
        val errors = RecordFormRules.validate(state.form, currencyOf)
        val pastItemsDisabledTitle = when {
            state.form.accountId == null || state.form.storeId == null -> RecordStoreTexts.PAST_ITEMS_NEEDS_STORE_TITLE
            state.form.items.size >= LineItems.MAX_COUNT -> LineItemTexts.MAX_ITEMS_TITLE
            else -> null
        }
        return RecordFormView(
            state = state,
            title = titleFor(editId),
            recurringMark = original?.recurring == true,
            banner = banner,
            typeLabel = "類型 *",
            typeEnabled = typeEnabled,
            typeDisabledTitle = "建立後不可更改類型".takeIf { editId != null },
            dateLabel = "日期 *",
            amountLabel = when {
                currencies.crossTransfer -> "轉出金額 *"
                currencies.creditedField -> RecordPaymentTexts.FOREIGN_AMOUNT_LABEL
                else -> "金額 *"
            },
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
            // An empty field shows its required message only after the user typed in it (see [RequiredInput]).
            // With line items the amount is a calculation, so its message always shows.
            amountError = if (!withItems && state.form.amountText.isEmpty() && RequiredInput.Amount !in state.touched) null else errors.amount,
            toAccountError = RecordFormRules.TO_ACCOUNT_REQUIRED.takeIf { transfer && state.form.toAccountId == null && state.toAccountCleared }
                ?: RecordFormRules.UNSUPPORTED_TRANSFER.takeIf { currencies.unsupportedTransfer },
            noteError = errors.note,
            noteCounter = "${state.form.note.length} / ${TransactionService.MAX_NOTE_LENGTH}",
            showsDelete = editId != null,
            canSave = canSave,
            minimumDialog = state.minimumLines?.let {
                MinimumDialogView(MINIMUM_TITLE, MINIMUM_BODY, it, MINIMUM_BACK_LABEL, MINIMUM_CONFIRM_LABEL)
            },
            deleteDialog = state.deleteDialog?.let {
                DeleteDialogView(DELETE_TITLE, deleteBody, DELETE_CANCEL_LABEL, DELETE_CONFIRM_LABEL, it.deleting, it.error)
            },
            reconciledDialog = state.reconciled?.view(),
            amountCurrencyCode = currencies.amountCurrency?.name,
            showsTwdValue = !transfer && !currencies.cardPayment && currencies.rateCurrency != null,
            twdValueText = RecordFormRules.twdValueText(state.form, currencies),
            showsRate = currencies.rateCurrency != null,
            rateUnitText = currencies.rateCurrency?.let { "1 ${it.name} = ? 新台幣" },
            rateError = if (state.form.rateText.isEmpty() && RequiredInput.Rate !in state.touched) null else errors.rate,
            fetchRateEnabled = canFetchRate,
            fetchingRate = state.fetchingRate,
            showsAmountIn = currencies.crossTransfer,
            amountInCurrencyCode = currencies.toCurrency?.name.takeIf { currencies.crossTransfer },
            amountInError = if (state.form.amountInText.isEmpty() && !state.form.amountInOverflow && RequiredInput.AmountIn !in state.touched) {
                null
            } else {
                errors.amountIn
            },
            dateEnabled = !state.fetchingRate,
            accountFieldsEnabled = !state.fetchingRate,
            amountFieldText = RecordFormRules.amountFieldText(state.form, currencies),
            amountEnabled = !withItems,
            amountDisabledTitle = LineItemTexts.AMOUNT_DISABLED_TITLE.takeIf { withItems },
            showsLineItems = !transfer,
            lineItems = RecordFormRules.itemViews(state.form, currencies.amountCurrency, errors, state.touchedItemFields),
            lineItemCurrencyCode = currencies.amountCurrency?.name,
            addLineItemEnabled = state.form.items.size < LineItems.MAX_COUNT,
            addLineItemDisabledTitle = LineItemTexts.MAX_ITEMS_TITLE.takeIf { state.form.items.size >= LineItems.MAX_COUNT },
            showsReceiptDiscount = withItems,
            receiptDiscountText = state.form.receiptDiscountText,
            receiptDiscountError = errors.receiptDiscount,
            transferDialog = TransferDialogView(
                TRANSFER_DIALOG_TITLE, TRANSFER_DIALOG_BODY, TRANSFER_DIALOG_CANCEL_LABEL, TRANSFER_DIALOG_CONFIRM_LABEL,
            ).takeIf { state.transferDialogOpen },
            showsStore = showsStoreField,
            storeName = state.form.storeId?.let { knownStores[it]?.name },
            storeLook = when (state.storeOptions) {
                LoadState.LOADING -> FieldLook.Loading
                LoadState.FAILED -> FieldLook.Dimmed
                LoadState.READY -> FieldLook.Normal
            },
            storeEnabled = state.storeOptions == LoadState.READY,
            storeError = QUERY_FAILED_MESSAGE.takeIf { showsStoreField && state.storeOptions == LoadState.FAILED },
            storeRetryLabel = RETRY_LABEL.takeIf { showsStoreField && state.storeOptions == LoadState.FAILED },
            showsClearStore = showsStoreField && state.form.storeId != null,
            showsPastItems = showsStoreField,
            pastItemsEnabled = showsStoreField && pastItemsDisabledTitle == null && state.storeOptions == LoadState.READY,
            pastItemsDisabledTitle = pastItemsDisabledTitle.takeIf { showsStoreField },
            storePickerOpen = state.storePickerOpen,
            pastItemsOpen = state.pastItemsOpen,
            showsPaymentMethod = paymentCards.isNotEmpty(),
            paymentMethodOptions = if (paymentCards.isEmpty()) {
                emptyList()
            } else {
                listOf(RecordOption(ACCOUNT_DEBIT_ID, RecordPaymentTexts.ACCOUNT_DEBIT_LABEL)) + paymentCards.map { RecordOption(it.id, it.name) }
            },
            paymentMethodId = state.form.cardId ?: ACCOUNT_DEBIT_ID,
            paymentMethodName = state.form.cardId?.let { id -> snapshot?.cards?.firstOrNull { it.id == id }?.name }
                ?: RecordPaymentTexts.ACCOUNT_DEBIT_LABEL,
            paymentMethodEnabled = !state.fetchingRate,
            showsConsumptionCurrency = currencies.cardPayment,
            consumptionCurrencyOptions = if (currencies.cardPayment) CONSUMPTION_CURRENCY_OPTIONS else emptyList(),
            consumptionCurrency = state.form.consumptionCurrency,
            consumptionCurrencyEnabled = !state.fetchingRate,
            showsCredited = currencies.creditedField,
            creditedCurrencyCode = Currency.TWD.name.takeIf { currencies.creditedField },
            creditedError = if (state.form.creditedText.isEmpty() && RequiredInput.Credited !in state.touched) null else errors.credited,
            showsReward = state.form.rewardShown,
            rewardText = state.form.rewardText,
            rewardUnit = rewardUnit,
            // An empty field shows no message while 入帳金額 is not valid: the form left it empty itself.
            rewardError = errors.reward.takeUnless { state.form.rewardText.isEmpty() && !creditedIsValid },
            showsRecalculate = state.form.rewardShown,
            recalculateEnabled = canRecalculate,
            recalculateDisabledTitle = RecordRewardTexts.NO_RATE_TITLE.takeIf { state.form.rewardShown && rewardRate == null },
            showsFee = transfer,
            feeText = state.form.feeText,
            feeCurrencyCode = currencies.fromCurrency?.name.takeIf { transfer },
            feeError = errors.fee,
        )
    }

    // Reward

    /** The facts of the cards and the categories that the reward field needs; null before the options are read. */
    private val rewardContext: RewardContext?
        get() = snapshot?.let { read ->
            RewardContext(
                rateOf = { id -> read.cards.firstOrNull { it.id == id }?.rewardRate },
                isAdjustment = { id ->
                    id != null && read.expenseCategories.any {
                        it.id == id && it.fixed && it.name == FixedCategories.RECONCILIATION_ADJUSTMENT
                    }
                },
            )
        }

    /** The reward of the form after the change from [old] to [new] (see [RewardFormRules.settle]). */
    private fun settleReward(old: TransactionForm, new: TransactionForm): TransactionForm {
        val context = rewardContext ?: return new
        return RewardFormRules.settle(old, new, context, currencyOf)
    }

    /** The reward rate of the chosen card now (as the options were read), or null. */
    private val rewardRate: RewardRate?
        get() = state.form.cardId?.let { id -> snapshot?.cards?.firstOrNull { it.id == id }?.rewardRate }

    private val creditedIsValid: Boolean get() = RewardFormRules.creditedOf(state.form, currencyOf) != null

    private val canRecalculate: Boolean
        get() = rewardContext?.let { RewardFormRules.canRecalculate(state.form, it, currencyOf) } ?: false

    private val rewardUnit: String?
        get() {
            if (!state.form.rewardShown) return null
            val card = state.form.cardId?.let { id -> snapshot?.cards?.firstOrNull { it.id == id } }
            // A card that lost its rate has no reward account, and the reward that was posted before stays in the account that holds it.
            val accountId = card?.rewardAccountId ?: postedRewardAccountId
            val account = accountId?.let { id -> snapshot?.accounts?.firstOrNull { it.id == id } } ?: return null
            return if (account.isPoints) account.pointsUnit else RecordRewardTexts.CASH_UNIT
        }

    /**
     * The form of a saved record shows its saved reward once both the record and the cards are read: the field shows or is hidden
     * by [RewardFormRules.load], and the form that the discard check compares with gets the same, so that the read alone is no change.
     * A change that the user made after the record read and before the options read was not settled then (the cards were unknown):
     * it is settled now against the loaded form of the record, as if it was made after both reads. With no such change, the form
     * is the loaded form.
     */
    private fun alignReward() {
        val context = rewardContext ?: return
        if (editId == null || original == null) return
        initialForm = RewardFormRules.load(initialForm, context)
        state = state.copy(form = RewardFormRules.settle(initialForm, RewardFormRules.load(state.form, context), context, currencyOf))
    }

    // Entry

    /** Enters the form: an edit shows the loading state until [finishRecordRead]; the options always load. */
    fun open() {
        state = state.copy(
            recordLoad = if (editId == null) LoadState.READY else LoadState.LOADING,
            options = LoadState.LOADING,
            storeOptions = if (stores == null) LoadState.READY else LoadState.LOADING,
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
            transactions.get(id)?.let {
                RecordRead.Found(
                    it,
                    fromCurrency = accounts.get(it.accountId)?.currency ?: Currency.TWD,
                    toCurrency = it.toAccountId?.let(accounts::get)?.currency,
                    store = it.storeId?.let { storeId -> stores?.get(storeId) },
                    postedRewardAccountId = if (it.cardId != null) transactions.postedRewardAccountIdOf(it.id) else null,
                )
            } ?: RecordRead.Gone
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
            val form = RecordFormRules.formOf(record, read.fromCurrency, read.toCurrency)
            knownCurrencies[record.accountId] = read.fromCurrency
            read.store?.let { knownStores[it.id] = it }
            record.toAccountId?.let { id -> read.toCurrency?.let { knownCurrencies[id] = it } }
            original = record
            postedRewardAccountId = read.postedRewardAccountId
            initialForm = form
            state = state.copy(recordLoad = LoadState.READY, form = form)
            alignReward()
            null
        }
    }

    /** Reads the accounts and categories that the lists show. */
    fun readOptions(): RecordOptionsRead = try {
        RecordOptionsRead.Loaded(
            accounts = accounts.list(includeArchived = true),
            expenseCategories = categoriesService.list(CategoryType.EXPENSE),
            incomeCategories = categoriesService.list(CategoryType.INCOME),
            cards = cards?.list(includeArchived = true).orEmpty(),
        )
    } catch (e: Exception) {
        rethrowCancellation(e)
        RecordOptionsRead.Failed
    }

    fun finishOptionsRead(read: RecordOptionsRead) {
        when (read) {
            is RecordOptionsRead.Loaded -> {
                snapshot = read
                read.accounts.forEach { knownCurrencies[it.id] = it.currency }
                state = state.copy(options = LoadState.READY)
                alignReward()
            }
            RecordOptionsRead.Failed -> state = state.copy(options = LoadState.FAILED)
        }
    }

    // Store options

    /** True while the screen still has to read the store options. */
    val needsStoreOptionsRead: Boolean get() = state.storeOptions == LoadState.LOADING

    /** Reads the stores of the field (a database read: call it off the main thread). A form without a store service reads none. */
    fun readStoreOptions(): StoreOptionsRead = try {
        StoreOptionsRead.Loaded(stores?.list().orEmpty())
    } catch (e: Exception) {
        rethrowCancellation(e)
        StoreOptionsRead.Failed
    }

    fun finishStoreOptionsRead(read: StoreOptionsRead) {
        when (read) {
            is StoreOptionsRead.Loaded -> {
                storeEntries = read.entries
                read.entries.forEach { knownStores[it.store.id] = it.store }
                state = state.copy(storeOptions = LoadState.READY)
            }
            StoreOptionsRead.Failed -> state = state.copy(storeOptions = LoadState.FAILED)
        }
    }

    /** The click on 重試 under the store field: the options load again (the caller then reads them). False when they did not fail or a save runs. */
    fun tapRetryStores(): Boolean {
        if (state.saving || state.storeOptions != LoadState.FAILED) return false
        state = state.copy(storeOptions = LoadState.LOADING)
        return true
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
            else -> (state.saveError ?: state.fetchError)?.let { RecordBanner(it, null) }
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

    private val dialogOpen: Boolean
        get() = state.discardDialogOpen || state.minimumLines != null || state.deleteDialog != null || state.transferDialogOpen ||
            state.storePickerOpen || state.pastItemsOpen || state.reconciled != null

    private fun change(toAccountCleared: Boolean = false, touch: RequiredInput? = null, block: (TransactionForm) -> TransactionForm) {
        if (editable) {
            val form = settleReward(state.form, block(state.form))
            state = state.copy(
                form = form,
                saveError = null,
                fetchError = null,
                toAccountCleared = toAccountCleared,
                touched = touchedAfter(state.form, form, touch),
            )
        }
    }

    /**
     * [RequiredInput] after an edit: the field that the user edited is touched; a field that was filled and is empty now was cleared
     * by the form (an account change, a type switch) and is not touched any more.
     */
    private fun touchedAfter(old: TransactionForm, new: TransactionForm, touch: RequiredInput?): Set<RequiredInput> {
        val clearedByForm = buildSet {
            if (old.amountText.isNotEmpty() && new.amountText.isEmpty()) add(RequiredInput.Amount)
            if (old.rateText.isNotEmpty() && new.rateText.isEmpty()) add(RequiredInput.Rate)
            if (old.amountInText.isNotEmpty() && new.amountInText.isEmpty()) add(RequiredInput.AmountIn)
            if (old.creditedText.isNotEmpty() && new.creditedText.isEmpty()) add(RequiredInput.Credited)
        } - setOfNotNull(touch)
        // A rate field that the fee or an account change starts again is empty and shows no message until the user types in it.
        val restarted = if (RecordFormRules.rateFieldRestarted(old, new, currencyOf)) setOf(RequiredInput.Rate) else emptySet()
        return state.touched - clearedByForm - restarted + setOfNotNull(touch)
    }

    /** The date and the account fields take no input while 取得匯率 runs. */
    private val fieldsLocked: Boolean get() = state.fetchingRate

    /**
     * Switching the type clears the account, category, source, target, and the rate. Not possible in an edit. A switch to a
     * transfer of a form with line items opens the 切換為轉帳 dialog and the type stays until [confirmSwitchToTransfer].
     */
    fun setType(type: TransactionType) {
        if (!typeEnabled || type == state.form.type || !editable) return
        if (RecordFormRules.switchNeedsConfirmation(state.form, type)) {
            state = state.copy(transferDialogOpen = true)
            return
        }
        change { RecordFormRules.switchType(it, type) }
    }

    /** 取消 in the 切換為轉帳 dialog: the dialog closes; the type and every field stay. */
    fun cancelSwitchToTransfer() {
        if (state.transferDialogOpen) state = state.copy(transferDialogOpen = false)
    }

    /** 確認 in the 切換為轉帳 dialog: the type becomes transfer and the line items are cleared; the other fields follow the rules of the type. */
    fun confirmSwitchToTransfer() {
        if (!state.transferDialogOpen) return
        val form = RecordFormRules.switchType(state.form, TransactionType.TRANSFER)
        state = state.copy(
            transferDialogOpen = false,
            form = form,
            saveError = null,
            fetchError = null,
            toAccountCleared = false,
            touched = touchedAfter(state.form, form, null),
            touchedItemFields = emptySet(),
        )
    }

    /** The rate stays when the date changes: the user taps 取得匯率 again if needed. */
    fun setDate(date: CalendarDate) {
        if (!fieldsLocked) change(state.toAccountCleared) { it.copy(date = date) }
    }

    /** The amount (the amount out of a transfer): the TWD value and the amount in follow. */
    fun setAmount(text: String) = change(state.toAccountCleared, RequiredInput.Amount) { RecordFormRules.withAmount(it, text, currencyOf) }

    /** The rate: the TWD value and the amount in follow. */
    fun setRate(text: String) = change(state.toAccountCleared, RequiredInput.Rate) { RecordFormRules.withRate(it, text, currencyOf) }

    /** The amount in of a transfer: the rate is calculated again when both amounts are valid. */
    fun setAmountIn(text: String) = change(state.toAccountCleared, RequiredInput.AmountIn) { RecordFormRules.withAmountIn(it, text, currencyOf) }

    /** The 入帳金額 of a card record in a foreign currency: the rate is calculated again when both amounts are valid. */
    fun setCredited(text: String) = change(state.toAccountCleared, RequiredInput.Credited) { RecordFormRules.withCredited(it, text, currencyOf) }

    /** The fee of a transfer: two accounts of one foreign currency show the rate while the fee is above 0. Nothing for another type. */
    fun setFee(text: String) {
        if (state.form.type != TransactionType.TRANSFER) return
        change(state.toAccountCleared) { RecordFormRules.withFee(it, text, currencyOf) }
    }

    /** The reward that the user typed: it is the user's value from now on, and no change calculates it until [tapRecalculate]. */
    fun setReward(text: String) = change(state.toAccountCleared) { RewardFormRules.withReward(it, text) }

    /**
     * The click on 重新計算: the field takes the reward that the current 入帳金額 and the current rate of the card give, with no message,
     * and the value is no longer the user's. False when the button is off (no reward field, no rate, 入帳金額 not valid) or the form
     * takes no input.
     */
    fun tapRecalculate(): Boolean {
        val context = rewardContext ?: return false
        if (!editable || !RewardFormRules.canRecalculate(state.form, context, currencyOf)) return false
        change(state.toAccountCleared) { requireNotNull(RewardFormRules.recalculated(it, context, currencyOf)) }
        return true
    }

    fun setNote(text: String) = change(state.toAccountCleared) { it.copy(note = text) }

    // Payment method and consumption currency

    /**
     * The cards that 付款方式 offers: the active cards bound to the chosen account, and the card of the edited record while the form
     * still has it chosen (after another choice the original leaves the options). Empty for a transfer and before an account is chosen.
     */
    private val paymentCards: List<Card>
        get() {
            if (state.form.type == TransactionType.TRANSFER) return emptyList()
            val keep = original?.cardId?.takeIf { it == state.form.cardId }
            return snapshot?.cards.orEmpty().selectableCards(state.form.accountId, keep)
        }

    /**
     * 變更付款方式: [id] is [ACCOUNT_DEBIT_ID] or the id of an offered card; any other id changes nothing. The date, account, payment
     * method, and currency fields take no input while 取得匯率 runs.
     */
    fun selectPaymentMethod(id: String) {
        if (fieldsLocked) return
        val cardId = if (id == ACCOUNT_DEBIT_ID) null else paymentCards.firstOrNull { it.id == id }?.id ?: return
        change(state.toAccountCleared) { RecordFormRules.selectPaymentMethod(it, cardId, currencyOf) }
    }

    /** 變更消費幣別 of a card record: the rate and 入帳金額 are cleared, the entered amount stays. */
    fun selectConsumptionCurrency(currency: Currency) {
        if (fieldsLocked) return
        change(state.toAccountCleared) { RecordFormRules.selectConsumptionCurrency(it, currency, currencyOf) }
    }

    // Line items

    /** The click on 新增明細項目: adds a blank item. False at 100 items, for a transfer, and while the form takes no input. */
    fun addLineItem(): Boolean {
        if (!editable) return false
        val next = RecordFormRules.addItem(state.form, currencyOf) ?: return false
        change(state.toAccountCleared) { next }
        return true
    }

    /** The click on the delete button of an item. There is no confirmation. */
    fun removeLineItem(key: Long) {
        if (!editable || state.form.items.none { it.key == key }) return
        change(state.toAccountCleared) { RecordFormRules.removeItem(it, key, currencyOf) }
        state = state.copy(touchedItemFields = state.touchedItemFields.filterTo(mutableSetOf()) { it.key != key })
    }

    fun setItemName(key: Long, text: String) = editItem(key, LineItemField.Name) { it.copy(name = text) }

    fun setItemUnitPrice(key: Long, text: String) = editItem(key, LineItemField.UnitPrice) { it.copy(unitPriceText = text) }

    fun setItemQuantity(key: Long, text: String) = editItem(key, LineItemField.Quantity) { it.copy(quantityText = text) }

    fun setItemDiscount(key: Long, text: String) = editItem(key, LineItemField.Discount) { it.copy(discountText = text) }

    private fun editItem(key: Long, field: LineItemField, block: (LineItemForm) -> LineItemForm) {
        if (!editable || state.form.items.none { it.key == key }) return
        change(state.toAccountCleared) { RecordFormRules.editItem(it, key, currencyOf, block) }
        state = state.copy(touchedItemFields = state.touchedItemFields + LineItemTouch(key, field))
    }

    /** 整單折扣: the amount follows. The field shows only while the form has line items. */
    fun setReceiptDiscount(text: String) {
        if (!RecordFormRules.hasItems(state.form)) return
        change(state.toAccountCleared) { RecordFormRules.withReceiptDiscount(it, text, currencyOf) }
    }

    /** Choosing the source account clears an equal target; the target then shows its required message. */
    fun selectAccount(id: String) {
        if (fieldsLocked || accountOptions.none { it.id == id }) return
        val clearsTarget = state.form.type == TransactionType.TRANSFER && state.form.toAccountId == id
        change(toAccountCleared = clearsTarget || state.toAccountCleared) { RecordFormRules.selectFromAccount(it, id, currencyOf) }
    }

    fun selectToAccount(id: String) {
        if (fieldsLocked || toAccountOptions.none { it.id == id }) return
        change { RecordFormRules.selectToAccount(it, id, currencyOf) }
    }

    fun selectCategory(id: String) {
        if (categoryOptions.none { it.id == id }) return
        change(state.toAccountCleared) { it.copy(categoryId = id) }
    }

    // Store

    /** The store field and 從過去品項帶入 show for an expense or income of a form that has a store service. */
    private val showsStoreField: Boolean get() = stores != null && state.form.type != TransactionType.TRANSFER

    /**
     * The stores that can be chosen: the enabled ones, and the disabled store that the edited record uses while the form
     * still has it chosen (after another choice or a clear the original leaves the options).
     */
    private val storeOptionEntries: List<StoreEntry>
        get() {
            val keep = original?.storeId?.takeIf { it == state.form.storeId }
            return storeEntries.filter { it.store.enabled || it.store.id == keep }
        }

    /**
     * The click on the store field: the 選擇商店 Dialog opens, in the default order. Null when no store field shows, the
     * store options are not read, or the form takes no input.
     */
    fun openStorePicker(): StorePickerModel? {
        val service = stores ?: return null
        if (!showsStoreField || !editable || state.storeOptions != LoadState.READY) return null
        val opened = StorePickerModel(storeOptionEntries, service, location, ::storePickerClosed)
        storePicker = opened
        state = state.copy(storePickerOpen = true)
        return opened
    }

    /** The dialog ended: a chosen store becomes the store of the form and every other input stays; null (取消) changes nothing. */
    private fun storePickerClosed(store: Store?) {
        storePicker = null
        var next = state.copy(storePickerOpen = false)
        if (store != null) {
            knownStores[store.id] = store
            if (storeEntries.none { it.store.id == store.id }) storeEntries = storeEntries + StoreEntry(store, null)
            next = next.copy(form = next.form.copy(storeId = store.id), saveError = null, fetchError = null)
        }
        state = next
    }

    /** The click on the `close` icon of the store field: the store is cleared and the line items stay. False when nothing changed. */
    fun tapClearStore(): Boolean {
        if (!showsStoreField || state.form.storeId == null || state.storeOptions != LoadState.READY || !editable) return false
        change(state.toAccountCleared) { it.copy(storeId = null) }
        return true
    }

    /**
     * The click on 從過去品項帶入: the dialog opens, and its list is built at this open from the saved records of the store.
     * Null when the button is off (no account or no store, 100 items, store options not read) or the form takes no input.
     */
    fun openPastItems(): PastItemsModel? {
        val storeId = state.form.storeId
        val currency = currencies.amountCurrency
        if (!showsStoreField || !editable || state.storeOptions != LoadState.READY || storeId == null || currency == null) return null
        val room = LineItems.MAX_COUNT - state.form.items.size
        if (room <= 0) return null
        val opened = PastItemsModel(
            read = { transactions.pastItems(storeId, currency) },
            currency = currency,
            room = room,
            onClose = ::pastItemsClosed,
        )
        pastItems = opened
        state = state.copy(pastItemsOpen = true)
        return opened
    }

    /** The dialog ended: the brought-in items join the line items after the current ones; 取消 brings none. */
    private fun pastItemsClosed(items: List<PastItem>) {
        pastItems = null
        var next = state.copy(pastItemsOpen = false)
        if (items.isNotEmpty()) {
            val form = settleReward(next.form, RecordFormRules.addPastItems(next.form, items, currencyOf))
            next = next.copy(form = form, saveError = null, fetchError = null, touched = touchedAfter(next.form, form, null))
        }
        state = next
    }

    /**
     * Save looks on when every field is valid and filled, the options are read, and an account and a category can be
     * chosen. It stays on under the mask and under a dialog, as the frames draw it; [beginSave] checks both itself.
     */
    private val canSave: Boolean
        get() = optionsReady && noAccountsHint == null && noCategoriesHint == null && !state.fetchingRate &&
            (!showsStoreField || state.storeOptions == LoadState.READY) &&
            RecordFormRules.validate(state.form, currencyOf).canSave

    // 取得匯率

    /** The foreign currency of the rate field, or null when the form shows none. */
    private val rateCurrency: Currency? get() = currencies.rateCurrency

    /**
     * 取得匯率 takes a tap when the rate field shows and nothing else runs ([RecordFormRules.fetchRateEnabled]). The date
     * of this form is a [CalendarDate], which is always set and valid, so the model passes it as it is.
     */
    private val canFetchRate: Boolean
        get() = RecordFormRules.fetchRateEnabled(rateCurrency, editable && !state.fetchingRate, state.form.date)

    /**
     * The click on 取得匯率: the button shows loading, the date, the account fields, and 儲存 are off until [finishFetchRate].
     * Null when nothing starts: no rate field, a fetch runs, a save or a dialog is open.
     */
    fun beginFetchRate(): RateFetchRequest? {
        val currency = rateCurrency
        if (currency == null || !canFetchRate) return null
        state = state.copy(fetchingRate = true, fetchError = null)
        return RateFetchRequest(currency, state.form.date, today())
    }

    /** Asks the rate source. It changes no state; a cancellation passes on, and any other failure is a service failure. */
    suspend fun performFetchRate(request: RateFetchRequest): RateFetchResult = try {
        fetchRate(request.rateCurrency, request.date, request.today)
    } catch (e: Exception) {
        rethrowCancellation(e)
        RateFetchResult.ServiceFailure
    }

    /**
     * Applies the result by the rows of 情境「點擊取得匯率」: the controls come back. A rate replaces the field and the TWD value
     * or the amount in follows; a failure keeps the rate field as it is and shows its message above the form. A rate that
     * is above what the field accepts shows in the field with the message of the field, and 儲存 stays off.
     * A result for a form that no longer asks for the currency of the request (the type was switched) changes nothing.
     */
    fun finishFetchRate(request: RateFetchRequest, result: RateFetchResult) {
        if (!state.fetchingRate) return
        var next = state.copy(fetchingRate = false)
        if (rateCurrency == request.rateCurrency) {
            next = when (result) {
                is RateFetchResult.Success -> next.copy(
                    form = settleReward(next.form, RecordFormRules.withRate(next.form, result.rate.toString(), currencyOf)),
                    saveError = null,
                )
                else -> next.copy(fetchError = RecordFormRules.fetchErrorOf(result, request))
            }
        }
        state = next
    }

    // Cancel, back arrow and system back

    /** The click on 取消, `arrow_back`, or the system back key. */
    fun tapCancel(): FormCancelResult {
        if (state.saving || dialogOpen) return FormCancelResult.Ignored
        // rewardPosted is a hidden flag, not a field: a change that the user undid leaves the visible values equal but may reset it.
        if (state.recordLoad != LoadState.READY || state.form.copy(rewardPosted = initialForm.rewardPosted) == initialForm) return FormCancelResult.Leave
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
    fun beginSave(): RecordSaveRequest? {
        if (state.saving || dialogOpen || !canSave || !gate.tryStart()) return null
        state = state.copy(saving = true, saveError = null, fetchError = null)
        minimumConfirmedOfSave = false
        reconciledConfirmedOfSave = false
        return RecordSaveRequest(state.form, editId, minimumConfirmed = false)
    }

    /** Whether the minimum balance dialog was confirmed for the save that runs: the reminder for a reconciled month keeps it. */
    private var minimumConfirmedOfSave = false

    /** Whether the reminder for a reconciled month was confirmed for the save that runs: the minimum balance dialog keeps it. */
    private var reconciledConfirmedOfSave = false

    /** Saves by the scenarios of the page document (see [TransactionFormModel.save]). */
    fun performSave(request: RecordSaveRequest): SaveOutcome = try {
        base.save(request.form, request.editId, request.minimumConfirmed, request.reconciledConfirmed)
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
                is SaveOutcome.ConfirmMinimum, is SaveOutcome.ConfirmReconciled -> ActionOutcome.Failure("", retryable = true)
            },
        )
        var next = state.copy(saving = false)
        when (outcome) {
            is SaveOutcome.Stay -> {
                val form = next.form
                // A store that the save found disabled is disabled in the options too: it is not offered again.
                form.storeId?.takeIf { FormField.Store in outcome.clear }?.let { disabledId ->
                    storeEntries = storeEntries.map { if (it.store.id == disabledId) it.copy(store = it.store.copy(enabled = false)) else it }
                }
                // A card that the save found archived is archived in the options too: it is not offered again.
                form.cardId?.takeIf { FormField.Card in outcome.clear }?.let { archivedId ->
                    snapshot = snapshot?.let { read ->
                        read.copy(cards = read.cards.map { if (it.id == archivedId) it.copy(archived = true) else it })
                    }
                }
                val clearsCard = FormField.Card in outcome.clear
                // 付款方式 goes back to 帳戶扣款; the consumption currency, the rate, and 入帳金額 go with the card.
                val cleared = (if (clearsCard) RecordFormRules.withoutCard(form) else form).copy(
                    accountId = form.accountId.takeUnless { FormField.Account in outcome.clear },
                    toAccountId = form.toAccountId.takeUnless { FormField.ToAccount in outcome.clear },
                    categoryId = form.categoryId.takeUnless { FormField.Category in outcome.clear },
                    storeId = form.storeId.takeUnless { FormField.Store in outcome.clear },
                )
                next = next.copy(
                    form = cleared,
                    saveError = outcome.message,
                    touched = if (clearsCard) touchedAfter(form, cleared, null) else next.touched,
                )
            }
            is SaveOutcome.ConfirmMinimum -> next = next.copy(minimumLines = outcome.lines)
            is SaveOutcome.ConfirmReconciled ->
                next = next.copy(reconciled = ReconciledReminder(outcome.lines, forDelete = false, minimumConfirmed = minimumConfirmedOfSave))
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
     * scenarios as 儲存 (and keeps the confirmation of the reminder for a reconciled month, when it was given for this save).
     * Null when the dialog is not open or a save runs.
     */
    fun tapSaveAnyway(): RecordSaveRequest? {
        if (state.minimumLines == null || state.saving || !gate.tryStart()) return null
        state = state.copy(minimumLines = null, saving = true, saveError = null)
        minimumConfirmedOfSave = true
        return RecordSaveRequest(state.form, editId, minimumConfirmed = true, reconciledConfirmed = reconciledConfirmedOfSave)
    }

    // Reminder for a reconciled month

    /**
     * 返回 in the reminder: the reminder closes. After a save the form stays with its input and nothing is saved; after a delete the
     * delete dialog is the one that shows again and the record stays.
     */
    fun tapReconciledBack() {
        if (state.reconciled != null && !state.saving) state = state.copy(reconciled = null)
    }

    /**
     * 仍要儲存 in the reminder of a save: the reminder closes and the mask covers the form. The request saves without asking the reminder
     * again (and keeps the confirmation of the minimum balance dialog), by the same scenarios as 儲存. Null when the reminder of a save is not open or a save runs.
     */
    fun tapReconciledSaveAnyway(): RecordSaveRequest? {
        val reminder = state.reconciled?.takeIf { !it.forDelete } ?: return null
        if (state.saving || !gate.tryStart()) return null
        state = state.copy(reconciled = null, saving = true, saveError = null)
        reconciledConfirmedOfSave = true
        return RecordSaveRequest(state.form, editId, reminder.minimumConfirmed, reconciledConfirmed = true)
    }

    /**
     * 仍要刪除 in the reminder of a delete: the reminder closes and the mask covers the delete dialog. Returns the id to delete; the delete
     * runs with `reconciledConfirmed` true ([performDelete]). Null when the reminder of a delete is not open or a delete runs.
     */
    fun tapReconciledDeleteAnyway(): String? {
        if (state.reconciled?.forDelete != true) return null
        val id = editId ?: return null
        if (!gate.tryStart()) return null
        state = state.copy(reconciled = null, deleteDialog = RecordDeleteState(deleting = true, error = null))
        return id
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
        if (dialog.deleting || state.reconciled != null) return false
        state = state.copy(deleteDialog = null)
        return true
    }

    /**
     * 確認 in the delete dialog: the mask covers the dialog and both buttons are off until [finishDelete].
     * Returns the id to delete, or null when nothing starts (also while the reminder for a reconciled month covers the dialog).
     */
    fun beginDelete(): String? {
        val dialog = state.deleteDialog ?: return null
        val id = editId ?: return null
        if (dialog.deleting || state.reconciled != null || !gate.tryStart()) return null
        state = state.copy(deleteDialog = RecordDeleteState(deleting = true, error = null))
        return id
    }

    /**
     * Deletes by the scenarios of the page document (see [TransactionFormModel.delete]). [reconciledConfirmed] is true for the delete that
     * [tapReconciledDeleteAnyway] started: it asks no reminder again.
     */
    fun performDelete(id: String, reconciledConfirmed: Boolean = false): DeleteOutcome = try {
        base.delete(id, reconciledConfirmed)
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
                // The delete dialog stays and the user decides in the reminder, so the gate opens again.
                is DeleteOutcome.ConfirmReconciled -> ActionOutcome.Failure("", retryable = true)
            },
        )
        state = when (outcome) {
            is DeleteOutcome.ConfirmReconciled -> state.copy(
                deleteDialog = RecordDeleteState(deleting = false, error = null),
                reconciled = ReconciledReminder(outcome.lines, forDelete = true),
            )
            is DeleteOutcome.Failed -> state.copy(deleteDialog = RecordDeleteState(deleting = false, error = outcome.message))
            is DeleteOutcome.Deleted, is DeleteOutcome.GoBack -> state.copy(deleteDialog = null)
        }
        return outcome
    }

    /** The sentence of the delete dialog follows the stored record: a card expense, a refund, or a record paid from the account. */
    private val deleteBody: String
        get() {
            val stored = original
            return when {
                stored?.cardId == null -> DELETE_BODY
                stored.type == TransactionType.EXPENSE -> DELETE_BODY_CARD_EXPENSE
                else -> DELETE_BODY_REFUND
            }
        }

    companion object {
        /** The id of the option 帳戶扣款 of 付款方式 (a card id is `card-` and a number). */
        const val ACCOUNT_DEBIT_ID = "account-debit"

        /** The options of 消費幣別: 新台幣, then the ten foreign currencies, in the order of [Currency]. */
        private val CONSUMPTION_CURRENCY_OPTIONS: List<RecordOption> = Currency.entries.map {
            RecordOption(it.name, if (it == Currency.TWD) RecordPaymentTexts.TWD_LABEL else it.name)
        }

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
        const val DELETE_BODY_CARD_EXPENSE = "是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算，該筆紀錄的回饋（若有）也會一併刪除。"
        const val DELETE_BODY_REFUND = "是否確認刪除此筆紀錄？刪除後無法復原，信用卡的未繳金額將重新計算。"
        const val DELETE_CANCEL_LABEL = "取消"
        const val DELETE_CONFIRM_LABEL = "確認"

        const val TRANSFER_DIALOG_TITLE = "切換為轉帳"
        const val TRANSFER_DIALOG_BODY = "切換為轉帳後，已填的商店與明細項目將清除，無法復原。是否確認切換？"
        const val TRANSFER_DIALOG_CANCEL_LABEL = "取消"
        const val TRANSFER_DIALOG_CONFIRM_LABEL = "確認"

        /** The text of the recurring mark, drawn after the `repeat` icon. */
        const val RECURRING_MARK_LABEL = "週期"

        const val FETCH_NO_NETWORK_MESSAGE = "取得匯率失敗，請檢查網路連線後重試，或手動輸入匯率。"
        const val FETCH_SERVICE_FAILURE_MESSAGE = "取得匯率失敗，請稍後重試，或手動輸入匯率。"

        const val RETRY_LABEL = "重試"
        const val SAVE_FAILED_MESSAGE = "儲存失敗，請重新操作。"
        private const val DELETE_FAILED_MESSAGE = "刪除失敗，請重新操作。"
        private const val RECORD_GONE_ON_EDIT = "編輯失敗，此紀錄已不存在。"
        private const val NO_ACCOUNTS_HINT = "尚無可用帳戶，請先新增帳戶。"
        private const val NO_CATEGORIES_HINT = "尚無可用分類，請先新增分類。"

        /** The page title for an add (null) or an edit form. */
        fun titleFor(editId: String?): String = if (editId == null) "新增收支紀錄" else "編輯收支紀錄"

        /**
         * The white circle with the spinner (frame `stage-3 編輯紀錄 載入中`) shows while the record of an edit loads. Before the model
         * gives its first [view] the form is an edit when [editId] is set; a new record has no loading state.
         */
        fun showsRecordLoading(editId: String?, view: RecordFormView?): Boolean =
            if (view == null) editId != null else view.state.recordLoad == LoadState.LOADING

        /** The row 取消 / 儲存 shows. Before the first [view], the row of a new record shows and that of an edit does not. */
        fun showsFormButtons(editId: String?, view: RecordFormView?): Boolean = view?.showsFormButtons ?: (editId == null)
    }
}
