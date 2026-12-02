package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate

/**
 * One payment of a card (繳款), made on the card page. It is not an income or an expense: it has no category and no
 * fee, and it is in no report and no budget. It lowers the balance of [accountId] and the unpaid amount of [cardId]
 * by [amount].
 */
data class CardPayment(
    val id: String,
    val cardId: String,
    /** In TWD, 1 to 999,999,999. It can be larger than the unpaid amount. */
    val amount: Long,
    val date: CalendarDate,
    /** The deduct account: an active account in TWD that is not a points account; a payment keeps it after the account is archived. */
    val accountId: String,
    /** At most 100 characters. */
    val note: String,
    /** Creation order; the lists sort by it after the date. */
    val createdOrder: Long,
    /** When the payment was last saved (added or edited); a later save has a larger value. */
    val savedAt: Long,
)

/** The values that the user enters to add or edit a payment. The card of a payment never changes. */
data class CardPaymentDraft(
    val amount: Long,
    val date: CalendarDate,
    val accountId: String?,
    val note: String = "",
)
