package com.accountingapp.domain.transaction

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.TwdConversion

enum class TransactionType { EXPENSE, INCOME, TRANSFER }

/**
 * One record. For income and expense, [accountId] is the account and [categoryId] is set.
 * For a transfer, [accountId] is the source account, [toAccountId] is the target account, and [categoryId] is null.
 */
data class Transaction(
    val id: String,
    val type: TransactionType,
    val date: CalendarDate,
    /**
     * In the smallest unit of the currency of [accountId] (whole dollars for TWD, cents for USD), 1 or more.
     * For a transfer it is the amount out of the source account.
     */
    val amount: Long,
    val accountId: String,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val note: String = "",
    /** Creation order. The monthly list sorts by it after the date. */
    val createdOrder: Long,
    /** True for a record that a recurring rule generated. The mark stays when the rule is deleted or the record is edited. */
    val recurring: Boolean = false,
    /**
     * The rate used by the record: 1 unit of the foreign currency = this many TWD. Set for an expense or income of a
     * foreign account and for a transfer between a TWD account and a foreign account; null otherwise.
     */
    val rate: ExchangeRate? = null,
    /**
     * The amount that the target account gets, in the smallest unit of its currency. Set only for a transfer between
     * a TWD account and a foreign account; for every other transfer the target gets [amount].
     */
    val amountIn: Long? = null,
    /** When the record was last saved (added or edited); a later save has a larger value. 0 for a record of stage 2. */
    val savedAt: Long = 0,
    /** The store of the record, or null. A record keeps the id; the name of the store is read from the store. */
    val storeId: String? = null,
    /** The line items of an expense or income in the order of adding; none for a transfer and for a record without items. */
    val lineItems: List<LineItem> = emptyList(),
    /** The discount of the whole receipt, in the smallest unit of the currency; 0 when the record has no line items. */
    val receiptDiscount: Long = 0,
    /**
     * The card that the record is paid with (付款方式), or null for 帳戶扣款, the default and every record of stage 3. An expense
     * with a card is a 刷卡支出 and an income with a card is a 刷退; neither changes the balance of [accountId].
     */
    val cardId: String? = null,
    /**
     * The currency of a card record: TWD or one of the ten foreign currencies. [amount], the line items and the receipt
     * discount are in this currency. TWD for a record without a card.
     */
    val consumptionCurrency: Currency = Currency.TWD,
    /**
     * 入帳金額 of a card record in a foreign currency: the TWD that the record puts into the unpaid amount, 1 to 999,999,999.
     * Null for every other record; see [creditedTwd].
     */
    val twdAmount: Long? = null,
    /**
     * The reward of a card expense, 0 to 999,999,999, in the unit of the account that got it (New Taiwan dollars or points). 0 for
     * every other record: a record without a card, a refund, a card expense without a rate, and one in the category 對帳調整.
     */
    val reward: Long = 0,
    /** True when the user changed [reward] by hand: the form does not calculate it again for this record until the user asks. */
    val rewardManual: Boolean = false,
    /**
     * Set only on the income record that a cash reward posted: the id of the card expense that it follows. The user cannot edit
     * or delete such a record alone; it changes and goes with its card expense.
     */
    val rewardForId: String? = null,
    /**
     * The fee of a transfer (轉帳手續費), 0 to 999,999,999 in the currency and the decimals of the source account [accountId]; 0 is no
     * fee. The source account pays it on top of [amount]; the target account is not affected. 0 for every other record.
     */
    val fee: Long = 0,
) {
    /** True for the income record that a cash reward posted. */
    val isPostedReward: Boolean get() = rewardForId != null

    /**
     * 入帳金額: the TWD amount that a card record puts into the unpaid amount of its card, the reports, and the budgets.
     * It is [amount] for a card record in TWD, [twdAmount] for one in a foreign currency, and null for a record without a card.
     */
    val creditedTwd: Long?
        get() = when {
            cardId == null -> null
            consumptionCurrency == Currency.TWD -> amount
            else -> twdAmount
        }

    /** The currency that [amount] is in: the consumption currency of a card record, else [accountCurrency], the currency of the account. */
    fun recordCurrency(accountCurrency: Currency): Currency = if (cardId != null) consumptionCurrency else accountCurrency

    /**
     * The TWD value of an expense or income: [creditedTwd] for a card record, else [amount] converted at [rate] from
     * [accountCurrency].
     */
    fun twdValue(accountCurrency: Currency): Long = creditedTwd ?: TwdConversion.toTwd(amount, accountCurrency, rate)

    /**
     * The TWD value of the [fee] of a transfer: the fee itself for a source account in TWD, else the fee times [rate] rounded half up;
     * 0 for no fee. [sourceCurrency] is the currency of the source account [accountId].
     */
    fun feeTwdValue(sourceCurrency: Currency): Long = TwdConversion.feeToTwd(fee, sourceCurrency, rate)
}

