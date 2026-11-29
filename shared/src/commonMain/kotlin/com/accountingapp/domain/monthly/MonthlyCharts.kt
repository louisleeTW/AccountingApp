package com.accountingapp.domain.monthly

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.TwdSum
import com.accountingapp.domain.points.PointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository

/**
 * One block of the ring chart. [percentTenths] is the share of the type total in tenths of a percent, rounded half up (`370` is 37.0 %).
 * [isOthers] is true for the one block that merges the categories after the fifth; a category that is named 其他 is a block of its own
 * with [isOthers] false.
 */
data class RingBlock(val name: String, val amount: Long, val percentTenths: Int, val isOthers: Boolean = false) {
    /** `#0.0%`: `37.0%`, `0.6%`, `100.0%`. */
    val percentText: String get() = RingShares.percentText(percentTenths)
}

/** The ring of one type for one month: at most five category blocks and the merged block 其他, and the sum of all categories. */
data class CategoryShare(val blocks: List<RingBlock>, val total: Long) {
    /** True when the month has no record of the type (the ring shows its empty state). */
    val isEmpty: Boolean get() = blocks.isEmpty()
}

/** The income and the expense of one month, by the rules of the category totals of the month list. */
data class MonthFigure(val month: YearMonth, val income: Long, val expense: Long)

/**
 * 淨資產 at the end of [month]: [totalAssets] minus [cardUnpaid] ([netAssets]). Both are calculated from the records and the payments
 * dated on or before the last day of the month. [cardUnpaid] is negative for a sum of overpaid cards.
 */
data class NetAssetPoint(val month: YearMonth, val totalAssets: Long, val cardUnpaid: Long, val netAssets: Long)

/**
 * What the three charts show for one selected month. [expense] and [income] are the rings of the selected month. [bars] are the 12 months
 * that end with the selected month, oldest first. [netAssets] are the 12 points of the same months, oldest first; the list is empty when
 * there is no active account (not a points account) and no active card, the empty state of the line.
 */
data class MonthlyChartData(
    val month: YearMonth,
    val expense: CategoryShare,
    val income: CategoryShare,
    val bars: List<MonthFigure>,
    val netAssets: List<NetAssetPoint>,
) {
    /** True when the income and the expense of all 12 months are 0 (the bars show their empty state). */
    val barsAreEmpty: Boolean get() = bars.all { it.income == 0L && it.expense == 0L }
}

/** The blocks of the ring chart (月度檢視-月份清單.md 分類收支佔比). */
object RingShares {
    /** The most category blocks; the categories after them merge into one block named [OTHERS_NAME]. */
    const val MAX_BLOCKS = 5

    const val OTHERS_NAME = "其他"

    /**
     * The blocks of [totals] (rows by amount descending, then name ascending): the first [MAX_BLOCKS] rows, then one block [OTHERS_NAME] with
     * the sum of the rows after them. The merged block is last, whatever its amount. The percentage is the amount divided by the total of
     * [totals]; each block is rounded alone, so the percentages need not add up to 100.0 %.
     */
    fun of(totals: CategoryTotals): CategoryShare {
        val shown = totals.rows.take(MAX_BLOCKS).map { RingBlock(it.category.name, it.amount, percentTenths(it.amount, totals.total)) }
        val rest = totals.rows.drop(MAX_BLOCKS)
        val others = if (rest.isEmpty()) emptyList() else {
            val amount = TwdSum.of(rest.map { it.amount })
            listOf(RingBlock(OTHERS_NAME, amount, percentTenths(amount, totals.total), isOthers = true))
        }
        return CategoryShare(shown + others, totals.total)
    }

    /**
     * [amount] divided by [total] in tenths of a percent, rounded half up; 0 for an amount or a total of 0 or below. The division is done
     * digit by digit with additions that cannot overflow, so a total up to the largest 64-bit integer gives the exact result.
     */
    fun percentTenths(amount: Long, total: Long): Int {
        if (amount <= 0 || total <= 0) return 0
        val part = minOf(amount, total)
        var tenths = (part / total) * 1000
        var rest = part % total
        // The fraction part / total has the digits d1 d2 d3 d4 ...; the tenths of a percent are d1 d2 d3, and d4 of 5 or more rounds up.
        var place = 100
        repeat(3) {
            val (digit, next) = nextDigit(rest, total)
            tenths += digit * place
            place /= 10
            rest = next
        }
        if (nextDigit(rest, total).first >= 5) tenths += 1
        return tenths.toInt()
    }

    /** The next decimal digit of `rest / total` (with `0 <= rest < total`) and the rest after it: ten additions of [rest] with a carry. */
    private fun nextDigit(rest: Long, total: Long): Pair<Int, Long> {
        var digit = 0
        var remainder = 0L
        val room = total - rest
        repeat(10) {
            if (remainder >= room) {
                remainder -= room
                digit++
            } else {
                remainder += rest
            }
        }
        return digit to remainder
    }

