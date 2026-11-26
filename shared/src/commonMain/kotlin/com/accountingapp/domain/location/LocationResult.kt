package com.accountingapp.domain.location

/** The result of one request for the current position. The store list and the store form map each kind to its message. */
sealed interface LocationResult {
    data class Position(val point: GeoPoint) : LocationResult

    /** The phone does not allow the app to use the position. */
    data object PermissionDenied : LocationResult

    /** No position: the phone cannot give one, or none came within [LocationRequest.TIMEOUT_MILLIS]. */
    data object NotAvailable : LocationResult
}

object LocationRequest {
    /** Counted from the answer to the system permission question; when no question is needed, from the request. */
    const val TIMEOUT_MILLIS = 10_000L
}

/** The platform gives the current position. The wait for the answer to a permission question is not part of the timeout. */
interface LocationSource {
    suspend fun currentPosition(): LocationResult
}
