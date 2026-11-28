package com.accountingapp.presentation

import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.reconciliation.ReconciliationRepository
import com.accountingapp.domain.reconciliation.ReconciliationService
import com.accountingapp.domain.reconciliation.ReconciliationStatus
import com.accountingapp.domain.reconciliation.ReconciliationWorld
import com.accountingapp.domain.reconciliation.day
import com.accountingapp.domain.reconciliation.month
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A card store whose read can be told to fail, as when the database cannot open. */
private class FailingCardRepository(private val inner: CardRepository) : CardRepository by inner {
    var failReads = false

    override fun getAll(): List<Card> {
        check(!failReads) { "read failed" }
        return inner.getAll()
    }
}

/** A reconciliation store whose read of a month can be told to fail. */
private class FailingReconciliationRepository(private val inner: ReconciliationRepository) : ReconciliationRepository by inner {
    var failReads = false

    override fun getOfMonth(month: YearMonth) =
        if (failReads) error("read failed") else inner.getOfMonth(month)
}

/**
 * The stage-4 home figures (首頁總覽.md 用途, 使用流程, 跨功能, 後續階段; 首頁總覽-首頁.md 頁面操作, 純資料, 計算規則, 補建週期紀錄, 情境;
 * 帳戶管理.md 跨功能; decisions D-83, D-93, D-95, D-112): 信用卡未繳, 淨資產, the group 點數, the card unpaid amount of each account row,
 * and the hint 上個月尚未對帳. Today is 2026/11/05, so the last month is 2026/10. Each rule has its own test; the name says the rule.
 */
class HomeStage4Test {
    private val world = ReconciliationWorld()
    private val cardStore = FailingCardRepository(world.cardRepo)
    private val unpaid = CardUnpaidService(cardStore, world.transactionRepo, world.paymentRepo)
    private val entryStore = FailingReconciliationRepository(world.entryStore)
    private val reconciliation = ReconciliationService(
        repository = entryStore, accounts = world.accountRepo, cards = world.cardRepo, categories = world.categoryRepo,
        transactionRecords = world.transactionRepo, payments = world.paymentRepo, pointsRecords = world.pointsRepo,
        transactions = world.transactions,
    )
    private val home = HomeModel(AccountListModel(world.accounts, world.balances), unpaid, reconciliation) { world.today }
    private val october = month(2026, 10)

    private fun HomeState.row(name: String): HomeAccount = accounts.first { it.name == name }

    private fun pointsAccount(name: String, points: Long): Account =
        world.accounts.create(name, AccountType.POINTS, 0, pointsUnit = "點", initialPoints = points)

    /** A card that has no closing day, so that its reconciliation amount is the unpaid amount at month end. */
    private fun card(bound: Account, name: String, initialUnpaid: Long = 0): Card = world.card(bound, name, initialUnpaid = initialUnpaid)

    /** Reconciles every object that the last month lists, so that no object is 未對帳. */
    private fun reconcileEveryObjectOfOctober() {
        world.rows(october).forEach { row -> world.saveActual(row.target, october, row.bookAmount) }
    }

    private fun pageAfterLoad(): HomePageState {
        val model = HomePageModel()
        model.beginLoad()
        return model.load { home.load() }.page
    }

    // ---- 純資料, 計算規則: 總資產, 信用卡未繳, 淨資產 (the example of the subtask) ----

    @Test
    fun theExampleOfTheSubtaskGivesTheTotalAssets13100TheCardUnpaid1143AndTheNetAssets11957() {
        val savings = world.current("活存", 10_000)
        world.usd("美元", 10_000, "31.00")
        card(savings, "卡一", initialUnpaid = 1_343)
        val overpaid = card(savings, "卡二")
        world.cardRefund(overpaid, 200, day(2026, 11, 2))

        val state = home.load()

        assertEquals("NT$ 13,100", state.totalText)
        assertEquals("NT$ 1,143", state.creditCardUnpaidText)
        assertEquals("NT$ 11,957", state.netAssetsText)
    }

    @Test
    fun theTotalAssetsKeepsItsStage3RuleAndTheCardUnpaidAmountDoesNotChangeIt() {
        val savings = world.current("活存", 10_000)
        world.usd("美元", 10_000, "31.00")
        card(savings, "卡一", initialUnpaid = 5_000)

        assertEquals("NT$ 13,100", home.load().totalText)
    }

