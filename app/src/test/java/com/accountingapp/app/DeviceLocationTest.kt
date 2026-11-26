package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The decisions of the device position source that need no Android service (商店.md 位置). */
class DeviceLocationTest {
    private val allEnabled: (String) -> Boolean = { true }

    @Test
    fun thePermissionIsGrantedWithTheExactOrTheApproximateLocation() {
        assertTrue(locationPermissionGranted(fine = true, coarse = true))
        assertTrue(locationPermissionGranted(fine = true, coarse = false))
        assertTrue(locationPermissionGranted(fine = false, coarse = true))
    }

    @Test
    fun theLocationIsNotAllowedWithNeitherPermission() {
        assertFalse(locationPermissionGranted(fine = false, coarse = false))
    }

    @Test
    fun withoutAnyPermissionNoProviderIsChosen() {
        assertNull(chooseLocationProvider(sdk = 34, fine = false, coarse = false, enabled = allEnabled))
    }

    @Test
    fun theFusedProviderComesFirstFromAndroid12() {
        assertEquals("fused", chooseLocationProvider(sdk = 31, fine = true, coarse = true, enabled = allEnabled))
        assertEquals("fused", chooseLocationProvider(sdk = 34, fine = false, coarse = true, enabled = allEnabled))
    }

    @Test
    fun beforeAndroid12TheNetworkProviderComesFirstBecauseItAnswersFast() {
        assertEquals("network", chooseLocationProvider(sdk = 30, fine = true, coarse = true, enabled = allEnabled))
        assertEquals("network", chooseLocationProvider(sdk = 26, fine = false, coarse = true, enabled = allEnabled))
    }

    @Test
    fun theSatelliteProviderNeedsTheExactLocation() {
        val onlyGps: (String) -> Boolean = { it == "gps" }

        assertEquals("gps", chooseLocationProvider(sdk = 30, fine = true, coarse = true, enabled = onlyGps))
        assertNull(chooseLocationProvider(sdk = 30, fine = false, coarse = true, enabled = onlyGps))
    }

    @Test
    fun aProviderThatIsSwitchedOffIsSkipped() {
        val noFused: (String) -> Boolean = { it != "fused" }
        val gpsOnly: (String) -> Boolean = { it == "gps" }

        assertEquals("network", chooseLocationProvider(sdk = 33, fine = true, coarse = true, enabled = noFused))
        assertEquals("gps", chooseLocationProvider(sdk = 33, fine = true, coarse = true, enabled = gpsOnly))
    }

    @Test
    fun withTheLocationServiceOffNoProviderIsChosen() {
        assertNull(chooseLocationProvider(sdk = 34, fine = true, coarse = true, enabled = { false }))
    }
}
