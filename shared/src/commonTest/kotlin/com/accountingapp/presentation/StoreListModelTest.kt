@file:OptIn(ExperimentalCoroutinesApi::class)

package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.location.LocationSource
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreRepository
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * A position source that follows a script. The permission answer comes after [permissionDelay] and the position after
 * [positionDelay], both in the virtual time of `runTest` (the fake clock). With [never] the position never comes.
 * Shared by the store list tests and the store form tests.
 */
internal class FakeLocationSource(
    var permission: Boolean = true,
    var permissionDelay: Long = 0,
    var position: GeoPoint? = null,
    var positionDelay: Long = 0,
    var never: Boolean = false,
) : LocationSource {
    var permissionAsks = 0
    var positionAsks = 0

    override suspend fun permissionGranted(): Boolean {
        permissionAsks++
        delay(permissionDelay)
        return permission
    }

    override suspend fun positionOrNull(): GeoPoint? {
        positionAsks++
        if (never) awaitCancellation()
        delay(positionDelay)
        return position
    }
}

/** A store repository that can be told to fail reads or writes. */
internal class FlakyStoreRepository(private val inner: StoreRepository = InMemoryStoreRepository()) : StoreRepository {
    var failReads = false
    var failWrites = false

    /** After the next successful write every read fails: the write goes through, the reload after it fails. */
    var failReadsAfterNextWrite = false

    /** The number of `getAll` calls that still work; the next one fails. Null: no such limit. */
    var getAllCallsBeforeFailure: Int? = null

    override fun get(id: String): Store? {
        if (failReads) throw IllegalStateException("read failed")
        return inner.get(id)
    }

    override fun getAll(): List<Store> {
        if (failReads) throw IllegalStateException("read failed")
        getAllCallsBeforeFailure?.let { left ->
            if (left <= 0) throw IllegalStateException("read failed")
            getAllCallsBeforeFailure = left - 1
        }
        return inner.getAll()
    }

    override fun save(store: Store) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.save(store)
        if (failReadsAfterNextWrite) failReads = true
    }
}

class StoreListModelTest {
    private val repository = FlakyStoreRepository()
    private val records = InMemoryTransactionRepository()
    private val service = StoreService(repository, records)
    private val source = FakeLocationSource()
    private val memory = StoreListMemory()
    private val model = StoreListModel(service, source, memory)

    private val here = GeoPoint(25.0, 121.5)

    private fun near(metersNorth: Double) = GeoPoint(25.0 + metersNorth / 111_194.9, 121.5)

    private fun use(storeId: String, date: CalendarDate) {
        records.save(
            Transaction(
                id = "transaction-${records.getAll().size + 1}", type = TransactionType.EXPENSE, date = date, amount = 100,
                accountId = "account-1", categoryId = "category-1", createdOrder = records.getAll().size + 1L, storeId = storeId,
            ),
        )
    }

    private fun enter(): StoreListState {
        model.open()
        return model.load()
    }

    private fun names(state: StoreListState) = state.rows.map { it.name }

    private suspend fun chooseDistance(): StoreListState {
        assertTrue(model.beginSort(StoreSort.DISTANCE))
        return model.completeSort()
    }

    // --- loading and rows ---

    @Test
    fun enteringShowsLoadingUntilTheRowsAreRead() {
        service.add(StoreDraft("全聯"))

        val opened = model.open()

        assertTrue(opened.loading)
        assertTrue(model.needsLoad)
        assertFalse(model.acceptsTaps)
        val loaded = model.load()
        assertFalse(loaded.loading)
        assertFalse(model.needsLoad)
        assertEquals(listOf("全聯"), names(loaded))
        assertTrue(model.acceptsTaps)
    }

    @Test
    fun noStoreShowsTheEmptyText() {
        val state = enter()

        assertEquals("尚無商店", state.emptyText)
        assertTrue(state.rows.isEmpty())
        assertNull(state.message)
    }

    @Test
    fun rowsHaveEnabledStoresFirstThenDisabledOnesEachInTheDefaultOrderNumberedFromOne() {
        val a = service.add(StoreDraft("A店"))
        val z = service.add(StoreDraft("Z店"))
        val c = service.add(StoreDraft("C店"))
        val d = service.add(StoreDraft("D店"))
        use(c.id, CalendarDate(2026, 11, 20))
        use(a.id, CalendarDate(2026, 11, 10))
        use(z.id, CalendarDate(2026, 11, 25))
        service.disable(z.id)
        service.disable(d.id)

        val state = enter()

        // enabled: C (11/20), A (11/10); disabled: Z (11/25), D (never used): the name order of the disabled group is D, Z
        assertEquals(listOf("C店", "A店", "Z店", "D店"), names(state))
        assertEquals(listOf(1, 2, 3, 4), state.rows.map { it.number })
        assertEquals(listOf(true, true, false, false), state.rows.map { it.enabled })
        assertNull(state.emptyText)
    }

