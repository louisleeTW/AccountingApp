package com.accountingapp.domain.recurring

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.MoneyFormat

/** Which total a counted rule adds to. The fee of a transfer rule is an [EXPENSE]. */
enum class RecurringStatsKind { INCOME, EXPENSE }

/**
 * One rule that counts in the totals of the page 週期紀錄: the caller has already left out the paused rules, the rules that cannot
 * generate, and the principal of a transfer (週期紀錄-清單.md 統計).
 *
 * [amount] is in the smallest unit of [currency], with [rate] when [currency] is foreign (the rule's own rate, a fixed value). For the
 * fee of a transfer rule it is the fee and [currency] is the currency of the source account. [name] is the name of the ring part.
 * [intervalDays] is the N of the cycle 每 N 天.
 */
data class RecurringStatsEntry(
    val kind: RecurringStatsKind,
    val amount: Long,
    val currency: Currency,
    val rate: ExchangeRate?,
    val period: RecurringPeriod,
    val intervalDays: Int?,
    val name: String,
)

/** One bar of a bar chart. Its tap text is the name and the amount, such as `每月支出 NT$ 8,601`. */
data class RecurringBar(val name: String, val amount: Long) {
    val amountText: String get() = MoneyFormat.format(amount, Currency.TWD)
    val tapText: String get() = "$name $amountText"
}

/**
 * One part of a ring chart. [amount] is rounded half up to a whole TWD; [shareTenths] is the share of the unrounded monthly total in
 * tenths of a percent (5 is 0.5%). The part 其他 has [isOther] set.
 */
data class RecurringRingPart(val name: String, val amount: Long, val shareTenths: Int, val isOther: Boolean = false) {
    /** The share with one decimal, such as `0.3%` and `100.0%`. */
    val shareText: String get() = "${shareTenths / 10}.${shareTenths % 10}%"

    val amountText: String get() = MoneyFormat.format(amount, Currency.TWD)

    /** The text that a tap on the part shows, such as `手續費 NT$ 30（0.3%）`. */
    val tapText: String get() = "$name $amountText（$shareText）"
}

/**
 * The figures of the page 週期紀錄 (週期紀錄-清單.md 統計, 圖表): the four totals in TWD, the two bar charts, and the two rings.
 * All amounts are whole TWD. Build it with [of].
 */
