package com.accountingapp.domain.store

import com.accountingapp.domain.location.GeoPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Behavior that every [StoreRepository] implementation must have. */
abstract class StoreRepositoryContract {
    abstract fun newRepository(): StoreRepository

    private val withEverything = Store(
        id = "store-1",
        name = "全聯 信義店",
        location = GeoPoint(25.0330123456789, 121.5654321098765),
        note = "營業到 22:00",
        enabled = false,
    )
    private val bare = Store(id = "store-2", name = "市場")

    @Test
    fun missingStoreIsNull() {
        assertNull(newRepository().get("store-404"))
    }

    @Test
    fun savedStoresReadBackWithAllFieldsInTheOrderOfTheirFirstSave() {
        val repository = newRepository()

        repository.save(withEverything)
        repository.save(bare)

        assertEquals(withEverything, repository.get("store-1"))
        assertEquals(bare, repository.get("store-2"))
        assertEquals(listOf(withEverything, bare), repository.getAll())
    }

    @Test
    fun theLocationReadsBackExactly() {
        val repository = newRepository()

        repository.save(withEverything)

        val location = repository.get("store-1")!!.location!!
        assertEquals(25.0330123456789, location.latitude)
        assertEquals(121.5654321098765, location.longitude)
    }

    @Test
    fun aNewStoreIsEnabledWithoutLocationAndNote() {
        assertEquals(true, bare.enabled)
        assertNull(bare.location)
        assertEquals("", bare.note)
    }

    @Test
    fun saveWithTheSameIdReplacesTheStoreAndKeepsItsPlace() {
        val repository = newRepository()
        repository.save(withEverything)
        repository.save(bare)

        val edited = withEverything.copy(name = "全聯", location = null, note = "", enabled = true)
        repository.save(edited)

        assertEquals(edited, repository.get("store-1"))
        assertEquals(listOf(edited, bare), repository.getAll())
    }
}