    @Test
    fun aRowShowsTheLocationAsSetOrDashTheNoteOrDashAndTheStateLabel() {
        service.add(StoreDraft("有位置", location = here, note = "家裡附近"))
        service.add(StoreDraft("無位置"))
        val off = service.add(StoreDraft("停用的"))
        service.disable(off.id)

        val rows = enter().rows.associateBy { it.name }

        assertEquals("已設定", rows.getValue("有位置").locationText)
        assertEquals("家裡附近", rows.getValue("有位置").noteText)
        assertEquals("-", rows.getValue("無位置").locationText)
        assertEquals("-", rows.getValue("無位置").noteText)
        assertEquals("啟用中", rows.getValue("無位置").stateText)
        assertEquals("已停用", rows.getValue("停用的").stateText)
    }

    @Test
    fun aNoteOfOnlySpacesShowsDash() {
        service.add(StoreDraft("店", note = "   "))

        assertEquals("-", enter().rows.single().noteText)
    }

    @Test
    fun theActionIconsFollowTheStateOfTheStore() {
        service.add(StoreDraft("啟用的"))
        service.disable(service.add(StoreDraft("停用的")).id)

        val rows = enter().rows.associateBy { it.name }

        assertEquals(listOf(StoreAction.EDIT, StoreAction.DISABLE), rows.getValue("啟用的").actions)
        assertEquals(listOf(StoreAction.EDIT, StoreAction.ENABLE), rows.getValue("停用的").actions)
        assertEquals(listOf("編輯", "停用", "啟用"), StoreAction.entries.map { it.label })
    }

    @Test
    fun theDistanceColumnIsHiddenInTheDefaultOrder() {
        service.add(StoreDraft("店", location = here))

        val state = enter()

        assertFalse(state.showsDistance)
        assertNull(state.rows.single().distanceText)
    }

    // --- query failure ---

    @Test
    fun aFailedFirstQueryShowsNoRowsAndTheQueryFailureMessage() {
        service.add(StoreDraft("店"))
        repository.failReads = true

        val state = enter()

        assertFalse(state.loading)
        assertTrue(state.rows.isEmpty())
        assertNull(state.emptyText)
        assertEquals("查詢失敗，請重新操作。", state.message?.text)
        assertEquals(true, state.message?.isError)
    }

    @Test
    fun aFailedQueryOnALaterEntryKeepsTheRowsOfTheLastSuccessfulQuery() {
        service.add(StoreDraft("全聯"))
        service.add(StoreDraft("好市多"))
        val before = enter()
        repository.failReads = true

        val laterVisit = StoreListModel(service, source, memory)
        laterVisit.open()
        val after = laterVisit.load()

        assertEquals(before.rows, after.rows)
        assertFalse(after.loading)
        assertNull(after.emptyText)
        assertEquals("查詢失敗，請重新操作。", after.message?.text)
    }

    @Test
    fun aFailedQueryOnALaterEntryAfterAnEmptyListKeepsTheEmptyText() {
        enter()
        repository.failReads = true

        val laterVisit = StoreListModel(service, source, memory)
        laterVisit.open()
        val after = laterVisit.load()

        assertTrue(after.rows.isEmpty())
        assertEquals("尚無商店", after.emptyText)
        assertFalse(after.loading)
        assertEquals("查詢失敗，請重新操作。", after.message?.text)
        assertEquals(true, after.message?.isError)
    }

    @Test
    fun aFailedQueryOnALaterEntryShowsTheStateOfTheLastWriteDoneInTheDistanceOrder() = runTest {
        val a = service.add(StoreDraft("A店", location = near(100.0)))
        source.position = here
        enter()
        chooseDistance()
        assertTrue(model.tapDisable(a.id))
        assertTrue(model.beginDisable())
        assertEquals("已停用", model.confirmDisable().rows.single().stateText)
        repository.failReads = true

        val laterVisit = StoreListModel(service, source, memory)
        laterVisit.open()
        val after = laterVisit.load()

        assertEquals("已停用", after.rows.single().stateText)
        assertEquals(listOf(StoreAction.EDIT, StoreAction.ENABLE), after.rows.single().actions)
        assertEquals("查詢失敗，請重新操作。", after.message?.text)
    }

    @Test
    fun aFailedQueryOnALaterEntryAfterAWriteInTheDistanceOrderShowsTheRowsInTheDefaultOrderWithNoDistance() = runTest {
        // default order: the used store, the unused enabled store, the disabled one; distance order: near to far
        val farUsed = service.add(StoreDraft("遠店", location = near(900.0)))
        val nearOff = service.add(StoreDraft("近店", location = near(100.0)))
        service.add(StoreDraft("近的第二店", location = near(200.0)))
        use(farUsed.id, CalendarDate(2026, 11, 20))
        source.position = here
        enter()
        chooseDistance()
        assertTrue(model.tapDisable(nearOff.id))
        assertTrue(model.beginDisable())
        val afterWrite = model.confirmDisable()
        // the page itself stays in the distance order, so the two orders are different lists
        assertEquals(listOf("近的第二店", "遠店", "近店"), names(afterWrite))
        assertTrue(afterWrite.rows.take(2).all { it.distanceText != null })
        repository.failReads = true

        val laterVisit = StoreListModel(service, source, memory)
        laterVisit.open()
        val after = laterVisit.load()

        assertEquals(listOf("遠店", "近的第二店", "近店"), names(after))
        assertEquals(listOf(1, 2, 3), after.rows.map { it.number })
        assertEquals(listOf("啟用中", "啟用中", "已停用"), after.rows.map { it.stateText })
        assertTrue(after.rows.all { it.distanceText == null })
        assertEquals("查詢失敗，請重新操作。", after.message?.text)
    }

