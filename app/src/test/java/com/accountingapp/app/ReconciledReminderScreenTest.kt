package com.accountingapp.app

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.app.theme.TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS
import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardPaymentService
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.reconciliation.InMemoryReconciliationRepository
import com.accountingapp.domain.reconciliation.ReconciliationService
import com.accountingapp.domain.reconciliation.ReconciliationStatus
import com.accountingapp.domain.reconciliation.ReconciliationStatusTracker
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.systemToday
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.MonthlyViewModel
import com.accountingapp.presentation.PaymentFormEntry
import com.accountingapp.presentation.PaymentFormModel
import com.accountingapp.presentation.PaymentFormOrigin
import com.accountingapp.presentation.ReconciledLine
import com.accountingapp.presentation.ReconciledReminder
import com.accountingapp.presentation.RecordFormModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The reminder dialog of a reconciled month on the record form and on the payment form (收支紀錄-新增編輯.md 已對帳月份提醒 Dialog and 刪除 Dialog;
// 信用卡-繳款.md 繳款 情境 and 刪除 Dialog; frames `stage-4 已對帳月份提醒 Dialog 儲存` 230:872, `stage-4 已對帳月份提醒 Dialog 刪除` 230:973,
// `stage-4 已對帳月份提醒 Dialog 繳款儲存` 204:84, `stage-4 刪除 Dialog 繳款 已對帳月份提醒` 204:252; decisions D-109, D-114). The rules (which objects and
// months, the order of the checks, what 返回 and 仍要儲存 do to the model) are asserted in `ReconciledReminderTest` of `:shared`; here the screen
// takes them as they are and decides what to draw and what a tap sends.

private const val REMINDER_TITLE = "紀錄所在月份已對帳"
private const val SAVE_BODY = "儲存後，下列帳戶或信用卡在該月份將改為未對帳，是否仍要儲存？"
private const val DELETE_BODY = "刪除後，下列帳戶或信用卡在該月份將改為未對帳，是否仍要刪除？"
private const val RECORD_DELETE_BODY = "是否確認刪除此筆紀錄？刪除後無法復原，相關帳戶餘額將重新計算。"
private const val PAYMENT_DELETE_BODY = "是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。"
private const val MINIMUM_TITLE = "餘額低於存款下限"

/**
 * The data of the frames over in-memory stores, with the reconciliation of the app: today is 2026/11/25, the accounts are 活存帳戶 and 現金, the
 * card 卡A is bound to 玉山銀行活存帳戶. The record of the frame 230:872 is the transfer of 1,990 from 活存帳戶 to 現金 on 2026/10/18; the payment of
 * the frame 204:252 is 2,000 on 2026/11/15 from 玉山銀行活存帳戶 to 卡A.
 */
private class ReminderWorld {
    val today = CalendarDate(2026, 11, 25)
    private val accountRepo = InMemoryAccountRepository()
    private val cardRepo = InMemoryCardRepository()
    private val paymentRepo = InMemoryCardPaymentRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val pointsRepo = InMemoryPointsRecordRepository()
    private val entries = InMemoryReconciliationRepository()
    private val tracker = ReconciliationStatusTracker(entries, accountRepo)
    val accounts = AccountService(accountRepo, pointsRepo, cardRepo)
    val cards = CardService(cardRepo, accountRepo)
    val categories = CategoryService(categoryRepo)
    val payments = CardPaymentService(paymentRepo, cardRepo, accountRepo, clock = { 5_000L }, records = transactionRepo, reconciliation = tracker)
    val transactions: TransactionService
    val reconciliation: ReconciliationService
    val unpaid = CardUnpaidService(cardRepo, transactionRepo, paymentRepo)
    val balances = BalanceService(accountRepo, transactionRepo, pointsRepo, paymentRepo)

    init {
        categories.ensureFixedCategories()
        transactions = TransactionService(
            transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = InMemoryStoreRepository(), cards = cardRepo,
            payments = paymentRepo, pointsRecords = pointsRepo, reconciliation = tracker,
        )
        reconciliation = ReconciliationService(entries, accountRepo, cardRepo, categoryRepo, transactionRepo, paymentRepo, pointsRepo, transactions)
    }

    val food = categories.add(CategoryType.EXPENSE, "餐飲")
    val checking: Account = accounts.create("活存帳戶", AccountType.CURRENT, 100_000)
    val cash: Account = accounts.create("現金", AccountType.CASH, 3_000)
    val esun: Account = accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, 100_000)
    val card: Card = cards.create(CardDraft("卡A", esun.id, initialUnpaid = 3_500))
    val october = YearMonth(2026, 10)
    val november = YearMonth(2026, 11)

    /** The transfer of the frame 230:872. */
    fun transfer(): Transaction = transactions.add(
        TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 10, 18), 1_990, checking.id, toAccountId = cash.id),
    )

    /** The payment of the frame 204:252. */
    fun payment(): CardPayment = payments.add(card.id, CardPaymentDraft(2_000, CalendarDate(2026, 11, 15), esun.id, ""))

    /** Makes [month] of [target] reconciled: the actual amount is the book amount. */
    fun reconcile(target: ReconciliationTarget, month: YearMonth) {
        reconciliation.saveActual(target, month, reconciliation.rowOf(target, month).bookAmount, today)
    }

    fun status(target: ReconciliationTarget, month: YearMonth): ReconciliationStatus = reconciliation.rowOf(target, month).status

    fun reconcileTransfer() {
        reconcile(ReconciliationTarget.OfAccount(checking.id), october)
        reconcile(ReconciliationTarget.OfAccount(cash.id), october)
    }

    fun reconcilePayment() {
        reconcile(ReconciliationTarget.OfCard(card.id), november)
        reconcile(ReconciliationTarget.OfAccount(esun.id), november)
    }

    /** An open edit form of [id] with the three reads applied, as the screen does. */
    fun openedRecord(id: String): RecordFormModel {
        val m = RecordFormModel(transactions, accounts, categories, balances, { today }, id, reconciliation = reconciliation)
        m.open()
        m.finishRecordRead(m.readRecord())
        m.finishOptionsRead(m.readOptions())
        return m
    }

    fun paymentModel(entry: PaymentFormEntry) =
        PaymentFormModel(payments, cards, accounts, unpaid, balances, { today }, entry, PaymentFormOrigin.CardPage, reconciliation)
}

