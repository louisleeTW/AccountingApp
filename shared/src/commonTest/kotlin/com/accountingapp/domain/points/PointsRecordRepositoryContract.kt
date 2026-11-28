package com.accountingapp.domain.points

import com.accountingapp.domain.CalendarDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The contract that every [PointsRecordRepository] passes: the in-memory one and the SQLDelight one. */
abstract class PointsRecordRepositoryContract {
    abstract fun repository(): PointsRecordRepository

    private fun record(
        id: String,
        accountId: String = "account-1",
        type: PointsRecordType = PointsRecordType.INCREASE,
        points: Long = 10,
        origin: PointsRecordOrigin = PointsRecordOrigin.MANUAL,
        note: String = "",
    ) = PointsRecord(
        id = id,
        accountId = accountId,
        type = type,
        points = points,
        date = CalendarDate(2026, 11, 28),
        note = note,
        origin = origin,
        savedAt = 1_764_000_000_000,
        createdOrder = 7,
    )

    @Test
    fun aSavedRecordIsReadBackWithEveryField() {
        val repository = repository()
        val saved = PointsRecord(
            id = "points-record-1",
            accountId = "account-3",
            type = PointsRecordType.DECREASE,
            points = 999_999_999,
            date = CalendarDate(2099, 2, 28),
            note = "兌換 \"禮券\"\n第二行",
            origin = PointsRecordOrigin.MANUAL,
            savedAt = 1_764_000_123_456,
            createdOrder = 42,
        )

        repository.save(saved)

        assertEquals(saved, repository.get("points-record-1"))
    }

    @Test
    fun theOriginOfACardRewardIsKept() {
        val repository = repository()
        repository.save(record("a", origin = PointsRecordOrigin.CARD_REWARD, note = "信用卡回饋"))

        assertEquals(PointsRecordOrigin.CARD_REWARD, repository.get("a")!!.origin)
        assertEquals(PointsRecordOrigin.MANUAL, record("b").origin)
    }

    @Test
    fun aMissingIdGivesNull() {
        assertNull(repository().get("nothing"))
        assertTrue(repository().getAll().isEmpty())
    }

    @Test
    fun savingAnExistingIdReplacesTheRecordAndKeepsItsPlaceInTheList() {
        val repository = repository()
        repository.save(record("a", points = 1))
        repository.save(record("b", points = 2))

        repository.save(record("a", points = 9, note = "改"))

        assertEquals(listOf("a", "b"), repository.getAll().map { it.id })
        assertEquals(9L, repository.get("a")!!.points)
        assertEquals("改", repository.get("a")!!.note)
    }

    @Test
    fun theRecordsOfOneAccountAreSeparatedFromTheOthers() {
        val repository = repository()
        repository.save(record("a", accountId = "account-1"))
        repository.save(record("b", accountId = "account-2"))
        repository.save(record("c", accountId = "account-1"))

        assertEquals(listOf("a", "c"), repository.getOf("account-1").map { it.id })
        assertEquals(listOf("b"), repository.getOf("account-2").map { it.id })
        assertTrue(repository.getOf("account-3").isEmpty())
    }

    @Test
    fun aDeletedRecordIsGoneAndTheOthersStay() {
        val repository = repository()
        repository.save(record("a"))
        repository.save(record("b"))

        repository.delete("a")

        assertNull(repository.get("a"))
        assertEquals(listOf("b"), repository.getAll().map { it.id })
    }

    @Test
    fun deletingAMissingIdChangesNothing() {
        val repository = repository()
        repository.save(record("a"))

        repository.delete("nothing")

        assertEquals(listOf("a"), repository.getAll().map { it.id })
    }
}
