package com.accountingapp.app

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.MonthlyPageModel
import com.accountingapp.presentation.MonthlyViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The entry of the month list and the steps that follow it (月度檢視-月份清單 情境: 載入與切換月份, 查詢失敗, 點擊紀錄列). The screen
 * forwards to [MonthlyPageSession], so each decision here is the one that the screen runs.
 */
class MonthlyPageSessionTest {
    private val today = CalendarDate(2026, 11, 21)
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val storeRepo = InMemoryStoreRepository()
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = storeRepo)
    private val food = CategoryService(categoryRepo).add(CategoryType.EXPENSE, "餐飲")
    private val cash: Account = AccountService(accountRepo).create("隨身現金", AccountType.CASH, 0)
    private val keeper = MonthlyPageKeeper()
    private val messages = mutableListOf<Pair<String, Boolean>>()
    private var databaseOpens = true
    private var modelsCreated = 0

    private fun spend(year: Int, month: Int, day: Int, amount: Long) = transactions.add(
        TransactionDraft(TransactionType.EXPENSE, CalendarDate(year, month, day), amount, cash.id, categoryId = food.id),
    )

    private fun session(reloadKey: Int = 0) = MonthlyPageSession(
        keeper = keeper,
        today = { today },
        createModel = {
            check(databaseOpens) { "database cannot open" }
            modelsCreated++
            MonthlyPageModel(MonthlyViewModel(MonthlyService(transactionRepo, categoryRepo, accountRepo, storeRepo)), today = { today })
        },
        read = { it.read() },
        onMessage = { text, error -> messages += text to error },
        reloadKey = reloadKey,
    )

    private fun drawn(session: MonthlyPageSession): String {
        val page = session.page
        val area = when (val body = monthBody(page)) {
            MonthBody.Loading -> "loading"
            MonthBody.Nothing -> "nothing"
            is MonthBody.Empty -> "empty"
            is MonthBody.Content -> "content:${body.state.records.size}"
        }
        return "${page.monthText}|$area|${page.message?.message ?: "-"}"
    }

    @Test
    fun theEntryOpensTheCurrentMonthAndReadsIt() {
        spend(2026, 11, 3, 120)
        val session = session()

        runBlocking { session.enter(returning = false) }

        assertEquals("2026/11|content:1|-", drawn(session))
        assertEquals(emptyList(), messages)
    }

    @Test
    fun theEntryKeepsTheModelSoThatTheReturnFromTheRecordEditReadsTheMonthThatWasSelected() {
        spend(2026, 10, 15, 80)
        val first = session()
        runBlocking {
            first.enter(returning = false)
            first.act({ previous() }, returning = false)
        }
        assertEquals("2026/10|content:1|-", drawn(first))
        assertNotNull(keeper.model)

        val back = session()
        runBlocking { back.enter(returning = true) }

        assertEquals("2026/10|content:1|-", drawn(back))
        assertEquals(1, modelsCreated)
    }

    @Test
    fun anEntryThatIsNotTheReturnOpensTheCurrentMonthAgain() {
        spend(2026, 10, 15, 80)
        val first = session()
        runBlocking {
            first.enter(returning = false)
            first.act({ previous() }, returning = false)
        }

        val again = session()
        runBlocking { again.enter(returning = false) }

        assertEquals("2026/11|empty|-", drawn(again))
    }

    @Test
    fun aDatabaseThatCannotOpenGivesTheStoppedPageAndTheMessageAndNoKeptModel() {
        databaseOpens = false
        val session = session()

        runBlocking { session.enter(returning = false) }

        assertEquals("2026/11|nothing|查詢失敗，請重新操作。", drawn(session))
        assertEquals(listOf("查詢失敗，請重新操作。" to true), messages)
        assertNull(session.screen)
        assertNull(keeper.model)
    }

    @Test
    fun aTapOnTheSwitcherAfterAFailedEntryTriesTheEntryAgainAndThenSwitches() {
        spend(2026, 10, 15, 80)
        databaseOpens = false
        val session = session()
        runBlocking { session.enter(returning = false) }
        databaseOpens = true

        runBlocking { session.act({ previous() }, returning = false) }

        assertEquals("2026/10|content:1|-", drawn(session))
        assertNotNull(session.screen)
    }

    @Test
    fun aTapAfterAFailedEntryThatFailsAgainStaysOnTheStoppedPageWithTheMessage() {
        databaseOpens = false
        val session = session()
        runBlocking {
            session.enter(returning = false)
            session.act({ previous() }, returning = false)
        }

        assertEquals("2026/11|nothing|查詢失敗，請重新操作。", drawn(session))
        assertEquals(2, messages.size)
    }

    @Test
    fun aCancelledEntryShowsNoFailureMessage() {
        val cancelled = MonthlyPageSession(
            keeper, { today }, { throw CancellationException("left the page") }, { it.read() }, { text, error -> messages += text to error }, 0,
        )

        assertFailsWith<CancellationException> { runBlocking { cancelled.enter(returning = false) } }

        assertEquals(emptyList(), messages)
        assertNull(cancelled.screen)
    }

    // ---- the reload key (a catch-up that generated records, a tap on the tab) ----

    @Test
    fun aNewReloadKeyReadsTheMonthInViewAgain() {
        spend(2026, 10, 15, 80)
        val session = session(reloadKey = 0)
        runBlocking {
            session.enter(returning = false)
            session.act({ previous() }, returning = false)
        }
        spend(2026, 10, 16, 90)

        runBlocking { session.onReloadKey(1, returning = false) }

        assertEquals("2026/10|content:2|-", drawn(session))
    }

    @Test
    fun theSameReloadKeyReadsNothingAgain() {
        spend(2026, 11, 3, 120)
        val session = session(reloadKey = 3)
        runBlocking { session.enter(returning = false) }
        spend(2026, 11, 4, 130)

        runBlocking { session.onReloadKey(3, returning = false) }

        assertEquals("2026/11|content:1|-", drawn(session))
    }

    @Test
    fun aNewReloadKeyAfterAFailedEntryTriesTheEntryAgain() {
        spend(2026, 11, 3, 120)
        databaseOpens = false
        val session = session(reloadKey = 0)
        runBlocking { session.enter(returning = false) }
        databaseOpens = true

        runBlocking { session.onReloadKey(1, returning = false) }

        assertEquals("2026/11|content:1|-", drawn(session))
        assertNotNull(session.screen)
    }
}