/** The decisions of the screens that this subtask adds: which dialogs show for a state of the model, and the look of each reminder. */
class ReconciledReminderDecisionTest {
    private val world = ReminderWorld()

    // --- the record form: which dialogs draw (frames 230:872, 230:973) ---

    @Test
    fun aFormThatAsksNothingDrawsNoDialogOfTheThree() {
        world.reconcileTransfer()
        val m = world.openedRecord(world.transfer().id)

        val parts = recordDialogParts(requireNotNull(m.view()))

        assertEquals(RecordDialogParts(showsDiscard = false, showsMinimum = false, showsDelete = false, showsReconciled = false), parts)
    }

    @Test
    fun theReminderOfASaveDrawsOnlyTheReminderOverTheForm() {
        val record = world.transfer()
        world.reconcileTransfer()
        val m = world.openedRecord(record.id)
        m.setAmount("1980")

        saveToTheReminder(m)

        val parts = recordDialogParts(requireNotNull(m.view()))
        assertEquals(RecordDialogParts(showsDiscard = false, showsMinimum = false, showsDelete = false, showsReconciled = true), parts)
    }

    @Test
    fun theReminderOfADeleteDrawsOverTheDeleteDialogThatStaysOpen() {
        val record = world.transfer()
        world.reconcileTransfer()
        val m = world.openedRecord(record.id)

        deleteToTheReminder(m)

        val parts = recordDialogParts(requireNotNull(m.view()))
        assertEquals(RecordDialogParts(showsDiscard = false, showsMinimum = false, showsDelete = true, showsReconciled = true), parts)
    }

    @Test
    fun theBackOfTheDeleteReminderLeavesTheDeleteDialogAlone() {
        val record = world.transfer()
        world.reconcileTransfer()
        val m = world.openedRecord(record.id)
        deleteToTheReminder(m)

        m.tapReconciledBack()

        val parts = recordDialogParts(requireNotNull(m.view()))
        assertEquals(RecordDialogParts(showsDiscard = false, showsMinimum = false, showsDelete = true, showsReconciled = false), parts)
    }

    @Test
    fun theDeleteAnywayDrawsTheDeleteDialogWithItsMaskAndNoReminder() {
        val record = world.transfer()
        world.reconcileTransfer()
        val m = world.openedRecord(record.id)
        deleteToTheReminder(m)

        m.tapReconciledDeleteAnyway()

        val view = requireNotNull(m.view())
        assertEquals(RecordDialogParts(showsDiscard = false, showsMinimum = false, showsDelete = true, showsReconciled = false), recordDialogParts(view))
        assertTrue(requireNotNull(view.deleteDialog).deleting, "the dialog of the delete shows its mask while the write runs")
    }

    @Test
    fun theSaveAnywayDrawsTheSavingMaskAndNoReminder() {
        val record = world.transfer()
        world.reconcileTransfer()
        val m = world.openedRecord(record.id)
        m.setAmount("1980")
        saveToTheReminder(m)

        m.tapReconciledSaveAnyway()

        val view = requireNotNull(m.view())
        assertEquals(RecordDialogParts(showsDiscard = false, showsMinimum = false, showsDelete = false, showsReconciled = false), recordDialogParts(view))
        assertTrue(view.saving, "the mask of the save covers the form")
    }

