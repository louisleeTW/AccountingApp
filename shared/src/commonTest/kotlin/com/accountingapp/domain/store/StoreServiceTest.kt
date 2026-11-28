package com.accountingapp.domain.store

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StoreServiceTest {
    private val records = InMemoryTransactionRepository()
    private val service = StoreService(InMemoryStoreRepository(), records)

    private fun draft(name: String, location: GeoPoint? = null, note: String = "") = StoreDraft(name, location, note)

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException> { block() }.error

    private fun record(storeId: String?, date: CalendarDate, id: String = "transaction-${records.getAll().size + 1}") {
        records.save(
            Transaction(
                id = id, type = TransactionType.EXPENSE, date = date, amount = 100, accountId = "account-1",
                categoryId = "category-1", createdOrder = records.getAll().size + 1L, storeId = storeId,
            ),
        )
    }

    @Test
    fun aNewStoreIsEnabledAndKeepsItsTrimmedNameLocationAndNote() {
        val point = GeoPoint(25.033, 121.5654)

        val store = service.add(draft("  全聯  ", point, "營業到 22:00"))

        assertEquals("全聯", store.name)
        assertEquals(point, store.location)
        assertEquals("營業到 22:00", store.note)
        assertTrue(store.enabled)
        assertEquals(store, service.get(store.id))
    }

    @Test
    fun aNewStoreMayHaveNoLocationAndNoNote() {
        val store = service.add(draft("市場"))

        assertNull(store.location)
        assertEquals("", store.note)
    }

    @Test
    fun storesGetDifferentIds() {
        val first = service.add(draft("a"))
        val second = service.add(draft("b"))

        assertEquals(setOf(first.id, second.id).size, 2)
    }

    @Test
    fun nameIsRequired() {
        assertEquals(DomainError.NameRequired, errorOf { service.add(draft("")) })
        assertEquals(DomainError.NameRequired, errorOf { service.add(draft("   ")) })
    }

    @Test
    fun aNameOfThirtyCharactersIsAcceptedAndOneOfThirtyOneIsRefused() {
        assertEquals(30, service.add(draft("名".repeat(30))).name.length)
        assertEquals(DomainError.NameTooLong, errorOf { service.add(draft("名".repeat(31))) })
    }

    @Test
    fun spacesAroundTheNameDoNotCountForTheLength() {
        assertEquals("名".repeat(30), service.add(draft("  " + "名".repeat(30) + "  ")).name)
        assertEquals(DomainError.NameTooLong, errorOf { service.add(draft(" " + "名".repeat(31) + " ")) })
    }

    @Test
    fun aNoteOfOneHundredCharactersIsAcceptedAndOneOfOneHundredOneIsRefused() {
        assertEquals(100, service.add(draft("a", note = "備".repeat(100))).note.length)
        assertEquals(DomainError.NoteTooLong, errorOf { service.add(draft("b", note = "備".repeat(101))) })
    }

    @Test
    fun aRefusedStoreIsNotSaved() {
        errorOf { service.add(draft("名".repeat(31))) }
        errorOf { service.add(draft("a", note = "備".repeat(101))) }

        assertEquals(emptyList(), service.list())
    }

    @Test
    fun aDuplicateNameIsRefusedForAnotherCaseAndForSpacesAroundIt() {
        service.add(draft("Family Mart"))

        assertEquals(DomainError.DuplicateName, errorOf { service.add(draft("family mart")) })
        assertEquals(DomainError.DuplicateName, errorOf { service.add(draft("  FAMILY MART ")) })
        assertEquals(1, service.list().size)
    }

    @Test
    fun theNameOfADisabledStoreIsStillTaken() {
        val store = service.add(draft("全聯"))
        service.disable(store.id)

        assertEquals(DomainError.DuplicateName, errorOf { service.add(draft(" 全聯 ")) })
    }

    @Test
    fun editChangesNameLocationAndNoteAndKeepsTheState() {
        val store = service.add(draft("全聯", GeoPoint(25.0, 121.5), "舊"))

        val edited = service.update(store.id, draft("全聯福利中心", GeoPoint(24.0, 120.5), "新"))

        assertEquals(store.copy(name = "全聯福利中心", location = GeoPoint(24.0, 120.5), note = "新"), edited)
        assertEquals(edited, service.get(store.id))
    }

    @Test
    fun editWithoutALocationClearsTheLocation() {
        val store = service.add(draft("全聯", GeoPoint(25.0, 121.5)))

        val edited = service.update(store.id, draft("全聯", null))

        assertNull(edited.location)
        assertNull(service.get(store.id)!!.location)
    }

    @Test
    fun editMayKeepTheOwnNameInAnotherCaseButNotTakeTheNameOfAnotherStore() {
        val store = service.add(draft("全聯"))
        service.add(draft("Family"))

        assertEquals("全聯", service.update(store.id, draft("全聯", note = "x")).name)
        assertEquals("FAMILY2", service.update(store.id, draft("FAMILY2")).name)
        assertEquals(DomainError.DuplicateName, errorOf { service.update(store.id, draft("family")) })
        assertEquals("FAMILY2", service.get(store.id)!!.name)
    }

    @Test
    fun editChecksTheNameAndNoteLengths() {
        val store = service.add(draft("全聯"))

        assertEquals(DomainError.NameRequired, errorOf { service.update(store.id, draft(" ")) })
        assertEquals(DomainError.NameTooLong, errorOf { service.update(store.id, draft("名".repeat(31))) })
        assertEquals(DomainError.NoteTooLong, errorOf { service.update(store.id, draft("全聯", note = "備".repeat(101))) })
        assertEquals("全聯", service.get(store.id)!!.name)
    }

    @Test
    fun editOfAMissingStoreFails() {
        assertEquals(DomainError.StoreNotFound, errorOf { service.update("store-404", draft("a")) })
    }

    @Test
    fun disableMakesTheStoreDisabledAndItStaysInTheList() {
        val store = service.add(draft("全聯"))

        val disabled = service.disable(store.id)

        assertFalse(disabled.enabled)
        assertFalse(service.get(store.id)!!.enabled)
        assertEquals(listOf(store.id), service.list().map { it.store.id })
    }

    @Test
    fun disableOfADisabledStoreGivesItsError() {
        val store = service.add(draft("全聯"))
        service.disable(store.id)

        assertEquals(DomainError.StoreDisabled, errorOf { service.disable(store.id) })
    }

    @Test
    fun enableOfAnEnabledStoreGivesItsError() {
        val store = service.add(draft("全聯"))

        assertEquals(DomainError.StoreNotDisabled, errorOf { service.enable(store.id) })
        assertTrue(service.get(store.id)!!.enabled)
    }

    @Test
    fun aDisabledStoreCanBeEditedAndStaysDisabledThenEnabledAgain() {
        val store = service.add(draft("全聯"))
        service.disable(store.id)

        val edited = service.update(store.id, draft("全聯二店", GeoPoint(25.0, 121.5), "新"))
        assertFalse(edited.enabled)
        assertEquals("全聯二店", service.get(store.id)!!.name)

        val enabled = service.enable(store.id)
        assertTrue(enabled.enabled)
        assertEquals("全聯二店", enabled.name)
    }

    @Test
    fun disableAndEnableOfAMissingStoreFail() {
        assertEquals(DomainError.StoreNotFound, errorOf { service.disable("store-404") })
        assertEquals(DomainError.StoreNotFound, errorOf { service.enable("store-404") })
    }

    @Test
    fun lastUseDateIsTheLatestDateOfTheRecordsOfTheStore() {
        val store = service.add(draft("全聯"))
        val other = service.add(draft("市場"))
        record(store.id, CalendarDate(2026, 11, 10))
        record(store.id, CalendarDate(2026, 11, 18))
        record(store.id, CalendarDate(2026, 11, 12))
        record(other.id, CalendarDate(2026, 11, 30))
        record(null, CalendarDate(2026, 12, 31))

        assertEquals(CalendarDate(2026, 11, 18), service.lastUseDate(store.id))
        assertEquals(CalendarDate(2026, 11, 30), service.lastUseDate(other.id))
    }

    @Test
    fun lastUseDateOfAStoreWithoutRecordsIsNull() {
        val store = service.add(draft("全聯"))
        record(null, CalendarDate(2026, 11, 18))

        assertNull(service.lastUseDate(store.id))
    }

    @Test
    fun listUsesTheDefaultOrderWithLastUseDates() {
        val old = service.add(draft("a"))
        val recent = service.add(draft("b"))
        val unusedLate = service.add(draft("e"))
        val unusedEarly = service.add(draft("d"))
        val sameDay = service.add(draft("c"))
        record(old.id, CalendarDate(2026, 11, 10))
        record(recent.id, CalendarDate(2026, 11, 18))
        record(sameDay.id, CalendarDate(2026, 11, 18))

        val list = service.list()

        assertEquals(listOf(recent.id, sameDay.id, old.id, unusedEarly.id, unusedLate.id), list.map { it.store.id })
        assertEquals(
            listOf<CalendarDate?>(CalendarDate(2026, 11, 18), CalendarDate(2026, 11, 18), CalendarDate(2026, 11, 10), null, null),
            list.map { it.lastUsed },
        )
        assertEquals(listOf(null, null, null, null, null), list.map { it.distanceMeters })
    }

    @Test
    fun listByDistanceOfTheExampleGivesTheExampleOrderWhateverTheRecordsAre() {
        val here = GeoPoint(25.0000, 121.5000)
        val stores = listOf("戊" to null, "丁" to 25.0100, "丙" to 25.0090, "乙" to 25.0089, "甲" to 25.0010)
            .map { (name, latitude) -> service.add(draft(name, latitude?.let { GeoPoint(it, 121.5000) })) }
        record(stores[0].id, CalendarDate(2026, 11, 18))
        record(stores[1].id, CalendarDate(2026, 11, 17))
        record(stores[2].id, CalendarDate(2026, 11, 16))

        val list = service.listByDistance(here)

        assertEquals(listOf("甲", "乙", "丙", "丁", "戊"), list.map { it.store.name })
        assertEquals(listOf<String?>("111 m", "990 m", "1.0 km", "1.1 km", null), list.map { it.distanceText })
    }

    @Test
    fun listIncludesDisabledStores() {
        val store = service.add(draft("全聯"))
        service.add(draft("市場"))
        service.disable(store.id)

        assertEquals(setOf("全聯", "市場"), service.list().map { it.store.name }.toSet())
        assertEquals(setOf("全聯", "市場"), service.listByDistance(GeoPoint(25.0, 121.5)).map { it.store.name }.toSet())
    }

    @Test
    fun aRenamedStoreShowsItsNewNameInTheListAndForTheStoreOfARecord() {
        val store = service.add(draft("全聯"))
        record(store.id, CalendarDate(2026, 11, 18), id = "transaction-9")

        service.update(store.id, draft("全聯福利中心"))

        val storeOfRecord = records.get("transaction-9")!!.storeId!!
        assertEquals("全聯福利中心", service.get(storeOfRecord)!!.name)
        assertEquals(listOf("全聯福利中心"), service.list().map { it.store.name })
    }

    @Test
    fun aDisabledStoreKeepsTheRecordsThatUseIt() {
        val store = service.add(draft("全聯"))
        record(store.id, CalendarDate(2026, 11, 18), id = "transaction-9")

        service.disable(store.id)

        assertEquals(store.id, records.get("transaction-9")!!.storeId)
        assertEquals(CalendarDate(2026, 11, 18), service.lastUseDate(store.id))
    }

    @Test
    fun idsContinueAfterTheHighestStoredIdOfTheRepository() {
        val repository = InMemoryStoreRepository()
        repository.save(Store(id = "store-7", name = "舊店"))

        val added = StoreService(repository, records).add(draft("新店"))

        assertEquals("store-8", added.id)
    }

    private fun changeStoreOfRecord(id: String, storeId: String?) {
        records.save(records.get(id)!!.copy(storeId = storeId))
    }

    @Test
    fun editTrimsTheSpacesAroundTheNewNameAndKeepsTheState() {
        val store = service.add(draft("Store B", GeoPoint(25.033964, 121.564468), "Near the station"))

        val edited = service.update(store.id, draft("  Store B2  ", store.location, store.note))

        assertEquals("Store B2", edited.name)
        assertEquals("Store B2", service.get(store.id)!!.name)
        assertTrue(service.get(store.id)!!.enabled)
    }

    @Test
    fun editTrimsTheNameOfADisabledStoreAndKeepsItDisabled() {
        val store = service.add(draft("Store B"))
        service.disable(store.id)

        service.update(store.id, draft("  Store B2  "))

        assertEquals("Store B2", service.get(store.id)!!.name)
        assertFalse(service.get(store.id)!!.enabled)
    }

    @Test
    fun editMayChangeOnlyTheLetterCaseOfTheOwnNameAndClearTheNoteWithoutTouchingTheLocation() {
        val point = GeoPoint(25.033964, 121.564468)
        val store = service.add(draft("Store B", point, "Near the station"))

        val edited = service.update(store.id, draft("STORE B", point, ""))

        assertEquals("STORE B", edited.name)
        assertEquals("", edited.note)
        assertEquals(point, edited.location)
        assertEquals(edited, service.get(store.id))
    }

    @Test
    fun refusedAddsAndEditsLeaveEveryStoreWithItsNameNoteLocationAndState() {
        val a = service.add(draft("Store A", GeoPoint(25.0, 121.5), "Keep me"))
        val b = service.add(draft("Store B", GeoPoint(24.0, 120.5), "Keep me"))
        val old = service.add(draft("Old Shop", null, "Keep me"))
        val coffee = service.add(draft("咖啡店", null, "Keep me"))
        service.disable(old.id)
        val before = listOf(a, b, old.copy(enabled = false), coffee)

        assertEquals(DomainError.DuplicateName, errorOf { service.add(draft("store a")) })
        assertEquals(DomainError.DuplicateName, errorOf { service.add(draft("  Store A  ")) })
        assertEquals(DomainError.DuplicateName, errorOf { service.add(draft("old shop")) })
        assertEquals(DomainError.DuplicateName, errorOf { service.add(draft("Old Shop")) })
        assertEquals(DomainError.DuplicateName, errorOf { service.add(draft("咖啡店")) })
        assertEquals(DomainError.DuplicateName, errorOf { service.update(b.id, draft("OLD SHOP", b.location, "Changed")) })
        assertEquals(DomainError.NameTooLong, errorOf { service.add(draft("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123" + "x")) })
        assertEquals(DomainError.NoteTooLong, errorOf { service.add(draft("Store N", note = "n".repeat(101))) })
        assertEquals(DomainError.NoteTooLong, errorOf { service.update(a.id, draft("Store A", a.location, "n".repeat(101))) })

        assertEquals(before, repositoryStores())
        assertEquals(before.map { it.id }.toSet(), service.list().map { it.store.id }.toSet())
        assertFalse(service.get(old.id)!!.enabled)
    }

    @Test
    fun aRefusedEditKeepsTheNameTheNoteAndTheLocation() {
        val point = GeoPoint(25.033964, 121.564468)
        val store = service.add(draft("Store A", point, "Keep me"))

        assertEquals(DomainError.NameRequired, errorOf { service.add(draft("")) })
        assertEquals(DomainError.NameRequired, errorOf { service.add(draft("   ")) })
        assertEquals(DomainError.NameRequired, errorOf { service.update(store.id, draft("", null, "Changed")) })
        assertEquals(DomainError.NameRequired, errorOf { service.update(store.id, draft("   ", point, "Keep me")) })

        assertEquals(listOf(store), service.list().map { it.store })
        assertEquals("Store A", service.get(store.id)!!.name)
        assertEquals("Keep me", service.get(store.id)!!.note)
        assertEquals(point, service.get(store.id)!!.location)
    }

    @Test
    fun disableAndEnableKeepTheNameTheLocationAndTheNoteAndTheStoreStaysInTheList() {
        val point = GeoPoint(25.033964, 121.564468)
        val store = service.add(draft("Store A", point, "Near the station"))
        record(store.id, CalendarDate(2026, 11, 18), id = "transaction-9")

        val disabled = service.disable(store.id)

        assertEquals(store.copy(enabled = false), disabled)
        assertEquals(store.copy(enabled = false), service.get(store.id))
        assertEquals("Store A", service.get(store.id)!!.name)
        assertEquals(point, service.get(store.id)!!.location)
        assertEquals("Near the station", service.get(store.id)!!.note)
        assertEquals(store.id, records.get("transaction-9")!!.storeId)
        assertEquals(CalendarDate(2026, 11, 18), service.lastUseDate(store.id))
        assertEquals(listOf(store.id), service.list().map { it.store.id })

        val enabled = service.enable(store.id)

        assertEquals(store, enabled)
        assertEquals(store, service.get(store.id))
        assertEquals(store.id, records.get("transaction-9")!!.storeId)
        assertEquals(CalendarDate(2026, 11, 18), service.lastUseDate(store.id))
        assertEquals(listOf(store.id), service.list().map { it.store.id })
    }

    @Test
    fun lastUseDateAndDefaultOrderFollowADeletedRecordAndAMovedOrRemovedStore() {
        val a = service.add(draft("Store A"))
        val b = service.add(draft("Store B"))
        record(a.id, CalendarDate(2026, 11, 18), id = "transaction-18")
        record(a.id, CalendarDate(2026, 11, 5), id = "transaction-05")
        assertEquals(CalendarDate(2026, 11, 18), service.lastUseDate(a.id))
        assertNull(service.lastUseDate(b.id))

        record(b.id, CalendarDate(2026, 11, 12), id = "transaction-12")
        assertEquals(listOf(a.id, b.id), service.list().map { it.store.id })

        records.delete("transaction-18")
        assertEquals(CalendarDate(2026, 11, 5), service.lastUseDate(a.id))
        assertEquals(listOf(b.id, a.id), service.list().map { it.store.id })

        changeStoreOfRecord("transaction-05", b.id)
        assertNull(service.lastUseDate(a.id))
        assertEquals(CalendarDate(2026, 11, 12), service.lastUseDate(b.id))

        changeStoreOfRecord("transaction-05", null)
        assertNull(service.lastUseDate(a.id))
        assertEquals(CalendarDate(2026, 11, 12), service.lastUseDate(b.id))
        assertEquals(listOf(b.id, a.id), service.list().map { it.store.id })
    }

    @Test
    fun aRecordRefersToOnlyItsLastStoreAndNoRecordOrStoreIsLostWhenTheStoreIsChangedOrRemoved() {
        val a = service.add(draft("Store A"))
        val b = service.add(draft("Store B"))
        record(a.id, CalendarDate(2026, 11, 18), id = "r1")
        record(null, CalendarDate(2026, 11, 18), id = "r2")
        assertEquals(a.id, records.get("r1")!!.storeId)
        assertNull(records.get("r2")!!.storeId)

        service.update(a.id, draft("Store A2"))
        service.disable(a.id)
        assertEquals(a.id, records.get("r1")!!.storeId)
        assertEquals("Store A2", service.get(records.get("r1")!!.storeId!!)!!.name)
        assertFalse(service.get(records.get("r1")!!.storeId!!)!!.enabled)

        changeStoreOfRecord("r1", b.id)
        assertEquals(b.id, records.get("r1")!!.storeId)
        assertNull(service.lastUseDate(a.id))

        changeStoreOfRecord("r2", a.id)
        assertEquals(a.id, records.get("r2")!!.storeId)
        changeStoreOfRecord("r2", null)
        assertNull(records.get("r2")!!.storeId)
        assertEquals(setOf("r1", "r2"), records.getAll().map { it.id }.toSet())
        assertEquals(setOf(a.id, b.id), service.list().map { it.store.id }.toSet())
    }

    private fun repositoryStores(): List<Store> = service.list().map { it.store }.sortedBy { it.id }
}
