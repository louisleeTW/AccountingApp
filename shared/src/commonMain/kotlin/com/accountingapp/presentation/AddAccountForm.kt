package com.accountingapp.presentation

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.Names
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InterestRate

/** The field of the add-account form that shows a validation message. */
enum class AddAccountField { Name, Balance, InterestRate, MinimumBalance }

/** The values of the add-account form. The maturity date comes from the date picker, so it is always a real date. */
data class AddAccountForm(
    val name: String = "",
    val type: AccountType = AccountType.CURRENT,
    val balanceText: String = "0",
    val maturityDate: CalendarDate? = null,
    val interestRateText: String = "",
    /** Blank means no minimum balance. */
    val minimumBalanceText: String = "",
) {
    /** True when the user changed something since [initial], so cancel must ask before it leaves. */
    fun hasChangesFrom(initial: AddAccountForm): Boolean = this != initial
}

/**
 * Real-time validation of the form. A field that has a message shows it under the field.
 * An empty required field has no message, but [canSave] is false.
 */
data class AddAccountValidation(
    val nameError: AddAccountError? = null,
    val balanceError: AddAccountError? = null,
    val interestRateError: AddAccountError? = null,
    val minimumBalanceError: AddAccountError? = null,
    val canSave: Boolean,
)

/**
 * Checks the rules that need no database. A duplicate name is found only at save time,
 * and [AddAccountError.field] tells the screen to show it under the name field.
 */
fun AddAccountForm.validate(): AddAccountValidation {
    val trimmedName = name.trim()
    val nameError = if (trimmedName.length > Names.MAX_LENGTH) AddAccountError.NameTooLong else null
    val balanceBlank = balanceText.isBlank()
    val balanceError = if (balanceBlank) null else (parseBalance(balanceText) as? ParsedBalance.Error)?.error
    val rateError = if (type == AccountType.FIXED_DEPOSIT && interestRateText.isNotBlank()) {
        rateError(interestRateText)
    } else {
        null
    }
    val minimumBalanceError = if (minimumBalanceText.isBlank()) {
        null
    } else {
        (parseMinimumBalance(minimumBalanceText) as? ParsedMinimumBalance.Error)?.error
    }
    val canSave = trimmedName.isNotEmpty() && !balanceBlank &&
        nameError == null && balanceError == null && rateError == null && minimumBalanceError == null
    return AddAccountValidation(nameError, balanceError, rateError, minimumBalanceError, canSave)
}

/**
 * The look of 儲存 in the account form: on when the form is valid and no name message is shown ([nameError] is the
 * message of a duplicate name found at save time), normal colours but no tap while the save runs.
 */
fun accountSaveButtonLook(validation: AddAccountValidation, nameError: String?, saving: Boolean): SaveButtonLook =
    saveButtonLook(validation.canSave && nameError == null, saving)

internal sealed class ParsedBalance {
    data class Value(val amount: Long) : ParsedBalance()
    data class Error(val error: AddAccountError) : ParsedBalance()
}

private val integerPattern = Regex("""^-?\d+$""")
private val decimalPattern = Regex("""^-?\d*\.\d*$""")

internal fun parseBalance(text: String): ParsedBalance {
    val cleaned = text.trim().replace(",", "")
    if (cleaned.isEmpty()) return ParsedBalance.Error(AddAccountError.BalanceRequired)
    if (decimalPattern.matches(cleaned)) return ParsedBalance.Error(AddAccountError.BalanceNotInteger)
    if (!integerPattern.matches(cleaned)) return ParsedBalance.Error(AddAccountError.BalanceNotInteger)
    val amount = cleaned.toLongOrNull() ?: return ParsedBalance.Error(AddAccountError.BalanceOutOfRange)
    if (amount !in -Amounts.MAX_INPUT..Amounts.MAX_INPUT) return ParsedBalance.Error(AddAccountError.BalanceOutOfRange)
    return ParsedBalance.Value(amount)
}

internal sealed class ParsedMinimumBalance {
    /** [amount] is null when the field is blank: no minimum balance. */
    data class Value(val amount: Long?) : ParsedMinimumBalance()
    data class Error(val error: AddAccountError) : ParsedMinimumBalance()
}

/** Blank is valid (no minimum balance). Otherwise an integer from 0 to 999,999,999; commas are ignored. */
internal fun parseMinimumBalance(text: String): ParsedMinimumBalance {
    val cleaned = text.trim().replace(",", "")
    if (cleaned.isEmpty()) return ParsedMinimumBalance.Value(null)
    if (!integerPattern.matches(cleaned)) return ParsedMinimumBalance.Error(AddAccountError.MinimumBalanceNotInteger)
    val amount = cleaned.toLongOrNull() ?: return ParsedMinimumBalance.Error(AddAccountError.MinimumBalanceOutOfRange)
    if (amount !in 0..Amounts.MAX_INPUT) return ParsedMinimumBalance.Error(AddAccountError.MinimumBalanceOutOfRange)
    return ParsedMinimumBalance.Value(amount)
}

private fun rateError(text: String): AddAccountError? = try {
    InterestRate.parse(text)
    null
} catch (e: DomainException) {
    if (e.error == DomainError.RateTooManyDecimals) AddAccountError.RateTooManyDecimals else AddAccountError.RateOutOfRange
}