    @Test
    fun theCardUnpaidIsTheSumOfTheUnpaidAmountsOfTheCardsOfAllAccounts() {
        val first = world.current("活存 A", 10_000)
        val second = world.current("活存 B", 10_000)
        card(first, "卡一", initialUnpaid = 1_000)
        card(first, "卡二", initialUnpaid = 2_000)
        card(second, "卡三", initialUnpaid = 400)

        assertEquals("NT$ 3,400", home.load().creditCardUnpaidText)
    }

    @Test
    fun theCardUnpaidCountsTheRecordsAndThePaymentsOfTheCards() {
        val savings = world.current("活存", 10_000)
        val card = card(savings, "卡一", initialUnpaid = 2_000)
        world.cardExpense(card, 3_000, day(2026, 11, 2))
        world.pay(card, 1_500, day(2026, 11, 3), savings)

        assertEquals("NT$ 3,500", home.load().creditCardUnpaidText)
    }

    @Test
    fun withoutAnyCardTheCardUnpaidReadsNtZeroAndTheNetAssetsEqualTheTotalAssets() {
        world.current("活存", 10_000)

        val state = home.load()

        assertEquals("NT$ 0", state.creditCardUnpaidText)
        assertEquals("NT$ 10,000", state.netAssetsText)
    }

    @Test
    fun anOverpaidCardCountsNegativeInTheSumAndTheNetAssetsAreRaisedByIt() {
        val savings = world.current("活存", 10_000)
        card(savings, "卡一", initialUnpaid = 1_000)
        world.cardRefund(card(savings, "卡二"), 200, day(2026, 11, 2))

        val state = home.load()

        assertEquals("NT$ 800", state.creditCardUnpaidText)
        assertEquals("NT$ 9,200", state.netAssetsText)
    }

    @Test
    fun aNegativeSumOfTheCardUnpaidShowsAsANegativeAmountWithTheMinusBeforeNt() {
        val savings = world.current("活存", 10_000)
        world.cardRefund(card(savings, "卡一"), 200, day(2026, 11, 2))

        val state = home.load()

        assertEquals("-NT$ 200", state.creditCardUnpaidText)
        assertEquals("NT$ 10,200", state.netAssetsText)
    }

    @Test
    fun aCardUnpaidAboveTheTotalAssetsGivesANegativeNetAssetsWithTheMinusBeforeNt() {
        val savings = world.current("活存", 1_000)
        card(savings, "卡一", initialUnpaid = 5_000)

        assertEquals("-NT$ 4,000", home.load().netAssetsText)
    }

    @Test
    fun anArchivedCardIsNotInTheCardUnpaidNorInTheNetAssets() {
        val savings = world.current("活存", 10_000)
        card(savings, "卡一", initialUnpaid = 1_000)
        val archived = card(savings, "卡二", initialUnpaid = 5_000)
        world.archive(archived)

        val state = home.load()

        assertEquals("NT$ 1,000", state.creditCardUnpaidText)
        assertEquals("NT$ 9,000", state.netAssetsText)
    }

    @Test
    fun aCardThatIsRestoredCountsAgain() {
        val savings = world.current("活存", 10_000)
        val archived = card(savings, "卡一", initialUnpaid = 5_000)
        world.archive(archived)
        world.restore(archived)

        assertEquals("NT$ 5,000", home.load().creditCardUnpaidText)
    }

    @Test
    fun theFigureLabelsAreTheTextsOfTheFrames() {
        assertEquals("總資產", HomeModel.TOTAL_LABEL)
        assertEquals("信用卡未繳", HomeModel.CARD_UNPAID_LABEL)
        assertEquals("淨資產", HomeModel.NET_ASSETS_LABEL)
    }

    @Test
    fun aCardUnpaidSumThatDoesNotFitIn64BitsFailsTheLoadInsteadOfShowingAWrappedNumber() {
        // Two cards of two accounts, so that only the sum of the home can overflow, not the sum of one row.
        val first = world.current("活存 A", 10_000)
        val second = world.current("活存 B", 10_000)
        world.cardRepo.save(Card("big-1", "卡一", first.id, initialUnpaid = Long.MAX_VALUE))
        world.cardRepo.save(Card("big-2", "卡二", second.id, initialUnpaid = Long.MAX_VALUE))

        assertTrue(runCatching { home.load() }.isFailure)
    }

