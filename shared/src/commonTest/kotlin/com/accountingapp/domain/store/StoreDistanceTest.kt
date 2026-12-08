package com.accountingapp.domain.store

import com.accountingapp.domain.location.Distance
import com.accountingapp.domain.location.GeoPoint
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The great circle distance (earth radius 6,371,000 m) and its text, as 商店.md 排序規則 states them. */
class StoreDistanceTest {
    private val here = GeoPoint(25.0000, 121.5000)

    private fun metersTo(latitude: Double) = Distance.meters(here, GeoPoint(latitude, 121.5000))

    @Test
    fun exampleTableGivesTheCalculatedDistances() {
        assertWithin(111.19, metersTo(25.0010), 0.005)
        assertWithin(989.63, metersTo(25.0089), 0.005)
        assertWithin(1000.75, metersTo(25.0090), 0.005)
        assertWithin(1111.95, metersTo(25.0100), 0.005)
    }

    @Test
    fun exampleTableGivesTheShownDistances() {
        assertEquals(
            listOf("111 m", "990 m", "1.0 km", "1.1 km"),
            listOf(25.0010, 25.0089, 25.0090, 25.0100).map { Distance.text(metersTo(it)) },
        )
    }

    @Test
    fun oneDegreeOfLongitudeOnTheEquatorIsTheRadiusTimesPiOver180() {
        assertWithin(111_194.93, Distance.meters(GeoPoint(0.0, 0.0), GeoPoint(0.0, 1.0)), 0.01)
    }

    @Test
    fun distanceIsTheSameInBothDirectionsAndZeroForTheSamePoint() {
        val other = GeoPoint(24.1477, 120.6736)

        assertWithin(Distance.meters(here, other), Distance.meters(other, here), 1e-6)
        assertWithin(0.0, Distance.meters(here, here), 0.0)
    }

    @Test
    fun theShortWayAcrossTheDateLineIsUsed() {
        assertWithin(111_194.93, Distance.meters(GeoPoint(0.0, 179.5), GeoPoint(0.0, -179.5)), 0.01)
    }

    @Test
    fun oppositePointsAreHalfOfTheEquatorAway() {
        val meters = Distance.meters(GeoPoint(0.0, 0.0), GeoPoint(0.0, 180.0))

        assertTrue(abs(meters - 20_015_086.80) < 0.01, "was $meters")
        assertWithin(20_015_087.0, Distance.meters(GeoPoint(90.0, 0.0), GeoPoint(-90.0, 0.0)), 0.5)
    }

    @Test
    fun aPointWithBothLatitudeAndLongitudeDifferenceGivesTheHaversineDistance() {
        assertWithin(126_353.04, Distance.meters(here, GeoPoint(24.1477, 120.6736)), 0.01)
    }

    @Test
    fun oneDegreeOfLongitudeOnTheSixtiethParallelIsHalfAsLongAsOnTheEquator() {
        assertWithin(55_596.93, Distance.meters(GeoPoint(60.0, 0.0), GeoPoint(60.0, 1.0)), 0.01)
    }

    @Test
    fun oppositePointsThatRoundingPushesPastOneStillHaveADistance() {
        val pairs = listOf(
            GeoPoint(89.6, 180.0) to GeoPoint(-89.6, 0.0),
            GeoPoint(87.4, -58.5) to GeoPoint(-87.4, 121.5),
            GeoPoint(8.0, 0.0) to GeoPoint(-8.0, 180.0),
        )

        pairs.forEach { (from, to) ->
            val meters = Distance.meters(from, to)

            // Near opposite points one rounding step of `a` moves the result by about 0.13 m, and CPUs round differently.
            assertEquals(20_015_086.80, meters, 0.5, "$from to $to")
            assertEquals("20015.1 km", Distance.text(meters), "$from to $to")
        }
    }

    @Test
    fun belowOneThousandMetersTheTextIsWholeMeters() {
        assertEquals("0 m", Distance.text(0.0))
        assertEquals("100 m", Distance.text(100.4))
        assertEquals("100 m", Distance.text(100.2))
        assertEquals("999 m", Distance.text(999.4))
    }

    @Test
    fun aDistanceThatRoundsUpToOneThousandMetersShowsOnePointZeroKilometers() {
        assertEquals("1.0 km", Distance.text(999.5))
        assertEquals("1.0 km", Distance.text(999.6))
        assertEquals("1.0 km", Distance.text(1000.0))
    }

    @Test
    fun fromOneThousandMetersTheTextIsKilometersWithOneDecimalOfTheRoundedMeters() {
        assertEquals("1.0 km", Distance.text(1049.4))
        assertEquals("1.1 km", Distance.text(1049.6))
        assertEquals("1.1 km", Distance.text(1050.0))
        assertEquals("12.3 km", Distance.text(12_345.0))
        assertEquals("20015.1 km", Distance.text(20_015_087.0))
    }

    @Test
    fun roundedMetersAreWholeMetersRoundedHalfUp() {
        assertEquals(100L, Distance.roundedMeters(100.4))
        assertEquals(100L, Distance.roundedMeters(100.2))
        assertEquals(101L, Distance.roundedMeters(100.5))
    }

    @Test
    fun aPointOutsideTheCoordinateRangeIsRefused() {
        assertFailsWith<IllegalArgumentException> { GeoPoint(90.1, 0.0) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(-90.1, 0.0) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(0.0, 180.1) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(0.0, -180.1) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(Double.NaN, 0.0) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(0.0, Double.POSITIVE_INFINITY) }
    }

    private fun assertWithin(expected: Double, actual: Double, tolerance: Double) {
        assertTrue(abs(expected - actual) <= tolerance, "expected $expected but was $actual")
    }
}