data class RecurringStats(
    val monthlyIncome: Long,
    val monthlyExpense: Long,
    val yearlyIncome: Long,
    val yearlyExpense: Long,
    /** The parts of the expense ring: the five largest, then 其他 when more rules count. Empty: show [expenseEmptyText]. */
    val expenseParts: List<RecurringRingPart>,
    /** The parts of the income ring, with the same rules. */
    val incomeParts: List<RecurringRingPart>,
) {
    val monthlyIncomeText: String get() = MoneyFormat.format(monthlyIncome, Currency.TWD)
    val monthlyExpenseText: String get() = MoneyFormat.format(monthlyExpense, Currency.TWD)
    val yearlyIncomeText: String get() = MoneyFormat.format(yearlyIncome, Currency.TWD)
    val yearlyExpenseText: String get() = MoneyFormat.format(yearlyExpense, Currency.TWD)

    /** The bars 每月收入 and 每月支出, in this order. */
    val monthlyBars: List<RecurringBar>
        get() = listOf(RecurringBar("每月收入", monthlyIncome), RecurringBar("每月支出", monthlyExpense))

    /** The bars 每年收入 and 每年支出, in this order. */
    val yearlyBars: List<RecurringBar>
        get() = listOf(RecurringBar("每年收入", yearlyIncome), RecurringBar("每年支出", yearlyExpense))

    /** The empty state of both bar charts: income and expense are both 0 (so all four totals show `NT$ 0`). */
    val barsEmptyText: String?
        get() = BARS_EMPTY.takeIf { monthlyIncome == 0L && monthlyExpense == 0L && yearlyIncome == 0L && yearlyExpense == 0L }

    /** The empty state of the expense ring: no counted expense rule has a monthly amount above 0. */
    val expenseEmptyText: String? get() = EXPENSE_EMPTY.takeIf { expenseParts.isEmpty() }

    /** The empty state of the income ring: no counted income rule. */
    val incomeEmptyText: String? get() = INCOME_EMPTY.takeIf { incomeParts.isEmpty() }

    companion object {
        const val BARS_EMPTY = "尚無可統計的規則"
        const val EXPENSE_EMPTY = "尚無支出規則"
        const val INCOME_EMPTY = "尚無收入規則"
        const val OTHER = "其他"

        /** The most parts that a ring shows before it merges the rest into 其他. */
        const val MAX_PARTS = 5

        /** The figures when no rule counts: four times `NT$ 0` and two empty rings. */
        val Empty = RecurringStats(0, 0, 0, 0, emptyList(), emptyList())

        /**
         * The figures of [entries], which are in the order of the list (the newest rule first). A rule that cannot be valued (a foreign
         * amount with no rate, or 每 N 天 with no N) does not count.
         *
         * The arithmetic is exact: a yearly amount is a fraction of whole numbers, nothing is rounded before the total, and a rounded
         * value is the nearest whole number with .5 up. A total that does not fit in a 64-bit integer fails with
         * [DomainError.TwdValueOutOfRange].
         */
        fun of(entries: List<RecurringStatsEntry>): RecurringStats {
            val valued = entries.filter { it.canBeValued() }
            if (valued.isEmpty()) return Empty
            val days = valued.filter { it.period == RecurringPeriod.EVERY_N_DAYS }.map { it.intervalDays!! }.distinct()
            val scale = YearlyScale(days)
            val weighted = valued.map { Weighted(it, scale.yearly(it)) }
            val income = weighted.filter { it.entry.kind == RecurringStatsKind.INCOME }
            val expense = weighted.filter { it.entry.kind == RecurringStatsKind.EXPENSE }
            val incomeTotal = BigNat.sum(income.map { it.yearly })
            val expenseTotal = BigNat.sum(expense.map { it.yearly })
            return RecurringStats(
                monthlyIncome = roundedDiv(incomeTotal, scale.monthlyDenominator),
                monthlyExpense = roundedDiv(expenseTotal, scale.monthlyDenominator),
                yearlyIncome = roundedDiv(incomeTotal, scale.yearlyDenominator),
                yearlyExpense = roundedDiv(expenseTotal, scale.yearlyDenominator),
                expenseParts = ringParts(expense, expenseTotal, scale),
                incomeParts = ringParts(income, incomeTotal, scale),
            )
        }

        private fun RecurringStatsEntry.canBeValued(): Boolean {
            if (currency.isForeign && rate == null) return false
            return period != RecurringPeriod.EVERY_N_DAYS || intervalDays in 1..365
        }

        /** The ring of one kind: the parts with a monthly amount above 0, the five largest, and 其他 for the rest. */
        private fun ringParts(group: List<Weighted>, total: BigNat, scale: YearlyScale): List<RecurringRingPart> {
            // sortedByDescending is stable: equal amounts keep the order of the list.
            val positive = group.filter { !it.yearly.isZero }.sortedByDescending { it.yearly }
            fun part(name: String, yearly: BigNat, isOther: Boolean) = RecurringRingPart(
                name = name,
                amount = roundedDiv(yearly, scale.monthlyDenominator),
                shareTenths = roundedDiv(yearly.times(BigNat.of(1_000)), total).toInt(),
                isOther = isOther,
            )
            val shown = positive.take(MAX_PARTS).map { part(it.entry.name, it.yearly, isOther = false) }
            val rest = positive.drop(MAX_PARTS)
            if (rest.isEmpty()) return shown
            return shown + part(OTHER, BigNat.sum(rest.map { it.yearly }), isOther = true)
        }

        /** [numerator] / [denominator] rounded to a whole number, .5 up; fails when the result does not fit in a `Long`. */
        private fun roundedDiv(numerator: BigNat, denominator: BigNat): Long {
            // floor((2n + d) / 2d): the largest q with q x 2d <= 2n + d.
            val twiceDenominator = denominator.times(BigNat.of(2))
            val limit = numerator.times(BigNat.of(2)).plus(denominator)
            fun fits(q: Long) = BigNat.of(q).times(twiceDenominator) <= limit
            if (fits(Long.MAX_VALUE)) fail(DomainError.TwdValueOutOfRange)
            var low = 0L
            var high = Long.MAX_VALUE
            // Invariant: fits(low) and not fits(high).
            while (high - low > 1) {
                val middle = low + (high - low) / 2
                if (fits(middle)) low = middle else high = middle
            }
            return low
        }
    }

    private class Weighted(val entry: RecurringStatsEntry, val yearly: BigNat)

    /**
     * The common denominator of the yearly amounts. A yearly amount in TWD is `amount x rate / (units x 1,000,000) x times`, where times
     * is 365 / N for a cycle of N days. Over the denominator [yearlyDenominator] (100,000,000 times the product of every N that
     * occurs) every yearly amount is a whole number, so the sums are exact.
     */
    private class YearlyScale(private val days: List<Int>) {
        private val product: BigNat = days.fold(BigNat.of(1)) { acc, n -> acc.times(BigNat.of(n.toLong())) }

        val yearlyDenominator: BigNat = BigNat.of(HUNDRED_MILLION).times(product)
        val monthlyDenominator: BigNat = yearlyDenominator.times(BigNat.of(12))

        /** The yearly amount of [entry] as a numerator over [yearlyDenominator]. */
        fun yearly(entry: RecurringStatsEntry): BigNat {
            val micros = if (entry.currency == Currency.TWD) MICROS_PER_UNIT else entry.rate!!.micros
            // amount x rate in millionths / (units x 1,000,000), as a numerator over 100,000,000: x (100 / units).
            val hundredths = HUNDRED / entry.currency.minorPerUnit
            val times: Long
            val others: BigNat
            if (entry.period == RecurringPeriod.EVERY_N_DAYS) {
                val n = entry.intervalDays!!
                times = 365
                // The fraction 365 / N over the denominator: multiply by the product of the other N.
                others = days.filter { it != n }.fold(BigNat.of(1)) { acc, other -> acc.times(BigNat.of(other.toLong())) }
            } else {
                times = when (entry.period) {
                    RecurringPeriod.DAILY -> 365
                    RecurringPeriod.WEEKLY -> 52
                    RecurringPeriod.MONTHLY -> 12
                    else -> 1
                }
                others = product
            }
            return BigNat.of(entry.amount).times(BigNat.of(micros)).times(BigNat.of(hundredths)).times(BigNat.of(times)).times(others)
        }
    }
}