    @Test
    fun theMinimumBalanceDialogAndTheReminderDrawOneAfterTheOther() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 5_000, minimumBalance = 4_000)
        val record = world.transactions.add(
            TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 10, 18), 100, low.id, categoryId = world.food.id),
        )
        world.reconcile(ReconciliationTarget.OfAccount(low.id), world.october)
        val m = world.openedRecord(record.id)
        m.setAmount("1500")

        val request = requireNotNull(m.beginSave())
        val first = m.finishSave(m.performSave(request))

        assertTrue(first is com.accountingapp.presentation.SaveOutcome.ConfirmMinimum, "the minimum balance dialog comes first: $first")
        assertEquals(RecordDialogParts(showsDiscard = false, showsMinimum = true, showsDelete = false, showsReconciled = false), recordDialogParts(requireNotNull(m.view())))
        val confirmed = requireNotNull(m.tapSaveAnyway())
        val second = m.finishSave(m.performSave(confirmed))
        assertTrue(second is com.accountingapp.presentation.SaveOutcome.ConfirmReconciled, "then the reminder: $second")
        assertEquals(RecordDialogParts(showsDiscard = false, showsMinimum = false, showsDelete = false, showsReconciled = true), recordDialogParts(requireNotNull(m.view())))
    }

    private fun saveToTheReminder(m: RecordFormModel) {
        val request = requireNotNull(m.beginSave())
        val outcome = m.finishSave(m.performSave(request))
        assertTrue(outcome is com.accountingapp.presentation.SaveOutcome.ConfirmReconciled, "the save asks the reminder: $outcome")
    }

    private fun deleteToTheReminder(m: RecordFormModel) {
        assertTrue(m.tapDelete())
        val id = requireNotNull(m.beginDelete())
        val outcome = m.finishDelete(m.performDelete(id))
        assertTrue(outcome is com.accountingapp.presentation.DeleteOutcome.ConfirmReconciled, "the delete asks the reminder: $outcome")
    }

    // --- the payment form: which dialogs draw (frames 204:84, 204:252) ---

    @Test
    fun theReminderOfAPaymentSaveDrawsOnlyTheReminder() {
        val payment = world.payment()
        world.reconcilePayment()
        val entry = PaymentFormEntry.Edit(payment.id)
        val m = world.paymentModel(entry)
        runBlocking { m.open(); m.finishEntryRead(m.readEntry()); m.finishOptionsRead(m.readOptions()) }
        m.setAmount("2500")

        val request = requireNotNull(m.beginSave())
        m.finishSave(m.performSave(request))

        val parts = paymentFormParts(m.view(), entry)
        assertTrue(parts.showsReconciledDialog)
        assertFalse(parts.showsDeleteDialog)
        assertFalse(parts.showsMinimumDialog)
        assertFalse(parts.showsSavingMask)
    }

    @Test
    fun theReminderOfAPaymentDeleteHidesTheDeleteDialogThatTheFrameDoesNotDrawUnderIt() {
        val payment = world.payment()
        world.reconcilePayment()
        val entry = PaymentFormEntry.Edit(payment.id)
        val m = world.paymentModel(entry)
        runBlocking { m.open(); m.finishEntryRead(m.readEntry()); m.finishOptionsRead(m.readOptions()) }
        assertTrue(m.tapDelete())
        m.finishDelete(m.performDelete(requireNotNull(m.beginDelete())))

        val parts = paymentFormParts(m.view(), entry)

        assertTrue(parts.showsReconciledDialog, "the reminder shows (frame 204:252)")
        assertFalse(parts.showsDeleteDialog, "the frame shows the form and the reminder only; the model keeps the delete dialog open for 返回")
        assertNotNull(m.view().deleteDialog, "the model keeps the delete dialog")
        m.tapReconciledBack()
        val after = paymentFormParts(m.view(), entry)
        assertFalse(after.showsReconciledDialog)
        assertTrue(after.showsDeleteDialog, "after 返回 the delete dialog shows again")
    }

    // --- the look of each reminder ---

    @Test
    fun theRecordFormReminderDrawsBoxedLinesAndTheButtonsOfTheFrame() {
        val style = ReconciledReminderStyle.RECORD_FORM

        assertTrue(style.boxed, "frames 230:872 and 230:973 draw each object in a box with the warning icon")
        assertEquals(60f, style.buttons.cancelMinWidth.value, "返回: 16, the label 28, 16")
        assertEquals(16f, style.buttons.cancelPadding.value)
        assertEquals(88f, style.buttons.confirmMinWidth.value, "仍要儲存 and 仍要刪除: 16, the label 56, 16")
        assertEquals(16f, style.buttons.confirmPadding.value)
    }

    @Test
    fun thePaymentFormReminderDrawsPlainLinesAndTheDefaultButtonsOfTheFrame() {
        val style = ReconciledReminderStyle.PAYMENT_FORM

        assertFalse(style.boxed, "frames 204:84 and 204:252 draw the objects as plain lines")
        assertEquals(TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS.cancelPadding, style.buttons.cancelPadding, "返回 has the padding 12")
        assertEquals(TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS.confirmPadding, style.buttons.confirmPadding, "仍要儲存 has the padding 24")
    }
}

