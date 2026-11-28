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

    /** The fee of a transfer is below 0, or above 999,999,999 in the currency of the source account. */
    data object FeeOutOfRange : DomainError()

    /** An expense or an income has a fee. Only a transfer has one. */
    data object FeeNotAllowed : DomainError()

    /** A transfer between two different foreign currencies. */
    data object UnsupportedTransfer : DomainError()

    /** An amount or a balance times its rate, or a sum of such values, does not fit in a 64-bit integer. */
    data object TwdValueOutOfRange : DomainError()

    /** A TWD amount is too large to convert to a foreign amount or to a rate in a 64-bit integer. */
    data object ConversionOutOfRange : DomainError()
    /** The reward rate of a card is 0 or below, above 100, or no number. */
    data object RewardRateOutOfRange : DomainError()

    /** The reward rate of a card has more than 2 decimals. */
    data object RewardRateTooManyDecimals : DomainError()

    /** The closing day of a card is not a whole number from 1 to 31. */
    data object ClosingDayOutOfRange : DomainError()

    /** The due day of a card (which has a closing day) is not a whole number from 1 to 31. */
    data object DueDayOutOfRange : DomainError()

    /** The initial unpaid amount of a card is below 0 or above 999,999,999. */
    data object InitialUnpaidOutOfRange : DomainError()

    data object CardNotFound : DomainError()

    /** An edit or an archive of a card that is already archived. */
    data object CardArchived : DomainError()

    /** A restore of a card that is active. */
    data object CardNotArchived : DomainError()

    /** A card has no bound account. */
    data object CardBoundAccountRequired : DomainError()

    /** The bound account of a card is missing, or it is not a current account in TWD (an archived account gives [CardBoundAccountArchived]). */
    data object CardBoundAccountInvalid : DomainError()

    /** A save or a restore of a card whose bound account is archived. */
    data object CardBoundAccountArchived : DomainError()

    /** A card with a reward rate has no reward account. */
    data object CardRewardAccountRequired : DomainError()

    /** The reward account of a card is missing, a foreign account, or an account of no allowed kind. */
    data object CardRewardAccountInvalid : DomainError()

    /** A save or a restore of a card whose reward account is archived. */
    data object CardRewardAccountArchived : DomainError()

    /** An archive of an account that is the bound account or the reward account of a card that is not archived. */
    data object AccountUsedByCard : DomainError()

    /** A record is saved with a card that is archived, and the record did not already have that card. */
    data object RecordCardArchived : DomainError()

    /** A transfer has a card. A transfer has no payment method. */
    data object CardNotAllowed : DomainError()

    /** The reward of a card expense is below 0 or above 999,999,999. */
    data object RewardOutOfRange : DomainError()

    /** An edit or a delete of a posted cash reward (a record that follows a card expense) alone. The user changes it only through the card expense. */
    data object RewardRecordLocked : DomainError()

    /** A cash reward has to be posted, and the fixed income category 信用卡回饋 does not exist. */
    data object FixedCategoryMissing : DomainError()

    /** A record without a card has a consumption currency other than TWD. */
    data object ConsumptionCurrencyNotAllowed : DomainError()

    /** A card record in TWD, or a record without a card, has a credited amount (入帳金額). */
    data object CreditedAmountNotAllowed : DomainError()

    /** A card record in a foreign currency has no credited amount. */
    data object CreditedAmountRequired : DomainError()

    /** The credited amount of a card record is below 1 or above 999,999,999. */
    data object CreditedAmountOutOfRange : DomainError()

    /** The credited amount is neither the foreign amount converted at the rate nor the amount that the rate was recalculated from. */
    data object CreditedAmountMismatch : DomainError()

    /** The payment of a card does not exist. */
    data object PaymentNotFound : DomainError()

    /** The deduct account of a payment is a points account or a foreign account (an archived one gives [AccountArchived]). */
    data object PaymentAccountInvalid : DomainError()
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

    /** A rule of the cycle 每 N 天 has no N, or an N that is not an integer from 2 to 365. */
    data object RecurringIntervalInvalid : DomainError()

    /** A reconciliation call names a points account, which is no object of the reconciliation. */
    data object ReconciliationObjectInvalid : DomainError()

    /** A reconciliation write for a month after the month of today. */
    data object ReconciliationMonthInFuture : DomainError()

    /** The actual amount of a reconciliation is below -999,999,999 or above 999,999,999 (with .99 more for a decimal currency). */
    data object ReconciliationActualOutOfRange : DomainError()

    /** An actual amount or an adjustment for a month that is reconciled already. */
    data object ReconciliationAlreadyReconciled : DomainError()

    /** A cancel of a month that is not reconciled. */
    data object ReconciliationNotReconciled : DomainError()

    /** An adjustment of a difference of 0: there is nothing to adjust. */
    data object ReconciliationNoDifference : DomainError()

    /** An adjustment whose difference is not the difference of the month now (also when the month has no actual amount). */
    data object ReconciliationDifferenceChanged : DomainError()

    /** An adjustment of a difference above 999,999,999 whole units. */
    data object ReconciliationDifferenceTooLarge : DomainError()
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
