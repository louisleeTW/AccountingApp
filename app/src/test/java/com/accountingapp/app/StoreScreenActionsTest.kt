package com.accountingapp.app

import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.location.LocationSource
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.presentation.StoreAction
import com.accountingapp.presentation.StoreListMemory
import com.accountingapp.presentation.StoreListModel
import com.accountingapp.presentation.StoreSort
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Each handler that the store page gives to a button, a field, or a dialog action (商店-商店清單.md). The composable only passes
 * these handlers on, so a test that taps a handler runs the same code as a tap on the screen: the model call, the redraw state,
 * and the message.
 */
class StoreScreenActionsTest {
    private val source = object : LocationSource {
        override suspend fun permissionGranted() = true
        override suspend fun positionOrNull(): GeoPoint? = GeoPoint(25.0, 121.5)
    }
    private val stores = StoreService(InMemoryStoreRepository(), InMemoryTransactionRepository())

    /** Runs a blocking call on the calling thread: the screen runs it on an I/O thread. */
    private open class InlineRunner : BlockingRunner {
        override suspend fun <T> run(block: () -> T): T = block()
    }

    private class StoreScreenHarness(val actions: StoreScreenActions, val screen: StoreScreenState, val shown: MutableList<Pair<String, Boolean>>)

    /**
     * Counts each call and, while [gate] is not complete, holds the call before its block runs: the work waits, and the test
     * reads the wait state. Completing [gate] resumes the call on the completing thread (the scope is unconfined).
     */
    private class GatedRunner : InlineRunner() {
        var gate: CompletableDeferred<Unit>? = null
        var calls = 0

        override suspend fun <T> run(block: () -> T): T {
            calls++
            gate?.await()
            return block()
        }
    }

    /** Gives a position only when [position] completes; counts the requests and records the coroutine name of each request. */
    private class GatedSource : LocationSource {
        val position = CompletableDeferred<GeoPoint?>()
        var requests = 0
        var context: String? = null

        override suspend fun permissionGranted() = true

        override suspend fun positionOrNull(): GeoPoint? {
            requests++
            context = currentCoroutineContext()[CoroutineName]?.name
            return position.await()
        }
    }

    /** The page after its entry: the model exists and the first read ended. Coroutines of the handlers start at once, on this thread. */
    private fun page(
        runner: BlockingRunner = InlineRunner(),
        locations: LocationSource = source,
        io: CoroutineContext = EmptyCoroutineContext,
    ): StoreScreenHarness {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = StoreScreenState(STORE_LIST_ENTERING) { text, isError -> shown += text to isError }
        val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
        val actions = StoreScreenActions(screen, scope, runner, io = io)
        runBlocking { actions.enter { StoreListModel(stores, locations, StoreListMemory()) } }
        return StoreScreenHarness(actions, screen, shown)
    }

    private fun addStore(name: String, enabled: Boolean = true): String {
        val store = stores.add(StoreDraft(name = name, location = null, note = ""))
        if (!enabled) stores.disable(store.id)
        return store.id
    }

    // --- entering the page ---

    @Test
    fun enteringThePageReadsTheStoresAndEndsTheLoading() {
        addStore("A店")

        val page = page()

        assertEquals(false, page.screen.list.loading)
        assertEquals(listOf("A店"), page.screen.list.rows.map { it.name })
    }

