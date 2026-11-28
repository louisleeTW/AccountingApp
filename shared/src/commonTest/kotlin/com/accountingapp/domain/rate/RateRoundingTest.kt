package com.accountingapp.domain.rate

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The exponent guard of [roundedRateMicros]: an exponent beyond 1000 either way is no rate, whatever the digits are. */
class RateRoundingTest {
    @Test
    fun anExponentAboveTheUpperBoundIsNoRateEvenWhenTheValueWouldWrapToAnAcceptedNumber() {
        // Without the guard, 6 + 2147483647 wraps to a negative shift and the text reads as 0 millionths.
        assertNull(roundedRateMicros("1e2147483647"), "the largest exponent")
        assertNull(roundedRateMicros("0e2147483647"), "the largest exponent with a zero value")
        // Without the guard, a zero value gives 0 for any exponent; the bound is exactly 1000.
        assertNull(roundedRateMicros("0e1001"), "one above the upper bound")
        assertEquals(0L, roundedRateMicros("0e1000"), "the upper bound itself is read")
    }

    @Test
    fun anExponentBelowTheLowerBoundIsNoRate() {
        assertNull(roundedRateMicros("1e-1001"), "one below the lower bound with a digit")
        assertNull(roundedRateMicros("0e-1001"), "one below the lower bound with a zero value")
        assertNull(roundedRateMicros("1e-2147483648"), "the smallest exponent")
        assertEquals(0L, roundedRateMicros("0e-1000"), "the lower bound itself is read")
        assertEquals(0L, roundedRateMicros("1e-1000"), "a tiny value at the lower bound rounds to zero")
    }

    @Test
    fun aValueInsideTheBoundsKeepsItsMicros() {
        assertEquals(1_500_000L, roundedRateMicros("1.5"))
        assertEquals(15L, roundedRateMicros("1.5e-5"))
        assertEquals(1_500_000_000L, roundedRateMicros("1.5E3"))
    }
}
