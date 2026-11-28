package com.accountingapp.domain.store

import com.accountingapp.domain.location.Distance
import com.accountingapp.domain.location.GeoPoint

/** The two sort orders of stores (商店.md 排序規則). The store list and the store options of a record share them. */
object StoreOrdering {
    /** Last use date descending, then name ascending; a store that no record uses comes after the used stores. */
    private val defaultComparator: Comparator<StoreEntry> = Comparator { a, b ->
        val byDate = when {
            a.lastUsed == null && b.lastUsed == null -> 0
            a.lastUsed == null -> 1
            b.lastUsed == null -> -1
            else -> b.lastUsed.compareTo(a.lastUsed)
        }
        if (byDate != 0) byDate else compareNames(a.store.name, b.store.name)
    }

    /** Name ascending, letters without case first; the store options and the past items of a store use it. */
    internal fun compareNames(a: String, b: String): Int {
        val byLetters = a.lowercase().compareTo(b.lowercase())
        return if (byLetters != 0) byLetters else a.compareTo(b)
    }

    fun default(entries: List<StoreEntry>): List<StoreEntry> =
        entries.map { it.copy(distanceMeters = null) }.sortedWith(defaultComparator)

    /**
     * Stores with a location by distance ascending; equal whole meters follow the default order. Stores without a
     * location come after them in the default order and have no distance.
     */
    fun byDistance(entries: List<StoreEntry>, here: GeoPoint): List<StoreEntry> {
        val measured = entries.map { entry ->
            entry.copy(distanceMeters = entry.store.location?.let { Distance.meters(here, it) })
        }
        val (located, unlocated) = measured.partition { it.distanceMeters != null }
        val nearestFirst = located.sortedWith(
            compareBy<StoreEntry> { Distance.roundedMeters(it.distanceMeters!!) }.then(defaultComparator),
        )
        return nearestFirst + unlocated.sortedWith(defaultComparator)
    }
}
