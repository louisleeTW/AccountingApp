package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.reconciliation.ReconciliationEntry
import com.accountingapp.domain.reconciliation.ReconciliationKey
import com.accountingapp.domain.reconciliation.ReconciliationRepository
import com.accountingapp.domain.reconciliation.ReconciliationService
import com.accountingapp.domain.reconciliation.ReconciliationStatus
import com.accountingapp.domain.reconciliation.ReconciliationWorld
import com.accountingapp.domain.reconciliation.RollbackAtomicWrite
import com.accountingapp.domain.reconciliation.day
import com.accountingapp.domain.reconciliation.month
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A status store whose reads and writes can be told to fail with the given throwable, and then to work again. */
private class FlakyReconciliationEntries(private val inner: ReconciliationRepository) : ReconciliationRepository {
    var readFailure: Throwable? = null
    var saveFailure: Throwable? = null

    /** Set after the next save: from then on only the read of a month fails, as the read of the page after a write would. */
    var failMonthReadsAfterSave: Throwable? = null
    private var monthReadFailure: Throwable? = null

    override fun get(key: ReconciliationKey): ReconciliationEntry? {
        readFailure?.let { throw it }
        return inner.get(key)
    }

    override fun getAll(): List<ReconciliationEntry> {
        readFailure?.let { throw it }
        return inner.getAll()
    }

    override fun getOfMonth(month: YearMonth): List<ReconciliationEntry> {
        readFailure?.let { throw it }
        monthReadFailure?.let { throw it }
        return inner.getOfMonth(month)
    }

    override fun save(entry: ReconciliationEntry) {
        saveFailure?.let { throw it }
        inner.save(entry)
        monthReadFailure = failMonthReadsAfterSave
    }

    fun repairReads() {
        readFailure = null
        failMonthReadsAfterSave = null
        monthReadFailure = null
    }
}

private val QUERY_FAILED_TEXT = "查詢失敗，請重新操作。"

/** The nine records of the example of 每月對帳.md 計算範例 (month 2026/10, today 2026/11/05). */
private class ReconciliationPageExample(val bank: Account, val yushan: Card, val cathay: Card)

/**
 * The page logic on the in-memory services of subtask 29. "Today" is 2026/11/05, as in the example of the specification, unless the
 * test names another day.
 */
private class ReconciliationPageWorld(today: CalendarDate = day(2026, 11, 5)) {
    val world = ReconciliationWorld(today)
    val entries = FlakyReconciliationEntries(world.entryRepo)
    private val service = ReconciliationService(
        repository = entries,
        accounts = world.accountRepo,
        cards = world.cardRepo,
        categories = world.categoryRepo,
        transactionRecords = world.transactionRepo,
        payments = world.paymentRepo,
        pointsRecords = world.pointsRepo,
        transactions = world.transactions,
        atomic = RollbackAtomicWrite(world.transactionRepo, world.paymentRepo, world.entryStore),
    )
    val page = ReconciliationPageModel(service) { world.today }
    val october = month(2026, 10)

    /** 活存 (initial 10,000), 玉山卡 (closing day 15), 國泰卡 (no closing day, initial unpaid 1,000), and the nine records. */
    fun example(): ReconciliationPageExample {
        val bank = world.current("活存", 10_000)
        val yushan = world.card(bank, "玉山卡", closingDay = 15, initialUnpaid = 0)
        val cathay = world.card(bank, "國泰卡", closingDay = null, initialUnpaid = 1_000)
        world.income(bank, 3_000, day(2026, 9, 20))
        world.expense(bank, 500, day(2026, 10, 5))
        world.cardExpense(yushan, 2_000, day(2026, 9, 20))
        world.cardExpense(yushan, 1_200, day(2026, 10, 12))
        world.cardExpense(yushan, 400, day(2026, 10, 16))
        world.pay(yushan, 800, day(2026, 10, 20), bank)
        world.cardExpense(cathay, 500, day(2026, 10, 8))
        world.cardRefund(cathay, 200, day(2026, 10, 25))
        world.expense(bank, 300, day(2026, 11, 2))
        return ReconciliationPageExample(bank, yushan, cathay)
    }

    /** The user enters the page and the read ends. */
    fun enter(): ReconciliationPageState {
        page.open()
        return page.load()
    }

    val state: ReconciliationPageState get() = page.state

    fun row(name: String): ReconciliationRowItem = page.state.rows.single { it.name == name }

    fun names(): List<String> = page.state.rows.map { it.name }

    fun failTheNextWrites() {
        entries.saveFailure = IllegalStateException("write failed")
    }

    fun repairTheWrites() {
        entries.saveFailure = null
    }
}

class ReconciliationPageModelTest {
    // ================= the month switcher (篩選) =================

    @Test
    fun onTheFifthOfNovember2026ThePageOpensOnOctober2026() {
        val w = ReconciliationPageWorld()
        w.example()

        val state = w.enter()

        assertEquals(month(2026, 10), state.month)
        assertEquals("2026/10", state.monthText)
    }

    @Test
    fun theDefaultMonthOfJanuaryIsDecemberOfTheYearBefore() {
        val w = ReconciliationPageWorld(day(2027, 1, 10))

        assertEquals(month(2026, 12), w.enter().month)
        assertEquals("2026/12", w.state.monthText)
    }

    @Test
    fun theMonthTextHasTwoDigitsForTheMonth() {
        val w = ReconciliationPageWorld(day(2026, 10, 20))

        assertEquals("2026/09", w.enter().monthText)
    }

    @Test
    fun nextMonthIsDisabledOnTheCurrentMonthWithNoHintAndEnabledBefore() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        val enabledBefore = w.state.nextMonthEnabled
        val titleBefore = w.state.nextMonthTitle

        w.page.tapNextMonth()
        w.page.load()

