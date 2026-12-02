package com.accountingapp.domain

import kotlin.test.Test
import kotlin.test.assertEquals

/** The text of a percent that is kept in hundredths: the rate of an account and the reward rate of a card. */
class PercentTextTest {
    @Test
    fun aWholePercentHasNoDecimalPoint() {
        assertEquals("0", percentText(0))
        assertEquals("1", percentText(100))
        assertEquals("100", percentText(10_000))
    }

    @Test
    fun aTrailingZeroOfTheDecimalsIsLeftOut() {
        assertEquals("1.5", percentText(150))
        assertEquals("0.1", percentText(10))
        assertEquals("12.3", percentText(1_230))
    }

    @Test
    fun twoDecimalsKeepTheirLeadingZero() {
        assertEquals("0.05", percentText(5))
        assertEquals("0.01", percentText(1))
        assertEquals("12.34", percentText(1_234))
        assertEquals("1.01", percentText(101))
    }
}
