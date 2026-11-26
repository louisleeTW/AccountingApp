package com.accountingapp.domain.store

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.location.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The two sort orders of 商店.md 排序規則. */
class StoreOrderingTest {
    private val here = GeoPoint(25.0000, 121.5000)

    private fun store(name: String, latitude: Double? = null) =
        Store(id = "store-$name", name = name, location = latitude?.let { GeoPoint(it, 121.5000) })

    private fun entry(name: String, lastUsed: CalendarDate? = null, latitude: Double? = null) =
        StoreEntry(store(name, latitude), lastUsed)

    /** The latitude that is `meters` north of `here` on the same meridian (one degree of latitude is 111,194.9266 m). */
    private fun latitudeAtMeters(meters: Double) = here.latitude + meters / METERS_PER_DEGREE

    private fun names(entries: List<StoreEntry>) = entries.map { it.store.name }

    private val day18 = CalendarDate(2026, 11, 18)
    private val day10 = CalendarDate(2026, 11, 10)

    @Test
    fun defaultOrderPutsTheLaterLastUseDateFirst() {
        val result = StoreOrdering.default(listOf(entry("甲", day10), entry("乙", day18)))

        assertEquals(listOf("乙", "甲"), names(result))
    }

    @Test
    fun defaultOrderSortsEqualDatesByNameAscending() {
        val result = StoreOrdering.default(listOf(entry("c", day18), entry("a", day18), entry("b", day18)))

        assertEquals(listOf("a", "b", "c"), names(result))
    }

    @Test
    fun defaultOrderPutsUnusedStoresAfterUsedStoresAndSortsThemByName() {
        val result = StoreOrdering.default(
            listOf(entry("a"), entry("z", day10), entry("b"), entry("m", day18)),
        )

        assertEquals(listOf("m", "z", "a", "b"), names(result))
    }

    @Test
    fun defaultOrderIgnoresLettersCaseWhenItSortsByName() {
        val result = StoreOrdering.default(listOf(entry("cherry"), entry("Banana"), entry("apple")))

        // By code point "Banana" would come first.
        assertEquals(listOf("apple", "Banana", "cherry"), names(result))
    }

    @Test
    fun defaultOrderGivesNoDistance() {
        val measured = StoreOrdering.byDistance(listOf(entry("甲", latitude = 25.0010)), here)
        check(measured.single().distanceMeters != null)

        val result = StoreOrdering.default(measured)

        assertNull(result.single().distanceMeters)
    }

    private val example = listOf(
        entry("戊"),
        entry("丁", latitude = 25.0100),
        entry("丙", latitude = 25.0090),
        entry("乙", latitude = 25.0089),
        entry("甲", latitude = 25.0010),
    )

    @Test
    fun distanceOrderOfTheExampleIsTheSameForAnyDefaultOrder() {
        val dates = listOf(
            listOf(null, null, null, null, null),
            listOf(day18, day10, null, day18, day10),
            listOf(day10, day10, day10, day18, day18),
            listOf(null, day18, day18, day10, null),
        )

        dates.forEach { datesOfOrder ->
            val entries = example.zip(datesOfOrder) { entry, date -> entry.copy(lastUsed = date) }

            val result = StoreOrdering.byDistance(entries, here)

            assertEquals(listOf("甲", "乙", "丙", "丁", "戊"), names(result), "dates $datesOfOrder")
        }
    }

    @Test
    fun distanceOrderGivesTheShownDistancesOfTheExample() {
        val result = StoreOrdering.byDistance(example, here)

        assertEquals(
            listOf("111 m", "990 m", "1.0 km", "1.1 km", null),
            result.map { it.distanceText },
        )
    }

    @Test
    fun aStoreWithoutALocationHasNoDistance() {
        val result = StoreOrdering.byDistance(listOf(entry("戊")), here)

        assertNull(result.single().distanceMeters)
        assertNull(result.single().distanceText)
    }

    @Test
    fun distancesThatRoundToTheSameWholeMetersFollowTheDefaultOrder() {
        // 100.4 m and 100.2 m are both 100 m. "z" is nearer but used earlier (day10); "a" is used later (day18),
        // so "a" comes first.
        val nearer = entry("z", day10, latitude = latitudeAtMeters(100.2))
        val farther = entry("a", day18, latitude = latitudeAtMeters(100.4))

        val result = StoreOrdering.byDistance(listOf(nearer, farther), here)

        assertEquals(listOf("a", "z"), names(result))
        assertEquals(listOf("100 m", "100 m"), result.map { it.distanceText })
    }

    @Test
    fun distancesThatRoundToDifferentWholeMetersFollowTheDistanceNotTheDefaultOrder() {
        val nearer = entry("z", null, latitude = latitudeAtMeters(100.4))
        val farther = entry("a", day18, latitude = latitudeAtMeters(100.6))

        val result = StoreOrdering.byDistance(listOf(farther, nearer), here)

        assertEquals(listOf("z", "a"), names(result))
        assertEquals(listOf("100 m", "101 m"), result.map { it.distanceText })
    }

    @Test
    fun aStoreOnTheOppositeSideOfTheEarthIsLastAndTheListStillShows() {
        val phone = GeoPoint(8.0, 0.0)
        val far = StoreEntry(Store(id = "store-far", name = "Far", location = GeoPoint(-8.0, 180.0)), null)
        val near = StoreEntry(Store(id = "store-near", name = "Near", location = GeoPoint(8.0, 0.001)), null)

        val result = StoreOrdering.byDistance(listOf(far, near), phone)

        assertEquals(listOf("Near", "Far"), names(result))
        assertEquals("20015.1 km", result.last().distanceText)
    }

    @Test
    fun storesWithoutALocationFollowTheStoresWithOneInTheDefaultOrder() {
        val result = StoreOrdering.byDistance(
            listOf(
                entry("b", day10),
                entry("x", day18, latitude = 25.5),
                entry("a"),
                entry("c", day18),
                entry("y", day10, latitude = 25.4),
            ),
            here,
        )

        assertEquals(listOf("y", "x", "c", "b", "a"), names(result))
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_194.9266
    }
}
