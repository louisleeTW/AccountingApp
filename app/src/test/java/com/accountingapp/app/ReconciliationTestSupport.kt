package com.accountingapp.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.test.core.app.ApplicationProvider
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.app.theme.SpinnerKind
import com.accountingapp.app.theme.tealFinanceSpinnerSpec
import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.systemToday
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.ReconciliationPageModel
import com.accountingapp.presentation.ReconciliationPageTexts
import com.accountingapp.presentation.ReconciliationRowItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// The helpers that the tests of the reconciliation page and of its dialogs share (`ReconciliationPageScreenTest.kt`,
// `ReconciliationDialogsScreenTest.kt`, `ReconciliationPageCatchUpTest.kt`, `ReconciliationDialogsCatchUpTest`).

/** Holds each call before its block runs while [gate] is not complete (the mask of a dialog shows meanwhile), and counts the calls. */
internal class GatedRunner : BlockingRunner {
    var gate: CompletableDeferred<Unit>? = null
    var calls = 0

    override suspend fun <T> run(block: () -> T): T {
        calls++
        gate?.await()
        return block()
    }
}

/**
 * Runs each block at once and then holds its result while [hold] is not complete: the read or the write of the action is done, and a record
 * that the test saves meanwhile lands after it, so only a later read can show it. Counts the calls.
 */
internal class HeldRunner : BlockingRunner {
    var hold: CompletableDeferred<Unit>? = null
    var calls = 0

    override suspend fun <T> run(block: () -> T): T {
        calls++
        val result = block()
        hold?.await()
        return result
    }
}

/** The state of a reconciliation screen and the handlers that a tap on it runs, with the messages that the screen showed. */
internal class ReconciliationHarness(
    val actions: ReconciliationScreenActions,
    val screen: ReconciliationScreenState,
    val shown: MutableList<Pair<String, Boolean>>,
) {
    val state get() = screen.page
}

/** The screen of [world] entered on [runner], with the model that [model] builds. */
internal fun reconciliationHarness(world: ReconciliationScreenWorld, runner: BlockingRunner, model: () -> ReconciliationPageModel): ReconciliationHarness {
    val shown = mutableListOf<Pair<String, Boolean>>()
    val screen = ReconciliationScreenState(reconciliationEntering(world.today)) { text, isError -> shown += text to isError }
    val actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner)
    runBlocking { actions.enter { model() } }
    return ReconciliationHarness(actions, screen, shown)
}

internal fun ReconciliationHarness.row(name: String): ReconciliationRowItem = state.rows.first { it.name == name }

/** Starts [block] on the calling thread at once; it returns the job that stays open while the block waits. */
internal fun launchNow(block: suspend () -> Unit): Job = CoroutineScope(Job() + Dispatchers.Unconfined).launch { block() }

/** The root of the window on top: the dialog, when one is open (the root of a semantics tree is the view of its window). */
internal fun ComposeTestRule.topRoot(): Any = onAllNodes(isRoot()).fetchSemanticsNodes().last().root!!

/** The back key in the window that is on top: the dialog, when one is open. */
internal fun ComposeTestRule.pressBackInTheTopWindow() {
    val top = (topRoot() as android.view.View).rootView
    runOnUiThread {
        top.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        top.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
    }
}

/** The style that the text of [node] is drawn with. */
internal fun textStyleOfNode(node: SemanticsNode): TextStyle {
    val layouts = mutableListOf<TextLayoutResult>()
    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!(layouts)
    return layouts.first().layoutInput.style
}

/** The window of the dialog (the top window) drawn into a bitmap, with the nodes of that window found by their text. */
internal class TopWindow(private val compose: ComposeTestRule) {
    private val topRoot = compose.topRoot()
    val bitmap: Bitmap

    init {
        val view = topRoot as android.view.View
        bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
    }

    /** The bounds of the text [text] of the dialog window, in pixels of that window. */
    fun boundsOf(text: String): Rect =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().last { it.root === topRoot }.boundsInRoot

    /** The bounds of each spinner (a progress indicator node) of the dialog window, in pixels of that window. */
    fun spinnerBounds(): List<Rect> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true)
            .fetchSemanticsNodes().filter { it.root === topRoot }.map { it.boundsInRoot }
}

