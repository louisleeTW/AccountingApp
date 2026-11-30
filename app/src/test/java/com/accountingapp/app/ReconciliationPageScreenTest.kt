package com.accountingapp.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import android.view.KeyEvent
import androidx.compose.ui.test.isRoot
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.app.theme.LoadingSite
import com.accountingapp.app.theme.SpinnerKind
import com.accountingapp.app.theme.loadingCardStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.accountingapp.domain.reconciliation.ReconciliationStatus
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.accountingapp.app.theme.TealFinanceExtraColors
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceExtraColors
import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.reconciliation.InMemoryReconciliationRepository
import com.accountingapp.domain.reconciliation.ReconciliationEntry
import com.accountingapp.domain.reconciliation.ReconciliationKey
import com.accountingapp.domain.reconciliation.ReconciliationRepository
import com.accountingapp.domain.reconciliation.ReconciliationService
import com.accountingapp.domain.reconciliation.ReconciliationStatusTracker
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.PageKind
import com.accountingapp.presentation.QUERY_FAILED_MESSAGE
import com.accountingapp.presentation.SnackbarPlacement
import com.accountingapp.presentation.SnackbarStyle
import com.accountingapp.presentation.snackbarPlacement
import com.accountingapp.presentation.takesKeyboardInset
import com.accountingapp.presentation.ReconciliationAction
import com.accountingapp.presentation.ReconciliationPageModel
import com.accountingapp.presentation.ReconciliationPageState
import com.accountingapp.presentation.ReconciliationPageTexts
import com.accountingapp.presentation.ReconciliationRowItem
import com.accountingapp.presentation.UserMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A status store whose reads and writes can be told to fail, and then to work again. */
internal class FlakyEntries(private val inner: ReconciliationRepository = InMemoryReconciliationRepository()) : ReconciliationRepository {
    var failReads = false
    var failSaves = false

    override fun get(key: ReconciliationKey): ReconciliationEntry? = inner.get(key)

    override fun getAll(): List<ReconciliationEntry> = inner.getAll()

    override fun getOfMonth(month: YearMonth): List<ReconciliationEntry> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getOfMonth(month)
    }

    override fun save(entry: ReconciliationEntry) {
        if (failSaves) throw IllegalStateException("write failed")
        inner.save(entry)
    }
}

/**
 * The services of the reconciliation page over in-memory stores, today 2026/11/05 (so the page opens on 2026/10), with the objects of the
 * frames: the account 活存 (NT$ 11,700), the card 玉山卡 with the closing day 15 (NT$ 3,200), and the card 國泰卡 with none (NT$ 1,300).
 */
internal class ReconciliationScreenWorld(withFrameObjects: Boolean = true) {
    var today = CalendarDate(2026, 11, 5)
    val accountRepo = InMemoryAccountRepository()
    val cardRepo = InMemoryCardRepository()
    val paymentRepo = InMemoryCardPaymentRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val transactionRepo = InMemoryTransactionRepository()
    val pointsRepo = InMemoryPointsRecordRepository()
    val entries = FlakyEntries()
    val tracker = ReconciliationStatusTracker(entries, accountRepo)
    val accounts = AccountService(accountRepo, pointsRepo, cardRepo)
    val cards = CardService(cardRepo, accountRepo)
    val categories = CategoryService(categoryRepo)
    val transactions: TransactionService
    val reconciliation: ReconciliationService

    init {
        categories.ensureFixedCategories()
        transactions = TransactionService(
            transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = InMemoryStoreRepository(), cards = cardRepo,
            payments = paymentRepo, pointsRecords = pointsRepo, reconciliation = tracker,
        )
        reconciliation = ReconciliationService(entries, accountRepo, cardRepo, categoryRepo, transactionRepo, paymentRepo, pointsRepo, transactions)
    }

    lateinit var current: Account
    lateinit var esun: Card
    lateinit var cathay: Card

    init {
        if (withFrameObjects) {
            current = accounts.create("活存", AccountType.CURRENT, 11_700)
            esun = cards.create(CardDraft("玉山卡", current.id, closingDay = 15, initialUnpaid = 3_200))
            cathay = cards.create(CardDraft("國泰卡", current.id, initialUnpaid = 1_300))
        }
    }

    val october = YearMonth(2026, 10)

    fun model(): ReconciliationPageModel = ReconciliationPageModel(reconciliation) { today }

    fun target(account: Account) = ReconciliationTarget.OfAccount(account.id)

    fun target(card: Card) = ReconciliationTarget.OfCard(card.id)

    /** Saves [amount] as the actual amount of [card] for October; the month is reconciled when it equals the book amount. */
    fun saveActual(card: Card, amount: Long, month: YearMonth = october) {
        reconciliation.saveActual(target(card), month, amount, today)
    }

    fun saveActual(account: Account, amount: Long, month: YearMonth = october) {
        reconciliation.saveActual(target(account), month, amount, today)
    }

    fun archive(card: Card) {
        cardRepo.save(cardRepo.get(card.id)!!.copy(archived = true))
    }

    /** A record in October on [account]: it changes the book amount, and the tracker sets a reconciled month back to not reconciled. */
    fun income(account: Account, amount: Long, date: CalendarDate = CalendarDate(2026, 10, 20)): Transaction =
        transactions.add(
            TransactionDraft(
                TransactionType.INCOME, date, amount, account.id, categoryId = categories.list(CategoryType.INCOME).first().id,
            ),
        )
}

/**
 * What the reconciliation page draws and what a tap on it does (每月對帳-對帳.md: 對帳, 取消對帳 Dialog, 窄版呈現; 首頁總覽.md 使用流程
 * step 6; frames `stage-4 對帳 ...` and `stage-4 取消對帳 ...`). The rules themselves are asserted in `ReconciliationPageModelTest` of
 * `:shared`; here the screen takes the state of the model as it is and decides what to draw. A handler of [ReconciliationScreenActions] is
 * the code that a tap on the screen runs.
 */
class ReconciliationPageScreenTest {
    private val world = ReconciliationScreenWorld()

    private open class InlineRunner : BlockingRunner {
        override suspend fun <T> run(block: () -> T): T = block()
    }

    /** Holds each call before its block runs while [gate] is not complete: the test reads the wait state meanwhile. */
    private class GatedRunner : InlineRunner() {
        var gate: CompletableDeferred<Unit>? = null
        var calls = 0

        override suspend fun <T> run(block: () -> T): T {
            calls++
            gate?.await()
            return block()
        }
    }

    /**
     * Runs each block at once and then holds its result while [hold] is not complete: the read of the action is done, and a record that
     * the test saves meanwhile lands after it, so only a later read can show it.
     */
    private class HeldRunner : InlineRunner() {
        var hold: CompletableDeferred<Unit>? = null
        var calls = 0

        override suspend fun <T> run(block: () -> T): T {
            calls++
            val result = block()
            hold?.await()
            return result
        }
    }

    /** A runner that fails before the block runs while [fail] is set, as a database that does not open does. */
    private class SwitchableRunner : InlineRunner() {
        var fail = false

        override suspend fun <T> run(block: () -> T): T {
            if (fail) throw IllegalStateException("db closed")
            return block()
        }
    }

    private fun launchNow(block: suspend () -> Unit): Job = CoroutineScope(Job() + Dispatchers.Unconfined).launch { block() }

    private class Harness(
        val actions: ReconciliationScreenActions,
        val screen: ReconciliationScreenState,
        val shown: MutableList<Pair<String, Boolean>>,
    ) {
        val state get() = screen.page
    }