/** The reminder dialog drawn over a view that a test holds: the texts, the geometry of both looks, light and dark. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ReconciledReminderDialogTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phones.narrow(1f))

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val lines = listOf(ReconciledLine("活存帳戶", "2026/10"), ReconciledLine("現金", "2026/10"))
    private val backs = mutableListOf<Unit>()
    private val confirms = mutableListOf<Unit>()

    private fun show(style: ReconciledReminderStyle, forDelete: Boolean, dark: Boolean = false) {
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                ReconciledReminderDialog(ReconciledReminder(lines, forDelete).view(), style, onBack = { backs += Unit }, onConfirm = { confirms += Unit })
            }
        }
        compose.waitForIdle()
    }

    private fun bounds(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().last().boundsInRoot

    private fun button(text: String) = compose.onAllNodes(hasClickAction() and hasText(text)).onLast()

    private fun buttonBounds(text: String) = compose.onAllNodes(hasClickAction() and hasText(text)).fetchSemanticsNodes().last().boundsInRoot

    @Test
    fun theRecordFormSaveReminderDrawsTheTextsOfFrame230_872InOrder() {
        show(ReconciledReminderStyle.RECORD_FORM, forDelete = false)

        compose.assertShownInOrder(REMINDER_TITLE, SAVE_BODY, "活存帳戶：2026/10", "現金：2026/10", "返回", "仍要儲存")
        compose.assertNotShown("仍要刪除", DELETE_BODY)
    }

    @Test
    fun theRecordFormSaveReminderInTheDarkThemeDrawsTheSameTexts() {
        show(ReconciledReminderStyle.RECORD_FORM, forDelete = false, dark = true)

        compose.assertShownInOrder(REMINDER_TITLE, SAVE_BODY, "活存帳戶：2026/10", "現金：2026/10", "返回", "仍要儲存")
    }

    @Test
    fun theRecordFormDeleteReminderDrawsTheTextsOfFrame230_973InLightAndDark() {
        show(ReconciledReminderStyle.RECORD_FORM, forDelete = true)
        compose.assertShownInOrder(REMINDER_TITLE, DELETE_BODY, "活存帳戶：2026/10", "現金：2026/10", "返回", "仍要刪除")
        compose.assertNotShown("仍要儲存", SAVE_BODY)
    }

    @Test
    fun theRecordFormDeleteReminderInTheDarkThemeDrawsTheSameTexts() {
        show(ReconciledReminderStyle.RECORD_FORM, forDelete = true, dark = true)

        compose.assertShownInOrder(REMINDER_TITLE, DELETE_BODY, "活存帳戶：2026/10", "現金：2026/10", "返回", "仍要刪除")
    }

    @Test
    fun aRecordFormLineIsInABoxThatStartsTheTextAfterTheIcon() {
        show(ReconciledReminderStyle.RECORD_FORM, forDelete = false)

        val title = bounds(REMINDER_TITLE)
        val first = bounds("活存帳戶：2026/10")
        val second = bounds("現金：2026/10")
        // The text starts 13 (the border and 12) + 24 (the icon) + 12 (the gap) = 49 from the left edge of the content (frame 230:872).
        assertEquals(49f, first.left - title.left, 1f)
        // A box is 50 high for one line and the boxes are 8 apart.
        assertEquals(58f, second.top - first.top, 1f)
    }

    @Test
    fun aPaymentFormLineIsPlainTextAtTheLeftEdgeOfTheContent() {
        show(ReconciledReminderStyle.PAYMENT_FORM, forDelete = false)

        val title = bounds(REMINDER_TITLE)
        val first = bounds("活存帳戶：2026/10")
        val second = bounds("現金：2026/10")
        assertEquals(0f, first.left - title.left, 1f, "no box and no icon (frame 204:84)")
        // A line is 21 high and the lines are 4 apart.
        assertEquals(25f, second.top - first.top, 1f)
    }

    @Test
    fun theRecordFormButtonsAre60And88WideAsInTheFrame() {
        show(ReconciledReminderStyle.RECORD_FORM, forDelete = false)

        assertEquals(60f, buttonBounds("返回").width, 1f)
        assertEquals(88f, buttonBounds("仍要儲存").width, 1f)
        assertEquals(40f, buttonBounds("仍要儲存").height, 1f)
    }

    @Test
    fun thePaymentFormButtonsAre52And104WideAsInTheFrame() {
        show(ReconciledReminderStyle.PAYMENT_FORM, forDelete = false)

        assertEquals(52f, buttonBounds("返回").width, 1f)
        assertEquals(104f, buttonBounds("仍要儲存").width, 1f)
    }

    @Test
    fun thePaymentFormDeleteReminderDrawsTheDeleteTextsInLightAndDark() {
        show(ReconciledReminderStyle.PAYMENT_FORM, forDelete = true)
        compose.assertShownInOrder(REMINDER_TITLE, DELETE_BODY, "活存帳戶：2026/10", "現金：2026/10", "返回", "仍要刪除")
    }

    @Test
    fun thePaymentFormDeleteReminderInTheDarkThemeDrawsTheSameTexts() {
        show(ReconciledReminderStyle.PAYMENT_FORM, forDelete = true, dark = true)

        compose.assertShownInOrder(REMINDER_TITLE, DELETE_BODY, "活存帳戶：2026/10", "現金：2026/10", "返回", "仍要刪除")
    }

    @Test
    fun theTwoButtonsSendTheirOwnTapOnly() {
        show(ReconciledReminderStyle.RECORD_FORM, forDelete = false)

        button("返回").performClick()
        assertEquals(1, backs.size)
        assertEquals(0, confirms.size)
        button("仍要儲存").performClick()
        assertEquals(1, backs.size)
        assertEquals(1, confirms.size)
    }
}

/** The payment form with the reminder, drawn by Robolectric over a model that the test holds (frames 204:84, 204:252). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PaymentReminderScreenTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phones.narrow(1f))

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = ReminderWorld()
    private val gated = GatedRunner()
    private val leaves = mutableListOf<PaymentFormLeave>()
    private val screen = PaymentFormScreenState()
    private lateinit var actions: PaymentFormScreenActions
    private lateinit var payment: CardPayment

    private fun show(dark: Boolean = false) {
        payment = world.payment()
        world.reconcilePayment()
        val entry = PaymentFormEntry.Edit(payment.id)
        actions = PaymentFormScreenActions(
            screen, CoroutineScope(Job() + Dispatchers.Unconfined), gated, entry, PaymentFormOrigin.CardPage,
            onMessage = { _, _ -> },
            onLeave = { leaves += it },
        )
        runBlocking { actions.enter { world.paymentModel(entry) } }
        compose.setContent { AccountingAppTheme(dark = dark) { PaymentFormContent(entry, screen, actions) } }
        compose.waitForIdle()
    }

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun button(text: String) = compose.onAllNodes(hasClickAction() and hasText(text)).onLast()

    private fun rings() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun editAmountAndSave(text: String) {
        compose.runOnUiThread { actions.setAmount(text) }
        compose.runOnUiThread { actions.save() }
        compose.waitForIdle()
    }

    private fun storedAmount() = world.payments.get(payment.id)!!.amount

    @Test
    fun theSaveOfAnEditInAReconciledMonthDrawsTheReminderWithTheCardAndTheAccountOfFrame204_84() {
        show()

        editAmountAndSave("2500")

        compose.assertShownInOrder(REMINDER_TITLE, SAVE_BODY, "卡A：2026/11", "玉山銀行活存帳戶：2026/11", "返回", "仍要儲存")
        compose.assertNotShown("仍要刪除")
        assertEquals(2_000L, storedAmount(), "nothing is saved while the reminder asks")
        assertTrue(leaves.isEmpty())
    }

    @Test
    fun theSaveReminderInTheDarkThemeDrawsTheSameTexts() {
        show(dark = true)

        editAmountAndSave("2500")

        compose.assertShownInOrder(REMINDER_TITLE, SAVE_BODY, "卡A：2026/11", "玉山銀行活存帳戶：2026/11", "返回", "仍要儲存")
    }

    @Test
    fun theButtonBackClosesTheReminderKeepsTheInputAndTheNextSaveAsksAgain() {
        show()
        editAmountAndSave("2500")

        button("返回").performClick()
        compose.waitForIdle()

        assertEquals(0, count(REMINDER_TITLE))
        assertEquals(1, compose.onAllNodes(hasSetTextAction() and hasText("2,500")).fetchSemanticsNodes().size, "the form keeps the typed amount")
        assertEquals(2_000L, storedAmount())
        compose.runOnUiThread { actions.save() }
        compose.waitForIdle()
        assertEquals(1, count(REMINDER_TITLE), "a new save asks again")
    }

    @Test
    fun theButtonSaveAnywayShowsTheSavingMaskAndThenSavesAndLeaves() {
        show()
        editAmountAndSave("2500")
        gated.gate = CompletableDeferred()

        button("仍要儲存").performClick()
        compose.waitForIdle()

        assertEquals(0, count(REMINDER_TITLE), "the reminder closes at the tap")
        assertEquals(1, rings(), "the mask of the save shows its one spinner")
        assertEquals(2_000L, storedAmount(), "the write waits")
        gated.gate!!.complete(Unit)
        compose.waitForIdle()
        assertEquals(listOf("儲存成功，繳款已更新。"), leaves.map { it.message })
        assertEquals(2_500L, storedAmount())
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(ReconciliationTarget.OfCard(world.card.id), world.november))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(ReconciliationTarget.OfAccount(world.esun.id), world.november))
    }

    @Test
    fun theDeleteDrawsTheReminderAloneAsFrame204_252DoesAndReturnsToTheDeleteDialogOnBack() {
        show()
        compose.runOnUiThread { actions.delete() }
        compose.waitForIdle()
        assertEquals(1, count(PAYMENT_DELETE_BODY))

        button("確認").performClick()
        compose.waitForIdle()

        compose.assertShownInOrder(REMINDER_TITLE, DELETE_BODY, "卡A：2026/11", "玉山銀行活存帳戶：2026/11", "返回", "仍要刪除")
        assertEquals(0, count(PAYMENT_DELETE_BODY), "the frame draws no delete dialog under the reminder")
        assertEquals(1, world.payments.list(world.card.id).size, "nothing is deleted while the reminder asks")
        button("返回").performClick()
        compose.waitForIdle()
        assertEquals(0, count(REMINDER_TITLE))
        assertEquals(1, count(PAYMENT_DELETE_BODY), "after 返回 the delete dialog shows again")
        assertEquals(1, world.payments.list(world.card.id).size, "and the payment is unchanged")
    }

    @Test
    fun theDeleteReminderInTheDarkThemeDrawsTheSameTexts() {
        show(dark = true)
        compose.runOnUiThread { actions.delete() }
        compose.waitForIdle()
        button("確認").performClick()
        compose.waitForIdle()

        compose.assertShownInOrder(REMINDER_TITLE, DELETE_BODY, "卡A：2026/11", "玉山銀行活存帳戶：2026/11", "返回", "仍要刪除")
    }

    @Test
    fun theButtonDeleteAnywayDeletesAndLeavesAndTheMonthsAreNotReconciled() {
        show()
        compose.runOnUiThread { actions.delete() }
        compose.waitForIdle()
        button("確認").performClick()
        compose.waitForIdle()

        button("仍要刪除").performClick()
        compose.waitForIdle()

        assertEquals(listOf("刪除成功，繳款已被刪除。"), leaves.map { it.message })
        assertTrue(world.payments.list(world.card.id).isEmpty())
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(ReconciliationTarget.OfCard(world.card.id), world.november))
        assertEquals(0, count(REMINDER_TITLE))
    }

    @Test
    fun theDeleteAnywayShowsTheMaskOfTheDeleteWhileTheWriteWaits() {
        show()
        compose.runOnUiThread { actions.delete() }
        compose.waitForIdle()
        button("確認").performClick()
        compose.waitForIdle()
        gated.gate = CompletableDeferred()

        button("仍要刪除").performClick()
        compose.waitForIdle()

        assertEquals(0, count(REMINDER_TITLE), "the reminder closes")
        assertEquals(1, count(PAYMENT_DELETE_BODY), "the delete dialog shows with its mask")
        assertEquals(1, compose.spinnersOfTheTopWindow(), "the mask of the delete shows its one spinner")
        assertEquals(1, world.payments.list(world.card.id).size)
        gated.gate!!.complete(Unit)
        compose.waitForIdle()
        assertTrue(world.payments.list(world.card.id).isEmpty())
    }
}

/**
 * The whole record form (`TransactionFormScreen`) over the real database of the app, with the services of the app: the reminder shows after
 * the load and the edit that the user makes, on the record that the frames use, and 返回, 仍要儲存 and 仍要刪除 do what the page document says. This
 * proves the wiring (the form gets `reconciliation`) and the redraw after each step (the dialog appears and goes away on the screen).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecordReminderScreenTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phones.narrow(1f))

    @get:Rule(order = 1)
    val compose = layoutComposeRule()

    private val app: AppContainer by lazy { AppContainer(ApplicationProvider.getApplicationContext<Application>()) }
    private val today = systemToday()
    private val month = today.yearMonth.previous()
    private val monthText = MonthlyViewModel.monthText(month)
    private val done = mutableListOf<Pair<String?, Boolean>>()
    private lateinit var recordId: String
    private lateinit var checkingId: String
    private lateinit var cashId: String

    /** The transfer of 1,990 from 活存帳戶 to 現金 on the 18th of the last month, with both accounts reconciled for that month. */
    private fun seed(minimumOfChecking: Long? = null) = runBlocking {
        app.db { s: AccountingServices ->
            val checking = s.accounts.create("活存帳戶", AccountType.CURRENT, 100_000, minimumBalance = minimumOfChecking)
            val cash = s.accounts.create("現金", AccountType.CASH, 3_000)
            checkingId = checking.id
            cashId = cash.id
            val record = s.transactions.add(
                TransactionDraft(TransactionType.TRANSFER, CalendarDate(month.year, month.month, 18), 1_990, checking.id, toAccountId = cash.id),
            )
            recordId = record.id
            listOf(checking.id, cash.id).forEach { id ->
                val target = ReconciliationTarget.OfAccount(id)
                s.reconciliation.saveActual(target, month, s.reconciliation.rowOf(target, month).bookAmount, today)
            }
        }
    }

    private fun open(dark: Boolean = false) {
        compose.setContent { AccountingAppTheme(dark = dark) { TransactionFormScreen(app, recordId, onDone = { text, reload -> done += text to reload }, onLink = {}) } }
        waitFor { shows("編輯收支紀錄") && compose.onAllNodes(hasSetTextAction() and hasText("1,990")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitFor(condition: () -> Boolean) {
        compose.waitUntil(WAIT_MS, condition)
        compose.waitForIdle()
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun tap(text: String) {
        compose.onAllNodes(hasClickAction() and hasText(text)).onLast().performClick()
        compose.waitForIdle()
    }

    private fun typeAmount(text: String) {
        compose.onAllNodes(hasSetTextAction() and hasText("1,990")).onLast().performTextReplacement(text)
        compose.waitForIdle()
    }

    private fun status(id: String): ReconciliationStatus = runBlocking {
        app.db { it.reconciliation.rowOf(ReconciliationTarget.OfAccount(id), month).status }
    }

    private fun storedAmount(): Long? = runBlocking { app.db { it.transactions.get(recordId)?.amount } }

    private val top: Any get() = compose.topRoot()

    private fun topTexts() = compose.shownTexts(top)

    @Test
    fun theSaveOfAnEditInAReconciledMonthShowsTheReminderWithBothAccountsAfterTheFirstOpen() {
        seed()
        open()

        typeAmount("1980")
        tap("儲存")
        waitFor { shows(REMINDER_TITLE) }

        compose.assertShownInOrder(REMINDER_TITLE, SAVE_BODY, "活存帳戶：$monthText", "現金：$monthText", "返回", "仍要儲存")
        assertEquals(1_990L, storedAmount(), "nothing is saved while the reminder asks")
        assertTrue(done.isEmpty())
    }

    @Test
    fun theSaveReminderInTheDarkThemeShowsTheSameTexts() {
        seed()
        open(dark = true)

        typeAmount("1980")
        tap("儲存")
        waitFor { shows(REMINDER_TITLE) }

        compose.assertShownInOrder(REMINDER_TITLE, SAVE_BODY, "活存帳戶：$monthText", "現金：$monthText", "返回", "仍要儲存")
    }

    @Test
    fun theButtonBackClosesTheReminderKeepsTheInputAndTheNextSaveAsksAgain() {
        seed()
        open()
        typeAmount("1980")
        tap("儲存")
        waitFor { shows(REMINDER_TITLE) }

        tap("返回")
        waitFor { !shows(REMINDER_TITLE) }

        assertEquals(1, compose.onAllNodes(hasSetTextAction() and hasText("1,980")).fetchSemanticsNodes().size, "the form keeps the input")
        assertEquals(1_990L, storedAmount())
        assertTrue(done.isEmpty())
        tap("儲存")
        waitFor { shows(REMINDER_TITLE) }
    }

    @Test
    fun theButtonSaveAnywaySavesLeavesAndTheMonthIsNotReconciled() {
        seed()
        open()
        typeAmount("1980")
        tap("儲存")
        waitFor { shows(REMINDER_TITLE) }

        tap("仍要儲存")
        waitFor { done.isNotEmpty() }

        assertEquals(listOf<Pair<String?, Boolean>>("儲存成功，紀錄已更新。" to false), done)
        assertEquals(1_980L, storedAmount())
        assertEquals(ReconciliationStatus.UNRECONCILED, status(checkingId))
        assertEquals(ReconciliationStatus.UNRECONCILED, status(cashId))
        assertFalse(shows(REMINDER_TITLE))
    }

    @Test
    fun theDeleteDrawsTheReminderOverTheDeleteDialogAsFrame230_973DoesAndReturnsToTheDeleteDialogOnBack() {
        seed()
        open()
        tap("刪除")
        waitFor { shows(RECORD_DELETE_BODY) }

        tap("確認")
        waitFor { shows(REMINDER_TITLE) }

        assertEquals(listOf(REMINDER_TITLE, DELETE_BODY, "活存帳戶：$monthText", "現金：$monthText", "返回", "仍要刪除"), topTexts(), "the top window is the reminder")
        assertEquals(1, count(RECORD_DELETE_BODY), "the delete dialog stays open under the reminder")
        assertEquals(1_990L, storedAmount(), "nothing is deleted while the reminder asks")
        tap("返回")
        waitFor { !shows(REMINDER_TITLE) }
        assertEquals(1, count(RECORD_DELETE_BODY), "after 返回 the delete dialog is the one on top")
        assertEquals(1_990L, storedAmount())
        assertTrue(done.isEmpty())
    }

    @Test
    fun theDeleteReminderInTheDarkThemeShowsTheSameTexts() {
        seed()
        open(dark = true)
        tap("刪除")
        waitFor { shows(RECORD_DELETE_BODY) }
        tap("確認")
        waitFor { shows(REMINDER_TITLE) }

        assertEquals(listOf(REMINDER_TITLE, DELETE_BODY, "活存帳戶：$monthText", "現金：$monthText", "返回", "仍要刪除"), topTexts())
    }

    @Test
    fun theButtonDeleteAnywayDeletesLeavesAndTheMonthIsNotReconciled() {
        seed()
        open()
        tap("刪除")
        waitFor { shows(RECORD_DELETE_BODY) }
        tap("確認")
        waitFor { shows(REMINDER_TITLE) }

        tap("仍要刪除")
        waitFor { done.isNotEmpty() }

        assertEquals(listOf<Pair<String?, Boolean>>("刪除成功，紀錄已被刪除。" to false), done)
        assertNull(storedAmount())
        assertEquals(ReconciliationStatus.UNRECONCILED, status(checkingId))
        assertEquals(ReconciliationStatus.UNRECONCILED, status(cashId))
    }

    @Test
    fun theMinimumBalanceDialogComesBeforeTheReminderAndTheReminderAfterItsConfirm() {
        seed(minimumOfChecking = 5_000)
        open()
        typeAmount("97000")

        tap("儲存")
        waitFor { shows(MINIMUM_TITLE) }

        assertFalse(shows(REMINDER_TITLE), "the minimum balance dialog is the first one")
        assertEquals(1_990L, storedAmount())
        tap("仍要儲存")
        waitFor { shows(REMINDER_TITLE) }
        assertFalse(shows(MINIMUM_TITLE), "the minimum balance dialog closed")
        assertEquals(1_990L, storedAmount(), "still nothing is saved")
        tap("仍要儲存")
        waitFor { done.isNotEmpty() }
        assertEquals(97_000L, storedAmount())
        assertEquals(listOf<Pair<String?, Boolean>>("儲存成功，紀錄已更新。" to false), done)
    }

    private companion object {
        const val WAIT_MS = 15_000L
    }
}

/**
 * The whole payment form (`PaymentFormScreen`) over the real database of the app: the form gets the reconciliation of the services of the app, so
 * the first save after the load of an edit asks the reminder, and 仍要儲存 saves.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PaymentReminderWiringTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phones.narrow(1f))

    @get:Rule(order = 1)
    val compose = layoutComposeRule()

    private val app: AppContainer by lazy { AppContainer(ApplicationProvider.getApplicationContext<Application>()) }
    private val today = systemToday()
    private val month = today.yearMonth.previous()
    private val monthText = MonthlyViewModel.monthText(month)
    private val leaves = mutableListOf<PaymentFormLeave>()
    private lateinit var paymentId: String
    private lateinit var cardId: String

    /** The payment of 2,000 on the 15th of the last month from 玉山銀行活存帳戶 to 卡A, with the card and the account reconciled for that month. */
    private fun seed() = runBlocking {
        app.db { s: AccountingServices ->
            val account = s.accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, 100_000)
            val card = s.cards.create(CardDraft("卡A", account.id, initialUnpaid = 3_500))
            cardId = card.id
            paymentId = s.cardPayments.add(card.id, CardPaymentDraft(2_000, CalendarDate(month.year, month.month, 15), account.id, "")).id
            listOf(ReconciliationTarget.OfCard(card.id), ReconciliationTarget.OfAccount(account.id)).forEach { target ->
                s.reconciliation.saveActual(target, month, s.reconciliation.rowOf(target, month).bookAmount, today)
            }
        }
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(condition: () -> Boolean) {
        compose.waitUntil(15_000L, condition)
        compose.waitForIdle()
    }

    private fun tap(text: String) {
        compose.onAllNodes(hasClickAction() and hasText(text)).onLast().performClick()
        compose.waitForIdle()
    }

    private fun amountField() = compose.onAllNodes(hasSetTextAction() and hasText("2,000")).onLast()

    private fun storedAmount(): Long? = runBlocking { app.db { it.cardPayments.get(paymentId)?.amount } }

    @Test
    fun theFirstSaveAfterTheLoadOfAnEditAsksTheReminderAndSaveAnywaySaves() {
        seed()
        compose.setContent {
            AccountingAppTheme { PaymentFormScreen(app, PaymentFormEntry.Edit(paymentId), PaymentFormOrigin.CardPage, onMessage = { _, _ -> }, onLeave = { leaves += it }) }
        }
        waitFor { shows("編輯繳款") && compose.onAllNodes(hasSetTextAction() and hasText("2,000")).fetchSemanticsNodes().isNotEmpty() && !shows("請選擇扣款帳戶") }

        amountField().performTextReplacement("2500")
        compose.waitForIdle()
        tap("儲存")
        waitFor { shows(REMINDER_TITLE) }

        compose.assertShownInOrder(REMINDER_TITLE, SAVE_BODY, "卡A：$monthText", "玉山銀行活存帳戶：$monthText", "返回", "仍要儲存")
        assertEquals(2_000L, storedAmount(), "nothing is saved while the reminder asks")
        tap("仍要儲存")
        waitFor { leaves.isNotEmpty() }
        assertEquals(listOf("儲存成功，繳款已更新。"), leaves.map { it.message })
        assertEquals(2_500L, storedAmount())
    }
}

/** The screens hold no literal colour, font size, or font family (the stack rule); the new dialog is in `Widgets.kt`. */
class ReconciledReminderThemeOnlyTest {
    @Test
    fun thePaymentScreenFileHoldsNoLiteralColourFontSizeOrFamily() {
        assertEquals(emptyList(), ThemeOnlyScan.literalsFoundIn(listOf("PaymentScreens.kt")))
    }

    @Test
    fun theRecordScreenFileHoldsNoLiteralBeyondTheMonthTextStyleLines() {
        val found = ThemeOnlyScan.literalsFoundIn(listOf("RecordScreens.kt")).filterNot { hit -> ThemeOnlyScan.monthTextStyleLines.any { hit.endsWith(it) } }
        assertEquals(emptyList(), found)
    }
}
