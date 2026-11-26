@file:OptIn(ExperimentalCoroutinesApi::class)

package com.accountingapp.domain.location

import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The result kinds of a location request and its 10 second limit, with a fake source and the virtual time of `runTest`. */
class LocationRequestTest {
    private val taipei = GeoPoint(25.033964, 121.564468)

    /** A source that follows a script: the permission answer after [permissionDelay], the position after [positionDelay]. */
    private class FakeSource(
        private val permission: Boolean = true,
        private val permissionDelay: Long = 0,
        private val position: GeoPoint? = null,
        private val positionDelay: Long = 0,
        private val never: Boolean = false,
        private val failure: Exception? = null,
    ) : LocationSource {
        var positionAsked = false

        override suspend fun permissionGranted(): Boolean {
            delay(permissionDelay)
            failure?.let { throw it }
            return permission
        }

        override suspend fun positionOrNull(): GeoPoint? {
            positionAsked = true
            if (never) awaitCancellation()
            delay(positionDelay)
            return position
        }
    }

    @Test
    fun theTimeLimitIsTenSeconds() {
        assertEquals(10_000L, LocationRequest.TIMEOUT_MILLIS)
    }

    @Test
    fun aPositionThatComesAfterTwoSecondsGivesThePositionKind() = runTest {
        val result = LocationRequest.request(FakeSource(position = taipei, positionDelay = 2_000))

        assertEquals(LocationResult.Position(taipei), result)
        assertEquals(2_000, currentTime)
    }

    @Test
    fun thePositionOfARequestCanBeSavedAsTheLocationOfAStore() = runTest {
        val stores = StoreService(InMemoryStoreRepository(), InMemoryTransactionRepository())
        val store = stores.add(StoreDraft("Store A"))

        val result = LocationRequest.request(FakeSource(position = taipei, positionDelay = 2_000))
        val point = (result as LocationResult.Position).point
        stores.update(store.id, StoreDraft(store.name, point, store.note))

        assertEquals(taipei, stores.get(store.id)!!.location)
        assertEquals(25.033964, stores.get(store.id)!!.location!!.latitude)
        assertEquals(121.564468, stores.get(store.id)!!.location!!.longitude)
    }

    @Test
    fun aDeniedPermissionGivesThePermissionDeniedKindAndAsksNoPosition() = runTest {
        val source = FakeSource(permission = false, position = taipei)

        val result = LocationRequest.request(source)

        assertEquals(LocationResult.PermissionDenied, result)
        assertEquals(false, source.positionAsked)
    }

    @Test
    fun aSourceWithoutAPositionGivesTheNotAvailableKindAtOnce() = runTest {
        val result = LocationRequest.request(FakeSource(position = null))

        assertEquals(LocationResult.NotAvailable, result)
        assertEquals(0, currentTime)
    }

    @Test
    fun aPositionThatComesAfterNineSecondsIsAccepted() = runTest {
        val result = LocationRequest.request(FakeSource(position = taipei, positionDelay = 9_000))

        assertEquals(LocationResult.Position(taipei), result)
        assertEquals(9_000, currentTime)
    }

    @Test
    fun aPositionThatComesJustBeforeTheLimitIsAccepted() = runTest {
        val result = LocationRequest.request(FakeSource(position = taipei, positionDelay = 9_999))

        assertEquals(LocationResult.Position(taipei), result)
    }

    @Test
    fun aSourceThatNeverAnswersEndsWithNotAvailableAfterTenSeconds() = runTest {
        val request = async(start = CoroutineStart.UNDISPATCHED) { LocationRequest.request(FakeSource(never = true)) }

        testScheduler.advanceTimeBy(9_999)
        assertTrue(request.isActive, "the request still waits before 10 seconds")
        testScheduler.advanceTimeBy(2)

        assertTrue(request.isCompleted, "the request ends after 10 seconds")
        assertEquals(LocationResult.NotAvailable, request.await())
        assertEquals(10_001, currentTime)
    }

    @Test
    fun aPositionThatComesAfterTheLimitIsNotUsed() = runTest {
        val result = LocationRequest.request(FakeSource(position = taipei, positionDelay = 10_001))

        assertEquals(LocationResult.NotAvailable, result)
        assertEquals(10_000, currentTime)
    }

    @Test
    fun theWaitForThePermissionAnswerIsNotCountedInTheLimit() = runTest {
        val result = LocationRequest.request(
            FakeSource(permissionDelay = 60_000, position = taipei, positionDelay = 9_000),
        )

        assertEquals(LocationResult.Position(taipei), result)
        assertEquals(69_000, currentTime)
    }

    @Test
    fun aSourceThatFailsGivesTheNotAvailableKind() = runTest {
        val result = LocationRequest.request(FakeSource(failure = IllegalStateException("service off")))

        assertEquals(LocationResult.NotAvailable, result)
    }

    @Test
    fun aCancelledRequestGivesNoResult() = runTest {
        var result: LocationResult? = null
        val request = launch(start = CoroutineStart.UNDISPATCHED) { result = LocationRequest.request(FakeSource(never = true)) }

        request.cancelAndJoin()

        assertNull(result, "a cancelled request is not a position that is not available")
    }

    @Test
    fun aRequestCancelledDuringThePermissionQuestionGivesNoResult() = runTest {
        var result: LocationResult? = null
        val request = launch(start = CoroutineStart.UNDISPATCHED) {
            result = LocationRequest.request(FakeSource(permissionDelay = 60_000, position = taipei))
        }

        request.cancelAndJoin()

        assertNull(result)
    }

    @Test
    fun aSourceWithItsOwnTimeLimitThatEndsGivesTheNotAvailableKindWhenTheCallerIsNotCancelled() = runTest {
        val source = object : LocationSource {
            override suspend fun permissionGranted(): Boolean = true

            override suspend fun positionOrNull(): GeoPoint? = withTimeout(1_000) { awaitCancellation() }
        }

        val result = LocationRequest.request(source)

        assertEquals(LocationResult.NotAvailable, result)
        assertEquals(1_000, currentTime)
    }

    @Test
    fun aPermissionQuestionWithItsOwnTimeLimitThatEndsGivesTheNotAvailableKindWhenTheCallerIsNotCancelled() = runTest {
        val source = object : LocationSource {
            override suspend fun permissionGranted(): Boolean = withTimeout(1_000) { awaitCancellation() }

            override suspend fun positionOrNull(): GeoPoint? = taipei
        }

        val result = LocationRequest.request(source)

        assertEquals(LocationResult.NotAvailable, result)
    }

    @Test
    fun aFailedRequestChangesNoStore() = runTest {
        val stores = StoreService(InMemoryStoreRepository(), InMemoryTransactionRepository())
        val store = stores.add(StoreDraft("Store A", taipei))

        LocationRequest.request(FakeSource(permission = false))
        LocationRequest.request(FakeSource(position = null))
        LocationRequest.request(FakeSource(never = true))

        assertEquals(store, stores.get(store.id))
        assertEquals(taipei, stores.get(store.id)!!.location)
    }
}
