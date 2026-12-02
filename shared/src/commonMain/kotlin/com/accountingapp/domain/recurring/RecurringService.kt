package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.TwdConversion
import com.accountingapp.domain.transaction.AtomicWrite
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.sync.Mutex

/** Why a rule cannot generate records now. */
sealed class RuleBlocker {
    data class ArchivedAccount(val accountId: String) : RuleBlocker()
    data class DisabledCategory(val categoryId: String) : RuleBlocker()

    /** The card of the payment method of the rule is archived. */
    data class ArchivedCard(val cardId: String) : RuleBlocker()
}

/** The result of a catch-up run. */
sealed class CatchUpResult {
    /** The run ended. [generated] records were saved together; 0 means that nothing was due. */
    data class Done(val generated: Int) : CatchUpResult()

    /** Another run was in progress, so no new run started. */
    data object AlreadyRunning : CatchUpResult()

    /** A write failed. No record of the run was saved, and the next run generates them. */
    data object Failed : CatchUpResult()
}

/** The saved rule, and the number of records that the save generated at once (0 or 1). */
data class RecurringSaveResult(val rule: RecurringRule, val generated: Int)

/**
 * Recurring rules and the generation of their records. "Today" is always a parameter.
 *
 * A rule handles its due dates in order, so one date [RecurringRule.lastProcessedDue] says that every due date up to it
 * is processed. A due date is processed once: it is generated, or skipped because the rule was paused or an account or
 * category could not be used.
 *
 * Every write of a rule and every catch-up run holds one lock ([writes]) while it reads and saves, so a write that the
 * user makes during a run waits for the run and reads the rules as the run saved them.
 *
 * A rule with a card generates a card expense of that card with its reward (信用卡.md 回饋); the records, their rewards, and the reset
 * of the reconciled months that they affect (每月對帳.md 紀錄變更與對帳狀態) of one run are saved in one unit of writes ([atomic]). A card that is archived blocks the rule like an archived account does.
 */