    @Test
    fun aFailedExtraReadOfTheDefaultOrderAfterAWriteInTheDistanceOrderKeepsTheOldMemory() = runTest {
        val a = service.add(StoreDraft("A店", location = near(100.0)))
        source.position = here
        enter()
        chooseDistance()
        assertTrue(model.tapDisable(a.id))
        assertTrue(model.beginDisable())
        // the reload in the distance order reads once and works; the extra read of the default order fails
        repository.getAllCallsBeforeFailure = 1
        val afterWrite = model.confirmDisable()
        repository.getAllCallsBeforeFailure = null
        assertEquals("已停用", afterWrite.rows.single().stateText)
        assertEquals("停用成功，此商店(A店)已停用。", afterWrite.message?.text)
        repository.failReads = true

        val laterVisit = StoreListModel(service, source, memory)
        laterVisit.open()
        val after = laterVisit.load()

        // the memory still holds the rows of the entry, before the write
        assertEquals("啟用中", after.rows.single().stateText)
        assertEquals("查詢失敗，請重新操作。", after.message?.text)
    }

    @Test
    fun aRetryAfterAFailedQueryShowsTheRows() {
        service.add(StoreDraft("全聯"))
        repository.failReads = true
        enter()
        repository.failReads = false

        val state = enter()

        assertEquals(listOf("全聯"), names(state))
        assertNull(state.message)
    }

    // --- sort: default order ---

    @Test
    fun theSortIsTheDefaultOrderAtEachEntryOfThePage() = runTest {
        service.add(StoreDraft("店", location = here))
        source.position = here
        enter()
        assertEquals(StoreSort.DISTANCE, chooseDistance().sort)

        val state = enter()

        assertEquals(StoreSort.DEFAULT, state.sort)
        assertFalse(state.showsDistance)
    }

    @Test
    fun theSortOptionsAreDefaultOrderAndByDistance() {
        assertEquals(listOf("預設順序", "依距離"), StoreSort.entries.map { it.label })
    }

    @Test
    fun choosingTheDefaultOrderAgainRearrangesTheListAndHidesTheDistanceColumn() = runTest {
        service.add(StoreDraft("近店", location = near(100.0)))
        val far = service.add(StoreDraft("遠店", location = near(900.0)))
        use(far.id, CalendarDate(2026, 11, 20))
        source.position = here
        enter()
        // the distance order and the default order differ: the used store is far away
        assertEquals(listOf("近店", "遠店"), names(chooseDistance()))

        assertTrue(model.beginSort(StoreSort.DEFAULT))
        val state = model.completeSort()

        assertEquals(StoreSort.DEFAULT, state.sort)
        assertFalse(state.showsDistance)
        assertEquals(listOf("遠店", "近店"), names(state))
        assertEquals(listOf(1, 2), state.rows.map { it.number })
        assertTrue(state.rows.all { it.distanceText == null })
    }

    @Test
    fun choosingTheDefaultOrderWhenItIsChosenStartsNothing() {
        enter()

        assertFalse(model.beginSort(StoreSort.DEFAULT))
    }

    @Test
    fun choosingTheDefaultOrderFromTheDistanceOrderMakesNoPositionRequest() = runTest {
        service.add(StoreDraft("近店", location = near(100.0)))
        val far = service.add(StoreDraft("遠店", location = near(900.0)))
        use(far.id, CalendarDate(2026, 11, 20))
        source.position = here
        enter()
        chooseDistance()
        assertEquals(1, source.permissionAsks)
        assertEquals(1, source.positionAsks)

        assertTrue(model.beginSort(StoreSort.DEFAULT))
        val state = model.completeSort()

        assertEquals(listOf("遠店", "近店"), names(state))
        assertEquals(1, source.permissionAsks)
        assertEquals(1, source.positionAsks)
    }

    @Test
    fun theEntryOfThePageMakesNoPositionRequest() = runTest {
        service.add(StoreDraft("店", location = here))
        source.position = here
        enter()
        assertEquals(0, source.permissionAsks)
        assertEquals(0, source.positionAsks)
        chooseDistance()
        assertEquals(1, source.permissionAsks)
        assertEquals(1, source.positionAsks)

        val state = enter()

        assertEquals(StoreSort.DEFAULT, state.sort)
        assertEquals(1, source.permissionAsks)
        assertEquals(1, source.positionAsks)
    }

    // --- sort: by distance ---

