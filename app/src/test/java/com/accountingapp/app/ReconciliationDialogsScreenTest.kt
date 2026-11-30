package com.accountingapp.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import android.view.KeyEvent
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.app.theme.SpinnerKind
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.AtomicWrite
import com.accountingapp.domain.reconciliation.ReconciliationEntry
import com.accountingapp.domain.reconciliation.ReconciliationKey
import com.accountingapp.domain.reconciliation.ReconciliationService
import com.accountingapp.domain.reconciliation.ReconciliationStatus
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import com.accountingapp.presentation.ReconciliationAction
import com.accountingapp.presentation.ReconciliationAdjustmentDialog
import com.accountingapp.presentation.ReconciliationInputDialog
import com.accountingapp.presentation.ReconciliationPageModel
import com.accountingapp.presentation.ReconciliationPageTexts
import com.accountingapp.presentation.ReconciliationRowItem
import com.accountingapp.presentation.SaveButtonLook
import com.accountingapp.presentation.DialogButtonLook
import com.accountingapp.presentation.UserMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A runner that holds each call before its block runs while [gate] is not complete, and counts the calls. */
private class DialogRunner : BlockingRunner {
    var gate: CompletableDeferred<Unit>? = null
    var calls = 0

    override suspend fun <T> run(block: () -> T): T {
        calls++
        gate?.await()
        return block()
    }
}

/**
 * Runs each block at once and then holds its result while [hold] is not complete: the write of the action is done, and a reload that is asked
 * meanwhile finds the action still running.
 */
private class HeldRunner : BlockingRunner {
    var hold: CompletableDeferred<Unit>? = null
    var calls = 0

    override suspend fun <T> run(block: () -> T): T {
        calls++
        val result = block()
        hold?.await()
        return result
    }
}

/**
 * The unit of writes of the storage of the app (a database transaction): when the block throws, the records, the payments, and the statuses
 * go back to what they were before it. The in-memory services of the world write with no unit of writes, so a status write that fails after
 * the record was saved would leave the record; the database of the app rolls it back, and so do these tests.
 */
private class RollbackWrites(private val world: ReconciliationScreenWorld) : AtomicWrite {
    override fun <T> run(block: () -> T): T {
        val records = world.transactionRepo.getAllWithItems()
        val payments = world.paymentRepo.getAll()
        val entries = world.entries.getAll()
        try {
            return block()
        } catch (e: Throwable) {
            val failing = world.entries.failSaves
            world.entries.failSaves = false
            try {
                world.transactionRepo.getAll().filter { now -> records.none { it.id == now.id } }.forEach { world.transactionRepo.delete(it.id) }
                records.forEach(world.transactionRepo::save)
                payments.forEach(world.paymentRepo::save)
                entries.forEach(world.entries::save)
            } finally {
                world.entries.failSaves = failing
            }
            throw e
        }
    }
}

/** The reconciliation service of the world with the unit of writes of the app, and the model of the page on it. */
private fun ReconciliationScreenWorld.rolledBackModel(): ReconciliationPageModel =
    ReconciliationPageModel(
        ReconciliationService(entries, accountRepo, cardRepo, categoryRepo, transactionRepo, paymentRepo, pointsRepo, transactions, atomic = RollbackWrites(this)),
    ) { today }

/**
 * An actual amount that is saved while the month is not reconciled and the difference is 0 (a record changed a reconciled month back): the
 * only state in which the edit icon draws a field that holds the book amount (frames 262:47, 262:470).
 */
private fun ReconciliationScreenWorld.savedAndNotReconciled(card: Card, amount: Long) {
    entries.save(ReconciliationEntry(ReconciliationKey(target(card), october), amount, ReconciliationStatus.UNRECONCILED, CalendarDate(2026, 11, 2)))
}

/** The foreign account of the frames: 美元活存帳戶 with USD 1,234.56 on 2026/10/31. */
private fun ReconciliationScreenWorld.usd(): Account =
    accounts.create("美元活存帳戶", AccountType.CURRENT, 123_456, currency = Currency.USD, initialRate = ExchangeRate.parse("31.5"))

/** The count of the records of the category 對帳調整 (the adjustment records of the page). */
private fun ReconciliationScreenWorld.adjustmentRecords(): Int {
    val adjustmentCategory = categories.list(CategoryType.EXPENSE).first { it.name == "對帳調整" }.id
    val incomeCategory = categories.list(CategoryType.INCOME).firstOrNull { it.name == "對帳調整" }?.id
    return transactionRepo.getAll().count { it.categoryId == adjustmentCategory || it.categoryId == incomeCategory }
}

/**
 * What the input dialog and the adjustment dialog of the reconciliation page draw and what a tap on them does (每月對帳-對帳.md: 輸入實際金額
 * Dialog, 建立調整紀錄 Dialog, 窄版呈現; frames `stage-4 輸入實際金額 ...` and `stage-4 建立調整紀錄 ...`; decisions D-107, D-108, D-110, D-114).
 * The rules themselves are asserted in `ReconciliationPageModelTest` of `:shared`; here the screen takes the dialog state of the model as it is
 * and decides what to draw, and a handler of [ReconciliationScreenActions] is the code that a tap on the screen runs.
 */
class ReconciliationDialogsScreenTest {
    private val world = ReconciliationScreenWorld()

    private class Harness(
        val actions: ReconciliationScreenActions,
        val screen: ReconciliationScreenState,
        val shown: MutableList<Pair<String, Boolean>>,
    ) {
        val state get() = screen.page
    }

