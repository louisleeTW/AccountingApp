package com.accountingapp.domain.card

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.errorOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 回饋率 (信用卡-新增編輯 欄位說明, D-87): a percentage above 0 and at most 100, at most 2 decimals. */
class RewardRateTest {
    @Test
    fun theSmallestRateIsZeroPointZeroOnePercentAndTheLargestIsOneHundred() {
        assertEquals(1, RewardRate.parse("0.01").hundredths)
        assertEquals(10_000, RewardRate.parse("100").hundredths)
        assertEquals(10_000, RewardRate.parse("100.00").hundredths)
    }

    @Test
    fun aRateOfOnePointFiveIsOneHundredFiftyHundredths() {
        assertEquals(150, RewardRate.parse("1.5").hundredths)
        assertEquals(125, RewardRate.parse("1.25").hundredths)
        assertEquals(50, RewardRate.parse("0.5").hundredths)
        assertEquals(1_234, RewardRate.parse("12.34").hundredths)
    }

    @Test
    fun spacesAroundTheTextAreIgnoredAndAWholePartMayBeLeftOut() {
        assertEquals(150, RewardRate.parse("  1.5 ").hundredths)
        assertEquals(50, RewardRate.parse(".5").hundredths)
        assertEquals(100, RewardRate.parse("1.").hundredths)
    }

    @Test
    fun aRateOfZeroOrBelowIsOutOfRange() {
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("0") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("0.00") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("-1") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("-0.5") })
    }

    @Test
    fun aRateAboveOneHundredIsOutOfRange() {
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("100.01") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("101") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("120") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("99999999999999999999") })
        // The integer part times 100 wraps around Int to 4 (0.04 %); only the check of the integer part refuses it.
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("42949673") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("42949673.5") })
    }

    @Test
    fun moreThanTwoDecimalsOfARateInRangeIsTooManyDecimals() {
        assertEquals(DomainError.RewardRateTooManyDecimals, errorOf { RewardRate.parse("1.255") })
        assertEquals(DomainError.RewardRateTooManyDecimals, errorOf { RewardRate.parse("0.001") })
        assertEquals(DomainError.RewardRateTooManyDecimals, errorOf { RewardRate.parse("1.500") })
        assertEquals(DomainError.RewardRateTooManyDecimals, errorOf { RewardRate.parse("100.000") })
    }

    @Test
    fun theRangeIsCheckedBeforeTheDecimals() {
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("120.555") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("0.000") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("100.001") })
    }

    @Test
    fun textThatIsNoNumberIsOutOfRange() {
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("abc") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse(".") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("1,5") })
        assertEquals(DomainError.RewardRateOutOfRange, errorOf { RewardRate.parse("1e2") })
    }

    @Test
    fun theTextOfARateDropsTrailingZerosLikeTheInterestRate() {
        assertEquals("1.5", RewardRate.parse("1.50").toString())
        assertEquals("1", RewardRate.parse("1.00").toString())
        assertEquals("0.05", RewardRate.parse("0.05").toString())
        assertEquals("12.34", RewardRate.parse("12.34").toString())
        assertEquals("100", RewardRate.parse("100").toString())
    }

    @Test
    fun twoRatesWithTheSameValueAreEqual() {
        assertEquals(RewardRate.parse("1.5"), RewardRate.parse("1.50"))
        assertEquals(RewardRate.ofHundredths(150), RewardRate.parse("1.5"))
    }

    @Test
    fun aValueOutsideOneToTenThousandHundredthsIsRefused() {
        assertFailsWith<IllegalArgumentException> { RewardRate.ofHundredths(0) }
        assertFailsWith<IllegalArgumentException> { RewardRate.ofHundredths(-1) }
        assertFailsWith<IllegalArgumentException> { RewardRate.ofHundredths(10_001) }
        assertEquals(1, RewardRate.ofHundredths(1).hundredths)
        assertEquals(10_000, RewardRate.ofHundredths(10_000).hundredths)
    }
}
