package com.accountingapp.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceExtraColors
import com.accountingapp.data.AccountingServices
import com.accountingapp.data.openAccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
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
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.AccountCardRow
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.CardAmountLines
import com.accountingapp.presentation.CardPageAction
import com.accountingapp.presentation.CardPageHeader
import com.accountingapp.presentation.CardPageModel
import com.accountingapp.presentation.CardPageNavigation
import com.accountingapp.presentation.CardRecordKind
import com.accountingapp.presentation.CardRecordRow
import com.accountingapp.presentation.DialogButtonLook
import com.accountingapp.presentation.PageKind
import com.accountingapp.presentation.SnackbarStyle
import com.accountingapp.presentation.formatDate
import com.accountingapp.presentation.snackbarPlacement
import com.accountingapp.presentation.takesKeyboardInset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A card store whose reads and writes can be told to fail, and then to work again. */
private class FlakyCards(private val inner: CardRepository = InMemoryCardRepository()) : CardRepository {
    var failReads = false
    var failSaves = false

    override fun get(id: String): Card? {
        if (failReads) throw IllegalStateException("read failed")
        return inner.get(id)
    }

    override fun getAll(): List<Card> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }

    override fun save(card: Card) {
        if (failSaves) throw IllegalStateException("write failed")
        inner.save(card)
    }
}

/** The services of the card page over in-memory stores. [archiveCard] writes straight into the store, as another screen would. */
private class CardWorld {
    val today = CalendarDate(2026, 11, 25)
    val accountStore = InMemoryAccountRepository()
    val cardStore = FlakyCards()
    val transactionStore = InMemoryTransactionRepository()
    val paymentStore: CardPaymentRepository = InMemoryCardPaymentRepository()
    val categoryStore = InMemoryCategoryRepository()
    val accounts = AccountService(accountStore, InMemoryPointsRecordRepository(), cardStore)
    val cards = CardService(cardStore, accountStore)
    val categories = CategoryService(categoryStore)
    val transactions = TransactionService(
        transactionStore, accountStore, categoryStore, clock = { 5_000L }, stores = InMemoryStoreRepository(),
        cards = cardStore, payments = paymentStore,
    )
    val payments = CardPaymentService(paymentStore, cardStore, accountStore, clock = { 5_000L }, records = transactionStore)
    val unpaid = CardUnpaidService(cardStore, transactionStore, paymentStore)
    val food: Category = categories.add(CategoryType.EXPENSE, "餐飲")
    val traffic: Category = categories.add(CategoryType.EXPENSE, "交通")
    val refunds: Category = categories.add(CategoryType.INCOME, "退款")
    val bound: Account = accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, 0)

    fun card(name: String = "卡A", closingDay: Int? = 5, dueDay: Int? = 20, initialUnpaid: Long = 2_000): Card =
        cards.create(CardDraft(name, bound.id, closingDay, dueDay, initialUnpaid = initialUnpaid))

    fun expense(card: Card, amount: Long, date: CalendarDate, category: Category = food, note: String = "", currency: Currency = Currency.TWD, rate: String? = null, twd: Long? = null): Transaction =
        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, date, amount, bound.id, categoryId = category.id, note = note, cardId = card.id,
                consumptionCurrency = currency, rate = rate?.let(ExchangeRate::parse), twdAmount = twd,
            ),
        )

    fun refund(card: Card, amount: Long, date: CalendarDate): Transaction =
        transactions.add(TransactionDraft(TransactionType.INCOME, date, amount, bound.id, categoryId = refunds.id, cardId = card.id))

    fun pay(card: Card, amount: Long, date: CalendarDate): CardPayment = payments.add(card.id, CardPaymentDraft(amount, date, bound.id))

    fun archiveCard(card: Card) = cardStore.save(cardStore.get(card.id)!!.copy(archived = true))

    fun archiveAccount(account: Account) = accountStore.save(accountStore.get(account.id)!!.copy(archived = true))

    /** 卡A of frame 198:29 (today 2026/11/25, closing day 5, due day 20, initial unpaid 2,000): six rows, 未繳金額 NT$ 4,000. */
    fun cardOfTheFrame(): Card {
        val card = card()
        expense(card, 3_000, CalendarDate(2026, 10, 20))
        expense(card, 1_000, CalendarDate(2026, 11, 2), category = traffic)
        refund(card, 500, CalendarDate(2026, 11, 3))
        expense(card, 4_000, CalendarDate(2026, 11, 10))
        pay(card, 2_000, CalendarDate(2026, 11, 15))
        pay(card, 3_500, CalendarDate(2026, 11, 20))
        return card
    }

    fun model(card: Card) = CardPageModel(card.id, cards, accounts, unpaid, payments, transactions, categories) { today }
}

/**
 * What the card page and the card rows of the account list draw, and what the page does with a tap (信用卡-信用卡頁.md: 信用卡頁,
 * 封存 Dialog, 窄版呈現; 帳戶管理-帳戶列表.md: 頁面操作, 信用卡列, 窄版呈現; frames 198:29 to 199:900, 218:281; decisions D-77, D-114).
 * The rules themselves are asserted in `CardPageModelTest` and `AccountListCardRowsTest` of `:shared`; here the screen takes them as they
 * are and decides what to draw. A handler of [CardScreenActions] is the code that a tap on the screen runs.
 */
class CardPageScreenTest {
    private val world = CardWorld()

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

    private class Harness(
        val actions: CardScreenActions,
        val screen: CardScreenState,
        val shown: MutableList<Pair<String, Boolean>>,
        val leaves: MutableList<String>,
        val navigations: MutableList<CardPageNavigation>,
    ) {
        val state get() = screen.page
    }

