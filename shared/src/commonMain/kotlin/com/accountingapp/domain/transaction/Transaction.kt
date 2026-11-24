package com.accountingapp.domain.transaction

import com.accountingapp.domain.CalendarDate

enum class TransactionType { EXPENSE, INCOME, TRANSFER }

/**
 * One record. For income and expense, [accountId] is the account and [categoryId] is set.
 * For a transfer, [accountId] is the source account, [toAccountId] is the target account, and [categoryId] is null.
 */
data class Transaction(
    val id: String,
    val type: TransactionType,
    val date: CalendarDate,
    /** Whole New Taiwan dollars, 1 or more. */
    val amount: Long,
    val accountId: String,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val note: String = "",
    /** Creation order. The monthly list sorts by it after the date. */
    val createdOrder: Long,
    /** True for a record that a recurring rule generated. The mark stays when the rule is deleted or the record is edited. */
    val recurring: Boolean = false,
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
)