    @Test
    fun byDistanceShowsTheDistanceColumnAndOrdersNearToFarThenStoresWithoutLocation() = runTest {
        service.add(StoreDraft("遠", location = near(1_500.0)))
        service.add(StoreDraft("無位置"))
        service.add(StoreDraft("近", location = near(111.0)))
        source.position = here
        enter()

        val state = chooseDistance()

        assertEquals(StoreSort.DISTANCE, state.sort)
        assertTrue(state.showsDistance)
        assertEquals(listOf("近", "遠", "無位置"), names(state))
        assertEquals(listOf("111 m", "1.5 km", "-"), state.rows.map { it.distanceText })
        assertEquals(listOf(1, 2, 3), state.rows.map { it.number })
        assertFalse(state.loading)
        assertTrue(state.sortEnabled)
        assertNull(state.message)
    }

    @Test
    fun byDistanceKeepsDisabledStoresAfterTheEnabledOnes() = runTest {
        val nearOff = service.add(StoreDraft("近的停用", location = near(10.0)))
        service.add(StoreDraft("遠的啟用", location = near(900.0)))
        service.disable(nearOff.id)
        source.position = here
        enter()

        val state = chooseDistance()

        assertEquals(listOf("遠的啟用", "近的停用"), names(state))
        assertEquals(listOf(true, false), state.rows.map { it.enabled })
    }

    @Test
    fun byDistanceOrdersTheDisabledStoresNearToFarAndNotByName() = runTest {
        service.add(StoreDraft("啟用", location = near(500.0)))
        val nearOff = service.add(StoreDraft("Z近停用", location = near(100.0)))
        val farOff = service.add(StoreDraft("A遠停用", location = near(800.0)))
        service.disable(nearOff.id)
        service.disable(farOff.id)
        source.position = here
        enter()

        val state = chooseDistance()

        // the name order of the disabled group is A遠停用, Z近停用; the distance order is the reverse
        assertEquals(listOf("啟用", "Z近停用", "A遠停用"), names(state))
        assertEquals(listOf(true, false, false), state.rows.map { it.enabled })
    }

    @Test
    fun withNoStoreThatHasALocationTheDistanceIsDashForEveryStoreInTheDefaultOrder() = runTest {
        val z = service.add(StoreDraft("Z店"))
        service.add(StoreDraft("A店"))
        service.add(StoreDraft("B店"))
        use(z.id, CalendarDate(2026, 11, 1))
        source.position = here
        val inDefaultOrder = names(enter())
        // guards the data: the default order (last use first) is not the name order
        assertEquals(listOf("Z店", "A店", "B店"), inDefaultOrder)

        val state = chooseDistance()

        assertEquals(StoreSort.DISTANCE, state.sort)
        assertTrue(state.showsDistance)
        assertEquals(inDefaultOrder, names(state))
        assertEquals(listOf("-", "-", "-"), state.rows.map { it.distanceText })
        assertNull(state.message)
    }

    @Test
    fun equalWholeMetersFollowTheDefaultOrder() = runTest {
        service.add(StoreDraft("A店", location = near(100.2)))
        val used = service.add(StoreDraft("C店", location = near(100.4)))
        service.add(StoreDraft("B店", location = near(100.0)))
        use(used.id, CalendarDate(2026, 11, 2))
        source.position = here
        enter()

        val state = chooseDistance()

        // all three are 100 m; the default order puts the store with a record first, then by name
        assertEquals(listOf("C店", "A店", "B店"), names(state))
        assertEquals(listOf("100 m", "100 m", "100 m"), state.rows.map { it.distanceText })
    }

    @Test
    fun theDropdownIsDisabledAndTheTableShowsLoadingWhileThePositionIsRequested() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.position = here
        source.permissionDelay = 3_000
        source.positionDelay = 2_000
        enter()
        val before = model.state

        assertTrue(model.beginSort(StoreSort.DISTANCE))
        val waiting = model.state
        val result = async { model.completeSort() }
        runCurrent()