    private fun harness(card: Card, runner: BlockingRunner = InlineRunner()): Harness {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val leaves = mutableListOf<String>()
        val navigations = mutableListOf<CardPageNavigation>()
        val screen = CardScreenState(CARD_PAGE_ENTERING, { text, isError -> shown += text to isError }) { leaves += it }
        val actions = CardScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner) { navigations += it }
        runBlocking { actions.enter { world.model(card) } }
        return Harness(actions, screen, shown, leaves, navigations)
    }

    private fun header(
        name: String = "卡A",
        archived: Boolean = false,
        unpaidLabel: String = "未繳金額",
        unpaidText: String = "NT$ 4,000",
        currentDue: String? = "NT$ 0",
        notYetBilled: String? = "NT$ 4,000",
        nextDue: String? = "2026/12/20",
    ) = CardPageHeader(
        name = name,
        archived = archived,
        archivedTag = "已封存".takeIf { archived },
        boundAccountName = "玉山銀行活存帳戶",
        amounts = CardAmountLines(unpaidLabel, unpaidText, currentDue, notYetBilled),
        nextDueText = nextDue,
        actions = if (archived) listOf(CardPageAction.UNARCHIVE) else listOf(CardPageAction.PAY, CardPageAction.EDIT, CardPageAction.ARCHIVE),
    )

    private fun recordRow(
        kind: CardRecordKind = CardRecordKind.EXPENSE,
        category: String = "餐飲",
        note: String = "-",
        amount: String = "NT$ 4,000",
        second: String? = null,
    ) = CardRecordRow(
        key = "record-1", id = "1", kind = kind, serialText = "1", dateText = "2026/11/10",
        typeText = when (kind) { CardRecordKind.EXPENSE -> "消費"; CardRecordKind.REFUND -> "刷退"; CardRecordKind.PAYMENT -> "繳款" },
        categoryText = category, categoryTooltip = category, amountText = amount, secondAmountText = second,
        noteText = note, noteTooltip = note,
    )

    // --- the page parts (frames 198:29, 198:118, 198:234, 198:293, 198:321) ---

    @Test
    fun aLoadedActiveCardDrawsTheBarWithEditAndArchiveThePayButtonTheListLabelAndTheRows() {
        val harness = harness(world.cardOfTheFrame())

        val parts = cardPageParts(harness.state)

        assertEquals("信用卡", parts.title)
        assertEquals(listOf(CardPageAction.EDIT, CardPageAction.ARCHIVE), parts.icons)
        assertEquals(CardArea.Content, parts.area)
        assertTrue(parts.showsPayButton)
        assertEquals("紀錄清單", parts.listLabel)
        assertFalse(parts.showsRestoreMask)
        assertEquals(6, harness.state.rows.size)
    }

    @Test
    fun anArchivedCardDrawsOnlyTheRestoreIconAndNoPayButton() {
        val card = world.cardOfTheFrame()
        world.archiveCard(card)
        val harness = harness(card)

        val parts = cardPageParts(harness.state)

        assertEquals(listOf(CardPageAction.UNARCHIVE), parts.icons)
        assertFalse(parts.showsPayButton)
        assertEquals("紀錄清單", parts.listLabel)
        assertEquals("已封存", cardHeaderContent(assertNotNull(harness.state.header)).archivedTag)
    }

    @Test
    fun theLoadingPageDrawsTheBarWithEditAndArchiveAndOnlyTheSpinnerBelow() {
        val parts = cardPageParts(CARD_PAGE_ENTERING)

        assertEquals("信用卡", parts.title)
        assertEquals(listOf(CardPageAction.EDIT, CardPageAction.ARCHIVE), parts.icons)
        assertEquals(CardArea.Loading, parts.area)
        assertFalse(parts.showsPayButton)
        assertNull(parts.listLabel)
        assertNull(parts.emptyText)
    }

    @Test
    fun aCardWithoutRecordsDrawsTheListLabelAndTheEmptyText() {
        val card = world.card(name = "卡B", closingDay = null, dueDay = null, initialUnpaid = 0)
        val harness = harness(card)

        val parts = cardPageParts(harness.state)

        assertEquals("紀錄清單", parts.listLabel)
        assertEquals("尚無紀錄。", parts.emptyText)
        assertTrue(harness.state.rows.isEmpty())
        assertTrue(parts.showsPayButton)
    }

    @Test
    fun aPageThatHasNoContentAndDoesNotLoadDrawsNothingBelowTheBar() {
        val failing = CARD_PAGE_ENTERING.copy(loading = false)

        val parts = cardPageParts(failing)

        assertEquals(CardArea.Blank, parts.area)
        assertNull(parts.listLabel)
    }

    @Test
    fun theRestoreMaskShowsWhileTheRestoreRuns() {
        val card = world.cardOfTheFrame()
        world.archiveCard(card)
        val runner = GatedRunner()
        val harness = harness(card, runner)
        runner.gate = CompletableDeferred()

        harness.actions.restore()
        val during = cardPageParts(harness.state)
        runner.gate!!.complete(Unit)
        val after = cardPageParts(harness.state)

        assertTrue(during.showsRestoreMask)
        assertFalse(after.showsRestoreMask)
    }

    // --- the header (frames 198:29, 198:118, 198:171, 198:293) ---

    @Test
    fun aCardWithAClosingDayDrawsTheUnpaidAmountCurrentDueNotYetBilledAndTheNextDueDate() {
        val content = cardHeaderContent(assertNotNull(harness(world.cardOfTheFrame()).state.header))

        assertEquals("卡A", content.name)
        assertEquals("玉山銀行活存帳戶", content.boundAccountName)
        assertEquals("綁定帳戶", content.boundAccountLabel)
        assertEquals("未繳金額", content.unpaidLabel)
        assertEquals("NT$ 4,000", content.unpaidText)
        assertFalse(content.overpaid)
        assertEquals(
            listOf(CardDetailLine("本期應繳", "NT$ 0"), CardDetailLine("未出帳", "NT$ 4,000"), CardDetailLine("下次繳款截止日", "2026/12/20")),
            content.details,
        )
    }

    @Test
    fun aCardWithoutAClosingDayDrawsOnlyTheUnpaidAmount() {
        val card = world.card(name = "卡B", closingDay = null, dueDay = null, initialUnpaid = 0)

        val content = cardHeaderContent(assertNotNull(harness(card).state.header))

        assertEquals("未繳金額", content.unpaidLabel)
        assertEquals("NT$ 0", content.unpaidText)
        assertTrue(content.details.isEmpty())
    }

    @Test
    fun anOverpaidCardDrawsTheLabelOverpaidAndThePositiveAmountAndNoDetailsWithoutAClosingDay() {
        val card = world.card(name = "卡B", closingDay = null, dueDay = null, initialUnpaid = 0)
        world.pay(card, 200, CalendarDate(2026, 11, 20))

        val content = cardHeaderContent(assertNotNull(harness(card).state.header))

        assertEquals("溢繳", content.unpaidLabel)
        assertEquals("NT$ 200", content.unpaidText)
        assertTrue(content.overpaid)
        assertTrue(content.details.isEmpty())
    }

    @Test
    fun aNegativeNotYetBilledAmountAndAMissingDueDateDrawAsInFrame198_171() {
        val content = cardHeaderContent(header(name = "卡C", unpaidText = "NT$ 2,000", currentDue = "NT$ 3,200", notYetBilled = "-NT$ 1,200", nextDue = "-"))

        assertEquals("NT$ 2,000", content.unpaidText)
        assertEquals(
            listOf(CardDetailLine("本期應繳", "NT$ 3,200"), CardDetailLine("未出帳", "-NT$ 1,200"), CardDetailLine("下次繳款截止日", "-")),
            content.details,
        )
    }

    @Test
    fun theNameOfAnArchivedCardIsMutedAndTheNameOfAnActiveCardIsNot() {
        assertTrue(cardHeaderContent(header(archived = true)).muted)
        assertFalse(cardHeaderContent(header(archived = false)).muted)
        assertNull(cardHeaderContent(header(archived = false)).archivedTag)
    }

    // --- the record cards (frames 198:29, 198:171; 窄版呈現) ---

    @Test
    fun theRecordCardsOfCardADrawTheDateTheTypeTheSummaryAndTheAmountOfFrame198_29() {
        val harness = harness(world.cardOfTheFrame())

        val cards = harness.state.rows.map { cardRecordCardContent(it) }

        assertEquals(
            listOf(
                listOf("2026/11/20", "繳款", "分類 - · 備註 -", "NT$ 3,500"),
                listOf("2026/11/15", "繳款", "分類 - · 備註 -", "NT$ 2,000"),
                listOf("2026/11/10", "消費", "分類 餐飲 · 備註 -", "NT$ 4,000"),
                listOf("2026/11/03", "刷退", "分類 退款 · 備註 -", "NT$ 500"),
                listOf("2026/11/02", "消費", "分類 交通 · 備註 -", "NT$ 1,000"),
                listOf("2026/10/20", "消費", "分類 餐飲 · 備註 -", "NT$ 3,000"),
            ),
            cards.map { listOf(it.dateText, it.typeText, it.summary, it.amountText) },
        )
        assertTrue(cards.all { it.foreignAmountText == null })
    }

    @Test
    fun aForeignRecordDrawsTheForeignAmountAboveTheCreditedAmount() {
        val card = world.card(name = "卡C")
        world.expense(card, 2_000, CalendarDate(2026, 10, 20), currency = Currency.USD, rate = "31.5", twd = 630)

        val content = cardRecordCardContent(harness(card).state.rows.single())

        assertEquals("USD 20.00", content.foreignAmountText)
        assertEquals("NT$ 630", content.amountText)
    }

    @Test
    fun theSummaryHoldsTheCategoryAndTheNoteOfTheRecord() {
        val row = recordRow(category = "餐飲", note = "和朋友聚餐")

        val content = cardRecordCardContent(row)

        assertEquals("分類 餐飲 · 備註 和朋友聚餐", content.summary)
    }

    @Test
    fun theAmountColourFollowsTheTypeExpenseDangerRefundSuccessPaymentText() {
        val scheme = tealFinanceColorScheme(dark = false)
        val extra = tealFinanceExtraColors(dark = false)

        assertEquals(scheme.error, cardAmountColor(CardRecordKind.EXPENSE, scheme, extra))
        assertEquals(extra.success, cardAmountColor(CardRecordKind.REFUND, scheme, extra))
        assertEquals(scheme.onSurface, cardAmountColor(CardRecordKind.PAYMENT, scheme, extra))
    }

    @Test
    fun theTypeTagColourFollowsTheTypeExpenseDangerRefundSuccessPaymentAccent() {
        val scheme = tealFinanceColorScheme(dark = true)
        val extra = tealFinanceExtraColors(dark = true)

        val expense = cardTypeTagColors(CardRecordKind.EXPENSE, scheme, extra)
        val refund = cardTypeTagColors(CardRecordKind.REFUND, scheme, extra)
        val payment = cardTypeTagColors(CardRecordKind.PAYMENT, scheme, extra)

        assertEquals(scheme.error to scheme.error, expense.text to expense.outline)
        assertEquals(extra.success to extra.success, refund.text to refund.outline)
        assertEquals(scheme.primary to scheme.primary, payment.text to payment.outline)
    }

    // --- the card rows of the account list (frame 218:281) ---

    private fun cardRow(
        name: String = "玉山信用卡",
        archived: Boolean = false,
        unpaidLabel: String = "未繳金額",
        unpaidText: String = "NT$ 12,345",
        currentDue: String? = "NT$ 8,000",
        notYetBilled: String? = "NT$ 4,345",
    ) = AccountCardRow("c1", name, archived, "已封存".takeIf { archived }, CardAmountLines(unpaidLabel, unpaidText, currentDue, notYetBilled))

    @Test
    fun aCardRowWithAClosingDayDrawsTheUnpaidAmountAndTheTwoValuesOfTheSecondLine() {
        val content = cardSubRowContent(cardRow())

        assertEquals("玉山信用卡", content.name)
        assertEquals("未繳金額", content.unpaidLabel)
        assertEquals("NT$ 12,345", content.unpaidText)
        assertEquals(listOf(CardDetailLine("本期應繳", "NT$ 8,000"), CardDetailLine("未出帳", "NT$ 4,345")), content.billing)
    }

    @Test
    fun aCardRowWithoutAClosingDayDrawsOneLineWithTheOverpaidLabel() {
        val content = cardSubRowContent(cardRow(name = "玉山聯名卡", unpaidLabel = "溢繳", unpaidText = "NT$ 200", currentDue = null, notYetBilled = null))

        assertEquals("溢繳", content.unpaidLabel)
        assertEquals("NT$ 200", content.unpaidText)
        assertTrue(content.billing.isEmpty())
    }

    @Test
    fun anArchivedCardRowDrawsTheTagAndTheMutedName() {
        val archived = cardSubRowContent(cardRow(archived = true))
        val active = cardSubRowContent(cardRow(archived = false))

        assertEquals("已封存", archived.archivedTag)
        assertTrue(archived.muted)
        assertNull(active.archivedTag)
        assertFalse(active.muted)
    }

    // --- the archive icon of an account in the account list (情境 點擊 archive icon, frame 218:281) ---

    @Test
    fun anArchiveTapThatTheModelRefusesStaysOnTheListWithTheMessageOfTheModel() {
        val card = world.card()
        val model = AccountListModel(world.accounts, BalanceService(world.accountStore, world.transactionStore, InMemoryPointsRecordRepository(), world.paymentStore))

        val tap = accountArchiveTap(model.checkArchivable(card.boundAccountId!!))

        assertEquals(
            AccountArchiveTap.Stay("封存失敗，此帳戶(玉山銀行活存帳戶)是未封存信用卡的綁定帳戶或回饋帳戶，請先封存該信用卡，或把該信用卡的帳戶改為其他帳戶。"),
            tap,
        )
    }

    @Test
    fun anArchiveTapThatTheModelAcceptsOpensTheDialog() {
        assertEquals(AccountArchiveTap.OpenDialog, accountArchiveTap(ActionOutcome.Success("")))
    }

    // --- the messages and the leave ---

    @Test
    fun theSameMessageTextShowsAgainOnASecondTap() {
        val card = world.cardOfTheFrame()
        val harness = harness(card)
        world.archiveCard(card)

        harness.actions.pay()
        harness.actions.pay()

        assertEquals(
            listOf("繳款失敗，此信用卡(卡A)已封存，無法繳款。" to true, "繳款失敗，此信用卡(卡A)已封存，無法繳款。" to true),
            harness.shown,
        )
    }

    @Test
    fun aFailedReadOnTheFirstLoadLeavesThePageOnceWithTheQueryFailure() {
        val card = world.cardOfTheFrame()
        world.cardStore.failReads = true

        val harness = harness(card)

        assertEquals(listOf("查詢失敗，請重新操作。"), harness.leaves)
        assertEquals(CardArea.Blank, cardPageParts(harness.state).area)
    }

    @Test
    fun aPageThatLeftLeavesOnlyOnceEvenWhenTheStateIsShownAgain() {
        val card = world.cardOfTheFrame()
        world.cardStore.failReads = true
        val harness = harness(card)

        harness.actions.cancelArchive()
        harness.actions.cancelArchive()

        assertEquals(listOf("查詢失敗，請重新操作。"), harness.leaves)
    }

    @Test
    fun aModelThatCannotBeMadeEndsTheLoadingAndLeavesThePageOnceWithTheQueryFailure() {
        val shown = mutableListOf<Pair<String, Boolean>>()
        val leaves = mutableListOf<String>()
        val screen = CardScreenState(CARD_PAGE_ENTERING, { text, isError -> shown += text to isError }) { leaves += it }
        val actions = CardScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), InlineRunner()) {}

        runBlocking {
            actions.enter { throw IllegalStateException("database did not open") }
            actions.enter { throw IllegalStateException("database did not open") }
        }

        assertEquals(listOf("查詢失敗，請重新操作。"), leaves)
        assertEquals(CardArea.Blank, cardPageParts(screen.page).area)
        assertFalse(screen.page.loading)
    }

    // --- the taps (情境 點擊紀錄列, 點擊繳款, edit, archive) ---

    @Test
    fun aTapOnAnExpenseRowAndOnAPaymentRowOpensTheirEditPages() {
        val harness = harness(world.cardOfTheFrame())
        val rows = harness.state.rows
        val expense = rows.first { it.kind == CardRecordKind.EXPENSE }
        val payment = rows.first { it.kind == CardRecordKind.PAYMENT }

        harness.actions.openRow(expense.key)
        harness.actions.openRow(payment.key)

        assertEquals(listOf(CardPageNavigation.Record(expense.id), CardPageNavigation.Payment(payment.id)), harness.navigations)
    }

    @Test
    fun aTapOnARefundRowOpensTheEditPageOfTheRecord() {
        val harness = harness(world.cardOfTheFrame())
        val refund = harness.state.rows.first { it.kind == CardRecordKind.REFUND }

        harness.actions.openRow(refund.key)

        assertEquals(listOf<CardPageNavigation>(CardPageNavigation.Record(refund.id)), harness.navigations)
    }

    @Test
    fun aTapOnPayAndOnEditOfAnActiveCardNavigateAndShowNoMessage() {
        val harness = harness(world.cardOfTheFrame())

        harness.actions.pay()
        harness.actions.edit()

        assertEquals(listOf(CardPageNavigation.NewPayment, CardPageNavigation.EditCard), harness.navigations)
        assertTrue(harness.shown.isEmpty())
    }

    @Test
    fun aTapOnPayOfACardThatIsArchivedNowStaysShowsTheMessageAndReloadsThePageWithoutThePayButton() {
        val card = world.cardOfTheFrame()
        val harness = harness(card)
        world.archiveCard(card)

        harness.actions.pay()

        assertTrue(harness.navigations.isEmpty())
        assertEquals(listOf("繳款失敗，此信用卡(卡A)已封存，無法繳款。" to true), harness.shown)
        assertFalse(cardPageParts(harness.state).showsPayButton)
        assertEquals(listOf(CardPageAction.UNARCHIVE), cardPageParts(harness.state).icons)
    }

    @Test
    fun aTapOnEditOfACardThatIsArchivedNowStaysAndShowsTheMessage() {
        val card = world.cardOfTheFrame()
        val harness = harness(card)
        world.archiveCard(card)

        harness.actions.edit()

        assertTrue(harness.navigations.isEmpty())
        assertEquals(listOf("編輯失敗，此信用卡(卡A)已封存，無法編輯。" to true), harness.shown)
    }

    @Test
    fun aTapOnArchiveOpensTheDialogWithTheTextsOfTheDocumentAndCancelClosesIt() {
        val harness = harness(world.cardOfTheFrame())

        harness.actions.archive()
        val dialog = assertNotNull(harness.state.archiveDialog)
        harness.actions.cancelArchive()

        assertEquals("封存", dialog.title)
        assertEquals("是否確認封存此信用卡(卡A)？封存後不可編輯與繳款，也不能再用於新增紀錄，既有紀錄會保留。", dialog.body)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
        assertNull(harness.state.archiveDialog)
        assertEquals(listOf(CardPageAction.EDIT, CardPageAction.ARCHIVE), cardPageParts(harness.state).icons)
    }

    @Test
    fun aTapOnArchiveOfACardThatIsArchivedNowOpensNoDialogAndShowsTheMessage() {
        val card = world.cardOfTheFrame()
        val harness = harness(card)
        world.archiveCard(card)

        harness.actions.archive()

        assertNull(harness.state.archiveDialog)
        assertEquals(listOf("封存失敗，此信用卡(卡A)已封存。" to true), harness.shown)
    }

    @Test
    fun confirmingTheArchiveShowsTheMaskFirstThenClosesTheDialogArchivesTheCardAndShowsTheSuccessMessage() {
        val card = world.cardOfTheFrame()
        val runner = GatedRunner()
        val harness = harness(card, runner)
        harness.actions.archive()
        runner.gate = CompletableDeferred()

        harness.actions.confirmArchive()
        val during = assertNotNull(harness.state.archiveDialog)
        harness.actions.confirmArchive()
        harness.actions.cancelArchive()
        val stillThere = harness.state.archiveDialog
        runner.gate!!.complete(Unit)

        assertTrue(during.saving)
        assertEquals(DialogButtonLook.BUSY, during.buttonLook)
        assertNotNull(stillThere)
        assertNull(harness.state.archiveDialog)
        assertEquals(listOf("封存成功，此信用卡(卡A)已封存。" to false), harness.shown)
        assertEquals(listOf(CardPageAction.UNARCHIVE), cardPageParts(harness.state).icons)
        assertTrue(world.cards.get(card.id)!!.archived)
    }

    @Test
    fun aFailedWriteOfTheArchiveKeepsTheDialogOpenWithTheMessageAndTheSameTapCanTryAgain() {
        val card = world.cardOfTheFrame()
        val harness = harness(card)
        harness.actions.archive()
        world.cardStore.failSaves = true

        harness.actions.confirmArchive()
        val afterFailure = assertNotNull(harness.state.archiveDialog)
        world.cardStore.failSaves = false
        harness.actions.confirmArchive()

        assertFalse(afterFailure.saving)
        assertEquals(DialogButtonLook.READY, afterFailure.buttonLook)
        assertEquals("封存失敗，請重新操作。", afterFailure.message?.text)
        assertEquals(listOf("封存失敗，請重新操作。" to true, "封存成功，此信用卡(卡A)已封存。" to false), harness.shown)
        assertNull(harness.state.archiveDialog)
    }

    @Test
    fun confirmingTheArchiveOfACardThatWasArchivedBehindTheDialogClosesItReloadsAndShowsTheError() {
        val card = world.cardOfTheFrame()
        val harness = harness(card)
        harness.actions.archive()
        world.archiveCard(card)

        harness.actions.confirmArchive()

        assertNull(harness.state.archiveDialog)
        assertEquals(listOf("封存失敗，此信用卡(卡A)已封存。" to true), harness.shown)
        assertEquals(listOf(CardPageAction.UNARCHIVE), cardPageParts(harness.state).icons)
    }

    // --- 點擊 unarchive icon ---

    @Test
    fun aTapOnRestoreCoversThePageWithTheMaskStartsNothingElseAndEndsWithTheSuccessMessage() {
        val card = world.cardOfTheFrame()
        world.archiveCard(card)
        val runner = GatedRunner()
        val harness = harness(card, runner)
        runner.gate = CompletableDeferred()
        val callsBefore = runner.calls

        harness.actions.restore()
        val mask = harness.state.restoring
        harness.actions.restore()
        harness.actions.pay()
        harness.actions.openRow(harness.state.rows.first().key)
        val started = runner.calls - callsBefore
        runner.gate!!.complete(Unit)

        assertTrue(mask)
        assertEquals(1, started)
        assertTrue(harness.navigations.isEmpty())
        assertEquals(listOf("還原成功，此信用卡(卡A)已還原。" to false), harness.shown)
        assertEquals(listOf(CardPageAction.EDIT, CardPageAction.ARCHIVE), cardPageParts(harness.state).icons)
        assertFalse(world.cards.get(card.id)!!.archived)
    }

    @Test
    fun aRestoreWhileTheBoundAccountIsArchivedEndsTheMaskStaysAndNamesTheAccount() {
        val card = world.cardOfTheFrame()
        world.archiveCard(card)
        world.archiveAccount(world.bound)
        val harness = harness(card)

        harness.actions.restore()

        assertFalse(harness.state.restoring)
        assertEquals(listOf("還原失敗，此信用卡的綁定帳戶(玉山銀行活存帳戶)已封存，請先還原該帳戶。" to true), harness.shown)
        assertEquals(listOf(CardPageAction.UNARCHIVE), cardPageParts(harness.state).icons)
    }

    @Test
    fun aRestoreOfAnActiveCardTakesNoTapAndWritesNothing() {
        val harness = harness(world.cardOfTheFrame())

        harness.actions.restore()

        assertFalse(harness.state.restoring)
        assertTrue(harness.shown.isEmpty())
    }

    // --- the entry again (first-open path) ---

    @Test
    fun anEntryAgainReadsThePageAgainWithTheModelThatExists() {
        val card = world.cardOfTheFrame()
        val harness = harness(card)
        world.pay(card, 100, CalendarDate(2026, 11, 22))

        runBlocking { harness.actions.enter { error("the model exists") } }

        assertEquals(7, harness.state.rows.size)
    }

    @Test
    fun anEntryAgainShowsTheLoadingStateAgainBeforeTheReadEnds() {
        val card = world.cardOfTheFrame()
        val runner = GatedRunner()
        val harness = harness(card, runner)
        runner.gate = CompletableDeferred()
        val entering = CoroutineScope(Job() + Dispatchers.Unconfined).launch { harness.actions.enter { error("the model exists") } }

        val whileReading = cardPageParts(harness.state)
        runner.gate!!.complete(Unit)
        runBlocking { entering.join() }

        assertEquals(CardArea.Loading, whileReading.area)
        assertNull(whileReading.listLabel)
        assertEquals(CardArea.Content, cardPageParts(harness.state).area)
    }

    @Test
    fun theFirstEntryShowsTheLoadingStateBeforeTheReadEnds() {
        val card = world.cardOfTheFrame()
        val runner = GatedRunner().also { it.gate = CompletableDeferred() }
        val shown = mutableListOf<Pair<String, Boolean>>()
        val screen = CardScreenState(CARD_PAGE_ENTERING, { text, isError -> shown += text to isError }) {}
        val actions = CardScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner) {}
        val entering = CoroutineScope(Job() + Dispatchers.Unconfined).launch { actions.enter { world.model(card) } }

        val whileReading = cardPageParts(screen.page)
        runner.gate!!.complete(Unit)
        runBlocking { entering.join() }
        val afterReading = cardPageParts(screen.page)

        assertEquals(CardArea.Loading, whileReading.area)
        assertEquals(CardArea.Content, afterReading.area)
    }

    // --- the redraw of the screen after an edit ---

    @Test
    fun thePageDrawsAgainAfterEachChangeOfTheStateTheDialogTheArchiveAndTheRestore() {
        val card = world.cardOfTheFrame()
        val harness = harness(card)
        val drawn = mutableListOf<Triple<Boolean, Boolean?, List<CardPageAction>>>()

        withComposition(draw = {
            val state = harness.screen.page
            drawn += Triple(state.archiveDialog != null, state.archiveDialog?.saving, cardPageParts(state).icons)
        }) { nextFrame ->
            harness.actions.archive()
            nextFrame()
            harness.actions.confirmArchive()
            nextFrame()
            harness.actions.restore()
            nextFrame()

            assertEquals(
                listOf(
                    Triple(false, null, listOf(CardPageAction.EDIT, CardPageAction.ARCHIVE)),
                    Triple(true, false, listOf(CardPageAction.EDIT, CardPageAction.ARCHIVE)),
                    Triple(false, null, listOf(CardPageAction.UNARCHIVE)),
                    Triple(false, null, listOf(CardPageAction.EDIT, CardPageAction.ARCHIVE)),
                ),
                drawn,
            )
        }
    }

    @Test
    fun aReloadThatLeavesTheStateEqualDrawsNothingNew() {
        val harness = harness(world.cardOfTheFrame())
        var draws = 0

        withComposition(draw = { harness.screen.page; draws++ }) { nextFrame ->
            val before = draws

            harness.screen.showPage(harness.screen.page.copy())
            nextFrame()

            assertEquals(before, draws)
        }
    }

    // --- the page kind (snackbar at 16 above the screen bottom, frames 199:125 and the others) ---

    @Test
    fun theCardPageShowsTheStandardSnackbarSixteenAboveTheScreenBottomAndTakesNoKeyboardInset() {
        val placement = snackbarPlacement(PageKind.CardPage)

        assertEquals(SnackbarStyle.STANDARD, placement.style)
        assertEquals(16, placement.bottomOffsetDp)
        assertFalse(PageKind.CardPage.takesKeyboardInset())
        assertTrue(PageKind.CardPage.reloadsAfterCatchUp)
    }
}