    private fun harness(runner: BlockingRunner = InlineRunner(), model: () -> ReconciliationPageModel = { world.model() }): Harness {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = ReconciliationScreenState(reconciliationEntering(world.today)) { text, isError -> shown += text to isError }
        val actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner)
        runBlocking { actions.enter { model() } }
        return Harness(actions, screen, shown)
    }

    private fun Harness.row(name: String): ReconciliationRowItem = state.rows.first { it.name == name }

    // ---- the first open: the page opens on the last month and goes back to it ----

    @Test
    fun theFirstOpenShowsTheLoadingStateOfTheLastMonthBeforeAnyRead() {
        val entering = reconciliationEntering(world.today)

        assertTrue(entering.loading)
        assertEquals(YearMonth(2026, 10), entering.month)
        assertEquals("2026/10", entering.monthText)
        assertEquals(emptyList(), entering.rows)
        assertEquals(ReconciliationArea.Loading, reconciliationPageParts(entering).area)
    }

    @Test
    fun theStateBeforeTheModelExistsIsTheSameValueAsTheFirstStateOfTheModel() {
        assertEquals(world.model().state, reconciliationEntering(world.today))
    }

    @Test
    fun theHomeOpensTheEnteringStateOnTheMonthBeforeTheMonthOfTodayAlsoInJanuary() {
        val january = reconciliationEntering(CalendarDate(2027, 1, 20))

        assertEquals("2026/12", january.monthText)
    }

    @Test
    fun theEntryReadsTheLastMonthAndShowsItsObjects() {
        val h = harness()

        assertFalse(h.state.loading)
        assertEquals("2026/10", h.state.monthText)
        assertEquals(listOf("活存", "國泰卡", "玉山卡"), h.state.rows.map { it.name })
        assertEquals(emptyList(), h.shown)
    }

    @Test
    fun theEntryShowsTheLoadingStateBeforeTheRowsComeAndThenTheRows() {
        val gated = GatedRunner().apply { gate = CompletableDeferred() }
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = ReconciliationScreenState(reconciliationEntering(world.today)) { text, isError -> shown += text to isError }
        val actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), gated)

        val entering = launchNow { actions.enter { world.model() } }
        val whileReading = screen.page
        gated.gate!!.complete(Unit)
        runBlocking { entering.join() }

        assertTrue(whileReading.loading)
        assertEquals(ReconciliationArea.Loading, reconciliationPageParts(whileReading).area)
        assertFalse(screen.page.loading)
        assertEquals(ReconciliationArea.Rows, reconciliationPageParts(screen.page).area)
    }

    @Test
    fun theReturnToThePageShowsTheLastMonthAgainAndNotTheMonthThatWasChosenBefore() {
        val h = harness()
        h.actions.previousMonth()
        h.actions.previousMonth()
        val monthBeforeTheReturn = h.state.monthText

        // The page is left and entered again: a new entry of the same screen state and model, as the app does for the next visit.
        runBlocking { h.actions.enter { world.model() } }

        assertEquals("2026/08", monthBeforeTheReturn)
        assertEquals("2026/10", h.state.monthText)
        assertFalse(h.state.loading)
    }

    @Test
    fun theEntryOfALaterDayOfTheNextMonthOpensOnTheNewLastMonth() {
        world.today = CalendarDate(2026, 12, 2)
        val h = harness()

        assertEquals("2026/11", h.state.monthText)
    }

    // ---- the end of a catch-up that made records: the open page reads its month again ----

    @Test
    fun aCatchUpThatMadeARecordShowsAReconciledObjectAsNotReconciledWithTheEditIconAndTheAdjustmentButton() {
        world.saveActual(world.current, 11_700)
        val h = harness()
        assertTrue(h.row("活存").reconciled)
        assertEquals(ReconciliationAction.UNDO, reconciliationCardContent(h.row("活存")).icon)
        // The record of a recurring rule that the catch-up saved in the reconciled month.
        world.income(world.current, 50)

        h.actions.reloadAfterCatchUp()

        val card = reconciliationCardContent(h.row("活存"))
        assertEquals("未對帳", card.statusText)
        assertFalse(card.reconciled)
        assertEquals(ReconciliationAction.EDIT, card.icon)
        assertEquals("建立調整紀錄", card.adjustmentLabel)
        assertEquals("NT$ 11,750", h.row("活存").bookAmountText)
        assertEquals(emptyList(), h.shown)
    }

    @Test
    fun theReloadReadsThroughTheRunnerOffTheMainThreadAndKeepsTheMonthThatWasChosen() {
        val gated = GatedRunner()
        val h = harness(gated)
        h.actions.previousMonth()
        val callsBefore = gated.calls
        world.income(world.current, 25, CalendarDate(2026, 9, 10))

        h.actions.reloadAfterCatchUp()

        assertEquals("2026/09", h.state.monthText)
        assertEquals(callsBefore + 1, gated.calls)
        assertEquals("NT$ 11,725", h.row("活存").bookAmountText)
        assertFalse(h.state.loading)
    }

    @Test
    fun theRowsStayOnTheScreenWhileTheReloadReads() {
        val gated = GatedRunner()
        val h = harness(gated)
        world.income(world.current, 50)
        gated.gate = CompletableDeferred()

        val reloading = launchNow { h.actions.reloadAfterCatchUp() }
        val whileReading = h.state
        gated.gate!!.complete(Unit)
        runBlocking { reloading.join() }

        assertFalse(whileReading.loading)
        assertEquals(ReconciliationArea.Rows, reconciliationPageParts(whileReading).area)
        assertEquals("NT$ 11,700", whileReading.rows.first { it.name == "活存" }.bookAmountText)
        assertEquals("NT$ 11,750", h.row("活存").bookAmountText)
    }

    @Test
    fun aReloadWhileTheCancelDialogIsOpenChangesNothingAndReadsNothing() {
        world.saveActual(world.current, 11_700)
        val gated = GatedRunner()
        val h = harness(gated)
        h.actions.undo(h.row("活存").key)
        val withDialog = h.state
        world.income(world.current, 50)
        val callsBefore = gated.calls

        h.actions.reloadAfterCatchUp()

        assertNotNull(withDialog.cancelDialog)
        assertEquals(withDialog, h.state)
        assertEquals(callsBefore, gated.calls)
        assertEquals(emptyList(), h.shown)
    }

    @Test
    fun aReloadWhileTheCancelWriteRunsDoesNotLoseTheCancel() {
        world.saveActual(world.current, 11_700)
        val gated = GatedRunner()
        val h = harness(gated)
        h.actions.undo(h.row("活存").key)
        gated.gate = CompletableDeferred()
        val cancelling = launchNow { h.actions.confirmUndo() }
        val whileTheWriteRuns = h.state

        h.actions.reloadAfterCatchUp()
        gated.gate!!.complete(Unit)
        runBlocking { cancelling.join() }

        assertTrue(whileTheWriteRuns.cancelDialog!!.saving)
        assertNull(h.state.cancelDialog)
        assertEquals("未對帳", h.row("活存").statusText)
        assertEquals(listOf("取消成功，此對象(活存)已改為未對帳。" to false), h.shown)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.reconciliation.rowOf(world.target(world.current), world.october).status)
    }

    @Test
    fun aFailedReadOfTheReloadKeepsTheRowsAndHandsTheQueryFailureToTheSnackbarOnce() {
        val h = harness()
        val rows = h.state.rows
        world.entries.failReads = true

        h.actions.reloadAfterCatchUp()

        assertEquals(rows, h.state.rows)
        assertFalse(h.state.loading)
        assertEquals(listOf(QUERY_FAILED_MESSAGE to true), h.shown)
    }

    @Test
    fun aReloadBeforeThePageIsEnteredDoesNothing() {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = ReconciliationScreenState(reconciliationEntering(world.today)) { text, isError -> shown += text to isError }
        val actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), object : BlockingRunner {
            override suspend fun <T> run(block: () -> T): T = block()
        })
        val entering = screen.page

        actions.reloadAfterCatchUp()

        assertEquals(entering, screen.page)
        assertEquals(emptyList(), shown)
    }

    // ---- a reload that is asked while an action runs is remembered and read once when the action ends ----
    // The pairs of {reload} with: the first load, a tap on a card (edit, 建立調整紀錄, undo), a month switch, the cancel write (it ends
    // well, or it fails and the dialog is cancelled), an earlier reload, and the page left. The input save is not on this page until
    // subtask 33; its pair is asserted in `ReconciliationPageModelTest` of `:shared`.

    /** Starts [act] with the read of the action held, saves the record of a catch-up of 50 on 活存 in October, asks a reload, and ends the hold. */
    private fun Harness.reloadWhile(held: HeldRunner, act: () -> Unit) {
        held.hold = CompletableDeferred()
        act()
        world.income(world.current, 50)
        actions.reloadAfterCatchUp()
        held.hold!!.complete(Unit)
    }

    @Test
    fun aReloadAskedWhileTheFirstLoadRunsIsReadWhenTheLoadEnds() {
        val held = HeldRunner().apply { hold = CompletableDeferred() }
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = ReconciliationScreenState(reconciliationEntering(world.today)) { text, isError -> shown += text to isError }
        val actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), held)
        val entering = launchNow { actions.enter { world.model() } }

        world.income(world.current, 50)
        actions.reloadAfterCatchUp()
        val whileLoading = screen.page
        val callsWhileLoading = held.calls
        held.hold!!.complete(Unit)
        runBlocking { entering.join() }

        assertTrue(whileLoading.loading)
        assertEquals(1, callsWhileLoading, "no read starts beside the first load")
        assertEquals("NT$ 11,750", screen.page.rows.first { it.name == "活存" }.bookAmountText)
        assertEquals(2, held.calls)
        assertEquals(emptyList(), shown)
    }

    @Test
    fun aReloadAskedWhileTheTapOnEditRunsWaitsForTheInputDialogAndIsReadWhenTheDialogIsCancelled() {
        val held = HeldRunner()
        val h = harness(held)

        h.reloadWhile(held) { h.actions.edit(h.row("活存").key) }
        val withTheDialog = h.state
        h.actions.cancelInput()

        assertNotNull(withTheDialog.inputDialog)
        assertEquals("NT$ 11,700", withTheDialog.rows.first { it.name == "活存" }.bookAmountText)
        assertNull(h.state.inputDialog)
        assertEquals("NT$ 11,750", h.row("活存").bookAmountText)
        assertEquals(emptyList(), h.shown)
    }

    @Test
    fun aReloadAskedWhileTheTapOnTheAdjustmentButtonRunsWaitsForTheAdjustmentDialogAndIsReadWhenTheDialogIsCancelled() {
        world.saveActual(world.current, 11_600)
        val held = HeldRunner()
        val h = harness(held)

        h.reloadWhile(held) { h.actions.adjust(h.row("活存").key) }
        val withTheDialog = h.state
        h.actions.cancelAdjust()

        assertNotNull(withTheDialog.adjustmentDialog)
        assertEquals("NT$ 11,700", withTheDialog.rows.first { it.name == "活存" }.bookAmountText)
        assertNull(h.state.adjustmentDialog)
        assertEquals("NT$ 11,750", h.row("活存").bookAmountText)
        assertEquals("-NT$ 150", h.row("活存").differenceText)
    }

    @Test
    fun aReloadAskedWhileTheTapOnUndoRunsWaitsForTheDialogAndIsReadWhenTheDialogIsCancelled() {
        world.saveActual(world.current, 11_700)
        val held = HeldRunner()
        val h = harness(held)

        h.reloadWhile(held) { h.actions.undo(h.row("活存").key) }
        val withTheDialog = h.state
        h.actions.cancelUndo()

        assertNotNull(withTheDialog.cancelDialog)
        assertEquals("已對帳", withTheDialog.rows.first { it.name == "活存" }.statusText)
        assertNull(h.state.cancelDialog)
        assertEquals("未對帳", h.row("活存").statusText)
        assertEquals("NT$ 11,750", h.row("活存").bookAmountText)
    }

    @Test
    fun aReloadAskedWhileAMonthSwitchLoadsIsReadWhenTheSwitchEnds() {
        val held = HeldRunner()
        val h = harness(held)
        held.hold = CompletableDeferred()
        h.actions.previousMonth()
        world.income(world.current, 25, CalendarDate(2026, 9, 10))

        h.actions.reloadAfterCatchUp()
        held.hold!!.complete(Unit)

        assertEquals("2026/09", h.state.monthText)
        assertEquals("NT$ 11,725", h.row("活存").bookAmountText)
    }

    @Test
    fun aReloadAskedWhileTheCancelWriteRunsIsReadWhenTheWriteEndsAndTheCancelIsKept() {
        world.saveActual(world.current, 11_700)
        val held = HeldRunner()
        val h = harness(held)
        h.actions.undo(h.row("活存").key)
        val callsBefore = held.calls
        var callsWhileWriting = 0

        h.reloadWhile(held) {
            h.actions.confirmUndo()
            h.actions.reloadAfterCatchUp()
            callsWhileWriting = held.calls
        }

        assertEquals(callsBefore + 1, callsWhileWriting, "no read starts beside the cancel write")
        assertEquals(callsBefore + 2, held.calls)
        assertNull(h.state.cancelDialog)
        assertEquals("未對帳", h.row("活存").statusText)
        assertEquals("NT$ 11,750", h.row("活存").bookAmountText)
        assertEquals(listOf("取消成功，此對象(活存)已改為未對帳。" to false), h.shown)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.reconciliation.rowOf(world.target(world.current), world.october).status)
    }

    @Test
    fun aReloadAskedWhileACancelWriteFailsWaitsWhileTheDialogStaysAndIsReadWhenItIsCancelled() {
        world.saveActual(world.current, 11_700)
        val held = HeldRunner()
        val h = harness(held)
        h.actions.undo(h.row("活存").key)
        world.entries.failSaves = true

        h.reloadWhile(held) {
            h.actions.confirmUndo()
            // The write has failed; the record of the catch-up is saved next.
            world.entries.failSaves = false
        }
        val afterTheFailure = h.state
        val callsWithTheDialog = held.calls
        h.actions.cancelUndo()

        assertNotNull(afterTheFailure.cancelDialog)
        assertEquals("NT$ 11,700", afterTheFailure.rows.first { it.name == "活存" }.bookAmountText)
        assertEquals("NT$ 11,750", h.row("活存").bookAmountText)
        assertEquals(callsWithTheDialog + 1, held.calls)
    }

    @Test
    fun manyReloadsAskedWhileAReloadRunsGiveOneMoreRead() {
        val held = HeldRunner()
        val h = harness(held)
        val callsBefore = held.calls
        held.hold = CompletableDeferred()
        h.actions.reloadAfterCatchUp()
        world.income(world.current, 50)

        h.actions.reloadAfterCatchUp()
        h.actions.reloadAfterCatchUp()
        held.hold!!.complete(Unit)

        assertEquals("NT$ 11,750", h.row("活存").bookAmountText)
        assertEquals(callsBefore + 2, held.calls)
    }

    @Test
    fun aReloadAskedAfterThePageIsLeftWhileATapRunsReadsNothing() {
        val held = HeldRunner()
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = ReconciliationScreenState(reconciliationEntering(world.today)) { text, isError -> shown += text to isError }
        val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
        val actions = ReconciliationScreenActions(screen, scope, held)
        runBlocking { actions.enter { world.model() } }
        held.hold = CompletableDeferred()
        actions.edit(screen.page.rows.first { it.name == "活存" }.key)
        val callsBefore = held.calls

        // The page leaves the composition: its scope is cancelled.
        scope.cancel()
        world.income(world.current, 50)
        actions.reloadAfterCatchUp()
        held.hold!!.complete(Unit)

        assertEquals(callsBefore, held.calls)
        assertEquals("NT$ 11,700", screen.page.rows.first { it.name == "活存" }.bookAmountText)
        assertEquals(emptyList(), shown)
    }

    // ---- the page in the app root ----

    @Test
    fun theReconciliationPageIsAPageWithNoBottomBarThatTakesTheSnackbarPlacementOfTheCardPageAndNoKeyboardInset() {
        val kind = Page.Reconciliation.kind()

        assertEquals(PageKind.CardPage, kind)
        assertEquals(SnackbarPlacement(SnackbarStyle.STANDARD, bottomOffsetDp = 16), snackbarPlacement(kind))
        assertFalse(kind.takesKeyboardInset())
        assertTrue(kind.reloadsAfterCatchUp)
    }

    // ---- the page decisions: area, title, switcher ----

    @Test
    fun theAreaIsLoadingWhileTheStateLoadsAndHoldsNoRow() {
        val gated = GatedRunner()
        val h = harness(gated)
        gated.gate = CompletableDeferred()
        val reading = launchNow { h.actions.previousMonth() }
        val whileReading = h.state
        gated.gate!!.complete(Unit)
        runBlocking { reading.join() }

        assertTrue(whileReading.loading)
        assertEquals(emptyList(), whileReading.rows)
        assertEquals(ReconciliationArea.Loading, reconciliationPageParts(whileReading).area)
    }

    @Test
    fun loadingWinsOverRowsAndOverTheEmptyTextWhateverTheStateHolds() {
        val withRows = harness().state

        assertEquals(ReconciliationArea.Loading, reconciliationPageParts(withRows.copy(loading = true)).area)
        assertEquals(ReconciliationArea.Loading, reconciliationPageParts(withRows.copy(loading = true, rows = emptyList(), emptyText = "尚無可對帳的帳戶或信用卡")).area)
        assertEquals(ReconciliationArea.Rows, reconciliationPageParts(withRows.copy(emptyText = "尚無可對帳的帳戶或信用卡")).area)
    }

    @Test
    fun theAreaIsRowsForALoadedMonthWithObjects() {
        val h = harness()

        assertEquals(ReconciliationArea.Rows, reconciliationPageParts(h.state).area)
        assertNull(reconciliationPageParts(h.state).emptyText)
    }

    @Test
    fun theAreaIsTheEmptyTextForALoadedMonthWithNoObject() {
        val empty = ReconciliationScreenWorld(withFrameObjects = false)
        val state = empty.model().apply { open(); load() }.state

        val parts = reconciliationPageParts(state)

        assertEquals(ReconciliationArea.Empty, parts.area)
        assertEquals("尚無可對帳的帳戶或信用卡", parts.emptyText)
    }

    @Test
    fun theAreaIsBlankAfterAFirstLoadThatFailed() {
        world.entries.failReads = true
        val h = harness()

        val parts = reconciliationPageParts(h.state)

        assertEquals(ReconciliationArea.Blank, parts.area)
        assertNull(parts.emptyText)
        assertEquals("2026/10", parts.switcher.monthText)
    }

    @Test
    fun theTitleOfThePageIsTheTextOfTheFrame() {
        assertEquals("對帳", reconciliationPageParts(harness().state).title)
        assertEquals("對帳", ReconciliationScreenTexts.TITLE)
    }

    @Test
    fun theSwitcherShowsTheMonthAndBothHintsBeforeTheCurrentMonth() {
        val parts = reconciliationPageParts(harness().state).switcher

        assertEquals("2026/10", parts.monthText)
        assertEquals("上個月", parts.previousTitle)
        assertEquals("下個月", parts.nextTitle)
        assertTrue(parts.nextEnabled)
    }

    @Test
    fun theSwitcherOfTheCurrentMonthDisablesTheNextMonthAndShowsNoHintForIt() {
        val h = harness()
        h.actions.nextMonth()

        val parts = reconciliationPageParts(h.state).switcher

        assertEquals("2026/11", parts.monthText)
        assertEquals("上個月", parts.previousTitle)
        assertNull(parts.nextTitle)
        assertFalse(parts.nextEnabled)
    }

    // ---- the month switch ----

    @Test
    fun aTapOnThePreviousMonthShowsTheMonthBeforeWithItsObjects() {
        val h = harness()

        h.actions.previousMonth()

        assertEquals("2026/09", h.state.monthText)
        assertFalse(h.state.loading)
        assertEquals(3, h.state.rows.size)
    }

    @Test
    fun aTapOnTheNextMonthAtTheCurrentMonthStartsNothing() {
        val h = harness()
        h.actions.nextMonth()
        val atCurrent = h.state

        h.actions.nextMonth()

        assertEquals(atCurrent, h.state)
        assertEquals("2026/11", h.state.monthText)
    }

    @Test
    fun aRefusedTapOnTheNextMonthStartsNoReadAtAll() {
        val gated = GatedRunner()
        val h = harness(gated)
        h.actions.nextMonth()
        val callsAtCurrent = gated.calls

        h.actions.nextMonth()

        assertEquals(callsAtCurrent, gated.calls)
    }

    @Test
    fun aMonthSwitchShowsTheLoadingStateWithNoRowsUntilTheReadEnds() {
        val gated = GatedRunner()
        val h = harness(gated)
        gated.gate = CompletableDeferred()

        val reading = launchNow { h.actions.previousMonth() }
        val whileReading = h.state
        gated.gate!!.complete(Unit)
        runBlocking { reading.join() }

        assertEquals("2026/09", whileReading.monthText)
        assertTrue(whileReading.loading)
        assertEquals(emptyList(), whileReading.rows)
        assertEquals("2026/09", h.state.monthText)
        assertEquals(3, h.state.rows.size)
    }

    @Test
    fun aFailedSwitchKeepsThePreviousContentGoesBackToItsMonthAndShowsTheQueryFailureOnce() {
        val h = harness()
        world.entries.failReads = true

        h.actions.previousMonth()

        assertEquals("2026/10", h.state.monthText)
        assertEquals(3, h.state.rows.size)
        assertEquals(listOf(QUERY_FAILED_MESSAGE to true), h.shown)
        assertEquals("查詢失敗，請重新操作。", QUERY_FAILED_MESSAGE)
    }

    @Test
    fun afterAFailedSwitchTheSwitchCanBeTriedAgain() {
        val h = harness()
        world.entries.failReads = true
        h.actions.previousMonth()
        world.entries.failReads = false

        h.actions.previousMonth()

        assertEquals("2026/09", h.state.monthText)
        assertEquals(1, h.shown.size)
    }

    @Test
    fun aFailedFirstLoadShowsNoRowKeepsTheDefaultMonthAndShowsTheQueryFailure() {
        world.entries.failReads = true
        val h = harness()

        assertEquals("2026/10", h.state.monthText)
        assertEquals(emptyList(), h.state.rows)
        assertFalse(h.state.loading)
        assertEquals(listOf(QUERY_FAILED_MESSAGE to true), h.shown)
    }

    @Test
    fun theSameFailureShowsAgainOnASecondFailedSwitch() {
        val h = harness()
        world.entries.failReads = true

        h.actions.previousMonth()
        h.actions.previousMonth()

        assertEquals(listOf(QUERY_FAILED_MESSAGE to true, QUERY_FAILED_MESSAGE to true), h.shown)
    }

    // ---- an error that no model caught ----

    @Test
    fun aDatabaseThatDoesNotOpenEndsTheLoadingAndShowsTheQueryFailureOnce() {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = ReconciliationScreenState(reconciliationEntering(world.today)) { text, isError -> shown += text to isError }
        val actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), InlineRunner())

        runBlocking { actions.enter { throw IllegalStateException("database did not open") } }

        assertFalse(screen.page.loading)
        assertEquals(ReconciliationArea.Blank, reconciliationPageParts(screen.page).area)
        assertEquals("2026/10", screen.page.monthText)
        assertEquals(listOf(QUERY_FAILED_MESSAGE to true), shown)
    }

    // ---- the cards: texts of every column, state by state ----

    private fun content(item: ReconciliationRowItem) = reconciliationCardContent(item)

    private fun values(content: ReconciliationCardContent): List<Pair<String, String>> =
        content.rows.filterIsInstance<ReconciliationDataRow.Value>().map { it.label to it.value }

    @Test
    fun theLabelsOfTheDataRowsAreTheTextsOfTheFrame() {
        assertEquals("比對日", ReconciliationScreenTexts.COMPARE_DATE_LABEL)
        assertEquals("帳面金額", ReconciliationScreenTexts.BOOK_AMOUNT_LABEL)
        assertEquals("實際金額", ReconciliationScreenTexts.ACTUAL_AMOUNT_LABEL)
        assertEquals("差額", ReconciliationScreenTexts.DIFFERENCE_LABEL)
        assertEquals("對帳日期", ReconciliationScreenTexts.RECONCILE_DATE_LABEL)
        assertEquals("處理中", ReconciliationScreenTexts.PROCESSING)
    }

    @Test
    fun anAccountWithNoActualAmountShowsTheFiveRowsOfFrame260_3AndOnlyTheEditIcon() {
        val c = content(harness().row("活存"))

        assertEquals("活存", c.name)
        assertEquals("活存", c.nameTooltip)
        assertEquals("帳戶", c.kindText)
        assertEquals("未對帳", c.statusText)
        assertFalse(c.reconciled)
        assertEquals(
            listOf("比對日" to "2026/10/31", "帳面金額" to "NT$ 11,700", "實際金額" to "-", "差額" to "-", "對帳日期" to "-"),
            values(c),
        )
        assertEquals(ReconciliationAction.EDIT, c.icon)
        assertNull(c.adjustmentLabel)
    }

    @Test
    fun aCardWithADifferenceShowsTheAdjustmentButtonAndTheBoldDifferenceOfFrame260_3() {
        world.saveActual(world.esun, 3_300)
        val c = content(harness().row("玉山卡"))

        assertEquals("信用卡", c.kindText)
        assertEquals(
            listOf("比對日" to "2026/10/15", "帳面金額" to "NT$ 3,200", "實際金額" to "NT$ 3,300", "差額" to "NT$ 100", "對帳日期" to "-"),
            values(c),
        )
        assertEquals("建立調整紀錄", c.adjustmentLabel)
        assertEquals(ReconciliationAction.EDIT, c.icon)
        assertEquals(
            ReconciliationValueRole.Strong,
            c.rows.filterIsInstance<ReconciliationDataRow.Value>().first { it.label == "差額" }.role,
        )
    }

    @Test
    fun aMonthWithAnActualAmountAndNoDifferenceShowsOnlyTheEditIcon() {
        world.saveActual(world.current, 11_700)
        world.income(world.current, 100, CalendarDate(2026, 10, 20))
        world.saveActual(world.current, 11_800, YearMonth(2026, 10))
        world.reconciliation.cancel(world.target(world.current), world.october)
        val c = content(harness().row("活存"))

        assertEquals("NT$ 0", values(c).first { it.first == "差額" }.second)
        assertNull(c.adjustmentLabel)
        assertEquals(ReconciliationAction.EDIT, c.icon)
        assertEquals("未對帳", c.statusText)
    }

    @Test
    fun aReconciledObjectShowsTheUndoIconNoButtonAndTheReconcileDateOfFrame261_2() {
        world.saveActual(world.current, 11_700)
        val c = content(harness().row("活存"))

        assertEquals("已對帳", c.statusText)
        assertTrue(c.reconciled)
        assertEquals(ReconciliationAction.UNDO, c.icon)
        assertNull(c.adjustmentLabel)
        assertEquals(
            listOf("比對日" to "2026/10/31", "帳面金額" to "NT$ 11,700", "實際金額" to "NT$ 11,700", "差額" to "NT$ 0", "對帳日期" to "2026/11/05"),
            values(c),
        )
    }

    @Test
    fun aReconciledObjectWithADifferenceDrawsTheDifferenceInTheWarningRole() {
        val item = harness().row("活存").copy(differenceWarning = true, statusText = "已對帳", reconciled = true, actions = listOf(ReconciliationAction.UNDO), differenceText = "-NT$ 50")

        val difference = content(item).rows.filterIsInstance<ReconciliationDataRow.Value>().first { it.label == "差額" }

        assertEquals("-NT$ 50", difference.value)
        assertEquals(ReconciliationValueRole.Warning, difference.role)
    }

    @Test
    fun aDifferenceThatIsTooLargeShowsTheHintAsItsOwnRowRightAfterTheDifference() {
        val item = harness().row("國泰卡").copy(
            differenceText = "NT$ 1,499,999,999",
            differenceHint = ReconciliationPageTexts.DIFFERENCE_TOO_LARGE_HINT,
            actions = listOf(ReconciliationAction.EDIT),
        )

        val rows = content(item).rows

        val at = rows.indexOfFirst { it is ReconciliationDataRow.Value && it.label == "差額" }
        assertEquals(ReconciliationDataRow.Hint("差額過大，請以一般紀錄分次調整。"), rows[at + 1])
        assertEquals("對帳日期", (rows[at + 2] as ReconciliationDataRow.Value).label)
        assertEquals(6, rows.size)
        assertNull(content(item).adjustmentLabel)
    }

    @Test
    fun aRowWithNoHintHasNoHintRow() {
        val rows = content(harness().row("活存")).rows

        assertTrue(rows.none { it is ReconciliationDataRow.Hint })
        assertEquals(5, rows.size)
    }

    @Test
    fun aForeignAccountShowsTheAmountsInItsCurrencyAndAJapaneseAccountShowsNoDecimals() {
        val usd = world.accounts.create("美元活存帳戶", AccountType.CURRENT, 123_456, currency = Currency.USD, initialRate = ExchangeRate.parse("31.5"))
        val jpy = world.accounts.create("日本旅遊現金", AccountType.CASH, 12_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.21"))
        world.saveActual(usd, 122_256)
        world.saveActual(jpy, 12_000)
        val h = harness()

        assertEquals(
            listOf("比對日" to "2026/10/31", "帳面金額" to "USD 1,234.56", "實際金額" to "USD 1,222.56", "差額" to "-USD 12.00", "對帳日期" to "-"),
            values(content(h.row("美元活存帳戶"))),
        )
        assertEquals("建立調整紀錄", content(h.row("美元活存帳戶")).adjustmentLabel)
        assertEquals(
            listOf("比對日" to "2026/10/31", "帳面金額" to "JPY 12,000", "實際金額" to "JPY 12,000", "差額" to "JPY 0", "對帳日期" to "2026/11/05"),
            values(content(h.row("日本旅遊現金"))),
        )
    }

    @Test
    fun aCardThatIsOverpaidShowsTheMinusSignBeforeNtOfFrame261_194() {
        val overpaid = world.cards.create(CardDraft("溢繳卡", world.current.id))
        // A refund of 1,200 on a card with nothing unpaid makes the unpaid amount -1,200: the card is overpaid.
        world.transactions.add(
            TransactionDraft(
                TransactionType.INCOME, CalendarDate(2026, 10, 3), 1_200, world.current.id,
                categoryId = world.categories.list(CategoryType.INCOME).first().id, cardId = overpaid.id,
            ),
        )
        world.saveActual(overpaid, -1_000)

        val c = content(harness().row("溢繳卡"))

        assertEquals("-NT$ 1,200", values(c).first { it.first == "帳面金額" }.second)
        assertEquals("-NT$ 1,000", values(c).first { it.first == "實際金額" }.second)
        assertEquals("NT$ 200", values(c).first { it.first == "差額" }.second)
    }

    @Test
    fun aLongNameIsOneValueForTheLineAndTheTooltipHoldsTheWholeName() {
        val name = "玉山銀行活存帳戶（薪轉專用戶含年度獎金）"
        world.accounts.create(name, AccountType.CURRENT, 52_350)

        val c = content(harness().row(name))

        assertEquals(name, c.name)
        assertEquals(name, c.nameTooltip)
    }

    @Test
    fun aRowThatWasReconciledAndThenChangedByARecordShowsAsNotReconciledAgainOfFrame261_97() {
        world.saveActual(world.current, 11_700)
        world.income(world.current, 100)

        val c = content(harness().row("活存"))

        assertEquals("未對帳", c.statusText)
        assertEquals("2026/11/05", values(c).first { it.first == "對帳日期" }.second)
        assertEquals("NT$ 11,800", values(c).first { it.first == "帳面金額" }.second)
        assertEquals("NT$ 11,700", values(c).first { it.first == "實際金額" }.second)
        assertEquals("-NT$ 100", values(c).first { it.first == "差額" }.second)
        assertEquals("建立調整紀錄", c.adjustmentLabel)
        assertEquals(ReconciliationAction.EDIT, c.icon)
    }

    @Test
    fun theTitlesOfTheIconsAreTheTitlesOfTheModel() {
        assertEquals("輸入實際金額", ReconciliationAction.EDIT.label)
        assertEquals("取消對帳", ReconciliationAction.UNDO.label)
        assertEquals("建立調整紀錄", ReconciliationAction.CREATE_ADJUSTMENT.label)
    }

    @Test
    fun theColoursOfTheStatusTagAndOfTheValueFollowTheFrame() {
        val scheme = tealFinanceColorScheme(dark = false)
        val extra: TealFinanceExtraColors = tealFinanceExtraColors(dark = false)

        assertEquals(scheme.primary, reconciliationStatusColors(true, scheme).text)
        assertEquals(scheme.primary, reconciliationStatusColors(true, scheme).outline)
        assertEquals(scheme.onSurfaceVariant, reconciliationStatusColors(false, scheme).text)
        assertEquals(scheme.onSurfaceVariant, reconciliationStatusColors(false, scheme).outline)
        assertEquals(extra.warning, reconciliationValueColor(ReconciliationValueRole.Warning, scheme, extra))
        assertEquals(scheme.onSurface, reconciliationValueColor(ReconciliationValueRole.Strong, scheme, extra))
        assertEquals(scheme.onSurface, reconciliationValueColor(ReconciliationValueRole.Normal, scheme, extra))
    }

    // ---- the taps of the row: edit and the adjustment button (the dialogs of both are asserted in ReconciliationDialogsScreenTest) ----

    @Test
    fun theTapOnEditOfAnActiveObjectOpensTheInputDialogAndAMonthIconStartsNothingWhileItIsOpen() {
        val h = harness()

        h.actions.edit(h.row("活存").key)
        val afterEdit = h.state
        h.actions.previousMonth()

        assertNotNull(afterEdit.inputDialog)
        assertFalse(afterEdit.loading)
        assertEquals("2026/10", h.state.monthText)
        assertNotNull(h.state.inputDialog)
    }

    @Test
    fun theTapOnEditOfAnArchivedCardShowsTheErrorOfTheDocumentAndReloadsThePage() {
        val h = harness()
        world.archive(world.esun)

        h.actions.edit(h.row("玉山卡").key)

        assertEquals(listOf("輸入失敗，此對象(玉山卡)已封存。" to true), h.shown)
        assertEquals(listOf("活存", "國泰卡"), h.state.rows.map { it.name })
    }

    @Test
    fun theTapOnTheAdjustmentButtonOfAnObjectThatHasADifferenceOpensTheAdjustmentDialogAndAMonthIconStartsNothingWhileItIsOpen() {
        world.saveActual(world.esun, 3_300)
        val h = harness()

        h.actions.adjust(h.row("玉山卡").key)
        val afterAdjust = h.state
        h.actions.previousMonth()

        assertNotNull(afterAdjust.adjustmentDialog)
        assertEquals("2026/10", h.state.monthText)
        assertNotNull(h.state.adjustmentDialog)
    }

    @Test
    fun theTapOnTheAdjustmentButtonOfAnArchivedCardShowsTheArchivedErrorBeforeTheNoDifferenceError() {
        val h = harness()
        world.archive(world.cathay)

        h.actions.adjust(h.row("國泰卡").key)

        assertEquals(listOf("建立失敗，此對象(國泰卡)已封存。" to true), h.shown)
    }

    @Test
    fun theTapOnTheAdjustmentButtonOfAMonthWithNoActualAmountShowsTheNoDifferenceError() {
        val h = harness()

        h.actions.adjust(h.row("國泰卡").key)

        assertEquals(listOf("建立失敗，此對象(國泰卡)已沒有差額。" to true), h.shown)
    }

    // ---- the cancel dialog ----

    private fun reconciledHarness(): Harness {
        world.saveActual(world.current, 11_700)
        return harness()
    }

    @Test
    fun theTapOnUndoOfAReconciledObjectOpensTheCancelDialogWithTheTextOfFrame264_880() {
        val h = reconciledHarness()

        h.actions.undo(h.row("活存").key)

        val dialog = assertNotNull(h.state.cancelDialog)
        assertEquals("取消對帳", dialog.title)
        assertEquals("是否取消此對象(活存)在 2026/10 的對帳？取消後狀態改為未對帳，實際金額與對帳日期保留，已建立的調整紀錄不會刪除。", dialog.body)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
        assertFalse(dialog.saving)
    }

    @Test
    fun theCancelButtonClosesTheDialogAndTheObjectStaysReconciled() {
        val h = reconciledHarness()
        h.actions.undo(h.row("活存").key)

        h.actions.cancelUndo()

        assertNull(h.state.cancelDialog)
        assertEquals("已對帳", h.row("活存").statusText)
        assertEquals(emptyList(), h.shown)
    }

    @Test
    fun theConfirmSetsTheMonthBackToNotReconciledKeepsTheActualAmountAndTheDateAndShowsTheSuccessMessage() {
        val h = reconciledHarness()
        h.actions.undo(h.row("活存").key)

        h.actions.confirmUndo()

        assertNull(h.state.cancelDialog)
        val c = content(h.row("活存"))
        assertEquals("未對帳", c.statusText)
        assertEquals(ReconciliationAction.EDIT, c.icon)
        assertEquals("NT$ 11,700", values(c).first { it.first == "實際金額" }.second)
        assertEquals("2026/11/05", values(c).first { it.first == "對帳日期" }.second)
        assertEquals(listOf("取消成功，此對象(活存)已改為未對帳。" to false), h.shown)
    }

    @Test
    fun aFailedWriteKeepsTheDialogOpenWithTheFailureTextShownOnceAndTheObjectReconciled() {
        val h = reconciledHarness()
        h.actions.undo(h.row("活存").key)
        world.entries.failSaves = true

        h.actions.confirmUndo()

        val dialog = assertNotNull(h.state.cancelDialog)
        assertFalse(dialog.saving)
        assertEquals("取消對帳失敗，請重新操作。", dialog.message?.text)
        assertEquals(listOf("取消對帳失敗，請重新操作。" to true), h.shown)
        assertEquals("已對帳", h.row("活存").statusText)
    }

    @Test
    fun afterAFailedWriteTheConfirmCanBeTappedAgainAndTheSecondFailureShowsAgain() {
        val h = reconciledHarness()
        h.actions.undo(h.row("活存").key)
        world.entries.failSaves = true
        h.actions.confirmUndo()

        h.actions.confirmUndo()
        val shownAfterTwoFailures = h.shown.toList()
        world.entries.failSaves = false
        h.actions.confirmUndo()

        assertEquals(2, shownAfterTwoFailures.size)
        assertNull(h.state.cancelDialog)
        assertEquals("未對帳", h.row("活存").statusText)
        assertEquals("取消成功，此對象(活存)已改為未對帳。" to false, h.shown.last())
    }

    @Test
    fun theDialogShowsTheMaskWhileTheWriteRunsAndAFurtherTapStartsNothing() {
        val gated = GatedRunner()
        world.saveActual(world.current, 11_700)
        val h = harness(gated)
        h.actions.undo(h.row("活存").key)
        gated.gate = CompletableDeferred()
        val callsBefore = gated.calls

        val confirming = launchNow { h.actions.confirmUndo() }
        val during = h.state.cancelDialog
        h.actions.confirmUndo()
        h.actions.cancelUndo()
        val callsDuring = gated.calls
        gated.gate!!.complete(Unit)
        runBlocking { confirming.join() }

        assertEquals(true, during?.saving)
        assertEquals(callsBefore + 1, callsDuring)
        assertNull(h.state.cancelDialog)
        assertEquals(1, h.shown.size)
    }

    @Test
    fun theConfirmOfAnArchivedObjectClosesTheDialogReloadsAndShowsTheArchivedError() {
        val h = reconciledHarness()
        h.actions.undo(h.row("活存").key)
        world.archive(world.esun)
        world.accountRepo.save(world.accountRepo.get(world.current.id)!!.copy(archived = true))

        h.actions.confirmUndo()

        assertNull(h.state.cancelDialog)
        assertEquals(listOf("取消對帳失敗，此對象(活存)已封存。" to true), h.shown)
    }

    @Test
    fun theTapOnUndoOfAMonthThatWasReconciledAndIsNotNowShowsTheNotReconciledError() {
        val h = reconciledHarness()
        world.reconciliation.cancel(world.target(world.current), world.october)

        h.actions.undo(h.row("活存").key)

        assertNull(h.state.cancelDialog)
        assertEquals(listOf("取消對帳失敗，此對象(活存)已是未對帳。" to true), h.shown)
        assertEquals("未對帳", h.row("活存").statusText)
    }

    @Test
    fun theMessageOfTheCancelDialogIsTheNewestMessageOfTheState() {
        val page = UserMessage("頁面", true, 2)
        val dialog = UserMessage("對話框", true, 3)
        val state = harness().state.copy(
            message = page,
            cancelDialog = com.accountingapp.presentation.ReconciliationCancelDialog(
                world.target(world.current), "活存", world.october, saving = false, message = dialog,
            ),
        )

        assertEquals(dialog, newestReconciliationMessage(state))
        assertEquals(page, newestReconciliationMessage(state.copy(cancelDialog = null)))
        assertNull(newestReconciliationMessage(state.copy(cancelDialog = null, message = null)))
    }

    @Test
    fun anErrorThatNoModelCaughtAfterTheEntryShowsTheQueryFailureAndEndsTheLoading() {
        val runner = SwitchableRunner()
        val h = harness(runner)
        runner.fail = true

        h.actions.previousMonth()

        assertEquals(listOf(QUERY_FAILED_MESSAGE to true), h.shown)
        assertFalse(h.state.loading)
    }
}