    @Test
    fun anEntryThatCannotOpenTheDatabaseEndsTheLoadingAndShowsTheFailure() {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = StoreScreenState(STORE_LIST_ENTERING) { text, isError -> shown += text to isError }
        val actions = StoreScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), InlineRunner(), io = EmptyCoroutineContext)

        runBlocking { actions.enter { error("no database") } }

        assertEquals(false, screen.list.loading)
        assertEquals(listOf("查詢失敗，請重新操作。" to true), shown)
    }

    // --- the add button and the icons of a card ---

    @Test
    fun theAddButtonOpensTheDialogOfANewStore() {
        val page = page()

        page.actions.openAdd()

        assertEquals("新增商店", page.screen.form?.title)
        assertTrue(page.screen.list.formOpen)
        assertNull(page.screen.list.disableDialog)
    }

    @Test
    fun theEditIconOpensTheDialogOfThatStore() {
        addStore("A店")
        val id = addStore("B店")
        val page = page()

        page.actions.openEdit(id)

        assertEquals("編輯商店", page.screen.form?.title)
        assertEquals("B店", page.screen.form?.name)
    }

    @Test
    fun theDisableIconOpensTheConfirmationOfThatStore() {
        addStore("A店")
        val id = addStore("B店")
        val page = page()

        page.actions.openDisable(id)

        assertEquals("B店", page.screen.list.disableDialog?.storeName)
        assertNull(page.screen.form)
    }

    @Test
    fun theEnableIconEnablesThatStoreAndShowsTheMessage() {
        val id = addStore("A店", enabled = false)
        val page = page()

        page.actions.enable(id)

        assertEquals(listOf(true), page.screen.list.rows.map { it.enabled })
        assertEquals(listOf("啟用成功，此商店(A店)已啟用。" to false), page.shown)
    }

    @Test
    fun eachIconOfACardRunsItsOwnHandler() {
        val id = addStore("A店")
        val disabledId = addStore("B店", enabled = false)

        val edit = page().also { it.actions.onRowAction(StoreAction.EDIT, id) }
        val disable = page().also { it.actions.onRowAction(StoreAction.DISABLE, id) }
        val enable = page().also { it.actions.onRowAction(StoreAction.ENABLE, disabledId) }

        assertEquals("編輯商店", edit.screen.form?.title)
        assertNull(edit.screen.list.disableDialog)
        assertNull(disable.screen.form)
        assertEquals("A店", disable.screen.list.disableDialog?.storeName)
        assertEquals(listOf("啟用成功，此商店(B店)已啟用。" to false), enable.shown)
        assertNull(enable.screen.form)
        assertNull(enable.screen.list.disableDialog)
    }

    @Test
    fun aTapOnAnIconWhileAReadRunsStartsNothing() {
        val id = addStore("A店")
        val runner = object : InlineRunner() {
            var gate: CompletableDeferred<Unit>? = null
            var reads = 0

            override suspend fun <T> run(block: () -> T): T {
                reads++
                gate?.await()
                return block()
            }
        }
        val page = page(runner)
        runner.reads = 0
        runner.gate = CompletableDeferred()

        page.actions.openEdit(id)
        page.actions.openEdit(id)
        page.actions.openAdd()
        runner.gate?.complete(Unit)

        assertEquals(1, runner.reads)
        assertEquals("編輯商店", page.screen.form?.title)
    }

    @Test
    fun anErrorThatNoModelCaughtShowsTheFailureAndTheNextTapStillWorks() {
        val runner = object : InlineRunner() {
            var failNext = false

            override suspend fun <T> run(block: () -> T): T {
                if (failNext) {
                    failNext = false
                    error("read failed")
                }
                return block()
            }
        }
        val page = page(runner)
        runner.failNext = true

        page.actions.openAdd()
        val afterFailure = page.shown.toList()
        page.actions.openAdd()

        assertEquals(listOf("查詢失敗，請重新操作。" to true), afterFailure)
        assertEquals("新增商店", page.screen.form?.title)
    }

    // --- the sort dropdown ---

    @Test
    fun pickingTheDistanceOrderSortsTheListByDistanceAndGivesTheDropdownBack() {
        addStore("A店")
        val page = page()

        page.actions.pickSort(StoreSort.DISTANCE)

        assertEquals(StoreSort.DISTANCE, page.screen.list.sort)
        assertNull(page.screen.choosing)
        assertEquals(false, page.screen.list.loading)
    }

    @Test
    fun pickingTheOptionThatIsShownStartsNothing() {
        val page = page()

        page.actions.pickSort(StoreSort.DEFAULT)

        assertEquals(StoreSort.DEFAULT, page.screen.list.sort)
        assertNull(page.screen.choosing)
    }

    // --- the disable dialog ---

    @Test
    fun theConfirmButtonOfTheDisableDialogDisablesTheStoreAndClosesTheDialog() {
        val id = addStore("A店")
        val page = page()
        page.actions.openDisable(id)

        page.actions.confirmDisable()

        assertNull(page.screen.list.disableDialog)
        assertEquals(listOf(false), page.screen.list.rows.map { it.enabled })
        assertEquals(listOf("停用成功，此商店(A店)已停用。" to false), page.shown)
    }

    @Test
    fun theCancelButtonOfTheDisableDialogClosesItAndTheStoreStaysEnabled() {
        val id = addStore("A店")
        val page = page()
        page.actions.openDisable(id)

        page.actions.cancelDisable()

        assertNull(page.screen.list.disableDialog)
        assertEquals(listOf(true), page.screen.list.rows.map { it.enabled })
        assertEquals(emptyList(), page.shown)
    }

    // --- the add and edit dialog: each field and each button ---

    private fun openedDialog(): Pair<StoreScreenHarness, StoreFormHandlers> {
        val page = page()
        page.actions.openAdd()
        return page to page.actions.formHandlers(page.actions.model!!.form!!)
    }

    @Test
    fun theNameFieldChangesTheNameAndTheDialogDrawsIt() {
        val (page, handlers) = openedDialog()

        handlers.onName("A店")

        assertEquals("A店", page.screen.form?.name)
        assertEquals("", page.screen.form?.note)
    }

    @Test
    fun theNoteFieldChangesTheNoteAndTheDialogDrawsIt() {
        val (page, handlers) = openedDialog()

        handlers.onNote("近捷運站")

        assertEquals("近捷運站", page.screen.form?.note)
        assertEquals("", page.screen.form?.name)
    }

    @Test
    fun theUseLocationButtonSetsThePosition() {
        val (page, handlers) = openedDialog()

        handlers.onLocate()

        assertEquals("已設定", page.screen.form?.locationText)
        assertEquals(false, page.screen.form?.locating)
    }

    @Test
    fun theClearLocationButtonRemovesThePosition() {
        val (page, handlers) = openedDialog()
        handlers.onLocate()
        assertEquals("已設定", page.screen.form?.locationText)

        handlers.onClearLocation()

        assertEquals("未設定", page.screen.form?.locationText)
        assertFalse(page.screen.form?.showsClearLocation ?: true)
    }

    @Test
    fun theCancelButtonClosesTheDialogAndWritesNothing() {
        val (page, handlers) = openedDialog()
        handlers.onName("A店")

        handlers.onCancel()

        assertNull(page.screen.form)
        assertEquals(false, page.screen.list.formOpen)
        assertEquals(emptyList(), stores.list())
    }

    @Test
    fun theSaveButtonWritesTheStoreClosesTheDialogAndShowsTheMessage() {
        val (page, handlers) = openedDialog()
        handlers.onName("A店")
        handlers.onNote("近捷運站")

        handlers.onSave()

        assertNull(page.screen.form)
        assertEquals(listOf("A店"), page.screen.list.rows.map { it.name })
        assertEquals(listOf("新增成功，商店(A店)已新增。" to false), page.shown)
    }

    @Test
    fun theSaveButtonOfADialogThatCannotBeSavedWritesNothing() {
        val (page, handlers) = openedDialog()

        handlers.onSave()

        assertEquals(true, page.screen.list.formOpen)
        assertEquals(emptyList(), stores.list())
    }

    // --- the wait states, the second tap while a handler waits, and where the work runs ---

    @Test
    fun aTapThatEndedLetsTheNextTapStart() {
        val id = addStore("A店")
        val page = page()

        page.actions.openAdd()
        page.actions.cancelForm()
        page.actions.openEdit(id)

        assertEquals("編輯商店", page.screen.form?.title)
    }

    @Test
    fun theDropdownShowsThePickedOptionWhileThePositionIsRequestedAndASecondPickStartsNothing() {
        addStore("A店")
        val gated = GatedSource()
        val page = page(locations = gated)

        page.actions.pickSort(StoreSort.DISTANCE)
        page.actions.pickSort(StoreSort.DISTANCE)

        assertEquals(StoreSort.DISTANCE, page.screen.choosing)
        assertEquals(StoreSort.DISTANCE, shownSort(page.screen.list, page.screen.choosing))
        assertEquals(StoreSort.DEFAULT, page.screen.list.sort)
        assertEquals(true, page.screen.list.loading)
        assertEquals(false, page.screen.list.sortEnabled)
        assertEquals(1, gated.requests)

        gated.position.complete(GeoPoint(25.0, 121.5))

        assertEquals(StoreSort.DISTANCE, page.screen.list.sort)
        assertNull(page.screen.choosing)
        assertEquals(false, page.screen.list.loading)
        assertEquals(true, page.screen.list.sortEnabled)
        assertEquals(1, gated.requests)
    }

    @Test
    fun theMaskCoversTheListWhileAnEnableRunsAndASecondTapStartsNothing() {
        val id = addStore("A店", enabled = false)
        val runner = GatedRunner()
        val page = page(runner)
        runner.calls = 0
        runner.gate = CompletableDeferred()

        page.actions.enable(id)
        page.actions.enable(id)

        assertTrue(page.screen.list.busy)
        assertEquals(listOf(false), stores.list().map { it.store.enabled }) // the write waits in the runner
        assertEquals(1, runner.calls)

        runner.gate?.complete(Unit)

        assertFalse(page.screen.list.busy)
        assertEquals(listOf(true), page.screen.list.rows.map { it.enabled })
        assertEquals(1, runner.calls)
        assertEquals(listOf("啟用成功，此商店(A店)已啟用。" to false), page.shown)
    }

    @Test
    fun theMaskCoversTheDisableDialogWhileTheDisableRunsAndASecondTapStartsNothing() {
        val id = addStore("A店")
        val runner = GatedRunner()
        val page = page(runner)
        page.actions.openDisable(id)
        runner.calls = 0
        runner.gate = CompletableDeferred()

        page.actions.confirmDisable()
        page.actions.confirmDisable()

        assertEquals(true, page.screen.list.disableDialog?.saving)
        assertEquals(listOf(true), stores.list().map { it.store.enabled }) // the write waits in the runner
        assertEquals(1, runner.calls)

        runner.gate?.complete(Unit)

        assertNull(page.screen.list.disableDialog)
        assertEquals(listOf(false), page.screen.list.rows.map { it.enabled })
        assertEquals(1, runner.calls)
        assertEquals(listOf("停用成功，此商店(A店)已停用。" to false), page.shown)
    }

    @Test
    fun theDialogShowsTheSaveWhileTheWriteRunsAndASecondTapStartsNothing() {
        val runner = GatedRunner()
        val page = page(runner)
        page.actions.openAdd()
        val handlers = page.actions.formHandlers(page.actions.model!!.form!!)
        handlers.onName("A店")
        runner.calls = 0
        runner.gate = CompletableDeferred()

        handlers.onSave()
        handlers.onSave()

        assertEquals(true, page.screen.form?.saving)
        assertEquals(emptyList(), stores.list()) // the write waits in the runner
        assertEquals(1, runner.calls)

        runner.gate?.complete(Unit)

        assertNull(page.screen.form)
        assertEquals(listOf("A店"), stores.list().map { it.store.name })
        assertEquals(1, runner.calls)
    }

    @Test
    fun theUseLocationButtonShowsTheWaitAndASecondTapStartsNoSecondRequest() {
        val gated = GatedSource()
        val page = page(locations = gated)
        page.actions.openAdd()
        val handlers = page.actions.formHandlers(page.actions.model!!.form!!)

        handlers.onLocate()
        handlers.onLocate()

        assertEquals(true, page.screen.form?.locating)
        assertEquals(1, gated.requests)

        gated.position.complete(GeoPoint(25.0, 121.5))

        assertEquals(false, page.screen.form?.locating)
        assertEquals("已設定", page.screen.form?.locationText)
        assertEquals(1, gated.requests)
    }

    @Test
    fun theEntryShowsTheLoadingUntilTheReadInTheRunnerEnds() {
        addStore("A店")
        val runner = GatedRunner().also { it.gate = CompletableDeferred() }
        val screen = StoreScreenState(STORE_LIST_ENTERING)
        val actions = StoreScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner, io = EmptyCoroutineContext)

        val entry = CoroutineScope(Job() + Dispatchers.Unconfined).launch {
            actions.enter { StoreListModel(stores, source, StoreListMemory()) }
        }

        assertEquals(true, screen.list.loading)
        assertEquals(emptyList(), screen.list.rows)

        runner.gate?.complete(Unit)

        assertTrue(entry.isCompleted)
        assertEquals(false, screen.list.loading)
        assertEquals(listOf("A店"), screen.list.rows.map { it.name })
    }

    @Test
    fun theEditDialogOpensOnlyWhenTheReadInTheRunnerEnds() {
        val id = addStore("A店")
        val runner = GatedRunner()
        val page = page(runner)
        runner.gate = CompletableDeferred()

        page.actions.openEdit(id)

        assertNull(page.screen.form)

        runner.gate?.complete(Unit)

        assertEquals("A店", page.screen.form?.name)
    }

    @Test
    fun theAddDialogOpensOnlyWhenTheReadInTheRunnerEnds() {
        val runner = GatedRunner()
        val page = page(runner)
        runner.gate = CompletableDeferred()

        page.actions.openAdd()

        assertNull(page.screen.form)

        runner.gate?.complete(Unit)

        assertEquals("", page.screen.form?.name)
    }

    @Test
    fun theDisableDialogOpensOnlyWhenTheReadInTheRunnerEnds() {
        val id = addStore("A店")
        val runner = GatedRunner()
        val page = page(runner)
        runner.gate = CompletableDeferred()

        page.actions.openDisable(id)

        assertNull(page.screen.list.disableDialog)

        runner.gate?.complete(Unit)

        assertEquals("A店", page.screen.list.disableDialog?.storeName)
    }

    @Test
    fun thePositionRequestsOfTheSortAndOfTheDialogRunInTheIoContext() {
        addStore("A店")
        val gated = GatedSource().also { it.position.complete(GeoPoint(25.0, 121.5)) }
        val page = page(locations = gated, io = CoroutineName("io"))

        page.actions.pickSort(StoreSort.DISTANCE)
        assertEquals(1, gated.requests)
        assertEquals("io", gated.context)

        gated.context = null
        page.actions.openAdd()
        page.actions.formHandlers(page.actions.model!!.form!!).onLocate()
        assertEquals(2, gated.requests)
        assertEquals("io", gated.context)
    }

    @Test
    fun theActionsMadeAsTheScreenMakesThemRunThePositionRequestOnTheIoDispatcher() {
        addStore("A店")
        val started = CompletableDeferred<Unit>()
        var dispatcher: Any? = null
        val locations = object : LocationSource {
            override suspend fun permissionGranted() = true
            override suspend fun positionOrNull(): GeoPoint? {
                dispatcher = currentCoroutineContext()[ContinuationInterceptor]
                started.complete(Unit)
                return GeoPoint(25.0, 121.5)
            }
        }
        val screen = StoreScreenState(STORE_LIST_ENTERING)
        val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
        // No io argument: StoreScreens.kt makes the actions in the same way and uses the default.
        val actions = StoreScreenActions(screen, scope, InlineRunner())
        runBlocking { actions.enter { StoreListModel(stores, locations, StoreListMemory()) } }

        actions.pickSort(StoreSort.DISTANCE)
        runBlocking { withTimeout(5_000) { started.await() } }

        assertSame(Dispatchers.IO, dispatcher)
    }
}