/**
 * One line item of a record. The prices are in the smallest unit of the currency of the account of the record. The name
 * has no space around it when the item is saved.
 */
data class LineItem(val name: String, val unitPrice: Long, val quantity: Int, val discount: Long) {
    /**
     * Unit price x quantity - discount, or null when the product, or the product minus the discount, does not fit in a
     * 64-bit integer, in either direction. The service refuses a unit price below 1 and a discount below 0 or above the
     * product; this property does not depend on that. The quantity is 0 or more.
     */
    val subtotal: Long?
        get() {
            val product = LineItems.productOf(unitPrice, quantity) ?: return null
            if (discount < 0 && product > Long.MAX_VALUE + discount) return null
            if (discount > 0 && product < Long.MIN_VALUE + discount) return null
            return product - discount
        }
}

/**
 * The item list of a record that a repository read without its line items ([TransactionRepository.getAll]). It is
 * empty and equal to every other empty list, so the record shows no items; a repository that gets such a record in
 * [TransactionRepository.save] keeps the items that it has stored. Any other list, also an empty one, replaces them.
 */
internal object ItemsNotRead : AbstractList<LineItem>() {
    override val size: Int get() = 0
    override fun get(index: Int): LineItem = throw IndexOutOfBoundsException("Index: $index, Size: 0")
}

/** The limits and the calculation of the line items of a record. */
object LineItems {
    const val MAX_COUNT = 100
    const val MAX_NAME_LENGTH = 50
    const val MIN_QUANTITY = 1
    const val MAX_QUANTITY = 999

    /** Unit price x quantity, or null when it does not fit in a 64-bit integer, in either direction. The quantity is 0 or more. */
    fun productOf(unitPrice: Long, quantity: Int): Long? {
        if (unitPrice == 0L || quantity == 0) return 0
        if (unitPrice > Long.MAX_VALUE / quantity) return null
        if (unitPrice < Long.MIN_VALUE / quantity) return null
        return unitPrice * quantity
    }

    /**
     * The amount of a record with items: the sum of the subtotals minus [receiptDiscount]. Null when a product, the
     * sum, or the result does not fit in a 64-bit integer, in either direction. The result can be 0 or below 0; the
     * caller checks the range of an amount.
     */
    fun amountOf(items: List<LineItem>, receiptDiscount: Long): Long? {
        var sum = 0L
        for (item in items) {
            val subtotal = item.subtotal ?: return null
            if (subtotal > 0 && sum > Long.MAX_VALUE - subtotal) return null
            if (subtotal < 0 && sum < Long.MIN_VALUE - subtotal) return null
            sum += subtotal
        }
        if (receiptDiscount < 0 && sum > Long.MAX_VALUE + receiptDiscount) return null
        if (receiptDiscount > 0 && sum < Long.MIN_VALUE + receiptDiscount) return null
        return sum - receiptDiscount
    }
}

/** The values that the user enters to add or edit a record. */
data class TransactionDraft(
    val type: TransactionType,
    val date: CalendarDate,
    val amount: Long,
    val accountId: String?,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val note: String = "",
    val rate: ExchangeRate? = null,
    val amountIn: Long? = null,
    /** For an expense or income: the line items, and the amount is their sum minus [receiptDiscount]. */
    val lineItems: List<LineItem> = emptyList(),
    val receiptDiscount: Long = 0,
    /** For an expense or income: the store of the record, or null. A transfer has none. */
    val storeId: String? = null,
    /** For an expense or income: the card of the payment method, or null for 帳戶扣款. A transfer has none. */
    val cardId: String? = null,
    /** With a card: the currency of [amount], the line items, and the receipt discount. Without a card it is TWD. */
    val consumptionCurrency: Currency = Currency.TWD,
    /** With a card in a foreign currency: 入帳金額, 1 to 999,999,999; it is [amount] converted at [rate], or the amount that gives the rate. Otherwise null. */
    val twdAmount: Long? = null,
    /**
     * For a card expense: the reward that the user sees in the form (0 to 999,999,999). Null means that the form carries no
     * value: a new record, a generated record, or another payment method gets the calculation with the current rate of the
     * card; an edit keeps the saved reward (always for a manual one, for another one while the card and 入帳金額 are the same).
     * Ignored for a record that has no reward (see [Transaction.reward]); still checked for its range.
     */
    val reward: Long? = null,
    /** True when [reward] is a value that the user changed by hand. It is stored with the record. */
    val rewardManual: Boolean = false,
    /**
     * For a transfer: the fee that the source account pays (0 is none), in the currency of the source account, 0 to 999,999,999. A
     * transfer between two accounts of one foreign currency with a fee above 0 needs [rate]. Any other record has none.
     */
    val fee: Long = 0,
)
