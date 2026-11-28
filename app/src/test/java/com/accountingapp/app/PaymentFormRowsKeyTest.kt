package com.accountingapp.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What stays with a row of the payment form when an earlier row appears or goes away. The error box of a failed options read is the first
 * row; it goes away at the tap on 重試, and the amount, date, account, and note fields (their focus and their keyboard) must stay as they
 * are. Runs through the Compose runtime.
 */
class PaymentFormRowsKeyTest {
    private val withoutError = listOf(PaymentFormRow.Card, PaymentFormRow.Amount, PaymentFormRow.Date, PaymentFormRow.Account, PaymentFormRow.Note)
    private val withError = listOf(PaymentFormRow.OptionsError) + withoutError

    /** The composition number that each row got at its last draw: a row that keeps its state keeps its number. */
    private fun numbersAfter(start: List<PaymentFormRow>, edits: List<List<PaymentFormRow>>): Map<PaymentFormRow, Int> {
        var rows by mutableStateOf(start)
        var created = 0
        val numbers = mutableMapOf<PaymentFormRow, Int>()

        withComposition(
            draw = {
                PaymentFormRowsKeyed(rows) { row ->
                    val number = remember { created++ }
                    numbers[row] = number
                }
            },
        ) { nextFrame ->
            edits.forEach { rows = it; nextFrame() }
        }
        return numbers
    }

    @Test
    fun theFieldsKeepTheirStateWhenTheErrorBoxOfTheOptionsReadGoesAway() {
        val numbers = numbersAfter(start = withError, edits = listOf(withoutError))

        // Numbers 0 to 5 follow the order of the first draw; every row of the second draw keeps its own number.
        assertEquals(
            withError.indices.associateBy { withError[it] }.filterKeys { it != PaymentFormRow.OptionsError },
            numbers.filterKeys { it != PaymentFormRow.OptionsError },
        )
    }

    @Test
    fun theFieldsKeepTheirStateWhenTheErrorBoxOfTheOptionsReadAppears() {
        val numbers = numbersAfter(start = withoutError, edits = listOf(withError))

        assertEquals(0, numbers.getValue(PaymentFormRow.Card))
        assertEquals(1, numbers.getValue(PaymentFormRow.Amount))
        assertEquals(3, numbers.getValue(PaymentFormRow.Account))
        assertEquals(4, numbers.getValue(PaymentFormRow.Note))
        assertEquals(5, numbers.getValue(PaymentFormRow.OptionsError))
    }
}
