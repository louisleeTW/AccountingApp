package com.accountingapp.domain.store

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionType
import kotlin.math.PI
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Both orders stay complete and correct for 1,100 stores and 5,000 records; an independent simple sort is the reference. */
class StoreLargeDataTest {
    private val here = GeoPoint(25.0000, 121.5000)

    private class Data(val service: StoreService, val names: List<String>, val lastUsed: Map<String, Int?>, val latitudes: Map<String, Double?>)

    /** A date key that sorts like the date, so that the reference sort needs no date class. */
    private fun key(date: CalendarDate) = date.year * 10_000 + date.month * 100 + date.day

    private fun build(): Data {
        val stores = InMemoryStoreRepository()
        val records = InMemoryTransactionRepository()
        val service = StoreService(stores, records)
        val latitudes = mutableMapOf<String, Double?>()
        val lastUsed = mutableMapOf<String, Int?>()
        for (number in 1..1_000) {
            // The name order of two stores is not their creation order (37 and 1000 have no common factor).
            val name = "Shop " + ((number * 37) % 1_000).toString().padStart(4, '0')
            // Two located stores share one latitude, so they have the same distance; the default order decides between them.
            val latitude = if (number % 2 == 1) 25.0000 + 0.0001 * ((number + 3) / 4) else null
            val store = service.add(StoreDraft(name, latitude?.let { GeoPoint(it, 121.5000) }))
            latitudes[store.id] = latitude
            var latest: Int? = null
            for (j in 0 until 5) {
                val k = (number * 7 + j * 131) % 336
                val date = CalendarDate(2026, 1 + k % 12, 1 + (k / 12) % 28)
                records.save(
                    Transaction(
                        id = "record-$number-$j", type = TransactionType.EXPENSE, date = date, amount = 100,
                        accountId = "account-1", categoryId = "category-1", createdOrder = number * 10L + j, storeId = store.id,
                    ),
                )
                latest = maxOf(latest ?: 0, key(date))
            }
            lastUsed[store.id] = latest
        }
        for (number in 1..100) {
            val store = service.add(StoreDraft("Unused " + ((number * 37) % 100).toString().padStart(3, '0')))
            latitudes[store.id] = null
            lastUsed[store.id] = null
        }
        return Data(service, stores.getAll().map { it.id }, lastUsed, latitudes)
    }

    /** The default order by the rule, written as one plain sort: used stores by date descending, then name; unused after. */
    private fun referenceDefault(data: Data): List<String> {
        val name = { id: String -> data.service.get(id)!!.name }
        val used = data.names.filter { data.lastUsed[it] != null }.sortedWith(compareBy<String>({ -data.lastUsed[it]!! }, name))
        val unused = data.names.filter { data.lastUsed[it] == null }.sortedBy(name)
        return used + unused
    }

    /** Whole meters along the meridian: the haversine distance of two points on one meridian is the arc length. */
    private fun wholeMeters(latitude: Double): Long = (6_371_000.0 * (latitude - here.latitude) * PI / 180.0).roundToLong()

    private fun referenceDistance(data: Data): List<String> {
        val defaultRank = referenceDefault(data).withIndex().associate { (index, id) -> id to index }
        val located = data.names.filter { data.latitudes[it] != null }
            .sortedWith(compareBy<String>({ wholeMeters(data.latitudes[it]!!) }, { defaultRank[it]!! }))
        val unlocated = data.names.filter { data.latitudes[it] == null }.sortedBy { defaultRank[it]!! }
        return located + unlocated
    }

    @Test
    fun theDefaultOrderListsEveryStoreOnceAndEqualsTheReferenceSort() {
        val data = build()

        val order = data.service.list().map { it.store.id }

        assertEquals(1_100, order.size)
        assertEquals(1_100, order.toSet().size)
        assertEquals(referenceDefault(data), order)
    }

    @Test
    fun theDistanceOrderListsEveryStoreOnceAndEqualsTheReferenceSort() {
        val data = build()

        val order = data.service.listByDistance(here).map { it.store.id }

        assertEquals(1_100, order.size)
        assertEquals(1_100, order.toSet().size)
        assertEquals(referenceDistance(data), order)
    }

    @Test
    fun theReferenceSortsAreNotTheOrderOfCreationSoTheComparisonCanFail() {
        val data = build()

        assertNotEquals(data.names, referenceDefault(data))
        assertNotEquals(data.names, referenceDistance(data))
    }
}