    @Test
    fun aNetAssetsValueThatDoesNotFitIn64BitsFailsTheLoadInsteadOfShowingAWrappedNumber() {
        val savings = world.current("活存", 10_000)
        world.cardRepo.save(Card("big-1", "卡一", savings.id))
        // A payment larger than any unpaid amount makes the unpaid amount -Long.MAX_VALUE; 10,000 + Long.MAX_VALUE does not fit.
        world.paymentRepo.save(CardPayment("pay-1", "big-1", Long.MAX_VALUE, day(2026, 11, 1), "missing-account", "", 1, 1))

        assertTrue(runCatching { home.load() }.isFailure)
    }

    @Test
    fun aCardUnpaidSumOfLongMinValueFailsTheLoadBecauseTheNetAssetsCannotBeNegatedWithoutOverflow() {
        val savings = world.current("活存", 10_000)
        // The services bound the unpaid amount, so the card goes straight into the repository.
        world.cardRepo.save(Card("min-1", "卡一", savings.id, initialUnpaid = Long.MIN_VALUE))

        assertTrue(runCatching { home.load() }.isFailure)
    }

    // ---- 純資料: 帳戶的信用卡未繳 ----

    @Test
    fun anAccountRowShowsTheUnpaidSumOfItsActiveCardsAndAnAccountWithoutACardShowsNothing() {
        val withCards = world.current("活存 A", 10_000)
        world.current("活存 B", 10_000)
        world.cash("現金", 100)
        card(withCards, "卡一", initialUnpaid = 1_000)
        card(withCards, "卡二", initialUnpaid = 343)

        val state = home.load()

        assertEquals("NT$ 1,343", state.row("活存 A").cardUnpaidText)
        assertNull(state.row("活存 B").cardUnpaidText)
        assertNull(state.row("現金").cardUnpaidText)
    }

    @Test
    fun theRowOfTheAccountOfACardWithUnpaidZeroShowsNtZeroBecauseTheAccountHasAnActiveCard() {
        val savings = world.current("活存", 10_000)
        card(savings, "卡一")

        assertEquals("NT$ 0", home.load().row("活存").cardUnpaidText)
    }

    @Test
    fun anOverpaidSumOnTheRowShowsAsANegativeAmount() {
        val savings = world.current("活存", 10_000)
        world.cardRefund(card(savings, "卡一"), 200, day(2026, 11, 2))

        assertEquals("-NT$ 200", home.load().row("活存").cardUnpaidText)
    }

    @Test
    fun anArchivedCardIsNotInTheUnpaidSumOfTheRowAndAnAccountWithOnlyArchivedCardsShowsNothing() {
        val withOne = world.current("活存 A", 10_000)
        val withArchivedOnly = world.current("活存 B", 10_000)
        card(withOne, "卡一", initialUnpaid = 1_000)
        world.archive(card(withOne, "卡二", initialUnpaid = 5_000))
        world.archive(card(withArchivedOnly, "卡三", initialUnpaid = 700))

        val state = home.load()

        assertEquals("NT$ 1,000", state.row("活存 A").cardUnpaidText)
        assertNull(state.row("活存 B").cardUnpaidText)
    }

    @Test
    fun theCardUnpaidLineOfARowIsTheLabelAndTheAmountAndNullWithoutAnAmount() {
        val savings = world.current("活存", 10_000)
        world.current("活存 B", 10_000)
        card(savings, "卡一", initialUnpaid = 12_800)

        val state = home.load()

        assertEquals("信用卡未繳 NT$ 12,800", state.row("活存").cardUnpaidLine)
        assertNull(state.row("活存 B").cardUnpaidLine)
    }

    @Test
    fun theSumsOfTheRowsEqualTheCardUnpaidOfTheHome() {
        val first = world.current("活存 A", 10_000)
        val second = world.current("活存 B", 10_000)
        card(first, "卡一", initialUnpaid = 1_000)
        card(second, "卡二", initialUnpaid = 250)

        val state = home.load()

        assertEquals("NT$ 1,000", state.row("活存 A").cardUnpaidText)
        assertEquals("NT$ 250", state.row("活存 B").cardUnpaidText)
        assertEquals("NT$ 1,250", state.creditCardUnpaidText)
    }

