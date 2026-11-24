package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

enum class RecurringState { ACTIVE, PAUSED }

/**
 * A rule that generates one record per due date. For a transfer, [accountId] is the source account,
 * [toAccountId] the target account, and [categoryId] is null.
 */
data class RecurringRule(
    val id: String,
    val type: TransactionType,
    /** Whole New Taiwan dollars, 1 or more. */
    val amount: Long,
    val accountId: String,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val period: RecurringPeriod,
    val startDate: CalendarDate,
    val note: String = "",
    val state: RecurringState = RecurringState.ACTIVE,
    /** Creation order. The list shows the newest rule first. */
    val createdOrder: Long,
    /** The due dates follow the period from this day: the same weekday, day of month, or month and day. */
    val anchorDate: CalendarDate,
    /**
     * The last due date that was processed, that is generated or skipped. Every due date up to it is processed,
     * so a deleted record is not generated again. Null while no due date was processed.
     */
    val lastProcessedDue: CalendarDate? = null,
    /** True once the rule has generated a record. The start date cannot change after that. */
    val generated: Boolean = false,
)

/** The values that the user enters to create or edit a rule. */
data class RecurringRuleDraft(
    val type: TransactionType,
    val amount: Long,
    val accountId: String?,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val period: RecurringPeriod,
    val startDate: CalendarDate,
    val note: String = "",
)

interface RecurringRuleRepository {
    fun get(id: String): RecurringRule?

    /** All rules in the order of their first save. */
    fun getAll(): List<RecurringRule>
    fun save(rule: RecurringRule)

    /** Deletes the rule only. The records that it generated stay. */
    fun delete(id: String)

    /** Saves [transactions] and [rules] together. When any write fails, none of them is kept. */
    fun saveAll(transactions: List<Transaction>, rules: List<RecurringRule>)
}

/** The records are written to [transactions], the same store that the record service reads. */
class InMemoryRecurringRuleRepository(private val transactions: TransactionRepository) : RecurringRuleRepository {
    private val rules = linkedMapOf<String, RecurringRule>()

    override fun get(id: String): RecurringRule? = rules[id]
    override fun getAll(): List<RecurringRule> = rules.values.toList()
    override fun save(rule: RecurringRule) {
        rules[rule.id] = rule
    }
    override fun delete(id: String) {
        rules.remove(id)
    }

    override fun saveAll(transactions: List<Transaction>, rules: List<RecurringRule>) {
        val rulesBefore = LinkedHashMap(this.rules)
        val recordsBefore = transactions.associate { it.id to this.transactions.get(it.id) }
        try {
            transactions.forEach(this.transactions::save)
            rules.forEach(::save)
        } catch (e: Exception) {
            recordsBefore.forEach { (id, before) ->
                if (before == null) this.transactions.delete(id) else this.transactions.save(before)
            }
            this.rules.clear()
            this.rules.putAll(rulesBefore)
            throw e
        }
    }
}
