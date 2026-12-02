package com.accountingapp.app

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A composition with no output: the tests of the redraw read the Compose state of a screen in it and count what it draws. */
private object NoApplier : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
}

/**
 * Runs [body] with a composition that runs [draw] on every composition, through the Compose runtime and its recomposer. The
 * `nextFrame` function that [body] gets sends the snapshot changes to the recomposer and runs one frame, so a change of a
 * Compose state that [draw] read draws again (a change that left the value equal draws nothing).
 */
internal fun withComposition(draw: @Composable () -> Unit, body: suspend (nextFrame: suspend () -> Unit) -> Unit) = runBlocking {
    val clock = BroadcastFrameClock()
    val job = Job()
    val recomposer = Recomposer(coroutineContext + clock + job)
    val running = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
    yield()
    val composition = Composition(NoApplier, recomposer)
    composition.setContent { draw() }
    var time = 0L
    val nextFrame: suspend () -> Unit = {
        Snapshot.sendApplyNotifications()
        yield()
        clock.sendFrame(time++)
        yield()
    }
    nextFrame()
    body(nextFrame)
    composition.dispose()
    recomposer.cancel()
    running.cancelAndJoin()
    job.cancel()
}

/** A runner that runs the block at once on the calling thread: the tests of a screen state use it where the app uses its background runner. */
internal val inlineRunner = object : BlockingRunner {
    override suspend fun <T> run(block: () -> T): T = block()
}

/** The actions of the record form on [screen]; the coroutines of the handlers start at once, on the calling thread. */
internal fun actionsOf(screen: RecordFormScreenState, runner: BlockingRunner = inlineRunner) =
    RecordFormSheetActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner, io = EmptyCoroutineContext)

/** A record repository that can be told to fail the read of the records with their line items (the failed read of 從過去品項帶入). */
internal class ItemsReadFailingRepository(private val inner: TransactionRepository = InMemoryTransactionRepository()) : TransactionRepository {
    var failItemsRead = false

    override fun get(id: String): Transaction? = inner.get(id)
    override fun getAll(): List<Transaction> = inner.getAll()
    override fun getAllWithItems(): List<Transaction> {
        if (failItemsRead) throw IllegalStateException("read failed")
        return inner.getAllWithItems()
    }

    override fun save(transaction: Transaction) = inner.save(transaction)
    override fun delete(id: String) = inner.delete(id)
}

/** The y offset that puts the value of a field after its label: the box of a value starts at the top of the field. */
private const val EDITABLE_OFFSET = 15f

/**
 * What the screen shows from top to bottom: a text of a field, its value, its unit, its message. With a [root], only the texts of that window
 * (the dialog on top). The text of a field sorts [editableOffset] below the top of its box, after its label.
 */
internal fun ComposeTestRule.shownTexts(root: Any? = null, editableOffset: Float = EDITABLE_OFFSET): List<String> =
    onAllNodes(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) or SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText),
        useUnmergedTree = true,
    ).fetchSemanticsNodes()
        .filter { root == null || it.root === root }
        .sortedWith(compareBy({ it.boundsInRoot.top + if (SemanticsProperties.EditableText in it.config) editableOffset else 0f }, { it.boundsInRoot.left }))
        .flatMap { node ->
            node.config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it.text) }
                ?: node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        }

/** Asserts that [expected] are on the screen in this order from the top (other texts may lie between them). */
internal fun ComposeTestRule.assertShownInOrder(vararg expected: String) {
    val texts = shownTexts()
    var from = 0
    expected.forEach { text ->
        val at = texts.drop(from).indexOf(text)
        assertTrue(at >= 0, "the text [$text] is not on the screen after position $from. Texts: $texts")
        from += at + 1
    }
}

/** Asserts that none of [absent] is on the screen. */
internal fun ComposeTestRule.assertNotShown(vararg absent: String) {
    val texts = shownTexts()
    absent.forEach { assertFalse(it in texts, "the text [$it] must not show. Texts: $texts") }
}

/** Runs [block] on the UI thread and waits until the screen is idle again. */
internal fun ComposeTestRule.change(block: () -> Unit) {
    runOnUiThread(block)
    waitForIdle()
}
