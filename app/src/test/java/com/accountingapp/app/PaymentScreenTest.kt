package com.accountingapp.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.layout.boundsInRoot
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardPaymentService
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.presentation.LoadState
import com.accountingapp.presentation.PageKind
import com.accountingapp.presentation.PaymentFormEntry
import com.accountingapp.presentation.PaymentFormModel
import com.accountingapp.presentation.PaymentFormOrigin
import com.accountingapp.presentation.PaymentFormTexts
import com.accountingapp.presentation.PaymentFormView
import com.accountingapp.presentation.PaymentField
import com.accountingapp.presentation.formatDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A payment store whose reads and writes can be told to fail, and then to work again. */
private class FlakyPayments(private val inner: CardPaymentRepository = InMemoryCardPaymentRepository()) : CardPaymentRepository by inner {
    var failReads = false
    var failWrites = false

    override fun get(id: String): CardPayment? {
        if (failReads) throw IllegalStateException("read failed")
        return inner.get(id)
    }

    override fun save(payment: CardPayment) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.save(payment)
    }

    override fun delete(id: String) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.delete(id)
    }
}

/** A card store whose reads can be told to fail. */
private class FlakyPaymentCards(private val inner: CardRepository = InMemoryCardRepository()) : CardRepository by inner {
    var failReads = false

    override fun get(id: String): Card? {
        if (failReads) throw IllegalStateException("read failed")
        return inner.get(id)
    }

    fun archive(card: Card) = inner.save(inner.get(card.id)!!.copy(archived = true))
}

/** An account store whose list can be told to fail (the read of the options of 扣款帳戶). */
private class FlakyPaymentAccounts(private val inner: InMemoryAccountRepository = InMemoryAccountRepository()) : AccountRepository by inner {
    var failReads = false

    /** How many times the list was read (a failed read counts too). */
    var reads = 0

    override fun getAll(): List<Account> {
        reads++
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }

    fun archive(account: Account) = inner.save(inner.get(account.id)!!.copy(archived = true))
}

/**
 * The data of the frames of the payment form over in-memory stores: today is 2026/11/25 (frame 202:584), the card 卡A has the initial unpaid
 * amount 3,500 and no closing day, so the default amount is 3,500 (the unpaid amount); the accounts that can be chosen are 玉山銀行活存帳戶, 郵局活存 and
 * 現金 (the foreign account 美元帳戶 and the points account 會員點數 are not options). [esunBalance] and [esunMinimum] set the account of the card.
 */
