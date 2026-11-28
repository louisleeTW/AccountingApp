package com.accountingapp.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What stays with a row of the rule form when an earlier row appears or goes away. The failure box of 取得匯率 is the second row;
 * it goes away at the first edit of the rate, and the rate field (its focus and its keyboard) must stay as it is. Runs through the
 * Compose runtime.
 */
class RecurringFormRowsKeyTest {
    private val withError = listOf(
        RecurringFormRow.FetchError, RecurringFormRow.Type, RecurringFormRow.Amount, RecurringFormRow.Account,
        RecurringFormRow.Category, RecurringFormRow.Rate, RecurringFormRow.FetchRate, RecurringFormRow.Period,
        RecurringFormRow.StartDate, RecurringFormRow.Note,
    )
    private val withoutError = withError - RecurringFormRow.FetchError

    /** The composition number that each row got at its last draw: a row that keeps its state keeps its number. */
    private fun numbersAfter(start: List<RecurringFormRow>, edits: List<List<RecurringFormRow>>): Map<RecurringFormRow, Int> {
        var rows by mutableStateOf(start)
        var created = 0
        val numbers = mutableMapOf<RecurringFormRow, Int>()

        withComposition(
            draw = {
                RecurringFormRowsKeyed(rows) { row ->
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
    fun theRateFieldKeepsItsStateWhenTheFailureBoxOfTheRateFetchGoesAway() {
        val numbers = numbersAfter(start = withError, edits = listOf(withoutError))

        // Numbers 0 to 9 follow the order of the first draw; every row of the second draw keeps its own number.
        assertEquals(withError.indices.associateBy { withError[it] }.filterKeys { it != RecurringFormRow.FetchError }, numbers.filterKeys { it != RecurringFormRow.FetchError })
    }

    @Test
    fun theRowsAfterTheFailureBoxKeepTheirStateWhenTheBoxAppears() {
        val numbers = numbersAfter(start = withoutError, edits = listOf(withError))

        assertEquals(0, numbers.getValue(RecurringFormRow.Type))
        assertEquals(4, numbers.getValue(RecurringFormRow.Rate))
        assertEquals(5, numbers.getValue(RecurringFormRow.FetchRate))
        assertEquals(9, numbers.getValue(RecurringFormRow.FetchError))
    }

    @Test
    fun theRowsAfterTheOptionsErrorBoxKeepTheirStateWhenTheBoxGoesAway() {
        val start = listOf(RecurringFormRow.OptionsError) + withoutError
        val numbers = numbersAfter(start = start, edits = listOf(withoutError))

        assertEquals(start.indices.associateBy { start[it] }.filterKeys { it != RecurringFormRow.OptionsError }, numbers.filterKeys { it != RecurringFormRow.OptionsError })
    }
}