    @Test
    fun aPointsAccountRowNeverShowsACardUnpaidAmountEvenWhenACardNamesItAsItsBoundAccount() {
        val points = pointsAccount("點數 A", 100)
        world.cardRepo.save(Card("odd-card", "怪卡", points.id, initialUnpaid = 900))

        assertNull(home.load().row("點數 A").cardUnpaidText)
    }

    // ---- 純資料 and 帳戶管理.md 跨功能: the group 點數 ----

    @Test
    fun aPointsAccountShowsInTheGroupAfterTheOtherAccountsWithTheBalanceAndTheUnit() {
        world.current("活存", 10_000)
        pointsAccount("A 會員點數", 1_234)
        world.cash("現金", 300)

        val state = home.load()

        assertEquals(listOf("活存", "現金", "A 會員點數"), state.accounts.map { it.name })
        assertEquals("1,234 點", state.row("A 會員點數").balanceText)
        assertTrue(state.row("A 會員點數").isPoints)
        assertEquals(HomeModel.POINTS_GROUP_TITLE, state.pointsGroupTitle)
        assertEquals("點數", HomeModel.POINTS_GROUP_TITLE)
    }

    @Test
    fun theRowOfAPointsAccountHasNoTwdValueNoWarningAndNoCardAmount() {
        world.accounts.create("點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 5)

        val row = home.load().row("點數")

        assertEquals("點數", row.typeLabel)
        assertNull(row.twdValueText)
        assertFalse(row.belowMinimum)
        assertNull(row.warningHint)
        assertNull(row.cardUnpaidText)
    }

    @Test
    fun aNegativePointsBalanceKeepsTheMinusBeforeTheNumber() {
        val points = pointsAccount("點數", 5)
        // The points service refuses a record that takes the balance below zero, so the record is written straight into the store.
        world.pointsRepo.save(
            PointsRecord(
                id = "p-1", accountId = points.id, type = PointsRecordType.DECREASE, points = 20, date = day(2026, 11, 1),
                note = "", origin = PointsRecordOrigin.MANUAL, savedAt = 1, createdOrder = 1,
            ),
        )

        assertEquals("-15 點", home.load().row("點數").balanceText)
    }

    @Test
    fun thePointsAccountsInTheGroupFollowTheOrderOfTheAccountList() {
        pointsAccount("c 點數", 1)
        pointsAccount("A 點數", 2)
        pointsAccount("B 點數", 3)
        world.current("活存", 10)

        assertEquals(listOf("活存", "A 點數", "B 點數", "c 點數"), home.load().accounts.map { it.name })
    }

    @Test
    fun theHomeShowsNoGroupWhenThereIsNoPointsAccount() {
        world.current("活存", 10_000)

        val state = home.load()

        assertNull(state.pointsGroupTitle)
        assertTrue(state.accounts.none { it.isPoints })
    }

    @Test
    fun anArchivedPointsAccountShowsNoGroupAndNoRow() {
        val points = pointsAccount("點數", 100)
        world.current("活存", 10_000)
        world.archive(points)

        val state = home.load()

        assertNull(state.pointsGroupTitle)
        assertEquals(listOf("活存"), state.accounts.map { it.name })
    }

    @Test
    fun aPointsAccountIsNotInTheTotalAssetsNorInTheNetAssets() {
        world.current("活存", 10_000)
        pointsAccount("點數", 1_234)

        val state = home.load()

        assertEquals("NT$ 10,000", state.totalText)
        assertEquals("NT$ 10,000", state.netAssetsText)
    }

    @Test
    fun theBodyOfTheViewGivesTheGroupTitleOnlyWhenARowIsAPointsRow() {
        world.current("活存", 10_000)
        pointsAccount("點數", 1_234)
        val withGroup = home.load().let { homeView(it, loading = false, loadFailed = false, holdLoading = false).body }
        val plain = HomeBody.Accounts(listOf(HomeAccount("玉山", "活存", "NT$ 1")))

        assertEquals("點數", (withGroup as HomeBody.Accounts).pointsGroupTitle)
        assertEquals(listOf("活存"), withGroup.otherRows.map { it.name })
        assertEquals(listOf("點數"), withGroup.pointsRows.map { it.name })
        assertNull(plain.pointsGroupTitle)
        assertEquals(listOf("玉山"), plain.otherRows.map { it.name })
        assertTrue(plain.pointsRows.isEmpty())
    }

    // ---- 情境: 進入首頁 ----

    @Test
    fun aLoadWithAccountsShowsTheThreeFiguresAndTheAccountList() {
        world.current("活存", 10_000)

        val view = homeView(home.load(), loading = false, loadFailed = false, holdLoading = false)

        assertEquals("NT$ 10,000", view.totalText)
        assertEquals("NT$ 0", view.creditCardUnpaidText)
        assertEquals("NT$ 10,000", view.netAssetsText)
        assertEquals(listOf("活存"), (view.body as HomeBody.Accounts).rows.map { it.name })
        assertNull((view.body as HomeBody.Accounts).pointsGroupTitle)
    }

    @Test
    fun aLoadWithNoAccountAtAllShowsTheThreeFiguresNtZeroAndTheEmptyMessageWithoutAList() {
        val view = homeView(home.load(), loading = false, loadFailed = false, holdLoading = false)

        assertEquals("NT$ 0", view.totalText)
        assertEquals("NT$ 0", view.creditCardUnpaidText)
        assertEquals("NT$ 0", view.netAssetsText)
        assertEquals(HomeBody.Empty("尚無帳戶，請先新增帳戶"), view.body)
    }

    @Test
    fun whenEveryAccountIsArchivedTheHomeShowsTheEmptyMessageAndTheThreeFiguresNtZero() {
        world.archive(world.current("活存", 10_000))

        val view = homeView(home.load(), loading = false, loadFailed = false, holdLoading = false)

        assertEquals(HomeBody.Empty("尚無帳戶，請先新增帳戶"), view.body)
        assertEquals(listOf("NT$ 0", "NT$ 0", "NT$ 0"), listOf(view.totalText, view.creditCardUnpaidText, view.netAssetsText))
    }

    @Test
    fun aLoadWithOnlyPointsAccountsShowsTheThreeFiguresNtZeroAndOnlyTheGroupWithoutTheEmptyMessage() {
        pointsAccount("商店會員點數", 1_234)

        val view = homeView(home.load(), loading = false, loadFailed = false, holdLoading = false)
        val body = view.body as HomeBody.Accounts

        assertEquals(listOf("NT$ 0", "NT$ 0", "NT$ 0"), listOf(view.totalText, view.creditCardUnpaidText, view.netAssetsText))
        assertEquals("點數", body.pointsGroupTitle)
        assertEquals(listOf("商店會員點數"), body.pointsRows.map { it.name })
        assertEquals("1,234 點", body.pointsRows.single().balanceText)
        assertTrue(body.otherRows.isEmpty())
    }

    @Test
    fun aLoadWithAnAccountBelowItsMinimumBalanceKeepsTheMarkAndShowsTheNewFigures() {
        val low = world.accounts.create("存款", AccountType.CURRENT, 500, minimumBalance = 1_000)
        card(low, "卡一", initialUnpaid = 100)

        val state = home.load()

        assertTrue(state.row("存款").belowMinimum)
        assertEquals("餘額低於存款下限", state.row("存款").warningHint)
        assertEquals("NT$ 100", state.creditCardUnpaidText)
        assertEquals("NT$ 400", state.netAssetsText)
    }

    @Test
    fun theFrameWithANegativeForeignBalanceAndAnOverpaidCardGivesTheFiguresOfTheFrame() {
        // Frame 244-212: 總資產 NT$ 218,270, 信用卡未繳 -NT$ 200, 淨資產 NT$ 218,470.
        val savings = world.current("活存", 218_270 - 2_520 + 38_400)
        world.usd("美元", -120_000, "32.00")
        world.cash("日本旅遊現金", 2_520)
        world.cardRefund(card(savings, "卡一"), 200, day(2026, 11, 2))

        val state = home.load()

        assertEquals("NT$ 218,270", state.totalText)
        assertEquals("-NT$ 200", state.creditCardUnpaidText)
        assertEquals("NT$ 218,470", state.netAssetsText)
        assertEquals("-USD 1,200.00", state.row("美元").balanceText)
        assertEquals("約 -NT$ 38,400", state.row("美元").twdValueText)
    }

    // ---- 情境: 載入失敗 ----

    @Test
    fun aFirstLoadThatFailsShowsNoFiguresNoListAndTheQueryFailureMessage() {
        world.current("活存", 10_000)
        cardStore.failReads = true
        val model = HomePageModel()
        model.beginLoad()

        val end = model.load { home.load() }
        val view = end.page.view(holdLoading = false)

        assertEquals(HomeBody.Unavailable, view.body)
        assertEquals(listOf("—", "—", "—"), listOf(view.totalText, view.creditCardUnpaidText, view.netAssetsText))
        assertFalse(view.showsUnreconciledHint)
        assertEquals("查詢失敗，請重新操作。", end.message?.message)
    }

    @Test
    fun aFailedReadOfTheReconciliationAlsoFailsTheLoadWithTheQueryFailureMessage() {
        world.current("活存", 10_000)
        entryStore.failReads = true
        val model = HomePageModel()
        model.beginLoad()

        val end = model.load { home.load() }

        assertEquals(HomeBody.Unavailable, end.page.view(holdLoading = false).body)
        assertEquals("查詢失敗，請重新操作。", end.message?.message)
    }

    @Test
    fun aFailedLaterLoadKeepsTheEarlierFiguresTheListAndTheHintWithTheQueryFailureMessage() {
        val savings = world.current("活存", 10_000)
        card(savings, "卡一", initialUnpaid = 1_000)
        pointsAccount("點數", 1_234)
        val model = HomePageModel()
        model.beginLoad()
        model.load { home.load() }
        cardStore.failReads = true
        model.beginLoad()

        val end = model.load { home.load() }
        val view = end.page.view(holdLoading = false)

        assertEquals("查詢失敗，請重新操作。", end.message?.message)
        assertEquals(listOf("NT$ 10,000", "NT$ 1,000", "NT$ 9,000"), listOf(view.totalText, view.creditCardUnpaidText, view.netAssetsText))
        assertEquals(listOf("活存", "點數"), (view.body as HomeBody.Accounts).rows.map { it.name })
        assertEquals("點數", view.body.pointsGroupTitle)
        assertTrue(view.showsUnreconciledHint)
    }

    @Test
    fun aLoadThatWorksAfterAFailureReplacesTheContentWithTheNewFigures() {
        val savings = world.current("活存", 10_000)
        card(savings, "卡一", initialUnpaid = 1_000)
        val model = HomePageModel()
        model.beginLoad()
        cardStore.failReads = true
        model.load { home.load() }
        cardStore.failReads = false
        model.beginLoad()

        val end = model.load { home.load() }
        val view = end.page.view(holdLoading = false)

        assertNull(end.message)
        assertEquals("NT$ 1,000", view.creditCardUnpaidText)
        assertEquals("NT$ 9,000", view.netAssetsText)
    }

    // ---- 補建週期紀錄: the figures wait for the catch-up of the app start ----

    @Test
    fun whileTheCatchUpOfTheAppStartRunsTheAreaIsLoadingAndTheThreeFiguresAndTheHintAreHidden() {
        world.current("活存", 10_000)
        val content = home.load()

        val view = homeView(content, loading = false, loadFailed = false, holdLoading = true)

        assertEquals(HomeBody.Loading, view.body)
        assertEquals(listOf("—", "—", "—"), listOf(view.totalText, view.creditCardUnpaidText, view.netAssetsText))
        assertFalse(view.showsUnreconciledHint)
    }

    @Test
    fun whenTheCatchUpEndsTheHomeShowsTheThreeFiguresAndTheList() {
        val savings = world.current("活存", 10_000)
        card(savings, "卡一", initialUnpaid = 1_000)
        val page = HomePageState()
        val during = page.view(holdLoading = true)

        val after = pageAfterLoad().view(holdLoading = false)

        assertEquals(HomeBody.Loading, during.body)
        assertEquals(listOf("NT$ 10,000", "NT$ 1,000", "NT$ 9,000"), listOf(after.totalText, after.creditCardUnpaidText, after.netAssetsText))
        assertEquals(listOf("活存"), (after.body as HomeBody.Accounts).rows.map { it.name })
    }

    @Test
    fun theFirstOpenOfTheHomeShowsLoadingWithDashesAndNoHintBeforeAnyLoadEnds() {
        val view = HomePageState().view(holdLoading = false)

        assertEquals(HomeBody.Loading, view.body)
        assertEquals(listOf("—", "—", "—"), listOf(view.totalText, view.creditCardUnpaidText, view.netAssetsText))
        assertFalse(view.showsUnreconciledHint)
    }

    @Test
    fun aSecondLoadReadsTheRecordsAddedAfterTheFirstLoad() {
        val savings = world.current("活存", 10_000)
        val card = card(savings, "卡一")
        val model = HomePageModel()
        model.beginLoad()
        model.load { home.load() }
        world.cardExpense(card, 700, day(2026, 11, 4))
        model.beginLoad()

        val view = model.load { home.load() }.page.view(holdLoading = false)

        assertEquals("NT$ 700", view.creditCardUnpaidText)
        assertEquals("NT$ 9,300", view.netAssetsText)
    }

    // ---- 頁面操作: the hint 上個月尚未對帳 ----

    @Test
    fun theHintTextIsLastMonthNotReconciled() {
        assertEquals("上個月尚未對帳", HomeModel.UNRECONCILED_HINT)
    }

    @Test
    fun theHintShowsWhenOneCardOfLastMonthIsNotReconciled() {
        val savings = world.current("活存", 10_000)
        val card = card(savings, "卡一")
        world.reconcile(savings, october)

        val state = home.load()

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
        assertTrue(state.lastMonthUnreconciled)
        assertTrue(homeView(state, loading = false, loadFailed = false, holdLoading = false).showsUnreconciledHint)
    }

    @Test
    fun theHintShowsWhenOneAccountOfLastMonthIsNotReconciled() {
        world.current("活存", 10_000)
        val cash = world.cash("現金", 300)
        world.reconcile(cash, october)

        assertTrue(home.load().lastMonthUnreconciled)
    }

    @Test
    fun theHintHidesWhenEveryObjectOfLastMonthIsReconciled() {
        val savings = world.current("活存", 10_000)
        world.cash("現金", 300)
        card(savings, "卡一")
        reconcileEveryObjectOfOctober()

        val state = home.load()

        assertFalse(state.lastMonthUnreconciled)
        assertFalse(homeView(state, loading = false, loadFailed = false, holdLoading = false).showsUnreconciledHint)
    }

    @Test
    fun theHintHidesWhenThereIsNoObjectToReconcile() {
        assertFalse(home.load().lastMonthUnreconciled)
    }

    @Test
    fun aPointsAccountIsNoObjectSoOnlyPointsAccountsShowNoHint() {
        pointsAccount("點數", 1_234)

        assertFalse(home.load().lastMonthUnreconciled)
    }

    @Test
    fun aPointsAccountDoesNotChangeTheHintWhenTheOtherObjectsAreReconciled() {
        world.current("活存", 10_000)
        reconcileEveryObjectOfOctober()
        pointsAccount("點數", 1_234)

        assertFalse(home.load().lastMonthUnreconciled)
    }

    @Test
    fun anArchivedAccountAndAnArchivedCardAreNoObjectsAndDoNotChangeTheHint() {
        val kept = world.current("活存 A", 10_000)
        val archivedAccount = world.current("活存 B", 10_000)
        val archivedCard = card(kept, "卡一")
        world.reconcile(kept, october)
        world.archive(archivedCard)
        world.archive(archivedAccount)

        assertFalse(home.load().lastMonthUnreconciled)
    }

    @Test
    fun whenOnlyAnArchivedObjectIsNotReconciledTheHintHidesAndItShowsAgainAfterTheRestore() {
        val kept = world.current("活存 A", 10_000)
        val other = world.current("活存 B", 10_000)
        world.reconcile(kept, october)
        world.archive(other)

        val whileArchived = home.load().lastMonthUnreconciled
        world.restore(other)
        val afterRestore = home.load().lastMonthUnreconciled

        assertFalse(whileArchived)
        assertTrue(afterRestore)
    }

    @Test
    fun onlyTheLastMonthCountsAndTheCurrentMonthAndEarlierMonthsDoNotShowTheHint() {
        val savings = world.current("活存", 10_000)
        world.reconcile(savings, october)
        // The current month 2026/11 and the month before the last one 2026/09 are not reconciled.

        assertFalse(home.load().lastMonthUnreconciled)
    }

    @Test
    fun theLastMonthOfJanuaryIsDecemberOfTheYearBefore() {
        world.today = day(2027, 1, 15)
        val savings = world.current("活存", 10_000)
        world.reconcile(savings, month(2026, 12))
        val whenReconciled = home.load().lastMonthUnreconciled
        world.cancel(world.target(savings), month(2026, 12))
        val whenCancelled = home.load().lastMonthUnreconciled

        assertFalse(whenReconciled)
        assertTrue(whenCancelled)
    }

    @Test
    fun theHintFollowsTheDateOfToday() {
        val savings = world.current("活存", 10_000)
        world.reconcile(savings, october)
        val inNovember = home.load().lastMonthUnreconciled
        world.today = day(2026, 12, 1)
        val inDecember = home.load().lastMonthUnreconciled

        assertFalse(inNovember)
        assertTrue(inDecember)
    }

    @Test
    fun aRecordInLastMonthThatChangesAReconciledAccountBringsTheHintBack() {
        val savings = world.current("活存", 10_000)
        world.reconcile(savings, october)
        val before = home.load().lastMonthUnreconciled
        world.income(savings, 500, day(2026, 10, 20))

        val after = home.load().lastMonthUnreconciled

        assertFalse(before)
        assertTrue(after)
    }

    @Test
    fun theHintIsHiddenWhileTheAreaLoadsAndAfterAFirstFailedLoad() {
        world.current("活存", 10_000)
        val state = home.load()

        val whileLoading = homeView(state, loading = true, loadFailed = false, holdLoading = true)
        val firstLoadStillRunning = homeView(null, loading = true, loadFailed = false, holdLoading = false)
        val firstLoadFailed = homeView(null, loading = false, loadFailed = true, holdLoading = false)

        assertTrue(state.lastMonthUnreconciled)
        assertFalse(whileLoading.showsUnreconciledHint)
        assertFalse(firstLoadStillRunning.showsUnreconciledHint)
        assertFalse(firstLoadFailed.showsUnreconciledHint)
    }

    @Test
    fun theHintShowsOnTheEarlierContentWhileAReloadRuns() {
        world.current("活存", 10_000)
        val state = home.load()

        val view = homeView(state, loading = true, loadFailed = false, holdLoading = false)

        assertTrue(view.showsUnreconciledHint)
        assertEquals("NT$ 10,000", view.totalText)
    }

    @Test
    fun withNoAccountTheHomeShowsTheEmptyMessageAndNoHint() {
        val view = homeView(home.load(), loading = false, loadFailed = false, holdLoading = false)

        assertEquals(HomeBody.Empty("尚無帳戶，請先新增帳戶"), view.body)
        assertFalse(view.showsUnreconciledHint)
    }

    // ---- 空路徑: the model without the card and the reconciliation sources keeps the earlier behaviour ----

    @Test
    fun aHomeModelWithoutTheCardAndReconciliationSourcesShowsNoCardAmountAndNoHint() {
        val savings = world.current("活存", 10_000)
        card(savings, "卡一", initialUnpaid = 1_000)
        val plain = HomeModel(AccountListModel(world.accounts, world.balances))

        val state = plain.load()

        assertEquals("NT$ 0", state.creditCardUnpaidText)
        assertEquals("NT$ 10,000", state.netAssetsText)
        assertNull(state.row("活存").cardUnpaidText)
        assertFalse(state.lastMonthUnreconciled)
    }

    @Test
    fun aHomeStateBuiltWithTheTwoOldArgumentsKeepsTheNetAssetsEqualToTheTotal() {
        val state = HomeState("NT$ 100", listOf(HomeAccount("現金", "隨身現金", "NT$ 100")))

        assertEquals("NT$ 0", state.creditCardUnpaidText)
        assertEquals("NT$ 100", state.netAssetsText)
        assertNull(state.pointsGroupTitle)
        assertFalse(state.lastMonthUnreconciled)
    }
}