/** How many spinners the window on top (the dialog, when one is open) holds. */
internal fun ComposeTestRule.spinnersOfTheTopWindow(): Int = TopWindow(this).spinnerBounds().size

/**
 * The mask of a dialog draws the one spinner of the frames (box K1: 32 dp, ring 3.2 dp) in the middle above its text [maskText], and the
 * spinner is on the screen, not only in the tree. The animation clock is held and the window drawn after four steps of the clock (advances
 * of 0, 350, 700 and 1500 ms, so at 0, 350, 1050 and 2550 ms of the animation), and each step the 72 points on the middle line of the ring (which only the spinner can colour: the mask is the surface colour everywhere else,
 * `assertTheMaskHidesWhatLiesUnderIt`) are checked one by one: a point is the arc colour (`scheme.primary`) or the track colour
 * (`scheme.outlineVariant`) of the theme, exactly, and never anything else. Only the two radial ends of the arc may blend with the track under
 * them, so at most 2 points of the 72 are neither. Over the four steps, points of the arc colour and points of the track colour are both drawn
 * (a ring in one colour, the surface colour, or a wrong arc or track colour fails).
 */
internal fun ComposeTestRule.assertTheMaskDrawsTheSpinner(scheme: ColorScheme, maskText: String) {
    val window = TopWindow(this)
    val spinners = window.spinnerBounds()
    assertEquals(1, spinners.size, "the mask draws one spinner")
    val spinner = spinners.single()
    val label = window.boundsOf(maskText)
    val spec = tealFinanceSpinnerSpec(scheme, SpinnerKind.K1)
    val box = spec.box.value * density.density
    assertEquals(box, spinner.width, 1f, "the width of the spinner is the box of the frame")
    assertEquals(box, spinner.height, 1f, "the height of the spinner is the box of the frame")
    assertEquals(label.center.x, spinner.center.x, 1f, "the spinner stands over the middle of its text")
    assertTrue(spinner.bottom <= label.top, "the spinner stands above its text")
    val radius = (box - spec.ringWidth.value * density.density) / 2
    val samples = 72
    var arcPoints = 0
    var trackPoints = 0
    mainClock.autoAdvance = false
    try {
        var elapsed = 0L
        for (stepMillis in listOf(0L, 350L, 700L, 1500L)) {
            mainClock.advanceTimeBy(stepMillis)
            elapsed += stepMillis
            val bitmap = TopWindow(this).bitmap
            val others = mutableListOf<String>()
            for (i in 0 until samples) {
                val angle = 2 * PI * i / samples
                val x = (spinner.center.x + radius * cos(angle)).toInt()
                val y = (spinner.center.y + radius * sin(angle)).toInt()
                when (val pixel = bitmap.getPixel(x, y)) {
                    spec.arc.toArgb() -> arcPoints++
                    spec.track.toArgb() -> trackPoints++
                    else -> others += "($x, $y) is ${Integer.toHexString(pixel)}"
                }
            }
            assertTrue(
                others.size <= 2,
                "at $elapsed ms of the animation the ring of the spinner is the arc colour ${Integer.toHexString(spec.arc.toArgb())} or the track colour " +
                    "${Integer.toHexString(spec.track.toArgb())} at every point but the two ends of the arc, and ${others.size} points are not: $others",
            )
        }
    } finally {
        mainClock.autoAdvance = true
    }
    assertTrue(arcPoints > 0, "the arc of the spinner is drawn in the arc colour")
    assertTrue(trackPoints > 0, "the track of the spinner is drawn in the track colour")
}

/**
 * The mask of a dialog is the surface colour with no see-through (alpha 1.0): every pixel of the dialog between its [parts] (the texts that lie
 * under the mask), except the spinner and its text [maskText], is [surface] as it is, so a glyph under the mask does not show (a dark glyph at
 * alpha 0.92 is 18 levels off the surface colour).
 */
