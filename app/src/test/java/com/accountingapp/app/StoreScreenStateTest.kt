package com.accountingapp.app

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.location.LocationSource
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.presentation.StoreFormModel
import com.accountingapp.presentation.StoreListModel
import com.accountingapp.presentation.StoreListMemory
import com.accountingapp.presentation.StoreSort
import com.accountingapp.presentation.UserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The state that the store screens draw, and the messages they show once (商店-商店清單.md). */
class StoreScreenStateTest {
    private val source = object : LocationSource {
        override suspend fun permissionGranted() = true
        override suspend fun positionOrNull(): GeoPoint? = GeoPoint(25.0, 121.5)
    }
    private val stores = StoreService(InMemoryStoreRepository(), InMemoryTransactionRepository())

    private fun listState(sort: StoreSort = StoreSort.DEFAULT, loading: Boolean = false, sortEnabled: Boolean = true) =
        StoreListModel(stores, source, StoreListMemory()).open().copy(sort = sort, loading = loading, sortEnabled = sortEnabled)

    // --- the option that the dropdown shows ---

    @Test
    fun theDropdownShowsTheChosenOptionWhileThePositionIsRequested() {
        val waiting = listState(sort = StoreSort.DEFAULT, loading = true, sortEnabled = false)

        assertEquals(StoreSort.DISTANCE, shownSort(waiting, choosing = StoreSort.DISTANCE))
    }

    @Test
    fun theDropdownShowsTheSortOfTheListWhenNothingIsChosen() {
        assertEquals(StoreSort.DEFAULT, shownSort(listState(StoreSort.DEFAULT), choosing = null))
        assertEquals(StoreSort.DISTANCE, shownSort(listState(StoreSort.DISTANCE), choosing = null))
    }

    @Test
    fun theDropdownGoesBackToTheSortOfTheListWhenTheRequestFailed() {
        val failed = listState(sort = StoreSort.DEFAULT, loading = false, sortEnabled = true)

        assertEquals(StoreSort.DEFAULT, shownSort(failed, choosing = null))
    }

    @Test
    fun theDropdownKeepsTheSortOfTheListWhenNoPositionIsRequested() {
        val settled = listState(sort = StoreSort.DISTANCE, loading = false, sortEnabled = true)
        val entering = listState(sort = StoreSort.DEFAULT, loading = true, sortEnabled = true)

        assertEquals(StoreSort.DISTANCE, shownSort(settled, choosing = StoreSort.DEFAULT))
        assertEquals(StoreSort.DEFAULT, shownSort(entering, choosing = StoreSort.DISTANCE))
    }

    @Test
    fun theDropdownKeepsTheSortOfTheListWhenTheRequestFailedEvenIfThePickIsStillSet() {
        val failed = listState(sort = StoreSort.DEFAULT, loading = false, sortEnabled = true)

        assertEquals(StoreSort.DEFAULT, shownSort(failed, choosing = StoreSort.DISTANCE))
    }

    // --- a message shows once ---

    @Test
    fun aMessageShowsOnceHoweverOftenTheStateIsOffered() {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val relay = MessageRelay { text, isError -> shown += text to isError }
        val message = UserMessage("啟用成功，此商店(A店)已啟用。", isError = false, serial = 1)

        relay.offer(message)
        relay.offer(message)

        assertEquals(listOf("啟用成功，此商店(A店)已啟用。" to false), shown)
    }

    @Test
    fun theSameTextWithANewSerialShowsAgain() {
        val shown = mutableListOf<String>()
        val relay = MessageRelay { text, _ -> shown += text }

        relay.offer(UserMessage("查詢失敗，請重新操作。", isError = true, serial = 1))
        relay.offer(UserMessage("查詢失敗，請重新操作。", isError = true, serial = 2))

        assertEquals(listOf("查詢失敗，請重新操作。", "查詢失敗，請重新操作。"), shown)
    }

    @Test
    fun aNewDialogShowsItsFirstMessageEvenWhenItEqualsTheLastMessageOfTheDialogBefore() {
        val shown = mutableListOf<String>()
        val relay = MessageRelay { text, _ -> shown += text }
        val message = UserMessage("新增失敗，請重新操作。", isError = true, serial = 1)

        relay.offer(message)
        relay.reset()
        relay.offer(message)

        assertEquals(listOf("新增失敗，請重新操作。", "新增失敗，請重新操作。"), shown)
    }

    @Test
    fun noMessageShowsNothingAndTheNextMessageStillShows() {
        val shown = mutableListOf<String>()
        val relay = MessageRelay { text, _ -> shown += text }

        relay.offer(null)
        relay.offer(UserMessage("停用失敗，請重新操作。", isError = true, serial = 5))

        assertEquals(listOf("停用失敗，請重新操作。"), shown)
    }

    // --- the redraw of the dialogs (a composable that draws the state must see each edit) ---

    private class Recorder {
        val drawn = mutableListOf<String>()
    }