class RecurringService(
    private val rules: RecurringRuleRepository,
    private val transactions: TransactionService,
    private val accounts: AccountRepository,
    private val categories: CategoryRepository,
    private val newId: () -> String = SequentialIds("recurring") { rules.getAll().map { it.id } },
    /** The cards of the rules. The services of the app always give it; the empty default is for tests of rules without a card. */
    private val cards: CardRepository = InMemoryCardRepository(),
    /** Runs the save of the records, their rewards, and the rules as one unit; the storage gives a database transaction. */
    private val atomic: AtomicWrite = AtomicWrite.None,
) {
    private val running = Mutex()
    private val writes = WriteGuard()

    fun get(id: String): RecurringRule? = rules.get(id)

    /** Newest rule first. */
    fun list(): List<RecurringRule> = rules.getAll().sortedByDescending { it.createdOrder }

    /** The reasons why [rule] generates no records now: archived accounts first, then the disabled category, then the archived card. */
    fun blockers(rule: RecurringRule): List<RuleBlocker> {
        val blockers = mutableListOf<RuleBlocker>()
        listOfNotNull(rule.accountId, rule.toAccountId).forEach { id ->
            if (accounts.get(id)?.archived != false) blockers += RuleBlocker.ArchivedAccount(id)
        }
        rule.categoryId?.let { id ->
            if (categories.get(id)?.enabled != true) blockers += RuleBlocker.DisabledCategory(id)
        }
        rule.cardId?.let { id ->
            if (cards.get(id)?.archived != false) blockers += RuleBlocker.ArchivedCard(id)
        }
        return blockers
    }

    /** Creates an active rule. A rule that starts [today] generates today's record at once. */
    fun create(draft: RecurringRuleDraft, today: CalendarDate): RecurringSaveResult = writes.withLock {
        transactions.check(draft.toTransactionDraft())
        val intervalDays = checkedInterval(draft)
        if (draft.startDate < today) fail(DomainError.StartDateBeforeToday)
        val (cardId, consumptionCurrency) = draft.cardValues()
        val rule = RecurringRule(
            id = newId(),
            type = draft.type,
            amount = draft.amount,
            accountId = requireNotNull(draft.accountId),
            toAccountId = draft.toAccountId.takeIf { draft.type == TransactionType.TRANSFER },
            categoryId = draft.categoryId.takeIf { draft.type != TransactionType.TRANSFER },
            period = draft.period,
            startDate = draft.startDate,
            note = draft.note,
            createdOrder = (rules.getAll().maxOfOrNull { it.createdOrder } ?: 0) + 1,
            anchorDate = draft.startDate,
            rate = draft.rate,
            amountIn = draft.amountIn.takeIf { draft.type == TransactionType.TRANSFER },
            intervalDays = intervalDays,
            cardId = cardId,
            consumptionCurrency = consumptionCurrency,
            fee = draft.feeOfRule(),
        )
        saveWithImmediateRecord(rule, today)
    }

    /**
     * Edits a rule; its state and type stay. Earlier unprocessed due dates are skipped first, under the old period.
     * A start date change counts only while the rule has generated nothing. A change of the period, or of N of the cycle
     * 每 N 天, continues from the last processed due date (from the start date while none was processed); the due dates
     * of the new cycle that lie before [today] are skipped too, so the save makes no back-dated record.
     */
    fun update(id: String, draft: RecurringRuleDraft, today: CalendarDate): RecurringSaveResult = writes.withLock {
        val stored = rules.get(id) ?: fail(DomainError.RecurringRuleNotFound)
        if (draft.type != stored.type) fail(DomainError.TransactionTypeChanged)
        transactions.check(
            draft.toTransactionDraft(),
            keepAccountIds = setOfNotNull(stored.accountId, stored.toAccountId),
            keepCategoryId = stored.categoryId,
            keepCardId = stored.cardId,
        )
        val intervalDays = checkedInterval(draft)
        val startChanged = !stored.generated && draft.startDate != stored.startDate
        if (startChanged && draft.startDate < today) fail(DomainError.StartDateBeforeToday)
        val skipped = skipBefore(stored, today)
        val anchor = when {
            startChanged -> draft.startDate
            draft.period != skipped.period || intervalDays != skipped.intervalDays -> skipped.lastProcessedDue ?: skipped.startDate
            else -> skipped.anchorDate
        }
        val (cardId, consumptionCurrency) = draft.cardValues()
        val rule = skipBefore(
            skipped.copy(
                amount = draft.amount,
                accountId = requireNotNull(draft.accountId),
                toAccountId = draft.toAccountId.takeIf { stored.type == TransactionType.TRANSFER },
                categoryId = draft.categoryId.takeIf { stored.type != TransactionType.TRANSFER },
                period = draft.period,
                startDate = if (startChanged) draft.startDate else skipped.startDate,
                note = draft.note,
                anchorDate = anchor,
                rate = draft.rate,
                amountIn = draft.amountIn.takeIf { stored.type == TransactionType.TRANSFER },
                intervalDays = intervalDays,
                cardId = cardId,
                consumptionCurrency = consumptionCurrency,
                fee = draft.feeOfRule(),
            ),
            today,
        )
        saveWithImmediateRecord(rule, today)
    }

    fun pause(id: String): RecurringRule = writes.withLock {
        val rule = rules.get(id) ?: fail(DomainError.RecurringRuleNotFound)
        if (rule.state == RecurringState.PAUSED) fail(DomainError.RecurringRuleAlreadyPaused)
        rule.copy(state = RecurringState.PAUSED).also(rules::save)
    }

    /** Resumes a rule. The due dates before [today] are skipped; the record of today comes with the next catch-up. */
    fun resume(id: String, today: CalendarDate): RecurringRule = writes.withLock {
        val rule = rules.get(id) ?: fail(DomainError.RecurringRuleNotFound)
        if (rule.state == RecurringState.ACTIVE) fail(DomainError.RecurringRuleAlreadyActive)
        skipBefore(rule, today).copy(state = RecurringState.ACTIVE).also(rules::save)
    }

    /** Deletes the rule. The records that it generated stay, with their recurring mark. */
    fun delete(id: String) = writes.withLock {
        rules.get(id) ?: fail(DomainError.RecurringRuleNotFound)
        rules.delete(id)
    }

    /** Skips the earlier unprocessed due dates of the rules that use the restored account. Nothing is generated. */
    fun onAccountRestored(accountId: String, today: CalendarDate) {
        skipBeforeAll(today) { it.accountId == accountId || it.toAccountId == accountId }
    }

    /** Skips the earlier unprocessed due dates of the rules that use the enabled category. Nothing is generated. */
    fun onCategoryEnabled(categoryId: String, today: CalendarDate) {
        skipBeforeAll(today) { it.categoryId == categoryId }
    }

    /** Skips the earlier unprocessed due dates of the rules that use the restored card. Nothing is generated. */
    fun onCardRestored(cardId: String, today: CalendarDate) {
        skipBeforeAll(today) { it.cardId == cardId }
    }

    /**
     * Generates one record for each due date up to [today] of every active rule that can be used, and saves all of
     * them together. One run at a time: a request during a run gets [CatchUpResult.AlreadyRunning].
     */
    fun catchUp(today: CalendarDate): CatchUpResult {
        if (!running.tryLock()) return CatchUpResult.AlreadyRunning
        try {
            return writes.withLock { generateDueRecords(today) }
        } catch (e: Exception) {
            return CatchUpResult.Failed
        } finally {
            running.unlock()
        }
    }

    /** One run. The caller holds [writes], so the rules read here are the rules that the save below replaces. */
    private fun generateDueRecords(today: CalendarDate): CatchUpResult {
        val updated = mutableListOf<RecurringRule>()
        val due = mutableListOf<Pair<CalendarDate, RecurringRule>>()
        for (rule in rules.getAll()) {
            if (rule.state != RecurringState.ACTIVE || blockers(rule).isNotEmpty()) continue
            val dates = unprocessedDueDates(rule, today)
            if (dates.isEmpty()) continue
            updated += rule.copy(lastProcessedDue = dates.last(), generated = true)
            dates.forEach { due += it to rule }
        }
        if (due.isEmpty()) return CatchUpResult.Done(0)
        val sorted = due.sortedWith(compareBy({ it.first }, { it.second.createdOrder }))
        val records = transactions.prepareRecurring(sorted.map { (date, rule) -> rule.toTransactionDraft(date) })
        saveRecords(records, updated)
        return CatchUpResult.Done(records.size)
    }

    private fun saveWithImmediateRecord(rule: RecurringRule, today: CalendarDate): RecurringSaveResult {
        val immediate = rule.state == RecurringState.ACTIVE && !rule.generated && rule.startDate == today &&
            blockers(rule).isEmpty()
        if (!immediate) {
            rules.save(rule)
            return RecurringSaveResult(rule, 0)
        }
        val saved = rule.copy(lastProcessedDue = today, generated = true)
        saveRecords(transactions.prepareRecurring(listOf(rule.toTransactionDraft(today))), listOf(saved))
        return RecurringSaveResult(saved, 1)
    }

    /** Saves the records, the rewards that they post, the reset of the reconciled months, and the rules as one unit: when a write fails, none of them is kept. */
    private fun saveRecords(records: List<Transaction>, updated: List<RecurringRule>) {
        val postRewards = transactions.planRewards(records)
        val resetReconciliation = transactions.planReconciliationReset(records)
        atomic.run {
            rules.saveAll(records, updated)
            postRewards()
            resetReconciliation()
        }
    }

    private fun skipBeforeAll(today: CalendarDate, uses: (RecurringRule) -> Boolean) = writes.withLock {
        val changed = rules.getAll().filter(uses).map { skipBefore(it, today) }
            .filter { it != rules.get(it.id) }
        if (changed.isNotEmpty()) rules.saveAll(emptyList(), changed)
    }

    /** Marks the unprocessed due dates before [today] as processed. */
    private fun skipBefore(rule: RecurringRule, today: CalendarDate): RecurringRule {
        val last = unprocessedDueDates(rule).takeWhile { it < today }.lastOrNull() ?: return rule
        return rule.copy(lastProcessedDue = last)
    }

    private fun unprocessedDueDates(rule: RecurringRule, upTo: CalendarDate): List<CalendarDate> =
        unprocessedDueDates(rule).takeWhile { it <= upTo }.toList()

    /** The due dates after the last processed one, in order. The sequence has no end. */
    private fun unprocessedDueDates(rule: RecurringRule): Sequence<CalendarDate> {
        val processed = rule.lastProcessedDue
        return rule.period.dueDates(rule.anchorDate, rule.intervalDays ?: 1).dropWhile { processed != null && it <= processed }
    }

    /** N of the cycle 每 N 天 must be an integer from 2 to 365; every other cycle keeps no N. */
    private fun checkedInterval(draft: RecurringRuleDraft): Int? {
        if (draft.period != RecurringPeriod.EVERY_N_DAYS) return null
        val days = draft.intervalDays
        if (days == null || days !in MIN_INTERVAL_DAYS..MAX_INTERVAL_DAYS) fail(DomainError.RecurringIntervalInvalid)
        return days
    }

    /** The card and the consumption currency that a rule of this draft keeps: only an expense has them, and only with a card. */
    private fun RecurringRuleDraft.cardValues(): Pair<String?, Currency> {
        val id = cardId.takeIf { type == TransactionType.EXPENSE } ?: return null to Currency.TWD
        return id to consumptionCurrency
    }

    private fun RecurringRuleDraft.toTransactionDraft(): TransactionDraft {
        val (ruleCardId, currency) = cardValues()
        return TransactionDraft(
            type, startDate, amount, accountId, toAccountId, categoryId, note, rate, amountIn,
            cardId = ruleCardId, consumptionCurrency = currency, twdAmount = creditedOf(ruleCardId, currency, amount, rate),
            fee = feeOfRule(),
        )
    }

    /** The fee that a rule of this draft keeps: only a transfer has one. */
    private fun RecurringRuleDraft.feeOfRule(): Long = fee.takeIf { type == TransactionType.TRANSFER } ?: 0

    /**
     * The record copies the amount, the rate, the amount in and the fee of the rule as they are now; it has no store and no line items.
     */
    private fun RecurringRule.toTransactionDraft(date: CalendarDate): TransactionDraft {
        val bound = cardId?.let { requireNotNull(cards.get(it)).boundAccountId }
        // A card expense is on the account that the card is bound to now, which is not always the account of the rule.
        return TransactionDraft(
            type, date, amount, bound ?: accountId, toAccountId, categoryId, note, rate, amountIn,
            cardId = cardId, consumptionCurrency = consumptionCurrency, twdAmount = creditedOf(cardId, consumptionCurrency, amount, rate),
            fee = fee,
        )
    }

    /** 入帳金額 of a card expense in a foreign currency: the amount x the rate, rounded half up. Null for every other record, and without a rate. */
    private fun creditedOf(cardId: String?, currency: Currency, amount: Long, rate: ExchangeRate?): Long? {
        if (cardId == null || !currency.isForeign || rate == null) return null
        // An amount or a rate that makes the product overflow gives no value here, so that the record check reports the amount or the rate first.
        return try {
            TwdConversion.toTwd(amount, currency, rate)
        } catch (e: DomainException) {
            null
        }
    }

    companion object {
        const val MIN_INTERVAL_DAYS = 2
        const val MAX_INTERVAL_DAYS = 365
    }
}