private class PaymentWorld(esunBalance: Long = 100_000, esunMinimum: Long? = null) {
    val today = CalendarDate(2026, 11, 25)
    val accountStore = FlakyPaymentAccounts()
    val cardStore = FlakyPaymentCards()
    val paymentStore = FlakyPayments()
    private val transactionStore = InMemoryTransactionRepository()
    val accounts = AccountService(accountStore, InMemoryPointsRecordRepository(), cardStore)
    val cards = CardService(cardStore, accountStore)
    val payments = CardPaymentService(paymentStore, cardStore, accountStore, clock = { 5_000L }, records = transactionStore)
    val unpaid = CardUnpaidService(cardStore, transactionStore, paymentStore)
    val balances = BalanceService(accountStore, transactionStore, InMemoryPointsRecordRepository(), paymentStore)
    val esun: Account = accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, esunBalance, minimumBalance = esunMinimum)
    val post: Account = accounts.create("郵局活存", AccountType.CURRENT, 50_000)
    val cash: Account = accounts.create("現金", AccountType.CASH, 3_000)
    val usd: Account = accounts.create("美元帳戶", AccountType.CURRENT, 1_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32.5"))
    val points: Account = accounts.create("會員點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
    val card: Card = cards.create(CardDraft("卡A", esun.id, initialUnpaid = 3_500))

    fun model(entry: PaymentFormEntry, origin: PaymentFormOrigin = PaymentFormOrigin.CardPage) =
        PaymentFormModel(payments, cards, accounts, unpaid, balances, { today }, entry, origin)

    /** The payment of frame 202:1005: 2,000 on 2026/11/15 from 玉山銀行活存帳戶. */
    fun payment(amount: Long = 2_000, date: CalendarDate = CalendarDate(2026, 11, 15), note: String = ""): CardPayment =
        payments.add(card.id, CardPaymentDraft(amount, date, esun.id, note))

    fun storedPayments(): List<CardPayment> = paymentStore.getAll()
}

/**
 * What the payment form draws and does (信用卡-繳款.md: 繳款 with 欄位說明 and 情境, 刪除 Dialog, 捨棄變更 Dialog, 窄版呈現; 信用卡-信用卡頁.md 情境:
 * 點擊繳款 and 點擊紀錄列; frames 202:584 to 204:874 and 204:365 to 204:810; decisions D-82, D-114). The rules themselves are asserted in
 * `PaymentFormModelTest` of `:shared`; here the screen takes them as they are and decides what to draw. A handler of [PaymentFormScreenActions]
 * is the code that a tap on the screen runs.
 */
class PaymentScreenTest {
    private val world = PaymentWorld()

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

    /** Throws from `run` itself while [fail] is true: the database cannot be used (an error that no store of the model catches). */
    private class ThrowingRunner(var fail: Boolean = false) : InlineRunner() {
        override suspend fun <T> run(block: () -> T): T = if (fail) throw IllegalStateException("database closed") else block()
    }

    private class Harness(
        val actions: PaymentFormScreenActions,
        val screen: PaymentFormScreenState,
        val messages: MutableList<Pair<String, Boolean>>,
        val leaves: MutableList<PaymentFormLeave>,
    ) {
        val view: PaymentFormView get() = assertNotNull(screen.view)
    }

    private fun harness(
        entry: PaymentFormEntry = PaymentFormEntry.Add(world.card.id),
        origin: PaymentFormOrigin = PaymentFormOrigin.CardPage,
        runner: BlockingRunner = InlineRunner(),
        enter: Boolean = true,
        paymentWorld: PaymentWorld = world,
    ): Harness {
        val messages = mutableListOf<Pair<String, Boolean>>()
        val leaves = mutableListOf<PaymentFormLeave>()
        val screen = PaymentFormScreenState()
        val actions = PaymentFormScreenActions(
            screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner, entry, origin,
            onMessage = { text, isError -> messages += text to isError },
            onLeave = { leaves += it },
        )
        val harness = Harness(actions, screen, messages, leaves)
        if (enter) runBlocking { actions.enter { paymentWorld.model(entry, origin) } }
        return harness
    }

    private fun editHarness(payment: CardPayment = world.payment(), origin: PaymentFormOrigin = PaymentFormOrigin.CardPage, runner: BlockingRunner = InlineRunner()) =
        harness(PaymentFormEntry.Edit(payment.id), origin, runner)

    // --- the rows and the parts (frames 202:584, 202:1005, 202:1105, 202:1050) ---

    @Test
    fun theFormDrawsTheCardTheAmountTheDateTheDeductAccountAndTheNoteInThatOrder() {
        val harness = harness()

        assertEquals(
            listOf(PaymentFormRow.Card, PaymentFormRow.Amount, PaymentFormRow.Date, PaymentFormRow.Account, PaymentFormRow.Note),
            paymentFormRows(harness.view),
        )
    }

    @Test
    fun theErrorBoxOfAFailedOptionsReadIsTheFirstRowAndShowsTheTextAndTheRetryLabel() {
        world.accountStore.failReads = true
        val harness = harness()

        assertEquals(PaymentFormRow.OptionsError, paymentFormRows(harness.view).first())
        assertEquals("查詢失敗，請重新操作。", harness.view.optionsError)
        assertEquals("重試", harness.view.retryLabel)
        assertEquals(listOf(PaymentFormRow.OptionsError, PaymentFormRow.Card), paymentFormRows(harness.view).take(2))
        assertFalse(harness.view.canSave, "儲存 is off while the options failed")
    }

    @Test
    fun theAddFormAfterItsReadDrawsTheFormWithTheButtonRowAndNoDeleteMaskOrDialog() {
        val harness = harness()

        val parts = paymentFormParts(harness.view, PaymentFormEntry.Add(world.card.id))

        assertEquals(PaymentFormParts("繳款", PaymentFormArea.Form, showsButtons = true, showsDelete = false, showsSavingMask = false, showsDiscardDialog = false, showsMinimumDialog = false, showsDeleteDialog = false), parts)
    }

    @Test
    fun theAddFormBeforeItsModelExistsDrawsOnlyTheBar() {
        val parts = paymentFormParts(null, PaymentFormEntry.Add("card-1"))

        assertEquals(PaymentFormParts("繳款", PaymentFormArea.Blank, showsButtons = false, showsDelete = false, showsSavingMask = false, showsDiscardDialog = false, showsMinimumDialog = false, showsDeleteDialog = false), parts)
    }

    @Test
    fun theEditFormBeforeItsModelExistsDrawsTheLoadingAreaAndNoButtonRow() {
        val parts = paymentFormParts(null, PaymentFormEntry.Edit("payment-1"))

        assertEquals(PaymentFormParts("編輯繳款", PaymentFormArea.Loading, showsButtons = false, showsDelete = false, showsSavingMask = false, showsDiscardDialog = false, showsMinimumDialog = false, showsDeleteDialog = false), parts)
    }

    @Test
    fun theEditFormAfterItsReadDrawsTheFormWithTheDeleteButton() {
        val harness = editHarness()

        val parts = paymentFormParts(harness.view, PaymentFormEntry.Edit("payment-1"))

        assertEquals(PaymentFormArea.Form, parts.area)
        assertTrue(parts.showsButtons)
        assertTrue(parts.showsDelete, "the edit form shows 刪除")
        assertEquals("編輯繳款", parts.title)
    }

    @Test
    fun theLoadingAreaOfAnEditShowsWhileThePaymentIsReadAndHasNoButtonRow() {
        val gated = GatedRunner()
        gated.gate = CompletableDeferred()
        val payment = world.payment()
        val harness = harness(PaymentFormEntry.Edit(payment.id), runner = gated, enter = false)

        CoroutineScope(Job() + Dispatchers.Unconfined).launchEnter { harness.actions.enter { world.model(PaymentFormEntry.Edit(payment.id)) } }

        val parts = paymentFormParts(harness.screen.view, PaymentFormEntry.Edit(payment.id))
        assertEquals(PaymentFormArea.Loading, parts.area)
        assertFalse(parts.showsButtons)
        assertFalse(parts.showsDelete)
        gated.gate!!.complete(Unit)
        assertEquals(PaymentFormArea.Form, paymentFormParts(harness.screen.view, PaymentFormEntry.Edit(payment.id)).area)
        assertEquals("2000", harness.view.form.amountText)
    }

    @Test
    fun theSavingMaskDecisionFollowsTheSavingStateAndTheDialogsFollowTheirOwnState() {
        val gated = GatedRunner()
        val harness = harness(runner = gated)
        val entry = PaymentFormEntry.Add(world.card.id)
        assertFalse(paymentFormParts(harness.view, entry).showsSavingMask)

        gated.gate = CompletableDeferred()
        harness.actions.save()
        assertTrue(paymentFormParts(harness.view, entry).showsSavingMask, "the mask shows while the write waits")
        gated.gate!!.complete(Unit)
        assertTrue(harness.leaves.isNotEmpty())

        val changed = harness()
        changed.actions.setNote("備註")
        changed.actions.cancel()
        assertTrue(paymentFormParts(changed.view, entry).showsDiscardDialog)
    }

    // --- the first open of an add (進入頁面 row 1) and the defaults (欄位說明) ---

    @Test
    fun theFirstOpenOfAnAddShowsTheBlankFormAtOnceAndTheReadFillsTheDefaultAmountTheBoundAccountAndTheDate() {
        val gated = GatedRunner()
        gated.gate = CompletableDeferred()
        val harness = harness(runner = gated, enter = false)

        CoroutineScope(Job() + Dispatchers.Unconfined).launchEnter { harness.actions.enter { world.model(PaymentFormEntry.Add(world.card.id)) } }

        // The blank form shows before the read of the card ends: today's date, no amount, no account, the options load.
        assertEquals("2026/11/25", harness.view.dateText)
        assertEquals("", harness.view.form.amountText)
        assertNull(harness.view.form.accountId)
        assertEquals(PaymentFormArea.Form, paymentFormParts(harness.view, PaymentFormEntry.Add(world.card.id)).area)
        assertEquals(PickTrailing.Spinner, paymentPickTrailing(harness.view))

        gated.gate!!.complete(Unit)

        assertEquals("卡A", harness.view.cardName)
        assertEquals("3,500", harness.view.amountShown)
        assertEquals("玉山銀行活存帳戶", paymentAccountValue(harness.view))
        assertEquals("2026/11/25", harness.view.dateText)
        assertEquals(PickTrailing.Arrow, paymentPickTrailing(harness.view))
        assertTrue(harness.view.canSave)
    }

    @Test
    fun theEditFormIsFilledWithTheValuesOfThePaymentOfFrame202_1005() {
        val harness = editHarness(world.payment(note = "十一月繳款"))

        assertEquals("卡A", harness.view.cardName)
        assertEquals("2,000", harness.view.amountShown)
        assertEquals("2026/11/15", harness.view.dateText)
        assertEquals("玉山銀行活存帳戶", paymentAccountValue(harness.view))
        assertEquals("十一月繳款", harness.view.form.note)
        assertEquals("5 / 100", harness.view.form.noteCounter)
        assertTrue(harness.view.showsDelete)
        assertTrue(harness.view.deleteEnabled)
    }

    @Test
    fun theAddFormShowsNoDeleteButton() {
        assertFalse(harness().view.showsDelete)
    }

    // --- the account sheet and the account field (frames 202:808, 202:1060, 202:1105) ---

    @Test
    fun theAccountSheetListsTheAccountsThatCanBeChosenByNameAndMarksTheChosenOne() {
        val harness = harness()

        val options = paymentAccountOptions(harness.view)

        // By name, as the model orders the options (the frame 202:808 lists the accounts in the order of its own data).
        assertEquals(listOf("玉山銀行活存帳戶", "現金", "郵局活存"), options.map { it.label })
        assertEquals(listOf(true, false, false), options.map { it.selected })
        assertEquals("選擇扣款帳戶", PaymentFormTexts.ACCOUNT_SHEET_TITLE)
    }

    @Test
    fun theChoiceOfAnotherAccountFillsTheFieldAndMarksThatRowInTheSheet() {
        val harness = harness()

        harness.actions.selectAccount(world.post.id)

        assertEquals("郵局活存", paymentAccountValue(harness.view))
        assertEquals(listOf("郵局活存"), paymentAccountOptions(harness.view).filter { it.selected }.map { it.label })
    }

    @Test
    fun anEditOfAPaymentWhoseAccountIsArchivedKeepsThatAccountInTheSheetAndDropsItAfterAnotherChoice() {
        val payment = world.payment()
        world.accountStore.archive(world.esun)
        val harness = editHarness(payment)

        assertEquals("玉山銀行活存帳戶", paymentAccountValue(harness.view))
        assertTrue(paymentAccountOptions(harness.view).any { it.label == "玉山銀行活存帳戶" && it.selected })

        harness.actions.selectAccount(world.post.id)

        assertTrue(paymentAccountOptions(harness.view).none { it.label == "玉山銀行活存帳戶" })
    }

    @Test
    fun whileTheOptionsLoadTheAccountFieldDrawsTheRingAndTakesNoTapAndSaveIsOff() {
        val gated = GatedRunner()
        val harness = harness(runner = gated, enter = false)
        gated.gate = CompletableDeferred()

        CoroutineScope(Job() + Dispatchers.Unconfined).launchEnter { harness.actions.enter { world.model(PaymentFormEntry.Add(world.card.id)) } }

        assertEquals(PickTrailing.Spinner, paymentPickTrailing(harness.view))
        assertFalse(harness.view.accountFieldEnabled)
        assertFalse(harness.view.canSave)
    }

    @Test
    fun aFailedOptionsReadKeepsTheFormAndTheRetryReadsAgainWhenItWorks() {
        world.accountStore.failReads = true
        val harness = harness()
        assertEquals("查詢失敗，請重新操作。", harness.view.optionsError)
        assertEquals(PickTrailing.Arrow, paymentPickTrailing(harness.view))

        world.accountStore.failReads = false
        harness.actions.retry()

        assertNull(harness.view.optionsError)
        assertEquals(listOf(PaymentFormRow.Card, PaymentFormRow.Amount, PaymentFormRow.Date, PaymentFormRow.Account, PaymentFormRow.Note), paymentFormRows(harness.view))
        assertTrue(harness.view.accountFieldEnabled)
        assertTrue(harness.view.canSave)
    }

    @Test
    fun aRetryThatFailsAgainShowsTheErrorBoxAgainAndARetryWhenNothingFailedDoesNothing() {
        world.accountStore.failReads = true
        val harness = harness()

        harness.actions.retry()
        assertEquals("查詢失敗，請重新操作。", harness.view.optionsError)

        world.accountStore.failReads = false
        harness.actions.retry()
        val shown = harness.view
        val readsBefore = world.accountStore.reads
        harness.actions.retry()

        assertEquals(shown, harness.view)
        assertEquals(readsBefore, world.accountStore.reads, "a retry when no read failed starts no read")
    }

    @Test
    fun aSecondTapOnRetryWhileTheFirstReadRunsStartsNoSecondRead() {
        world.accountStore.failReads = true
        val gated = GatedRunner()
        val harness = harness(runner = gated)
        world.accountStore.failReads = false
        val readsBefore = world.accountStore.reads
        gated.gate = CompletableDeferred()

        harness.actions.retry()
        harness.actions.retry()
        gated.gate!!.complete(Unit)

        assertEquals(readsBefore + 1, world.accountStore.reads, "the two taps read the options once")
        assertNull(harness.view.optionsError)
    }

    // --- a leave of the form happens once, and at any time (the left guard and the missing model) ---

    @Test
    fun theFormEndsOnceHoweverManyTimesTheUserLeavesIt() {
        val harness = harness()

        harness.actions.cancel()
        harness.actions.cancel()

        assertEquals(1, harness.leaves.size)
    }

    @Test
    fun aTapOnCancelAfterASavedAddLeavesNoSecondTime() {
        val harness = harness()
        harness.actions.save()
        assertEquals(1, harness.leaves.size)

        harness.actions.cancel()

        assertEquals(1, harness.leaves.size)
        assertEquals("新增成功，繳款已儲存。", harness.leaves.single().message)
    }

    @Test
    fun aTapOnCancelBeforeTheModelExistsLeavesAtOnceWithNoMessageAndNoReload() {
        val harness = harness(PaymentFormEntry.Add(world.card.id), enter = false)

        harness.actions.cancel()

        assertEquals(listOf(PaymentFormLeave(null, false, PaymentFormOrigin.CardPage, reload = false)), harness.leaves)
    }

    @Test
    fun aTapOnCancelOfAnEditFromTheMonthListBeforeTheModelExistsLeavesForTheMonthList() {
        val origin = PaymentFormOrigin.MonthList(YearMonth(2026, 10))
        val harness = harness(PaymentFormEntry.Edit("p-1"), origin = origin, enter = false)

        harness.actions.cancel()

        assertEquals(listOf(PaymentFormLeave(null, false, origin, reload = false)), harness.leaves)
    }

    // --- an error that the runner itself throws (the database cannot be used): the screen ends the wait and the user can try again ---

    @Test
    fun aSaveWhoseRunnerThrowsStaysOnTheFormWithTheMessageAndNoMaskAndASecondTapSaves() {
        val throwing = ThrowingRunner()
        val harness = harness(runner = throwing)
        throwing.fail = true

        harness.actions.save()

        assertEquals(listOf("儲存失敗，請重新操作。" to true), harness.messages)
        assertFalse(harness.view.saving, "the mask is gone")
        assertTrue(harness.leaves.isEmpty())
        assertTrue(world.storedPayments().isEmpty())
        throwing.fail = false
        harness.actions.save()
        assertEquals(1, world.storedPayments().size)
        assertEquals(1, harness.leaves.size)
    }

    @Test
    fun aDeleteWhoseRunnerThrowsKeepsTheDialogOpenWithTheMessageAndASecondTapDeletes() {
        val throwing = ThrowingRunner()
        val harness = editHarness(runner = throwing)
        harness.actions.delete()
        throwing.fail = true

        harness.actions.confirmDelete()

        assertEquals(listOf("刪除失敗，請重新操作。" to true), harness.messages)
        assertNotNull(harness.view.deleteDialog, "the dialog stays open")
        assertFalse(harness.view.deleteDialog!!.deleting, "and its buttons work again")
        assertTrue(harness.leaves.isEmpty())
        assertEquals(1, world.storedPayments().size)
        throwing.fail = false
        harness.actions.confirmDelete()
        assertTrue(world.storedPayments().isEmpty())
        assertEquals(1, harness.leaves.size)
    }

    @Test
    fun aRetryWhoseRunnerThrowsShowsTheErrorBoxAgainAndTheNextRetryReadsTheOptions() {
        world.accountStore.failReads = true
        val throwing = ThrowingRunner()
        val harness = harness(runner = throwing)
        throwing.fail = true

        harness.actions.retry()

        assertEquals("查詢失敗，請重新操作。", harness.view.optionsError)
        assertEquals(PickTrailing.Arrow, paymentPickTrailing(harness.view), "the ring of the account field is gone")
        assertTrue(harness.messages.isEmpty(), "the error box tells it; no second message")
        throwing.fail = false
        world.accountStore.failReads = false
        harness.actions.retry()
        assertNull(harness.view.optionsError)
        assertTrue(harness.view.canSave)
    }

    @Test
    fun anEntryWhoseRunnerThrowsAfterTheModelExistsShowsTheQueryFailureAndKeepsTheForm() {
        val harness = harness(runner = ThrowingRunner(fail = true))

        assertEquals(listOf("查詢失敗，請重新操作。" to true), harness.messages)
        assertTrue(harness.leaves.isEmpty(), "the form stays: the model exists")
        assertNotNull(harness.screen.view)
    }

    // --- validation messages under the fields (frames 202:866, 202:913, 202:960) ---

    @Test
    fun anEmptyAmountThatTheUserTypedAndLeftEmptyShowsTheRequiredMessageUnderTheAmountAndSaveIsOff() {
        val harness = harness()
        harness.actions.setAmount("")

        assertEquals("請輸入繳款金額。", harness.view.errors[PaymentField.Amount])
        assertFalse(harness.view.canSave)
        assertEquals("請輸入繳款金額", PaymentFormTexts.AMOUNT_PLACEHOLDER)
    }

    @Test
    fun theRequiredMessageOfTheAccountShowsOnlyAfterTheSheetWasClosedWithoutAChoice() {
        val harness = harness()
        harness.actions.selectAccount(world.cash.id)
        world.accountStore.archive(world.cash)
        harness.actions.save()
        assertNull(harness.view.form.accountId, "the save cleared the archived account")
        assertNull(harness.view.errors[PaymentField.Account], "no required message right after the clear")

        harness.actions.touchAccount()

        assertEquals("請選擇扣款帳戶。", harness.view.errors[PaymentField.Account])
        assertFalse(harness.view.canSave)
    }

    @Test
    fun theRangeMessageShowsForAnAmountOfZeroAndForOneBillionAndTheLimitsThemselvesPass() {
        val harness = harness()

        harness.actions.setAmount("0")
        assertEquals("繳款金額需介於 1 與 999,999,999 之間。", harness.view.errors[PaymentField.Amount])
        harness.actions.setAmount("1000000000")
        assertEquals("繳款金額需介於 1 與 999,999,999 之間。", harness.view.errors[PaymentField.Amount])
        assertFalse(harness.view.canSave)
        harness.actions.setAmount("999999999")
        assertNull(harness.view.errors[PaymentField.Amount])
        assertTrue(harness.view.canSave)
    }

    @Test
    fun theIntegerMessageShowsForAnAmountWithDecimalsAndTheNoteMessageForMoreThan100Characters() {
        val harness = harness()

        harness.actions.setAmount("1500.5")
        assertEquals("繳款金額需為整數。", harness.view.errors[PaymentField.Amount])
        harness.actions.setAmount("1500")
        harness.actions.setNote("a".repeat(101))

        assertEquals("備註不可超過 100 字。", harness.view.errors[PaymentField.Note])
        assertEquals("101 / 100", harness.view.form.noteCounter)
        assertFalse(harness.view.canSave)
        harness.actions.setNote("a".repeat(100))
        assertNull(harness.view.errors[PaymentField.Note])
        assertTrue(harness.view.canSave)
    }

    @Test
    fun theAmountIsDrawnWithThousandsSeparatorsWhileTheFieldTextStaysAsTyped() {
        val harness = harness()

        harness.actions.setAmount("1234567")

        assertEquals("1,234,567", harness.view.amountShown)
        assertEquals("1234567", harness.view.form.amountText)
    }

    // --- the date (frame 202:670) ---

    @Test
    fun aDateThatTheSheetGivesChangesTheFieldAndTheStoredPaymentTakesIt() {
        val harness = harness()

        harness.actions.setDate(CalendarDate(2026, 12, 3))
        assertEquals("2026/12/03", harness.view.dateText)
        harness.actions.save()

        assertEquals(CalendarDate(2026, 12, 3), world.storedPayments().single().date)
    }

    // --- 進入頁面 rows 3 and 4 ---

    @Test
    fun anExistingPaymentThatIsGoneLeavesWithTheEditFailureAndReloadsThePageBefore() {
        val payment = world.payment()
        val entry = PaymentFormEntry.Edit(payment.id)
        world.paymentStore.delete(payment.id)

        val harness = harness(entry)

        assertEquals(listOf(PaymentFormLeave("編輯失敗，此繳款已不存在。", true, PaymentFormOrigin.CardPage, reload = true)), harness.leaves)
    }

    @Test
    fun anExistingPaymentThatCannotBeReadLeavesWithTheQueryFailureAndTheNextOpenCanRetry() {
        val payment = world.payment()
        world.paymentStore.failReads = true

        val failed = harness(PaymentFormEntry.Edit(payment.id))
        assertEquals(listOf(PaymentFormLeave("查詢失敗，請重新操作。", true, PaymentFormOrigin.CardPage, reload = false)), failed.leaves)

        world.paymentStore.failReads = false
        val again = harness(PaymentFormEntry.Edit(payment.id))
        assertTrue(again.leaves.isEmpty())
        assertEquals("2,000", again.view.amountShown)
    }

    @Test
    fun aFailureToOpenTheDatabaseLeavesWithTheQueryFailure() {
        val harness = harness(enter = false)

        runBlocking { harness.actions.enter { throw IllegalStateException("cannot open") } }

        assertEquals(listOf(PaymentFormLeave("查詢失敗，請重新操作。", true, PaymentFormOrigin.CardPage, reload = false)), harness.leaves)
    }

    // --- the page that the form returns to ---

    @Test
    fun anEditOpenedFromTheMonthListOf2026Oct10ReturnsThereAfterTheSaveTheDeleteAndTheCancel() {
        val origin = PaymentFormOrigin.MonthList(YearMonth(2026, 10))
        val saved = editHarness(world.payment(), origin)
        saved.actions.setAmount("2500")
        saved.actions.save()
        assertEquals(PaymentFormLeave("儲存成功，繳款已更新。", false, origin, reload = true), saved.leaves.single())

        val deleted = editHarness(world.payment(), origin)
        deleted.actions.delete()
        deleted.actions.confirmDelete()
        assertEquals(PaymentFormLeave("刪除成功，繳款已被刪除。", false, origin, reload = true), deleted.leaves.single())

        val cancelled = editHarness(world.payment(), origin)
        cancelled.actions.cancel()
        assertEquals(PaymentFormLeave(null, false, origin, reload = false), cancelled.leaves.single())
    }

    @Test
    fun theDestinationAfterTheFormIsTheCardPageOfTheCardOrTheMonthListOfTheMonth() {
        assertEquals(PaymentFormDestination.CardPage("card-1"), paymentFormDestination(PaymentFormOrigin.CardPage, "card-1"))
        assertEquals(
            PaymentFormDestination.MonthList(YearMonth(2026, 10)),
            paymentFormDestination(PaymentFormOrigin.MonthList(YearMonth(2026, 10)), "card-1"),
        )
    }

    @Test
    fun thePaymentFormIsKnownToTheAppRootAsThePaymentFormPageAndTheEditFormPage() {
        assertEquals(PageKind.PaymentForm, Page.PaymentForm("card-1", PaymentFormEntry.Add("card-1"), PaymentFormOrigin.CardPage).kind())
        assertEquals(PageKind.PaymentEditForm, Page.PaymentForm("card-1", PaymentFormEntry.Edit("payment-1"), PaymentFormOrigin.CardPage).kind())
    }

    // --- 點擊儲存 (繳款.md 情境, top to bottom) ---

    @Test
    fun aSavedAddLeavesForTheCardPageWithTheSuccessMessageAndTheStoredPaymentHasTheValuesOfTheForm() {
        val harness = harness()
        harness.actions.setNote("十一月繳款")

        harness.actions.save()

        assertEquals(listOf(PaymentFormLeave("新增成功，繳款已儲存。", false, PaymentFormOrigin.CardPage, reload = true)), harness.leaves)
        val stored = world.storedPayments().single()
        assertEquals(3_500L, stored.amount)
        assertEquals(CalendarDate(2026, 11, 25), stored.date)
        assertEquals(world.esun.id, stored.accountId)
        assertEquals("十一月繳款", stored.note)
        assertEquals(world.card.id, stored.cardId)
    }

    @Test
    fun aSavedEditLeavesWithTheUpdatedMessageAndStoresTheNewValuesOnTheSamePayment() {
        val payment = world.payment()
        val harness = editHarness(payment)
        harness.actions.setAmount("2500")
        harness.actions.selectAccount(world.post.id)

        harness.actions.save()

        assertEquals(listOf(PaymentFormLeave("儲存成功，繳款已更新。", false, PaymentFormOrigin.CardPage, reload = true)), harness.leaves)
        val stored = world.storedPayments().single()
        assertEquals(payment.id, stored.id)
        assertEquals(2_500L, stored.amount)
        assertEquals(world.post.id, stored.accountId)
    }

    @Test
    fun anEditWhoseCurrentPaymentIsGoneReturnsWithTheMessageOfTheFirstRowBeforeTheOtherChecks() {
        val payment = world.payment()
        val harness = editHarness(payment)
        world.paymentStore.delete(payment.id)
        world.accountStore.archive(world.post)
        harness.actions.selectAccount(world.cash.id)
        world.accountStore.archive(world.cash)

        harness.actions.save()

        assertEquals(listOf(PaymentFormLeave("儲存失敗，此繳款已不存在。", true, PaymentFormOrigin.CardPage, reload = true)), harness.leaves)
    }

    @Test
    fun anAddWhoseCardWasArchivedBeforeTheSaveReturnsWithTheMessageOfTheSecondRowBeforeTheAccountCheck() {
        val harness = harness()
        world.cardStore.archive(world.card)
        world.accountStore.archive(world.esun)

        harness.actions.save()

        assertEquals(listOf(PaymentFormLeave("儲存失敗，此信用卡(卡A)已封存，無法繳款。", true, PaymentFormOrigin.CardPage, reload = true)), harness.leaves)
        assertTrue(world.storedPayments().isEmpty())
    }

    @Test
    fun anAccountThatWasArchivedSinceTheChoiceStaysOnTheFormClearsThatFieldKeepsTheInputAndShowsTheMessageOfFrame202_1200() {
        val harness = harness()
        harness.actions.selectAccount(world.cash.id)
        harness.actions.setAmount("2800")
        harness.actions.setNote("保留")
        world.accountStore.archive(world.cash)

        harness.actions.save()

        assertTrue(harness.leaves.isEmpty(), "the form stays")
        assertEquals(listOf("儲存失敗，帳戶(現金)已封存，請重新選擇。" to true), harness.messages)
        assertNull(harness.view.form.accountId, "the account field is cleared")
        assertEquals("請選擇扣款帳戶", PaymentFormTexts.ACCOUNT_PLACEHOLDER)
        assertEquals("", paymentAccountValue(harness.view))
        assertEquals("2800", harness.view.form.amountText)
        assertEquals("保留", harness.view.form.note)
        assertNull(harness.view.errors[PaymentField.Account], "no required message right after the clear")
        assertFalse(harness.view.saving, "the mask is gone")
        assertTrue(world.storedPayments().isEmpty())
    }

    @Test
    fun aFailedWriteStaysOnTheFormShowsTheErrorMessageAndASecondTapSavesIt() {
        val harness = harness()
        world.paymentStore.failWrites = true

        harness.actions.save()

        assertTrue(harness.leaves.isEmpty())
        assertEquals(listOf("儲存失敗，請重新操作。" to true), harness.messages)
        assertEquals("3500", harness.view.form.amountText)
        assertFalse(harness.view.saving)

        world.paymentStore.failWrites = false
        harness.actions.save()

        assertEquals(listOf(PaymentFormLeave("新增成功，繳款已儲存。", false, PaymentFormOrigin.CardPage, reload = true)), harness.leaves)
        assertEquals(1, world.storedPayments().size)
    }

    @Test
    fun theSameFailureTextShowsAgainOnASecondFailedTap() {
        val harness = harness()
        world.paymentStore.failWrites = true

        harness.actions.save()
        harness.actions.save()

        assertEquals(listOf("儲存失敗，請重新操作。" to true, "儲存失敗，請重新操作。" to true), harness.messages)
        assertEquals(2L, harness.view.message!!.serial, "a second message has a new serial so the snackbar shows it again")
    }

    @Test
    fun theMaskShowsAtOnceWhileTheWriteWaitsAndASecondTapStartsNothing() {
        val gated = GatedRunner()
        val harness = harness(runner = gated)
        val before = gated.calls

        gated.gate = CompletableDeferred()
        harness.actions.save()
        assertTrue(harness.view.saving)
        harness.actions.save()
        harness.actions.cancel()
        assertEquals(before + 1, gated.calls, "the second tap starts no second write")
        assertTrue(harness.leaves.isEmpty(), "取消 does nothing while the save runs")
        gated.gate!!.complete(Unit)

        assertEquals(1, world.storedPayments().size)
        assertEquals(1, harness.leaves.size)
        harness.actions.save()
        assertEquals(1, world.storedPayments().size, "no save after the form was left")
    }

    // --- 存款下限確認 Dialog (frame 204:28) ---

    @Test
    fun aPaymentThatTakesTheAccountBelowItsMinimumBalanceShowsTheDialogWithTheLineOfFrame204_28AndSavesNothing() {
        val low = PaymentWorld(esunBalance = 4_300, esunMinimum = 1_000)
        val harness = harness(paymentWorld = low)

        harness.actions.save()

        val dialog = assertNotNull(harness.view.minimumDialog)
        assertTrue(paymentFormParts(harness.view, PaymentFormEntry.Add(low.card.id)).showsMinimumDialog)
        assertEquals("餘額低於存款下限", dialog.title)
        assertEquals("儲存後，下列帳戶的餘額將低於存款下限，是否仍要儲存？", dialog.body)
        assertEquals(listOf("玉山銀行活存帳戶：儲存後餘額 NT$ 800，存款下限 NT$ 1,000"), dialog.lines.map { it.text })
        assertEquals("返回修改", dialog.backLabel)
        assertEquals("仍要儲存", dialog.confirmLabel)
        assertTrue(low.storedPayments().isEmpty())
        assertTrue(harness.leaves.isEmpty())
        assertFalse(harness.view.saving, "the mask is gone behind the dialog")
    }

    @Test
    fun backToEditClosesTheDialogKeepsTheInputAndSavesNothing() {
        val low = PaymentWorld(esunBalance = 4_300, esunMinimum = 1_000)
        val harness = harness(paymentWorld = low)
        harness.actions.setNote("保留")
        harness.actions.save()

        harness.actions.minimumBack()

        assertNull(harness.view.minimumDialog)
        assertEquals("保留", harness.view.form.note)
        assertEquals("3500", harness.view.form.amountText)
        assertTrue(low.storedPayments().isEmpty())
        assertTrue(harness.leaves.isEmpty())
    }

    @Test
    fun saveAnywayClosesTheDialogSavesWithoutAskingAgainAndLeavesForTheCardPage() {
        val low = PaymentWorld(esunBalance = 4_300, esunMinimum = 1_000)
        val harness = harness(paymentWorld = low)
        harness.actions.save()

        harness.actions.minimumConfirm()

        assertNull(harness.view.minimumDialog)
        assertEquals(listOf(PaymentFormLeave("新增成功，繳款已儲存。", false, PaymentFormOrigin.CardPage, reload = true)), harness.leaves)
        assertEquals(1, low.storedPayments().size)
    }

    @Test
    fun saveAnywayThatFindsTheWriteFailingStaysOnTheFormWithoutTheDialogAndShowsTheMessage() {
        val low = PaymentWorld(esunBalance = 4_300, esunMinimum = 1_000)
        val harness = harness(paymentWorld = low)
        harness.actions.save()
        low.paymentStore.failWrites = true

        harness.actions.minimumConfirm()

        assertNull(harness.view.minimumDialog)
        assertEquals(listOf("儲存失敗，請重新操作。" to true), harness.messages)
        assertTrue(harness.leaves.isEmpty())
    }

    // --- 捨棄變更 Dialog and 取消 ---

    @Test
    fun aFormThatWasNotChangedLeavesAtOnceWithNoMessageAndNoReload() {
        val harness = harness()

        harness.actions.cancel()

        assertEquals(listOf(PaymentFormLeave(null, false, PaymentFormOrigin.CardPage, reload = false)), harness.leaves)
        assertFalse(harness.view.discardDialogOpen)
    }

    @Test
    fun aChangedFormShowsTheDiscardDialogWhoseCancelKeepsTheInputAndWhoseConfirmLeaves() {
        val harness = harness()
        harness.actions.setNote("改")

        harness.actions.cancel()
        assertTrue(harness.view.discardDialogOpen)
        assertTrue(harness.leaves.isEmpty())
        assertEquals("捨棄變更", PaymentFormTexts.DISCARD_TITLE)
        assertEquals("尚有未儲存的變更，是否確認離開？", PaymentFormTexts.DISCARD_BODY)

        harness.actions.cancelDiscard()
        assertFalse(harness.view.discardDialogOpen)
        assertEquals("改", harness.view.form.note)
        harness.actions.cancel()
        harness.actions.confirmDiscard()

        assertEquals(listOf(PaymentFormLeave(null, false, PaymentFormOrigin.CardPage, reload = false)), harness.leaves)
        assertTrue(world.storedPayments().isEmpty(), "nothing is saved")
    }

    @Test
    fun anEditThatChangedNothingLeavesAtOnceAndAnEditThatChangedTheAmountAsksFirst() {
        val unchanged = editHarness()
        unchanged.actions.cancel()
        assertEquals(1, unchanged.leaves.size)

        val changed = editHarness()
        changed.actions.setAmount("2001")
        changed.actions.cancel()
        assertTrue(changed.view.discardDialogOpen)
        assertTrue(changed.leaves.isEmpty())
    }

    // --- 刪除 Dialog (frames 204:139, 204:193, 204:309) ---

    @Test
    fun theTapOnDeleteOpensTheDialogWithTheTextsOfTheDocumentAndNothingIsDeleted() {
        val harness = editHarness()

        harness.actions.delete()

        val dialog = assertNotNull(harness.view.deleteDialog)
        assertTrue(paymentFormParts(harness.view, PaymentFormEntry.Edit("p")).showsDeleteDialog)
        assertEquals("刪除", dialog.title)
        assertEquals("是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。", dialog.body)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
        assertFalse(dialog.deleting)
        assertNull(dialog.error)
        assertEquals(1, world.storedPayments().size)

        harness.actions.cancelDelete()
        assertNull(harness.view.deleteDialog)
        assertEquals(1, world.storedPayments().size, "取消 leaves the payment unchanged")
    }

    @Test
    fun aTapOnDeleteOfAnAddDoesNothing() {
        val harness = harness()

        harness.actions.delete()

        assertNull(harness.view.deleteDialog)
    }

    @Test
    fun theConfirmShowsTheProcessingStateWithBothButtonsOffAndASecondConfirmStartsNothing() {
        val gated = GatedRunner()
        val harness = editHarness(runner = gated)
        harness.actions.delete()
        val before = gated.calls

        gated.gate = CompletableDeferred()
        harness.actions.confirmDelete()
        assertTrue(harness.view.deleteDialog!!.deleting)
        assertEquals(com.accountingapp.presentation.DialogButtonLook.BUSY, harness.view.deleteButtonLook)
        harness.actions.confirmDelete()
        harness.actions.cancelDelete()
        assertEquals(before + 1, gated.calls)
        assertTrue(harness.view.deleteDialog!!.deleting, "取消 does nothing while the delete runs")
        gated.gate!!.complete(Unit)

        assertEquals(listOf(PaymentFormLeave("刪除成功，繳款已被刪除。", false, PaymentFormOrigin.CardPage, reload = true)), harness.leaves)
        assertTrue(world.storedPayments().isEmpty())
    }

    @Test
    fun aDeleteOfAPaymentThatIsGoneClosesTheDialogAndLeavesWithTheFailureMessage() {
        val payment = world.payment()
        val harness = editHarness(payment)
        harness.actions.delete()
        world.paymentStore.delete(payment.id)

        harness.actions.confirmDelete()

        assertEquals(listOf(PaymentFormLeave("刪除失敗，此繳款已不存在。", true, PaymentFormOrigin.CardPage, reload = true)), harness.leaves)
    }

    @Test
    fun aFailedDeleteKeepsTheDialogOpenWithTheMessageAndATapOnConfirmDeletesAgain() {
        val harness = editHarness()
        harness.actions.delete()
        world.paymentStore.failWrites = true

        harness.actions.confirmDelete()

        val dialog = assertNotNull(harness.view.deleteDialog)
        assertEquals("刪除失敗，請重新操作。", dialog.error)
        assertFalse(dialog.deleting)
        assertTrue(harness.leaves.isEmpty())
        assertEquals(1, world.storedPayments().size)
        // Frame 204:309: the failure shows as the snackbar above the form, not as a box inside the dialog.
        assertEquals(listOf("刪除失敗，請重新操作。" to true), harness.messages)

        world.paymentStore.failWrites = false
        harness.actions.confirmDelete()

        assertEquals(listOf(PaymentFormLeave("刪除成功，繳款已被刪除。", false, PaymentFormOrigin.CardPage, reload = true)), harness.leaves)
        assertTrue(world.storedPayments().isEmpty())
    }

    // --- the redraw of the screen after an edit ---

    @Test
    fun theFormDrawsAgainAfterEachEditAndAStepThatLeavesTheViewEqualDrawsNothingNew() {
        val harness = harness()
        val drawn = mutableListOf<String>()

        withComposition(draw = { harness.screen.view?.let { drawn += "${it.amountShown}|${it.dateText}|${it.accountLabel}|${it.errors[PaymentField.Amount]}|${it.form.noteCounter}|${it.canSave}" } }) { nextFrame ->
            harness.actions.setAmount("1500")
            nextFrame()
            harness.actions.selectAccount(world.post.id)
            nextFrame()
            harness.actions.setDate(CalendarDate(2026, 12, 1))
            nextFrame()
            harness.actions.setAmount("1500")
            nextFrame()
            harness.actions.setNote("備註")
            nextFrame()
            harness.actions.setAmount("1500.5")
            nextFrame()
        }

        assertEquals(
            listOf(
                "3,500|2026/11/25|玉山銀行活存帳戶|null|0 / 100|true",
                "1,500|2026/11/25|玉山銀行活存帳戶|null|0 / 100|true",
                "1,500|2026/11/25|郵局活存|null|0 / 100|true",
                "1,500|2026/12/01|郵局活存|null|0 / 100|true",
                "1,500|2026/12/01|郵局活存|null|2 / 100|true",
                "1500.5|2026/12/01|郵局活存|繳款金額需為整數。|2 / 100|false",
            ),
            drawn,
        )
    }

    @Test
    fun theViewAfterTheSaveMaskAndAfterAFailedSaveDrawsAgainWithTheMaskAndThenWithoutIt() {
        val gated = GatedRunner()
        val harness = harness(runner = gated)
        world.paymentStore.failWrites = true
        val drawn = mutableListOf<Boolean>()

        withComposition(draw = { harness.screen.view?.let { drawn += it.saving } }) { nextFrame ->
            gated.gate = CompletableDeferred()
            harness.actions.save()
            nextFrame()
            gated.gate!!.complete(Unit)
            nextFrame()
        }

        assertEquals(listOf(false, true, false), drawn)
    }

    private fun CoroutineScope.launchEnter(block: suspend () -> Unit) {
        launch { block() }
    }
}

/**
 * The page 繳款 and 編輯繳款 as a phone draws them (frames 202:584 to 204:874 of `PaymentScreens.kt`), reached with the taps of a user: the
 * button 繳款 of the card page, a payment row of the card page, the two sheets, and the return to the card page.
 */
class PaymentFormLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf(
        "繳款", "編輯繳款", "返回", "信用卡", "金額 *", "日期 *", "扣款帳戶 *", "備註", "取消", "儲存", "刪除", "重試", "選擇扣款帳戶", "捨棄變更", "確認",
    )

    /** A message under a field may take more than one line. */
    private val messages = setOf("*。")

    private lateinit var cardId: String
    private lateinit var paymentId: String
    private lateinit var postId: String

    /** 卡A: bound to 玉山銀行活存帳戶, no closing day, unpaid 5,500 before the payment of 2,000 on 2026/11/15: the default amount is 3,500. */
    private fun seedCard(s: AccountingServices, withPayment: Boolean, cardName: String = "卡A", esun: String = "玉山銀行活存帳戶") {
        val bound = s.accounts.create(esun, AccountType.CURRENT, 100_000)
        postId = s.accounts.create("郵局活存", AccountType.CURRENT, 50_000).id
        s.accounts.create("現金", AccountType.CASH, 3_000)
        s.accounts.create("美元帳戶", AccountType.CURRENT, 1_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32.5"))
        val card = s.cards.create(CardDraft(cardName, bound.id, initialUnpaid = if (withPayment) 5_500 else 3_500))
        cardId = card.id
        if (withPayment) paymentId = s.cardPayments.add(card.id, CardPaymentDraft(2_000, CalendarDate(2026, 11, 15), bound.id)).id
    }

    private fun openCardPage(name: String = "卡A", dark: Boolean = false) {
        open(dark)
        tab("帳戶")
        waitFor(name)
        settle()
        tap(name)
        waitFor("紀錄清單")
        settle()
    }

    private fun openAddForm(dark: Boolean = false, cardName: String = "卡A") {
        openCardPage(cardName, dark)
        tap("繳款")
        waitFor("金額 *")
        settleOptions()
    }

    private fun openEditForm() {
        openCardPage()
        tap("2026/11/15")
        waitFor("編輯繳款")
        waitFor("金額 *")
        settleOptions()
    }

    @Test
    fun theButtonPaymentOfTheCardPageOpensTheAddFormWithTheDefaultAmountTodayAndTheButtonsOnOneRow() {
        seed { seedCard(it, withPayment = false) }
        openAddForm()

        val page = check("add", Allowed(wraps = messages), tight)

        assertOneRow("button row", page.control("取消").rect, page.control("儲存").rect)
        assertTrue(page.textsOf("繳款").isNotEmpty())
        assertTrue(page.textsOf("卡A").isNotEmpty(), "the card name shows")
        assertTrue(page.textsOf("3,500").isNotEmpty(), "the default amount shows with a thousands separator")
        assertTrue(page.textsOf(formatDate(today)).isNotEmpty(), "the date of today shows")
        assertTrue(page.textsOf("玉山銀行活存帳戶").isNotEmpty(), "the bound account shows")
        assertTrue(page.textsOf("選填備註").isNotEmpty() && page.textsOf("0 / 100").isNotEmpty())
        assertTrue(page.controlsOf("刪除").isEmpty(), "the add form has no 刪除")
        if (designFont) {
            // Frame 202:584: the buttons are 40 high, as wide as each other, and end 16 above the page bottom; each field box is 60 high.
            assertEquals(page.control("取消").rect.width, page.control("儲存").rect.width)
            assertEquals(40f, page.control("儲存").rect.height)
            assertEquals(phone.heightDp - 16f, page.control("儲存").rect.bottom)
        }
    }

    @Test
    fun theCardFieldIsReadOnlyAndTakesNoTap() {
        seed { seedCard(it, withPayment = false) }
        openAddForm()

        val page = audit()

        // The label of a control is all its texts joined by a space, so the card field would be `信用卡 卡A`: test the start of the label.
        assertTrue(page.controls.none { it.label.startsWith("信用卡") }, "the card field is no control")
        assertTrue(page.textsOf("信用卡").isNotEmpty())
    }

    @Test
    fun theEditFormOpensFromAPaymentRowFilledAndShowsDeleteAboveTheButtonRow() {
        seed { seedCard(it, withPayment = true) }
        openEditForm()

        val page = check("edit", Allowed(wraps = messages), tight)

        assertTrue(page.textsOf("編輯繳款").isNotEmpty())
        assertTrue(page.textsOf("2,000").isNotEmpty() && page.textsOf("2026/11/15").isNotEmpty())
        assertTrue(page.control("刪除").rect.bottom <= page.control("取消").rect.top, "刪除 is above the button row")
        assertOneRow("button row", page.control("取消").rect, page.control("儲存").rect)
        if (designFont) {
            assertEquals(40f, page.control("刪除").rect.height)
            assertEquals(phone.widthDp - 32f, page.control("刪除").rect.width, "刪除 is as wide as the page content")
        }
    }

    @Test
    fun theAccountSheetShowsItsTitleAndTheAccountsThatCanBeChosenAndTheChoiceFillsTheField() {
        seed { seedCard(it, withPayment = false) }
        openAddForm()

        tap("扣款帳戶 *")
        waitFor("選擇扣款帳戶")
        settle()
        val sheet = check("account sheet", Allowed(wraps = messages), setOf("選擇扣款帳戶", "現金", "郵局活存"), top = true)
        assertTrue(sheet.textsOf("郵局活存").isNotEmpty() && sheet.textsOf("現金").isNotEmpty())
        assertTrue(sheet.textsOf("美元帳戶").isEmpty(), "a foreign account is no option")

        tapTop("郵局活存")
        settle()
        assertTrue(audit().textsOf("選擇扣款帳戶").isEmpty(), "the sheet is closed")
        assertTrue(audit().textsOf("郵局活存").isNotEmpty(), "the field shows the choice")
    }

    @Test
    fun theDateSheetShowsItsButtonsWholeAndTheDateFieldKeepsTheDateWhenTheSheetIsCancelled() {
        seed { seedCard(it, withPayment = false) }
        openAddForm()

        tap("日期 *")
        waitFor("確認")

        val page = audit()
        assertTrue(page.controlsOf("Close sheet").isNotEmpty(), "the date is chosen in a bottom sheet (窄版呈現), not in a dialog")
        assertEquals(emptyList(), page.findingsOf(setOf("取消", "確認")), "date sheet on $phone")
        assertOneRow("sheet buttons", page.topControl("取消").rect, page.topControl("確認").rect)
        tapTop("取消")
        settle()
        assertTrue(audit().textsOf(formatDate(today)).isNotEmpty())
    }

    @Test
    fun aSavedAddReturnsToTheCardPageWithTheMessageAndTheNewPaymentRow() {
        seed { seedCard(it, withPayment = false) }
        openAddForm()

        tap("儲存")
        waitFor("新增成功，繳款已儲存。")
        waitFor("紀錄清單")
        settle()

        val page = audit()
        assertTrue(page.textsOf("新增成功，繳款已儲存。").isNotEmpty())
        assertTrue(page.textsOf(formatDate(today)).isNotEmpty(), "the card page shows the new payment row")
        assertTrue(page.textsOf("金額 *").isEmpty(), "the form is gone")
    }

    @Test
    fun aSavedEditReturnsToTheCardPageWithTheUpdatedAmountAndTheMessage() {
        seed { seedCard(it, withPayment = true) }
        openEditForm()

        type("金額 *", "2500")
        tap("儲存")
        waitFor("儲存成功，繳款已更新。")
        waitFor("紀錄清單")
        settle()

        val page = audit()
        assertTrue(page.textsOf("儲存成功，繳款已更新。").isNotEmpty())
        assertTrue(page.textsOf("NT$ 2,500").isNotEmpty(), "the card page draws the new amount of the payment row")
        assertTrue(page.textsOf("NT$ 2,000").isEmpty(), "and not the old one")
    }

    @Test
    fun aDeleteReturnsToTheCardPageWithTheMessageAndTheRowIsGone() {
        seed { seedCard(it, withPayment = true) }
        openEditForm()

        tap("刪除")
        waitFor("是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。")
        val dialog = check("delete dialog", Allowed(wraps = setOf("是否確認刪除此筆繳款？*")), setOf("刪除", "取消", "確認"), top = true)
        assertOneRow("dialog buttons", dialog.topControl("取消").rect, dialog.topControl("確認").rect)
        tapTop("確認")
        waitFor("刪除成功，繳款已被刪除。")
        waitFor("紀錄清單")
        settle()

        assertTrue(audit().textsOf("2026/11/15").isEmpty(), "the payment row is gone")
    }

    @Test
    fun aSavedEditOfAPaymentThatWasDeletedMeanwhileReturnsToTheCardPageWithTheMessageOfFrame204_746() {
        seed { seedCard(it, withPayment = true) }
        openEditForm()
        val id = paymentId
        seed { it.cardPayments.delete(id) }

        tap("儲存")
        waitFor("儲存失敗，此繳款已不存在。")
        waitFor("紀錄清單")
        settle()

        assertTrue(audit().textsOf("2026/11/15").isEmpty(), "the card page read again: the payment row is gone")
        assertTrue(audit().textsOf("金額 *").isEmpty())
    }

    @Test
    fun aDeleteOfAPaymentThatWasDeletedMeanwhileReturnsToTheCardPageWithTheMessageOfFrame204_365() {
        seed { seedCard(it, withPayment = true) }
        openEditForm()
        val id = paymentId
        seed { it.cardPayments.delete(id) }

        tap("刪除")
        waitFor("確認")
        tapTop("確認")
        waitFor("刪除失敗，此繳款已不存在。")
        waitFor("紀錄清單")
        settle()

        assertTrue(audit().textsOf("2026/11/15").isEmpty())
    }

    @Test
    fun aTapOnAPaymentRowWhosePaymentWasDeletedMeanwhileReturnsToTheCardPageWithTheMessageOfFrame204_682() {
        seed { seedCard(it, withPayment = true) }
        openCardPage()
        val id = paymentId
        seed { it.cardPayments.delete(id) }

        tap("2026/11/15")
        waitFor("編輯失敗，此繳款已不存在。")
        waitFor("紀錄清單")
        settle()

        assertTrue(audit().textsOf("金額 *").isEmpty(), "the form did not stay open")
        assertTrue(audit().textsOf("2026/11/15").isEmpty(), "the card page read again")
    }

    @Test
    fun aSavedAddOfACardThatWasArchivedMeanwhileReturnsToTheCardPageWithTheMessageOfFrame204_621() {
        seed { seedCard(it, withPayment = false) }
        openAddForm()
        val id = cardId
        seed { it.cards.archive(id) }

        tap("儲存")
        waitFor("儲存失敗，此信用卡(卡A)已封存，無法繳款。")
        waitFor("紀錄清單")
        settle()

        assertTrue(audit().textsOf("金額 *").isEmpty())
    }

    @Test
    fun anAccountThatWasArchivedSinceTheChoiceStaysOnTheFormClearsTheFieldAndShowsTheMessageOfFrame202_1200() {
        seed { seedCard(it, withPayment = false) }
        openAddForm()
        pick("扣款帳戶 *", "郵局活存")
        val post = postId
        seed { it.accounts.archive(post) }

        tap("儲存")
        waitFor("儲存失敗，帳戶(郵局活存)已封存，請重新選擇。")
        settle()

        // The snackbar floats above the form by design, so only the texts are read here (the form itself is checked by the other cases).
        val page = audit()
        assertTrue(page.textsOf("金額 *").isNotEmpty(), "the form stays")
        assertTrue(page.textsOf("請選擇扣款帳戶").isNotEmpty(), "the account field shows its placeholder")
        assertTrue(page.textsOf("3,500").isNotEmpty(), "the input is kept")
        assertTrue(page.textsOf("請選擇扣款帳戶。").isEmpty(), "no required message right after the clear")
    }

    @Test
    fun aChangedFormAsksBeforeItLeavesAndTheConfirmReturnsToTheCardPage() {
        seed { seedCard(it, withPayment = false) }
        openAddForm()

        type("備註", "改")
        tap("取消")
        waitFor("捨棄變更")
        val dialog = check("discard dialog", Allowed(wraps = setOf("尚有未儲存的變更，是否確認離開？")), tight, top = true)
        assertTrue(dialog.textsOf("尚有未儲存的變更，是否確認離開？").isNotEmpty() || audit().textsOf("尚有未儲存的變更，是否確認離開？").isNotEmpty())
        tapTop("確認")
        waitFor("紀錄清單")
        settle()

        assertTrue(audit().textsOf("金額 *").isEmpty())
    }

    @Test
    fun theFormInTheDarkThemeShowsTheSameFieldsWhole() {
        seed { seedCard(it, withPayment = false) }
        openAddForm(dark = true)

        val page = check("dark", Allowed(wraps = messages), tight)

        assertTrue(page.textsOf("3,500").isNotEmpty() && page.textsOf("玉山銀行活存帳戶").isNotEmpty())
    }

    /** The window drawn into a bitmap (the capture of the compose test waits for a frame that this test environment never draws). */
    private fun drawWindow(): Bitmap {
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap
    }

    /**
     * The add form drawn under one scheme, with the values of `style.json` of the credit-card feature (the same file for both themes): the pixel left of
     * the fields is the page, the pixel in the top bar left of its back arrow is the surface, the read-only card field (frame 202:584) is filled with
     * the `border` colour, and the filled 儲存 is the accent colour.
     */
    private fun assertColoursOfTheForm(dark: Boolean, background: Color, surface: Color, border: Color, accent: Color) {
        seed { seedCard(it, withPayment = false) }
        openAddForm(dark = dark)

        val page = audit()
        val density = compose.density.density
        val bitmap = drawWindow()
        val bar = page.text("繳款").box
        val card = page.textsOf("卡A").first().box
        val saveRect = page.control("儲存").rect
        fun pixel(xDp: Float, yDp: Float) = bitmap.getPixel((xDp * density).toInt(), (yDp * density).toInt())
        assertEquals(background.toArgb(), pixel(4f, 100f), "the page background")
        assertEquals(surface.toArgb(), pixel(4f, (bar.top + bar.bottom) / 2), "the fill of the top bar")
        assertEquals(border.toArgb(), pixel(phone.widthDp * 0.8f, (card.top + card.bottom) / 2), "the fill of the read-only card field")
        assertEquals(accent.toArgb(), pixel(saveRect.left + 8, (saveRect.top + saveRect.bottom) / 2), "the fill of 儲存")
    }

    @Test
    fun theFormUnderTheLightSchemeDrawsTheBackgroundTheBarTheCardFieldAndTheSaveButtonOfStyleJson() {
        assertColoursOfTheForm(dark = false, background = Color(0xFFF4FAF8), surface = Color(0xFFFFFFFF), border = Color(0xFFD5E3DF), accent = Color(0xFF00796B))
    }

    @Test
    fun theFormUnderTheDarkSchemeDrawsTheBackgroundTheBarTheCardFieldAndTheSaveButtonOfStyleJson() {
        assertColoursOfTheForm(dark = true, background = Color(0xFF0F1514), surface = Color(0xFF18211F), border = Color(0xFF2C3A37), accent = Color(0xFF4FD8C4))
    }

    @Test
    fun withTheLongestCardAndAccountNamesNoPartIsCutOrOverlapped() {
        seed { seedCard(it, withPayment = false, cardName = Longest.ACCOUNT_B, esun = Longest.ACCOUNT_A) }
        openAddForm(cardName = Longest.ACCOUNT_B)

        val page = check("longest", Allowed(wraps = setOf(Longest.ACCOUNT_A, Longest.ACCOUNT_B)), tight + Longest.ACCOUNT_A + Longest.ACCOUNT_B)

        // The form scrolls with a large font: `check` visited every scroll position, the first one shows the name of the card.
        assertTrue(page.textsOf(Longest.ACCOUNT_B).isNotEmpty(), "the long name of the card shows")
        assertOneRow("button row", page.control("取消").rect, page.control("儲存").rect)
    }
}

/**
 * The content of the payment form drawn by Robolectric over a model that the test holds: the states that the form draws (the loading area,
 * the saving mask, the error box, the dialogs) and the system back key.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PaymentFormContentTest {
    private val phone = Phones.narrow(1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private var world = PaymentWorld()
    private val leaves = mutableListOf<PaymentFormLeave>()
    private val messages = mutableListOf<Pair<String, Boolean>>()
    private val screen = PaymentFormScreenState()
    private val gated = object : BlockingRunner {
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun <T> run(block: () -> T): T {
            gate?.await()
            return block()
        }
    }
    private var entry: PaymentFormEntry = PaymentFormEntry.Add(world.card.id)
    private lateinit var actions: PaymentFormScreenActions

    private lateinit var scheme: ColorScheme

    private fun show(entry: PaymentFormEntry = PaymentFormEntry.Add(world.card.id), held: Boolean = false) {
        this.entry = entry
        actions = PaymentFormScreenActions(
            screen, CoroutineScope(Job() + Dispatchers.Unconfined), gated, entry, PaymentFormOrigin.CardPage,
            onMessage = { text, isError -> messages += text to isError },
            onLeave = { leaves += it },
        )
        if (held) gated.gate = CompletableDeferred()
        CoroutineScope(Job() + Dispatchers.Unconfined).launchIn { actions.enter { world.model(entry) } }
        compose.setContent { AccountingAppTheme { scheme = MaterialTheme.colorScheme; PaymentFormContent(entry, screen, actions) } }
        compose.waitForIdle()
    }

    private fun CoroutineScope.launchIn(block: suspend () -> Unit) {
        launch { block() }
    }

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun rings() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true).fetchSemanticsNodes()

    private fun fullWindowControls() = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter {
        it.boundsInRoot.width >= phone.widthDp * compose.density.density && it.boundsInRoot.height >= phone.heightDp * compose.density.density
    }

    private fun button(text: String) = compose.onAllNodes(hasClickAction() and hasText(text)).onLast()

    @Test
    fun anAddBeforeTheReadEndsDrawsTheFormWithItsBlankFieldsAndTheTitle() {
        show(held = true)

        assertEquals(1, count("繳款"), "the bar shows")
        assertEquals(1, count("金額 *"), "the form shows at once")
        assertEquals(1, count("請輸入繳款金額"), "the empty amount shows its placeholder")
        assertEquals(1, count("請選擇扣款帳戶"), "and the empty account field its placeholder")
        assertEquals(1, rings().size, "the account field draws the ring while the options load")
        assertEquals(0, count("刪除"), "no 刪除 on an add")

        gated.gate!!.complete(Unit)
        compose.waitForIdle()
        assertEquals(0, rings().size)
        assertEquals(0, count("請輸入繳款金額"))
        assertEquals(1, count("玉山銀行活存帳戶"))
    }

    @Test
    fun anEditDrawsOnlyTheLoadingCircleAndNoButtonRowWhileThePaymentIsReadAndTheFormAfterwards() {
        val payment = world.payment()
        show(PaymentFormEntry.Edit(payment.id), held = true)

        assertEquals(1, rings().size, "the ring of the loading area (frame 202:1050)")
        assertEquals(0, count("儲存"), "no button row while the payment is read")
        assertEquals(0, count("金額 *"), "and no form")
        assertEquals(1, count("編輯繳款"), "the bar shows")

        gated.gate!!.complete(Unit)
        compose.waitForIdle()

        assertEquals(0, rings().size)
        assertEquals(1, count("儲存"))
        assertEquals(1, count("刪除"))
        assertEquals(1, count("2,000"))
    }

    @Test
    fun theSavingMaskCoversTheWholeWindowWhileTheSaveRunsHoldsNoTextOfItsOwnAndIsGoneBeforeAndAfter() {
        show()
        compose.waitForIdle()
        assertEquals(0, fullWindowControls().size, "no mask before the save")
        val textsBefore = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().size

        gated.gate = CompletableDeferred()
        compose.runOnUiThread { actions.save() }
        compose.waitForIdle()
        assertEquals(1, fullWindowControls().size, "the mask covers the window while the write waits")
        assertEquals(1, rings().size, "with one spinner")
        assertEquals(textsBefore, compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().size, "and no text of its own (frame 202:1152)")

        gated.gate!!.complete(Unit)
        compose.waitForIdle()
        assertEquals(listOf(PaymentFormLeave("新增成功，繳款已儲存。", false, PaymentFormOrigin.CardPage, reload = true)), leaves)
    }

    /** The text field with the label [label] (a field node holds its label, its value or placeholder, and its message). */
    private fun field(label: String) = compose.onAllNodes(hasSetTextAction() and hasText(label)).onFirst()

    @Test
    fun aFocusOnTheEmptyAmountThatThenMovesToTheNoteShowsTheRequiredMessageUnderTheAmountAndSaveStaysOff() {
        // Frame 202:627: the empty form shows no message before any tap. 卡C has nothing unpaid, so the amount opens empty.
        val cardC = world.cards.create(CardDraft("卡C", world.esun.id, initialUnpaid = 0))
        show(PaymentFormEntry.Add(cardC.id))
        assertEquals(1, count("請輸入繳款金額"), "the empty amount shows its placeholder")
        assertEquals(0, count("請輸入繳款金額。"), "no message before any tap")

        field("金額 *").performClick()
        compose.waitForIdle()
        assertEquals(0, count("請輸入繳款金額。"), "a focus alone shows no message: the user is still in the field")

        field("備註").performClick()
        compose.waitForIdle()

        assertEquals(1, count("請輸入繳款金額。"), "the focus left the empty amount: the message shows under it")
        button("儲存").assertIsNotEnabled()
    }

    @Test
    fun aFocusOnTheNoteDoesNotShowTheRequiredMessageOfTheAmountAndAFilledAmountShowsNoneWhenTheFocusLeavesIt() {
        val cardC = world.cards.create(CardDraft("卡C", world.esun.id, initialUnpaid = 0))
        show(PaymentFormEntry.Add(cardC.id))

        field("備註").performClick()
        compose.waitForIdle()
        field("金額 *").performClick()
        compose.waitForIdle()
        assertEquals(0, count("請輸入繳款金額。"), "the note was left, not the amount: the amount is in focus now")

        field("金額 *").performTextReplacement("700")
        compose.waitForIdle()
        field("備註").performClick()
        compose.waitForIdle()
        assertEquals(0, count("請輸入繳款金額。"), "a filled amount that the focus leaves has no message")
        button("儲存").assertIsEnabled()
    }

    @Test
    fun theFormWithNoDeductAccountAndNoAmountDrawsBothRequiredMessagesEachUnderItsFieldAndSaveIsOff() {
        // Frame 202:866: 金額 is empty after the user cleared it, 扣款帳戶 was cleared by a failed save and then opened and left; both messages show.
        show()
        compose.runOnUiThread { actions.selectAccount(world.cash.id) }
        compose.waitForIdle()
        world.accountStore.archive(world.cash)
        compose.runOnUiThread { actions.save() }
        compose.waitForIdle()
        assertEquals(1, count("請選擇扣款帳戶"), "the failed save cleared 扣款帳戶 to its placeholder")
        assertEquals(0, count("請選擇扣款帳戶。"), "and shows no required message right after the clear")

        compose.runOnUiThread { actions.touchAccount() }
        field("金額 *").performTextReplacement("")
        compose.waitForIdle()

        assertEquals(1, count("請選擇扣款帳戶。"), "the message of 扣款帳戶 is drawn")
        assertEquals(1, count("請輸入繳款金額。"), "the message of 金額 is drawn")
        button("儲存").assertIsNotEnabled()
        fun top(text: String) = compose.onAllNodes(hasText(text)).onFirst().fetchSemanticsNode().boundsInRoot.top
        fun bottom(text: String) = compose.onAllNodes(hasText(text)).onFirst().fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(top("請輸入繳款金額。") < top("日期 *"), "the message of 金額 is above the date field: it sits under the amount")
        assertTrue(top("請選擇扣款帳戶。") > bottom("日期 *") - 1f && top("請選擇扣款帳戶。") < top("備註"), "the message of 扣款帳戶 sits between the date field and the note")
        assertTrue(top("請輸入繳款金額。") < top("請選擇扣款帳戶。"), "金額 first, 扣款帳戶 below")
    }

    @Test
    fun theErrorBoxOfAFailedOptionsReadDrawsTheMessageAndTheTapOnRetryReadsTheOptionsAgain() {
        world.accountStore.failReads = true
        show()

        assertEquals(1, count("查詢失敗，請重新操作。"), "the error box shows the message")
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasText("重試")).fetchSemanticsNodes().size, "and the button 重試")
        button("儲存").assertIsNotEnabled()

        world.accountStore.failReads = false
        button("重試").performClick()
        compose.waitForIdle()

        assertEquals(0, count("查詢失敗，請重新操作。"), "the error box is gone after the read works")
        button("儲存").assertIsEnabled()
    }

    @Test
    fun theDeleteDialogInTheProcessingStateDrawsItsTextsWithBothButtonsOffAndAFailedDeleteKeepsItOpenWithTheMessageInTheSnackbar() {
        val payment = world.payment()
        show(PaymentFormEntry.Edit(payment.id))
        compose.runOnUiThread { actions.delete() }
        compose.waitForIdle()
        assertEquals(1, count("是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。"))

        gated.gate = CompletableDeferred()
        compose.runOnUiThread { actions.confirmDelete() }
        compose.waitForIdle()
        button("取消").performClick()
        compose.waitForIdle()
        assertTrue(screen.view!!.deleteDialog!!.deleting, "取消 takes no tap while the delete runs: the dialog stays in the processing state")
        assertEquals(1, count("是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。"), "the sentence stays under the mask (frame 204:193)")

        world.paymentStore.failWrites = true
        gated.gate!!.complete(Unit)
        compose.waitForIdle()
        assertEquals(0, count("刪除失敗，請重新操作。"), "the dialog draws no box for the failure: frame 204:309 shows it as the snackbar")
        assertEquals(listOf("刪除失敗，請重新操作。" to true), messages, "the failure goes to the snackbar of the page")
        assertEquals(1, count("是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。"), "and the dialog stays open")
        assertTrue(leaves.isEmpty())
    }

    @Test
    fun theMinimumBalanceDialogDrawsTheLineAndItsTwoButtonsAndTheConfirmSavesAndLeaves() {
        world = PaymentWorld(esunBalance = 4_300, esunMinimum = 1_000)
        show()

        compose.runOnUiThread { actions.save() }
        compose.waitForIdle()

        assertEquals(1, count("餘額低於存款下限"))
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasText("返回修改")).fetchSemanticsNodes().size)
        assertTrue(compose.onAllNodes(hasText("儲存後餘額 NT$ 800", substring = true)).fetchSemanticsNodes().isNotEmpty())
        button("仍要儲存").performClick()
        compose.waitForIdle()
        assertEquals(listOf("新增成功，繳款已儲存。"), leaves.map { it.message })
        assertEquals(0, count("餘額低於存款下限"))
    }

    @Test
    fun theButtonBackToEditOfTheMinimumBalanceDialogClosesItAndSavesNothing() {
        world = PaymentWorld(esunBalance = 4_300, esunMinimum = 1_000)
        show()
        compose.runOnUiThread { actions.save() }
        compose.waitForIdle()
        assertEquals(1, count("餘額低於存款下限"))

        button("返回修改").performClick()
        compose.waitForIdle()

        assertEquals(0, count("餘額低於存款下限"))
        assertTrue(leaves.isEmpty())
        assertTrue(world.storedPayments().isEmpty())
        assertEquals(1, count("金額 *"), "the form stays")
    }

    @Test
    fun theButtonCancelOfTheDeleteDialogClosesItAndKeepsThePayment() {
        val payment = world.payment()
        show(PaymentFormEntry.Edit(payment.id))
        compose.runOnUiThread { actions.delete() }
        compose.waitForIdle()
        assertNotNull(screen.view!!.deleteDialog)

        button("取消").performClick()
        compose.waitForIdle()

        assertNull(screen.view!!.deleteDialog)
        assertEquals(0, count("是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。"))
        assertEquals(1, world.storedPayments().size)
        assertTrue(leaves.isEmpty())
    }

    @Test
    fun theButtonCancelOfTheDiscardDialogKeepsTheFormAndTheButtonConfirmLeaves() {
        show()
        actions.setNote("改")
        compose.runOnUiThread { actions.cancel() }
        compose.waitForIdle()
        assertEquals(1, count("捨棄變更"))

        button("取消").performClick()
        compose.waitForIdle()
        assertTrue(leaves.isEmpty())
        assertEquals(0, count("捨棄變更"))

        compose.runOnUiThread { actions.cancel() }
        compose.waitForIdle()
        button("確認").performClick()
        compose.waitForIdle()
        assertEquals(listOf(PaymentFormLeave(null, false, PaymentFormOrigin.CardPage, reload = false)), leaves)
    }

    @Test
    fun theSystemBackKeyDoesWhatTheButtonCancelDoes() {
        show()

        compose.runOnUiThread { (compose as AndroidComposeTestRule<*, *>).activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertEquals(listOf(PaymentFormLeave(null, false, PaymentFormOrigin.CardPage, reload = false)), leaves)
    }

    @Test
    fun theSystemBackKeyOfAChangedFormAsksFirst() {
        show()
        actions.setNote("改")

        compose.runOnUiThread { (compose as AndroidComposeTestRule<*, *>).activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertTrue(leaves.isEmpty())
        assertEquals(1, count("捨棄變更"))
    }

    @Test
    fun theBackIconDoesWhatTheButtonCancelDoes() {
        show()

        compose.onNode(hasContentDescription(PAGE_BACK_DESCRIPTION)).performClick()
        compose.waitForIdle()

        assertEquals(1, leaves.size)
    }

    @Test
    fun theFieldsOfTheFormTakeTheirValuesFromTheViewAndEveryEditGoesToTheModel() {
        show()

        assertEquals(1, count("3,500"))
        assertEquals(1, count("0 / 100"))
        actions.setNote("十二個字的備註用來數字數")
        compose.waitForIdle()
        assertEquals(1, count("12 / 100"))
        assertEquals("十二個字的備註用來數字數", screen.view!!.form.note)
    }

    @Test
    fun theReadOnlyCardFieldIsFilledWithTheBorderColourOfTheThemeAndTheAmountFieldIsNot() {
        show()
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        fun pixelRightOf(text: String): Int {
            val box = compose.onAllNodes(hasText(text)).onFirst().fetchSemanticsNode().boundsInRoot
            return bitmap.getPixel((view.width * 0.8f).toInt(), (box.top + box.height / 2f).toInt())
        }

        assertEquals(scheme.outlineVariant.toArgb(), pixelRightOf("卡A"), "frame 202:584 fills the card field with the border colour")
        assertNotEquals(scheme.outlineVariant.toArgb(), pixelRightOf("3,500"), "the amount field has no fill of the border colour")
    }
}

/**
 * The payment form takes its colours, font sizes, and font family from the TealFinance theme only: its files hold no literal colour, font size,
 * line height in `sp`, `TextUnit`, or font family (the stack rule "no screen holds a literal colour, font size, or font family").
 */
class PaymentFormThemeOnlyTest {
    private val files = listOf("PaymentScreens.kt", "theme/PaymentFormStyle.kt")

    private val literals = ThemeOnlyScan.literals

    @Test
    fun theFilesOfThePaymentFormHoldNoLiteralColourFontSizeLineHeightOrFontFamily() {
        val found = ThemeOnlyScan.literalsFoundIn(files)

        assertEquals(emptyList(), found, "literal colour, font size, or font family in the payment form:\n${found.joinToString("\n")}")
    }

    /** Each search term finds a line of its own, so a term that is deleted or broken fails here, not silently in the scan above. */
    @Test
    fun eachSearchTermFindsALiteralOfItsOwn() {
        val ownLines = mapOf(
            "a colour from hex" to "val a = Color(0xFF123456)",
            "a colour from a number or a named channel" to "val a = Color(red = 1f, green = 0f, blue = 0f)",
            "a named colour that is not Transparent or Unspecified" to "val a = Color.Red",
            "a font size" to "val a = TextStyle(fontSize = size)",
            "a number in sp or em" to "style.copy(lineHeight = 1.5.em)",
            "a text unit" to "style.copy(lineHeight = TextUnit.Unspecified)",
            "a font family" to "val a = FontFamily.Serif",
        )

        assertEquals(literals.keys, ownLines.keys, "a line for each term")
        val broken = ownLines.filter { (term, line) -> !literals.getValue(term).containsMatchIn(line) }.keys
        assertEquals(emptySet(), broken, "terms that do not find their own line")
    }

    @Test
    fun theSearchTermsFindALiteralInEachOfItsFormsAndLetThemeReferencesPass() {
        val literalLines = listOf(
            "val a = Color(0xFF123456)",
            "val a = Color(255)",
            "val a = Color(red = 1f, green = 0f, blue = 0f)",
            "val a = Color.Red",
            "val a = TextStyle(fontSize = 12.sp)",
            "style.copy(lineHeight = 48.sp)",
            "style.copy(lineHeight = 1.5.em)",
            "style.copy(lineHeight = (48).sp)",
            "style.copy(lineHeight = TextUnit.Unspecified)",
            "val a = FontFamily.Serif",
        )
        val themeLines = listOf(
            "BusyScrim(Color.Transparent, TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER)",
            "color = MaterialTheme.colorScheme.error",
            "color = Color.Unspecified",
            "val shape = RoundedCornerShape(16.dp)",
        )

        val missed = literalLines.filter { line -> literals.values.none { it.containsMatchIn(line) } }
        val wrong = themeLines.filter { line -> literals.values.any { it.containsMatchIn(line) } }

        assertEquals(emptyList(), missed, "literal lines that no term finds")
        assertEquals(emptyList(), wrong, "theme lines that a term reports")
    }
}
