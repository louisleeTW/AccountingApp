package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

enum class RecurringState { ACTIVE, PAUSED }

/**
 * A rule that generates one record per due date. For a transfer, [accountId] is the source account,
 * [toAccountId] the target account, and [categoryId] is null.
 *
 * The values follow the currencies of the accounts (週期紀錄.md 金額與匯率): a TWD rule, and a transfer in one currency,
 * have only [amount]; an expense or income of a foreign account has [amount] and [rate]; a transfer between a TWD
 * account and a foreign account has [amount], [rate] and [amountIn]. The record that the rule generates copies them.
 *
 * An expense rule can be paid with a card ([cardId]): then [amount] is in [consumptionCurrency], and a foreign
 * [consumptionCurrency] has the [rate] of the rule. The rule keeps no credited amount (入帳金額): each generated record
 * works it out as amount x rate. The generated record is on the bound account of the card at that moment, not on [accountId].
 *
 * A transfer rule can have a [fee]. A transfer between two accounts of one foreign currency with a fee above 0 has the [rate]; with
 * no fee it has none. The generated transfer copies the fee (and that rate) of the rule at that moment.
 */
data class RecurringRule(
    val id: String,
    val type: TransactionType,
    /**
     * In the smallest unit of the currency of [accountId] (whole dollars for TWD, cents for USD), 1 or more. For a
     * transfer it is the amount out of the source account.
     */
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
    /**
     * 1 unit of the foreign currency = this many TWD. It is fixed until the user edits the rule: a generated record
     * copies it and never fetches a rate. Null for a rule that has no foreign currency, and for every rule of stage 2.
     */
    val rate: ExchangeRate? = null,
    /** The amount that the target account gets, in the smallest unit of its currency. Only for a transfer between a TWD account and a foreign account. */
    val amountIn: Long? = null,
    /** The N of the cycle 每 N 天, 2 to 365. Null for every other cycle, and for every rule of stage 3. */
    val intervalDays: Int? = null,
    /** The card of the payment method (付款方式) of an expense rule, or null for 帳戶扣款 and for every rule of stage 3. */
    val cardId: String? = null,
    /** The currency of [amount] of a rule with a card: TWD or one of the ten foreign currencies. TWD for a rule without a card. */
    val consumptionCurrency: Currency = Currency.TWD,
    /**
     * Only for a transfer: the fee that the source account pays for each generated transfer, in the smallest unit of the currency of
     * [accountId], 0 to 999,999,999 whole units (0 is no fee). A transfer between two accounts of one foreign currency with a fee above 0
     * has the [rate] of the rule. Every other rule, and every rule of stage 3, has 0.
     */
    val fee: Long = 0,
)

/** The values that the user enters to create or edit a rule. */
data class RecurringRuleDraft(
    val type: TransactionType,
    /** In the smallest unit of the currency of [accountId]. */
    val amount: Long,
    val accountId: String?,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    val period: RecurringPeriod,
    val startDate: CalendarDate,
    val note: String = "",
    val rate: ExchangeRate? = null,
    val amountIn: Long? = null,
    /** The N of the cycle 每 N 天, 2 to 365. Another cycle keeps no interval, whatever this holds. */
    val intervalDays: Int? = null,
    /** For an expense: the card of the payment method, or null for 帳戶扣款. Another type keeps no card, whatever this holds. */
    val cardId: String? = null,
    /** With a card: the currency of [amount]. Without a card the rule keeps TWD, whatever this holds. */
    val consumptionCurrency: Currency = Currency.TWD,
    /** For a transfer: the fee in the currency of the source account (0 is none). Another type keeps no fee, whatever this holds. */
    val fee: Long = 0,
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
