package com.accountingapp.presentation

import com.accountingapp.domain.Amounts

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
