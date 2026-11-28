package com.accountingapp.domain

/** A business rule that an operation broke. The UI layer maps each error to a message. */
sealed class DomainError {
    data object NameRequired : DomainError()
    data object NameTooLong : DomainError()
    data object DuplicateName : DomainError()
    data object AmountOutOfRange : DomainError()
    data object MinimumBalanceOutOfRange : DomainError()
    data object BudgetAmountOutOfRange : DomainError()
    data object RateOutOfRange : DomainError()
    data object RateTooManyDecimals : DomainError()
    data object InitialRateRequired : DomainError()
    data object InitialRateNotPositive : DomainError()
    data object InitialRateTooManyDecimals : DomainError()

    /** The unit of a points account is empty or has only spaces. */
    data object PointsUnitRequired : DomainError()

    /** The unit of a points account has more than 5 characters. */
    data object PointsUnitTooLong : DomainError()

    /** The initial points are below 0 or above 999,999,999. */
    data object InitialPointsOutOfRange : DomainError()

    /** The points of a points record are below 1 or above 999,999,999. */
    data object PointsOutOfRange : DomainError()

    /** A save of a points account (a record or the initial points) makes the points balance lower than before and below 0. */
    data object PointsBalanceBelowZero : DomainError()

    /** A points record call names an account that is not a points account. */
    data object PointsAccountRequired : DomainError()

    /** The points record does not exist, or it belongs to another account. */
    data object PointsRecordNotFound : DomainError()

    /** An edit or a delete of a points record that is not manual (a card reward). */
    data object PointsRecordNotManual : DomainError()

    /** An exchange rate is above 9,999.999999. */
    data object ExchangeRateTooLarge : DomainError()

    /** A foreign expense or income, or a transfer between a TWD and a foreign account, has no rate. */
    data object RecordRateRequired : DomainError()

    /** A TWD expense or income, or a transfer between two accounts of one currency, carries a rate. */
    data object RecordRateNotAllowed : DomainError()
    data object AmountInRequired : DomainError()
    data object AmountInNotAllowed : DomainError()
    data object AmountInOutOfRange : DomainError()

    /** The amount in of a transfer is neither the amount out converted at the rate nor the amount that the rate was recalculated from. */
    data object AmountInMismatch : DomainError()

    /** A transfer between two different foreign currencies. */
    data object UnsupportedTransfer : DomainError()

    /** An amount or a balance times its rate, or a sum of such values, does not fit in a 64-bit integer. */
    data object TwdValueOutOfRange : DomainError()

    /** A TWD amount is too large to convert to a foreign amount or to a rate in a 64-bit integer. */
    data object ConversionOutOfRange : DomainError()
    data object AccountNotFound : DomainError()
    data object AccountArchived : DomainError()
    data object AccountNotArchived : DomainError()
    data object CategoryNotFound : DomainError()
    data object CategoryDisabled : DomainError()
    data object CategoryNotDisabled : DomainError()

    /** A rename, a disable, or an enable of a fixed category. */
    data object CategoryFixed : DomainError()
    data object CategoryTypeMismatch : DomainError()
    data object TransactionNotFound : DomainError()
    data object TransactionTypeChanged : DomainError()
    data object AccountRequired : DomainError()
    data object CategoryRequired : DomainError()
    data object CategoryNotAllowed : DomainError()
    data object SameTransferAccounts : DomainError()
    data object NoteTooLong : DomainError()
    data object StoreNotFound : DomainError()

    /** A transfer has line items or a receipt discount. */
    data object LineItemsNotAllowed : DomainError()

    /** A record has more than 100 line items. */
    data object TooManyLineItems : DomainError()
    data object LineItemNameRequired : DomainError()
    data object LineItemNameTooLong : DomainError()

    /** The unit price of an item is not above 0. */
    data object LineItemPriceOutOfRange : DomainError()

    /** The quantity of an item is not a whole number from 1 to 999. */
    data object LineItemQuantityOutOfRange : DomainError()

    /** The discount of an item is below 0 or above its unit price times its quantity. */
    data object LineItemDiscountOutOfRange : DomainError()
    data object ReceiptDiscountOutOfRange : DomainError()

    /** A receipt discount above 0 on a record that has no line items. */
    data object ReceiptDiscountWithoutItems : DomainError()

    /** The amount of a record with line items is not the sum of the subtotals minus the receipt discount. */
    data object LineItemsAmountMismatch : DomainError()

    /** A disable of a store that is already disabled. */
    data object StoreDisabled : DomainError()

    /** An enable of a store that is not disabled. */
    data object StoreNotDisabled : DomainError()

    /** A transfer has a store. */
    data object StoreNotAllowed : DomainError()

    /** The store of a new or changed record is disabled, and it is not the store that the record already has. */
    data object RecordStoreDisabled : DomainError()
    data object RecurringRuleNotFound : DomainError()
    data object RecurringRuleAlreadyPaused : DomainError()
    data object RecurringRuleAlreadyActive : DomainError()
    data object StartDateBeforeToday : DomainError()
}

class DomainException(val error: DomainError) : RuntimeException(error.toString())

internal fun fail(error: DomainError): Nothing = throw DomainException(error)

/** Shared name rules of accounts, categories and stores. */
internal object Names {
    const val MAX_LENGTH = 20

    fun normalize(raw: String, maxLength: Int = MAX_LENGTH): String {
        val name = raw.trim()
        if (name.isEmpty()) fail(DomainError.NameRequired)
        if (name.length > maxLength) fail(DomainError.NameTooLong)
        return name
    }

    fun sameName(a: String, b: String): Boolean = a.trim().lowercase() == b.trim().lowercase()
}

/** Limits of one amount that the user types. Balances and totals have no limit. */
internal object Amounts {
    const val MAX_INPUT = 999_999_999L
}
