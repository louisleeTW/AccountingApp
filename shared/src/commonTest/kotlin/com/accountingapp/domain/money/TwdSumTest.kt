package com.accountingapp.domain.money

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TwdSumTest {
    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException> { block() }.error

    @Test
    fun aSumOfValuesThatFitIsTheExactSum() {
        assertEquals(0L, TwdSum.of(emptyList()))
        assertEquals(Long.MAX_VALUE, TwdSum.of(listOf(Long.MAX_VALUE - 5, 5)))
        assertEquals(Long.MIN_VALUE, TwdSum.of(listOf(Long.MIN_VALUE + 5, -5)))
        assertEquals(-1L, TwdSum.of(listOf(Long.MAX_VALUE, Long.MIN_VALUE)))
    }

    @Test
    fun aPartialSumThatPassesTheLowerLimitIsAnErrorEvenWhenTheFinalSumFits() {
        assertEquals(DomainError.TwdValueOutOfRange, errorOf { TwdSum.of(listOf(Long.MIN_VALUE, -1, 2)) })
    }

    @Test
    fun aSumAboveTheUpperLimitIsAnErrorOfRange() {
        assertEquals(DomainError.TwdValueOutOfRange, errorOf { TwdSum.of(listOf(Long.MAX_VALUE, 1)) })
    }

    @Test
    fun addGivesTheSumOfTwoValuesAndRefusesEachOverflow() {
        assertEquals(7L, TwdSum.add(3, 4))
        assertEquals(Long.MIN_VALUE, TwdSum.add(0, Long.MIN_VALUE))
        assertEquals(-1L, TwdSum.add(Long.MAX_VALUE, Long.MIN_VALUE))
        assertEquals(DomainError.TwdValueOutOfRange, errorOf { TwdSum.add(Long.MAX_VALUE, 1) })
        assertEquals(DomainError.TwdValueOutOfRange, errorOf { TwdSum.add(Long.MIN_VALUE, -1) })
        assertEquals(DomainError.TwdValueOutOfRange, errorOf { TwdSum.add(-1, Long.MIN_VALUE) })
    }
}
