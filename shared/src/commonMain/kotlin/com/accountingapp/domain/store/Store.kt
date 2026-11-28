package com.accountingapp.domain.store

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.location.Distance
import com.accountingapp.domain.location.GeoPoint

/** A store cannot be deleted. A disabled store can be edited and enabled again. */
data class Store(
    val id: String,
    val name: String,
    /** Set only from the current position of the phone; null when the user has not set it or cleared it. */
    val location: GeoPoint? = null,
    val note: String = "",
    val enabled: Boolean = true,
)

/** The values that the user enters to add or edit a store. */
data class StoreDraft(
    val name: String,
    val location: GeoPoint? = null,
    val note: String = "",
)

/** One row of a sorted store list. */
data class StoreEntry(
    val store: Store,
    /** The latest date of the records that use the store; null when no record uses it. */
    val lastUsed: CalendarDate?,
    /** Straight distance to the current position, in meters; set only by the order by distance, and only for a store with a location. */
    val distanceMeters: Double? = null,
) {
    val distanceText: String? get() = distanceMeters?.let(Distance::text)
}