/**
 * The page as the Compose runtime draws it, from the state of the real [ReconciliationPageModel] through the real handlers of the screen:
 * a tap on a control runs the handler that the app runs, so what a frame shows after the tap is what the user sees (frames `stage-4 對帳 ...`
 * and `stage-4 取消對帳 ...`; the snackbar is the one of the app root, so a message is read from what the screen hands to it).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ReconciliationPageContentTest {
    // A tall phone: the page shows its cards without scrolling, so every text is in the tree.
    private val phone = Phone(360, 2400, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = ReconciliationScreenWorld()
    private val shown = mutableListOf<Pair<String, Boolean>>()
    private var backs = 0
    private lateinit var screen: ReconciliationScreenState
    private lateinit var actions: ReconciliationScreenActions

    /** Holds a call before its block runs while [gate] is not complete (the mask of the cancel dialog shows meanwhile). */
    private class GatedRunner : BlockingRunner {
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun <T> run(block: () -> T): T {
            gate?.await()
            return block()
        }
    }

    private val inline = object : BlockingRunner {
        override suspend fun <T> run(block: () -> T): T = block()
    }

    private fun show(dark: Boolean = false, runner: BlockingRunner = inline, enter: Boolean = true) {
        screen = ReconciliationScreenState(reconciliationEntering(world.today)) { text, isError -> shown += text to isError }
        actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner)
        compose.setContent { AccountingAppTheme(dark = dark) { ReconciliationPageContent(screen.page, actions.handlers { backs++ }) } }
        if (enter) runBlocking { actions.enter { world.model() } }
        compose.waitForIdle()
    }

    private val texts: List<String> get() = compose.shownTexts()

    private fun controls(label: String) = compose.onAllNodes(hasClickAction() and (hasText(label) or hasContentDescription(label)))

    private fun count(label: String) = controls(label).fetchSemanticsNodes().size

    private fun tap(label: String, index: Int = 0) {
        controls(label)[index].performClick()
        compose.waitForIdle()
    }

    private fun textColor(text: String, index: Int = 0): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onAllNodes(hasText(text), useUnmergedTree = true)[index].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.first().layoutInput.style.color
    }

    private fun textStyleOf(text: String): TextStyle {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onAllNodes(hasText(text), useUnmergedTree = true)[0].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.first().layoutInput.style
    }

    /** The back key in the window that is on top: the dialog, when one is open. */
    private fun pressBackInTheTopWindow() {
        // The root of a semantics tree is the view of its window (`AndroidComposeView`).
        val top = (compose.onAllNodes(isRoot()).fetchSemanticsNodes().last().root as android.view.View).rootView
        compose.runOnUiThread {
            top.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            top.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
    }

    private fun dataRows(vararg rows: Pair<String, String>): Array<String> = rows.flatMap { listOf(it.first, it.second) }.toTypedArray()

    // ---- frame 260:3 `stage-4 對帳 載入成功` ----

    @Test
    fun frame260_3ShowsTheBarTheSwitcherAndTheThreeCardsWithTheTextsOfTheFrame() {
        world.saveActual(world.esun, 3_300)
        show()

        compose.assertShownInOrder("對帳", "2026/10")
        compose.assertShownInOrder("活存", "未對帳", "帳戶", *dataRows("比對日" to "2026/10/31", "帳面金額" to "NT$ 11,700", "實際金額" to "-", "差額" to "-", "對帳日期" to "-"))
        compose.assertShownInOrder("玉山卡", "未對帳", "信用卡", *dataRows("比對日" to "2026/10/15", "帳面金額" to "NT$ 3,200", "實際金額" to "NT$ 3,300", "差額" to "NT$ 100", "對帳日期" to "-"), "建立調整紀錄")
        compose.assertShownInOrder("國泰卡", "未對帳", "信用卡", *dataRows("比對日" to "2026/10/31", "帳面金額" to "NT$ 1,300", "實際金額" to "-", "差額" to "-", "對帳日期" to "-"))
        assertEquals(1, count("建立調整紀錄"))
        assertEquals(3, count("輸入實際金額"))
        assertEquals(0, count("取消對帳"))
        assertEquals(1, count("上個月"))
        assertEquals(1, count("下個月"))
    }

    @Test
    fun frame260_3InTheDarkThemeShowsTheSameTexts() {
        world.saveActual(world.esun, 3_300)
        show(dark = true)

        compose.assertShownInOrder("對帳", "2026/10")
        compose.assertShownInOrder("玉山卡", "未對帳", "信用卡", *dataRows("比對日" to "2026/10/15", "帳面金額" to "NT$ 3,200", "實際金額" to "NT$ 3,300", "差額" to "NT$ 100", "對帳日期" to "-"), "建立調整紀錄")
        assertEquals(3, count("輸入實際金額"))
    }

    @Test
    fun theTextsThatOnlyScreensJsonHasAreNotDrawn() {
        show()

        val drawn = texts.joinToString("\n")
        listOf("逐月核對各帳戶與信用卡的帳面金額與實際金額", "返回首頁", "月份切換器", "上個月（chevron_left）", "情境訊息", "篩選").forEach {
            assertFalse(it in drawn, "[$it] only screens.json has; no frame draws it")
        }
    }

    // ---- frame 261:2 `stage-4 對帳 已對帳` ----

    @Test
    fun frame261_2ShowsTheUndoIconOnEveryReconciledCardAndTheEditIconOnTheOtherOne() {
        // 活存: reconciled, then two records that cancel each other: not reconciled, difference 0, so only the edit icon.
        world.saveActual(world.current, 11_700)
        world.income(world.current, 100)
        world.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 10, 21), 100, world.current.id,
                categoryId = world.categories.list(CategoryType.EXPENSE).first().id,
            ),
        )
        world.saveActual(world.esun, 3_200)
        world.saveActual(world.cathay, 1_300)
        show()

        compose.assertShownInOrder("活存", "未對帳", "帳戶", *dataRows("比對日" to "2026/10/31", "帳面金額" to "NT$ 11,700", "實際金額" to "NT$ 11,700", "差額" to "NT$ 0", "對帳日期" to "2026/11/05"))
        compose.assertShownInOrder("玉山卡", "已對帳", "信用卡", *dataRows("比對日" to "2026/10/15", "帳面金額" to "NT$ 3,200", "實際金額" to "NT$ 3,200", "差額" to "NT$ 0", "對帳日期" to "2026/11/05"))
        assertEquals(1, count("輸入實際金額"))
        assertEquals(2, count("取消對帳"))
        assertEquals(0, count("建立調整紀錄"))
    }

    // ---- frame 261:97 `stage-4 對帳 紀錄變更後改回未對帳` ----

    @Test
    fun frame261_97ShowsAReconciledObjectThatARecordChangedAsNotReconciledWithItsDateAndTheAdjustmentButton() {
        world.saveActual(world.current, 11_700)
        world.income(world.current, 100)
        show()

        compose.assertShownInOrder("活存", "未對帳", "帳戶", *dataRows("比對日" to "2026/10/31", "帳面金額" to "NT$ 11,800", "實際金額" to "NT$ 11,700", "差額" to "-NT$ 100", "對帳日期" to "2026/11/05"), "建立調整紀錄")
        assertEquals(0, count("取消對帳"))
    }

    // ---- frame 261:194 `stage-4 對帳 外幣 溢繳 長名稱 大額差額 警示` ----

    private fun seedFrame261_194() {
        val usd = world.accounts.create("美元活存帳戶", AccountType.CURRENT, 123_456, currency = Currency.USD, initialRate = ExchangeRate.parse("31.5"))
        val jpy = world.accounts.create("日本旅遊現金", AccountType.CASH, 12_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.21"))
        val long = world.accounts.create("玉山銀行活存帳戶（薪轉專用戶含年度獎金）", AccountType.CURRENT, 52_350)
        world.saveActual(usd, 122_256)
        // 日本旅遊現金: not reconciled with difference 0 and the date of an earlier reconcile (a record changed it back).
        world.entries.save(
            ReconciliationEntry(ReconciliationKey(world.target(jpy), world.october), 12_000, ReconciliationStatus.UNRECONCILED, CalendarDate(2026, 11, 2)),
        )
        // A reconciled month whose difference is not 0: the stored status says reconciled and the actual amount differs from the book amount.
        world.entries.save(
            ReconciliationEntry(ReconciliationKey(world.target(long), world.october), 52_300, ReconciliationStatus.RECONCILED, CalendarDate(2026, 11, 5)),
        )
        // 富邦卡: refund of 500,000,000 → book amount -500,000,000; actual 999,999,999 → difference 1,499,999,999 (above 999,999,999).
        val large = world.cards.create(CardDraft("富邦卡", world.current.id))
        world.transactions.add(
            TransactionDraft(
                TransactionType.INCOME, CalendarDate(2026, 10, 3), 500_000_000, world.current.id,
                categoryId = world.categories.list(CategoryType.INCOME).first().id, cardId = large.id,
            ),
        )
        world.saveActual(large, 999_999_999)
    }

    @Test
    fun frame261_194ShowsTheForeignAmountsTheWholeLongNameTheWarningDifferenceAndTheHintOfTheLargeDifference() {
        seedFrame261_194()
        show()

        compose.assertShownInOrder("美元活存帳戶", "未對帳", "帳戶", *dataRows("比對日" to "2026/10/31", "帳面金額" to "USD 1,234.56", "實際金額" to "USD 1,222.56", "差額" to "-USD 12.00", "對帳日期" to "-"), "建立調整紀錄")
        compose.assertShownInOrder("日本旅遊現金", "未對帳", "帳戶", *dataRows("比對日" to "2026/10/31", "帳面金額" to "JPY 12,000", "實際金額" to "JPY 12,000", "差額" to "JPY 0", "對帳日期" to "2026/11/02"))
        compose.assertShownInOrder("玉山銀行活存帳戶（薪轉專用戶含年度獎金）", "已對帳", "帳戶", *dataRows("比對日" to "2026/10/31", "帳面金額" to "NT$ 52,350", "實際金額" to "NT$ 52,300", "差額" to "-NT$ 50", "對帳日期" to "2026/11/05"))
        compose.assertShownInOrder("富邦卡", "未對帳", "信用卡", *dataRows("比對日" to "2026/10/31", "帳面金額" to "-NT$ 500,000,000", "實際金額" to "NT$ 999,999,999", "差額" to "NT$ 1,499,999,999"), "差額過大，請以一般紀錄分次調整。", "對帳日期", "-")
        assertEquals(1, count("建立調整紀錄"))
        assertEquals(1, count("取消對帳"))
        // 日本旅遊現金, 活存, 美元活存帳戶, 國泰卡, 玉山卡, 富邦卡 have the edit icon; the reconciled long name has the undo icon.
        assertEquals(6, count("輸入實際金額"))
    }

    private fun boundsOf(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot

    @Test
    fun theStatusTagOfACardWithALongNameKeepsItsWidthAtTheEndOfTheRowAndTheNameEndsBeforeIt() {
        seedFrame261_194()
        show()

        val name = boundsOf("玉山銀行活存帳戶（薪轉專用戶含年度獎金）")
        val tag = compose.onAllNodes(hasText("已對帳"), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.first { it.top >= name.top - 4 && it.top <= name.top + 8 }

        assertTrue(tag.width >= 30f, "the tag is squeezed out: $tag")
        assertTrue(name.right <= tag.left, "the name $name runs under the tag $tag")
        // The card is 360 - 2 x 16 wide with 17 padding (16 and the border): the outline of the tag ends at x = 327 and its text 9 before (frame node 261:298).
        assertEquals(360f - 16f - 17f - 9f, tag.right, "the tag is at the end of the row")
    }

    @Test
    fun theStatusTagOfACardWithAShortNameIsAtTheEndOfTheRowAsInFrame260_22() {
        show()

        val tags = compose.onAllNodes(hasText("未對帳"), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }

        // The text of the tag is inside its outline: 9 from the outline to the text; the outline ends at the padding of the card (x = 327).
        tags.forEach { assertEquals(360f - 16f - 17f - 9f, it.right, "the tag of a short name is not at the end of the row: $it") }
    }

    private fun assertColoursOfFrame261_194(dark: Boolean) {
        seedFrame261_194()
        val scheme = tealFinanceColorScheme(dark)
        val extra = tealFinanceExtraColors(dark)
        show(dark)

        assertEquals(extra.warning, textColor("-NT$ 50"), "warning, dark=$dark")
        assertEquals(scheme.onSurface, textColor("-USD 12.00"), "difference of an unreconciled object, dark=$dark")
        assertEquals(scheme.primary, textColor("已對帳"), "tag 已對帳, dark=$dark")
        assertEquals(scheme.onSurfaceVariant, textColor("未對帳"), "tag 未對帳, dark=$dark")
        assertEquals(scheme.onSurfaceVariant, textColor("差額過大，請以一般紀錄分次調整。"), "hint, dark=$dark")
    }

    @Test
    fun theDifferenceOfAReconciledObjectIsInTheWarningColourAndTheTagsAndTheHintHaveTheirColoursInTheLightTheme() = assertColoursOfFrame261_194(dark = false)

    @Test
    fun theDifferenceOfAReconciledObjectIsInTheWarningColourAndTheTagsAndTheHintHaveTheirColoursInTheDarkTheme() = assertColoursOfFrame261_194(dark = true)

    // ---- frame 261:347 `stage-4 對帳 當月 下個月停用` ----

    @Test
    fun frame261_347ShowsTheCurrentMonthWithTheNextMonthDisabledAndNoTitleForIt() {
        show()
        tap("下個月")

        assertTrue("2026/11" in texts)
        assertEquals(1, count("上個月"))
        assertEquals(0, count("下個月"))
        assertEquals(1, compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled)).fetchSemanticsNodes().size)
        compose.assertShownInOrder("活存", "未對帳", "帳戶", *dataRows("比對日" to "2026/11/30", "帳面金額" to "NT$ 11,700", "實際金額" to "-", "差額" to "-", "對帳日期" to "-"))
    }

    @Test
    fun theNextMonthIconTakesTheTapBeforeTheCurrentMonthAndTheTitleShowsInTheSwitcher() {
        show()

        val disabledAtTheStart = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled)).fetchSemanticsNodes().size
        tap("上個月")
        val textsAfterPrevious = texts
        tap("下個月")

        assertEquals(0, disabledAtTheStart)
        assertTrue("2026/09" in textsAfterPrevious)
        assertTrue("2026/10" in texts)
    }

    // ---- the tooltips: 資料表格 名稱 (the whole name), 篩選 `chevron_left` (上個月) and `chevron_right` (下個月) ----

    private fun longPress(node: androidx.compose.ui.test.SemanticsNodeInteraction) {
        node.performTouchInput { longClick() }
        compose.waitForIdle()
    }

    @Test
    fun aLongPressOnTheNameOfACardShowsTheWholeNameAsATooltipAndATapDoesNot() {
        val name = "玉山銀行活存帳戶（薪轉專用戶含年度獎金）"
        world.accounts.create(name, AccountType.CURRENT, 52_350)
        show()
        val nameNode = { compose.onAllNodes(hasText(name), useUnmergedTree = true)[0] }
        val textsAtTheStart = texts

        nameNode().performTouchInput { click() }
        compose.waitForIdle()
        val textsAfterTheTap = texts
        longPress(nameNode())

        assertEquals(1, textsAtTheStart.count { it == name }, "the card shows the name once. Texts: $textsAtTheStart")
        assertEquals(1, textsAfterTheTap.count { it == name }, "a tap on the name shows no tooltip")
        assertEquals(2, texts.count { it == name }, "the name of the card and the tooltip with the whole name. Texts: $texts")
    }

    @Test
    fun aLongPressOnTheNameOfOneCardShowsTheTooltipOfThatCardOnly() {
        show()
        assertEquals(1, texts.count { it == "國泰卡" })

        longPress(compose.onAllNodes(hasText("國泰卡"), useUnmergedTree = true)[0])

        assertEquals(2, texts.count { it == "國泰卡" }, "the tooltip of the pressed card. Texts: $texts")
        assertEquals(1, texts.count { it == "玉山卡" })
        assertEquals(1, texts.count { it == "活存" })
    }

    @Test
    fun aLongPressOnThePreviousMonthIconShowsTheTipAndDoesNotSwitchTheMonth() {
        show()
        assertFalse("上個月" in texts)

        longPress(controls("上個月")[0])

        assertTrue("上個月" in texts, "the tip of chevron_left. Texts: $texts")
        assertTrue("2026/10" in texts, "the press and hold does not switch the month")
        assertFalse("2026/09" in texts)
    }

    @Test
    fun aLongPressOnTheNextMonthIconShowsTheTipAndDoesNotSwitchTheMonth() {
        show()
        assertFalse("下個月" in texts)

        longPress(controls("下個月")[0])

        assertTrue("下個月" in texts, "the tip of chevron_right. Texts: $texts")
        assertTrue("2026/10" in texts, "the press and hold does not switch the month")
    }

    @Test
    fun aTapOnAMonthIconShowsNoTip() {
        show()

        tap("上個月")
        val textsAfterPrevious = texts
        tap("下個月")

        assertFalse("上個月" in textsAfterPrevious, "Texts: $textsAfterPrevious")
        assertFalse("下個月" in texts, "Texts: $texts")
    }

    @Test
    fun theDisabledNextMonthIconOfTheCurrentMonthHasNoTipToShow() {
        show()
        tap("下個月")
        assertTrue("2026/11" in texts)
        assertEquals(0, count("下個月"))

        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled))[0].performTouchInput { longClick() }
        compose.waitForIdle()

        assertFalse("下個月" in texts, "a disabled icon shows no tip. Texts: $texts")
    }

    // ---- frame 261:442 `stage-4 對帳 載入中` ----

    @Test
    fun frame261_442ShowsTheSwitcherAndTheLoadingCardAndNoObjectWhileTheMonthLoads() {
        show(enter = false)

        compose.assertShownInOrder("對帳", "2026/10", "載入中")
        assertEquals(listOf("對帳", "2026/10", "載入中"), texts)
        assertEquals(0, count("輸入實際金額"))
    }

    @Test
    fun theLoadingCardIsTheStandardCardOfFrame261_456_128HighWithPadding16AndTheSpinnerOf32() {
        val style = loadingCardStyle(LoadingSite.AccountList)

        assertEquals(128.dp, style.height)
        assertEquals(16.dp, style.padding)
        assertEquals(SpinnerKind.K1, style.spinner)
        assertEquals(32.dp, style.spinner.box)
        assertEquals(21.sp, style.textLineHeight)
    }

    // ---- frame 261:461 `stage-4 對帳 尚無可對帳的帳戶或信用卡` ----

    @Test
    fun frame261_461ShowsTheEmptyCardWithTheTextAndNoObject() {
        val empty = ReconciliationScreenWorld(withFrameObjects = false)
        screen = ReconciliationScreenState(reconciliationEntering(empty.today)) { text, isError -> shown += text to isError }
        actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), inline)
        compose.setContent { AccountingAppTheme(dark = false) { ReconciliationPageContent(screen.page, actions.handlers { backs++ }) } }
        runBlocking { actions.enter { empty.model() } }
        compose.waitForIdle()

        assertEquals(listOf("對帳", "2026/10", "尚無可對帳的帳戶或信用卡"), texts)
    }

    // ---- frame 261:477 `stage-4 對帳 查詢失敗 已有前一次內容` and 261:576 `... 第一次載入` ----

    @Test
    fun frame261_477KeepsTheCardsOfTheLastReadAndHandsTheQueryFailureToTheSnackbar() {
        world.saveActual(world.esun, 3_300)
        show()
        world.entries.failReads = true

        tap("上個月")

        compose.assertShownInOrder("對帳", "2026/10")
        assertTrue("玉山卡" in texts && "活存" in texts && "國泰卡" in texts)
        assertEquals(listOf("查詢失敗，請重新操作。" to true), shown)
    }

    @Test
    fun frame261_576ShowsNoCardAndTheSwitcherOnTheDefaultMonthAndHandsTheQueryFailureToTheSnackbar() {
        world.entries.failReads = true
        show()

        assertEquals(listOf("對帳", "2026/10"), texts)
        assertEquals(listOf("查詢失敗，請重新操作。" to true), shown)
    }

    // ---- frames 261:592, 261:664, 261:734, 261:831, 261:901: the messages of a tap that fails ----

    @Test
    fun frame261_592TheEditOfAnArchivedObjectHandsTheArchivedErrorToTheSnackbarAndTheCardIsGone() {
        show()
        world.archive(world.cathay)

        tap("輸入實際金額", index = 1)

        assertEquals(listOf("輸入失敗，此對象(國泰卡)已封存。" to true), shown)
        assertFalse("國泰卡" in texts)
        assertTrue("活存" in texts && "玉山卡" in texts)
    }

    @Test
    fun frame261_664TheAdjustmentOfAnArchivedObjectHandsTheArchivedErrorToTheSnackbar() {
        world.saveActual(world.esun, 3_300)
        show()
        world.archive(world.esun)

        tap("建立調整紀錄")

        assertEquals(listOf("建立失敗，此對象(玉山卡)已封存。" to true), shown)
        assertFalse("玉山卡" in texts)
    }

    @Test
    fun frame261_734TheAdjustmentOfAMonthWhoseDifferenceIsGoneHandsTheNoDifferenceErrorToTheSnackbarAndTheButtonGoes() {
        world.saveActual(world.esun, 3_300)
        show()
        // A card record in October of 100 makes the book amount 3,300: the difference is 0 now.
        world.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 10, 3), 100, world.current.id,
                categoryId = world.categories.list(CategoryType.EXPENSE).first().id, cardId = world.esun.id,
            ),
        )

        tap("建立調整紀錄")

        assertEquals(listOf("建立失敗，此對象(玉山卡)已沒有差額。" to true), shown)
        assertEquals(0, count("建立調整紀錄"))
    }

    @Test
    fun frame261_831TheUndoOfAnArchivedObjectHandsTheArchivedErrorToTheSnackbarAndOpensNoDialog() {
        world.saveActual(world.cathay, 1_300)
        show()
        world.archive(world.cathay)

        tap("取消對帳")

        assertEquals(listOf("取消對帳失敗，此對象(國泰卡)已封存。" to true), shown)
        assertEquals(0, compose.onAllNodes(hasText("是否取消此對象", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    fun frame261_901TheUndoOfAMonthThatIsNotReconciledAnyMoreHandsTheNotReconciledErrorToTheSnackbar() {
        world.saveActual(world.cathay, 1_300)
        show()
        world.reconciliation.cancel(world.target(world.cathay), world.october)

        tap("取消對帳")

        assertEquals(listOf("取消對帳失敗，此對象(國泰卡)已是未對帳。" to true), shown)
        assertEquals(0, count("取消對帳"))
        assertEquals(3, count("輸入實際金額"))
    }

    // ---- frames 264:880, 264:976, 264:1072, 264:1170: the cancel dialog ----

    private val cancelBody = "是否取消此對象(活存)在 2026/10 的對帳？取消後狀態改為未對帳，實際金額與對帳日期保留，已建立的調整紀錄不會刪除。"

    private fun showReconciled(dark: Boolean = false, runner: BlockingRunner = inline) {
        world.saveActual(world.current, 11_700)
        world.saveActual(world.cathay, 1_300)
        world.saveActual(world.esun, 3_200)
        show(dark, runner)
    }

    @Test
    fun frame264_880TheTapOnUndoOpensTheDialogWithItsTitleBodyAndTwoButtons() {
        showReconciled()

        tap("取消對帳", index = 0)

        assertTrue("取消對帳" in texts)
        assertTrue(cancelBody in texts, "body. Texts: $texts")
        assertEquals(1, count("取消"))
        assertEquals(1, count("確認"))
        assertFalse("處理中" in texts)
        assertEquals(emptyList(), shown)
    }

    @Test
    fun frame264_880InTheDarkThemeShowsTheSameDialog() {
        showReconciled(dark = true)

        tap("取消對帳", index = 0)

        assertTrue(cancelBody in texts)
        assertEquals(1, count("確認"))
    }

    @Test
    fun theCancelButtonClosesTheDialogAndTheCardsStayReconciled() {
        showReconciled()
        tap("取消對帳", index = 0)

        tap("取消")

        assertFalse(cancelBody in texts)
        assertEquals(3, compose.onAllNodes(hasText("已對帳"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(emptyList(), shown)
    }

    @Test
    fun frame264_976TheMaskShowsTheSpinnerAndProcessingAndTheButtonsTakeNoTapWhileTheWriteRuns() {
        val runner = GatedRunner()
        showReconciled(runner = runner)
        tap("取消對帳", index = 0)
        runner.gate = CompletableDeferred()

        tap("確認")
        val textsWhileTheWriteRuns = texts
        val savingWhileTheWriteRuns = screen.page.cancelDialog?.saving
        // Another tap on 確認 or 取消 while the write runs starts nothing.
        tap("確認")
        tap("取消")
        val dialogAfterTheTaps = screen.page.cancelDialog
        runner.gate!!.complete(Unit)
        compose.waitForIdle()

        assertTrue("處理中" in textsWhileTheWriteRuns, "mask text. Texts: $textsWhileTheWriteRuns")
        assertEquals(true, savingWhileTheWriteRuns)
        assertTrue(dialogAfterTheTaps != null)
        assertFalse("處理中" in texts)
        assertEquals(listOf("取消成功，此對象(活存)已改為未對帳。" to false), shown)
    }

    @Test
    fun theTextOfTheMaskIs14AsInFrameNode264_75NotTheDefaultSizeOfAnOverlay() {
        val runner = GatedRunner()
        showReconciled(runner = runner)
        tap("取消對帳", index = 0)
        runner.gate = CompletableDeferred()

        tap("確認")

        assertEquals(14.sp, textStyleOf("處理中").fontSize)
        assertEquals(21.sp, textStyleOf("處理中").lineHeight)
        assertEquals(FontWeight.Normal, textStyleOf("處理中").fontWeight)
        runner.gate!!.complete(Unit)
        compose.waitForIdle()
    }

    /** The window of the dialog (the top window) drawn into a bitmap, with the nodes of that window found by their text. */
    private inner class TopWindow {
        private val topRoot = compose.onAllNodes(isRoot()).fetchSemanticsNodes().last().root
        val bitmap: Bitmap

        init {
            val view = topRoot as android.view.View
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        }

        /** The bounds of the text [text] of the dialog window, in pixels of that window. */
        fun boundsOf(text: String): androidx.compose.ui.geometry.Rect =
            compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().last { it.root === topRoot }.boundsInRoot
    }

    /**
     * The saving mask of the cancel dialog is the surface colour with no see-through (frame node 264:71; alpha 1.0). Every pixel of the
     * dialog between its title and its buttons, except the spinner and its text, is the surface colour as it is: the title, the body, and the
     * two buttons lie under the mask, and a mask with an alpha below 1.0 would let their glyphs show through (a dark glyph at alpha 0.92
     * is 18 levels off the surface colour).
     */
    private fun assertTheMaskOfTheCancelDialogHidesWhatLiesUnderIt(dark: Boolean) {
        val runner = GatedRunner()
        showReconciled(dark, runner)
        tap("取消對帳", index = 0)
        runner.gate = CompletableDeferred()
        tap("確認")
        assertTrue("處理中" in texts, "the mask shows. Texts: $texts")
        val scheme = tealFinanceColorScheme(dark)
        val window = TopWindow()
        val density = compose.density.density
        val parts = listOf("取消對帳", cancelBody, "取消", "確認").map(window::boundsOf)
        val left = parts.minOf { it.left }.toInt()
        val top = parts.minOf { it.top }.toInt()
        val right = parts.maxOf { it.right }.toInt()
        val bottom = parts.maxOf { it.bottom }.toInt()
        // The spinner stands over its text in the middle (frame node 264:75): the box of the spinner, 8 dp, and the text under it.
        val label = window.boundsOf("處理中")
        val box = SpinnerKind.K1.box.value * density
        val margin = 4 * density
        val halfWidth = maxOf(box, label.width) / 2 + margin
        val spinnerAndText = androidx.compose.ui.geometry.Rect(
            label.center.x - halfWidth, label.top - 8 * density - box - margin, label.center.x + halfWidth, label.bottom + margin,
        )

        var checked = 0
        for (y in top..bottom) {
            for (x in left..right) {
                if (spinnerAndText.contains(androidx.compose.ui.geometry.Offset(x.toFloat(), y.toFloat()))) continue
                assertEquals(scheme.surface.toArgb(), window.bitmap.getPixel(x, y), "the mask lets the dialog show through at ($x, $y), dark=$dark")
                checked++
            }
        }
        // The title, the body, and the buttons cover most of this part of the dialog: a check of a few pixels is no check.
        assertTrue(checked > 20_000, "pixels checked: $checked")
        runner.gate!!.complete(Unit)
        compose.waitForIdle()
    }

    @Test
    fun theMaskOfTheCancelDialogIsTheSurfaceColourWithNoSeeThroughInTheLightTheme() = assertTheMaskOfTheCancelDialogHidesWhatLiesUnderIt(dark = false)

    @Test
    fun theMaskOfTheCancelDialogIsTheSurfaceColourWithNoSeeThroughInTheDarkTheme() = assertTheMaskOfTheCancelDialogHidesWhatLiesUnderIt(dark = true)

    @Test
    fun theBackKeyWhileTheDialogIsOpenClosesItAndTheObjectStaysReconciled() {
        showReconciled()
        tap("取消對帳", index = 0)

        pressBackInTheTopWindow()
        compose.waitForIdle()

        assertNull(screen.page.cancelDialog)
        assertFalse(cancelBody in texts)
        assertEquals(3, compose.onAllNodes(hasText("已對帳"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, backs)
    }

    @Test
    fun theBackKeyWhileTheWriteRunsDoesNotCloseTheDialog() {
        val runner = GatedRunner()
        showReconciled(runner = runner)
        tap("取消對帳", index = 0)
        runner.gate = CompletableDeferred()
        tap("確認")

        pressBackInTheTopWindow()
        compose.waitForIdle()

        assertTrue(screen.page.cancelDialog?.saving == true)
        runner.gate!!.complete(Unit)
        compose.waitForIdle()
    }

    @Test
    fun frame264_1072AFailedWriteKeepsTheDialogWithoutTheMaskAndHandsTheFailureToTheSnackbar() {
        showReconciled()
        tap("取消對帳", index = 0)
        world.entries.failSaves = true

        tap("確認")

        assertTrue(cancelBody in texts)
        assertFalse("處理中" in texts)
        assertEquals(1, count("確認"))
        assertEquals(listOf("取消對帳失敗，請重新操作。" to true), shown)
    }

    @Test
    fun frame264_1170TheSuccessClosesTheDialogShowsTheObjectAsNotReconciledWithTheEditIconAndHandsTheMessageToTheSnackbar() {
        showReconciled()
        tap("取消對帳", index = 0)

        tap("確認")

        assertFalse(cancelBody in texts)
        compose.assertShownInOrder("活存", "未對帳", "帳戶", *dataRows("比對日" to "2026/10/31", "帳面金額" to "NT$ 11,700", "實際金額" to "NT$ 11,700", "差額" to "NT$ 0", "對帳日期" to "2026/11/05"))
        assertEquals(2, compose.onAllNodes(hasText("已對帳"), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, count("輸入實際金額"))
        assertEquals(listOf("取消成功，此對象(活存)已改為未對帳。" to false), shown)
    }

    // ---- the back arrow ----

    @Test
    fun theBackArrowLeavesInEverySituationAlsoWhileThePageLoads() {
        show(enter = false)

        tap("返回")

        assertEquals(1, backs)
    }

    @Test
    fun theBackArrowLeavesFromAPageWithCards() {
        show()

        tap("返回")

        assertEquals(1, backs)
    }
}

/**
 * The reconciliation page as a phone draws it, in the whole app (frames `stage-4 對帳 ...`, `stage-4 取消對帳 ...`, `stage-4 首頁 ...` of the
 * button 對帳): the button of the home page opens the page on the last month, `arrow_back` and the system back key return to the home page,
 * the page opens on the last month again after a return, and no text wraps or is cut and no parts overlap on any phone.
 */
class ReconciliationPageLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val lastMonth: YearMonth get() = today.yearMonth.previous()
    private val lastMonthText: String get() = ReconciliationPageTexts.monthText(lastMonth)

    /** The fixed labels of the page: with the largest font they still take one line, whole, inside the window. */
    private val tight get() = setOf("對帳", lastMonthText, "上個月", "下個月", "輸入實際金額", "取消對帳", "建立調整紀錄", "取消", "確認")

    private fun openPage(dark: Boolean = false) {
        open(dark)
        tap("對帳")
        waitFor(lastMonthText)
        settle()
    }

    /** Reconciles [accountId] for the last month with an actual amount equal to its initial balance. */
    private fun reconcileAccount(s: AccountingServices, accountId: String, balance: Long) {
        s.reconciliation.saveActual(ReconciliationTarget.OfAccount(accountId), lastMonth, balance, today)
    }

    @Test
    fun theButtonOnTheHomePageOpensThePageOnTheLastMonthAndTheBackArrowReturnsToTheHomePage() {
        seed { seedTypical(it, today) }
        open()

        val home = audit()
        tap("對帳")
        waitFor(lastMonthText)
        settle()
        val page = audit()
        tap("返回")
        waitFor("新增紀錄")
        settle()

        // The three buttons stand in one row with the title where they fit (frame 244:5); on a phone with less room 對帳 goes to the second line.
        assertOneRow("buttons of the title row", home.control("週期紀錄").rect, home.control("商店").rect)
        val fitsOneRow = home.control("對帳").rect.top < home.control("商店").rect.bottom
        if (phone.widthDp >= 448 && phone.fontScale == 1f) assertTrue(fitsOneRow, "the three buttons are on one row on a wide phone")
        if (fitsOneRow) assertOneRow("three buttons", home.control("商店").rect, home.control("對帳").rect)
        assertTrue(page.texts.any { it.text == "對帳" }, "the title of the page. Texts: ${page.texts.map { it.text }}")
        assertTrue(page.texts.any { it.text == lastMonthText })
        assertTrue(page.texts.none { it.text == "新增紀錄" }, "the home page is gone")
        assertTrue((BOTTOM_BAR - "帳戶").none { label -> page.texts.any { it.text == label } }, "the page has no bottom bar")
        assertTrue(audit().texts.none { it.text == lastMonthText })
    }

    @Test
    fun afterAMonthSwitchAndAReturnThePageOpensOnTheLastMonthAgain() {
        seed { seedTypical(it, today) }
        openPage()
        tap("上個月")
        waitFor(ReconciliationPageTexts.monthText(lastMonth.previous()))
        settle()
        tap("返回")
        waitFor("新增紀錄")
        settle()

        tap("對帳")
        waitFor(lastMonthText)
        settle()

        assertTrue(audit().texts.none { it.text == ReconciliationPageTexts.monthText(lastMonth.previous()) })
    }

    @Test
    fun theSystemBackKeyReturnsToTheHomePage() {
        seed { seedTypical(it, today) }
        openPage()

        val activity = (compose as AndroidComposeTestRule<*, *>).activity
        compose.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("新增紀錄")

        assertTrue(audit().texts.none { it.text == lastMonthText })
    }

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedTypical(it, today) }
        openPage()

        val page = check("typical", tight = tight)

        // A card: 比對日 and 帳面金額 are 25 apart (a data row is 21 high with a gap of 4: frame nodes 260:25, 260:28).
        if (designFont) assertEquals(25f, page.texts.first { it.text == "帳面金額" }.laidOut.top - page.texts.first { it.text == "比對日" }.laidOut.top)
        assertTrue(page.controlsOf("輸入實際金額").isNotEmpty(), "an edit icon on the cards")
        if (!largestFont) assertOneRow("switcher", page.control("上個月").rect, page.text(lastMonthText).laidOut, page.control("下個月").rect)
    }

    /** The window drawn into a bitmap (the capture of the compose test waits for a frame that this test environment never draws). */
    private fun drawWindow(): Bitmap {
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap
    }

    private fun assertColoursOfThePage(dark: Boolean) {
        seed { seedTypical(it, today) }
        openPage(dark)
        val scheme = tealFinanceColorScheme(dark)
        val page = audit()
        val bitmap = drawWindow()
        val density = compose.density.density
        val title = page.text("對帳").box
        val firstRow = page.text("比對日").box
        // The pixel left of the cards is the page, the pixel in the top bar left of its back arrow is the surface, and the pixel in a card left of its text is the surface.
        assertEquals(scheme.background.toArgb(), bitmap.getPixel((4 * density).toInt(), (200 * density).toInt()), "the page background, dark=$dark")
        assertEquals(scheme.surface.toArgb(), bitmap.getPixel((4 * density).toInt(), ((title.top + title.bottom) / 2 * density).toInt()), "the fill of the top bar, dark=$dark")
        assertEquals(scheme.surface.toArgb(), bitmap.getPixel((24 * density).toInt(), ((firstRow.top + firstRow.bottom) / 2 * density).toInt()), "the fill of a card, dark=$dark")
    }

    @Test
    fun thePageUnderTheLightSchemeDrawsTheBackgroundTheBarAndTheCardsInTheColoursOfStyleJson() = assertColoursOfThePage(dark = false)

    @Test
    fun thePageUnderTheDarkSchemeDrawsTheBackgroundTheBarAndTheCardsInTheColoursOfStyleJson() = assertColoursOfThePage(dark = true)

    @Test
    fun theDarkThemeShowsTheSamePageWithoutADefect() {
        seed { seedTypical(it, today) }
        openPage(dark = true)

        check("typical dark", tight = tight)
    }

    @Test
    fun withTheLongestNamesANameEndsWithAnEllipsisAndTheTagAndTheAmountsStayWhole() {
        seed { seedLongest(it, today) }
        openPage()

        val page = check("longest", Allowed(ellipsis = Longest.ACCOUNT_NAMES), tight)

        // The tag of an object stays at the end of the first row of its card.
        assertTrue(page.texts.filter { it.text == "未對帳" }.all { it.lines == 1 })
    }

    @Test
    fun aReconciledObjectShowsTheUndoIconAndTheCancelDialogShowsItsTextAndButtonsWhole() {
        seed { s ->
            val seeded = seedTypical(s, today)
            reconcileAccount(s, seeded.cash, 3_200)
        }
        openPage()
        tap("取消對帳")
        waitFor("確認")
        settle()

        val page = check("cancel dialog", Allowed(wraps = setOf("是否取消此對象(現金)*")), setOf("取消", "確認"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.topControl("取消").rect, page.topControl("確認").rect)
    }

    @Test
    fun theConfirmOfTheCancelDialogShowsTheObjectAsNotReconciledAndTheMessageOfTheDocument() {
        seed { s ->
            val seeded = seedTypical(s, today)
            reconcileAccount(s, seeded.cash, 3_200)
        }
        openPage()
        tap("取消對帳")
        waitFor("確認")
        tap("確認")
        waitFor("取消成功，此對象(現金)已改為未對帳。")
        settle()

        val page = audit()
        assertTrue(page.controls.none { it.label == "取消對帳" }, "no undo icon is left")
        assertTrue(page.texts.none { it.text == "已對帳" })
    }

    /** The actual amount of [target] for the last month. */
    private fun saveActual(s: AccountingServices, target: ReconciliationTarget, actual: Long) {
        s.reconciliation.saveActual(target, lastMonth, actual, today)
    }

    /**
     * Objects that draw every part of a card at the largest values that the app accepts: an account with the longest name whose
     * difference is above 999,999,999 (the hint under 差額 and no button), a cash account and a foreign account with a difference (the
     * button 建立調整紀錄 and the edit icon), a card with the longest name and a difference (button), and a reconciled account whose
     * difference is not 0 (the tag 已對帳, the warning difference, the `undo` icon).
     */
    private fun seedCardsWithActions(s: AccountingServices) {
        val tooLarge = s.accounts.create(Longest.ACCOUNT_A, AccountType.CURRENT, Longest.MAX_TWD).id
        saveActual(s, ReconciliationTarget.OfAccount(tooLarge), -Longest.MAX_TWD)
        val cash = s.accounts.create(Longest.ACCOUNT_B, AccountType.CASH, Longest.MAX_TWD).id
        saveActual(s, ReconciliationTarget.OfAccount(cash), 0)
        val usd = s.accounts.create(
            Longest.ACCOUNT_USD, AccountType.CURRENT, Longest.LARGE_USD_CENTS, currency = Currency.USD, initialRate = ExchangeRate.parse("32.123456"),
        ).id
        saveActual(s, ReconciliationTarget.OfAccount(usd), 0)
        val warning = s.accounts.create(Longest.ACCOUNT_DEPOSIT, AccountType.CURRENT, Longest.MAX_TWD).id
        saveActual(s, ReconciliationTarget.OfAccount(warning), Longest.MAX_TWD)
        // The initial balance changes after the reconcile: the month stays reconciled and its difference is not 0. The book amount 1
        // gives the difference NT$ 999,999,998, which no other card draws.
        s.accounts.update(warning, Longest.ACCOUNT_DEPOSIT, 1)
        val card = s.cards.create(CardDraft(Longest.EXPENSE, warning, closingDay = 15, initialUnpaid = Longest.MAX_TWD)).id
        saveActual(s, ReconciliationTarget.OfCard(card), 0)
    }

    /**
     * The names end with an ellipsis. The hint is a sentence: at the font of the design it stays on one line, and it may take a second
     * line when the system font is larger.
     */
    private val allowedWithActions
        get() = Allowed(
            ellipsis = Longest.ACCOUNT_NAMES + Longest.EXPENSE,
            wraps = if (designFont) emptySet() else setOf(ReconciliationPageTexts.DIFFERENCE_TOO_LARGE_HINT),
        )

    private companion object {
        const val MAX_STEPS = 30
        const val SCROLL_BACK_SHARE = 0.6f
    }

    @Test
    fun withTheButtonTheHintTheUndoIconAndTheLargestAmountsNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedCardsWithActions(it) }
        openPage()

        check("actions", allowedWithActions, tight)
    }

    /** Every text and every control label of the page from the top to the end of its scroll (a list draws only the cards that show); then back to the top. */
    private fun everythingOnThePage(): Pair<Set<String>, Set<String>> {
        val texts = mutableSetOf<String>()
        val controls = mutableSetOf<String>()
        var steps = 0
        do {
            val page = audit()
            texts += page.texts.map { it.text }
            controls += page.controls.map { it.label }
        } while (steps++ < MAX_STEPS && scrollDown())
        steps = 0
        while (steps++ < MAX_STEPS && scrollUp()) Unit
        return texts to controls
    }

    private fun scrollUp(): Boolean {
        val list = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().lastOrNull() ?: return false
        val range = list.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: return false
        if (range.value() <= 0f) return false
        list.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, -list.size.height * SCROLL_BACK_SHARE) ?: return false
        compose.waitForIdle()
        return true
    }

    @Test
    fun theCardsOfTheLargestValuesDrawTheButtonTheHintTheUndoIconTheWarningDifferenceAndTheTags() {
        seed { seedCardsWithActions(it) }
        openPage()

        val (texts, controls) = everythingOnThePage()

        assertTrue("建立調整紀錄" in controls, "the button of a card with a difference. Controls: $controls")
        assertTrue(ReconciliationPageTexts.DIFFERENCE_TOO_LARGE_HINT in texts, "the hint under 差額. Texts: $texts")
        assertTrue("取消對帳" in controls, "the undo icon of the reconciled object. Controls: $controls")
        assertTrue("輸入實際金額" in controls, "the edit icon. Controls: $controls")
        assertTrue("已對帳" in texts && "未對帳" in texts, "both tags. Texts: $texts")
        assertTrue("USD 9,999,999.99" in texts, "the foreign amount. Texts: $texts")
        assertTrue("-NT$ 1,999,999,998" in texts, "the difference above 999,999,999. Texts: $texts")
        assertTrue("-USD 9,999,999.99" in texts, "the foreign difference. Texts: $texts")
        val reconciledDifferences = differencesAfterTheReconciledTag()
        assertEquals(setOf("NT$ 999,999,998"), reconciledDifferences, "the warning difference of the reconciled object. Texts: $texts")
    }

    /**
     * The value of the row 差額 of the card with the tag 已對帳, at each scroll position where that card shows: the texts of a page are in
     * the order of the page, and in a card the tag comes before its data rows, so the first 差額 after the tag is the one of that card.
     */
    private fun differencesAfterTheReconciledTag(): Set<String> {
        val found = mutableSetOf<String>()
        var steps = 0
        do {
            val texts = audit().texts.map { it.text }
            val tag = texts.indexOf(ReconciliationPageTexts.STATUS_RECONCILED)
            if (tag >= 0) {
                val label = texts.subList(tag, texts.size).indexOf("差額")
                if (label >= 0 && tag + label + 1 < texts.size) found += texts[tag + label + 1]
            }
        } while (steps++ < MAX_STEPS && scrollDown())
        steps = 0
        while (steps++ < MAX_STEPS && scrollUp()) Unit
        return found
    }

    @Test
    fun withTheButtonAtTheLengthsOfTheDesignNoTextWrapsOrIsCutAndTheButtonKeepsItsTouchArea() {
        seed { s ->
            // 現金 holds NT$ 3,200: the actual amount 3,000 leaves a difference of -200, so the card draws the button.
            val cash = s.accounts.create("現金", AccountType.CASH, 3_200).id
            saveActual(s, ReconciliationTarget.OfAccount(cash), 3_000)
        }
        openPage()
        val (texts, controls) = everythingOnThePage()
        assertTrue("建立調整紀錄" in controls, "the button of the card. Controls: $controls")
        assertTrue("-NT$ 200" in texts, "the difference of the card. Texts: $texts")

        check("with a difference", tight = tight)
    }

    @Test
    fun theDarkThemeShowsTheCardsWithTheButtonTheHintAndTheUndoIconWithoutADefect() {
        seed { seedCardsWithActions(it) }
        openPage(dark = true)

        check("actions dark", allowedWithActions, tight)
    }

    @Test
    fun withNoObjectThePageShowsTheEmptyCardWhole() {
        openPage()

        check("empty", Allowed(wraps = setOf("尚無可對帳的帳戶或信用卡")), tight)
        assertTrue(audit().texts.any { it.text == "尚無可對帳的帳戶或信用卡" })
    }
}

/**
 * The reconciliation page takes its colours, font sizes, and font family from the TealFinance theme only: the file of the page holds no
 * literal colour, font size, line height in `sp`, `TextUnit`, or font family (the stack rule "no screen holds a literal colour, font size,
 * or font family").
 */
class ReconciliationPageThemeOnlyTest {
    private val pageFiles = listOf("ReconciliationScreens.kt")

    @Test
    fun theFileOfTheReconciliationPageHoldsNoLiteralColourFontSizeLineHeightOrFontFamily() {
        val found = ThemeOnlyScan.literalsFoundIn(pageFiles)

        assertEquals(emptyList(), found, "literal colour, font size, or font family in the reconciliation page:\n${found.joinToString("\n")}")
    }

    @Test
    fun theIconsFileHoldsNoLiteralColourOtherThanBlack() {
        val found = ThemeOnlyScan.literalsFoundIn(listOf("theme/Icons.kt")).filterNot { it.contains("SolidColor(Color.Black)") || it.contains("Color.Black") }

        assertEquals(emptyList(), found)
    }
}

/**
 * The positions that frame 260:3 (390 wide) gives, read from the layout of the page: the bar is 56 high, the switcher 72 to 112, the first card
 * starts at 128, and in it the name at 145, the second line at 171, the five data rows 25 apart from 197, and the action row 326 to 366.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ReconciliationPageFrameGeometryTest {
    private val phone = Phone(390, 2400, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = ReconciliationScreenWorld()

    private fun show() {
        world.saveActual(world.esun, 3_300)
        val screen = ReconciliationScreenState(reconciliationEntering(world.today)) { _, _ -> }
        val actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), object : BlockingRunner {
            override suspend fun <T> run(block: () -> T): T = block()
        })
        compose.setContent { AccountingAppTheme(dark = false) { ReconciliationPageContent(screen.page, actions.handlers {}) } }
        runBlocking { actions.enter { world.model() } }
        compose.waitForIdle()
    }

    private fun bounds(text: String, index: Int = 0) =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes()[index].boundsInRoot

    private fun control(label: String, index: Int = 0) =
        compose.onAllNodes(hasClickAction() and (hasText(label) or hasContentDescription(label))).fetchSemanticsNodes()[index].boundsInRoot

    @Test
    fun theSwitcherIsCentredWithItsTwoIconsOfFrame260_9() {
        show()

        val previous = control("上個月")
        val next = control("下個月")
        assertEquals(40f, previous.width)
        assertEquals(40f, previous.height)
        assertEquals(72f, previous.top)
        // The month text is 2 dp narrower here than in the frame (the font of the test), so the icons are 1 dp nearer to it than the frame's 112 and 238.
        assertEquals(112f, previous.left, 3f, "chevron_left x (frame image: centre 132)")
        assertEquals(238f, next.left, 3f, "chevron_right x (frame image: centre 258)")
        assertEquals(195f, bounds("2026/10").center.x, 1f)
        assertEquals(bounds("2026/10").left, previous.right + 8f, 1f, "the icon and the month are 8 apart")
        assertEquals(next.left, bounds("2026/10").right + 8f, 1f)
    }

    @Test
    fun theFirstCardStartsAt128AndHoldsItsPartsAtTheYOfFrame260_17() {
        show()

        // Cards in the order of the model: 活存 first (accounts before cards). Card 1 is 128 to 383 (255 high).
        val name = bounds("活存")
        assertEquals(33f, name.left, "the text starts 16 + 1 + 16 from the edge")
        assertEquals(145f, name.top)
        assertEquals(24f, name.height)
        assertEquals(171f, bounds("帳戶").top, "the second line of the name column: 2 under the name")
        assertEquals(24f, bounds("未對帳").height + 6f, "the tag is 24 high with its border (text 18 and 3 above and below)")
        assertEquals(197f, bounds("比對日").top)
        assertEquals(222f, bounds("帳面金額").top)
        assertEquals(247f, bounds("實際金額").top)
        assertEquals(272f, bounds("差額").top)
        assertEquals(297f, bounds("對帳日期").top)
        assertEquals(105f, bounds("2026/10/31").left, "the value column starts 64 + 8 after the label column (frame image: 105)")
        val icon = control("輸入實際金額")
        assertEquals(326f, icon.top)
        assertEquals(40f, icon.height)
        assertEquals(390f - 16f - 17f - 40f, icon.left)
    }

    @Test
    fun theSecondCardStartsAt399AndTheButtonIs36HighAtTheStartOfTheActionRow() {
        show()

        // 玉山卡 and 國泰卡 follow 活存: names sort by code point (國 before 玉), so 國泰卡 is the second card.
        assertEquals(145f + 271f, bounds("國泰卡").top, "card 2 starts 16 under card 1 (frame image: 399)")
        val button = control("建立調整紀錄")
        assertEquals(36f, button.height)
        assertEquals(33f, button.left)
    }
}