internal fun ComposeTestRule.assertTheMaskHidesWhatLiesUnderIt(surface: Color, dark: Boolean, maskText: String, parts: List<String>) {
    val window = TopWindow(this)
    val density = density.density
    val bounds = parts.map(window::boundsOf)
    val left = bounds.minOf { it.left }.toInt()
    val top = bounds.minOf { it.top }.toInt()
    val right = bounds.maxOf { it.right }.toInt()
    val bottom = bounds.maxOf { it.bottom }.toInt()
    // The spinner stands over its text in the middle: the box of the spinner, 8 dp, and the text under it.
    val label = window.boundsOf(maskText)
    val box = SpinnerKind.K1.box.value * density
    val margin = 4 * density
    val halfWidth = maxOf(box, label.width) / 2 + margin
    val spinnerAndText = Rect(label.center.x - halfWidth, label.top - 8 * density - box - margin, label.center.x + halfWidth, label.bottom + margin)
    var checked = 0
    for (y in top..bottom) {
        for (x in left..right) {
            if (spinnerAndText.contains(Offset(x.toFloat(), y.toFloat()))) continue
            assertEquals(surface.toArgb(), window.bitmap.getPixel(x, y), "the mask lets the dialog show through at ($x, $y), dark=$dark")
            checked++
        }
    }
    // The title, the lines, and the buttons cover most of this part of the dialog: a check of a few pixels is no check.
    assertTrue(checked > 20_000, "pixels checked: $checked")
}

/** The layout tests of the page and of its dialogs: the page of the last month opens from the home page. */
abstract class ReconciliationLayoutScreenTest(phone: Phone) : LayoutScreenTest(phone) {
    protected val lastMonth: YearMonth get() = today.yearMonth.previous()
    protected val lastMonthText: String get() = ReconciliationPageTexts.monthText(lastMonth)

    protected fun openPage(dark: Boolean = false) {
        open(dark)
        tap("對帳")
        waitFor(lastMonthText)
        settle()
    }

    /** The actual amount of [target] for the last month. */
    protected fun saveActual(s: AccountingServices, target: ReconciliationTarget, actual: Long) {
        s.reconciliation.saveActual(target, lastMonth, actual, today)
    }
}

/**
 * The end of a catch-up that made records, with the reconciliation page open in the whole app. The run of the catch-up is the coordinator of
 * the app with a body that saves a record in the last month, as the records of a recurring rule do.
 */
abstract class ReconciliationCatchUpScreenTest {
    // A tall phone: the page shows its cards without scrolling, so every text is in the tree.
    private val phone = Phone(360, 2400, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = layoutComposeRule()

    protected val app: AppContainer by lazy { AppContainer(ApplicationProvider.getApplicationContext<Application>()) }
    protected val today = systemToday()
    protected val lastMonth = today.yearMonth.previous()
    protected val lastMonthText = ReconciliationPageTexts.monthText(lastMonth)
    protected lateinit var accountId: String

    protected companion object {
        const val WAIT_MS = 30_000L
    }

    protected fun shows(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    protected fun waitForText(text: String) = compose.waitUntil(WAIT_MS) { shows(text) }

    protected fun controls(label: String) = compose.onAllNodes(hasClickAction() and (hasText(label) or hasContentDescription(label)))

    protected fun tap(label: String) {
        controls(label)[0].performClick()
        compose.waitForIdle()
    }

    /** Shows the app on the reconciliation page of the last month; [ready] is the text of the card that the page shows when it is loaded. */
    protected fun openThePage(ready: String) {
        compose.setContent { AccountingAppTheme(dark = false) { AppRoot(app) } }
        waitForText("新增紀錄")
        tap("對帳")
        waitForText(lastMonthText)
        waitForText(ready)
        compose.waitForIdle()
    }

    /** A catch-up run that saves one record of 300 in the last month (the month of the page) and ends with one generated record. */
    protected fun aCatchUpRunThatSavesARecordInTheLastMonth() {
        val started = app.catchUp.start(CoroutineScope(Job() + Dispatchers.Default)) {
            app.db { s ->
                s.transactions.add(
                    TransactionDraft(
                        TransactionType.INCOME, CalendarDate(lastMonth.year, lastMonth.month, 10), 300, accountId,
                        categoryId = s.categories.list(CategoryType.INCOME).first().id,
                    ),
                )
                CatchUpResult.Done(1)
            }
        }
        assertTrue(started, "the run of the catch-up started")
    }
}
