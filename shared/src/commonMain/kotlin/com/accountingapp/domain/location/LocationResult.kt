package com.accountingapp.domain.location

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** The result of one request for the current position. The store list and the store form map each kind to its message. */
sealed interface LocationResult {
    data class Position(val point: GeoPoint) : LocationResult

    /** The phone does not allow the app to use the position. */
    data object PermissionDenied : LocationResult

    /** No position: the phone cannot give one, or none came within [LocationRequest.TIMEOUT_MILLIS]. */
    data object NotAvailable : LocationResult
}

/** One request for the current position, with the 10 second limit. The Android position source is platform code. */
object LocationRequest {
    /** Counted from the answer to the system permission question; when no question is needed, from the request. */
    const val TIMEOUT_MILLIS = 10_000L

    /**
     * Permission denied gives [LocationResult.PermissionDenied] and asks no position. Otherwise the position source has
     * [TIMEOUT_MILLIS] to answer; no position (the phone has none, the source fails, or the time is over) gives
     * [LocationResult.NotAvailable]. A cancelled request is cancelled and gives no result;
     * a time limit inside the source that ends while the request is not cancelled gives [LocationResult.NotAvailable].
     */
    suspend fun request(source: LocationSource): LocationResult {
        val position = try {
            if (!source.permissionGranted()) return LocationResult.PermissionDenied
            withTimeoutOrNull(TIMEOUT_MILLIS) { source.positionOrNull() }
        } catch (e: CancellationException) {
            // A time limit of the source itself is also a CancellationException; only a cancelled request is rethrown.
            currentCoroutineContext().ensureActive()
            null
        } catch (e: Exception) {
            null
        }
        return position?.let(LocationResult::Position) ?: LocationResult.NotAvailable
    }
}

/** The platform gives the permission answer and the current position. */
interface LocationSource {
    /** Asks the system permission question when it is not decided yet. The wait for the answer is not part of the timeout. */
    suspend fun permissionGranted(): Boolean

    /** The current position, once; null when the phone has none (for example the location service is off). */
    suspend fun positionOrNull(): GeoPoint?
}
