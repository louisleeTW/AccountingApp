package com.accountingapp.presentation

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.money.AmountLimits
import com.accountingapp.domain.money.AmountParse
import com.accountingapp.domain.money.AmountProblem
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.money.signedAmountTextPattern
import com.accountingapp.domain.money.parseAmount

internal const val AMOUNT_NOT_INTEGER_MESSAGE = "金額須為大於 0 的整數。"
internal const val AMOUNT_TOO_LARGE_MESSAGE = "金額不可超過 999,999,999。"

/** The amount that the user typed: spaces around it and thousands commas are ignored. Null when it is not a number. */
internal fun parseAmountText(text: String): Long? = text.trim().replace(",", "").toLongOrNull()

/**
 * The message of an amount text that cannot be saved, or null when it is a whole number from 1 to
 * [Amounts.MAX_INPUT]. An empty text gets [emptyMessage].
 */
internal fun amountTextError(text: String, emptyMessage: String = AMOUNT_NOT_INTEGER_MESSAGE): String? {
    val digits = text.trim().replace(",", "")
    if (digits.isEmpty()) return emptyMessage
    if (!digits.all { it in '0'..'9' }) return AMOUNT_NOT_INTEGER_MESSAGE
    val value = digits.toLongOrNull()
    return when {
        value == null || value > Amounts.MAX_INPUT -> AMOUNT_TOO_LARGE_MESSAGE
        value < 1 -> AMOUNT_NOT_INTEGER_MESSAGE
        else -> null
    }
}

// Stage-3 amount fields of the record form: the rules depend on the currency of the account.

/** The result of checking the text of one amount field: the exact amount, or the message of its field. */
internal sealed interface AmountCheck {
    /** [minor] is in the smallest unit of the currency of the account. */
    data class Valid(val minor: Long) : AmountCheck

    data class Invalid(val message: String) : AmountCheck
}

private const val INTEGER_LIMIT_TEXT = "999,999,999"
private const val DECIMAL_LIMIT_TEXT = "999,999,999.99"
internal const val WHOLE_DIGITS_LIMIT = 9

/** `金額須為大於 0 的整數。` for an integer currency, `金額須為大於 0 的數字，最多 2 位小數。` for the others. */
internal fun amountFormatMessage(subject: String, currency: Currency): String =
    if (currency.isInteger) "${subject}須為大於 0 的整數。" else "${subject}須為大於 0 的數字，最多 2 位小數。"

/** `金額不可超過 999,999,999。` for an integer currency, `...999,999,999.99。` for the others. */
internal fun amountTooLargeMessage(subject: String, currency: Currency): String =
    "${subject}不可超過 ${if (currency.isInteger) INTEGER_LIMIT_TEXT else DECIMAL_LIMIT_TEXT}。"

/**
 * Checks the amount [text] of the field named [subject] (金額 or 轉入金額) for an account of [currency]. An empty text
 * gets [emptyMessage]. The format is checked before the range. With no account ([currency] null) the decimal places
 * are not checked, and the messages are those of TWD.
 */
internal fun checkAmountText(text: String, currency: Currency?, subject: String, emptyMessage: String): AmountCheck {
    val cleaned = text.trim().replace(",", "")
    if (cleaned.isEmpty()) return AmountCheck.Invalid(emptyMessage)
    if (currency == null) return checkWithoutAccount(cleaned, subject)
    return when (val parsed = parseAmount(text, currency, min = Long.MIN_VALUE, max = Long.MAX_VALUE)) {
        AmountParse.Blank -> AmountCheck.Invalid(emptyMessage)
        is AmountParse.Invalid -> AmountCheck.Invalid(
            // A whole part that does not fit in a Long is too large, unless the text is negative.
            if (parsed.problem == AmountProblem.OutOfRange && !cleaned.startsWith("-")) amountTooLargeMessage(subject, currency)
            else amountFormatMessage(subject, currency),
        )
        is AmountParse.Value -> when {
            parsed.minor < 1 -> AmountCheck.Invalid(amountFormatMessage(subject, currency))
            parsed.minor > AmountLimits.maxInput(currency) -> AmountCheck.Invalid(amountTooLargeMessage(subject, currency))
            else -> AmountCheck.Valid(parsed.minor)
        }
    }
}

/** No account is chosen, so the currency is unknown: a positive number below 1,000,000,000 passes, with any decimals. */
private fun checkWithoutAccount(cleaned: String, subject: String): AmountCheck {
    val formatMessage = amountFormatMessage(subject, Currency.TWD)
    val match = signedAmountTextPattern.matchEntire(cleaned) ?: return AmountCheck.Invalid(formatMessage)
    val (sign, whole, fraction) = match.destructured
    if (whole.isEmpty() && fraction.isEmpty()) return AmountCheck.Invalid(formatMessage)
    val wholeDigits = whole.trimStart('0')
    val positive = sign.isEmpty() && (wholeDigits.isNotEmpty() || fraction.any { it != '0' })
    return when {
        !positive -> AmountCheck.Invalid(formatMessage)
        wholeDigits.length > WHOLE_DIGITS_LIMIT -> AmountCheck.Invalid(amountTooLargeMessage(subject, Currency.TWD))
        else -> AmountCheck.Valid(0)
    }
}

internal const val RATE_REQUIRED_MESSAGE = "請輸入匯率。"
internal const val RATE_INVALID_MESSAGE = "匯率須為大於 0 的數字，最多 6 位小數。"
internal const val RATE_TOO_LARGE_MESSAGE = "匯率不可大於 9,999.999999。"

/** The result of checking the text of the rate field. */
internal sealed interface RateCheck {
    data class Valid(val rate: ExchangeRate) : RateCheck

    data class Invalid(val message: String) : RateCheck
}

/**
 * An empty text is [RATE_REQUIRED_MESSAGE]; a text that is above 9,999.999999 (and has at most 6 decimals) is
 * [RATE_TOO_LARGE_MESSAGE]; a text that is no number above 0 or has more than 6 decimals is [RATE_INVALID_MESSAGE].
 */
internal fun checkRateText(text: String): RateCheck {
    if (text.isBlank()) return RateCheck.Invalid(RATE_REQUIRED_MESSAGE)
    return try {
        RateCheck.Valid(ExchangeRate.parse(text))
    } catch (e: DomainException) {
        RateCheck.Invalid(if (e.error == DomainError.ExchangeRateTooLarge) RATE_TOO_LARGE_MESSAGE else RATE_INVALID_MESSAGE)
    }
}
