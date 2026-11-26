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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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

    private class Page(val actions: StoreScreenActions, val screen: StoreScreenState, val shown: MutableList<Pair<String, Boolean>>)

    /** The page after its entry: the model exists and the first read ended. Coroutines of the handlers start at once, on this thread. */
    private fun page(runner: BlockingRunner = InlineRunner()): Page {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = StoreScreenState(ENTERING) { text, isError -> shown += text to isError }
        val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
        val actions = StoreScreenActions(screen, scope, runner, io = EmptyCoroutineContext)
        runBlocking { actions.enter { StoreListModel(stores, source, StoreListMemory()) } }
        return Page(actions, screen, shown)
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
        val screen = StoreScreenState(ENTERING) { text, isError -> shown += text to isError }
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

    private fun openedDialog(): Pair<Page, StoreFormHandlers> {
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
}
