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
    data object AccountNotFound : DomainError()
    data object AccountArchived : DomainError()
    data object AccountNotArchived : DomainError()
    data object CategoryNotFound : DomainError()
    data object CategoryDisabled : DomainError()
    data object CategoryNotDisabled : DomainError()
    data object CategoryTypeMismatch : DomainError()
    data object TransactionNotFound : DomainError()
    data object TransactionTypeChanged : DomainError()
    data object AccountRequired : DomainError()
    data object CategoryRequired : DomainError()
    data object CategoryNotAllowed : DomainError()
    data object SameTransferAccounts : DomainError()
    data object NoteTooLong : DomainError()
    data object RecurringRuleNotFound : DomainError()
    data object RecurringRuleAlreadyPaused : DomainError()
    data object RecurringRuleAlreadyActive : DomainError()
    data object StartDateBeforeToday : DomainError()
}

class DomainException(val error: DomainError) : RuntimeException(error.toString())

internal fun fail(error: DomainError): Nothing = throw DomainException(error)

/** Shared name rules of accounts and categories. */
internal object Names {
    const val MAX_LENGTH = 20

    fun normalize(raw: String): String {
        val name = raw.trim()
        if (name.isEmpty()) fail(DomainError.NameRequired)
        if (name.length > MAX_LENGTH) fail(DomainError.NameTooLong)
        return name
    }

    fun sameName(a: String, b: String): Boolean = a.trim().lowercase() == b.trim().lowercase()
}

/** Limits of one amount that the user types. Balances and totals have no limit. */
internal object Amounts {
    const val MAX_INPUT = 999_999_999L
}