        assertTrue(enabledBefore)
        assertEquals("下個月", titleBefore)
        assertEquals(month(2026, 11), w.state.month)
        assertEquals("2026/11", w.state.monthText)
        assertFalse(w.state.nextMonthEnabled)
        assertNull(w.state.nextMonthTitle)
    }

    @Test
    fun theTitleOfThePreviousMonthIsAlwaysThere() {
        val w = ReconciliationPageWorld()
        w.enter()
        val titleBefore = w.state.previousMonthTitle

        w.page.tapNextMonth()
        w.page.load()

        assertEquals("上個月", titleBefore)
        assertEquals("上個月", w.state.previousMonthTitle)
    }

    @Test
    fun aTapOnTheDisabledNextMonthStartsNothing() {
        val w = ReconciliationPageWorld()
        w.enter()
        w.page.tapNextMonth()
        w.page.load()
        val before = w.state

        val after = w.page.tapNextMonth()

        assertEquals(before, after)
        assertFalse(w.page.needsLoad)
        assertEquals(month(2026, 11), w.state.month)
    }

    @Test
    fun anEarlierMonthCanBeChosenWithoutLimitAndShowsTheObjectsWithTheirInitialAmounts() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        repeat(70) {
            w.page.tapPreviousMonth()
            w.page.load()
        }

        assertEquals(month(2020, 12), w.state.month)
        assertEquals("2020/12", w.state.monthText)
        assertEquals(listOf("活存", "國泰卡", "玉山卡"), w.names())
        assertEquals(listOf("NT$ 10,000", "NT$ 1,000", "NT$ 0"), w.state.rows.map { it.bookAmountText })
        assertTrue(w.state.nextMonthEnabled)
    }

    @Test
    fun theMonthSwitchShowsTheLoadingStateWithNoRowsUntilTheReadEnds() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        val switching = w.page.tapPreviousMonth()
        val needsLoadWhileSwitching = w.page.needsLoad
        val loaded = w.page.load()

        assertTrue(switching.loading)
        assertEquals(month(2026, 9), switching.month)
        assertEquals(emptyList(), switching.rows)
        assertNull(switching.emptyText)
        assertTrue(needsLoadWhileSwitching)
        assertFalse(loaded.loading)
        assertEquals(3, loaded.rows.size)
        assertFalse(w.page.needsLoad)
    }

    @Test
    fun everyEntryOfThePageGoesBackToTheDefaultMonth() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.page.tapPreviousMonth()
        w.page.load()
        w.page.tapPreviousMonth()
        w.page.load()
        val monthBeforeLeaving = w.state.month

        w.page.tapBack()
        val entered = w.page.open()
        val loaded = w.page.load()

        assertEquals(month(2026, 8), monthBeforeLeaving)
        assertEquals(month(2026, 10), entered.month)
        assertTrue(entered.loading)
        assertEquals(month(2026, 10), loaded.month)
    }

    @Test
    fun theDefaultMonthFollowsTheDateOfTodayAtEachEntry() {
        val w = ReconciliationPageWorld()
        w.enter()
        val firstEntryMonth = w.state.month

        w.world.today = day(2026, 12, 1)
        w.page.open()
        w.page.load()

        assertEquals(month(2026, 10), firstEntryMonth)
        assertEquals(month(2026, 11), w.state.month)
    }

    @Test
    fun theLastMonthCanBeChosenOnTheNextDayOfTheMonthEnd() {
        val w = ReconciliationPageWorld(day(2026, 12, 31))
        w.enter()
        val monthBefore = w.state.month
        val enabledBefore = w.state.nextMonthEnabled

        w.page.tapNextMonth()
        w.page.load()

        assertEquals(month(2026, 11), monthBefore)
        assertTrue(enabledBefore)
        assertEquals(month(2026, 12), w.state.month)
        assertFalse(w.state.nextMonthEnabled)
    }

    @Test
    fun theTitleOfTheBackArrowIsBack() {
        assertEquals("返回", ReconciliationPageTexts.BACK_TITLE)
    }

    @Test
    fun theTapOnTheBackArrowLeavesWhileThePageLoads() {
        val w = ReconciliationPageWorld()
        w.example()
        w.page.open()

        val leaves = w.page.tapBack()

        assertTrue(leaves)
    }

    @Test
    fun theTapOnTheBackArrowLeavesAfterThePageLoaded() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        val leaves = w.page.tapBack()

        assertTrue(leaves)
    }

    @Test
    fun theTapOnTheBackArrowLeavesWhileTheInputDialogIsOpen() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.page.tapEdit(w.row("活存").key)
        val dialogBefore = w.state.inputDialog

        val leaves = w.page.tapBack()

        assertNotNull(dialogBefore)
        assertTrue(leaves)
    }

    @Test
    fun theTapOnTheBackArrowLeavesWhileTheCancelWriteRuns() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.enter()
        w.page.tapUndo(w.row("活存").key)
        w.page.beginUndo()

        val leaves = w.page.tapBack()

        assertTrue(leaves)
    }

    @Test
    fun aTapOnTheMonthSwitchStartsNothingWhileThePageLoads() {
        val w = ReconciliationPageWorld()
        w.example()
        w.page.open()
        val loading = w.state

        w.page.tapPreviousMonth()
        val afterPrevious = w.state
        w.page.tapNextMonth()
        val afterNext = w.state

        assertEquals(loading, afterPrevious)
        assertEquals(loading, afterNext)
    }

    @Test
    fun aTapOnTheMonthSwitchStartsNothingWhileADialogIsOpen() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.page.tapEdit(w.row("活存").key)
        val withDialog = w.state

        w.page.tapPreviousMonth()
        w.page.tapNextMonth()

        assertEquals(withDialog, w.state)
        assertFalse(w.page.needsLoad)
    }

    // ================= the first open =================

    @Test
    fun theFirstOpenShowsLoadingUntilTheReadThenTheRows() {
        val w = ReconciliationPageWorld()
        w.example()

        val opened = w.page.open()
        val needsLoadWhileOpening = w.page.needsLoad
        val acceptsTapsWhileOpening = w.page.acceptsTaps
        val loaded = w.page.load()

        assertTrue(opened.loading)
        assertEquals(emptyList(), opened.rows)
        assertNull(opened.emptyText)
        assertNull(opened.message)
        assertNull(opened.inputDialog)
        assertNull(opened.adjustmentDialog)
        assertNull(opened.cancelDialog)
        assertTrue(needsLoadWhileOpening)
        assertFalse(acceptsTapsWhileOpening)
        assertFalse(loaded.loading)
        assertEquals(listOf("活存", "國泰卡", "玉山卡"), loaded.rows.map { it.name })
        assertNull(loaded.emptyText)
        assertTrue(w.page.acceptsTaps)
    }

    @Test
    fun aLoadThatNoOpenWaitsForReadsNothing() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.world.expense(w.world.accountRepo.getAll().single { it.name == "活存" }, 1, day(2026, 10, 3))

        val unchanged = w.page.load()

        assertEquals("NT$ 11,700", unchanged.rows.first { it.name == "活存" }.bookAmountText)
    }

    // ================= the rows (資料表格) =================

    @Test
    fun theRowsOfTheExampleShowTheTextsOfEachColumnBeforeAnyActualAmount() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        val bank = w.row("活存")
        val yushan = w.row("玉山卡")
        val cathay = w.row("國泰卡")

        assertEquals("帳戶", bank.kindText)
        assertEquals("信用卡", yushan.kindText)
        assertEquals("信用卡", cathay.kindText)
        assertEquals("2026/10/31", bank.compareDateText)
        assertEquals("2026/10/15", yushan.compareDateText)
        assertEquals("2026/10/31", cathay.compareDateText)
        assertEquals("NT$ 11,700", bank.bookAmountText)
        assertEquals("NT$ 3,200", yushan.bookAmountText)
        assertEquals("NT$ 1,300", cathay.bookAmountText)
        assertEquals(listOf("-", "-", "-"), listOf(bank, yushan, cathay).map { it.actualAmountText })
        assertEquals(listOf("-", "-", "-"), listOf(bank, yushan, cathay).map { it.differenceText })
        assertEquals(listOf("未對帳", "未對帳", "未對帳"), listOf(bank, yushan, cathay).map { it.statusText })
        assertEquals(listOf("-", "-", "-"), listOf(bank, yushan, cathay).map { it.reconcileDateText })
    }

    @Test
    fun theFullNameIsTheTooltipOfTheNameColumn() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("玉山銀行活存帳戶（薪轉專用戶含…）", 0)

        w.enter()

        assertEquals(bank.name, w.row(bank.name).name)
        assertEquals(bank.name, w.row(bank.name).nameTooltip)
    }

    @Test
    fun anActualAmountAndItsDifferenceShowWithTheSignOfTheDifference() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.world.saveActual(ex.bank, w.october, 11_600)

        w.enter()

        assertEquals("NT$ 3,300", w.row("玉山卡").actualAmountText)
        assertEquals("NT$ 100", w.row("玉山卡").differenceText)
        assertEquals("NT$ 11,600", w.row("活存").actualAmountText)
        assertEquals("-NT$ 100", w.row("活存").differenceText)
    }

    @Test
    fun aDifferenceOfZeroShowsNtZeroAndAnAbsentActualAmountShowsADash() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)

        w.enter()

        assertEquals("NT$ 1,300", w.row("國泰卡").actualAmountText)
        assertEquals("NT$ 0", w.row("國泰卡").differenceText)
        assertEquals("-", w.row("活存").actualAmountText)
        assertEquals("-", w.row("活存").differenceText)
    }

    @Test
    fun aUsdAccountRowShowsMinusUsd12ForANegativeDifference() {
        val w = ReconciliationPageWorld()
        val usd = w.world.usd("美元活存帳戶", 123_456)
        w.world.saveActual(usd, w.october, 122_256)

        w.enter()

        val row = w.row("美元活存帳戶")
        assertEquals("USD 1,234.56", row.bookAmountText)
        assertEquals("USD 1,222.56", row.actualAmountText)
        assertEquals("-USD 12.00", row.differenceText)
    }

    @Test
    fun aJpyAccountShowsNoDecimalsAndAZeroDifference() {
        val w = ReconciliationPageWorld()
        val jpy = w.world.accounts.create(
            "日本旅遊金", AccountType.CASH, 12_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.21"),
        )
        w.world.saveActual(jpy, w.october, 12_000)

        w.enter()

        val row = w.row("日本旅遊金")
        assertEquals("JPY 12,000", row.bookAmountText)
        assertEquals("JPY 12,000", row.actualAmountText)
        assertEquals("JPY 0", row.differenceText)
    }

    @Test
    fun aCardAmountBelowZeroIsAnOverpaymentWithTheMinusSignBeforeNt() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 10_000)
        val card = w.world.card(bank, "玉山卡", closingDay = 15)
        w.world.pay(card, 1_200, day(2026, 10, 3), bank)
        w.world.saveActual(card, w.october, -1_000)

        w.enter()

        val row = w.row("玉山卡")
        assertEquals("-NT$ 1,200", row.bookAmountText)
        assertEquals("-NT$ 1,000", row.actualAmountText)
        assertEquals("NT$ 200", row.differenceText)
    }

    @Test
    fun theReconcileDateShowsAfterAReconcileAndStaysAfterTheMonthIsNotReconciledAgain() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        val statusAfterReconcile = w.row("國泰卡").statusText
        val dateAfterReconcile = w.row("國泰卡").reconcileDateText

        w.world.cancel(w.world.target(ex.cathay), w.october)
        w.enter()

        assertEquals("已對帳", statusAfterReconcile)
        assertEquals("2026/11/05", dateAfterReconcile)
        assertEquals("未對帳", w.row("國泰卡").statusText)
        assertEquals("2026/11/05", w.row("國泰卡").reconcileDateText)
        assertFalse(w.row("國泰卡").reconciled)
    }

    @Test
    fun theRowsListTheAccountsFirstAndThenTheCardsEachByNameWithoutLetterCase() {
        val w = ReconciliationPageWorld()
        val z = w.world.current("b 帳戶", 0)
        w.world.current("A 帳戶", 0)
        w.world.card(z, "a 卡", closingDay = null)
        w.world.card(z, "B 卡", closingDay = 5)

        w.enter()

        assertEquals(listOf("A 帳戶", "b 帳戶", "a 卡", "B 卡"), w.names())
        assertEquals(listOf("帳戶", "帳戶", "信用卡", "信用卡"), w.state.rows.map { it.kindText })
    }

    @Test
    fun aPointsAccountAnArchivedAccountAndAnArchivedCardAreNotListed() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 0)
        val old = w.world.cash("舊現金")
        w.world.points("紅利")
        val card = w.world.card(bank, "玉山卡")
        val oldCard = w.world.card(bank, "舊卡")
        w.world.archive(old)
        w.world.archive(oldCard)

        w.enter()

        assertEquals(listOf("活存", "玉山卡"), w.names())
        assertEquals(card.name, w.row("玉山卡").name)
    }

    @Test
    fun withNoObjectTheTableShowsTheEmptyTextAndNoRow() {
        val w = ReconciliationPageWorld()
        w.world.points("紅利")

        val state = w.enter()

        assertEquals(emptyList(), state.rows)
        assertEquals("尚無可對帳的帳戶或信用卡", state.emptyText)
        assertFalse(state.loading)
        assertNull(state.message)
    }

    @Test
    fun theEmptyTextIsOnlyShownForAnEmptyTableAndIsGoneWhenRowsExist() {
        val w = ReconciliationPageWorld()
        w.example()

        assertNull(w.enter().emptyText)
    }

    @Test
    fun withNoObjectTheMonthSwitcherStillWorksAndTheEmptyTextStaysWithNoMessage() {
        val w = ReconciliationPageWorld()
        w.world.points("紅利")
        w.enter()

        w.page.tapPreviousMonth()
        val state = w.page.load()

        assertEquals(month(2026, 9), state.month)
        assertEquals("2026/09", state.monthText)
        assertEquals(emptyList(), state.rows)
        assertEquals("尚無可對帳的帳戶或信用卡", state.emptyText)
        assertFalse(state.loading)
        assertNull(state.message)
    }

    // ================= the warning style and the large difference =================

    @Test
    fun aReconciledObjectWhoseDifferenceIsNotZeroShowsTheWarningStyle() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.world.accountRepo.save(w.world.accountRepo.get(ex.bank.id)!!.copy(initialBalance = 10_050))

        w.enter()

        val row = w.row("活存")
        assertEquals("已對帳", row.statusText)
        assertEquals("-NT$ 50", row.differenceText)
        assertTrue(row.differenceWarning)
    }

    @Test
    fun aReconciledObjectWithNoDifferenceAndAnUnreconciledOneShowNoWarningStyle() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.world.saveActual(ex.bank, w.october, 11_600)

        w.enter()

        assertEquals("NT$ 0", w.row("國泰卡").differenceText)
        assertFalse(w.row("國泰卡").differenceWarning)
        assertEquals("-NT$ 100", w.row("活存").differenceText)
        assertFalse(w.row("活存").differenceWarning)
        assertFalse(w.row("玉山卡").differenceWarning)
    }

    @Test
    fun aDifferenceOf1000000000OfAnUnreconciledCardShowsTheHintAndNoAdjustmentAction() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 10_000)
        val card = w.world.card(bank, "國泰卡", closingDay = null)
        w.world.pay(card, 1, day(2026, 10, 3), bank)
        w.world.saveActual(card, w.october, 999_999_999)

        w.enter()

        val row = w.row("國泰卡")
        assertEquals("NT$ 1,000,000,000", row.differenceText)
        assertEquals("差額過大，請以一般紀錄分次調整。", row.differenceHint)
        assertEquals(listOf(ReconciliationAction.EDIT), row.actions)
        assertFalse(row.differenceWarning)
    }

    @Test
    fun aNegativeDifferenceOfMinus1000000000ShowsTheHintToo() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 10_000)
        val card = w.world.card(bank, "國泰卡", closingDay = null, initialUnpaid = 1)
        w.world.saveActual(card, w.october, -999_999_999)

        w.enter()

        val row = w.row("國泰卡")
        assertEquals("-NT$ 1,000,000,000", row.differenceText)
        assertEquals("差額過大，請以一般紀錄分次調整。", row.differenceHint)
        assertEquals(listOf(ReconciliationAction.EDIT), row.actions)
    }

    @Test
    fun aDifferenceOf999999999ShowsNoHintAndTheAdjustmentAction() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 10_000)
        val card = w.world.card(bank, "國泰卡", closingDay = null)
        w.world.saveActual(card, w.october, 999_999_999)

        w.enter()

        val row = w.row("國泰卡")
        assertEquals("NT$ 999,999,999", row.differenceText)
        assertNull(row.differenceHint)
        assertEquals(listOf(ReconciliationAction.EDIT, ReconciliationAction.CREATE_ADJUSTMENT), row.actions)
    }

    @Test
    fun aReconciledObjectWithAHugeDifferenceShowsNoHintBecauseOnlyAnUnreconciledOneDoes() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 999_999_999)
        w.world.saveActual(bank, w.october, 999_999_999)
        w.world.accountRepo.save(w.world.accountRepo.get(bank.id)!!.copy(initialBalance = -999_999_999))

        w.enter()

        val row = w.row("活存")
        assertEquals("已對帳", row.statusText)
        assertEquals("NT$ 1,999,999,998", row.differenceText)
        assertNull(row.differenceHint)
        assertTrue(row.differenceWarning)
        assertEquals(listOf(ReconciliationAction.UNDO), row.actions)
    }

    // ================= the actions by the state of the load =================

    @Test
    fun anUnreconciledObjectWithNoActualAmountHasOnlyTheEditAction() {
        val w = ReconciliationPageWorld()
        w.example()

        w.enter()

        assertEquals(listOf(ReconciliationAction.EDIT), w.row("活存").actions)
    }

    @Test
    fun anUnreconciledObjectWithAnActualAmountAndDifferenceZeroHasOnlyTheEditAction() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        // The actual amount of 玉山卡 equals the book amount; a record after the comparison date returns the month to unreconciled.
        w.world.saveActual(ex.yushan, w.october, 3_200)
        w.world.cardExpense(ex.yushan, 10, day(2026, 10, 18))

        w.enter()

        val row = w.row("玉山卡")
        assertEquals("未對帳", row.statusText)
        assertEquals("NT$ 0", row.differenceText)
        assertEquals(listOf(ReconciliationAction.EDIT), row.actions)
    }

    @Test
    fun anUnreconciledObjectWithADifferenceHasTheEditActionAndTheAdjustmentButton() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)

        w.enter()

        assertEquals(listOf(ReconciliationAction.EDIT, ReconciliationAction.CREATE_ADJUSTMENT), w.row("玉山卡").actions)
    }

    @Test
    fun aReconciledObjectHasOnlyTheUndoAction() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)

        w.enter()

        assertEquals(listOf(ReconciliationAction.UNDO), w.row("國泰卡").actions)
    }

    @Test
    fun theActionsAreJudgedAtTheLoadAndNotChangedByARecordChangeBeforeTheNextLoad() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()

        w.world.cardExpense(ex.cathay, 10, day(2026, 10, 9))

        assertEquals(listOf(ReconciliationAction.UNDO), w.row("國泰卡").actions)
        assertEquals("已對帳", w.row("國泰卡").statusText)
    }

    @Test
    fun theLabelsOfTheActionsAreTheTitlesOfTheIconsAndTheTextOfTheButton() {
        assertEquals("輸入實際金額", ReconciliationAction.EDIT.label)
        assertTrue(ReconciliationAction.EDIT.isIcon)
        assertEquals("取消對帳", ReconciliationAction.UNDO.label)
        assertTrue(ReconciliationAction.UNDO.isIcon)
        assertEquals("建立調整紀錄", ReconciliationAction.CREATE_ADJUSTMENT.label)
        assertFalse(ReconciliationAction.CREATE_ADJUSTMENT.isIcon)
    }

    // ================= 情境: load and month switch =================

    @Test
    fun aSuccessfulLoadWithObjectsShowsThemAndNoMessage() {
        val w = ReconciliationPageWorld()
        w.example()

        val state = w.enter()

        assertEquals(3, state.rows.size)
        assertNull(state.message)
        assertFalse(state.loading)
    }

    @Test
    fun aFailedFirstLoadShowsNoRowAnErrorAndKeepsTheDefaultMonth() {
        val w = ReconciliationPageWorld()
        w.example()
        w.entries.readFailure = IllegalStateException("read failed")

        val state = w.enter()

        assertEquals(emptyList(), state.rows)
        assertNull(state.emptyText)
        assertFalse(state.loading)
        assertEquals(month(2026, 10), state.month)
        val message = assertNotNull(state.message)
        assertEquals(QUERY_FAILED_TEXT, message.text)
        assertTrue(message.isError)
    }

    @Test
    fun afterAFailedFirstLoadASwitchAwayAndBackLoadsAgain() {
        val w = ReconciliationPageWorld()
        w.example()
        w.entries.readFailure = IllegalStateException("read failed")
        w.enter()
        w.entries.readFailure = null

        w.page.tapPreviousMonth()
        w.page.load()
        val awayMonth = w.state.month
        w.page.tapNextMonth()
        w.page.load()

        assertEquals(month(2026, 9), awayMonth)
        assertEquals(month(2026, 10), w.state.month)
        assertEquals(3, w.state.rows.size)
        assertNull(w.state.message)
    }

    @Test
    fun aFailedFirstLoadThenAFailedSwitchKeepsTheDefaultMonth() {
        val w = ReconciliationPageWorld()
        w.example()
        w.entries.readFailure = IllegalStateException("read failed")
        w.enter()

        w.page.tapPreviousMonth()
        w.page.load()

        assertEquals(month(2026, 10), w.state.month)
        assertEquals(emptyList(), w.state.rows)
        assertEquals(QUERY_FAILED_TEXT, w.state.message?.text)
    }

    @Test
    fun aFailedFirstLoadOfALaterVisitShowsNoRowEvenIfAnEarlierVisitLoaded() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        val rowCountOfTheFirstVisit = w.state.rows.size

        w.page.tapBack()
        w.entries.readFailure = IllegalStateException("read failed")
        val state = w.enter()

        assertEquals(3, rowCountOfTheFirstVisit)
        assertEquals(emptyList(), state.rows)
        assertEquals(QUERY_FAILED_TEXT, state.message?.text)
    }

    @Test
    fun thePageOpenedAgainAfterAFailedFirstLoadShowsTheDefaultMonthWithItsRowsAndNoMessage() {
        val w = ReconciliationPageWorld()
        w.example()
        w.entries.readFailure = IllegalStateException("read failed")
        w.enter()
        w.entries.readFailure = null
        w.page.tapBack()

        val state = w.enter()

        assertEquals(month(2026, 10), state.month)
        assertEquals("2026/10", state.monthText)
        assertEquals(listOf("活存", "國泰卡", "玉山卡"), w.names())
        assertNull(state.emptyText)
        assertFalse(state.loading)
        assertNull(state.message)
    }

    @Test
    fun aFailedSwitchKeepsThePreviousContentAndGoesBackToThePreviousMonth() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        val before = w.state.rows
        w.entries.readFailure = IllegalStateException("read failed")

        w.page.tapPreviousMonth()
        val state = w.page.load()

        assertEquals(month(2026, 10), state.month)
        assertEquals("2026/10", state.monthText)
        assertEquals(before, state.rows)
        assertFalse(state.loading)
        assertEquals(QUERY_FAILED_TEXT, state.message?.text)
        assertTrue(state.message?.isError == true)
    }

    @Test
    fun aFailedSwitchAfterALoadWithNoObjectKeepsTheEmptyText() {
        val w = ReconciliationPageWorld()
        w.enter()
        val emptyTextBefore = w.state.emptyText
        w.entries.readFailure = IllegalStateException("read failed")

        w.page.tapPreviousMonth()
        val state = w.page.load()

        assertEquals("尚無可對帳的帳戶或信用卡", emptyTextBefore)
        assertEquals("尚無可對帳的帳戶或信用卡", state.emptyText)
        assertEquals(month(2026, 10), state.month)
        assertEquals(QUERY_FAILED_TEXT, state.message?.text)
    }

    @Test
    fun afterAFailedSwitchTheMonthCanBeSwitchedAgainToTryAgain() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.entries.readFailure = IllegalStateException("read failed")
        w.page.tapPreviousMonth()
        w.page.load()
        w.entries.readFailure = null

        w.page.tapPreviousMonth()
        val state = w.page.load()

        assertEquals(month(2026, 9), state.month)
        assertEquals(3, state.rows.size)
        assertNull(state.message)
    }

    @Test
    fun theMonthAfterAFailedSwitchIsTheLastMonthThatLoadedAndNotTheOneBeforeIt() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.page.tapPreviousMonth()
        w.page.load()
        w.entries.readFailure = IllegalStateException("read failed")

        w.page.tapPreviousMonth()
        val state = w.page.load()

        assertEquals(month(2026, 9), state.month)
    }

    @Test
    fun theSameFailureTextShowsAgainWithANewSerial() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.entries.readFailure = IllegalStateException("read failed")
        w.page.tapPreviousMonth()
        val first = w.page.load().message
        w.page.tapPreviousMonth()
        val second = w.page.load().message

        assertEquals(first?.text, second?.text)
        assertTrue(second!!.serial > first!!.serial)
    }

    @Test
    fun aCancelledLoadIsNotShownAsAFailure() {
        val w = ReconciliationPageWorld()
        w.example()
        w.entries.readFailure = CancellationException("left the page")
        w.page.open()

        assertFailsWith<CancellationException> { w.page.load() }
    }

    @Test
    fun aMessageOfAnEarlierLoadIsGoneAfterTheNextSuccessfulLoad() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.entries.readFailure = IllegalStateException("read failed")
        w.page.tapPreviousMonth()
        w.page.load()
        w.entries.readFailure = null

        w.page.tapPreviousMonth()
        w.page.load()

        assertNull(w.state.message)
    }

    // ================= 情境: edit icon =================

    @Test
    fun theEditOfAnActiveAccountOpensTheInputDialogForTheRowAndTheMonth() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("活存").key)

        val dialog = assertNotNull(w.state.inputDialog)
        assertEquals("輸入實際金額", dialog.title)
        assertEquals("活存（2026/10）", dialog.objectLine)
        assertEquals("NT$ 11,700（比對日 2026/10/31）", dialog.bookLine)
        assertNull(w.state.message)
    }

    @Test
    fun theEditOfAnActiveCardOpensTheInputDialogForTheRowAndTheMonth() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("玉山卡").key)

        val dialog = assertNotNull(w.state.inputDialog)
        assertEquals("玉山卡（2026/10）", dialog.objectLine)
        assertEquals("NT$ 3,200（比對日 2026/10/15）", dialog.bookLine)
    }

    @Test
    fun theInputDialogOfAnEarlierMonthNamesThatMonthAndItsOwnComparisonDate() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.page.tapPreviousMonth()
        w.page.load()

        w.page.tapEdit(w.row("玉山卡").key)

        val dialog = assertNotNull(w.state.inputDialog)
        assertEquals("玉山卡（2026/09）", dialog.objectLine)
        assertEquals("NT$ 0（比對日 2026/09/15）", dialog.bookLine)
    }

    @Test
    fun theEditOfAnArchivedObjectShowsTheErrorAndReloadsThePage() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.world.archive(ex.yushan)

        w.page.tapEdit(w.row("玉山卡").key)

        assertNull(w.state.inputDialog)
        val message = assertNotNull(w.state.message)
        assertEquals("輸入失敗，此對象(玉山卡)已封存。", message.text)
        assertTrue(message.isError)
        assertEquals(listOf("活存", "國泰卡"), w.names())
        assertFalse(w.state.loading)
    }

    @Test
    fun theEditOfAnArchivedAccountNamesTheAccount() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 0)
        w.world.current("現金", 0)
        w.enter()
        w.world.archive(bank)

        w.page.tapEdit(w.row("活存").key)

        assertEquals("輸入失敗，此對象(活存)已封存。", w.state.message?.text)
        assertEquals(listOf("現金"), w.names())
    }

    @Test
    fun aFailedReadAtTheTapOfEditShowsTheQueryFailureAndOpensNoDialog() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.entries.readFailure = IllegalStateException("read failed")

        w.page.tapEdit(w.row("活存").key)

        assertNull(w.state.inputDialog)
        assertEquals(QUERY_FAILED_TEXT, w.state.message?.text)
        assertEquals(3, w.state.rows.size)
    }

    @Test
    fun aTapOnARowThatTheTableDoesNotHoldReloadsThePage() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.world.expense(ex.bank, 1, day(2026, 10, 3))
        val bookAmountBefore = w.row("活存").bookAmountText

        w.page.tapEdit("account-unknown")

        assertEquals("NT$ 11,700", bookAmountBefore)
        assertNull(w.state.inputDialog)
        assertEquals(3, w.state.rows.size)
        assertEquals("NT$ 11,699", w.row("活存").bookAmountText)
        assertNull(w.state.message)
    }

    @Test
    fun aTapOnEditStartsNothingWhileThePageLoads() {
        val w = ReconciliationPageWorld()
        w.example()
        w.page.open()

        w.page.tapEdit("account-x")

        assertNull(w.state.inputDialog)
    }

    @Test
    fun aTapOnEditStartsNothingWhileADialogIsOpen() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.page.tapEdit(w.row("活存").key)
        val open = w.state

        w.page.tapEdit(w.row("國泰卡").key)
        w.page.tapCreateAdjustment(w.row("國泰卡").key)
        w.page.tapUndo(w.row("國泰卡").key)

        assertEquals(open, w.state)
    }

    @Test
    fun aTapStartsNothingWhileTheAdjustmentDialogIsOpen() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.page.tapCreateAdjustment(w.row("玉山卡").key)
        val withAdjustment = w.state
        val acceptsTaps = w.page.acceptsTaps

        w.page.tapEdit(w.row("活存").key)
        w.page.tapUndo(w.row("國泰卡").key)
        w.page.tapPreviousMonth()
        w.page.tapNextMonth()

        assertFalse(acceptsTaps)
        assertEquals(withAdjustment, w.state)
    }

    @Test
    fun aTapStartsNothingWhileTheCancelDialogIsOpen() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.page.tapUndo(w.row("國泰卡").key)
        val withCancel = w.state
        val acceptsTaps = w.page.acceptsTaps

        w.page.tapEdit(w.row("活存").key)
        w.page.tapCreateAdjustment(w.row("玉山卡").key)
        w.page.tapPreviousMonth()
        w.page.tapNextMonth()

        assertFalse(acceptsTaps)
        assertEquals(withCancel, w.state)
    }

    // ================= 情境: 建立調整紀錄 button =================

    @Test
    fun theAdjustmentButtonOfAnArchivedObjectShowsTheErrorAndReloads() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()
        w.world.archive(ex.yushan)

        w.page.tapCreateAdjustment(w.row("玉山卡").key)

        assertNull(w.state.adjustmentDialog)
        assertEquals("建立失敗，此對象(玉山卡)已封存。", w.state.message?.text)
        assertTrue(w.state.message?.isError == true)
        assertEquals(listOf("活存", "國泰卡"), w.names())
    }

    @Test
    fun theAdjustmentButtonOfAMonthWhoseDifferenceIsNowZeroShowsTheNoDifferenceError() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()
        w.world.cardExpense(ex.yushan, 100, day(2026, 10, 14))

        w.page.tapCreateAdjustment(w.row("玉山卡").key)

        assertNull(w.state.adjustmentDialog)
        assertEquals("建立失敗，此對象(玉山卡)已沒有差額。", w.state.message?.text)
        assertTrue(w.state.message?.isError == true)
        assertEquals("NT$ 0", w.row("玉山卡").differenceText)
    }

    @Test
    fun theAdjustmentButtonOfAMonthWithNoActualAmountShowsTheNoDifferenceError() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapCreateAdjustment(w.row("活存").key)

        assertNull(w.state.adjustmentDialog)
        assertEquals("建立失敗，此對象(活存)已沒有差額。", w.state.message?.text)
    }

    @Test
    fun anArchivedObjectWithNoActualAmountGetsTheArchivedErrorFirst() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.world.archive(ex.cathay)

        w.page.tapCreateAdjustment(w.row("國泰卡").key)

        assertEquals("建立失敗，此對象(國泰卡)已封存。", w.state.message?.text)
    }

    @Test
    fun theAdjustmentButtonOfAMonthWithADifferenceOpensTheDialogWithThatDifference() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()

        w.page.tapCreateAdjustment(w.row("玉山卡").key)

        val dialog = assertNotNull(w.state.adjustmentDialog)
        assertEquals(100L, dialog.expectedDifference)
        assertNull(w.state.message)
    }

    @Test
    fun aFailedReadAtTheTapOfTheAdjustmentButtonShowsTheQueryFailure() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()
        w.entries.readFailure = IllegalStateException("read failed")

        w.page.tapCreateAdjustment(w.row("玉山卡").key)

        assertNull(w.state.adjustmentDialog)
        assertEquals(QUERY_FAILED_TEXT, w.state.message?.text)
    }

    // ================= 情境: undo icon =================

    @Test
    fun theUndoOfAnArchivedObjectShowsTheErrorAndReloads() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.world.archive(ex.cathay)

        w.page.tapUndo(w.row("國泰卡").key)

        assertNull(w.state.cancelDialog)
        assertEquals("取消對帳失敗，此對象(國泰卡)已封存。", w.state.message?.text)
        assertTrue(w.state.message?.isError == true)
        assertEquals(listOf("活存", "玉山卡"), w.names())
    }

    @Test
    fun theUndoOfAMonthThatIsNotReconciledShowsTheNotReconciledError() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.world.cardExpense(ex.cathay, 10, day(2026, 10, 9))

        w.page.tapUndo(w.row("國泰卡").key)

        assertNull(w.state.cancelDialog)
        assertEquals("取消對帳失敗，此對象(國泰卡)已是未對帳。", w.state.message?.text)
        assertTrue(w.state.message?.isError == true)
        assertEquals("未對帳", w.row("國泰卡").statusText)
    }

    @Test
    fun anArchivedObjectThatIsNotReconciledGetsTheArchivedErrorFirst() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.world.archive(ex.cathay)

        w.page.tapUndo(w.row("國泰卡").key)

        assertEquals("取消對帳失敗，此對象(國泰卡)已封存。", w.state.message?.text)
    }

    @Test
    fun theUndoOfAReconciledMonthOpensTheCancelDialog() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()

        w.page.tapUndo(w.row("國泰卡").key)

        assertNotNull(w.state.cancelDialog)
        assertNull(w.state.message)
    }

    @Test
    fun aFailedReadAtTheTapOfUndoShowsTheQueryFailure() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.entries.readFailure = IllegalStateException("read failed")

        w.page.tapUndo(w.row("國泰卡").key)

        assertNull(w.state.cancelDialog)
        assertEquals(QUERY_FAILED_TEXT, w.state.message?.text)
    }

    // ================= the input dialog =================

    @Test
    fun theFieldLabelOfAnAccountIsTheMonthEndActualBalance() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("活存").key)

        assertEquals("月底實際餘額", w.state.inputDialog?.fieldLabel)
    }

    @Test
    fun theFieldLabelOfACardWithAClosingDayIsTheStatementAmount() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("玉山卡").key)

        assertEquals("帳單金額", w.state.inputDialog?.fieldLabel)
    }

    @Test
    fun theFieldLabelOfACardWithoutAClosingDayIsTheMonthEndUnpaidAmount() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("國泰卡").key)

        assertEquals("月底未繳金額", w.state.inputDialog?.fieldLabel)
    }

    @Test
    fun theFieldHasThePlaceholderAndTheButtonsHaveTheirLabels() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("活存").key)

        val dialog = assertNotNull(w.state.inputDialog)
        assertEquals("請輸入實際金額", dialog.placeholder)
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("儲存", dialog.saveLabel)
    }

    @Test
    fun withNoSavedActualAmountTheFieldIsEmptyAndSaveIsDisabledWithNoMessage() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("活存").key)

        val dialog = assertNotNull(w.state.inputDialog)
        assertEquals("", dialog.amountText)
        assertNull(dialog.error)
        assertFalse(dialog.canSave)
        assertEquals(SaveButtonLook.DISABLED, dialog.saveLook)
        assertFalse(dialog.saving)
        assertNull(dialog.message)
    }

    @Test
    fun theFieldStartsWithTheSavedActualAmountAndSaveIsEnabled() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()

        w.page.tapEdit(w.row("活存").key)

        val dialog = assertNotNull(w.state.inputDialog)
        assertEquals("11600", dialog.amountText)
        assertTrue(dialog.canSave)
        assertEquals(SaveButtonLook.ENABLED, dialog.saveLook)
    }

    @Test
    fun theSavedActualAmountOfAForeignAccountAndANegativeOneShowWithTheirDecimals() {
        val w = ReconciliationPageWorld()
        val usd = w.world.usd("美元活存帳戶", 123_456)
        val bank = w.world.current("活存", 0)
        val card = w.world.card(bank, "玉山卡", closingDay = 15)
        w.world.saveActual(usd, w.october, 122_256)
        w.world.saveActual(card, w.october, -300)
        w.enter()

        w.page.tapEdit(w.row("美元活存帳戶").key)
        val foreignText = w.state.inputDialog?.amountText
        w.page.dismissInput()
        w.page.tapEdit(w.row("玉山卡").key)
        val negativeText = w.state.inputDialog?.amountText

        assertEquals("1222.56", foreignText)
        assertEquals("-300", negativeText)
    }

    @Test
    fun theInputDialogOfAForeignAccountShowsTheBookAmountInItsCurrency() {
        val w = ReconciliationPageWorld()
        w.world.usd("美元活存帳戶", 123_456)
        w.enter()

        w.page.tapEdit(w.row("美元活存帳戶").key)

        assertEquals("USD 1,234.56（比對日 2026/10/31）", w.state.inputDialog?.bookLine)
        assertEquals("美元活存帳戶（2026/10）", w.state.inputDialog?.objectLine)
    }

    @Test
    fun theUnitOfTheFieldOfATwdAccountIsTwd() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("活存").key)

        assertEquals(Currency.TWD, w.state.inputDialog?.currency)
    }

    @Test
    fun theUnitOfTheFieldOfACardWithAClosingDayIsTwd() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("玉山卡").key)

        assertEquals(Currency.TWD, w.state.inputDialog?.currency)
    }

    @Test
    fun theUnitOfTheFieldOfACardWithoutAClosingDayIsTwd() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("國泰卡").key)

        assertEquals(Currency.TWD, w.state.inputDialog?.currency)
    }

    @Test
    fun theUnitOfTheFieldOfAUsdAccountIsUsd() {
        val w = ReconciliationPageWorld()
        w.world.usd("美元A", 47_500)
        w.enter()

        w.page.tapEdit(w.row("美元A").key)

        assertEquals(Currency.USD, w.state.inputDialog?.currency)
    }

    @Test
    fun theInputDialogOfACardWithoutAClosingDayNamesTheObjectAndTheBookAmountWithTheLastDayOfTheMonth() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.tapEdit(w.row("國泰卡").key)

        val dialog = assertNotNull(w.state.inputDialog)
        assertEquals("國泰卡（2026/10）", dialog.objectLine)
        assertEquals("NT$ 1,300（比對日 2026/10/31）", dialog.bookLine)
    }

    @Test
    fun theSavedActualAmountOfAUsdAccountStartsTheFieldWithItsTrailingZeroAndSaveIsEnabled() {
        val w = ReconciliationPageWorld()
        val usd = w.world.usd("美元A", 47_500)
        w.world.saveActual(usd, w.october, 47_750)
        w.enter()

        w.page.tapEdit(w.row("美元A").key)

        val dialog = assertNotNull(w.state.inputDialog)
        assertEquals("美元A（2026/10）", dialog.objectLine)
        assertEquals("USD 475.00（比對日 2026/10/31）", dialog.bookLine)
        assertEquals("月底實際餘額", dialog.fieldLabel)
        assertEquals("477.50", dialog.amountText)
        assertTrue(dialog.canSave)
    }

    private fun ReconciliationPageWorld.dialogWith(name: String, text: String): ReconciliationInputDialog {
        page.tapEdit(row(name).key)
        page.setActualText(text)
        return assertNotNull(state.inputDialog)
    }

    /** The user types another text into the open input dialog. */
    private fun ReconciliationPageWorld.typed(text: String): ReconciliationInputDialog {
        page.setActualText(text)
        return assertNotNull(state.inputDialog)
    }

    @Test
    fun anAmountBeyondTheRangeOfAnIntegerCurrencyShowsTheIntegerRangeMessage() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        val high = w.dialogWith("玉山卡", "1,000,000,000")
        val low = w.typed("-1000000000")

        assertEquals("金額需介於 -999,999,999 與 999,999,999 之間。", high.error)
        assertFalse(high.canSave)
        assertEquals(SaveButtonLook.DISABLED, high.saveLook)
        assertEquals("金額需介於 -999,999,999 與 999,999,999 之間。", low.error)
        assertFalse(low.canSave)
    }

    @Test
    fun theEdgesOfTheRangeOfAnIntegerCurrencyAreAccepted() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        val high = w.dialogWith("活存", "999,999,999")
        val low = w.typed("-999999999")
        val zero = w.typed("0")

        assertNull(high.error)
        assertTrue(high.canSave)
        assertNull(low.error)
        assertTrue(low.canSave)
        assertTrue(zero.canSave)
    }

    @Test
    fun anAmountBeyondTheRangeOfAnIntegerForeignCurrencyShowsTheIntegerRangeMessage() {
        val w = ReconciliationPageWorld()
        w.world.accounts.create(
            "日本旅遊金", AccountType.CASH, 12_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.21"),
        )
        w.enter()

        val high = w.dialogWith("日本旅遊金", "1,000,000,000")
        val low = w.typed("-1000000000")
        val edge = w.typed("999,999,999")

        assertEquals("金額需介於 -999,999,999 與 999,999,999 之間。", high.error)
        assertFalse(high.canSave)
        assertEquals("金額需介於 -999,999,999 與 999,999,999 之間。", low.error)
        assertFalse(low.canSave)
        assertNull(edge.error)
        assertTrue(edge.canSave)
    }

    @Test
    fun anAmountBeyondTheRangeOfADecimalCurrencyShowsTheDecimalRangeMessage() {
        val w = ReconciliationPageWorld()
        w.world.usd("美元活存帳戶", 123_456)
        w.enter()

        val high = w.dialogWith("美元活存帳戶", "1,000,000,000.00")
        val low = w.typed("-1000000000")

        assertEquals("金額需介於 -999,999,999.99 與 999,999,999.99 之間。", high.error)
        assertFalse(high.canSave)
        assertEquals("金額需介於 -999,999,999.99 與 999,999,999.99 之間。", low.error)
    }

    @Test
    fun theEdgesOfTheRangeOfADecimalCurrencyAreAccepted() {
        val w = ReconciliationPageWorld()
        w.world.usd("美元活存帳戶", 123_456)
        w.enter()

        val high = w.dialogWith("美元活存帳戶", "999,999,999.99")
        val low = w.typed("-999,999,999.99")

        assertNull(high.error)
        assertTrue(high.canSave)
        assertNull(low.error)
        assertTrue(low.canSave)
    }

    @Test
    fun aDecimalInputOfACardShowsTheMustBeIntegerMessage() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        val dialog = w.dialogWith("玉山卡", "3,300.5")

        assertEquals("金額需為整數。", dialog.error)
        assertFalse(dialog.canSave)
    }

    @Test
    fun aDecimalInputOfAnIntegerForeignAccountShowsTheMustBeIntegerMessage() {
        val w = ReconciliationPageWorld()
        w.world.accounts.create(
            "日本旅遊金", AccountType.CASH, 12_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.21"),
        )
        w.enter()

        val dialog = w.dialogWith("日本旅遊金", "12000.5")

        assertEquals("金額需為整數。", dialog.error)
        assertFalse(dialog.canSave)
    }

    @Test
    fun aDecimalInputOfAnIntegerAccountShowsTheMustBeIntegerMessage() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        assertEquals("金額需為整數。", w.dialogWith("活存", "11600.0").error)
    }

    @Test
    fun moreThanTwoDecimalsOfADecimalCurrencyShowsTheAtMostTwoDecimalsMessage() {
        val w = ReconciliationPageWorld()
        w.world.usd("美元活存帳戶", 123_456)
        w.enter()

        val dialog = w.dialogWith("美元活存帳戶", "1,222.567")

        assertEquals("金額至多兩位小數。", dialog.error)
        assertFalse(dialog.canSave)
    }

    @Test
    fun twoDecimalsOfADecimalCurrencyAreAccepted() {
        val w = ReconciliationPageWorld()
        w.world.usd("美元活存帳戶", 123_456)
        w.enter()

        val dialog = w.dialogWith("美元活存帳戶", "1,222.56")

        assertNull(dialog.error)
        assertTrue(dialog.canSave)
    }

    @Test
    fun anEmptyOrBlankFieldShowsNoMessageAndCannotBeSaved() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        val dialog = w.dialogWith("活存", "   ")

        assertNull(dialog.error)
        assertFalse(dialog.canSave)
        assertFalse(w.page.beginSave())
    }

    @Test
    fun theMessageGoesAwayWhenTheTextIsCorrectedAndSaveIsEnabledAgain() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("玉山卡", "3300.5")

        w.page.setActualText("3300")

        assertNull(w.state.inputDialog?.error)
        assertTrue(w.state.inputDialog!!.canSave)
    }

    @Test
    fun theSaveOfATextWithAMessageStartsNothing() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("玉山卡", "1,000,000,000")

        assertFalse(w.page.beginSave())
        assertFalse(w.state.inputDialog!!.saving)
    }

    @Test
    fun dismissClosesTheInputDialogAndTheActualAmountStays() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.dialogWith("活存", "5")

        w.page.dismissInput()

        assertNull(w.state.inputDialog)
        assertEquals(11_600L, w.world.rowOf(ex.bank, w.october).actualAmount)
    }

    // ---- the save and its scenarios ----

    @Test
    fun savingTheBookAmountMakesTheMonthReconciledWithTheTodayDateAndShowsTheReconciledMessage() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("國泰卡", "1300")

        assertTrue(w.page.beginSave())
        w.page.save()

        assertNull(w.state.inputDialog)
        val message = assertNotNull(w.state.message)
        assertEquals("對帳成功，此對象(國泰卡)已對帳。", message.text)
        assertFalse(message.isError)
        assertEquals("已對帳", w.row("國泰卡").statusText)
        assertEquals("2026/11/05", w.row("國泰卡").reconcileDateText)
        assertEquals("NT$ 1,300", w.row("國泰卡").actualAmountText)
        assertEquals(ReconciliationStatus.RECONCILED, w.world.status(ex.cathay, w.october))
        assertFalse(w.state.loading)
    }

    @Test
    fun savingAnotherAmountKeepsTheMonthUnreconciledAndShowsTheSavedMessage() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("活存", "11,600")

        assertTrue(w.page.beginSave())
        w.page.save()

        assertNull(w.state.inputDialog)
        val message = assertNotNull(w.state.message)
        assertEquals("儲存成功，此對象(活存)的實際金額已儲存。", message.text)
        assertFalse(message.isError)
        assertEquals("未對帳", w.row("活存").statusText)
        assertEquals("NT$ 11,600", w.row("活存").actualAmountText)
        assertEquals("-NT$ 100", w.row("活存").differenceText)
        assertEquals("-", w.row("活存").reconcileDateText)
        assertEquals(ReconciliationStatus.UNRECONCILED, w.world.status(ex.bank, w.october))
        assertEquals(listOf(ReconciliationAction.EDIT, ReconciliationAction.CREATE_ADJUSTMENT), w.row("活存").actions)
    }

    @Test
    fun theSavedActualAmountOfAForeignAccountIsStoredInTheSmallestUnit() {
        val w = ReconciliationPageWorld()
        val usd = w.world.usd("美元活存帳戶", 123_456)
        w.enter()
        w.dialogWith("美元活存帳戶", "1,222.56")

        w.page.beginSave()
        w.page.save()

        assertEquals(122_256L, w.world.rowOf(usd, w.october).actualAmount)
        assertEquals("-USD 12.00", w.row("美元活存帳戶").differenceText)
    }

    @Test
    fun theActualAmountIsSavedForTheMonthOfThePageAndNotForTheDefaultMonth() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.page.tapPreviousMonth()
        w.page.load()
        w.dialogWith("活存", "13,000")

        w.page.beginSave()
        w.page.save()

        assertEquals(13_000L, w.world.rowOf(ex.bank, month(2026, 9)).actualAmount)
        assertNull(w.world.rowOf(ex.bank, w.october).actualAmount)
        assertEquals(month(2026, 9), w.state.month)
    }

    @Test
    fun theCurrentMonthTakesAnActualAmountByTheSameRules() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.page.tapNextMonth()
        w.page.load()
        w.dialogWith("活存", "11,400")

        w.page.beginSave()
        w.page.save()

        assertEquals("對帳成功，此對象(活存)已對帳。", w.state.message?.text)
        assertEquals(ReconciliationStatus.RECONCILED, w.world.status(ex.bank, month(2026, 11)))
    }

    @Test
    fun aSaveForAnObjectThatIsArchivedNowClosesTheDialogReloadsAndShowsTheArchivedError() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("國泰卡", "1300")
        w.world.archive(ex.cathay)

        w.page.beginSave()
        w.page.save()

        assertNull(w.state.inputDialog)
        val message = assertNotNull(w.state.message)
        assertEquals("儲存失敗，此對象(國泰卡)已封存。", message.text)
        assertTrue(message.isError)
        assertEquals(listOf("活存", "玉山卡"), w.names())
        assertFalse(w.state.loading)
    }

    @Test
    fun anAccountThatIsArchivedNowIsNamedInTheSaveError() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 100)
        w.world.current("現金", 0)
        w.enter()
        w.dialogWith("活存", "100")
        w.world.archive(bank)

        w.page.beginSave()
        w.page.save()

        assertEquals("儲存失敗，此對象(活存)已封存。", w.state.message?.text)
    }

    @Test
    fun aFailedWriteKeepsTheDialogOpenWithTheInputAndTheMessageAndLiftsTheMask() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        w.failTheNextWrites()

        val began = w.page.beginSave()
        val savingWhileTheWriteRuns = w.state.inputDialog!!.saving
        w.page.save()

        assertTrue(began)
        assertTrue(savingWhileTheWriteRuns)
        val dialog = assertNotNull(w.state.inputDialog)
        assertFalse(dialog.saving)
        assertEquals("11,600", dialog.amountText)
        assertEquals("儲存失敗，請重新操作。", dialog.message?.text)
        assertTrue(dialog.message!!.isError)
        assertTrue(dialog.canSave)
        assertEquals(SaveButtonLook.ENABLED, dialog.saveLook)
        assertEquals("-", w.row("活存").actualAmountText)
    }

    @Test
    fun aRefusalOfTheServiceThatNamesNoRowKeepsTheInputDialogOpenWithTheInput() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 10_000)
        w.enter()
        w.page.tapNextMonth()
        w.page.load()
        w.dialogWith("活存", "11,400")
        w.world.today = day(2026, 10, 20) // the month of the page is now a future month: the service refuses the write

        assertTrue(w.page.beginSave())
        w.page.save()

        val dialog = assertNotNull(w.state.inputDialog)
        assertFalse(dialog.saving)
        assertEquals("11,400", dialog.amountText)
        assertEquals("儲存失敗，請重新操作。", dialog.message?.text)
        assertTrue(dialog.message!!.isError)
        assertNull(w.world.rowOf(bank, month(2026, 11)).actualAmount)
    }

    @Test
    fun afterAFailedWriteTheSameDialogCanSaveAgain() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        w.failTheNextWrites()
        w.page.beginSave()
        w.page.save()
        w.repairTheWrites()

        assertTrue(w.page.beginSave())
        w.page.save()

        assertNull(w.state.inputDialog)
        assertEquals("儲存成功，此對象(活存)的實際金額已儲存。", w.state.message?.text)
        assertEquals("NT$ 11,600", w.row("活存").actualAmountText)
    }

    @Test
    fun aSecondFailedWriteShowsTheSameTextWithANewSerial() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        w.failTheNextWrites()
        w.page.beginSave()
        w.page.save()
        val first = w.state.inputDialog?.message
        w.page.beginSave()
        w.page.save()
        val second = w.state.inputDialog?.message

        assertEquals(first?.text, second?.text)
        assertTrue(second!!.serial > first!!.serial)
    }

    @Test
    fun theArchivedCheckComesBeforeTheWriteFailure() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("國泰卡", "1300")
        w.world.archive(ex.cathay)
        w.failTheNextWrites()

        w.page.beginSave()
        w.page.save()

        assertNull(w.state.inputDialog)
        assertEquals("儲存失敗，此對象(國泰卡)已封存。", w.state.message?.text)
    }

    @Test
    fun theMaskCoversTheDialogDuringTheSaveAndBothButtonsTakeNoTap() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("活存", "11,600")

        w.page.beginSave()

        val dialog = assertNotNull(w.state.inputDialog)
        assertTrue(dialog.saving)
        assertEquals(SaveButtonLook.SAVING, dialog.saveLook)
        assertEquals(DialogButtonLook.BUSY, dialog.buttonLook)
        assertFalse(dialog.saveLook.takesTap)
    }

    @Test
    fun aRepeatedTapDuringTheSaveStartsNothingAndWritesOnce() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("國泰卡", "1300")

        val firstBegin = w.page.beginSave()
        val secondBegin = w.page.beginSave()
        val saved = w.page.save()
        val serial = saved.message?.serial
        val again = w.page.save()
        val beginAfterTheWrite = w.page.beginSave()

        assertTrue(firstBegin)
        assertFalse(secondBegin)
        assertEquals(serial, again.message?.serial)
        assertFalse(beginAfterTheWrite)
        assertEquals(ReconciliationStatus.RECONCILED, w.world.status(ex.cathay, w.october))
        assertEquals(day(2026, 11, 5), w.world.rowOf(ex.cathay, w.october).reconcileDate)
    }

    @Test
    fun theSaveWithoutABeginStartsNoWrite() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("國泰卡", "1300")

        w.page.save()

        assertNotNull(w.state.inputDialog)
        assertEquals(ReconciliationStatus.UNRECONCILED, w.world.status(ex.cathay, w.october))
        assertNull(w.world.rowOf(ex.cathay, w.october).actualAmount)
    }

    @Test
    fun theTextCannotBeChangedAndTheDialogCannotBeCancelledDuringTheSave() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        w.page.beginSave()

        w.page.setActualText("1")
        w.page.dismissInput()

        val dialog = assertNotNull(w.state.inputDialog)
        assertEquals("11,600", dialog.amountText)
        assertTrue(dialog.saving)
    }

    @Test
    fun aTapOnAnotherRowStartsNothingDuringTheSave() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        w.page.beginSave()
        val saving = w.state

        w.page.tapEdit(w.row("國泰卡").key)

        assertEquals(saving, w.state)
        assertFalse(w.page.acceptsTaps)
    }

    @Test
    fun aCancelledSaveIsNotShownAsAFailure() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        w.entries.saveFailure = CancellationException("left the page")
        w.page.beginSave()

        assertFailsWith<CancellationException> { w.page.save() }
    }

    @Test
    fun aFailedReloadAfterASavedAmountKeepsTheRowsAndShowsTheQueryFailure() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        val before = w.state.rows
        w.dialogWith("活存", "11,600")
        w.entries.failMonthReadsAfterSave = IllegalStateException("read failed")

        w.page.beginSave()
        w.page.save()

        val after = w.state
        w.entries.repairReads()
        val savedActual = w.world.rowOf(ex.bank, w.october).actualAmount

        assertNull(after.inputDialog)
        val message = assertNotNull(after.message)
        assertEquals(QUERY_FAILED_TEXT, message.text)
        assertTrue(message.isError)
        assertEquals(before, after.rows)
        assertEquals(month(2026, 10), after.month)
        assertFalse(after.loading)
        assertEquals(11_600L, savedActual)
    }

    // ================= the adjustment dialog =================

    private fun ReconciliationPageWorld.adjustmentDialogOf(name: String): ReconciliationAdjustmentDialog {
        page.tapCreateAdjustment(row(name).key)
        return assertNotNull(state.adjustmentDialog)
    }

    @Test
    fun theAccountDialogForAnExpenseNamesTheTypeTheAmountAndTheLastDay() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()

        val dialog = w.adjustmentDialogOf("活存")

        assertEquals("建立調整紀錄", dialog.title)
        assertEquals(
            "是否為帳戶(活存)建立調整紀錄？將新增一筆支出紀錄，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」。",
            dialog.body,
        )
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
        assertEquals(-100L, dialog.expectedDifference)
    }

    @Test
    fun theAccountDialogForAPositiveDifferenceIsAnIncome() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_800)
        w.enter()

        val dialog = w.adjustmentDialogOf("活存")

        assertEquals(
            "是否為帳戶(活存)建立調整紀錄？將新增一筆收入紀錄，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」。",
            dialog.body,
        )
    }

    @Test
    fun theForeignAccountDialogShowsTheAmountInTheCurrencyOfTheAccount() {
        val w = ReconciliationPageWorld()
        val usd = w.world.usd("美元活存帳戶", 123_456)
        w.world.saveActual(usd, w.october, 122_256)
        w.enter()

        val dialog = w.adjustmentDialogOf("美元活存帳戶")

        assertEquals(
            "是否為帳戶(美元活存帳戶)建立調整紀錄？將新增一筆支出紀錄，金額 USD 12.00，日期 2026/10/31，分類為「對帳調整」。",
            dialog.body,
        )
    }

    @Test
    fun theCardDialogForACardExpenseNamesTheStatementDateAndNoReward() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()

        val dialog = w.adjustmentDialogOf("玉山卡")

        assertEquals(
            "是否為信用卡(玉山卡)建立調整紀錄？將新增一筆刷卡支出，金額 NT$ 100，日期 2026/10/15，分類為「對帳調整」，不計算回饋。",
            dialog.body,
        )
        assertEquals(100L, dialog.expectedDifference)
    }

    @Test
    fun theCardDialogForANegativeDifferenceIsARefund() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_100)
        w.enter()

        val dialog = w.adjustmentDialogOf("玉山卡")

        assertEquals(
            "是否為信用卡(玉山卡)建立調整紀錄？將新增一筆刷退，金額 NT$ 100，日期 2026/10/15，分類為「對帳調整」，不計算回饋。",
            dialog.body,
        )
    }

    @Test
    fun theCardDialogOfACardWithoutAClosingDayUsesTheLastDayOfTheMonth() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_400)
        w.enter()

        val dialog = w.adjustmentDialogOf("國泰卡")

        assertEquals(
            "是否為信用卡(國泰卡)建立調整紀錄？將新增一筆刷卡支出，金額 NT$ 100，日期 2026/10/31，分類為「對帳調整」，不計算回饋。",
            dialog.body,
        )
    }

    @Test
    fun theDialogDateOfAShortMonthAndOfAClosingDayThatTheMonthLacksIsRight() {
        val w = ReconciliationPageWorld(day(2026, 3, 10))
        val bank = w.world.current("活存", 1_000)
        val card = w.world.card(bank, "卡31", closingDay = 31)
        w.world.saveActual(bank, month(2026, 2), 1_100)
        w.world.saveActual(card, month(2026, 2), 20)
        w.enter()

        val accountDialog = w.adjustmentDialogOf("活存")
        w.page.dismissAdjustment()
        val cardDialog = w.adjustmentDialogOf("卡31")

        assertTrue(accountDialog.body.contains("日期 2026/02/28"))
        assertTrue(cardDialog.body.contains("日期 2026/02/28"))
    }

    @Test
    fun dismissClosesTheAdjustmentDialogAndCreatesNothing() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")

        w.page.dismissAdjustment()

        assertNull(w.state.adjustmentDialog)
        assertEquals(emptyList(), w.world.adjustmentRecords())
    }

    @Test
    fun confirmingAnAccountAdjustmentCreatesTheRecordReconcilesAndShowsTheCreatedMessage() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")

        val began = w.page.beginAdjust()
        val savingWhileTheWriteRuns = w.state.adjustmentDialog!!.saving
        w.page.adjust()

        assertTrue(began)
        assertTrue(savingWhileTheWriteRuns)
        assertNull(w.state.adjustmentDialog)
        val message = assertNotNull(w.state.message)
        assertEquals("建立成功，此對象(活存)的調整紀錄已建立，並已對帳。", message.text)
        assertFalse(message.isError)
        val record = w.world.adjustmentRecords().single()
        assertEquals(TransactionType.EXPENSE, record.type)
        assertEquals(100L, record.amount)
        assertEquals(day(2026, 10, 31), record.date)
        assertEquals(w.world.adjustmentCategory(CategoryType.EXPENSE).id, record.categoryId)
        assertEquals("已對帳", w.row("活存").statusText)
        assertEquals("NT$ 11,600", w.row("活存").bookAmountText)
        assertEquals("NT$ 0", w.row("活存").differenceText)
        assertEquals("2026/11/05", w.row("活存").reconcileDateText)
        assertEquals(listOf(ReconciliationAction.UNDO), w.row("活存").actions)
    }

    @Test
    fun confirmingACardAdjustmentCreatesTheCardExpenseOnTheStatementDate() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()
        w.adjustmentDialogOf("玉山卡")

        w.page.beginAdjust()
        w.page.adjust()

        assertEquals("建立成功，此對象(玉山卡)的調整紀錄已建立，並已對帳。", w.state.message?.text)
        val record = w.world.adjustmentRecords().single()
        assertEquals(TransactionType.EXPENSE, record.type)
        assertEquals(ex.yushan.id, record.cardId)
        assertEquals(day(2026, 10, 15), record.date)
        assertEquals("NT$ 3,300", w.row("玉山卡").bookAmountText)
        assertEquals("已對帳", w.row("玉山卡").statusText)
    }

    @Test
    fun anArchivedObjectAtTheConfirmClosesTheDialogReloadsAndShowsTheArchivedError() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()
        w.adjustmentDialogOf("玉山卡")
        w.world.archive(ex.yushan)

        w.page.beginAdjust()
        w.page.adjust()

        assertNull(w.state.adjustmentDialog)
        val message = assertNotNull(w.state.message)
        assertEquals("建立失敗，此對象(玉山卡)已封存。", message.text)
        assertTrue(message.isError)
        assertEquals(emptyList(), w.world.adjustmentRecords())
        assertEquals(listOf("活存", "國泰卡"), w.names())
    }

    @Test
    fun aDifferenceThatIsNotTheShownAmountClosesTheDialogReloadsAndShowsTheChangedError() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()
        w.adjustmentDialogOf("玉山卡")
        w.world.cardExpense(ex.yushan, 50, day(2026, 10, 10))

        w.page.beginAdjust()
        w.page.adjust()

        assertNull(w.state.adjustmentDialog)
        val message = assertNotNull(w.state.message)
        assertEquals("建立失敗，此對象(玉山卡)的差額已改變，請重新確認。", message.text)
        assertTrue(message.isError)
        assertEquals(emptyList(), w.world.adjustmentRecords())
        assertEquals("NT$ 50", w.row("玉山卡").differenceText)
        assertEquals("NT$ 3,250", w.row("玉山卡").bookAmountText)
    }

    @Test
    fun aDifferenceThatBecameZeroAtTheConfirmShowsTheChangedError() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()
        w.adjustmentDialogOf("玉山卡")
        w.world.cardExpense(ex.yushan, 100, day(2026, 10, 10))

        w.page.beginAdjust()
        w.page.adjust()

        assertEquals("建立失敗，此對象(玉山卡)的差額已改變，請重新確認。", w.state.message?.text)
        assertEquals(emptyList(), w.world.adjustmentRecords())
    }

    @Test
    fun theArchivedCheckComesBeforeTheChangedDifferenceAtTheConfirm() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()
        w.adjustmentDialogOf("玉山卡")
        w.world.cardExpense(ex.yushan, 50, day(2026, 10, 10))
        w.world.archive(ex.yushan)

        w.page.beginAdjust()
        w.page.adjust()

        assertEquals("建立失敗，此對象(玉山卡)已封存。", w.state.message?.text)
    }

    @Test
    fun theArchivedCheckComesBeforeTheWriteFailureAtTheConfirmOfTheAdjustment() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()
        w.adjustmentDialogOf("玉山卡")
        w.world.archive(ex.yushan)
        w.failTheNextWrites()

        w.page.beginAdjust()
        w.page.adjust()

        assertNull(w.state.adjustmentDialog)
        assertEquals("建立失敗，此對象(玉山卡)已封存。", w.state.message?.text)
    }

    @Test
    fun theChangedDifferenceCheckComesBeforeTheWriteFailure() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.yushan, w.october, 3_300)
        w.enter()
        w.adjustmentDialogOf("玉山卡")
        w.world.cardExpense(ex.yushan, 50, day(2026, 10, 10))
        w.failTheNextWrites()

        w.page.beginAdjust()
        w.page.adjust()

        assertNull(w.state.adjustmentDialog)
        assertEquals("建立失敗，此對象(玉山卡)的差額已改變，請重新確認。", w.state.message?.text)
    }

    @Test
    fun aFailedWriteKeepsTheAdjustmentDialogOpenWithTheMessageAndCreatesNoRecord() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")
        w.failTheNextWrites()

        assertTrue(w.page.beginAdjust())
        w.page.adjust()

        val dialog = assertNotNull(w.state.adjustmentDialog)
        assertFalse(dialog.saving)
        assertEquals("建立失敗，請重新操作。", dialog.message?.text)
        assertTrue(dialog.message!!.isError)
        assertEquals(DialogButtonLook.READY, dialog.buttonLook)
        assertEquals(emptyList(), w.world.adjustmentRecords())
        assertEquals(ReconciliationStatus.UNRECONCILED, w.world.status(ex.bank, w.october))
    }

    @Test
    fun afterAFailedWriteTheConfirmCanBeTappedAgainAndCreatesOneRecord() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")
        w.failTheNextWrites()
        w.page.beginAdjust()
        w.page.adjust()
        w.repairTheWrites()

        assertTrue(w.page.beginAdjust())
        w.page.adjust()

        assertNull(w.state.adjustmentDialog)
        assertEquals(1, w.world.adjustmentRecords().size)
        assertEquals("建立成功，此對象(活存)的調整紀錄已建立，並已對帳。", w.state.message?.text)
    }

    @Test
    fun aRepeatedTapDuringTheAdjustmentStartsNothingAndCreatesOneRecord() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")

        val firstBegin = w.page.beginAdjust()
        val secondBegin = w.page.beginAdjust()
        w.page.dismissAdjustment()
        val dialogAfterDismiss = w.state.adjustmentDialog
        w.page.adjust()
        w.page.adjust()
        val beginAfterTheWrite = w.page.beginAdjust()

        assertTrue(firstBegin)
        assertFalse(secondBegin)
        assertNotNull(dialogAfterDismiss)
        assertEquals(1, w.world.adjustmentRecords().size)
        assertFalse(beginAfterTheWrite)
    }

    @Test
    fun theConfirmWithoutABeginCreatesNoRecord() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")

        w.page.adjust()

        assertNotNull(w.state.adjustmentDialog)
        assertEquals(emptyList(), w.world.adjustmentRecords())
        assertEquals(ReconciliationStatus.UNRECONCILED, w.world.status(ex.bank, w.october))
    }

    @Test
    fun theMaskCoversTheAdjustmentDialogDuringTheConfirm() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")

        w.page.beginAdjust()

        val dialog = assertNotNull(w.state.adjustmentDialog)
        assertTrue(dialog.saving)
        assertEquals(DialogButtonLook.BUSY, dialog.buttonLook)
        assertFalse(w.page.acceptsTaps)
    }

    @Test
    fun aDifferenceThatIsTooLargeAtTheConfirmShowsTheChangedErrorBecauseTheDialogNoLongerHolds() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 10_000)
        val card = w.world.card(bank, "國泰卡", closingDay = null)
        w.world.pay(card, 1, day(2026, 10, 3), bank)
        w.world.saveActual(card, w.october, 999_999_999)
        w.enter()
        w.page.tapCreateAdjustment(w.row("國泰卡").key)
        val expectedDifferenceInTheDialog = w.state.adjustmentDialog?.expectedDifference

        w.page.beginAdjust()
        w.page.adjust()

        assertEquals(1_000_000_000L, expectedDifferenceInTheDialog)
        assertNull(w.state.adjustmentDialog)
        assertEquals("建立失敗，此對象(國泰卡)的差額已改變，請重新確認。", w.state.message?.text)
        assertEquals(emptyList(), w.world.adjustmentRecords())
    }

    @Test
    fun aRefusalOfTheServiceThatNamesNoRowKeepsTheAdjustmentDialogOpen() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 10_000)
        w.world.saveActual(bank, month(2026, 11), 9_900)
        w.enter()
        w.page.tapNextMonth()
        w.page.load()
        w.adjustmentDialogOf("活存")
        w.world.today = day(2026, 10, 20) // the month of the page is now a future month: the service refuses the write

        assertTrue(w.page.beginAdjust())
        w.page.adjust()

        val dialog = assertNotNull(w.state.adjustmentDialog)
        assertFalse(dialog.saving)
        assertEquals("建立失敗，請重新操作。", dialog.message?.text)
        assertTrue(dialog.message!!.isError)
        assertEquals(emptyList(), w.world.adjustmentRecords())
    }

    @Test
    fun aReconciledMonthAtTheConfirmShowsTheChangedErrorBecauseTheDialogNoLongerHolds() {
        val w = ReconciliationPageWorld()
        val bank = w.world.current("活存", 100)
        w.world.saveActual(bank, w.october, 100)
        w.world.accountRepo.save(w.world.accountRepo.get(bank.id)!!.copy(initialBalance = 50))
        w.enter()
        w.page.tapCreateAdjustment(w.row("活存").key)
        val dialogBefore = w.state.adjustmentDialog

        w.page.beginAdjust()
        w.page.adjust()

        assertNotNull(dialogBefore)
        assertNull(w.state.adjustmentDialog)
        assertEquals("建立失敗，此對象(活存)的差額已改變，請重新確認。", w.state.message?.text)
        assertEquals(emptyList(), w.world.adjustmentRecords())
    }

    @Test
    fun aCancelledConfirmIsNotShownAsAFailure() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")
        w.entries.saveFailure = CancellationException("left the page")
        w.page.beginAdjust()

        assertFailsWith<CancellationException> { w.page.adjust() }
    }

    // ================= the cancel dialog =================

    private fun ReconciliationPageWorld.cancelDialogOf(name: String): ReconciliationCancelDialog {
        page.tapUndo(row(name).key)
        return assertNotNull(state.cancelDialog)
    }

    @Test
    fun theCancelDialogNamesTheObjectAndTheMonthAndExplainsWhatStays() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.enter()

        val dialog = w.cancelDialogOf("活存")

        assertEquals("取消對帳", dialog.title)
        assertEquals(
            "是否取消此對象(活存)在 2026/10 的對帳？取消後狀態改為未對帳，實際金額與對帳日期保留，已建立的調整紀錄不會刪除。",
            dialog.body,
        )
        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
    }

    @Test
    fun dismissClosesTheUndoDialogAndTheStatusStaysReconciled() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.enter()
        w.cancelDialogOf("活存")

        w.page.dismissCancel()

        assertNull(w.state.cancelDialog)
        assertEquals(ReconciliationStatus.RECONCILED, w.world.status(ex.bank, w.october))
    }

    @Test
    fun confirmingTheUndoSetsTheMonthUnreconciledAndKeepsTheActualAmountAndTheDate() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.enter()
        w.cancelDialogOf("活存")

        val began = w.page.beginUndo()
        val savingWhileTheWriteRuns = w.state.cancelDialog!!.saving
        w.page.undo()

        assertTrue(began)
        assertTrue(savingWhileTheWriteRuns)
        assertNull(w.state.cancelDialog)
        val message = assertNotNull(w.state.message)
        assertEquals("取消成功，此對象(活存)已改為未對帳。", message.text)
        assertFalse(message.isError)
        assertEquals("未對帳", w.row("活存").statusText)
        assertEquals("NT$ 11,700", w.row("活存").actualAmountText)
        assertEquals("2026/11/05", w.row("活存").reconcileDateText)
        assertEquals(listOf(ReconciliationAction.EDIT), w.row("活存").actions)
    }

    @Test
    fun theUndoDoesNotDeleteAnAdjustmentRecordThatTheReconcileCreated() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")
        w.page.beginAdjust()
        w.page.adjust()
        w.cancelDialogOf("活存")

        w.page.beginUndo()
        w.page.undo()

        assertEquals(1, w.world.adjustmentRecords().size)
        assertEquals("未對帳", w.row("活存").statusText)
    }

    @Test
    fun aCancelOnALaterDayKeepsTheReconcileDateOfTheReconcileDayAndTheAmountsOfTheMonth() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.enter()
        w.cancelDialogOf("活存")
        w.world.today = day(2026, 11, 20)

        w.page.beginUndo()
        w.page.undo()

        assertEquals("未對帳", w.row("活存").statusText)
        assertEquals("2026/11/05", w.row("活存").reconcileDateText)
        assertEquals("NT$ 11,700", w.row("活存").bookAmountText)
        assertEquals("NT$ 11,700", w.row("活存").actualAmountText)
        assertEquals("NT$ 0", w.row("活存").differenceText)
    }

    @Test
    fun aCancelOfACardOnALaterDayKeepsTheActualAmountTheDifferenceAndTheReconcileDate() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")
        w.world.today = day(2026, 11, 20)

        w.page.beginUndo()
        w.page.undo()

        assertEquals("取消成功，此對象(國泰卡)已改為未對帳。", w.state.message?.text)
        assertEquals("未對帳", w.row("國泰卡").statusText)
        assertEquals("NT$ 1,300", w.row("國泰卡").actualAmountText)
        assertEquals("NT$ 0", w.row("國泰卡").differenceText)
        assertEquals("2026/11/05", w.row("國泰卡").reconcileDateText)
        assertEquals(listOf(ReconciliationAction.EDIT), w.row("國泰卡").actions)
    }

    @Test
    fun anArchivedObjectAtTheConfirmOfTheCancelClosesTheDialogReloadsAndShowsTheArchivedError() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")
        w.world.archive(ex.cathay)

        w.page.beginUndo()
        w.page.undo()

        assertNull(w.state.cancelDialog)
        val message = assertNotNull(w.state.message)
        assertEquals("取消對帳失敗，此對象(國泰卡)已封存。", message.text)
        assertTrue(message.isError)
        assertEquals(listOf("活存", "玉山卡"), w.names())
    }

    @Test
    fun aMonthThatIsNotReconciledAtTheConfirmClosesTheDialogReloadsAndShowsTheNotReconciledError() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")
        w.world.cardExpense(ex.cathay, 10, day(2026, 10, 9))

        w.page.beginUndo()
        w.page.undo()

        assertNull(w.state.cancelDialog)
        val message = assertNotNull(w.state.message)
        assertEquals("取消對帳失敗，此對象(國泰卡)已是未對帳。", message.text)
        assertTrue(message.isError)
        assertEquals("未對帳", w.row("國泰卡").statusText)
    }

    @Test
    fun theArchivedCheckComesBeforeTheNotReconciledCheckAtTheConfirmOfTheCancel() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")
        w.world.cardExpense(ex.cathay, 10, day(2026, 10, 9))
        w.world.archive(ex.cathay)

        w.page.beginUndo()
        w.page.undo()

        assertEquals("取消對帳失敗，此對象(國泰卡)已封存。", w.state.message?.text)
    }

    @Test
    fun theArchivedCheckComesBeforeTheWriteFailureAtTheConfirmOfTheCancel() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")
        w.world.archive(ex.cathay)
        w.failTheNextWrites()

        w.page.beginUndo()
        w.page.undo()

        assertNull(w.state.cancelDialog)
        assertEquals("取消對帳失敗，此對象(國泰卡)已封存。", w.state.message?.text)
    }

    @Test
    fun theNotReconciledCheckComesBeforeTheWriteFailureAtTheConfirmOfTheCancel() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")
        w.world.cardExpense(ex.cathay, 10, day(2026, 10, 9))
        w.failTheNextWrites()

        w.page.beginUndo()
        w.page.undo()

        assertNull(w.state.cancelDialog)
        assertEquals("取消對帳失敗，此對象(國泰卡)已是未對帳。", w.state.message?.text)
    }

    @Test
    fun aFailedWriteKeepsTheCancelDialogOpenWithTheMessageAndTheMonthReconciled() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")
        w.failTheNextWrites()

        assertTrue(w.page.beginUndo())
        w.page.undo()

        val dialog = assertNotNull(w.state.cancelDialog)
        assertFalse(dialog.saving)
        assertEquals("取消對帳失敗，請重新操作。", dialog.message?.text)
        assertTrue(dialog.message!!.isError)
        assertEquals(DialogButtonLook.READY, dialog.buttonLook)
        assertEquals(ReconciliationStatus.RECONCILED, w.world.status(ex.cathay, w.october))
    }

    @Test
    fun afterAFailedWriteTheConfirmOfTheCancelCanBeTappedAgain() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")
        w.failTheNextWrites()
        w.page.beginUndo()
        w.page.undo()
        w.repairTheWrites()

        assertTrue(w.page.beginUndo())
        w.page.undo()

        assertNull(w.state.cancelDialog)
        assertEquals("取消成功，此對象(國泰卡)已改為未對帳。", w.state.message?.text)
    }

    @Test
    fun aRefusalOfTheServiceThatNamesNoRowKeepsTheCancelDialogOpenWithTheCancelFailureText() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")
        w.entries.saveFailure = DomainException(DomainError.AccountNotFound)

        assertTrue(w.page.beginUndo())
        w.page.undo()

        val dialog = assertNotNull(w.state.cancelDialog)
        assertFalse(dialog.saving)
        assertEquals("取消對帳失敗，請重新操作。", dialog.message?.text)
        assertTrue(dialog.message!!.isError)
        assertEquals(ReconciliationStatus.RECONCILED, w.world.status(ex.cathay, w.october))
    }

    @Test
    fun aRepeatedTapDuringTheCancelStartsNothingAndDismissIsRefused() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")

        val firstBegin = w.page.beginUndo()
        val secondBegin = w.page.beginUndo()
        w.page.dismissCancel()
        val dialogAfterDismiss = w.state.cancelDialog
        w.page.undo()
        val serial = w.state.message?.serial
        w.page.undo()
        val beginAfterTheWrite = w.page.beginUndo()

        assertTrue(firstBegin)
        assertFalse(secondBegin)
        assertNotNull(dialogAfterDismiss)
        assertEquals(DialogButtonLook.BUSY, dialogAfterDismiss.buttonLook)
        assertEquals(serial, w.state.message?.serial)
        assertFalse(beginAfterTheWrite)
        assertEquals(ReconciliationStatus.UNRECONCILED, w.world.status(ex.cathay, w.october))
    }

    @Test
    fun theConfirmOfTheCancelWithoutABeginChangesNothing() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")

        w.page.undo()

        assertNotNull(w.state.cancelDialog)
        assertEquals(ReconciliationStatus.RECONCILED, w.world.status(ex.cathay, w.october))
    }

    @Test
    fun aCancelledReadAtTheTapOfARowIsNotShownAsAFailure() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.entries.readFailure = CancellationException("left the page")
        val serial = w.state.message?.serial

        assertFailsWith<CancellationException> { w.page.tapEdit(w.row("活存").key) }

        assertEquals(serial, w.state.message?.serial)
        assertNull(w.state.inputDialog)
    }

    @Test
    fun aCancelledConfirmOfTheCancelIsNotShownAsAFailure() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_300)
        w.enter()
        w.cancelDialogOf("國泰卡")
        w.entries.saveFailure = CancellationException("left the page")
        w.page.beginUndo()

        assertFailsWith<CancellationException> { w.page.undo() }
    }

    // ================= the month that is shown stays after an action (an earlier month) =================

    /**
     * 活存 holds 10,000 at the start, an income of 1,000 in 2026/09, and an expense of 100 in 2026/08: the book amount is 9,900 on
     * 2026/08/31 and 10,900 on 2026/10/31, so the rows of the two months differ.
     */
    private fun ReconciliationPageWorld.bankWithAnAugust(): Account {
        val bank = world.current("活存", 10_000)
        world.expense(bank, 100, day(2026, 8, 10))
        world.income(bank, 1_000, day(2026, 9, 20))
        return bank
    }

    /** The user enters the page (2026/10) and goes back two months to 2026/08. */
    private fun ReconciliationPageWorld.enterAugust() {
        enter()
        repeat(2) {
            page.tapPreviousMonth()
            page.load()
        }
    }

    @Test
    fun theAdjustmentInAnEarlierMonthReloadsThatMonthAndDatesTheRecordOnItsLastDay() {
        val w = ReconciliationPageWorld()
        val bank = w.bankWithAnAugust()
        w.world.saveActual(bank, month(2026, 8), 9_800)
        w.enterAugust()
        w.adjustmentDialogOf("活存")

        w.page.beginAdjust()
        w.page.adjust()

        assertEquals(month(2026, 8), w.state.month)
        assertEquals("2026/08", w.state.monthText)
        assertEquals("NT$ 9,800", w.row("活存").bookAmountText)
        assertEquals("NT$ 0", w.row("活存").differenceText)
        assertEquals("已對帳", w.row("活存").statusText)
        val record = w.world.adjustmentRecords().single()
        assertEquals(TransactionType.EXPENSE, record.type)
        assertEquals(100L, record.amount)
        assertEquals(day(2026, 8, 31), record.date)
    }

    @Test
    fun theCancelInAnEarlierMonthReloadsThatMonthAndKeepsItShown() {
        val w = ReconciliationPageWorld()
        val bank = w.bankWithAnAugust()
        w.world.saveActual(bank, month(2026, 8), 9_900)
        w.enterAugust()
        w.cancelDialogOf("活存")

        w.page.beginUndo()
        w.page.undo()

        assertEquals(month(2026, 8), w.state.month)
        assertEquals("2026/08", w.state.monthText)
        assertEquals("取消成功，此對象(活存)已改為未對帳。", w.state.message?.text)
        assertEquals("NT$ 9,900", w.row("活存").bookAmountText)
        assertEquals("未對帳", w.row("活存").statusText)
        assertEquals(ReconciliationStatus.UNRECONCILED, w.world.status(bank, month(2026, 8)))
    }

    @Test
    fun theSaveInAnEarlierMonthReloadsThatMonthAndKeepsItShown() {
        val w = ReconciliationPageWorld()
        w.bankWithAnAugust()
        w.enterAugust()
        w.dialogWith("活存", "9,900")

        w.page.beginSave()
        w.page.save()

        assertEquals(month(2026, 8), w.state.month)
        assertEquals("2026/08", w.state.monthText)
        assertEquals("對帳成功，此對象(活存)已對帳。", w.state.message?.text)
        assertEquals("NT$ 9,900", w.row("活存").bookAmountText)
        assertEquals("已對帳", w.row("活存").statusText)
    }

    @Test
    fun aRefusalInAnEarlierMonthReloadsThatMonthAndKeepsItShown() {
        val w = ReconciliationPageWorld()
        val bank = w.bankWithAnAugust()
        val yushan = w.world.card(bank, "玉山卡", closingDay = 15)
        w.enterAugust()
        w.world.archive(yushan)

        w.page.tapEdit(w.row("玉山卡").key)

        assertEquals(month(2026, 8), w.state.month)
        assertEquals("2026/08", w.state.monthText)
        assertEquals("輸入失敗，此對象(玉山卡)已封存。", w.state.message?.text)
        assertEquals(listOf("活存"), w.names())
        assertEquals("NT$ 9,900", w.row("活存").bookAmountText)
    }

    // ================= the messages =================

    @Test
    fun aSuccessMessageIsNotAnErrorAndAFollowingMessageHasAHigherSerial() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("國泰卡", "1300")
        w.page.beginSave()
        w.page.save()
        val first = w.state.message
        w.page.tapUndo(w.row("國泰卡").key)
        w.page.beginUndo()
        w.page.undo()
        val second = w.state.message

        assertFalse(first!!.isError)
        assertEquals("對帳成功，此對象(國泰卡)已對帳。", first.text)
        assertEquals("取消成功，此對象(國泰卡)已改為未對帳。", second?.text)
        assertTrue(second!!.serial > first.serial)
        assertEquals(ReconciliationStatus.UNRECONCILED, w.world.status(ex.cathay, w.october))
    }

    @Test
    fun openingADialogClearsTheMessageOfTheAction() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        w.page.beginSave()
        w.page.save()
        val messageBefore = w.state.message

        w.page.tapEdit(w.row("活存").key)

        assertNotNull(messageBefore)
        assertNull(w.state.message)
    }

    @Test
    fun theTextsOfTheTableComeFromOneObject() {
        assertEquals("尚無可對帳的帳戶或信用卡", ReconciliationPageTexts.EMPTY)
        assertEquals("差額過大，請以一般紀錄分次調整。", ReconciliationPageTexts.DIFFERENCE_TOO_LARGE_HINT)
        assertEquals("未對帳", ReconciliationPageTexts.STATUS_UNRECONCILED)
        assertEquals("已對帳", ReconciliationPageTexts.STATUS_RECONCILED)
        assertEquals("-", ReconciliationPageTexts.NO_VALUE)
        assertEquals("帳戶", ReconciliationPageTexts.ACCOUNT_KIND)
        assertEquals("信用卡", ReconciliationPageTexts.CARD_KIND)
    }

    // ================= the end of a catch-up that made records: the page reads again =================

    @Test
    fun aReconciledObjectThatARecordChangedShowsAsNotReconciledWithTheNewAmountsAfterTheReload() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.enter()
        val before = w.row("活存")
        // The catch-up of a recurring rule saves a record in the reconciled month: the tracker sets the month back to not reconciled.
        w.world.income(ex.bank, 50, day(2026, 10, 9))

        val state = w.page.reloadAfterCatchUp()

        val after = w.row("活存")
        assertEquals("已對帳", before.statusText)
        assertEquals(listOf(ReconciliationAction.UNDO), before.actions)
        assertEquals("未對帳", after.statusText)
        assertFalse(after.reconciled)
        assertEquals("NT$ 11,750", after.bookAmountText)
        assertEquals("NT$ 11,700", after.actualAmountText)
        assertEquals("-NT$ 50", after.differenceText)
        assertFalse(after.differenceWarning)
        assertEquals("2026/11/05", after.reconcileDateText)
        assertEquals(listOf(ReconciliationAction.EDIT, ReconciliationAction.CREATE_ADJUSTMENT), after.actions)
        assertEquals(w.state, state)
    }

    @Test
    fun theBookAmountAndTheDifferenceOfAnUnreconciledCardAreReadAgainAfterTheReload() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.cathay, w.october, 1_400)
        w.enter()
        assertEquals("NT$ 1,300", w.row("國泰卡").bookAmountText)
        assertEquals("NT$ 100", w.row("國泰卡").differenceText)
        w.world.cardExpense(ex.cathay, 40, day(2026, 10, 9))

        w.page.reloadAfterCatchUp()

        assertEquals("NT$ 1,340", w.row("國泰卡").bookAmountText)
        assertEquals("NT$ 60", w.row("國泰卡").differenceText)
        assertEquals("NT$ 1,400", w.row("國泰卡").actualAmountText)
    }

    @Test
    fun theReloadReadsTheSelectedMonthAndKeepsItSelected() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.page.tapPreviousMonth()
        w.page.load()
        assertEquals(month(2026, 9), w.state.month)
        val septemberBook = w.row("活存").bookAmountText
        w.world.income(ex.bank, 25, day(2026, 9, 10))

        w.page.reloadAfterCatchUp()

        assertEquals(month(2026, 9), w.state.month)
        assertEquals("2026/09", w.state.monthText)
        assertEquals("NT$ 13,000", septemberBook)
        assertEquals("NT$ 13,025", w.row("活存").bookAmountText)
    }

    @Test
    fun theReloadShowsNoLoadingStateLeavesNoReadWaitingAndPostsNoMessage() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.world.income(ex.bank, 50, day(2026, 10, 9))

        val state = w.page.reloadAfterCatchUp()

        assertFalse(state.loading)
        assertFalse(w.page.needsLoad)
        assertNull(state.message)
        assertTrue(w.page.acceptsTaps)
    }

    @Test
    fun theReloadClearsTheMessageOfAnEarlierActionAndTheNextMessageCountsOnFromIt() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        w.page.beginSave()
        w.page.save()
        val saved = assertNotNull(w.state.message)

        w.page.reloadAfterCatchUp()
        val afterTheReload = w.state.message
        w.entries.readFailure = IllegalStateException("read failed")
        w.page.reloadAfterCatchUp()
        val failure = assertNotNull(w.state.message)

        assertNull(afterTheReload)
        assertEquals(QUERY_FAILED_TEXT, failure.text)
        assertTrue(failure.serial > saved.serial)
        assertEquals(11_600L, w.world.rowOf(ex.bank, w.october).actualAmount)
    }

    @Test
    fun aReloadStartsNothingWhileThePageLoadsAndTheReadThatWaitsStillReads() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        val entering = w.page.open()
        w.world.income(ex.bank, 50, day(2026, 10, 9))

        val refused = w.page.reloadAfterCatchUp()
        val stillWaiting = w.page.needsLoad
        val loaded = w.page.load()

        assertEquals(entering, refused)
        assertTrue(refused.loading)
        assertTrue(stillWaiting)
        assertFalse(loaded.loading)
        assertEquals("NT$ 11,750", w.row("活存").bookAmountText)
    }

    @Test
    fun aReloadStartsNothingWhileAMonthSwitchLoads() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        val switching = w.page.tapPreviousMonth()

        val refused = w.page.reloadAfterCatchUp()

        assertTrue(switching.loading)
        assertEquals(switching, refused)
        assertTrue(w.page.needsLoad)
    }

    @Test
    fun aReloadStartsNothingWhileTheInputDialogIsOpenAndTheDialogKeepsItsInput() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        val open = w.state
        w.world.income(ex.bank, 50, day(2026, 10, 9))

        val refused = w.page.reloadAfterCatchUp()

        assertEquals(open, refused)
        assertEquals("11,600", assertNotNull(w.state.inputDialog).amountText)
        assertEquals("NT$ 11,700", w.row("活存").bookAmountText)
    }

    @Test
    fun aReloadStartsNothingWhileTheAdjustmentDialogIsOpen() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")
        val open = w.state
        w.world.income(ex.bank, 50, day(2026, 10, 9))

        val refused = w.page.reloadAfterCatchUp()

        assertEquals(open, refused)
        assertNotNull(w.state.adjustmentDialog)
    }

    @Test
    fun aReloadStartsNothingWhileTheCancelDialogIsOpen() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.enter()
        w.cancelDialogOf("活存")
        val open = w.state
        w.world.income(ex.bank, 50, day(2026, 10, 9))

        val refused = w.page.reloadAfterCatchUp()

        assertEquals(open, refused)
        assertNotNull(w.state.cancelDialog)
        assertEquals("已對帳", w.row("活存").statusText)
    }

    @Test
    fun aReloadWhileTheInputSaveRunsDoesNotLoseTheSave() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("國泰卡", "1300")
        assertTrue(w.page.beginSave())
        val saving = w.state

        val refused = w.page.reloadAfterCatchUp()
        val saved = w.page.save()

        assertEquals(saving, refused)
        assertTrue(assertNotNull(refused.inputDialog).saving)
        assertNull(saved.inputDialog)
        assertEquals("對帳成功，此對象(國泰卡)已對帳。", assertNotNull(saved.message).text)
        assertEquals(ReconciliationStatus.RECONCILED, w.world.status(ex.cathay, w.october))
        assertEquals("已對帳", w.row("國泰卡").statusText)
    }

    @Test
    fun aReloadWhileTheAdjustmentCreateRunsDoesNotLoseTheCreate() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")
        assertTrue(w.page.beginAdjust())
        val creating = w.state

        val refused = w.page.reloadAfterCatchUp()
        val created = w.page.adjust()

        assertEquals(creating, refused)
        assertNull(created.adjustmentDialog)
        assertEquals("建立成功，此對象(活存)的調整紀錄已建立，並已對帳。", assertNotNull(created.message).text)
        assertEquals(ReconciliationStatus.RECONCILED, w.world.status(ex.bank, w.october))
    }

    @Test
    fun aReloadWhileTheCancelWriteRunsDoesNotLoseTheCancel() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.enter()
        w.cancelDialogOf("活存")
        assertTrue(w.page.beginUndo())
        val cancelling = w.state

        val refused = w.page.reloadAfterCatchUp()
        val cancelled = w.page.undo()

        assertEquals(cancelling, refused)
        assertTrue(assertNotNull(refused.cancelDialog).saving)
        assertNull(cancelled.cancelDialog)
        assertEquals("取消成功，此對象(活存)已改為未對帳。", assertNotNull(cancelled.message).text)
        assertEquals(ReconciliationStatus.UNRECONCILED, w.world.status(ex.bank, w.october))
    }

    @Test
    fun aFailedReadOfTheReloadKeepsTheRowsOfTheLastReadAndTheMonthAndShowsTheQueryFailure() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.page.tapPreviousMonth()
        w.page.load()
        val before = w.state
        w.world.income(ex.bank, 50, day(2026, 9, 10))
        w.entries.readFailure = IllegalStateException("read failed")

        val after = w.page.reloadAfterCatchUp()

        assertEquals(before.rows, after.rows)
        assertEquals(month(2026, 9), after.month)
        assertFalse(after.loading)
        val message = assertNotNull(after.message)
        assertEquals(QUERY_FAILED_TEXT, message.text)
        assertTrue(message.isError)
        assertTrue(w.page.acceptsTaps)
    }

    @Test
    fun aReloadAfterAFailedReloadReadsTheRowsAgain() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.world.income(ex.bank, 50, day(2026, 10, 9))
        w.entries.readFailure = IllegalStateException("read failed")
        w.page.reloadAfterCatchUp()
        w.entries.repairReads()

        val after = w.page.reloadAfterCatchUp()

        assertEquals("NT$ 11,750", w.row("活存").bookAmountText)
        assertNull(after.message)
    }

    @Test
    fun aReloadAfterAFirstLoadThatFailedShowsTheRows() {
        val w = ReconciliationPageWorld()
        w.example()
        w.entries.readFailure = IllegalStateException("read failed")
        val failed = w.enter()
        w.entries.repairReads()

        val after = w.page.reloadAfterCatchUp()

        assertEquals(emptyList(), failed.rows)
        assertEquals(listOf("活存", "國泰卡", "玉山卡"), after.rows.map { it.name })
        assertEquals(month(2026, 10), after.month)
        assertNull(after.message)
    }

    @Test
    fun aCancelledReadOfTheReloadIsNotShownAsAFailure() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        val before = w.state
        w.entries.readFailure = CancellationException("left the page")

        assertFailsWith<CancellationException> { w.page.reloadAfterCatchUp() }

        assertEquals(before, w.state)
    }

    // ================= a reload that is asked while an action runs waits for its end and is never lost =================
    // The pairs of {reload} with each action of the page: the first load, a month switch, the input save, the adjustment create, the
    // cancel write, an open dialog that is closed, a tap that reads first (the screen asks the model to remember), and an earlier reload.

    @Test
    fun aReloadAskedWhileTheFirstLoadRunsWaitsAndIsTakenOnceAfterTheLoad() {
        val w = ReconciliationPageWorld()
        w.example()
        w.page.open()

        w.page.reloadAfterCatchUp()
        val whileLoading = w.page.takeWaitingReload()
        w.page.load()
        val afterTheLoad = w.page.takeWaitingReload()
        val again = w.page.takeWaitingReload()

        assertFalse(whileLoading)
        assertTrue(afterTheLoad)
        assertFalse(again)
    }

    @Test
    fun aReloadAskedWhileAMonthSwitchLoadsWaitsUntilTheSwitchEnds() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.page.tapPreviousMonth()

        w.page.reloadAfterCatchUp()
        val whileLoading = w.page.takeWaitingReload()
        w.page.load()

        assertFalse(whileLoading)
        assertTrue(w.page.takeWaitingReload())
    }

    @Test
    fun aReloadAskedWhileTheInputSaveRunsWaitsAndReadsTheRecordOfTheCatchUpAfterTheSave() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        assertTrue(w.page.beginSave())

        w.page.reloadAfterCatchUp()
        val whileSaving = w.page.takeWaitingReload()
        val saved = w.page.save()
        // The record of the catch-up lands after the read of the save.
        w.world.income(ex.bank, 50, day(2026, 10, 9))
        val taken = w.page.takeWaitingReload()
        w.page.reloadAfterCatchUp()

        assertFalse(whileSaving)
        assertEquals("儲存成功，此對象(活存)的實際金額已儲存。", assertNotNull(saved.message).text)
        assertEquals(11_600L, w.world.rowOf(ex.bank, w.october).actualAmount)
        assertTrue(taken)
        assertEquals("NT$ 11,750", w.row("活存").bookAmountText)
    }

    @Test
    fun aReloadAskedWhileAFailedInputSaveRunsWaitsUntilTheDialogCloses() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.dialogWith("活存", "11,600")
        assertTrue(w.page.beginSave())
        w.failTheNextWrites()

        w.page.reloadAfterCatchUp()
        val failed = w.page.save()
        val withTheDialogOpen = w.page.takeWaitingReload()
        w.page.dismissInput()

        assertEquals("儲存失敗，請重新操作。", assertNotNull(assertNotNull(failed.inputDialog).message).text)
        assertFalse(withTheDialogOpen)
        assertTrue(w.page.takeWaitingReload())
    }

    @Test
    fun aReloadAskedWhileTheAdjustmentCreateRunsWaitsUntilTheCreateEnds() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_600)
        w.enter()
        w.adjustmentDialogOf("活存")
        assertTrue(w.page.beginAdjust())

        w.page.reloadAfterCatchUp()
        val whileCreating = w.page.takeWaitingReload()
        w.page.adjust()

        assertFalse(whileCreating)
        assertEquals(ReconciliationStatus.RECONCILED, w.world.status(ex.bank, w.october))
        assertTrue(w.page.takeWaitingReload())
    }

    @Test
    fun aReloadAskedWhileTheCancelWriteRunsWaitsUntilTheWriteEnds() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.enter()
        w.cancelDialogOf("活存")
        assertTrue(w.page.beginUndo())

        w.page.reloadAfterCatchUp()
        val whileCancelling = w.page.takeWaitingReload()
        w.page.undo()

        assertFalse(whileCancelling)
        assertEquals(ReconciliationStatus.UNRECONCILED, w.world.status(ex.bank, w.october))
        assertTrue(w.page.takeWaitingReload())
    }

    @Test
    fun aReloadAskedWhileTheCancelDialogIsOpenWaitsUntilTheDialogIsCancelled() {
        val w = ReconciliationPageWorld()
        val ex = w.example()
        w.world.saveActual(ex.bank, w.october, 11_700)
        w.enter()
        w.cancelDialogOf("活存")
        w.world.income(ex.bank, 50, day(2026, 10, 9))

        w.page.reloadAfterCatchUp()
        val withTheDialogOpen = w.page.takeWaitingReload()
        w.page.dismissCancel()
        val taken = w.page.takeWaitingReload()
        w.page.reloadAfterCatchUp()

        assertFalse(withTheDialogOpen)
        assertTrue(taken)
        assertEquals("未對帳", w.row("活存").statusText)
        assertEquals("NT$ 11,750", w.row("活存").bookAmountText)
    }

    @Test
    fun aReloadThatTheScreenAsksToRememberWhileATapRunsIsTakenOnceForManyAsks() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        w.page.askReload()
        w.page.askReload()
        w.page.askReload()

        assertTrue(w.page.takeWaitingReload())
        assertFalse(w.page.takeWaitingReload())
    }

    @Test
    fun aReloadThatReadsTakesTheReloadThatWaited() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()
        w.page.askReload()

        w.page.reloadAfterCatchUp()

        assertFalse(w.page.takeWaitingReload())
    }

    @Test
    fun noReloadWaitsWhenNoneWasAsked() {
        val w = ReconciliationPageWorld()
        w.example()
        w.enter()

        assertFalse(w.page.takeWaitingReload())
    }
}