private const val MICROS_PER_UNIT = 1_000_000L
private const val HUNDRED = 100L
private const val HUNDRED_MILLION = 100_000_000L

/**
 * A whole number of any size, not below 0, for the exact sums of [RecurringStats]. Base 10^9 limbs, least significant first, with no
 * zero limb at the top (so 0 has no limb).
 */
internal class BigNat private constructor(private val limbs: LongArray) : Comparable<BigNat> {
    val isZero: Boolean get() = limbs.isEmpty()

    operator fun plus(other: BigNat): BigNat {
        val size = maxOf(limbs.size, other.limbs.size) + 1
        val result = LongArray(size)
        var carry = 0L
        for (i in 0 until size) {
            val sum = (limbs.getOrElse(i) { 0L }) + other.limbs.getOrElse(i) { 0L } + carry
            result[i] = sum % BASE
            carry = sum / BASE
        }
        return trimmed(result)
    }

    fun times(other: BigNat): BigNat {
        if (isZero || other.isZero) return ZERO
        val result = LongArray(limbs.size + other.limbs.size)
        for (i in limbs.indices) {
            var carry = 0L
            for (j in other.limbs.indices) {
                val current = result[i + j] + limbs[i] * other.limbs[j] + carry
                result[i + j] = current % BASE
                carry = current / BASE
            }
            var k = i + other.limbs.size
            while (carry > 0) {
                val current = result[k] + carry
                result[k] = current % BASE
                carry = current / BASE
                k++
            }
        }
        return trimmed(result)
    }

    override fun compareTo(other: BigNat): Int {
        if (limbs.size != other.limbs.size) return limbs.size.compareTo(other.limbs.size)
        for (i in limbs.indices.reversed()) {
            if (limbs[i] != other.limbs[i]) return limbs[i].compareTo(other.limbs[i])
        }
        return 0
    }

    override fun equals(other: Any?): Boolean = other is BigNat && compareTo(other) == 0
    override fun hashCode(): Int = limbs.contentHashCode()

    companion object {
        private const val BASE = 1_000_000_000L
        val ZERO = BigNat(LongArray(0))

        fun of(value: Long): BigNat {
            require(value >= 0)
            val result = mutableListOf<Long>()
            var rest = value
            while (rest > 0) {
                result += rest % BASE
                rest /= BASE
            }
            return BigNat(result.toLongArray())
        }

        fun sum(values: List<BigNat>): BigNat = values.fold(ZERO) { acc, value -> acc + value }

        private fun trimmed(limbs: LongArray): BigNat {
            var size = limbs.size
            while (size > 0 && limbs[size - 1] == 0L) size--
            return BigNat(limbs.copyOf(size))
        }
    }
}
