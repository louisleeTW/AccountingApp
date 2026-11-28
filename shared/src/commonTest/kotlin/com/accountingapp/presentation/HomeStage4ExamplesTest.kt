package com.accountingapp.presentation

import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.reconciliation.ReconciliationService
import com.accountingapp.domain.reconciliation.ReconciliationWorld
import com.accountingapp.domain.reconciliation.day
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The worked examples of the specification of the stage-4 home (首頁總覽-首頁.md 計算規則, 純資料, 補建週期紀錄; 信用卡.md 未繳金額,
 * 信用卡的性質), with the values of the examples written out as the user sees them. The rules themselves are asserted with other
 * numbers in [HomeStage4Test]; here each example gives its numbers and its text as the specification states them.
 */
class HomeStage4ExamplesTest {
    private val world = ReconciliationWorld(today = day(2026, 11, 25))
    private val unpaid = CardUnpaidService(world.cardRepo, world.transactionRepo, world.paymentRepo)
    private val reconciliation = ReconciliationService(
        repository = world.entryStore, accounts = world.accountRepo, cards = world.cardRepo, categories = world.categoryRepo,
        transactionRecords = world.transactionRepo, payments = world.paymentRepo, pointsRecords = world.pointsRepo,
        transactions = world.transactions,
    )
    private val home = HomeModel(AccountListModel(world.accounts, world.balances), unpaid, reconciliation) { world.today }

    private fun HomeState.row(name: String): HomeAccount = accounts.first { it.name == name }

    private fun figures(state: HomeState) = listOf(state.totalText, state.creditCardUnpaidText, state.netAssetsText)

    // ---- 計算規則, 金額格式: a negative 淨資產 ----

    @Test
    fun aCardUnpaidOfNt2200AgainstTheTotalAssetsOfNt1000GivesTheNetAssetsMinusNt1200() {
        val savings = world.current("活存", 1_000)
        world.card(savings, "卡A", initialUnpaid = 2_200)

        val state = home.load()

        assertEquals(listOf("NT$ 1,000", "NT$ 2,200", "-NT$ 1,200"), figures(state))
    }

    // ---- 計算規則, 信用卡.md 未繳金額: the sum counts the active cards and every date ----

    @Test
    fun theCardUnpaidIsNt1300WithAnArchivedCardAndARecordAfterTodayAndNt1800WhenTheArchivedCardIsRestored() {
        val savings = world.current("活存", 10_000)
        val cardA = world.card(savings, "卡A", initialUnpaid = 1_000)
        val cardB = world.card(savings, "卡B", initialUnpaid = 500)
        val cardC = world.card(savings, "卡C")
        world.archive(cardB)
        world.cardExpense(cardC, 300, day(2026, 12, 10))

        val before = home.load()
        world.restore(cardB)
        val after = home.load()

        assertEquals("NT$ 1,300", before.creditCardUnpaidText)
        assertEquals("NT$ 8,700", before.netAssetsText)
        assertEquals("NT$ 1,800", after.creditCardUnpaidText)
        assertEquals("NT$ 8,200", after.netAssetsText)
        // The card page of the same cards shows the same unpaid amounts.
        assertEquals(
            listOf(1_000L, 500L, 300L),
            listOf(cardA, cardB, cardC).map { unpaid.of(it.id, world.today).unpaid },
        )
    }

    @Test
    fun aCardExpenseDatedAfterTodayRaisesTheCardUnpaidOfTheHomeAndTheRowOfItsAccount() {
        val savings = world.current("活存", 10_000)
        val card = world.card(savings, "卡C")
        world.cardExpense(card, 300, day(2026, 12, 10))

        val state = home.load()

        assertEquals("NT$ 300", state.creditCardUnpaidText)
        assertEquals("NT$ 300", state.row("活存").cardUnpaidText)
        assertEquals("NT$ 10,000", state.totalText)
    }

    // ---- 信用卡的性質, 計算規則: how the three figures move ----

    @Test
    fun aCardExpenseOfNt1200RaisesTheCardUnpaidAndLowersTheNetAssetsAndAPaymentOfNt500LowersTheTotalAssetsAndTheCardUnpaidOnly() {
        val savings = world.current("活存", 10_000)
        val card = world.card(savings, "卡A")

        val step1 = figures(home.load())
        world.cardExpense(card, 1_200, day(2026, 11, 4))
        val step2 = figures(home.load())
        world.pay(card, 500, day(2026, 11, 4), savings)
        val step3 = figures(home.load())

        assertEquals(listOf("NT$ 10,000", "NT$ 0", "NT$ 10,000"), step1)
        assertEquals(listOf("NT$ 10,000", "NT$ 1,200", "NT$ 8,800"), step2)
        assertEquals(listOf("NT$ 9,500", "NT$ 700", "NT$ 8,800"), step3)
    }

