package com.accountingapp.app

import android.location.Location
import android.location.LocationListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The decisions of the device position source that need no Android service (商店.md 位置). */
class DeviceLocationTest {
    /** A wait that never ends (a mutated listener) fails the test instead of hanging it. */
    private companion object {
        const val WAIT_LIMIT_MS = 2000L
    }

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

    // --- the one-time wait for a position: the listener of the system is removed on every path that ends it ---

    @Test
    fun aPositionThatArrivesEndsTheWaitAndRemovesTheListenerOnce() = runBlocking {
        var removed = 0

        val position = awaitOneDelivery<String>(register = { deliver -> deliver("fix") }, unregister = { removed++ })

        assertEquals("fix", position)
        assertEquals(1, removed)
    }

    @Test
    fun aProviderThatIsSwitchedOffEndsTheWaitWithNoPositionAndRemovesTheListener() = runBlocking {
        var removed = 0

        val position = awaitOneDelivery<String>(register = { deliver -> deliver(null) }, unregister = { removed++ })

        assertNull(position)
        assertEquals(1, removed)
    }

    @Test
    fun aCancelWhileWaitingRemovesTheListener() = runBlocking {
        var removed = 0
        var registered = false
        val waiting = launch {
            awaitOneDelivery<String>(register = { registered = true }, unregister = { removed++ })
        }
        yield()
        assertTrue(registered)
        assertEquals(0, removed)

        waiting.cancelAndJoin()

        assertEquals(1, removed)
    }

    @Test
    fun theFirstDeliveryWinsAndALaterOneChangesNothing() = runBlocking {
        var deliverLater: (String?) -> Unit = {}

        val position = awaitOneDelivery<String>(
            register = { deliver -> deliver("first"); deliverLater = deliver },
            unregister = {},
        )
        deliverLater("second")

        assertEquals("first", position)
    }

    @Test
    fun theListenerStaysRegisteredWhileTheWaitRunsAndIsRemovedWhenItEnds() = runBlocking {
        var registered = false
        var deliverLater: (String?) -> Unit = {}

        val waiting = async(Dispatchers.Unconfined) {
            awaitOneDelivery<String>(
                register = { deliver -> registered = true; deliverLater = deliver },
                unregister = { registered = false },
            )
        }

        assertTrue(registered)
        assertFalse(waiting.isCompleted)

        deliverLater("fix")

        assertEquals("fix", withTimeout(WAIT_LIMIT_MS) { waiting.await() })
        assertFalse(registered)
    }

    // --- the listener of the system (before Android 11): the real listener and the real start and end of the wait ---

    @Test
    fun theListenerHandsOverThePositionThatTheSystemGives() {
        val delivered = mutableListOf<Location?>()
        val fix = Location("network")

        OneShotListener { delivered += it }.onLocationChanged(fix)

        // The Location of the JVM stub has no equals: the same object is compared.
        assertEquals(1, delivered.size)
        assertSame(fix, delivered.single())
    }

    @Test
    fun theListenerEndsTheWaitWithNoPositionWhenTheProviderIsSwitchedOff() {
        val delivered = mutableListOf<Location?>()

        OneShotListener { delivered += it }.onProviderDisabled("network")

        assertEquals(listOf<Location?>(null), delivered)
    }

    @Test
    fun theListenerDoesNothingWhenAProviderIsSwitchedOn() {
        val delivered = mutableListOf<Location?>()

        OneShotListener { delivered += it }.onProviderEnabled("network")

        assertEquals(emptyList(), delivered)
    }

    @Test
    fun aPositionThatTheListenerGetsEndsTheWaitAndRemovesTheSameListener() = runBlocking {
        val fix = Location("network")
        val requested = mutableListOf<LocationListener>()
        val removed = mutableListOf<LocationListener>()

        val position = withTimeout(WAIT_LIMIT_MS) {
            awaitLegacyFix(
                request = { listener -> requested += listener; listener.onLocationChanged(fix) },
                remove = { removed += it },
            )
        }

        assertSame(fix, position)
        assertEquals(1, requested.size)
        assertEquals(1, removed.size)
        assertSame(requested.single(), removed.single())
    }

    @Test
    fun aProviderSwitchedOffWhileWaitingEndsTheWaitWithNoPositionAndRemovesTheListener() = runBlocking {
        val removed = mutableListOf<LocationListener>()
        val requested = mutableListOf<LocationListener>()

        val position = withTimeout(WAIT_LIMIT_MS) {
            awaitLegacyFix(
                request = { listener -> requested += listener; listener.onProviderDisabled("network") },
                remove = { removed += it },
            )
        }

        assertNull(position)
        assertSame(requested.single(), removed.single())
    }

    @Test
    fun aWaitThatRunsOutOfTimeRemovesTheListener() = runBlocking {
        val requested = mutableListOf<LocationListener>()
        val removed = mutableListOf<LocationListener>()

        val position = withTimeoutOrNull(50) {
            awaitLegacyFix(request = { requested += it }, remove = { removed += it })
        }

        assertNull(position)
        assertEquals(1, requested.size)
        assertSame(requested.single(), removed.single())
    }

    @Test
    fun aCancelWhileTheListenerWaitsRemovesTheListener() = runBlocking {
        val requested = mutableListOf<LocationListener>()
        val removed = mutableListOf<LocationListener>()
        val waiting = launch { awaitLegacyFix(request = { requested += it }, remove = { removed += it }) }
        yield()
        assertEquals(1, requested.size)
        assertEquals(0, removed.size)

        waiting.cancelAndJoin()

        assertSame(requested.single(), removed.single())
    }

    @Test
    fun aSecondDeliveryOfTheListenerChangesNothing() = runBlocking {
        val first = Location("network")
        val second = Location("gps")

        val position = withTimeout(WAIT_LIMIT_MS) {
            awaitLegacyFix(
                request = { listener -> listener.onLocationChanged(first); listener.onLocationChanged(second); listener.onProviderDisabled("network") },
                remove = {},
            )
        }

        assertSame(first, position)
    }
}
