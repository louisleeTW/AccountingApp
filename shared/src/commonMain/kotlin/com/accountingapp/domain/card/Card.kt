package com.accountingapp.domain.card

/**
 * A credit card: a payment method that is bound to one account, not an account (D-74). It has no balance and no credit
 * limit (D-84). It cannot be deleted, only archived.
 */
data class Card(
    val id: String,
    val name: String,
    /** The active TWD current account that the card pays from by default. A change applies to later payments only. */
    val boundAccountId: String,
    /** The day of the month on which the statement closes, 1 to 31. Null when the card has none. */
    val closingDay: Int? = null,
    /** The day of the month on which the payment is due, 1 to 31. Only a card with a [closingDay] has one. */
    val dueDay: Int? = null,
    /** Null means no reward. A change applies to the records that are saved later. */
    val rewardRate: RewardRate? = null,
    /** The account that receives the reward. Only a card with a [rewardRate] has one. */
    val rewardAccountId: String? = null,
    /** The amount that was unpaid before the user started to record the card, 0 to 999,999,999 TWD. */
    val initialUnpaid: Long = 0,
    val archived: Boolean = false,
)

/** The values that the user gives for a new card or an edit. [dueDay] and [rewardAccountId] are dropped when they have no owner. */
data class CardDraft(
    val name: String,
    val boundAccountId: String?,
    val closingDay: Int? = null,
    val dueDay: Int? = null,
    val rewardRate: RewardRate? = null,
    val rewardAccountId: String? = null,
    val initialUnpaid: Long = 0,
)