    private fun harness(runner: BlockingRunner = DialogRunner()): Harness {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = ReconciliationScreenState(reconciliationEntering(world.today)) { text, isError -> shown += text to isError }
        val actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner)
        runBlocking { actions.enter { world.rolledBackModel() } }
        return Harness(actions, screen, shown)
    }

    private fun Harness.row(name: String): ReconciliationRowItem = state.rows.first { it.name == name }

    private fun Harness.openInput(name: String): ReconciliationInputDialog {
        actions.edit(row(name).key)
        return assertNotNull(state.inputDialog)
    }

    private fun Harness.openAdjustment(name: String): ReconciliationAdjustmentDialog {
        actions.adjust(row(name).key)
        return assertNotNull(state.adjustmentDialog)
    }

    private fun launchNow(block: suspend () -> Unit): Job = CoroutineScope(Job() + Dispatchers.Unconfined).launch { block() }

    /** The model of the world with the input dialog of [name] open, so a test can read the state before and during a save. */
    private fun modelWithInput(name: String): ReconciliationPageModel {
        val model = world.model()
        model.open()
        model.load()
        model.tapEdit(model.state.rows.first { it.name == name }.key)
        return model
    }

    private fun modelWithAdjustment(name: String): ReconciliationPageModel {
        val model = world.model()
        model.open()
        model.load()
        model.tapCreateAdjustment(model.state.rows.first { it.name == name }.key)
        return model
    }

    private fun values(item: ReconciliationRowItem): Map<String, String> = reconciliationCardContent(item).rows
        .filterIsInstance<ReconciliationDataRow.Value>().associate { it.label to it.value }

    // ---- the input dialog: what it draws for a state (frames 262:2, 262:17, 262:32, 262:47, 262:62) ----

    @Test
    fun theInputDialogOfAnAccountWithNoActualAmountDrawsTheTextsOfFrame262_2AndASaveButtonThatIsOff() {
        val dialog = modelWithInput("活存").state.inputDialog!!

        val parts = reconciliationInputParts(dialog)

        assertEquals("輸入實際金額", parts.title)
        assertEquals("活存（2026/10）", parts.objectLine)
        assertEquals("帳面金額", parts.bookLabel)
        assertEquals("NT$ 11,700（比對日 2026/10/31）", parts.bookLine)
        assertEquals("月底實際餘額", parts.fieldLabel)
        assertEquals("請輸入實際金額", parts.placeholder)
        assertEquals("", parts.value)
        assertNull(parts.error)
        assertEquals("取消", parts.cancelLabel)
        assertEquals("儲存", parts.saveLabel)
        assertEquals(SaveButtonLook.DISABLED, parts.saveLook)
        assertNull(parts.maskText)
    }

    @Test
    fun theInputDialogWithASavedActualAmountDrawsTheAmountAndASaveButtonThatIsOnAsFrame262_17() {
        world.saveActual(world.current, 11_600)

        val parts = reconciliationInputParts(modelWithInput("活存").state.inputDialog!!)

        assertEquals("11600", parts.value)
        assertEquals("月底實際餘額", parts.fieldLabel)
        assertEquals(SaveButtonLook.ENABLED, parts.saveLook)
        assertNull(parts.error)
    }

    @Test
    fun theInputDialogOfACardWithAClosingDayDrawsTheStatementAmountOfFrame262_32() {
        world.saveActual(world.esun, 3_300)

        val parts = reconciliationInputParts(modelWithInput("玉山卡").state.inputDialog!!)

        assertEquals("玉山卡（2026/10）", parts.objectLine)
        assertEquals("NT$ 3,200（比對日 2026/10/15）", parts.bookLine)
        assertEquals("帳單金額", parts.fieldLabel)
        assertEquals("3300", parts.value)
    }

    @Test
    fun theInputDialogOfACardWithNoClosingDayDrawsTheUnpaidAmountOfTheMonthEndOfFrame262_47() {
        world.savedAndNotReconciled(world.cathay, 1_300)

        val parts = reconciliationInputParts(modelWithInput("國泰卡").state.inputDialog!!)

        assertEquals("國泰卡（2026/10）", parts.objectLine)
        assertEquals("NT$ 1,300（比對日 2026/10/31）", parts.bookLine)
        assertEquals("月底未繳金額", parts.fieldLabel)
        assertEquals("1300", parts.value)
    }

    @Test
    fun theInputDialogOfAForeignAccountDrawsTheDecimalsOfItsCurrencyAndTheDecimalKeyboardAsFrame262_62() {
        val usd = world.usd()
        world.saveActual(usd, 122_256)

        val parts = reconciliationInputParts(modelWithInput("美元活存帳戶").state.inputDialog!!)

        assertEquals("美元活存帳戶（2026/10）", parts.objectLine)
        assertEquals("USD 1,234.56（比對日 2026/10/31）", parts.bookLine)
        assertEquals("1222.56", parts.value)
        assertEquals(ReconciliationAmountKeyboard.Decimal, parts.keyboard)
    }

    @Test
    fun theKeyboardOfAnAccountInWholeUnitsAndOfACardIsTheWholeNumberKeyboard() {
        val jpy = world.accounts.create("日本旅遊現金", AccountType.CASH, 12_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.21"))

        assertEquals(ReconciliationAmountKeyboard.Integer, reconciliationInputParts(modelWithInput("活存").state.inputDialog!!).keyboard)
        assertEquals(ReconciliationAmountKeyboard.Integer, reconciliationInputParts(modelWithInput("玉山卡").state.inputDialog!!).keyboard)
        assertEquals(ReconciliationAmountKeyboard.Integer, reconciliationInputParts(modelWithInput(jpy.name).state.inputDialog!!).keyboard)
    }

    // ---- the input dialog: the validation frames 262:77, 262:93, 262:109, 262:125 ----

    @Test
    fun anAmountAboveTheRangeOfAnIntegerCurrencyDrawsTheMessageOfFrame262_77AndASaveButtonThatIsOff() {
        val model = modelWithInput("活存")

        model.setActualText("1000000000")
        val parts = reconciliationInputParts(model.state.inputDialog!!)

        assertEquals("金額需介於 -999,999,999 與 999,999,999 之間。", parts.error)
        assertEquals("1000000000", parts.value)
        assertEquals(SaveButtonLook.DISABLED, parts.saveLook)
    }

    @Test
    fun anAmountAboveTheRangeOfADecimalCurrencyDrawsTheMessageOfFrame262_93() {
        world.usd()
        val model = modelWithInput("美元活存帳戶")

        model.setActualText("1000000000.00")
        val parts = reconciliationInputParts(model.state.inputDialog!!)

        assertEquals("金額需介於 -999,999,999.99 與 999,999,999.99 之間。", parts.error)
        assertEquals(SaveButtonLook.DISABLED, parts.saveLook)
    }

    @Test
    fun aDecimalInAnIntegerCurrencyDrawsTheMessageOfFrame262_109() {
        val model = modelWithInput("活存")

        model.setActualText("11600.5")
        val parts = reconciliationInputParts(model.state.inputDialog!!)

        assertEquals("金額需為整數。", parts.error)
        assertEquals(SaveButtonLook.DISABLED, parts.saveLook)
    }

    @Test
    fun threeDecimalsInADecimalCurrencyDrawTheMessageOfFrame262_125() {
        world.usd()
        val model = modelWithInput("美元活存帳戶")

        model.setActualText("1222.567")
        val parts = reconciliationInputParts(model.state.inputDialog!!)

        assertEquals("金額至多兩位小數。", parts.error)
        assertEquals(SaveButtonLook.DISABLED, parts.saveLook)
    }

    @Test
    fun aNegativeAmountWithinTheRangeDrawsNoMessageAndASaveButtonThatIsOn() {
        val model = modelWithInput("玉山卡")

        model.setActualText("-300")
        val parts = reconciliationInputParts(model.state.inputDialog!!)

        assertNull(parts.error)
        assertEquals("-300", parts.value)
        assertEquals(SaveButtonLook.ENABLED, parts.saveLook)
    }

    // ---- the input dialog: the saving mask (frame 262:141) ----

    @Test
    fun whileTheSaveRunsTheInputDialogDrawsTheMaskWithTheTextSavingAndTheSaveButtonTakesNoTap() {
        world.saveActual(world.current, 11_600)
        val model = modelWithInput("活存")

        assertTrue(model.beginSave())
        val parts = reconciliationInputParts(model.state.inputDialog!!)

        assertEquals("儲存中", parts.maskText)
        assertEquals(SaveButtonLook.SAVING, parts.saveLook)
        assertEquals(DialogButtonLook.BUSY, parts.buttonLook)
        assertEquals("11600", parts.value)
    }

    @Test
    fun theTextOfTheMaskOfTheInputDialogIsSavingAndTheMaskOfTheAdjustmentDialogIsProcessing() {
        assertEquals("儲存中", ReconciliationScreenTexts.SAVING)
        assertEquals("處理中", ReconciliationScreenTexts.PROCESSING)
    }

    // ---- the adjustment dialog: what it draws (frames 264:2, 264:10, 264:18, 264:26, 264:34) ----

    @Test
    fun theAdjustmentDialogOfAnAccountDrawsTheBodyOfFrame264_2() {
        world.saveActual(world.current, 11_600)

        val parts = reconciliationAdjustmentParts(modelWithAdjustment("活存").state.adjustmentDialog!!)

        assertEquals("建立調整紀錄", parts.title)
        assertEquals("是否為帳戶(活存)建立調整紀錄？將新增一筆支出紀錄，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」。", parts.body)
        assertEquals("取消", parts.cancelLabel)
        assertEquals("確認", parts.confirmLabel)
        assertEquals(DialogButtonLook.READY, parts.buttonLook)
        assertNull(parts.maskText)
    }

    @Test
    fun theAdjustmentDialogOfAForeignAccountDrawsTheAmountInItsCurrencyAsFrame264_10() {
        val usd = world.usd()
        world.saveActual(usd, 122_256)

        val parts = reconciliationAdjustmentParts(modelWithAdjustment("美元活存帳戶").state.adjustmentDialog!!)

        assertEquals("是否為帳戶(美元活存帳戶)建立調整紀錄？將新增一筆支出紀錄，金額 USD 12.00，日期 2026/10/31，分類為「對帳調整」。", parts.body)
    }

    @Test
    fun theAdjustmentDialogOfAnAccountWithAnActualAmountAboveTheBookAmountSaysIncome() {
        world.saveActual(world.current, 11_800)

        val parts = reconciliationAdjustmentParts(modelWithAdjustment("活存").state.adjustmentDialog!!)

        assertEquals("是否為帳戶(活存)建立調整紀錄？將新增一筆收入紀錄，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」。", parts.body)
    }

    @Test
    fun theAdjustmentDialogOfACardWithAnActualAmountAboveTheBookAmountSaysCardExpenseAsFrame264_18() {
        world.saveActual(world.esun, 3_300)

        val parts = reconciliationAdjustmentParts(modelWithAdjustment("玉山卡").state.adjustmentDialog!!)

        assertEquals("是否為信用卡(玉山卡)建立調整紀錄？將新增一筆刷卡支出，金額 NT$ 100，日期 2026/10/15，分類為「對帳調整」，不計算回饋。", parts.body)
    }

    @Test
    fun theAdjustmentDialogOfACardWithAnActualAmountBelowTheBookAmountSaysRefundAsFrame264_26() {
        world.saveActual(world.cathay, 1_200)

        val parts = reconciliationAdjustmentParts(modelWithAdjustment("國泰卡").state.adjustmentDialog!!)

        assertEquals("是否為信用卡(國泰卡)建立調整紀錄？將新增一筆刷退，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」，不計算回饋。", parts.body)
    }

    @Test
    fun whileTheCreateRunsTheAdjustmentDialogDrawsTheMaskWithTheTextProcessingAsFrame264_34() {
        world.saveActual(world.current, 11_600)
        val model = modelWithAdjustment("活存")

        assertTrue(model.beginAdjust())
        val parts = reconciliationAdjustmentParts(model.state.adjustmentDialog!!)

        assertEquals("處理中", parts.maskText)
        assertEquals(DialogButtonLook.BUSY, parts.buttonLook)
    }

    // ---- which dialog is open ----

    @Test
    fun theDialogIsOpenForEachOfTheThreeDialogsAndNotForThePageAlone() {
        world.saveActual(world.current, 11_600)
        world.saveActual(world.cathay, 1_300)
        val noDialog = world.model().also { it.open(); it.load() }.state

        assertFalse(reconciliationDialogOpen(noDialog))
        assertTrue(reconciliationDialogOpen(modelWithInput("活存").state))
        assertTrue(reconciliationDialogOpen(modelWithAdjustment("活存").state))
        val cancel = world.model().also { it.open(); it.load() }
        cancel.tapUndo(cancel.state.rows.first { it.name == "國泰卡" }.key)
        assertTrue(reconciliationDialogOpen(cancel.state))
    }

    @Test
    fun theNewestMessageOfTheStateComesFromTheInputDialogOrTheAdjustmentDialogWhenItIsTheLastPosted() {
        val page = UserMessage("頁面", true, 2)
        val older = UserMessage("對話框", true, 3)
        val state = harness().state
        val withInput = state.copy(message = page, inputDialog = modelWithInput("活存").state.inputDialog!!.copy(message = older))
        val withAdjustment = state.copy(
            message = page,
            adjustmentDialog = (modelWithAdjustmentOfDifference().state.adjustmentDialog!!).copy(message = older),
        )

        assertEquals(older, newestReconciliationMessage(withInput))
        assertEquals(older, newestReconciliationMessage(withAdjustment))
        assertEquals(page, newestReconciliationMessage(withInput.copy(inputDialog = withInput.inputDialog!!.copy(message = null))))
    }

    private fun modelWithAdjustmentOfDifference(): ReconciliationPageModel {
        world.saveActual(world.current, 11_600)
        return modelWithAdjustment("活存")
    }

    // ---- the signed thousands separators of the field ----

    private fun drawn(text: String) = SignedThousandsSeparatorTransformation.filter(AnnotatedString(text))

    @Test
    fun theFieldDrawsACommaEveryThreeDigitsOfTheWholePartAsTheFramesDo() {
        assertEquals("", drawn("").text.text)
        assertEquals("300", drawn("300").text.text)
        assertEquals("11,600", drawn("11600").text.text)
        assertEquals("1,000,000,000", drawn("1000000000").text.text)
        assertEquals("1,222.56", drawn("1222.56").text.text)
        assertEquals("1,222.567", drawn("1222.567").text.text)
        assertEquals("1,000,000,000.00", drawn("1000000000.00").text.text)
    }

    @Test
    fun aMinusSignStandsBeforeTheFirstDigitAndTheCommasFollowTheWholePart() {
        assertEquals("-", drawn("-").text.text)
        assertEquals("-300", drawn("-300").text.text)
        assertEquals("-1,234", drawn("-1234").text.text)
        assertEquals("-1,234,567.5", drawn("-1234567.5").text.text)
    }

    @Test
    fun aTextThatIsNotAnAmountIsDrawnAsItIsSoTheMessageStillMatchesWhatTheUserSees() {
        assertEquals("12a345", drawn("12a345").text.text)
        assertEquals("1.2.3456", drawn("1.2.3456").text.text)
        assertEquals("--1234", drawn("--1234").text.text)
        assertEquals("1-234", drawn("1-234").text.text)
    }

    @Test
    fun theCursorPositionsOfAnAmountWithASignCountTheMinusSignAndTheCommas() {
        val typed = "-1234567"
        val mapping = drawn(typed).offsetMapping

        // Drawn `-1,234,567` (10 characters): the cursor before the sign is at 0, after the sign at 1, after the last digit at 10; as
        // for an amount with no sign, a cursor before a digit that a comma precedes stands after that comma (the position after "-1234" is 7).
        assertEquals(0, mapping.originalToTransformed(0))
        assertEquals(1, mapping.originalToTransformed(1))
        assertEquals(7, mapping.originalToTransformed(5))
        assertEquals(10, mapping.originalToTransformed(typed.length))
        assertEquals(typed.length, mapping.transformedToOriginal(10))
        assertEquals(0, mapping.transformedToOriginal(0))
        assertEquals(1, mapping.transformedToOriginal(1))
        assertEquals(2, mapping.transformedToOriginal(2))
        // A position that the comma takes belongs to the digit before it.
        assertEquals(2, mapping.transformedToOriginal(3))
    }

    // ---- the first open and the tap on edit: the dialog stays ----

    @Test
    fun afterTheFirstOpenOfThePageTheTapOnEditOpensTheInputDialogOnTheLastMonthAndNothingClosesIt() {
        val h = harness()

        h.actions.edit(h.row("活存").key)
        val afterTheTap = h.state
        h.actions.previousMonth()

        assertEquals("2026/10", afterTheTap.monthText)
        assertNotNull(afterTheTap.inputDialog)
        assertNotNull(h.state.inputDialog, "a tap on a month icon starts nothing while the dialog is open")
        assertEquals("2026/10", h.state.monthText)
        assertEquals(emptyList(), h.shown)
    }

    @Test
    fun theTapOnTheAdjustmentButtonOpensTheAdjustmentDialogAndNothingClosesIt() {
        world.saveActual(world.esun, 3_300)
        val h = harness()

        h.actions.adjust(h.row("玉山卡").key)
        h.actions.previousMonth()

        assertNotNull(h.state.adjustmentDialog)
        assertEquals("2026/10", h.state.monthText)
    }

    @Test
    fun theTapOnEditOfAnArchivedObjectShowsTheErrorAndOpensNoDialog() {
        val h = harness()
        world.archive(world.esun)

        h.actions.edit(h.row("玉山卡").key)

        assertNull(h.state.inputDialog)
        assertEquals(listOf("輸入失敗，此對象(玉山卡)已封存。" to true), h.shown)
    }

    // ---- the input dialog: typing and cancel ----

    @Test
    fun typingPutsTheTextInTheDialogOfTheStateAndTheMessageComesAndGoesWithTheText() {
        val h = harness()
        h.openInput("活存")

        h.actions.setActual("1000000000")
        val tooLarge = assertNotNull(h.state.inputDialog)
        h.actions.setActual("11600")
        val fine = assertNotNull(h.state.inputDialog)

        assertEquals("1000000000", tooLarge.amountText)
        assertEquals("金額需介於 -999,999,999 與 999,999,999 之間。", tooLarge.error)
        assertEquals("11600", fine.amountText)
        assertNull(fine.error)
    }

    @Test
    fun theCancelButtonClosesTheInputDialogAndTheActualAmountStays() {
        world.saveActual(world.current, 11_600)
        val h = harness()
        h.openInput("活存")
        h.actions.setActual("5")

        h.actions.cancelInput()

        assertNull(h.state.inputDialog)
        assertEquals("NT$ 11,600", values(h.row("活存"))["實際金額"])
        assertEquals(emptyList(), h.shown)
    }

    // ---- the input dialog: the save (frames 262:1150, 262:1222, 262:1322, 262:1421) ----

    @Test
    fun aSaveWithAnAmountThatIsNotTheBookAmountClosesTheDialogKeepsTheMonthUnreconciledAndShowsTheSavedMessageAsFrame262_1421() {
        val h = harness()
        h.openInput("活存")
        h.actions.setActual("11600")

        h.actions.saveInput()

        assertNull(h.state.inputDialog)
        val row = h.row("活存")
        assertEquals("未對帳", row.statusText)
        assertEquals("NT$ 11,600", values(row)["實際金額"])
        assertEquals("-NT$ 100", values(row)["差額"])
        assertEquals(listOf(ReconciliationAction.EDIT, ReconciliationAction.CREATE_ADJUSTMENT), row.actions)
        assertEquals(listOf("儲存成功，此對象(活存)的實際金額已儲存。" to false), h.shown)
    }

    @Test
    fun aSaveOfTheBookAmountClosesTheDialogReconcilesTheMonthWithTheDateOfTodayAndShowsTheReconciledMessageAsFrame262_1322() {
        val h = harness()
        h.openInput("國泰卡")
        h.actions.setActual("1300")

        h.actions.saveInput()

        assertNull(h.state.inputDialog)
        val row = h.row("國泰卡")
        assertEquals("已對帳", row.statusText)
        assertEquals("2026/11/05", values(row)["對帳日期"])
        assertEquals(listOf(ReconciliationAction.UNDO), row.actions)
        assertEquals(listOf("對帳成功，此對象(國泰卡)已對帳。" to false), h.shown)
    }

    @Test
    fun aSaveOfAnArchivedObjectClosesTheDialogReloadsThePageWithoutItAndShowsTheArchivedErrorAsFrame262_1150() {
        val h = harness()
        h.openInput("活存")
        h.actions.setActual("11600")
        world.accountRepo.save(world.accountRepo.get(world.current.id)!!.copy(archived = true))

        h.actions.saveInput()

        assertNull(h.state.inputDialog)
        assertEquals(listOf("國泰卡", "玉山卡"), h.state.rows.map { it.name })
        assertEquals(listOf("儲存失敗，此對象(活存)已封存。" to true), h.shown)
    }

    @Test
    fun aFailedWriteKeepsTheDialogOpenWithTheInputAndShowsTheFailureOnceAsFrame262_1222() {
        val h = harness()
        h.openInput("活存")
        h.actions.setActual("11600")
        world.entries.failSaves = true

        h.actions.saveInput()

        val dialog = assertNotNull(h.state.inputDialog)
        assertEquals("11600", dialog.amountText)
        assertFalse(dialog.saving)
        assertEquals(listOf("儲存失敗，請重新操作。" to true), h.shown)
        assertEquals("未對帳", h.row("活存").statusText)
        assertEquals("-", values(h.row("活存"))["實際金額"])
    }

    @Test
    fun afterAFailedWriteTheSaveCanBeTappedAgainAndTheSecondFailureShowsAgainAndTheRetrySucceeds() {
        val h = harness()
        h.openInput("活存")
        h.actions.setActual("11600")
        world.entries.failSaves = true
        h.actions.saveInput()

        h.actions.saveInput()
        val afterTwoFailures = h.shown.toList()
        world.entries.failSaves = false
        h.actions.saveInput()

        assertEquals(listOf("儲存失敗，請重新操作。" to true, "儲存失敗，請重新操作。" to true), afterTwoFailures)
        assertNull(h.state.inputDialog)
        assertEquals("NT$ 11,600", values(h.row("活存"))["實際金額"])
        assertEquals("儲存成功，此對象(活存)的實際金額已儲存。" to false, h.shown.last())
    }

    @Test
    fun theArchivedCheckComesBeforeTheWriteFailureSoAnArchivedObjectThatCannotBeWrittenShowsTheArchivedError() {
        val h = harness()
        h.openInput("玉山卡")
        h.actions.setActual("3300")
        world.archive(world.esun)
        world.entries.failSaves = true

        h.actions.saveInput()

        assertNull(h.state.inputDialog)
        assertEquals(listOf("儲存失敗，此對象(玉山卡)已封存。" to true), h.shown)
    }

    @Test
    fun aSaveWithAnEmptyFieldOrAMessageStartsNothingAndReadsNothing() {
        val runner = DialogRunner()
        val h = harness(runner)
        h.openInput("活存")
        val callsBefore = runner.calls

        h.actions.saveInput()
        h.actions.setActual("11600.5")
        h.actions.saveInput()

        assertEquals(callsBefore, runner.calls)
        val dialog = assertNotNull(h.state.inputDialog)
        assertFalse(dialog.saving)
        assertEquals(emptyList(), h.shown)
    }

    @Test
    fun theMaskShowsWhileTheSaveRunsAndATapOnAnyControlStartsNothing() {
        val runner = DialogRunner()
        val h = harness(runner)
        h.openInput("活存")
        h.actions.setActual("11600")
        runner.gate = CompletableDeferred()
        val callsBefore = runner.calls

        val saving = launchNow { h.actions.saveInput() }
        val during = h.state.inputDialog
        h.actions.saveInput()
        h.actions.cancelInput()
        h.actions.setActual("5")
        val duringAfterTheTaps = h.state.inputDialog
        val callsDuring = runner.calls
        runner.gate!!.complete(Unit)
        runBlocking { saving.join() }

        assertEquals(true, during?.saving)
        assertEquals("11600", duringAfterTheTaps?.amountText)
        assertEquals(callsBefore + 1, callsDuring)
        assertNull(h.state.inputDialog)
        assertEquals(1, h.shown.size)
        assertEquals("NT$ 11,600", values(h.row("活存"))["實際金額"])
    }

    @Test
    fun aSaveOfAForeignAmountWithTwoDecimalsSavesTheAmountInTheSmallestUnit() {
        world.usd()
        val h = harness()
        h.openInput("美元活存帳戶")
        h.actions.setActual("1222.56")

        h.actions.saveInput()

        assertEquals("USD 1,222.56", values(h.row("美元活存帳戶"))["實際金額"])
        assertEquals("-USD 12.00", values(h.row("美元活存帳戶"))["差額"])
    }

    @Test
    fun aCatchUpThatEndsWhileTheInputDialogIsOpenKeepsTheTypedTextAndReadsThePageWhenTheDialogCloses() {
        val h = harness()
        h.openInput("活存")
        h.actions.setActual("11600")

        world.income(world.current, 100)
        h.actions.reloadAfterCatchUp()
        val whileOpen = h.state
        h.actions.cancelInput()

        assertEquals("11600", whileOpen.inputDialog?.amountText)
        assertEquals("NT$ 11,700", values(whileOpen.rows.first { it.name == "活存" })["帳面金額"], "the page behind the dialog is not read while the dialog is open")
        assertNull(h.state.inputDialog)
        assertEquals("NT$ 11,800", values(h.row("活存"))["帳面金額"])
    }

    // ---- the adjustment dialog: cancel and confirm (frames 264:578, 264:679, 264:781) ----

    @Test
    fun theCancelButtonClosesTheAdjustmentDialogAndNoRecordIsCreated() {
        world.saveActual(world.current, 11_600)
        val h = harness()
        h.openAdjustment("活存")

        h.actions.cancelAdjust()

        assertNull(h.state.adjustmentDialog)
        assertEquals(0, world.adjustmentRecords())
        assertEquals("未對帳", h.row("活存").statusText)
        assertEquals(emptyList(), h.shown)
    }

    @Test
    fun theConfirmCreatesTheRecordReconcilesTheMonthAndShowsTheCreatedMessageAsFrame264_781() {
        world.saveActual(world.current, 11_600)
        val h = harness()
        h.openAdjustment("活存")

        h.actions.confirmAdjust()

        assertNull(h.state.adjustmentDialog)
        assertEquals(1, world.adjustmentRecords())
        val row = h.row("活存")
        assertEquals("已對帳", row.statusText)
        assertEquals("NT$ 11,600", values(row)["帳面金額"])
        assertEquals("NT$ 11,600", values(row)["實際金額"])
        assertEquals("NT$ 0", values(row)["差額"])
        assertEquals("2026/11/05", values(row)["對帳日期"])
        assertEquals(listOf("建立成功，此對象(活存)的調整紀錄已建立，並已對帳。" to false), h.shown)
    }

    @Test
    fun aDifferenceThatChangedWhileTheDialogWasOpenClosesTheDialogCreatesNothingAndShowsTheChangedErrorAsFrame264_578() {
        world.saveActual(world.current, 11_600)
        val h = harness()
        h.openAdjustment("活存")
        world.income(world.current, 100)

        h.actions.confirmAdjust()

        assertNull(h.state.adjustmentDialog)
        assertEquals(0, world.adjustmentRecords())
        assertEquals(listOf("建立失敗，此對象(活存)的差額已改變，請重新確認。" to true), h.shown)
        assertEquals("NT$ 11,800", values(h.row("活存"))["帳面金額"])
        assertEquals("-NT$ 200", values(h.row("活存"))["差額"])
    }

    @Test
    fun anArchivedObjectAtTheConfirmClosesTheDialogAndShowsTheArchivedError() {
        world.saveActual(world.esun, 3_300)
        val h = harness()
        h.openAdjustment("玉山卡")
        world.archive(world.esun)

        h.actions.confirmAdjust()

        assertNull(h.state.adjustmentDialog)
        assertEquals(0, world.adjustmentRecords())
        assertEquals(listOf("建立失敗，此對象(玉山卡)已封存。" to true), h.shown)
    }

    @Test
    fun theArchivedCheckComesBeforeTheChangedDifferenceAtTheConfirm() {
        world.saveActual(world.current, 11_600)
        val h = harness()
        h.openAdjustment("活存")
        world.income(world.current, 100)
        world.accountRepo.save(world.accountRepo.get(world.current.id)!!.copy(archived = true))

        h.actions.confirmAdjust()

        assertEquals(listOf("建立失敗，此對象(活存)已封存。" to true), h.shown)
    }

    @Test
    fun aFailedWriteKeepsTheAdjustmentDialogOpenAndShowsTheFailureOnceAsFrame264_679() {
        world.saveActual(world.current, 11_600)
        val h = harness()
        h.openAdjustment("活存")
        world.entries.failSaves = true

        h.actions.confirmAdjust()

        val dialog = assertNotNull(h.state.adjustmentDialog)
        assertFalse(dialog.saving)
        assertEquals(listOf("建立失敗，請重新操作。" to true), h.shown)
        assertEquals(0, world.adjustmentRecords(), "a failed write leaves no adjustment record")
    }

    @Test
    fun afterAFailedWriteTheConfirmCanBeTappedAgainAndTheRetryCreatesExactlyOneRecord() {
        world.saveActual(world.current, 11_600)
        val h = harness()
        h.openAdjustment("活存")
        world.entries.failSaves = true
        h.actions.confirmAdjust()
        h.actions.confirmAdjust()
        val afterTwoFailures = h.shown.toList()
        world.entries.failSaves = false

        h.actions.confirmAdjust()

        assertEquals(2, afterTwoFailures.size)
        assertNull(h.state.adjustmentDialog)
        assertEquals(1, world.adjustmentRecords())
        assertEquals("建立成功，此對象(活存)的調整紀錄已建立，並已對帳。" to false, h.shown.last())
    }

    @Test
    fun theMaskShowsWhileTheCreateRunsAndAFurtherConfirmOrCancelStartsNothingSoOnlyOneRecordIsCreated() {
        val runner = DialogRunner()
        world.saveActual(world.current, 11_600)
        val h = harness(runner)
        h.openAdjustment("活存")
        runner.gate = CompletableDeferred()
        val callsBefore = runner.calls

        val confirming = launchNow { h.actions.confirmAdjust() }
        val during = h.state.adjustmentDialog
        h.actions.confirmAdjust()
        h.actions.cancelAdjust()
        val callsDuring = runner.calls
        runner.gate!!.complete(Unit)
        runBlocking { confirming.join() }

        assertEquals(true, during?.saving)
        assertEquals(callsBefore + 1, callsDuring)
        assertNull(h.state.adjustmentDialog)
        assertEquals(1, world.adjustmentRecords())
        assertEquals(1, h.shown.size)
    }

    @Test
    fun theConfirmOfACardRefundCreatesTheRefundAndReconcilesTheCard() {
        world.saveActual(world.cathay, 1_200)
        val h = harness()
        h.openAdjustment("國泰卡")

        h.actions.confirmAdjust()

        val row = h.row("國泰卡")
        assertEquals("已對帳", row.statusText)
        assertEquals("NT$ 1,200", values(row)["帳面金額"])
        assertEquals("建立成功，此對象(國泰卡)的調整紀錄已建立，並已對帳。" to false, h.shown.single())
    }

    @Test
    fun aCatchUpThatEndsWhileTheAdjustmentDialogIsOpenWaitsAndReadsThePageWhenTheDialogCloses() {
        world.saveActual(world.current, 11_600)
        val h = harness()
        h.openAdjustment("活存")

        world.income(world.current, 100)
        h.actions.reloadAfterCatchUp()
        val whileOpen = h.state
        h.actions.cancelAdjust()

        assertNotNull(whileOpen.adjustmentDialog)
        assertEquals("NT$ 11,700", values(whileOpen.rows.first { it.name == "活存" })["帳面金額"])
        assertEquals("NT$ 11,800", values(h.row("活存"))["帳面金額"])
    }

    @Test
    fun aKeyThatComesAfterAFailedWriteEndedAndBeforeItsResultIsDrawnChangesNothingSoTheNextSaveWritesTheAmountOnTheScreen() {
        val runner = HeldRunner()
        val h = harness(runner)
        h.openInput("活存")
        h.actions.setActual("1000")
        world.entries.failSaves = true
        runner.hold = CompletableDeferred()

        val saving = launchNow { h.actions.saveInput() }
        h.actions.setActual("10000")
        runner.hold!!.complete(Unit)
        runBlocking { saving.join() }
        val shownAfterTheFailedSave = h.state.inputDialog?.amountText
        world.entries.failSaves = false
        runner.hold = null
        h.actions.saveInput()

        assertEquals("1000", shownAfterTheFailedSave, "the field shows the amount that the next save writes")
        assertNull(h.state.inputDialog)
        assertEquals("NT$ 1,000", values(h.row("活存"))["實際金額"])
    }

    // ---- a reload that is asked while a write runs ----

    @Test
    fun aReloadAskedWhileTheSaveRunsIsReadOnceWhenTheSaveEndsAndNotBefore() {
        val runner = HeldRunner()
        val h = harness(runner)
        h.openInput("活存")
        h.actions.setActual("11600")
        runner.hold = CompletableDeferred()

        val saving = launchNow { h.actions.saveInput() }
        val callsWhileTheSaveRuns = runner.calls
        h.actions.reloadAfterCatchUp()
        h.actions.reloadAfterCatchUp()
        val callsAfterTheAsks = runner.calls
        runner.hold!!.complete(Unit)
        runBlocking { saving.join() }

        assertEquals(callsWhileTheSaveRuns, callsAfterTheAsks, "no read starts while the save runs")
        assertEquals(callsWhileTheSaveRuns + 1, runner.calls, "the two asks give one read when the save ends")
    }

    @Test
    fun aReloadAskedWhileTheCreateRunsIsReadOnceWhenTheCreateEndsAndNotBefore() {
        world.saveActual(world.current, 11_600)
        val runner = HeldRunner()
        val h = harness(runner)
        h.openAdjustment("活存")
        runner.hold = CompletableDeferred()

        val confirming = launchNow { h.actions.confirmAdjust() }
        val callsWhileTheCreateRuns = runner.calls
        h.actions.reloadAfterCatchUp()
        val callsAfterTheAsk = runner.calls
        runner.hold!!.complete(Unit)
        runBlocking { confirming.join() }

        assertEquals(callsWhileTheCreateRuns, callsAfterTheAsk, "no read starts while the create runs")
        assertEquals(callsWhileTheCreateRuns + 1, runner.calls)
    }

    @Test
    fun theReconciledStateOfTheModelAfterTheConfirmIsReconciledForTheTarget() {
        world.saveActual(world.current, 11_600)
        val h = harness()
        h.openAdjustment("活存")

        h.actions.confirmAdjust()

        val rows = world.reconciliation.rows(YearMonth(2026, 10))
        assertEquals(ReconciliationStatus.RECONCILED, rows.first { it.target == ReconciliationTarget.OfAccount(world.current.id) }.status)
    }
}