/**
 * The card page and the card rows as a phone draws them (frames 198:29 to 199:900, 218:281 of `CardScreens.kt`): the bar with
 * 編輯 and 封存, the card with its amounts, the button 繳款, the record cards, the archive dialog, and the card rows under their
 * account. The page is opened with a tap on a card row of the account list.
 */
class CardPageLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("返回", "信用卡", "編輯", "封存", "還原", "綁定帳戶", "未繳金額", "溢繳", "本期應繳", "未出帳", "紀錄清單", "已封存") + BOTTOM_BAR

    private fun seedCards(s: AccountingServices, name: String = "卡A", accountName: String = "玉山銀行活存帳戶", note: String = ""): String {
        val account = s.accounts.create(accountName, AccountType.CURRENT, 100_000)
        val card = s.cards.create(CardDraft(name, account.id, closingDay = 5, dueDay = 20, initialUnpaid = 2_000))
        val food = s.categories.list(CategoryType.EXPENSE).first { it.name == "餐飲" }
        s.transactions.add(TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 10, 20), 3_000, account.id, categoryId = food.id, note = note, cardId = card.id))
        s.transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 10, 18), 2_000, account.id, categoryId = food.id, cardId = card.id,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.5"), twdAmount = 630,
            ),
        )
        s.cardPayments.add(card.id, CardPaymentDraft(2_000, CalendarDate(2026, 11, 15), account.id))
        return card.id
    }

    /** Waits until the screen has a control [label]: a bar icon has only a description, so [waitFor] (texts) cannot find it. */
    private fun waitForControl(label: String) {
        compose.waitUntil(15_000) { audit().controlsOf(label).isNotEmpty() }
    }

    /** Waits until the screen has no control [label]. */
    private fun waitForNoControl(label: String) {
        compose.waitUntil(15_000) { audit().controlsOf(label).isEmpty() }
    }

    private fun openPage(name: String) {
        open()
        tab("帳戶")
        waitFor(name)
        settle()
        tap(name)
        waitFor("紀錄清單")
        settle()
    }

    @Test
    fun theCardRowShowsUnderItsAccountWithTheValuesOfTheCardAndOpensTheCardPage() {
        seed { seedCards(it) }
        open()
        tab("帳戶")
        waitFor("卡A")
        settle()

        val list = check("account list", tight = tight + "卡A")
        tap("卡A")
        waitFor("紀錄清單")

        val account = list.textsOf("玉山銀行活存帳戶").first().box
        val card = list.textsOf("卡A").first().box
        assertTrue(card.top >= account.bottom, "the card row ${card.top} is not under its account ${account.bottom}")
        assertTrue(list.textsOf("未繳金額").isNotEmpty(), "the unpaid label of the card row")
        assertTrue(list.textsOf("本期應繳").isNotEmpty() && list.textsOf("未出帳").isNotEmpty(), "the two values of the card row")
        assertTrue(audit().textsOf("綁定帳戶").isNotEmpty())
    }

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedCards(it) }
        openPage("卡A")

        val page = check("typical", tight = tight + "卡A")

        assertOneRow("bar icons", page.control("編輯").rect, page.control("封存").rect)
        // The header holds its rows, and the button 繳款 is under the plain data (窄版呈現).
        val lastHeaderText = page.textsOf("下次繳款截止日").first().box
        assertTrue(page.textsOf("本期應繳").isNotEmpty() && page.textsOf("未出帳").isNotEmpty(), "the rows of the header")
        assertTrue(page.control("繳款").rect.top >= lastHeaderText.bottom, "the button 繳款 is not under the header")
        if (designFont) {
            // Frame 198:29: the button is 40 high and as wide as the page less two margins of 16.
            assertEquals(40f, page.control("繳款").rect.height)
            assertEquals((phone.widthDp - 32).toFloat(), page.control("繳款").rect.width)
        }
    }

    @Test
    fun withTheLongestNamesTheNamesEndWithAnEllipsisAndTheAmountsShowWhole() {
        seed { seedCards(it, name = Longest.ACCOUNT_A, accountName = Longest.ACCOUNT_B, note = Longest.NOTE) }
        openPage(Longest.ACCOUNT_A)

        check("longest", Allowed(ellipsis = setOf(Longest.ACCOUNT_A, Longest.ACCOUNT_B, "分類 *"), wraps = setOf("分類 *")), tight + Longest.ACCOUNT_A)
    }

    @Test
    fun theArchiveDialogShowsItsTextAndButtonsWhole() {
        seed { seedCards(it) }
        openPage("卡A")
        tap("封存")
        waitFor("確認")
        settle()

        val page = check("archive dialog", Allowed(wraps = setOf("是否確認封存此信用卡*")), setOf("封存", "取消", "確認"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("確認").rect)
    }

    @Test
    fun anArchivedCardShowsTheTagAndTheRestoreIconAndNoPayButton() {
        seed { s ->
            val id = seedCards(s)
            s.cards.archive(id)
        }
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        compose.onNode(isToggleable()).performClick()
        settle()
        waitFor("卡A")
        tap("卡A")
        waitFor("紀錄清單")
        settle()

        val page = check("archived", tight = tight + "卡A")

        assertEquals(1, page.controlsOf("還原").size)
        assertEquals(1, page.textsOf("已封存").size)
        assertTrue(page.controls.none { it.label == "繳款" })
    }

    @Test
    fun anArchivedCardShowsInTheAccountListOnlyWhileTheToggleIsOn() {
        seed { s ->
            val id = seedCards(s)
            s.cards.archive(id)
        }
        open()
        tab("帳戶")
        waitFor("玉山銀行活存帳戶")
        settle()

        val hidden = audit().textsOf("卡A").size
        compose.onNode(isToggleable()).performClick()
        waitFor("卡A")
        val shown = audit().textsOf("卡A").size

        assertEquals(0, hidden)
        assertEquals(1, shown)
    }

    @Test
    fun aCardWithoutRecordsShowsTheEmptyCardWhole() {
        seed { s ->
            val account = s.accounts.create("郵局活存", AccountType.CURRENT, 0)
            s.cards.create(CardDraft("卡B", account.id))
        }
        openPage("卡B")

        check("empty", Allowed(wraps = setOf("尚無紀錄*")), tight + "卡B")
    }

    @Test
    fun theSystemBackKeyReturnsToTheAccountList() {
        seed { seedCards(it) }
        openPage("卡A")

        val activity = (compose as AndroidComposeTestRule<*, *>).activity
        compose.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("新增帳戶")
        settle()

        assertTrue(audit().controls.none { it.label == "繳款" })
        assertTrue(audit().textsOf("玉山銀行活存帳戶").isNotEmpty())
    }

    @Test
    fun theArchiveIconOfTheBoundAccountOfAnActiveCardOpensNoDialogAndShowsTheMessage() {
        seed { seedCards(it) }
        open()
        tab("帳戶")
        waitFor("卡A")
        settle()

        tap("封存")
        val message = "封存失敗，此帳戶(玉山銀行活存帳戶)是未封存信用卡的綁定帳戶或回饋帳戶，請先封存該信用卡，或把該信用卡的帳戶改為其他帳戶。"
        waitFor(message)

        assertTrue(audit().textsOf("是否確認封存此帳戶(玉山銀行活存帳戶)？封存後不可編輯，也不能再用於新增紀錄，既有紀錄會保留。").isEmpty())
        assertTrue(audit().textsOf("卡A").isNotEmpty())
    }

    @Test
    fun confirmingTheArchiveAndTheRestoreChangeTheIconsOfTheRealScreen() {
        seed { seedCards(it) }
        openPage("卡A")

        tap("封存")
        waitFor("確認")
        tap("確認")
        waitForControl("還原")
        settle()
        val archived = audit()
        assertTrue(archived.controlsOf("編輯").isEmpty(), "the edit icon stays after the archive")
        assertTrue(archived.controlsOf("封存").isEmpty(), "the archive icon stays after the archive")
        assertTrue(archived.controls.none { it.label == "繳款" }, "the pay button stays after the archive")
        assertEquals(1, archived.textsOf("已封存").size)

        tap("還原")
        waitForControl("編輯")
        settle()
        val restored = audit()
        assertTrue(restored.controlsOf("還原").isEmpty(), "the restore icon stays after the restore")
        assertEquals(1, restored.controlsOf("封存").size)
        assertEquals(1, restored.controlsOf("繳款").size)
        assertTrue(restored.textsOf("已封存").isEmpty(), "the tag stays after the restore")
    }

    @Test
    fun confirmingTheArchiveClosesTheDialogOfTheRealScreen() {
        seed { seedCards(it) }
        openPage("卡A")

        tap("封存")
        waitFor("確認")
        tap("確認")
        waitForNoControl("確認")
        settle()

        assertTrue(audit().textsOf("是否確認封存此信用卡？").isEmpty(), "the dialog stays after the archive")
    }

    @Test
    fun theCardPageReadsAgainWhenTheRecordEditEndsAndShowsWhatChangedMeanwhile() {
        var cardId = ""
        seed { cardId = seedCards(it, note = "和朋友聚餐") }
        openPage("卡A")
        // The unpaid amount: initial 2,000 + expense 3,000 + foreign expense 630 - payment 2,000.
        assertTrue(audit().textsOf("NT$ 3,630").isNotEmpty(), "the unpaid amount before the edit")

        tap("2026/10/20")
        waitFor("金額 *")
        settle()
        seed { s ->
            val account = s.accounts.list().first { it.name == "玉山銀行活存帳戶" }
            val food = s.categories.list(CategoryType.EXPENSE).first { it.name == "餐飲" }
            s.transactions.add(TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 2), 700, account.id, categoryId = food.id, cardId = cardId))
        }
        tap("返回")
        // The card page shows the data of the card as it is when the form ends.
        compose.waitUntil(15_000) { audit().textsOf("NT$ 4,330").isNotEmpty() }
        settle()

        val page = audit()
        assertTrue(page.textsOf("NT$ 3,630").isEmpty(), "the old unpaid amount stays on the card page")
        assertTrue(page.textsOf("紀錄清單").isNotEmpty())
    }

    @Test
    fun theBackArrowReturnsToTheAccountList() {
        seed { seedCards(it) }
        openPage("卡A")

        tap("返回")
        waitFor("新增帳戶")

        assertTrue(audit().textsOf("新增帳戶").isNotEmpty())
    }

    @Test
    fun aTapOnARecordCardOpensTheEditPageOfTheRecordAndBackReturnsToTheCardPage() {
        seed { seedCards(it, note = "和朋友聚餐") }
        openPage("卡A")

        tap("2026/10/20")
        waitFor("編輯收支紀錄")
        tap("返回")
        waitFor("紀錄清單")

        assertTrue(audit().textsOf("紀錄清單").isNotEmpty())
    }

    // --- the rules that QA round 1 found without an assertion (cases DATA-003, INVAL-002, NORMAL-003, NORMAL-004, NORMAL-006, NORMAL-008) ---

    /** The semantics node with [id], from the whole tree of the screen. */
    private fun nodeOf(id: Int): SemanticsNode {
        fun find(node: SemanticsNode): SemanticsNode? = if (node.id == id) node else node.children.firstNotNullOfOrNull(::find)
        return compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().firstNotNullOf(::find)
    }

    @Test
    fun aRecordThatChangedWhileItsEditPageWasOpenShowsInTheRowCardTheUnpaidAmountAndTheNotYetBilledAmountAfterTheReturn() {
        var recordId = ""
        var draft: TransactionDraft? = null
        seed { s ->
            val account = s.accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, 100_000)
            // A closing day that is not today: the expense of today is after the latest statement date, so all of it is 未出帳.
            val card = s.cards.create(CardDraft("卡A", account.id, closingDay = if (today.day == 1) 2 else 1, dueDay = 20, initialUnpaid = 0))
            val food = s.categories.list(CategoryType.EXPENSE).first { it.name == "餐飲" }
            val expense = TransactionDraft(TransactionType.EXPENSE, today, 4_000, account.id, categoryId = food.id, cardId = card.id)
            recordId = s.transactions.add(expense).id
            draft = expense.copy(amount = 3_000)
        }
        openPage("卡A")
        // Before: the row card, 未繳金額 and 未出帳 draw NT$ 4,000.
        assertEquals(3, audit().textsOf("NT$ 4,000").size, "the row card, the unpaid amount, and the not yet billed amount before the edit")

        tap(formatDate(today))
        waitFor("金額 *")
        settle()
        seed { s -> s.transactions.edit(recordId, draft!!) }
        tap("返回")
        // The page reads again: it shows the card again (it is empty while it loads) with no old amount.
        compose.waitUntil(15_000) { audit().let { it.textsOf("紀錄清單").isNotEmpty() && it.textsOf("NT$ 4,000").isEmpty() } }
        settle()

        val page = audit()
        val listLabel = page.text("紀錄清單").box
        val amounts = page.textsOf("NT$ 3,000")
        assertTrue(page.textsOf("NT$ 4,000").isEmpty(), "the old amount stays on the card page")
        assertEquals(1, amounts.count { it.box.top >= listLabel.bottom }, "the row card of the expense draws NT$ 3,000 once")
        assertEquals(2, amounts.count { it.box.bottom <= listLabel.top }, "未繳金額 and 未出帳 draw NT$ 3,000")
        assertEquals(1, page.textsOf("NT$ 0").size, "本期應繳 draws NT$ 0")
    }

    @Test
    fun aCardThatCannotBeReadLeavesTheCardPageForTheAccountListWithTheQueryFailureAndCanBeOpenedAgain() {
        lateinit var broken: com.accountingapp.domain.category.Category
        seed { s ->
            val account = s.accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, 100_000)
            s.cards.create(CardDraft("卡B", account.id))
            broken = s.categories.list(CategoryType.EXPENSE).first()
        }
        open()
        tab("帳戶")
        waitFor("卡B")
        settle()
        // A second handle of the database file damages a category: the card page reads the category names, the account list does not.
        val database = openAccountingDatabase(ApplicationProvider.getApplicationContext<Application>())
        fun writeCategoryType(type: String) = database.accountingQueries.updateCategory(
            id = broken.id, type = type, name = broken.name, enabled = if (broken.enabled) 1L else 0L,
            created_order = broken.createdOrder, fixed = if (broken.fixed) 1L else 0L,
        )
        writeCategoryType("DAMAGED")

        tap("卡B")
        val message = "查詢失敗，請重新操作。"
        compose.waitUntil(15_000) { audit().let { it.textsOf(message).isNotEmpty() && it.textsOf("新增帳戶").isNotEmpty() && it.textsOf("卡B").isNotEmpty() } }

        // The card page is gone and the account list is drawn, with its title, an account name, and the message.
        val list = audit()
        assertTrue(list.textsOf("帳戶").isNotEmpty(), "the title of the account list")
        assertTrue(list.textsOf("玉山銀行活存帳戶").isNotEmpty(), "an account name of the account list")
        assertTrue(list.textsOf("紀錄清單").isEmpty(), "the card page stays after the failed read")
        assertTrue(list.controls.none { it.label == "繳款" }, "the button 繳款 of the card page stays after the failed read")

        // The data is readable again: the same card row opens the card page.
        writeCategoryType(broken.type.name)
        tap("卡B")
        waitFor("紀錄清單")
        assertTrue(audit().textsOf("紀錄清單").isNotEmpty())
    }

    @Test
    fun theNarrowCardPageDrawsNoColumnHeaderOfTheWideTableAndTheButtonPayIsAboveTheFirstRecordCard() {
        seed { seedCards(it) }
        openPage("卡A")

        val page = audit()

        for (header in listOf("#", "日期", "類型", "分類", "金額", "備註")) {
            assertTrue(page.textsOf(header).isEmpty(), "the column header [$header] of the wide table is drawn on the narrow page")
        }
        // The first record card is the newest record: the payment of 2026/11/15.
        val firstCard = page.textsOf("2026/11/15").first().box
        val pay = page.control("繳款").rect
        assertTrue(pay.bottom <= firstCard.top, "the button 繳款 (bottom ${pay.bottom}) is not above the first record card (top ${firstCard.top})")
    }

    @Test
    fun aTapOnTheSecondCardRowOpensThePageOfThatCardAndNotTheFirstOne() {
        seed { s ->
            val account = s.accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, 100_000)
            s.cards.create(CardDraft("卡A", account.id, initialUnpaid = 2_000))
            s.cards.create(CardDraft("卡B", account.id, initialUnpaid = 5_000))
        }
        open()
        tab("帳戶")
        waitFor("卡B")
        settle()

        tap("卡B")
        waitFor("紀錄清單")
        settle()
        val second = audit()
        assertEquals(1, second.textsOf("卡B").size, "the name of the second card")
        assertTrue(second.textsOf("卡A").isEmpty(), "the page of the first card shows")
        assertEquals(1, second.textsOf("NT$ 5,000").size, "the unpaid amount of the second card")
        assertTrue(second.textsOf("NT$ 2,000").isEmpty(), "the unpaid amount of the first card shows")

        tap("返回")
        waitFor("卡A")
        settle()
        tap("卡A")
        waitFor("紀錄清單")
        settle()
        val first = audit()
        assertEquals(1, first.textsOf("卡A").size, "the name of the first card")
        assertTrue(first.textsOf("卡B").isEmpty(), "the page of the second card shows")
        assertEquals(1, first.textsOf("NT$ 2,000").size, "the unpaid amount of the first card")
    }

    @Test
    fun aCardRowIsLessHighThanTheCardOfItsAccount() {
        seed { seedCards(it) }
        open()
        tab("帳戶")
        waitFor("卡A")
        settle()

        val list = audit()
        // The card of the account is the lowest layout that holds the name of the account and its icon 編輯.
        val nameLayouts = generateSequence(nodeOf(list.text("玉山銀行活存帳戶").id).layoutInfo) { it.parentInfo }.toList()
        val iconLayouts = generateSequence(nodeOf(list.control("編輯").id).layoutInfo) { it.parentInfo }.toSet()
        val accountCard = nameLayouts.first { it in iconLayouts }
        val cardRow = nodeOf(list.controls.first { it.label.contains("卡A") }.id).layoutInfo

        // With the largest system font the card row holds more lines than the card of its account (name, amount, two billing values), so the rule holds up to it.
        if (!largestFont) assertTrue(cardRow.height < accountCard.height, "the card row is ${cardRow.height} high, the card of its account ${accountCard.height}")
    }

    private fun assertColoursOfTheCardPage(dark: Boolean, background: Color, surface: Color) {
        seed { seedCards(it) }
        open(dark)
        tab("帳戶")
        waitFor("卡A")
        settle()
        tap("卡A")
        waitFor("紀錄清單")
        settle()

        // The same texts under both schemes.
        val page = audit()
        assertEquals(1, page.textsOf("卡A").size)
        assertTrue(page.textsOf("未繳金額").isNotEmpty() && page.textsOf("紀錄清單").isNotEmpty())
        assertEquals(1, page.controlsOf("繳款").size)
        // The pixel left of the header card is the page, the pixel inside the card left of its text is the card.
        val name = page.text("卡A").box
        val y = ((name.top + name.bottom) / 2).toInt()
        val density = compose.density.density
        // The window drawn into a bitmap (the capture of the compose test waits for a frame that this test environment never draws).
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        val scheme = if (dark) "dark" else "light"
        assertEquals(background.toArgb(), bitmap.getPixel((4 * density).toInt(), y), "the page background under the $scheme scheme")
        assertEquals(surface.toArgb(), bitmap.getPixel((20 * density).toInt(), y), "the fill of the header card under the $scheme scheme")
    }

    @Test
    fun theCardPageUnderTheLightSchemeDrawsTheBackgroundAndTheCardFillOfStyleJson() {
        assertColoursOfTheCardPage(dark = false, background = Color(0xFFF4FAF8), surface = Color(0xFFFFFFFF))
    }

    @Test
    fun theCardPageUnderTheDarkSchemeDrawsTheBackgroundAndTheCardFillOfStyleJson() {
        assertColoursOfTheCardPage(dark = true, background = Color(0xFF0F1514), surface = Color(0xFF18211F))
    }
}