    private object NoApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    /** Runs [body] with a composition that draws [draw] on every composition, through the Compose runtime and its recomposer. */
    private fun withComposition(draw: () -> Unit, body: suspend (nextFrame: suspend () -> Unit) -> Unit) = runBlocking {
        val clock = BroadcastFrameClock()
        val job = Job()
        val recomposer = Recomposer(coroutineContext + clock + job)
        val running = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        kotlinx.coroutines.yield()
        val composition = Composition(NoApplier, recomposer)
        composition.setContent { draw() }
        var time = 0L
        val nextFrame: suspend () -> Unit = {
            Snapshot.sendApplyNotifications()
            // The recomposer needs the dispatcher between the notification and the frame.
            kotlinx.coroutines.yield()
            clock.sendFrame(time++)
            kotlinx.coroutines.yield()
        }
        nextFrame()
        body(nextFrame)
        composition.dispose()
        recomposer.cancel()
        running.cancelAndJoin()
        job.cancel()
    }

    @Test
    fun theDialogDrawsTheNewNameAfterEachEditOfTheName() {
        val form = StoreFormModel.add(stores, source)
        val screen = StoreScreenState(listState())
        screen.showForm(form.state)
        val recorder = Recorder()

        withComposition(draw = { recorder.drawn += screen.form?.name.orEmpty() }) { nextFrame ->
            screen.editForm(form) { setName("A") }
            nextFrame()
            screen.editForm(form) { setName("AB") }
            nextFrame()
        }

        assertEquals(listOf("", "A", "AB"), recorder.drawn)
    }

    @Test
    fun theDialogDrawsTheNewNoteTheLocationAndTheSaveButtonAfterEachEdit() {
        val form = StoreFormModel.add(stores, source)
        val screen = StoreScreenState(listState())
        screen.showForm(form.state)
        val recorder = Recorder()

        withComposition(
            draw = { screen.form?.let { recorder.drawn += "${it.note}|${it.locationText}|${it.canSave}" } },
        ) { nextFrame ->
            screen.editForm(form) { setNote("n") }
            nextFrame()
            screen.editForm(form) { setName("A") }
            nextFrame()
            assertTrue(screen.beginLocate(form))
            nextFrame()
            screen.locate(form)
            nextFrame()
            screen.editForm(form) { clearLocation() }
            nextFrame()
        }

        assertEquals(
            listOf("|未設定|false", "n|未設定|false", "n|未設定|true", "n|未設定|false", "n|已設定|true", "n|未設定|true"),
            recorder.drawn,
        )
    }

    @Test
    fun theDialogDrawsTheErrorUnderTheNameAfterAnEdit() {
        stores.add(StoreDraft(name = "星巴克", location = null, note = ""))
        val form = StoreFormModel.add(stores, source)
        val screen = StoreScreenState(listState())
        screen.showForm(form.state)
        val recorder = Recorder()

        withComposition(draw = { recorder.drawn += screen.form?.nameError ?: "-" }) { nextFrame ->
            screen.editForm(form) { setName("星巴克") }
            nextFrame()
            screen.editForm(form) { setName("星巴克2") }
            nextFrame()
        }

        assertEquals(listOf("-", "此名稱已存在。", "-"), recorder.drawn)
    }

    @Test
    fun theListDrawsTheStateThatAnActionLeaves() {
        val model = StoreListModel(stores, source, StoreListMemory())
        val screen = StoreScreenState(model.open())
        val recorder = Recorder()

        withComposition(draw = { recorder.drawn += "${screen.list.loading}|${screen.list.emptyText}" }) { nextFrame ->
            screen.showList(model.load())
            nextFrame()
            assertTrue(model.beginSort(StoreSort.DISTANCE))
            screen.showList(model.state)
            nextFrame()
            screen.showList(model.completeSort())
            nextFrame()
        }

        assertEquals(listOf("true|null", "false|尚無商店", "true|尚無商店", "false|尚無商店"), recorder.drawn)
    }

    @Test
    fun aStateThatDidNotChangeDrawsNothingNew() {
        val form = StoreFormModel.add(stores, source)
        val screen = StoreScreenState(listState())
        screen.showForm(form.state)
        val recorder = Recorder()

        withComposition(draw = { recorder.drawn += screen.form?.name.orEmpty() }) { nextFrame ->
            screen.showForm(form.state)
            nextFrame()
        }

        assertEquals(listOf(""), recorder.drawn)
    }

    @Test
    fun theDialogLeavesTheScreenWhenItIsClosed() {
        val form = StoreFormModel.add(stores, source)
        val screen = StoreScreenState(listState())
        screen.showForm(form.state)

        screen.showForm(null)

        assertNull(screen.form)
    }

    // --- the steps of the screen that put a model state on the screen (the screen calls these functions) ---

    private fun openedPage(): Pair<StoreListModel, StoreScreenState> = openedPage { _, _ -> }

    private fun openedPage(show: (String, Boolean) -> Unit): Pair<StoreListModel, StoreScreenState> {
        val model = StoreListModel(stores, source, StoreListMemory())
        val screen = StoreScreenState(model.open(), show)
        screen.showList(model.load())
        return model to screen
    }