    /** `37.0%` for 370. */
    fun percentText(tenths: Int): String = "${tenths / 10}.${tenths % 10}%"
}

/**
 * The figures of the three charts of the month page (月度檢視-月份清單.md 圖表; decisions D-104, D-106), read in one call so that the three
 * charts show one state of the data.
 *
 * The income, the expense, and the category amounts are those of the month list ([MonthlyService.categoryTotals]); the 12 months of the bars
 * end with the selected month. 淨資產 at the end of a month is the total assets minus the unpaid amounts of the cards, calculated by the
 * rules of [BalanceService] and [CardUnpaidService] from the records and the payments dated on or before the last day of that month: a
 * foreign account takes the latest rate among those records, else its initial rate, and an overpaid card counts negative. The objects are
 * the accounts that are not archived and not points accounts, and the cards that are not archived, as the home page counts them.
 */
class MonthlyChartsService(
    private val transactions: TransactionRepository,
    private val categories: CategoryRepository,
    private val accounts: AccountRepository,
    private val cards: CardRepository,
    private val payments: CardPaymentRepository,
    private val pointsRecords: PointsRecordRepository,
) {
    /** Reads the charts of [month]. A failed read (also a sum that does not fit in a 64-bit integer) throws. */
    fun load(month: YearMonth): MonthlyChartData {
        val records = transactions.getAll()
        val paid = payments.getAll()
        val monthly = MonthlyService(RecordList(records), categories, accounts, InMemoryStoreRepository())
        val months = windowEndingWith(month)
        val totals = months.associateWith { Totals(monthly.categoryTotals(it, CategoryType.EXPENSE), monthly.categoryTotals(it, CategoryType.INCOME)) }
        val selected = totals.getValue(month)
        return MonthlyChartData(
            month = month,
            expense = RingShares.of(selected.expense),
            income = RingShares.of(selected.income),
            bars = months.map { MonthFigure(it, totals.getValue(it).income.total, totals.getValue(it).expense.total) },
            netAssets = if (hasObjects()) months.map { netAssetsAtTheEndOf(it, records, paid) } else emptyList(),
        )
    }

    private class Totals(val expense: CategoryTotals, val income: CategoryTotals)

    /** The month and the 11 months before it, oldest first. */
    private fun windowEndingWith(month: YearMonth): List<YearMonth> {
        val months = ArrayDeque<YearMonth>()
        var current = month
        repeat(WINDOW) {
            months.addFirst(current)
            current = current.previous()
        }
        return months
    }

    /** True when an account that is not archived and not a points account, or a card that is not archived, exists. */
    private fun hasObjects(): Boolean =
        accounts.getAll().any { !it.archived && !it.isPoints } || cards.getAll().any { !it.archived }

    private fun netAssetsAtTheEndOf(month: YearMonth, records: List<Transaction>, paid: List<CardPayment>): NetAssetPoint {
        val lastDay = CalendarDate(month.year, month.month, month.lengthInDays())
        val upTo = RecordList(records.filter { it.date <= lastDay })
        val paidUpTo = PaymentList(paid.filter { it.date <= lastDay })
        val totalAssets = BalanceService(accounts, upTo, pointsRecords, paidUpTo).totalAssets()
        val cardUnpaid = TwdSum.of(CardUnpaidService(cards, upTo, paidUpTo).all(lastDay).filter { !it.card.archived }.map { it.unpaid })
        return NetAssetPoint(month, totalAssets, cardUnpaid, minus(totalAssets, cardUnpaid))
    }

    /** [a] minus [b]; a result that does not fit in a 64-bit integer fails like every other sum of the reports. */
    private fun minus(a: Long, b: Long): Long {
        if (b == Long.MIN_VALUE) fail(DomainError.TwdValueOutOfRange)
        return TwdSum.add(a, -b)
    }

    private companion object {
        const val WINDOW = 12
    }
}

/** The records of a list, read only: the figures of a month are calculated from the records read once. */
private class RecordList(private val records: List<Transaction>) : TransactionRepository {
    override fun get(id: String): Transaction? = records.firstOrNull { it.id == id }
    override fun getAll(): List<Transaction> = records
    override fun getAllWithItems(): List<Transaction> = records
    override fun save(transaction: Transaction) = throw UnsupportedOperationException("read only")
    override fun delete(id: String) = throw UnsupportedOperationException("read only")
}

/** The payments of a list, read only. */
private class PaymentList(private val payments: List<CardPayment>) : CardPaymentRepository {
    override fun get(id: String): CardPayment? = payments.firstOrNull { it.id == id }
    override fun getAll(): List<CardPayment> = payments
    override fun getOf(cardId: String): List<CardPayment> = payments.filter { it.cardId == cardId }
    override fun save(payment: CardPayment) = throw UnsupportedOperationException("read only")
    override fun delete(id: String) = throw UnsupportedOperationException("read only")
}
