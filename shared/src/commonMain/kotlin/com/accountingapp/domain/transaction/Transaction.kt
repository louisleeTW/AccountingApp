package com.accountingapp.domain.transaction

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.money.ExchangeRate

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
)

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
)