    // ---- 純資料: 帳戶的信用卡未繳 ----

    @Test
    fun eachAccountRowShowsTheUnpaidSumOfItsActiveCardsAndTheSumOfThePageIsNt1943() {
        val bankA = world.current("Bank A", 10_000)
        world.current("Bank B", 10_000)
        val bankC = world.current("Bank C", 10_000)
        val bankD = world.current("Bank D", 10_000)
        world.card(bankA, "卡1", initialUnpaid = 1_343)
        world.archive(world.card(bankA, "卡2", initialUnpaid = 500))
        world.archive(world.card(bankC, "卡3", initialUnpaid = 700))
        world.card(bankD, "卡4", initialUnpaid = 1_000)
        // 卡5 is overpaid: a refund of 400 on a card without an initial unpaid amount makes its unpaid amount -400.
        world.cardRefund(world.card(bankD, "卡5"), 400, day(2026, 11, 2))
        world.accounts.create("Points A", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 1_234)

        val state = home.load()

        assertEquals("NT$ 1,343", state.row("Bank A").cardUnpaidText)
        assertNull(state.row("Bank B").cardUnpaidText)
        assertNull(state.row("Bank C").cardUnpaidText)
        assertEquals("NT$ 600", state.row("Bank D").cardUnpaidText)
        assertNull(state.row("Points A").cardUnpaidText)
        assertEquals("NT$ 1,943", state.creditCardUnpaidText)
    }

    // ---- 補建週期紀錄: the account area waits for the catch-up of the app start ----

    @Test
    fun theViewIsLoadingWithNoFigureWhileTheHoldIsOnThenShowsNt10000Nt1343AndNt8657AndKeepsThemAfterAReturnToTheForeground() {
        val savings = world.current("活存", 10_000)
        world.card(savings, "卡A", initialUnpaid = 1_343)
        val model = HomePageModel()
        model.beginLoad()
        val page = model.load { home.load() }.page

        val holdOn = page.view(holdLoading = true)
        val holdOff = page.view(holdLoading = false)
        val loadedLoading = model.state.loading
        // The return to the foreground starts a reload: the page is loading again, and the earlier content stays.
        model.beginLoad()
        val reloading = model.state.loading
        val returned = model.state.view(holdLoading = false)

        assertFalse(loadedLoading)
        assertTrue(reloading)
        assertEquals(HomeBody.Loading, holdOn.body)
        assertEquals(listOf("—", "—", "—"), listOf(holdOn.totalText, holdOn.creditCardUnpaidText, holdOn.netAssetsText))
        assertEquals(listOf("NT$ 10,000", "NT$ 1,343", "NT$ 8,657"), listOf(holdOff.totalText, holdOff.creditCardUnpaidText, holdOff.netAssetsText))
        assertEquals(listOf("活存"), (holdOff.body as HomeBody.Accounts).rows.map { it.name })
        assertEquals(holdOff, returned)
        assertTrue(returned.body is HomeBody.Accounts)
        assertEquals(listOf("NT$ 10,000", "NT$ 1,343", "NT$ 8,657"), listOf(returned.totalText, returned.creditCardUnpaidText, returned.netAssetsText))
    }

    @Test
    fun aFirstLoadThatFailedShowsNoFigureAndTheFailureStateWhenTheHoldEnds() {
        val savings = world.current("活存", 10_000)
        world.card(savings, "卡A", initialUnpaid = 1_343)
        val model = HomePageModel()
        model.beginLoad()

        val end = model.load { throw IllegalStateException("database cannot open") }
        val view = end.page.view(holdLoading = false)

        assertEquals(HomeBody.Unavailable, view.body)
        assertEquals(listOf("—", "—", "—"), listOf(view.totalText, view.creditCardUnpaidText, view.netAssetsText))
        assertEquals("查詢失敗，請重新操作。", end.message?.message)
    }

    // ---- 計算規則: the total assets keeps its stage-3 rule ----

    @Test
    fun theTotalAssetsIsNt13100AndNt18100WhenTheArchivedFixedDepositIsRestoredAndNt13100WhenItIsArchivedAgain() {
        world.current("活存", 10_000)
        world.usd("美元", 10_000, "31.00")
        world.accounts.create("Points A", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 1_234)
        val oldA = world.accounts.create("Old A", AccountType.FIXED_DEPOSIT, 5_000)
        world.archive(oldA)

        val archived = home.load()
        world.restore(oldA)
        val restored = home.load()
        world.archive(oldA)
        val archivedAgain = home.load()

        assertEquals(listOf("NT$ 13,100", "NT$ 0", "NT$ 13,100"), figures(archived))
        assertEquals(listOf("NT$ 18,100", "NT$ 0", "NT$ 18,100"), figures(restored))
        assertEquals(listOf("NT$ 13,100", "NT$ 0", "NT$ 13,100"), figures(archivedAgain))
    }
}
