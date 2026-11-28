package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An account repository whose read can be told to fail, as when the database cannot open. */
private class FailingAccountRepository(private val inner: AccountRepository) : AccountRepository by inner {
    var failReads = false

    override fun getAll(): List<Account> {
        check(!failReads) { "read failed" }
        return inner.getAll()
    }
}

/**
 * The home page with foreign accounts (首頁總覽-首頁: 純資料, 計算規則, 情境). The total is in TWD; each row shows the
 * balance in the currency of the account, and a foreign account has a second line with its TWD value.
 */
class HomeStage3Test {
    private val accountRepo = FailingAccountRepository(InMemoryAccountRepository())
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val home = HomeModel(AccountListModel(accounts, BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())))
    private val food = categories.add(CategoryType.EXPENSE, "餐飲")

    private fun rate(text: String) = ExchangeRate.parse(text)

    private fun twdAccount(name: String, balance: Long, minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum)

    private fun usdAccount(name: String, balance: Long, initialRate: String = "31.00", minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum, currency = Currency.USD, initialRate = rate(initialRate))

    private fun spendUsd(account: Account, amount: Long, rateText: String) = transactions.add(
        TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 5), amount, account.id, categoryId = food.id, rate = rate(rateText)),
    )

    private fun HomeState.row(name: String): HomeAccount = accounts.first { it.name == name }

    // ---- 純資料: 總資產, 帳戶餘額, 新台幣約值 ----

    @Test
    fun aTwdAccountOf10000AndAUsdAccountOf100At31GiveATotalOf13100() {
        twdAccount("玉山", 10_000)
        usdAccount("美元", 10_000)

        assertEquals("NT$ 13,100", home.load().totalText)
    }

    @Test
    fun aUsdRowShowsTheBalanceInDollarsAndTheTwdValueOnASecondLine() {
        usdAccount("美元", 10_000)

        val row = home.load().row("美元")

        assertEquals("USD 100.00", row.balanceText)
        assertEquals("約 NT$ 3,100", row.twdValueText)
    }

    @Test
    fun aTwdRowHasNoSecondLine() {
        twdAccount("玉山", 10_000)

        val row = home.load().row("玉山")

        assertEquals("NT$ 10,000", row.balanceText)
        assertNull(row.twdValueText)
    }

    @Test
    fun aYenRowShowsWholeYenAndItsTwdValue() {
        accounts.create("日圓", AccountType.CASH, 12_000, currency = Currency.JPY, initialRate = rate("0.2155"))

        val row = home.load().row("日圓")

        assertEquals("JPY 12,000", row.balanceText)
        assertEquals("約 NT$ 2,586", row.twdValueText)
    }

    @Test
    fun aNegativeForeignBalanceShowsTheMinusBeforeTheCodeAndBeforeNtDollars() {
        usdAccount("美元", -1_200)

        val row = home.load().row("美元")

        assertEquals("-USD 12.00", row.balanceText)
        assertEquals("約 -NT$ 372", row.twdValueText)
        assertEquals("-NT$ 372", home.load().totalText)
    }

    @Test
    fun theLatestRateOfARecordChangesTheSecondLineAndTheTotal() {
        twdAccount("玉山", 10_000)
        val usd = usdAccount("美元", 10_000)
        spendUsd(usd, 5_000, "32.00")

        val state = home.load()

        assertEquals("USD 50.00", state.row("美元").balanceText)
        assertEquals("約 NT$ 1,600", state.row("美元").twdValueText)
        assertEquals("NT$ 11,600", state.totalText)
    }

    @Test
    fun anArchivedForeignAccountIsNotShownAndNotInTheTotalUntilItIsRestored() {
        twdAccount("玉山", 10_000)
        val usd = usdAccount("美元", 10_000)
        accounts.archive(usd.id)

        val hidden = home.load()
        assertEquals(listOf("玉山"), hidden.accounts.map { it.name })
        assertEquals("NT$ 10,000", hidden.totalText)

        accounts.unarchive(usd.id)
        val shown = home.load()
        assertEquals(listOf("玉山", "美元"), shown.accounts.map { it.name })
        assertEquals("NT$ 13,100", shown.totalText)
    }

    @Test
    fun withoutAnyShownAccountTheTotalIsZeroAndThePageShowsTheEmptyText() {
        val state = home.load()

        assertEquals("NT$ 0", state.totalText)
        assertTrue(state.isEmpty)
        assertEquals(HomeBody.Empty("尚無帳戶，請先新增帳戶"), homeView(state, loading = false, loadFailed = false, holdLoading = false).body)
    }

    // ---- 警示標記: the balance is compared in the currency of the account ----

    @Test
    fun aForeignAccountBelowItsMinimumInItsOwnCurrencyShowsTheWarningAndAtTheMinimumShowsNone() {
        usdAccount("低於", 9_999, minimum = 10_000)
        usdAccount("等於", 10_000, minimum = 10_000)
        usdAccount("沒有下限", 1, minimum = null)

        val state = home.load()

        assertTrue(state.row("低於").belowMinimum)
        assertEquals("餘額低於存款下限", state.row("低於").warningHint)
        assertFalse(state.row("等於").belowMinimum)
        assertNull(state.row("等於").warningHint)
        assertFalse(state.row("沒有下限").belowMinimum)
    }

    // ---- 情境: 進入首頁, 查詢失敗 ----

    private val queryFailure = ActionOutcome.Failure("查詢失敗，請重新操作。")

    @Test
    fun aGoodLoadShowsTheTotalAndTheRowsWithTheTwdValueLineAndNoMessage() {
        twdAccount("玉山", 10_000)
        usdAccount("美元", 10_000)
        val page = HomePageModel()
        page.beginLoad()

        val end = page.load { home.load() }

        assertNull(end.message)
        val view = end.page.view(holdLoading = false)
        assertEquals("NT$ 13,100", view.totalText)
        val rows = (view.body as HomeBody.Accounts).rows
        assertEquals(listOf("NT$ 10,000" to null, "USD 100.00" to "約 NT$ 3,100"), rows.map { it.balanceText to it.twdValueText })
    }

    @Test
    fun aFailedLoadAfterAGoodOneKeepsTheEarlierTotalAndRowsWithTheirTwdValueAndGivesTheMessage() {
        twdAccount("玉山", 10_000)
        usdAccount("美元", 10_000)
        val page = HomePageModel()
        page.beginLoad()
        val good = page.load { home.load() }
        page.beginLoad()
        accountRepo.failReads = true

        val end = page.load { home.load() }

        assertEquals(queryFailure, end.message)
        val view = end.page.view(holdLoading = false)
        assertEquals("NT$ 13,100", view.totalText)
        assertEquals(good.page.view(holdLoading = false).body, view.body)
        assertEquals("約 NT$ 3,100", (view.body as HomeBody.Accounts).rows.last().twdValueText)
    }

    @Test
    fun theFirstLoadThatFailsShowsNoTotalAndNoAccountListAndGivesTheMessage() {
        twdAccount("玉山", 10_000)
        usdAccount("美元", 10_000)
        val page = HomePageModel()
        page.beginLoad()
        accountRepo.failReads = true

        val end = page.load { home.load() }

        assertEquals(queryFailure, end.message)
        val view = end.page.view(holdLoading = false)
        assertEquals(HomeModel.NO_TOTAL_TEXT, view.totalText)
        assertEquals(HomeBody.Unavailable, view.body)
    }

    @Test
    fun aTwdValueThatDoesNotFitIn64BitsFailsTheLoadLikeAnyOtherQueryFailure() {
        // The services refuse a rate above 9,999.999999; a stored one is read as it is.
        val usd = usdAccount("美元", 99_999_999_999, initialRate = "1")
        accountRepo.save(usd.copy(initialRate = ExchangeRate.ofMicros(9_000_000_000_000_000_000L)))
        val page = HomePageModel()
        page.beginLoad()

        val end = page.load { home.load() }

        assertEquals(queryFailure, end.message)
        assertEquals(HomeBody.Unavailable, end.page.view(holdLoading = false).body)
    }

    @Test
    fun aLoadThatWorksAfterAFailureShowsTheNewRowsAndGivesNoMessage() {
        usdAccount("美元", 10_000)
        val page = HomePageModel()
        page.beginLoad()
        accountRepo.failReads = true
        page.load { home.load() }
        accountRepo.failReads = false
        twdAccount("玉山", 10_000)

        page.beginLoad()
        val end = page.load { home.load() }

        assertNull(end.message)
        assertFalse(end.page.loadFailed)
        assertEquals("NT$ 13,100", end.page.view(holdLoading = false).totalText)
    }
}