/**
 * The dialogs as the Compose runtime draws them, from the state of the real [ReconciliationPageModel] through the real handlers of the screen:
 * a tap or an edit runs the handler that the app runs, so what a frame shows after it is what the user sees (frames `stage-4 輸入實際金額 ...`
 * and `stage-4 建立調整紀錄 ...`; the snackbar is the one of the app root, so a message is read from what the screen hands to it). Each test
 * runs in the light and in the dark theme.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ReconciliationDialogsContentTest(private val dark: Boolean) {
    // A tall phone: the page shows its cards without scrolling, so every control is in the tree.
    private val phone = Phone(360, 2400, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = ReconciliationScreenWorld()
    private val shown = mutableListOf<Pair<String, Boolean>>()
    private lateinit var screen: ReconciliationScreenState
    private lateinit var actions: ReconciliationScreenActions
    private val scheme get() = tealFinanceColorScheme(dark)

    private val runner = DialogRunner()

    private fun show() {
        screen = ReconciliationScreenState(reconciliationEntering(world.today)) { text, isError -> shown += text to isError }
        actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner)
        compose.setContent { AccountingAppTheme(dark = dark) { ReconciliationPageContent(screen.page, actions.handlers {}) } }
        runBlocking { actions.enter { world.rolledBackModel() } }
        compose.waitForIdle()
    }

    private fun controls(label: String) = compose.onAllNodes(hasClickAction() and (hasText(label) or hasContentDescription(label)))

    private fun count(label: String) = controls(label).fetchSemanticsNodes().size

    private fun tap(label: String, index: Int = 0) {
        controls(label)[index].performClick()
        compose.waitForIdle()
    }

    /** The edit icon of the card [name]: the nth edit icon in the order of the cards that have one. */
    private fun tapEdit(name: String) {
        val index = screen.page.rows.filter { ReconciliationAction.EDIT in it.actions }.indexOfFirst { it.name == name }
        tap("輸入實際金額", index)
    }

    private fun tapAdjust(name: String) {
        val index = screen.page.rows.filter { ReconciliationAction.CREATE_ADJUSTMENT in it.actions }.indexOfFirst { it.name == name }
        tap("建立調整紀錄", index)
    }

    /** The root of the window on top: the dialog, when one is open. */
    private fun topRoot(): Any = compose.onAllNodes(isRoot()).fetchSemanticsNodes().last().root!!

    /** What the dialog window shows from top to bottom: its texts and the text of its field, in the order of the window. */
    private fun dialogTexts(): List<String> {
        val top = topRoot()
        return compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) or SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
            .filter { it.root === top }
            // The box of the text of a field starts at the top of the field, above its label: its text comes after the label.
            .sortedWith(compareBy({ it.boundsInRoot.top + if (SemanticsProperties.EditableText in it.config) EDITABLE_OFFSET else 0f }, { it.boundsInRoot.left }))
            .flatMap { node ->
                node.config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it.text) }
                    ?: node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            }
            .filter { it.isNotEmpty() }
    }

    private fun assertDialogShows(vararg expected: String) {
        val texts = dialogTexts()
        var from = 0
        expected.forEach { text ->
            val at = texts.drop(from).indexOf(text)
            assertTrue(at >= 0, "the text [$text] is not in the dialog after position $from. Texts of the dialog: $texts")
            from += at + 1
        }
    }

    private fun assertDialogDoesNotShow(vararg absent: String) {
        val texts = dialogTexts()
        absent.forEach { assertFalse(it in texts, "the text [$it] must not show in the dialog. Texts: $texts") }
    }

    private fun field() = compose.onNode(hasSetTextAction())

    private fun fieldText(): String = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().single().config[SemanticsProperties.EditableText].text

    private fun type(text: String) {
        field().performTextReplacement(text)
        compose.waitForIdle()
    }

    private fun saveButton() = compose.onAllNodes(hasText("儲存") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).onFirst()

    private fun textColor(text: String): Color {
        val top = topRoot()
        val node = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().last { it.root === top }
        val layouts = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!(layouts)
        return layouts.first().layoutInput.style.color
    }

    private fun textStyleOf(text: String): TextStyle {
        val top = topRoot()
        val node = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().last { it.root === top }
        val layouts = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!(layouts)
        return layouts.first().layoutInput.style
    }

    private fun pressBackInTheTopWindow() {
        val top = (topRoot() as android.view.View).rootView
        compose.runOnUiThread {
            top.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            top.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
    }

    // ---- frame 262:176 `stage-4 輸入實際金額 Dialog 帳戶 空白` ----

    @Test
    fun frame262_176TheEditIconOpensTheDialogWithTheLabelThePlaceholderAndASaveButtonThatIsOff() {
        show()

        tapEdit("活存")

        assertDialogShows(
            "輸入實際金額", "活存（2026/10）", "帳面金額", "NT$ 11,700（比對日 2026/10/31）", "月底實際餘額", "請輸入實際金額", "取消", "儲存",
        )
        assertEquals(1, count("取消"))
        saveButton().assertIsNotEnabled()
        assertEquals("", fieldText())
        assertEquals(emptyList(), shown)
    }

    @Test
    fun frame262_176TheFieldHasTheFocusSoItsBorderAndLabelAreTheAccentColourOfTheFrame() {
        show()

        tapEdit("活存")

        field().assertIsFocused()
        assertEquals(scheme.primary, textColor("月底實際餘額"), "the label is the accent colour while the field has the focus (node 262:10)")
        assertEquals(tealFinanceSecondaryTextColor(scheme), textColor("請輸入實際金額"), "the placeholder is the muted colour (node 262:11)")
    }

    @Test
    fun frame262_176TheTextsOfTheDialogHaveTheSizesAndColoursOfTheFrame() {
        show()

        tapEdit("活存")

        assertEquals(20.sp, textStyleOf("輸入實際金額").fontSize)
        assertEquals(30.sp, textStyleOf("輸入實際金額").lineHeight)
        assertEquals(scheme.onSurface, textColor("輸入實際金額"))
        assertEquals(16.sp, textStyleOf("活存（2026/10）").fontSize)
        assertEquals(tealFinanceSecondaryTextColor(scheme), textColor("活存（2026/10）"), "the object line is muted (node 262:4)")
        assertEquals(12.sp, textStyleOf("帳面金額").fontSize)
        assertEquals(tealFinanceSecondaryTextColor(scheme), textColor("帳面金額"), "the label of the book amount is muted (node 262:6)")
        assertEquals(16.sp, textStyleOf("NT$ 11,700（比對日 2026/10/31）").fontSize)
        assertEquals(scheme.onSurface, textColor("NT$ 11,700（比對日 2026/10/31）"), "the book amount is the text colour (node 262:7)")
    }

    @Test
    fun theInputDialogDrawsExactlyTheTextsOfTheFrameAndNothingThatOnlyScreensJsonHas() {
        show()

        tapEdit("活存")

        assertEquals(
            listOf("輸入實際金額", "活存（2026/10）", "帳面金額", "NT$ 11,700（比對日 2026/10/31）", "月底實際餘額", "請輸入實際金額", "取消", "儲存"),
            dialogTexts(),
        )
    }

    @Test
    fun theAdjustmentDialogDrawsExactlyTheTextsOfTheFrameAndNothingThatOnlyScreensJsonHas() {
        world.saveActual(world.current, 11_600)
        show()

        tapAdjust("活存")

        assertEquals(
            listOf(
                "建立調整紀錄",
                "是否為帳戶(活存)建立調整紀錄？將新增一筆支出紀錄，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」。",
                "取消", "確認",
            ),
            dialogTexts(),
        )
    }

    // ---- frame 262:274 `stage-4 輸入實際金額 Dialog 帳戶 已填寫` ----

    @Test
    fun frame262_274TheDialogShowsTheSavedAmountWithItsSeparatorAndASaveButtonThatIsOn() {
        world.saveActual(world.current, 11_600)
        show()

        tapEdit("活存")

        assertDialogShows("輸入實際金額", "活存（2026/10）", "月底實際餘額", "11,600", "取消", "儲存")
        assertDialogDoesNotShow("請輸入實際金額")
        saveButton().assertIsEnabled()
        assertEquals("11,600", fieldText())
        assertEquals("11600", screen.page.inputDialog?.amountText, "the text of the model stays the digits")
    }

    // ---- frames 262:372, 262:470, 262:568 ----

    @Test
    fun frame262_372TheDialogOfACardWithAClosingDayShowsTheStatementAmount() {
        world.saveActual(world.esun, 3_300)
        show()

        tapEdit("玉山卡")

        assertDialogShows("輸入實際金額", "玉山卡（2026/10）", "帳面金額", "NT$ 3,200（比對日 2026/10/15）", "帳單金額", "3,300", "取消", "儲存")
        saveButton().assertIsEnabled()
    }

    @Test
    fun frame262_470TheDialogOfACardWithNoClosingDayShowsTheUnpaidAmountOfTheMonthEnd() {
        world.savedAndNotReconciled(world.cathay, 1_300)
        show()

        tapEdit("國泰卡")

        assertDialogShows("輸入實際金額", "國泰卡（2026/10）", "帳面金額", "NT$ 1,300（比對日 2026/10/31）", "月底未繳金額", "1,300", "取消", "儲存")
    }

    @Test
    fun frame262_568TheDialogOfAForeignAccountShowsTheAmountInItsCurrencyWithItsDecimals() {
        val usd = world.usd()
        world.saveActual(usd, 122_256)
        show()

        tapEdit("美元活存帳戶")

        assertDialogShows(
            "輸入實際金額", "美元活存帳戶（2026/10）", "帳面金額", "USD 1,234.56（比對日 2026/10/31）", "月底實際餘額", "1,222.56", "取消", "儲存",
        )
        assertEquals("1,222.56", fieldText())
    }

    // ---- frames 262:664, 262:762, 262:858, 262:956: the validation messages ----

    private fun assertTheErrorFrame(typed: String, drawnAs: String, message: String, label: String = "月底實際餘額") {
        type(typed)

        assertDialogShows("輸入實際金額", label, drawnAs, message, "取消", "儲存")
        saveButton().assertIsNotEnabled()
        assertEquals(drawnAs, fieldText())
        assertEquals(scheme.error, textColor(message), "the message is in the error colour (node 262:87)")
        assertEquals(scheme.error, textColor(label), "the label is in the error colour (node 262:85)")
        assertEquals(12.sp, textStyleOf(message).fontSize)
    }

    @Test
    fun frame262_664AnAmountAboveTheRangeShowsTheMessageOfTheIntegerCurrenciesAndASaveButtonThatIsOff() {
        show()
        tapEdit("活存")

        assertTheErrorFrame("1000000000", "1,000,000,000", "金額需介於 -999,999,999 與 999,999,999 之間。")
    }

    @Test
    fun frame262_762AnAmountAboveTheRangeOfADecimalCurrencyShowsTheMessageWithTwoDecimals() {
        world.usd()
        show()
        tapEdit("美元活存帳戶")

        assertTheErrorFrame("1000000000.00", "1,000,000,000.00", "金額需介於 -999,999,999.99 與 999,999,999.99 之間。")
    }

    @Test
    fun frame262_858ADecimalInAnIntegerCurrencyShowsTheMustBeWholeMessage() {
        show()
        tapEdit("活存")

        assertTheErrorFrame("11600.5", "11,600.5", "金額需為整數。")
    }

    @Test
    fun frame262_956ThreeDecimalsShowTheAtMostTwoDecimalsMessage() {
        world.usd()
        show()
        tapEdit("美元活存帳戶")

        assertTheErrorFrame("1222.567", "1,222.567", "金額至多兩位小數。")
    }

    @Test
    fun theMessageOfAnAmountOfACardOutOfRangeIsTheIntegerMessage() {
        show()
        tapEdit("玉山卡")

        assertTheErrorFrame("-1000000000", "-1,000,000,000", "金額需介於 -999,999,999 與 999,999,999 之間。", label = "帳單金額")
    }

    // ---- the redraw after an edit ----

    @Test
    fun afterEachEditTheDialogDrawsAgainTheMessageComesAndGoesAndTheSaveButtonSwitches() {
        show()
        tapEdit("活存")
        saveButton().assertIsNotEnabled()

        type("11600")
        val afterAFineAmount = dialogTexts()
        val saveAfterAFineAmount = saveButton().fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)
        type("11600.5")
        val afterADecimal = dialogTexts()
        val saveAfterADecimal = saveButton().fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)
        type("")
        val afterEmpty = dialogTexts()
        val saveAfterEmpty = saveButton().fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)

        assertTrue("11,600" in afterAFineAmount && "金額需為整數。" !in afterAFineAmount)
        assertFalse(saveAfterAFineAmount)
        assertTrue("金額需為整數。" in afterADecimal && "11,600.5" in afterADecimal)
        assertTrue(saveAfterADecimal)
        assertTrue("請輸入實際金額" in afterEmpty && "金額需為整數。" !in afterEmpty)
        assertTrue(saveAfterEmpty)
    }

    @Test
    fun aNegativeAmountIsDrawnWithItsSignAndItsSeparatorsAndTheSaveButtonStaysOn() {
        show()
        tapEdit("玉山卡")

        type("-1234567")

        assertEquals("-1,234,567", fieldText())
        saveButton().assertIsEnabled()
        assertDialogDoesNotShow("金額需介於 -999,999,999 與 999,999,999 之間。")
    }

    // ---- the cancel button and the back key ----

    @Test
    fun theCancelButtonClosesTheInputDialogAndTheActualAmountStays() {
        world.saveActual(world.current, 11_600)
        show()
        tapEdit("活存")
        type("5")

        tap("取消")

        assertEquals(0, compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
        assertEquals(null, screen.page.inputDialog)
        assertEquals("NT$ 11,600", screen.page.rows.first { it.name == "活存" }.actualAmountText)
        assertEquals(emptyList(), shown)
    }

    @Test
    fun theBackKeyClosesTheInputDialogAndTheAdjustmentDialog() {
        world.saveActual(world.current, 11_600)
        show()
        tapEdit("活存")

        pressBackInTheTopWindow()
        compose.waitForIdle()
        val afterTheInputDialog = screen.page.inputDialog
        tapAdjust("活存")
        pressBackInTheTopWindow()
        compose.waitForIdle()

        assertNull(afterTheInputDialog)
        assertNull(screen.page.adjustmentDialog)
    }

    // ---- frame 262:1052 `stage-4 輸入實際金額 Dialog 儲存中` ----

    @Test
    fun frame262_1052WhileTheSaveRunsTheMaskShowsTheSpinnerAndSavingAndTheControlsTakeNoTap() {
        world.saveActual(world.current, 11_600)
        show()
        tapEdit("活存")
        runner.gate = CompletableDeferred()

        saveButton().performClick()
        compose.waitForIdle()
        val whileTheSaveRuns = dialogTexts()
        val callsDuring = runner.calls
        saveButton().performClick()
        tap("取消")
        val dialogAfterTheTaps = screen.page.inputDialog
        pressBackInTheTopWindow()
        compose.waitForIdle()
        val dialogAfterBack = screen.page.inputDialog
        runner.gate!!.complete(Unit)
        compose.waitForIdle()

        assertTrue("儲存中" in whileTheSaveRuns, "mask text. Texts: $whileTheSaveRuns")
        assertEquals(true, dialogAfterTheTaps?.saving)
        assertEquals(true, dialogAfterBack?.saving, "the back key does not close the dialog while the save runs")
        assertEquals(callsDuring, runner.calls, "no second write started")
        assertNull(screen.page.inputDialog)
        assertEquals(listOf("儲存成功，此對象(活存)的實際金額已儲存。" to false), shown)
    }

    @Test
    fun theTextOfTheMaskOfTheInputDialogIs14WithTheLineBoxOf21AndTheMutedColourAsFrameNode262_160() {
        world.saveActual(world.current, 11_600)
        show()
        tapEdit("活存")
        runner.gate = CompletableDeferred()
        saveButton().performClick()
        compose.waitForIdle()

        assertEquals(14.sp, textStyleOf("儲存中").fontSize)
        assertEquals(21.sp, textStyleOf("儲存中").lineHeight)
        assertEquals(FontWeight.Normal, textStyleOf("儲存中").fontWeight)
        assertEquals(tealFinanceSecondaryTextColor(scheme), textColor("儲存中"))
        runner.gate!!.complete(Unit)
        compose.waitForIdle()
    }

    /** The window of the dialog (the top window) drawn into a bitmap. */
    private inner class TopWindow {
        private val topRoot = topRoot()
        val bitmap: Bitmap

        init {
            val view = topRoot as android.view.View
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        }

        fun boundsOf(text: String): androidx.compose.ui.geometry.Rect =
            compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().last { it.root === topRoot }.boundsInRoot
    }

    /**
     * The mask is the surface colour with no see-through (frames 262:156, 264:42): every pixel of the dialog between its title and its buttons,
     * except the spinner and its text, is the surface colour, so the title, the lines, the field and the buttons under the mask do not show.
     */
    private fun assertTheMaskHidesWhatLiesUnderIt(maskText: String, parts: List<String>) {
        val window = TopWindow()
        val density = compose.density.density
        val bounds = parts.map(window::boundsOf)
        val left = bounds.minOf { it.left }.toInt()
        val top = bounds.minOf { it.top }.toInt()
        val right = bounds.maxOf { it.right }.toInt()
        val bottom = bounds.maxOf { it.bottom }.toInt()
        val label = window.boundsOf(maskText)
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
        assertTrue(checked > 20_000, "pixels checked: $checked")
    }

    @Test
    fun theMaskOfTheInputDialogIsTheSurfaceColourWithNoSeeThrough() {
        world.saveActual(world.current, 11_600)
        show()
        tapEdit("活存")
        runner.gate = CompletableDeferred()
        saveButton().performClick()
        compose.waitForIdle()
        assertTrue("儲存中" in dialogTexts())

        assertTheMaskHidesWhatLiesUnderIt("儲存中", listOf("輸入實際金額", "活存（2026/10）", "NT$ 11,700（比對日 2026/10/31）", "月底實際餘額", "取消", "儲存"))
        runner.gate!!.complete(Unit)
        compose.waitForIdle()
    }

    // ---- the saved results: frames 262:1150, 262:1222, 262:1322, 262:1421 ----

    private fun cardTexts(name: String): List<String> {
        val texts = compose.shownTexts()
        val at = texts.indexOf(name)
        return texts.drop(at).take(14)
    }

    @Test
    fun frame262_1421TheSaveOfAnotherAmountClosesTheDialogAndTheCardShowsTheDifferenceAndTheMessageGoesToTheSnackbar() {
        show()
        tapEdit("活存")
        type("11600")

        saveButton().performClick()
        compose.waitForIdle()

        assertEquals(0, compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
        compose.assertShownInOrder("活存", "未對帳", "帳戶", "比對日", "2026/10/31", "帳面金額", "NT$ 11,700", "實際金額", "NT$ 11,600", "差額", "-NT$ 100", "對帳日期", "-")
        assertEquals(listOf("儲存成功，此對象(活存)的實際金額已儲存。" to false), shown)
        assertEquals(1, count("建立調整紀錄"), "the card with a difference now draws the button")
    }

    @Test
    fun frame262_1322TheSaveOfTheBookAmountClosesTheDialogAndTheCardShowsReconciledWithTheDateOfToday() {
        show()
        tapEdit("國泰卡")
        type("1300")

        saveButton().performClick()
        compose.waitForIdle()

        compose.assertShownInOrder("國泰卡", "已對帳", "信用卡", "比對日", "2026/10/31", "帳面金額", "NT$ 1,300", "實際金額", "NT$ 1,300", "差額", "NT$ 0", "對帳日期", "2026/11/05")
        assertEquals(1, count("取消對帳"))
        assertEquals(listOf("對帳成功，此對象(國泰卡)已對帳。" to false), shown)
    }

    @Test
    fun frame262_1150AnArchivedObjectAtTheSaveClosesTheDialogReloadsThePageWithoutItAndShowsTheArchivedMessage() {
        show()
        tapEdit("活存")
        type("11600")
        world.accountRepo.save(world.accountRepo.get(world.current.id)!!.copy(archived = true))

        saveButton().performClick()
        compose.waitForIdle()

        assertEquals(0, compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodes(hasText("活存"), useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.assertShownInOrder("國泰卡", "玉山卡")
        assertEquals(listOf("儲存失敗，此對象(活存)已封存。" to true), shown)
    }

    @Test
    fun frame262_1222AFailedWriteKeepsTheDialogOpenWithTheInputAndHandsTheFailureToTheSnackbar() {
        show()
        tapEdit("活存")
        type("11600")
        world.entries.failSaves = true

        saveButton().performClick()
        compose.waitForIdle()

        assertDialogShows("輸入實際金額", "活存（2026/10）", "月底實際餘額", "11,600", "取消", "儲存")
        assertDialogDoesNotShow("儲存中")
        assertEquals("11,600", fieldText())
        saveButton().assertIsEnabled()
        assertEquals(listOf("儲存失敗，請重新操作。" to true), shown)
    }

    @Test
    fun afterAFailedWriteTheSecondSaveSucceedsAndTheDialogCloses() {
        show()
        tapEdit("活存")
        type("11600")
        world.entries.failSaves = true
        saveButton().performClick()
        compose.waitForIdle()
        world.entries.failSaves = false

        saveButton().performClick()
        compose.waitForIdle()

        assertEquals(0, compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
        assertEquals(listOf("儲存失敗，請重新操作。" to true, "儲存成功，此對象(活存)的實際金額已儲存。" to false), shown)
    }

    // ---- frame 264:84 and the other adjustment dialogs ----

    @Test
    fun frame264_84TheButtonOpensTheDialogOfAnAccountExpenseWithTheBodyOfTheFrame() {
        world.saveActual(world.current, 11_600)
        show()

        tapAdjust("活存")

        assertDialogShows(
            "建立調整紀錄",
            "是否為帳戶(活存)建立調整紀錄？將新增一筆支出紀錄，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」。",
            "取消", "確認",
        )
        assertEquals(1, count("取消"))
        assertEquals(1, count("確認"))
        assertDialogDoesNotShow("處理中")
        assertEquals(emptyList(), shown)
    }

    @Test
    fun frame264_84TheTextsOfTheDialogHaveTheSizesAndColoursOfTheFrame() {
        world.saveActual(world.current, 11_600)
        show()

        tapAdjust("活存")

        val body = "是否為帳戶(活存)建立調整紀錄？將新增一筆支出紀錄，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」。"
        assertEquals(20.sp, textStyleOf("建立調整紀錄").fontSize)
        assertEquals(scheme.onSurface, textColor("建立調整紀錄"))
        assertEquals(16.sp, textStyleOf(body).fontSize)
        assertEquals(24.sp, textStyleOf(body).lineHeight)
        assertEquals(tealFinanceSecondaryTextColor(scheme), textColor(body), "the body is muted (node 264:4)")
    }

    @Test
    fun frame264_184TheDialogOfAForeignAccountShowsTheAmountInItsCurrency() {
        val usd = world.usd()
        world.saveActual(usd, 122_256)
        show()

        tapAdjust("美元活存帳戶")

        assertDialogShows(
            "建立調整紀錄",
            "是否為帳戶(美元活存帳戶)建立調整紀錄？將新增一筆支出紀錄，金額 USD 12.00，日期 2026/10/31，分類為「對帳調整」。",
            "取消", "確認",
        )
    }

    @Test
    fun frame264_282TheDialogOfACardCardExpenseShowsTheCardBodyWithNoReward() {
        world.saveActual(world.esun, 3_300)
        show()

        tapAdjust("玉山卡")

        assertDialogShows(
            "建立調整紀錄",
            "是否為信用卡(玉山卡)建立調整紀錄？將新增一筆刷卡支出，金額 NT$ 100，日期 2026/10/15，分類為「對帳調整」，不計算回饋。",
            "取消", "確認",
        )
    }

    @Test
    fun frame264_380TheDialogOfACardRefundShowsTheRefundBody() {
        world.saveActual(world.cathay, 1_200)
        show()

        tapAdjust("國泰卡")

        assertDialogShows(
            "建立調整紀錄",
            "是否為信用卡(國泰卡)建立調整紀錄？將新增一筆刷退，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」，不計算回饋。",
            "取消", "確認",
        )
    }

    @Test
    fun frame264_478WhileTheCreateRunsTheMaskShowsTheSpinnerAndProcessingAndTheControlsTakeNoTap() {
        world.saveActual(world.current, 11_600)
        show()
        tapAdjust("活存")
        runner.gate = CompletableDeferred()

        tap("確認")
        val whileTheCreateRuns = dialogTexts()
        val callsDuring = runner.calls
        tap("確認")
        tap("取消")
        val dialogAfterTheTaps = screen.page.adjustmentDialog
        pressBackInTheTopWindow()
        compose.waitForIdle()
        val dialogAfterBack = screen.page.adjustmentDialog
        runner.gate!!.complete(Unit)
        compose.waitForIdle()

        assertTrue("處理中" in whileTheCreateRuns, "mask text. Texts: $whileTheCreateRuns")
        assertEquals(true, dialogAfterTheTaps?.saving)
        assertEquals(true, dialogAfterBack?.saving)
        assertEquals(callsDuring, runner.calls)
        assertNull(screen.page.adjustmentDialog)
        assertEquals(1, world.adjustmentRecords())
        assertEquals(1, shown.size)
    }

    @Test
    fun theTextOfTheMaskOfTheAdjustmentDialogIs14WithTheLineBoxOf21AsFrameNode264_46() {
        world.saveActual(world.current, 11_600)
        show()
        tapAdjust("活存")
        runner.gate = CompletableDeferred()
        tap("確認")

        assertEquals(14.sp, textStyleOf("處理中").fontSize)
        assertEquals(21.sp, textStyleOf("處理中").lineHeight)
        assertEquals(tealFinanceSecondaryTextColor(scheme), textColor("處理中"))
        runner.gate!!.complete(Unit)
        compose.waitForIdle()
    }

    @Test
    fun theMaskOfTheAdjustmentDialogIsTheSurfaceColourWithNoSeeThrough() {
        world.saveActual(world.current, 11_600)
        show()
        tapAdjust("活存")
        runner.gate = CompletableDeferred()
        tap("確認")
        assertTrue("處理中" in dialogTexts())

        assertTheMaskHidesWhatLiesUnderIt(
            "處理中",
            listOf("建立調整紀錄", "是否為帳戶(活存)建立調整紀錄？將新增一筆支出紀錄，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」。", "取消", "確認"),
        )
        runner.gate!!.complete(Unit)
        compose.waitForIdle()
    }

    @Test
    fun frame264_781TheConfirmClosesTheDialogAndTheCardShowsReconciledWithTheNewBookAmountAndTheMessageGoesToTheSnackbar() {
        world.saveActual(world.current, 11_600)
        show()
        tapAdjust("活存")

        tap("確認")

        compose.assertShownInOrder("活存", "已對帳", "帳戶", "比對日", "2026/10/31", "帳面金額", "NT$ 11,600", "實際金額", "NT$ 11,600", "差額", "NT$ 0", "對帳日期", "2026/11/05")
        assertEquals(1, count("取消對帳"))
        assertEquals(listOf("建立成功，此對象(活存)的調整紀錄已建立，並已對帳。" to false), shown)
        assertEquals(1, world.adjustmentRecords())
    }

    @Test
    fun frame264_578ADifferenceThatChangedClosesTheDialogAndThePageShowsTheNewDifferenceWithTheErrorMessage() {
        world.saveActual(world.current, 11_600)
        show()
        tapAdjust("活存")
        world.income(world.current, 100)

        tap("確認")

        compose.assertShownInOrder("活存", "未對帳", "帳戶", "比對日", "2026/10/31", "帳面金額", "NT$ 11,800", "實際金額", "NT$ 11,600", "差額", "-NT$ 200", "對帳日期", "-")
        assertEquals(listOf("建立失敗，此對象(活存)的差額已改變，請重新確認。" to true), shown)
        assertEquals(0, world.adjustmentRecords())
    }

    @Test
    fun frame264_679AFailedWriteKeepsTheAdjustmentDialogOpenAndHandsTheFailureToTheSnackbar() {
        world.saveActual(world.current, 11_600)
        show()
        tapAdjust("活存")
        world.entries.failSaves = true

        tap("確認")

        assertDialogShows("建立調整紀錄", "是否為帳戶(活存)建立調整紀錄？將新增一筆支出紀錄，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」。", "取消", "確認")
        assertDialogDoesNotShow("處理中")
        assertEquals(1, count("確認"))
        assertEquals(listOf("建立失敗，請重新操作。" to true), shown)
        assertEquals(0, world.adjustmentRecords())
    }

    @Test
    fun theCancelButtonClosesTheAdjustmentDialogAndNoRecordIsCreated() {
        world.saveActual(world.current, 11_600)
        show()
        tapAdjust("活存")

        tap("取消")

        assertEquals(0, count("確認"))
        assertNull(screen.page.adjustmentDialog)
        assertEquals(0, world.adjustmentRecords())
        assertEquals(emptyList(), shown)
    }

    companion object {
        /** The y offset that puts the text of a field after its label (the same as `shownTexts`). */
        private const val EDITABLE_OFFSET = 30f

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun themes(): List<Array<Any>> = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
    }
}

/**
 * The positions that the dialog frames give, read from the layout of the dialog (390 wide, frames 262:2 and 262:77): the title 24 under the
 * dialog top, the object line 46 under the title, the book amount label 86 and its value 106, the field label 156 and its value 174, the
 * buttons 224 under the title and 40 high (取消 52 wide, 儲存 76 wide), and 22 more with a message under the field.
 */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ReconciliationDialogsFrameGeometryTest {
    private val phone = Phone(390, 2400, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = ReconciliationScreenWorld()
    private lateinit var screen: ReconciliationScreenState
    private lateinit var actions: ReconciliationScreenActions

    private fun show() {
        screen = ReconciliationScreenState(reconciliationEntering(world.today)) { _, _ -> }
        actions = ReconciliationScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), object : BlockingRunner {
            override suspend fun <T> run(block: () -> T): T = block()
        })
        compose.setContent { AccountingAppTheme(dark = false) { ReconciliationPageContent(screen.page, actions.handlers {}) } }
        runBlocking { actions.enter { world.model() } }
        compose.waitForIdle()
    }

    private fun openInput(name: String) {
        val index = screen.page.rows.filter { ReconciliationAction.EDIT in it.actions }.indexOfFirst { it.name == name }
        compose.onAllNodes(hasClickAction() and hasContentDescription("輸入實際金額"))[index].performClick()
        compose.waitForIdle()
    }

    private fun top(): Any = compose.onAllNodes(isRoot()).fetchSemanticsNodes().last().root!!

    private fun bounds(text: String) =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().last { it.root === top() }.boundsInRoot

    private fun button(label: String) =
        compose.onAllNodes(hasClickAction() and hasText(label)).fetchSemanticsNodes().last { it.root === top() }.boundsInRoot

    private fun saveButton() =
        compose.onAllNodes(hasText("儲存") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).fetchSemanticsNodes().last { it.root === top() }.boundsInRoot

    @Test
    fun theDialogOfFrame262_2HoldsItsPartsAtTheYOfTheFrame() {
        show()
        openInput("活存")

        // The object line and the book amount are whole 24 high lines, so they are the anchors (frame y 70 and 130); a label or a value that the
        // frame centres in its line box starts up to 1 below its line box in the layout.
        val objectLine = bounds("活存（2026/10）").top
        val bookValue = bounds("NT$ 11,700（比對日 2026/10/31）").top
        assertEquals(60f, bookValue - objectLine, "the book amount (node 262:7: y 130, the object line y 70)")
        assertEquals(-20f, bounds("帳面金額").top - bookValue, 1f, "the label of the book amount (node 262:6: y 110)")
        assertEquals(50f, bounds("月底實際餘額").top - bookValue, 1f, "the label of the field (node 262:10: y 180)")
        assertEquals(68f, bounds("請輸入實際金額").top - bookValue, 1f, "the placeholder (node 262:11: y 198)")
        assertEquals(118f, button("取消").top - bookValue, "the buttons (node 262:12: y 248)")
        assertEquals(40f, button("取消").height)
        assertEquals(52f, button("取消").width, "取消 is 52 wide (node 262:13)")
        assertEquals(40f, saveButton().height)
        assertEquals(76f, saveButton().width, "儲存 is 76 wide (node 262:15)")
        assertEquals(8f, saveButton().left - button("取消").right, "the buttons are 8 apart")
    }

    @Test
    fun theButtonsEndAtTheRightEdgeOfTheContentOf264Wide() {
        show()
        openInput("活存")

        // The dialog is 312 wide with a padding of 24, so its content is 264 wide (frame 262:2) and the buttons end at its right edge.
        assertEquals(264f, saveButton().right - bounds("輸入實際金額").left)
    }

    @Test
    fun withAMessageTheMessageStands4UnderTheFieldAndTheButtonsMove22Down() {
        show()
        openInput("活存")
        val bookValue = bounds("NT$ 11,700（比對日 2026/10/31）").top
        val buttonsWithout = button("取消").top - bookValue
        compose.onNode(hasSetTextAction()).performTextReplacement("1000000000")
        compose.waitForIdle()

        val message = bounds("金額需介於 -999,999,999 與 999,999,999 之間。")
        assertEquals(106f, message.top - bookValue, 1f, "the message (node 262:87: y 236, the book amount y 130)")
        assertEquals(buttonsWithout + 22f, button("取消").top - bookValue, "the buttons move down by the message line and its gap (frame 262:77: 334 high against 312)")
    }
}

/**
 * The dialogs of the reconciliation page as a phone draws them, in the whole app on the real database (frames `stage-4 輸入實際金額 ...`,
 * `stage-4 建立調整紀錄 ...`): no text wraps or is cut and no parts overlap on any phone and font scale, with the data of the design and
 * with the longest names and the largest amounts, and the save and the confirm of a dialog reach the database and show the message of the
 * document.
 */
class ReconciliationDialogsLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val lastMonth: YearMonth get() = today.yearMonth.previous()
    private val lastMonthText: String get() = ReconciliationPageTexts.monthText(lastMonth)

    /** The fixed texts of the dialogs: with the largest font they still take one line, whole, inside the window. */
    private val tight get() = setOf("輸入實際金額", "建立調整紀錄", "取消", "儲存", "確認")

    private fun openPage(dark: Boolean = false) {
        open(dark)
        tap("對帳")
        waitFor(lastMonthText)
        settle()
    }

    private fun saveActual(s: AccountingServices, target: ReconciliationTarget, actual: Long) {
        s.reconciliation.saveActual(target, lastMonth, actual, today)
    }

    /** 現金 holds NT$ 3,200 and an actual amount of 3,000: the card draws the edit icon and the button 建立調整紀錄. */
    private fun seedCash(s: AccountingServices): String {
        val cash = s.accounts.create("現金", AccountType.CASH, 3_200).id
        saveActual(s, ReconciliationTarget.OfAccount(cash), 3_000)
        return cash
    }

    /** A foreign account with the longest name and the largest amount, and a card with the longest name and a difference. */
    private fun seedLongest(s: AccountingServices) {
        val usd = s.accounts.create(
            Longest.ACCOUNT_USD, AccountType.CURRENT, Longest.LARGE_USD_CENTS, currency = Currency.USD, initialRate = ExchangeRate.parse("32.123456"),
        ).id
        saveActual(s, ReconciliationTarget.OfAccount(usd), 0)
    }

    private fun seedLongestCard(s: AccountingServices) {
        val bound = s.accounts.create(Longest.ACCOUNT_A, AccountType.CURRENT, 0).id
        val card = s.cards.create(CardDraft(Longest.EXPENSE, bound, closingDay = 15, initialUnpaid = Longest.MAX_TWD)).id
        saveActual(s, ReconciliationTarget.OfCard(card), 0)
    }

    /**
     * The line of the book amount is a sentence: at the font of the design it stays on one line, and it may take a second line when the
     * system font is larger (the frame itself wraps the longer line of a foreign amount, frame 262:62).
     */
    private val bookLineWraps get() = if (designFont) emptySet() else setOf("NT$ 3,200（比對日 *")

    private val usdBook get() = "USD 9,999,999.99（比對日 ${lastMonthText}/*"

    @Test
    fun theInputDialogShowsItsTextsWholeWithTheDataOfTheDesign() {
        seed { seedCash(it) }
        openPage()
        tap("輸入實際金額")
        waitFor("月底實際餘額")
        settle()

        val dialog = check("input typical", Allowed(wraps = bookLineWraps), tight, top = true)

        if (!largestFont) assertOneRow("dialog buttons", dialog.topControl("取消").rect, dialog.topControl("儲存").rect)
        assertTrue(dialog.texts.any { it.text == "請輸入實際金額" } || dialog.texts.any { it.text == "3,000" })
    }

    @Test
    fun theInputDialogOfTheLongestForeignAccountShowsItsAmountsWholeAndItsNameMayWrap() {
        seed { seedLongest(it) }
        openPage()
        tap("輸入實際金額")
        waitFor("月底實際餘額")
        settle()

        val allowed = Allowed(wraps = setOf("${Longest.ACCOUNT_USD}（*", usdBook))
        check("input longest", allowed, tight, top = true)
    }

    @Test
    fun theInputDialogWithAMessageShowsTheMessageAndTheFieldWhole() {
        seed { seedCash(it) }
        openPage()
        tap("輸入實際金額")
        waitFor("月底實際餘額")
        type("月底實際餘額", "1000000000")
        waitFor("金額需介於 -999,999,999 與 999,999,999 之間。")
        settle()

        val allowed = Allowed(wraps = bookLineWraps + "金額需介於 -999,999,999 與 999,999,999 之間。")
        check("input message", allowed, tight, top = true)
    }

    @Test
    fun theAdjustmentDialogShowsItsBodyAndButtonsWholeWithTheDataOfTheDesign() {
        seed { seedCash(it) }
        openPage()
        tap("建立調整紀錄")
        waitFor("確認")
        settle()

        val dialog = check("adjustment typical", Allowed(wraps = setOf("是否為帳戶(現金)*")), tight, top = true)

        if (!largestFont) assertOneRow("dialog buttons", dialog.topControl("取消").rect, dialog.topControl("確認").rect)
    }

    @Test
    fun theAdjustmentDialogOfTheLongestForeignAccountShowsItsBodyWholeAndTheNameMayWrap() {
        seed { seedLongest(it) }
        openPage()
        tap("建立調整紀錄")
        waitFor("確認")
        settle()

        check("adjustment longest account", Allowed(wraps = setOf("是否為帳戶(${Longest.ACCOUNT_USD})*")), tight, top = true)
    }

    @Test
    fun theAdjustmentDialogOfTheLongestCardShowsItsBodyWholeAndTheNameMayWrap() {
        seed { seedLongestCard(it) }
        openPage()
        tap("建立調整紀錄")
        waitFor("確認")
        settle()

        check("adjustment longest card", Allowed(wraps = setOf("是否為信用卡(${Longest.EXPENSE})*")), tight, top = true)
    }

    @Test
    fun theDarkThemeShowsBothDialogsWithoutADefect() {
        seed { seedCash(it) }
        openPage(dark = true)
        tap("輸入實際金額")
        waitFor("月底實際餘額")
        settle()
        check("input dark", Allowed(wraps = bookLineWraps), tight, top = true)
        tap("取消")
        waitUntilGone("月底實際餘額")
        tap("建立調整紀錄")
        waitFor("確認")
        settle()

        check("adjustment dark", Allowed(wraps = setOf("是否為帳戶(現金)*")), tight, top = true)
    }

    @Test
    fun theSaveOfTheBookAmountReachesTheDatabaseAndShowsTheReconciledMessageAndTheCard() {
        seed { s -> s.accounts.create("現金", AccountType.CASH, 3_200) }
        openPage()
        tap("輸入實際金額")
        waitFor("月底實際餘額")
        type("月底實際餘額", "3200")
        tap("儲存")
        waitFor("對帳成功，此對象(現金)已對帳。")
        settle()

        val page = audit()
        assertTrue(page.texts.any { it.text == "已對帳" }, "the tag of the card. Texts: ${page.texts.map { it.text }}")
        assertTrue(page.controls.any { it.label == "取消對帳" })
        assertTrue(page.texts.none { it.text == "月底實際餘額" }, "the dialog is closed")
    }

    @Test
    fun theSaveOfAnotherAmountShowsTheSavedMessageAndTheDifferenceOfTheCard() {
        seed { s -> s.accounts.create("現金", AccountType.CASH, 3_200) }
        openPage()
        tap("輸入實際金額")
        waitFor("月底實際餘額")
        type("月底實際餘額", "3000")
        tap("儲存")
        waitFor("儲存成功，此對象(現金)的實際金額已儲存。")
        settle()

        val page = audit()
        assertTrue(page.texts.any { it.text == "-NT$ 200" }, "the difference. Texts: ${page.texts.map { it.text }}")
        assertTrue(page.controls.any { it.label == "建立調整紀錄" })
    }

    @Test
    fun theConfirmOfTheAdjustmentReachesTheDatabaseAndShowsTheCreatedMessageAndTheReconciledCard() {
        seed { seedCash(it) }
        openPage()
        tap("建立調整紀錄")
        waitFor("確認")
        tap("確認")
        waitFor("建立成功，此對象(現金)的調整紀錄已建立，並已對帳。")
        settle()

        val page = audit()
        assertTrue(page.texts.any { it.text == "已對帳" })
        assertTrue(page.texts.any { it.text == "NT$ 3,000" }, "the book amount after the record. Texts: ${page.texts.map { it.text }}")
        assertTrue(page.controls.none { it.label == "建立調整紀錄" })
    }
}

/**
 * The end of a catch-up that made records, with an input dialog or an adjustment dialog of the reconciliation page open in the whole app
 * (the dialog reports that it is open, so the page behind it is not read until it closes; the typed text stays).
 */
@RunWith(org.robolectric.RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ReconciliationDialogsCatchUpTest {
    private val phone = Phone(360, 2400, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = layoutComposeRule()

    private val app: AppContainer by lazy { AppContainer(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()) }
    private val today = com.accountingapp.domain.systemToday()
    private val lastMonth = today.yearMonth.previous()
    private val lastMonthText = ReconciliationPageTexts.monthText(lastMonth)
    private lateinit var accountId: String

    private fun shows(text: String) =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitForText(text: String) = compose.waitUntil(WAIT_MS) { shows(text) }

    private fun tap(label: String) {
        compose.onAllNodes(hasClickAction() and (hasText(label) or hasContentDescription(label)))[0].performClick()
        compose.waitForIdle()
    }

    /** An account of 5,000 with an actual amount of 4,000 for the last month (not reconciled, a difference of -1,000), then the page of that month. */
    private fun openThePage() {
        runBlocking {
            app.db { s ->
                accountId = s.accounts.create("活存", AccountType.CURRENT, 5_000).id
                s.reconciliation.saveActual(ReconciliationTarget.OfAccount(accountId), lastMonth, 4_000, today)
            }
        }
        compose.setContent { AccountingAppTheme(dark = false) { AppRoot(app) } }
        waitForText("新增紀錄")
        tap("對帳")
        waitForText(lastMonthText)
        waitForText("未對帳")
        compose.waitForIdle()
    }

    private fun aCatchUpRunThatSavesARecordInTheLastMonth() {
        val started = app.catchUp.start(CoroutineScope(Job() + Dispatchers.Default)) {
            app.db { s ->
                s.transactions.add(
                    TransactionDraft(
                        TransactionType.INCOME, CalendarDate(lastMonth.year, lastMonth.month, 10), 300, accountId,
                        categoryId = s.categories.list(CategoryType.INCOME).first().id,
                    ),
                )
                com.accountingapp.domain.recurring.CatchUpResult.Done(1)
            }
        }
        assertTrue(started, "the run of the catch-up started")
    }

    @Test
    fun theInputDialogHoldsTheReadBackKeepsTheTypedTextAndThePageReadsWhenTheDialogCloses() {
        openThePage()
        tap("輸入實際金額")
        waitForText("月底實際餘額")
        compose.onNode(hasSetTextAction()).performTextReplacement("4500")
        compose.waitForIdle()

        aCatchUpRunThatSavesARecordInTheLastMonth()
        waitForText("已補建 1 筆週期紀錄。")
        compose.waitForIdle()

        val fieldWhileOpen = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().single().config[SemanticsProperties.EditableText].text
        assertEquals("4,500", fieldWhileOpen, "the typed text stays")
        assertTrue(shows("NT$ 5,000"), "the page behind the dialog keeps its book amount")
        assertFalse(shows("NT$ 5,300"))

        tap("取消")
        waitForText("NT$ 5,300")
        compose.waitForIdle()

        assertFalse(shows("月底實際餘額"), "the dialog is closed")
        assertTrue(shows("-NT$ 1,300"), "the difference of the record. Texts: ${compose.shownTexts()}")
    }

    @Test
    fun theAdjustmentDialogHoldsTheReadBackAndThePageReadsWhenTheDialogCloses() {
        openThePage()
        tap("建立調整紀錄")
        waitForText("確認")

        aCatchUpRunThatSavesARecordInTheLastMonth()
        waitForText("已補建 1 筆週期紀錄。")
        compose.waitForIdle()

        assertTrue(shows("確認"), "the dialog stays open")
        assertTrue(shows("NT$ 5,000"), "the page behind the dialog keeps its book amount")

        tap("取消")
        waitForText("NT$ 5,300")
        compose.waitForIdle()

        assertFalse(shows("確認"), "the dialog is closed")
    }

    @Test
    fun theScreenReportsEachDialogAsOpenWhileItIsOpenAndAsClosedAfterIt() {
        runBlocking {
            app.db { s ->
                accountId = s.accounts.create("活存", AccountType.CURRENT, 5_000).id
                s.reconciliation.saveActual(ReconciliationTarget.OfAccount(accountId), lastMonth, 4_000, today)
            }
        }
        val reports = mutableListOf<Boolean>()
        compose.setContent {
            AccountingAppTheme(dark = false) { ReconciliationScreen(app, 0, { _, _ -> }, { reports += it }, {}) }
        }
        waitForText("未對帳")
        compose.waitForIdle()
        val atTheStart = reports.last()

        tap("輸入實際金額")
        waitForText("月底實際餘額")
        compose.waitForIdle()
        val withTheInputDialog = reports.last()
        tap("取消")
        compose.waitUntil(WAIT_MS) { !shows("月底實際餘額") }
        compose.waitForIdle()
        val afterTheInputDialog = reports.last()
        tap("建立調整紀錄")
        waitForText("確認")
        compose.waitForIdle()
        val withTheAdjustmentDialog = reports.last()
        tap("取消")
        compose.waitUntil(WAIT_MS) { !shows("確認") }
        compose.waitForIdle()
        val afterTheAdjustmentDialog = reports.last()

        assertFalse(atTheStart)
        assertTrue(withTheInputDialog, "the input dialog is reported as open")
        assertFalse(afterTheInputDialog)
        assertTrue(withTheAdjustmentDialog, "the adjustment dialog is reported as open")
        assertFalse(afterTheAdjustmentDialog)
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