    @Test
    fun theDialogOpensWithItsStateAndThePageKnowsThatTheFormIsOpen() {
        val (model, screen) = openedPage()

        val form = model.tapAdd()
        screen.openDialog(form, model)

        assertEquals("新增商店", screen.form?.title)
        assertTrue(screen.list.formOpen)
    }

    @Test
    fun aNewDialogShowsItsFirstMessageEvenWhenTheDialogBeforeEndedWithTheSameMessage() {
        val shown = mutableListOf<String>()
        val (model, screen) = openedPage { text, _ -> shown += text }
        val failure = UserMessage("新增失敗，請重新操作。", isError = true, serial = 1)
        screen.openDialog(model.tapAdd(), model)
        screen.showForm(screen.form!!.copy(message = failure))
        assertTrue(model.cancelForm())
        screen.showList(model.state)

        screen.openDialog(model.tapAdd(), model)
        screen.showForm(screen.form!!.copy(message = failure))

        assertEquals(listOf("新增失敗，請重新操作。", "新增失敗，請重新操作。"), shown)
    }

    @Test
    fun noDialogOpensWhenTheModelGaveNone() {
        val (model, screen) = openedPage()

        screen.openDialog(null, model)

        assertNull(screen.form)
    }

    @Test
    fun theLocateStepShowsTheStateOfTheWaitAndThenTheResult() {
        val (model, screen) = openedPage()
        val form = model.tapAdd()!!
        screen.openDialog(form, model)

        assertTrue(screen.beginLocate(form))
        val waiting = screen.form
        runBlocking { screen.locate(form) }

        assertEquals(true, waiting?.locating)
        assertEquals("已設定", screen.form?.locationText)
        assertEquals(false, screen.form?.locating)
    }

    @Test
    fun aSecondLocateStepWhileOneRunsStartsNothing() {
        val (model, screen) = openedPage()
        val form = model.tapAdd()!!
        screen.openDialog(form, model)
        assertTrue(screen.beginLocate(form))

        assertEquals(false, screen.beginLocate(form))
    }

    @Test
    fun aDeniedPositionShowsItsMessageOnceThroughTheScreen() {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val denied = object : LocationSource {
            override suspend fun permissionGranted() = false
            override suspend fun positionOrNull(): GeoPoint? = null
        }
        val model = StoreListModel(stores, denied, StoreListMemory())
        val screen = StoreScreenState(model.open()) { text, isError -> shown += text to isError }
        screen.showList(model.load())
        val form = model.tapAdd()!!
        screen.openDialog(form, model)

        assertTrue(screen.beginLocate(form))
        runBlocking { screen.locate(form) }

        assertEquals(1, shown.size)
        assertEquals(true, shown.single().second)
    }

    @Test
    fun theSaveStepClosesTheDialogAndShowsTheSuccessMessageOnce() {
        val shown = mutableListOf<String>()
        val (model, screen) = openedPage { text, _ -> shown += text }
        val form = model.tapAdd()!!
        screen.openDialog(form, model)
        screen.editForm(form) { setName("A店") }

        runBlocking { screen.saveForm(model) { model.saveForm() } }

        assertNull(screen.form)
        assertEquals(false, screen.list.formOpen)
        assertEquals(listOf("新增成功，商店(A店)已新增。"), shown)
        assertEquals(listOf("A店"), screen.list.rows.map { it.name })
    }

    @Test
    fun theSaveStepOfAFormThatCannotBeSavedWritesNothing() {
        val (model, screen) = openedPage()
        val form = model.tapAdd()!!
        screen.openDialog(form, model)
        var wrote = false

        runBlocking { screen.saveForm(model) { wrote = true; model.saveForm() } }

        assertEquals(false, wrote)
        assertEquals(true, screen.list.formOpen)
    }

    @Test
    fun aFailedSaveKeepsTheDialogOpenWithTheErrorUnderTheName() {
        val (model, screen) = openedPage()
        val form = model.tapAdd()!!
        screen.openDialog(form, model)
        screen.editForm(form) { setName("星巴克") }
        // Another store takes the name after the dialog opened: the save finds it at the write, not before.
        stores.add(StoreDraft(name = "星巴克", location = null, note = ""))

        runBlocking { screen.saveForm(model) { model.saveForm() } }

        assertEquals("此名稱已存在。", screen.form?.nameError)
        assertEquals(false, screen.form?.saving)
        assertEquals(true, screen.list.formOpen)
    }

    @Test
    fun aQueryThatFailedBeforeAnyModelExistedEndsTheLoadingAndShowsTheFailureMessage() {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = StoreScreenState(STORE_LIST_ENTERING) { text, isError -> shown += text to isError }

        screen.failed(hasModel = false)

        assertEquals(false, screen.list.loading)
        assertEquals(emptyList(), screen.list.rows)
        assertEquals(listOf("查詢失敗，請重新操作。" to true), shown)
    }

    @Test
    fun aFailureWithAModelKeepsTheStateThatTheModelHoldsAndGivesTheDropdownBack() {
        val (model, screen) = openedPage()
        screen.showList(model.state.copy(loading = true))
        screen.choosing = StoreSort.DISTANCE

        screen.failed(hasModel = true)

        assertEquals(true, screen.list.loading)
        assertNull(screen.choosing)
    }
}
