package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.money.AmountLimits
import com.accountingapp.domain.money.Currency
import kotlin.math.absoluteValue

/** The status of one object in one month (每月對帳.md 狀態). A month that has no stored entry is [UNRECONCILED]. */
enum class ReconciliationStatus { UNRECONCILED, RECONCILED }

/** An object that is reconciled: an account or a card. */
sealed interface ReconciliationTarget {
    val id: String

    data class OfAccount(override val id: String) : ReconciliationTarget

    data class OfCard(override val id: String) : ReconciliationTarget
}

/** One object in one calendar month. */
data class ReconciliationKey(val target: ReconciliationTarget, val month: YearMonth)

/**
 * What is stored for one object and month: the actual amount that the user entered (月底實際餘額, 帳單金額, or 月底未繳金額), in the smallest
 * unit of the currency of the object (TWD for a card), the status, and the date on which the month last became reconciled (null while it
 * never was). Cancel and a record change set [ReconciliationStatus.UNRECONCILED] and keep the other two values.
 */
data class ReconciliationEntry(
    val key: ReconciliationKey,
    val actualAmount: Long,
    val status: ReconciliationStatus,
    val reconcileDate: CalendarDate?,
)

/** The name of the actual amount of an object (每月對帳.md 比對金額). */
enum class ReconciliationAmountKind {
    /** 月底實際餘額: an account. */
    ACCOUNT_BALANCE,

    /** 帳單金額: a card with a closing day. */
    CARD_STATEMENT,

    /** 月底未繳金額: a card without a closing day. */
    CARD_END_UNPAID,
}

/**
 * One line of the reconciliation of a month. All amounts are in the smallest unit of [currency] (TWD for a card; a negative amount of
 * a card is an overpayment). [compareDate] is the date up to which the records count in [bookAmount].
 */
data class ReconciliationRow(
    val target: ReconciliationTarget,
    val name: String,
    val month: YearMonth,
    val compareDate: CalendarDate,
    val currency: Currency,
    val amountKind: ReconciliationAmountKind,
    val bookAmount: Long,
    /** The saved actual amount, or null while the user entered none. */
    val actualAmount: Long?,
    val status: ReconciliationStatus,
    val reconcileDate: CalendarDate?,
) {
    /** The actual amount minus the book amount, or null while there is no actual amount. */
    val difference: Long? get() = actualAmount?.let { it - bookAmount }

    /**
     * True when the difference is above 999,999,999 whole units of the currency in either direction. Such a difference cannot be adjusted
     * (每月對帳.md 調整紀錄); the user adjusts it with general records.
     */
    val differenceTooLargeToAdjust: Boolean
        get() = difference?.let { it.absoluteValue > ReconciliationLimits.maxAdjustment(currency) } ?: false
}

object ReconciliationLimits {
    /** The largest difference that an adjustment record can hold: 999,999,999 whole units, in the smallest unit of [currency]. */
    fun maxAdjustment(currency: Currency): Long = AmountLimits.maxFee(currency)

    /** The range of an actual amount: minus 999,999,999 to 999,999,999, and with the two decimals of a decimal currency up to .99. */
    fun maxActual(currency: Currency): Long = AmountLimits.maxInput(currency)
}
