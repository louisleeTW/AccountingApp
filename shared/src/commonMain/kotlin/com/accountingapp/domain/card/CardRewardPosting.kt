package com.accountingapp.domain.card

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordRepository
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.points.nextPointsRecordId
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
     * - a card with a rate gives the form value; when the draft has none, an edit of the same card keeps the saved value (always
     *   for a manual one; for another one while 入帳金額 is the same), else the calculation with the rate of the card now;
     * - a card without a rate gives none, except for the record that has a posted reward and keeps the same card: it keeps the
     *   saved value, or takes the form value.
     */
    fun decide(draft: TransactionDraft, original: Transaction?): Outcome {
        val formValue = draft.reward
        val cardId = draft.cardId
        if (draft.type != TransactionType.EXPENSE || cardId == null) return NONE
        val card = cards.get(cardId) ?: return NONE
        if (isReconciliationAdjustment(draft.categoryId)) return NONE
        val rate = card.rewardRate
        if (rate == null || card.rewardAccountId == null) {
            val kept = original != null && original.cardId == cardId && findPosted(original.id) != null
            if (!kept) return NONE
            return if (formValue != null) Outcome(formValue, draft.rewardManual) else Outcome(original.reward, original.rewardManual)
        }
        if (formValue != null) return Outcome(formValue, draft.rewardManual)
        // An edit that carries no value shows the saved reward: a change of the rate of the card does not touch it, and a
        // manual value stays until the user asks for the calculation. Only a new record, another card or payment method, a
        // record that had no reward because of its category, or a changed 入帳金額 of a record that is not manual is calculated.
        if (original != null && original.type == TransactionType.EXPENSE && original.cardId == cardId && !isReconciliationAdjustment(original.categoryId)) {
            if (original.rewardManual) return Outcome(original.reward, true)
            if (original.creditedTwd == creditedOf(draft)) return Outcome(original.reward, false)
        }
        return Outcome(CardReward.calculate(creditedOf(draft), rate), manual = false)
    }

    /**
     * The writes that make the posted reward of [purchase] (as stored) follow it. [previous] is the record before an edit,
     * null for a new record. A posted reward stays where it is when the card is the same; another card deletes it and posts
     * the reward again to the current reward account of that card. A reward of 0 is deleted, and posts nothing.
     */
    fun plan(purchase: Transaction, previous: Transaction?): () -> Unit {
        val posted = previous?.let { findPosted(purchase.id) }
        val reward = purchase.reward
        if (previous == null || posted == null) return if (reward == 0L) NOTHING else planNew(purchase)
        if (reward == 0L) return remover(posted)
        if (previous.cardId != purchase.cardId) {
            val remove = remover(posted)
            val post = planNew(purchase)
            return {
                remove()
                post()
            }
        }
        return planChange(posted, purchase)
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
                        createdOrder = (pointsRecords.getAll().maxOfOrNull { it.createdOrder } ?: 0) + 1,
                        rewardForId = purchase.id,
                    ),
                )
            }
        }
        val category = categories.getAll().firstOrNull { it.fixed && it.type == CategoryType.INCOME && it.name == REWARD_CATEGORY }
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

    private fun nextPointsSavedAt(): Long = maxOf(clock(), (pointsRecords.getAll().maxOfOrNull { it.savedAt } ?: 0) + 1)

    private fun isReconciliationAdjustment(categoryId: String?): Boolean {
        val category = categoryId?.let(categories::get) ?: return false
        return category.fixed && category.type == CategoryType.EXPENSE && category.name == ADJUSTMENT_CATEGORY
    }

    /** 入帳金額 of the draft in New Taiwan dollars: the amount for TWD, else the credited amount that the draft carries. */
    private fun creditedOf(draft: TransactionDraft): Long =
        if (draft.consumptionCurrency == Currency.TWD) draft.amount else requireNotNull(draft.twdAmount)

    private companion object {
        val NONE = Outcome(0, false)
        val NOTHING: () -> Unit = {}
        const val REWARD_CATEGORY = "信用卡回饋"
        const val ADJUSTMENT_CATEGORY = "對帳調整"
    }
}
