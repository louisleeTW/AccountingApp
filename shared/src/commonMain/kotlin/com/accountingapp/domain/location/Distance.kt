package com.accountingapp.domain.location

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** The straight distance between two points (商店.md 排序規則): great circle (haversine), earth radius 6,371,000 m. */
object Distance {
    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val DEGREES_TO_RADIANS = 3.141592653589793 / 180.0

    fun meters(from: GeoPoint, to: GeoPoint): Double {
        val fromLatitude = from.latitude * DEGREES_TO_RADIANS
        val toLatitude = to.latitude * DEGREES_TO_RADIANS
        val deltaLatitude = toLatitude - fromLatitude
        val deltaLongitude = (to.longitude - from.longitude) * DEGREES_TO_RADIANS
        val sinLatitude = sin(deltaLatitude / 2)
        val sinLongitude = sin(deltaLongitude / 2)
        // Rounding can push `a` of two opposite points slightly past 1.0, and `sqrt(1 - a)` would be NaN.
        val a = (sinLatitude * sinLatitude + cos(fromLatitude) * cos(toLatitude) * sinLongitude * sinLongitude)
            .coerceIn(0.0, 1.0)
        return EARTH_RADIUS_METERS * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Whole meters, half up. Two distances with the same value count as equal when stores are sorted. */
    fun roundedMeters(meters: Double): Long = meters.roundToLong()

    /** Below 1000 m `* m`; from 1000 m `* km` with one decimal of the rounded meters (999.6 m gives `1.0 km`). */
    fun text(meters: Double): String {
        val whole = roundedMeters(meters)
        if (whole < 1000) return "$whole m"
        val tenthsOfKilometers = (whole + 50) / 100
        return "${tenthsOfKilometers / 10}.${tenthsOfKilometers % 10} km"
    }
}