        assertTrue(waiting.loading)
        assertFalse(waiting.sortEnabled)
        assertEquals(before.sort, waiting.sort)
        assertFalse(model.acceptsTaps)
        advanceTimeBy(4_999)
        runCurrent()
        assertTrue(model.state.loading)
        assertFalse(model.state.sortEnabled)
        advanceTimeBy(1)
        runCurrent()
        val done = result.await()
        assertFalse(done.loading)
        assertTrue(done.sortEnabled)
        assertEquals(StoreSort.DISTANCE, done.sort)
    }

    @Test
    fun aSecondChoiceWhileThePositionIsRequestedStartsNothing() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.position = here
        source.positionDelay = 2_000
        enter()

        assertTrue(model.beginSort(StoreSort.DISTANCE))
        val result = async { model.completeSort() }
        runCurrent()
        assertFalse(model.beginSort(StoreSort.DISTANCE))
        assertFalse(model.beginSort(StoreSort.DEFAULT))
        advanceTimeBy(2_000)
        runCurrent()
        result.await()

        assertEquals(1, source.positionAsks)
        assertEquals(1, source.permissionAsks)
    }

    @Test
    fun choosingByDistanceAgainAsksForANewPosition() = runTest {
        service.add(StoreDraft("店", location = near(100.0)))
        source.position = here
        enter()
        assertEquals(listOf("100 m"), chooseDistance().rows.map { it.distanceText })

        source.position = GeoPoint(25.0 - 200.0 / 111_194.9, 121.5)
        val state = chooseDistance()

        assertEquals(2, source.positionAsks)
        assertEquals(listOf("300 m"), state.rows.map { it.distanceText })
    }

    // --- sort: failures ---

    @Test
    fun aDeniedPermissionKeepsTheDefaultOrderAndShowsTheSettingsMessage() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.permission = false
        val before = enter()

        val state = chooseDistance()

        assertEquals(StoreSort.DEFAULT, state.sort)
        assertEquals(before.rows, state.rows)
        assertFalse(state.showsDistance)
        assertEquals("無法取得目前位置，請在系統設定中允許本 App 使用位置。", state.message?.text)
        assertEquals(true, state.message?.isError)
        assertFalse(state.loading)
        assertTrue(state.sortEnabled)
        assertEquals(0, source.positionAsks)
    }

    @Test
    fun aDeniedPermissionKeepsTheDistanceOrderThatWasChosenBefore() = runTest {
        service.add(StoreDraft("遠", location = near(900.0)))
        service.add(StoreDraft("近", location = near(100.0)))
        source.position = here
        enter()
        val distanceState = chooseDistance()
        source.permission = false

        val state = chooseDistance()

        assertEquals(StoreSort.DISTANCE, state.sort)
        assertTrue(state.showsDistance)
        assertEquals(distanceState.rows, state.rows)
        assertEquals("無法取得目前位置，請在系統設定中允許本 App 使用位置。", state.message?.text)
    }

    @Test
    fun aPositionThatIsNotAvailableKeepsTheOrderAndShowsTheTryAgainMessage() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.position = null
        val before = enter()

        val state = chooseDistance()

        assertEquals(StoreSort.DEFAULT, state.sort)
        assertEquals(before.rows, state.rows)
        assertEquals("無法取得目前位置，請稍後再試。", state.message?.text)
        assertEquals(true, state.message?.isError)
        assertFalse(state.loading)
        assertTrue(state.sortEnabled)
    }

    @Test
    fun noPositionWithinTenSecondsAfterThePermissionAnswerGivesTheTryAgainMessageAndKeepsTheOrder() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.never = true
        source.permissionDelay = 60_000
        val before = enter()
        val start = currentTime

        val state = chooseDistance()

        // the 60 seconds before the answer do not count: the limit ends 10 seconds after it
        assertEquals(70_000L, currentTime - start)
        assertEquals(StoreSort.DEFAULT, state.sort)
        assertEquals(before.rows, state.rows)
        assertEquals("無法取得目前位置，請稍後再試。", state.message?.text)
        assertTrue(state.sortEnabled)
        assertFalse(state.loading)
    }

    @Test
    fun withNoPermissionQuestionTheTenSecondsStartAtTheChoice() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.never = true
        enter()
        val start = currentTime

        val state = chooseDistance()

        assertEquals(10_000L, currentTime - start)
        assertEquals("無法取得目前位置，請稍後再試。", state.message?.text)
    }

    @Test
    fun aPositionThatComesJustBeforeTheLimitAfterALongPermissionAnswerIsAccepted() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.position = here
        source.permissionDelay = 60_000
        source.positionDelay = 9_999
        enter()

        val state = chooseDistance()

        assertEquals(StoreSort.DISTANCE, state.sort)
        assertNull(state.message)
    }

    @Test
    fun aFailedQueryAfterThePositionKeepsTheSortAndTheRows() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.position = here
        val before = enter()
        repository.failReads = true

        val state = chooseDistance()

        assertEquals(StoreSort.DEFAULT, state.sort)
        assertEquals(before.rows, state.rows)
        assertEquals("查詢失敗，請重新操作。", state.message?.text)
        assertFalse(state.loading)
        assertTrue(state.sortEnabled)
    }

    @Test
    fun aFailedQueryWhenChoosingTheDefaultOrderKeepsTheDistanceOrder() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.position = here
        enter()
        val distanceState = chooseDistance()
        repository.failReads = true

        assertTrue(model.beginSort(StoreSort.DEFAULT))
        val state = model.completeSort()

        assertEquals(StoreSort.DISTANCE, state.sort)
        assertEquals(distanceState.rows, state.rows)
        assertEquals("查詢失敗，請重新操作。", state.message?.text)
    }

    @Test
    fun aCanceledPositionRequestEndsTheLoadingAndTheDropdownWorksAgain() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.never = true
        enter()
        assertTrue(model.beginSort(StoreSort.DISTANCE))
        val job = launch { model.completeSort() }
        runCurrent()
        assertTrue(model.state.loading)
        assertFalse(model.state.sortEnabled)

        job.cancel()
        runCurrent()

        assertFalse(model.state.loading)
        assertTrue(model.state.sortEnabled)
        assertEquals(StoreSort.DEFAULT, model.state.sort)
        assertNull(model.state.message)
        assertTrue(model.acceptsTaps)
    }

    @Test
    fun aSecondMessageWithTheSameTextHasANewSerialNumber() = runTest {
        service.add(StoreDraft("店", location = near(50.0)))
        source.permission = false
        enter()

        val first = chooseDistance().message
        val second = chooseDistance().message

        assertNotNull(first)
        assertNotNull(second)
        assertEquals(first.text, second.text)
        assertNotEquals(first.serial, second.serial)
    }

    @Test
    fun choosingByDistanceAgainAfterADeniedPermissionEndsWithTheDistanceOrder() = runTest {
        service.add(StoreDraft("近店", location = near(100.0)))
        val far = service.add(StoreDraft("遠店", location = near(900.0)))
        use(far.id, CalendarDate(2026, 11, 20))
        source.permission = false
        val before = enter()
        val failed = chooseDistance()
        assertEquals(StoreSort.DEFAULT, failed.sort)
        assertEquals(before.rows, failed.rows)
        assertEquals(listOf("遠店", "近店"), names(failed))

        source.permission = true
        source.position = here
        val state = chooseDistance()

        assertEquals(StoreSort.DISTANCE, state.sort)
        assertTrue(state.showsDistance)
        assertEquals(listOf("近店", "遠店"), names(state))
        assertEquals(listOf("100 m", "900 m"), state.rows.map { it.distanceText })
        assertNull(state.message)
        assertFalse(state.loading)
        assertTrue(state.sortEnabled)
        assertEquals(1, source.positionAsks)
    }

    @Test
    fun choosingByDistanceAgainAfterAPositionThatWasNotAvailableEndsWithTheDistanceOrder() = runTest {
        service.add(StoreDraft("近店", location = near(100.0)))
        val far = service.add(StoreDraft("遠店", location = near(900.0)))
        use(far.id, CalendarDate(2026, 11, 20))
        source.position = null
        val before = enter()
        val failed = chooseDistance()
        assertEquals(StoreSort.DEFAULT, failed.sort)
        assertEquals(before.rows, failed.rows)
        assertEquals(listOf("遠店", "近店"), names(failed))

        source.position = here
        val state = chooseDistance()

        assertEquals(StoreSort.DISTANCE, state.sort)
        assertTrue(state.showsDistance)
        assertEquals(listOf("近店", "遠店"), names(state))
        assertEquals(listOf("100 m", "900 m"), state.rows.map { it.distanceText })
        assertNull(state.message)
        assertFalse(state.loading)
        assertTrue(state.sortEnabled)
        assertEquals(2, source.positionAsks)
    }

    // --- enable ---

    @Test
    fun theMaskCoversTheListWhileAStoreIsEnabledAndASecondTapStartsNothing() {
        val store = service.add(StoreDraft("店"))
        service.disable(store.id)
        enter()

        assertTrue(model.beginEnable())

        assertTrue(model.state.busy)
        assertFalse(model.acceptsTaps)
        assertFalse(model.beginEnable())
        assertNull(model.tapEdit(store.id))
        assertNull(model.tapAdd())
        assertFalse(model.tapDisable(store.id))
        assertFalse(model.beginSort(StoreSort.DISTANCE))
    }

    @Test
    fun enablingAStoreMovesItToTheEnabledGroupAndShowsTheSuccessMessage() {
        val a = service.add(StoreDraft("A店"))
        service.add(StoreDraft("B店"))
        service.disable(a.id)
        enter()
        assertEquals(listOf("B店", "A店"), names(model.state))
        model.beginEnable()

        val state = model.enable(a.id)

        assertEquals("啟用成功，此商店(A店)已啟用。", state.message?.text)
        assertEquals(false, state.message?.isError)
        assertEquals(listOf("A店", "B店"), names(state))
        assertTrue(state.rows.all { it.enabled })
        assertFalse(state.busy)
        assertTrue(model.acceptsTaps)
        assertTrue(service.get(a.id)!!.enabled)
    }

    @Test
    fun enablingAStoreThatIsAlreadyEnabledReloadsTheListAndShowsTheErrorWithTheName() {
        val a = service.add(StoreDraft("A店"))
        service.disable(a.id)
        enter()
        service.enable(a.id)
        model.beginEnable()

        val state = model.enable(a.id)

        assertEquals("啟用失敗，此商店(A店)已啟用。", state.message?.text)
        assertEquals(true, state.message?.isError)
        assertEquals(listOf(true), state.rows.map { it.enabled })
        assertFalse(state.busy)
    }

    @Test
    fun aFailedEnableKeepsTheStoreDisabledShowsTheErrorAndCanBeTriedAgain() {
        val a = service.add(StoreDraft("A店"))
        service.disable(a.id)
        enter()
        repository.failWrites = true
        model.beginEnable()

        val failed = model.enable(a.id)

        assertEquals("啟用失敗，請重新操作。", failed.message?.text)
        assertEquals(true, failed.message?.isError)
        assertEquals(listOf(false), failed.rows.map { it.enabled })
        assertFalse(failed.busy)
        assertFalse(service.get(a.id)!!.enabled)

        repository.failWrites = false
        assertTrue(model.beginEnable())
        val retried = model.enable(a.id)
        assertEquals("啟用成功，此商店(A店)已啟用。", retried.message?.text)
        assertEquals(listOf(true), retried.rows.map { it.enabled })
    }

    @Test
    fun enablingInTheDistanceOrderKeepsThePositionAndTheDistanceColumn() = runTest {
        val far = service.add(StoreDraft("遠", location = near(900.0)))
        service.add(StoreDraft("近", location = near(100.0)))
        service.disable(far.id)
        source.position = here
        enter()
        chooseDistance()
        model.beginEnable()

        val state = model.enable(far.id)

        assertEquals(StoreSort.DISTANCE, state.sort)
        assertEquals(listOf("近", "遠"), names(state))
        assertEquals(listOf("100 m", "900 m"), state.rows.map { it.distanceText })
        assertEquals(1, source.positionAsks)
    }

    @Test
    fun aFailedReloadAfterAnEnableKeepsTheRowsAndShowsTheQueryFailure() {
        val a = service.add(StoreDraft("A店"))
        service.disable(a.id)
        val before = enter()
        repository.failReadsAfterNextWrite = true
        model.beginEnable()

        val state = model.enable(a.id)

        assertEquals(before.rows, state.rows)
        assertEquals("查詢失敗，請重新操作。", state.message?.text)
        assertFalse(state.busy)
    }

    // --- edit, add ---

    @Test
    fun tappingEditOpensTheEditFormOfThatStoreAndTheListTakesNoTapMeanwhile() {
        val store = service.add(StoreDraft("全聯", note = "n"))
        enter()

        val form = model.tapEdit(store.id)

        assertNotNull(form)
        assertEquals("編輯商店", form.state.title)
        assertEquals("全聯", form.state.name)
        assertTrue(model.state.formOpen)
        assertFalse(model.acceptsTaps)
        assertNull(model.tapAdd())
    }

    @Test
    fun tappingAddOpensTheAddForm() {
        enter()

        val form = model.tapAdd()

        assertNotNull(form)
        assertEquals("新增商店", form.state.title)
        assertEquals("", form.state.name)
        assertTrue(model.state.formOpen)
    }

    @Test
    fun cancelingTheFormClosesItAndChangesNothing() {
        val store = service.add(StoreDraft("全聯"))
        enter()
        val form = model.tapEdit(store.id)!!
        form.setName("別的名字")

        assertTrue(model.cancelForm())

        assertFalse(model.state.formOpen)
        assertNull(model.form)
        assertEquals("全聯", service.get(store.id)!!.name)
        assertTrue(model.acceptsTaps)
    }

    @Test
    fun theFormCannotBeCanceledWhileItSaves() {
        enter()
        val form = model.tapAdd()!!
        form.setName("新店")
        assertTrue(model.beginSaveForm())

        assertFalse(model.cancelForm())
        assertFalse(model.beginSaveForm())

        assertTrue(model.state.formOpen)
    }

    @Test
    fun aSavedNewStoreClosesTheFormReloadsTheListAndShowsTheSuccessMessage() {
        service.add(StoreDraft("舊店"))
        enter()
        val form = model.tapAdd()!!
        form.setName("  新店  ")
        assertTrue(model.beginSaveForm())

        val state = model.saveForm()

        assertFalse(state.formOpen)
        assertNull(model.form)
        assertEquals("新增成功，商店(新店)已新增。", state.message?.text)
        assertEquals(false, state.message?.isError)
        assertEquals(setOf("舊店", "新店"), names(state).toSet())
    }

    @Test
    fun aSavedEditClosesTheFormReloadsTheListAndShowsTheSuccessMessage() {
        val store = service.add(StoreDraft("舊名"))
        enter()
        val form = model.tapEdit(store.id)!!
        form.setName("新名")
        model.beginSaveForm()

        val state = model.saveForm()

        assertFalse(state.formOpen)
        assertEquals("編輯成功，此商店(新名)已更新。", state.message?.text)
        assertEquals(listOf("新名"), names(state))
    }

    @Test
    fun aFailedSaveKeepsTheFormOpenAndTheListUnchanged() {
        enter()
        val form = model.tapAdd()!!
        form.setName("新店")
        repository.failWrites = true
        model.beginSaveForm()

        val state = model.saveForm()

        assertTrue(state.formOpen)
        assertSame(form, model.form)
        assertEquals("新增失敗，請重新操作。", form.state.message?.text)
        assertEquals("新店", form.state.name)

        repository.failWrites = false
        assertTrue(model.beginSaveForm())
        val saved = model.saveForm()
        assertFalse(saved.formOpen)
        assertEquals(listOf("新店"), names(saved))
    }

    // --- disable dialog ---

    @Test
    fun tappingDisableOpensTheDialogWithTheTextsOfTheSpec() {
        val store = service.add(StoreDraft("全聯"))
        enter()

        assertTrue(model.tapDisable(store.id))

        val dialog = assertNotNull(model.state.disableDialog)
        assertEquals("停用", dialog.title)
        assertEquals("是否確認停用此商店(全聯)？停用後新增紀錄時無法選擇此商店，既有紀錄不變，可隨時重新啟用。", dialog.body)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
        assertFalse(dialog.saving)
        assertEquals(DialogButtonLook.READY, dialog.buttonLook)
        assertFalse(model.acceptsTaps)
    }

    @Test
    fun cancelingTheDisableDialogClosesItAndTheStoreStaysEnabled() {
        val store = service.add(StoreDraft("全聯"))
        enter()
        model.tapDisable(store.id)

        val state = model.cancelDisable()

        assertNull(state.disableDialog)
        assertTrue(service.get(store.id)!!.enabled)
        assertTrue(model.acceptsTaps)
    }

    @Test
    fun theMaskCoversTheDisableDialogWhileItSavesAndNothingElseStarts() {
        val store = service.add(StoreDraft("全聯"))
        enter()
        model.tapDisable(store.id)

        assertTrue(model.beginDisable())

        val dialog = assertNotNull(model.state.disableDialog)
        assertTrue(dialog.saving)
        assertEquals(DialogButtonLook.BUSY, dialog.buttonLook)
        assertFalse(model.beginDisable())
        assertNotNull(model.cancelDisable().disableDialog)
        assertNotNull(model.state.disableDialog)
    }

    @Test
    fun aSuccessfulDisableClosesTheDialogReloadsTheListAndShowsTheSuccessMessage() {
        val a = service.add(StoreDraft("A店"))
        service.add(StoreDraft("B店"))
        enter()
        model.tapDisable(a.id)
        model.beginDisable()

        val state = model.confirmDisable()

        assertNull(state.disableDialog)
        assertEquals("停用成功，此商店(A店)已停用。", state.message?.text)
        assertEquals(false, state.message?.isError)
        assertEquals(listOf("B店", "A店"), names(state))
        assertEquals(listOf(true, false), state.rows.map { it.enabled })
        assertFalse(service.get(a.id)!!.enabled)
    }

    @Test
    fun aStoreThatIsAlreadyDisabledClosesTheDialogReloadsTheListAndShowsTheErrorWithTheName() {
        val a = service.add(StoreDraft("A店"))
        enter()
        model.tapDisable(a.id)
        service.disable(a.id)
        model.beginDisable()

        val state = model.confirmDisable()

        assertNull(state.disableDialog)
        assertEquals("停用失敗，此商店(A店)已停用。", state.message?.text)
        assertEquals(true, state.message?.isError)
        assertEquals(listOf(false), state.rows.map { it.enabled })
    }

    @Test
    fun aFailedDisableKeepsTheDialogOpenWithoutTheMaskAndCanBeConfirmedAgain() {
        val a = service.add(StoreDraft("A店"))
        enter()
        model.tapDisable(a.id)
        repository.failWrites = true
        model.beginDisable()

        val failed = model.confirmDisable()

        val dialog = assertNotNull(failed.disableDialog)
        assertFalse(dialog.saving)
        assertEquals("停用失敗，請重新操作。", failed.message?.text)
        assertEquals(true, failed.message?.isError)
        assertTrue(service.get(a.id)!!.enabled)

        repository.failWrites = false
        assertTrue(model.beginDisable())
        val retried = model.confirmDisable()
        assertNull(retried.disableDialog)
        assertEquals("停用成功，此商店(A店)已停用。", retried.message?.text)
    }

    @Test
    fun aTapOnEditWhoseStoreCannotBeReadOpensNoDialogAndShowsTheQueryFailure() {
        val store = service.add(StoreDraft("全聯"))
        enter()
        repository.failReads = true

        val opened = model.tapEdit(store.id)

        assertNull(opened)
        assertFalse(model.state.formOpen)
        assertNull(model.form)
        assertEquals("查詢失敗，請重新操作。", model.state.message?.text)
        assertEquals(true, model.state.message?.isError)
        assertTrue(model.acceptsTaps)
    }

    @Test
    fun aTapOnDisableWhoseStoreCannotBeReadOpensNoDialogAndShowsTheQueryFailure() {
        val store = service.add(StoreDraft("全聯"))
        enter()
        repository.failReads = true

        val opened = model.tapDisable(store.id)

        assertFalse(opened)
        assertNull(model.state.disableDialog)
        assertEquals("查詢失敗，請重新操作。", model.state.message?.text)
        assertEquals(true, model.state.message?.isError)
        assertTrue(model.acceptsTaps)
    }

    @Test
    fun theDisableDialogOfAStoreThatDoesNotExistDoesNotOpen() {
        enter()

        assertFalse(model.tapDisable("store-404"))

        assertNull(model.state.disableDialog)
    }

    // --- texts ---

    @Test
    fun theTextsOfThePageFollowTheSpec() {
        assertEquals("排序", StoreListTexts.SORT_LABEL)
        assertEquals("新增商店", StoreListTexts.ADD)
        assertEquals("返回", StoreListTexts.BACK)
        assertEquals("尚無商店", StoreListTexts.EMPTY)
        assertEquals(listOf("#", "名稱", "位置", "距離", "備註", "狀態", "動作"), StoreListTexts.COLUMNS)
    }
}
