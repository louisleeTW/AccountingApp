package com.accountingapp.domain.card

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.FixedCategories
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordRepository
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.points.nextPointsRecordId
import com.accountingapp.domain.points.nextPointsRecordOrder
import com.accountingapp.domain.points.nextPointsRecordSavedAt
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

/**
 * The reward of a card expense and its posting to the reward account (信用卡.md 回饋). The record service calls it on each
 * add, edit, and delete of a record:
 *
 * 1. [decide] gives the reward and the manual mark that the record keeps. It runs after the checks of the record.
 * 2. [plan] reads everything that the posting needs and refuses what cannot be posted, and writes nothing. Its result
 *    is the writes, so the record service can refuse a save before it stores anything.
 * 3. The caller stores the record, then runs the writes, in one unit of writes.
 *
 * A posted reward is found by its link: [Transaction.rewardForId] for a cash reward, [PointsRecord.rewardForId] for a
 * points reward. It keeps its account and its unit; the card is read only to post a reward that has none yet.
 */
internal class CardRewardPosting(
    private val transactions: TransactionRepository,
    private val pointsRecords: PointsRecordRepository,
    private val accounts: AccountRepository,
    private val cards: CardRepository,
    private val categories: CategoryRepository,
    private val newTransactionId: () -> String,
    private val nextTransactionOrder: () -> Long,
    private val nextTransactionSavedAt: () -> Long,
    private val clock: () -> Long,
) {
    /** The form value of a reward is an integer from 0 to 999,999,999, whatever the record is. */
    fun checkRewardRange(draft: TransactionDraft) {
        val formValue = draft.reward ?: return
        if (formValue !in 0..CardReward.MAX) fail(DomainError.RewardOutOfRange)
    }

    /** The reward that a record keeps and whether the user set it by hand. */
    data class Outcome(val reward: Long, val manual: Boolean)

    private sealed interface Posted {
        class Cash(val record: Transaction) : Posted
        class Points(val record: PointsRecord) : Posted
    }

    /**
     * The reward of [draft]; the record service has checked its form value ([checkRewardRange]) before. Then:
     * - only an expense with a card has a reward; a refund, a record without a card, and a card expense in the category
     *   対帳調整 have none (0);
     * - a card with a rate gives the form value; when the draft has none, an edit keeps the saved value of a manual reward
     *   (also for another card), and of another reward while the card and 入帳金額 are the same; else the calculation with
     *   the rate of the card now;
     * - a card without a rate gives none, except for the record that keeps the same card and either is manual or has a posted
     *   reward: it keeps the saved value, or takes the form value.
     */
    fun decide(draft: TransactionDraft, original: Transaction?): Outcome {
        val formValue = draft.reward
        val cardId = draft.cardId
        if (draft.type != TransactionType.EXPENSE || cardId == null) return NONE
        val card = cards.get(cardId) ?: return NONE
        if (isReconciliationAdjustment(draft.categoryId)) return NONE
        val rate = card.rewardRate
        if (rate == null || card.rewardAccountId == null) {
            val sameCard = original?.takeIf { it.cardId == cardId }
            if (sameCard != null && formValue == null && sameCard.rewardManual) return Outcome(sameCard.reward, true)
            if (sameCard == null || findPosted(sameCard.id) == null) return NONE
            return if (formValue != null) Outcome(formValue, draft.rewardManual) else Outcome(sameCard.reward, sameCard.rewardManual)
        }
        if (formValue != null) return Outcome(formValue, draft.rewardManual)
        // An edit that carries no value shows the saved reward: a change of the rate of the card does not touch it, and a
        // manual value stays until the user asks for the calculation, whatever 入帳金額 or card the edit gives. Only a new
        // record, a record that was not a card expense or had no reward because of its category, or a changed card
        // or 入帳金額 of a record that is not manual is calculated.
        val savedExpense = original?.takeIf { it.type == TransactionType.EXPENSE && !isReconciliationAdjustment(it.categoryId) }
        if (savedExpense != null) {
            if (savedExpense.rewardManual) return Outcome(savedExpense.reward, true)
            if (savedExpense.cardId == cardId && savedExpense.creditedTwd == creditedOf(draft)) return Outcome(savedExpense.reward, false)
        }
        return Outcome(CardReward.calculate(creditedOf(draft), rate), manual = false)
    }

    /**
     * The writes that make the posted reward of [purchase] (as stored) follow it. [previous] is the record before an edit,
     * null for a new record. A posted reward stays where it is when the card is the same; another card deletes it and posts
     * the reward again to the current reward account of that card. A reward of 0 is deleted, and posts nothing.
     */
    fun plan(purchase: Transaction, previous: Transaction?): () -> Unit = when (val placement = placementOf(purchase, previous)) {
        is Placement.Remove -> placement.posted?.let(::remover) ?: NOTHING
        is Placement.Keep -> planChange(placement.posted, purchase)
        is Placement.Post -> {
            val remove = placement.replaced?.let(::remover)
            val post = planNew(purchase)
            if (remove == null) {
                post
            } else {
                {
                    remove()
                    post()
                }
            }
        }
    }

    /**
     * Where the posted reward of [purchase] stands after a save: the one decision that [plan] writes and [cashRecordAfter] previews.
     * Only a record that was saved before ([previous] not null) has a posted reward.
     */
    private sealed interface Placement {
        /** The reward is 0: the posted reward, if there is one, is deleted, and nothing is posted. */
        data class Remove(val posted: Posted?) : Placement

        /** The card is the same: the posted reward stays where it is and takes the new date and amount. */
        data class Keep(val posted: Posted) : Placement

        /** The reward is posted to the current reward account of the card; [replaced], the posted reward of another card, is deleted first. */
        data class Post(val replaced: Posted?) : Placement
    }

    private fun placementOf(purchase: Transaction, previous: Transaction?): Placement {
        val posted = previous?.let { findPosted(purchase.id) }
        if (purchase.reward == 0L) return Placement.Remove(posted)
        if (previous != null && posted != null && previous.cardId == purchase.cardId) return Placement.Keep(posted)
        return Placement.Post(posted)
    }

    /** The income record of the cash reward that follows the card expense [purchaseId], or null when it has none (also for a points reward). */
    fun postedCashRecordOf(purchaseId: String): Transaction? = transactions.getAll().firstOrNull { it.rewardForId == purchaseId }

    /**
     * The income record of the cash reward that [plan] leaves for [purchase] (the record as it will be stored) after a save, or null when the
     * save leaves none: a reward of 0, a points reward, or a card without a reward account. It reads and writes nothing. The record has no
     * id and no category, so a caller can tell the account and the date that the reward moves to (the reminder for a reconciled month).
     */
    fun cashRecordAfter(purchase: Transaction, previous: Transaction?): Transaction? = when (val placement = placementOf(purchase, previous)) {
        is Placement.Remove -> null
        is Placement.Keep -> (placement.posted as? Posted.Cash)?.record?.copy(date = purchase.date, amount = purchase.reward)
        is Placement.Post -> newCashRecordOf(purchase)
    }

    private fun newCashRecordOf(purchase: Transaction): Transaction? {
        val card = purchase.cardId?.let(cards::get) ?: return null
        val account = card.rewardAccountId?.let(accounts::get) ?: return null
        if (account.isPoints) return null
        return Transaction(
            id = "", type = TransactionType.INCOME, date = purchase.date, amount = purchase.reward, accountId = account.id,
            createdOrder = 0, rewardForId = purchase.id,
        )
    }

    /** The account that holds the posted reward of the card expense [purchaseId] (a cash income record or a points record), or null when it has none. */
    fun postedAccountIdOf(purchaseId: String): String? = when (val posted = findPosted(purchaseId)) {
        is Posted.Cash -> posted.record.accountId
        is Posted.Points -> posted.record.accountId
        null -> null
    }

    /** The deletion of the posted reward of a record that is deleted. It does nothing when the record has none. */
    fun removeFor(purchaseId: String) {
        findPosted(purchaseId)?.let { remover(it)() }
    }

    private fun planChange(posted: Posted, purchase: Transaction): () -> Unit {
        when (posted) {
            is Posted.Cash -> {
                val record = posted.record
                if (record.amount == purchase.reward && record.date == purchase.date) return NOTHING
                return { transactions.save(record.copy(amount = purchase.reward, date = purchase.date, savedAt = nextTransactionSavedAt())) }
            }
            is Posted.Points -> {
                val record = posted.record
                if (record.points == purchase.reward && record.date == purchase.date) return NOTHING
                return { pointsRecords.save(record.copy(points = purchase.reward, date = purchase.date, savedAt = nextPointsSavedAt())) }
            }
        }
    }

    /** The posting of a new reward to the current reward account of the card of [purchase]. */
    private fun planNew(purchase: Transaction): () -> Unit {
        val card = cards.get(requireNotNull(purchase.cardId)) ?: fail(DomainError.CardNotFound)
        val account = accounts.get(card.rewardAccountId ?: fail(DomainError.CardRewardAccountRequired)) ?: fail(DomainError.AccountNotFound)
        if (account.isPoints) {
            return {
                pointsRecords.save(
                    PointsRecord(
                        id = nextPointsRecordId(pointsRecords),
                        accountId = account.id,
                        type = PointsRecordType.INCREASE,
                        points = purchase.reward,
                        date = purchase.date,
                        note = "",
                        origin = PointsRecordOrigin.CARD_REWARD,
                        savedAt = nextPointsSavedAt(),
                        createdOrder = nextPointsRecordOrder(pointsRecords),
                        rewardForId = purchase.id,
                    ),
                )
            }
        }
        val category = FixedCategories.find(categories.getAll(), CategoryType.INCOME, FixedCategories.CARD_REWARD)
            ?: fail(DomainError.FixedCategoryMissing)
        return {
            transactions.save(
                Transaction(
                    id = newTransactionId(),
                    type = TransactionType.INCOME,
                    date = purchase.date,
                    amount = purchase.reward,
                    accountId = account.id,
                    categoryId = category.id,
                    createdOrder = nextTransactionOrder(),
                    savedAt = nextTransactionSavedAt(),
                    rewardForId = purchase.id,
                ),
            )
        }
    }

    private fun remover(posted: Posted): () -> Unit {
        val id = when (posted) {
            is Posted.Cash -> posted.record.id
            is Posted.Points -> posted.record.id
        }
        return when (posted) {
            is Posted.Cash -> { { transactions.delete(id) } }
            is Posted.Points -> { { pointsRecords.delete(id) } }
        }
    }

    private fun findPosted(purchaseId: String): Posted? =
        transactions.getAll().firstOrNull { it.rewardForId == purchaseId }?.let { Posted.Cash(it) }
            ?: pointsRecords.getAll().firstOrNull { it.rewardForId == purchaseId }?.let { Posted.Points(it) }

    private fun nextPointsSavedAt(): Long = nextPointsRecordSavedAt(pointsRecords, clock)

    private fun isReconciliationAdjustment(categoryId: String?): Boolean {
        val category = categoryId?.let(categories::get) ?: return false
        return category.fixed && category.type == CategoryType.EXPENSE && category.name == FixedCategories.RECONCILIATION_ADJUSTMENT
    }

    /** 入帳金額 of the draft in New Taiwan dollars: the amount for TWD, else the credited amount that the draft carries. */
    private fun creditedOf(draft: TransactionDraft): Long =
        if (draft.consumptionCurrency == Currency.TWD) draft.amount else requireNotNull(draft.twdAmount)

    private companion object {
        val NONE = Outcome(0, false)
        val NOTHING: () -> Unit = {}
    }
}
