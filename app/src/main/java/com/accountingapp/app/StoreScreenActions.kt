package com.accountingapp.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.accountingapp.presentation.StoreAction
import com.accountingapp.presentation.StoreFormModel
import com.accountingapp.presentation.StoreListModel
import com.accountingapp.presentation.StoreSort
import com.accountingapp.presentation.rethrowCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/** Runs a blocking call (a database read or write) off the main thread. A test runs it on the calling thread. */
internal interface BlockingRunner {
    suspend fun <T> run(block: () -> T): T
}

/**
 * The guarded launch that the action classes of the pages share: [launch] runs a block in [scope]; an error that no model caught
 * (a cancelled coroutine is not one) calls [onFailure] and ends [working]; [tap] starts a tap that reads first only when no such
 * tap runs, so a second tap does nothing.
 */
internal class GuardedLaunch(private val scope: CoroutineScope, private val onFailure: () -> Unit) {
    /** True while a tap that reads first runs. */
    var working = false
        private set

    fun failed() {
        working = false
        onFailure()
    }

    fun launch(after: () -> Unit = {}, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                rethrowCancellation(e)
                failed()
            } finally {
                after()
            }
        }
    }

    /** Starts [run] when no tap runs and the model [accepts] taps; [working] is true until it ends, and then [after] runs. */
    fun tap(accepts: Boolean, after: () -> Unit = {}, run: suspend () -> Unit) {
        if (working || !accepts) return
        working = true
        launch(
            after = {
                working = false
                after()
            },
            block = run,
        )
    }
}

/** What the add and edit dialog sends: one handler for each field and each button. */
internal class StoreFormHandlers(
    val onName: (String) -> Unit,
    val onNote: (String) -> Unit,
    val onLocate: () -> Unit,
    val onClearLocation: () -> Unit,
    val onCancel: () -> Unit,
    val onSave: () -> Unit,
)

/**
 * Every handler of the store page: what a tap on a button, an icon, a dropdown option, or a dialog action does. The composable
 * only passes these handlers on; a test runs the same handlers. A handler calls a model, puts the new state on the [screen], and
 * runs the reads and writes in [runner] (off the main thread). An error that no model caught shows the query failure.
 *
 * [io] is the context of the position request (the permission question needs the main thread of its own).
 */
internal class StoreScreenActions(
    private val screen: StoreScreenState,
    private val scope: CoroutineScope,
    private val runner: BlockingRunner,
    private val io: CoroutineContext = Dispatchers.IO,
) {
    /** The model of the page; null until the entry made it (the database may not open). */
    var model by mutableStateOf<StoreListModel?>(null)
        private set

    /** The guarded launches of the page; an error that no model caught (the database cannot open) shows the query failure. */
    private val guard = GuardedLaunch(scope) { screen.failed(hasModel = model != null) }

    private fun failed() = guard.failed()

    private fun launchGuarded(after: () -> Unit = {}, block: suspend () -> Unit) = guard.launch(after, block)

    /** Enters the page: [create] makes the model (it opens the database), then the page shows the loading state and the first read. */
    suspend fun enter(create: suspend () -> StoreListModel) {
        try {
            val m = create()
            model = m
            screen.showList(m.open())
            screen.showList(runner.run { m.load() })
        } catch (e: Exception) {
            rethrowCancellation(e)
            failed()
        }
    }

    /** One tap that reads first (edit, disable); a second tap while it runs does nothing. */
    private fun tap(run: suspend (StoreListModel) -> Unit) {
        val m = model ?: return
        guard.tap(m.acceptsTaps) { run(m) }
    }

    // --- the page ---

    fun pickSort(sort: StoreSort) {
        val m = model ?: return
        if (!m.beginSort(sort)) return
        screen.choosing = sort
        screen.showList(m.state)
        // The position is requested here; the permission question needs the main thread of its own and the reads need an I/O thread.
        launchGuarded(after = { screen.choosing = null }) {
            screen.showList(withContext(io) { m.completeSort() })
        }
    }

    fun openAdd() = tap { m -> screen.openDialog(runner.run { m.tapAdd() }, m) }

    fun openEdit(id: String) = tap { m -> screen.openDialog(runner.run { m.tapEdit(id) }, m) }

    fun openDisable(id: String) = tap { m ->
        runner.run { m.tapDisable(id) }
        screen.showList(m.state)
    }

    fun enable(id: String) {
        val m = model ?: return
        if (!m.beginEnable()) return
        screen.showList(m.state)
        launchGuarded { screen.showList(runner.run { m.enable(id) }) }
    }

    /** The icon of a card: each action has its own handler. */
    fun onRowAction(action: StoreAction, id: String) = when (action) {
        StoreAction.EDIT -> openEdit(id)
        StoreAction.DISABLE -> openDisable(id)
        StoreAction.ENABLE -> enable(id)
    }

    // --- the disable dialog ---

    fun cancelDisable() {
        model?.let { screen.showList(it.cancelDisable()) }
    }

    fun confirmDisable() {
        val m = model ?: return
        if (!m.beginDisable()) return
        screen.showList(m.state)
        launchGuarded { screen.showList(runner.run { m.confirmDisable() }) }
    }

    // --- the add and edit dialog ---

    fun locate(form: StoreFormModel) {
        launchGuarded {
            if (screen.beginLocate(form)) screen.locate(form, io)
        }
    }

    fun saveForm() {
        val m = model ?: return
        launchGuarded { screen.saveForm(m) { runner.run { m.saveForm() } } }
    }

    fun cancelForm() {
        val m = model ?: return
        if (m.cancelForm()) screen.showList(m.state)
    }

    /** The handlers of the open dialog of [form]: the dialog gives each field and each button one of them. */
    fun formHandlers(form: StoreFormModel) = StoreFormHandlers(
        onName = { screen.editForm(form) { setName(it) } },
        onNote = { screen.editForm(form) { setNote(it) } },
        onLocate = { locate(form) },
        onClearLocation = { screen.editForm(form) { clearLocation() } },
        onCancel = ::cancelForm,
        onSave = ::saveForm,
    )
}
