package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the month screen needs from `:shared` to wire the switch 清單 / 圖表 to the two page models (月度檢視-月份清單 篩選: 檢視; 情境:
 * 點擊紀錄列, 載入與切換月份): the list shows the month of the switch, a reload of the shown view, and the texts of the Loading cards.
 */
class MonthlyScreenWiringTest {
    private val deviceToday = CalendarDate(2026, 10, 28)
    private val october = YearMonth(2026, 10)
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = HookedRecords(InMemoryTransactionRepository())
    private val storeRepo = InMemoryStoreRepository()
    private val cash = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository()).create("現金", AccountType.CASH, 0)
    private val food = CategoryService(categoryRepo).add(CategoryType.EXPENSE, "餐飲")
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = storeRepo)
    private val page = MonthlyPageModel(MonthlyViewModel(MonthlyService(transactionRepo, categoryRepo, accountRepo, storeRepo))) { deviceToday }

    private fun spend(year: Int, month: Int, day: Int, amount: Long) =
        transactions.add(TransactionDraft(TransactionType.EXPENSE, CalendarDate(year, month, day), amount, cash.id, categoryId = food.id))

    @Test
    fun theListShowsAnotherMonthThanItsLastOneWhenTheSwitchAsksForIt() {
        spend(2026, 8, 5, 70)
        page.open()
        page.load()

        val loading = page.show(YearMonth(2026, 8))
        val loaded = page.load()

        assertTrue(loading.loading)
        assertEquals(YearMonth(2026, 8), loading.month)
        assertFalse(loaded.loading)
        assertEquals(YearMonth(2026, 8), loaded.month)
        assertEquals(1, loaded.content?.records?.size)
    }

    @Test
    fun aReadThatEndsAfterAShowOfAnotherMonthChangesNothing() {
        page.open()
        page.show(YearMonth(2026, 7))
        // The month switch comes while the read of July runs: the hook runs inside the read.
        transactionRepo.onRead = { page.show(YearMonth(2026, 6)) }

        val late = page.load()

        assertTrue(late.loading)
        assertEquals(YearMonth(2026, 6), late.month)
        assertNull(late.content)
        assertEquals(late, page.state)
    }

    @Test
    fun theReadOfTheMonthThatTheLastShowAskedForEndsTheLoadingOfThatMonth() {
        spend(2026, 6, 5, 70)
        page.open()
        page.show(YearMonth(2026, 7))
        transactionRepo.onRead = { page.show(YearMonth(2026, 6)) }
        page.load()

        val loaded = page.load()

        assertFalse(loaded.loading)
        assertEquals(YearMonth(2026, 6), loaded.month)
        assertEquals(1, loaded.content?.records?.size)
        assertEquals(loaded, page.state)
    }

    @Test
    fun theReloadOfTheSwitchLoadsTheShownViewAgainWithTheSameMonthAndANewTicket() {
        val switch = MonthlyViewSwitch { deviceToday }
        switch.nextMonth()
        val ticket = switch.state.loads.getValue(MonthlyView.LIST)
        switch.settle(MonthlyView.LIST, YearMonth(2026, 11), ticket)

        val state = switch.reload()

        assertEquals(MonthlyView.LIST, state.view)
        assertEquals(YearMonth(2026, 11), state.month)
        assertEquals(setOf(MonthlyView.LIST), state.loads.keys)
        assertTrue(state.loads.getValue(MonthlyView.LIST) > ticket)
    }

    @Test
    fun theReloadOfTheChartsViewLoadsOnlyTheChartsAndKeepsTheRunningLoadOfTheList() {
        val switch = MonthlyViewSwitch { deviceToday }
        val list = switch.state.loads.getValue(MonthlyView.LIST)
        switch.select(MonthlyView.CHARTS)
        val charts = switch.state.loads.getValue(MonthlyView.CHARTS)

        val state = switch.reload()

        assertEquals(list, state.loads[MonthlyView.LIST])
        assertTrue(state.loads.getValue(MonthlyView.CHARTS) > charts)
    }

    @Test
    fun anEndOfTheLoadBeforeTheReloadChangesNothingAndTheEndOfTheReloadEndsIt() {
        val switch = MonthlyViewSwitch { deviceToday }
        val first = switch.state.loads.getValue(MonthlyView.LIST)
        val reloaded = switch.reload()

        assertTrue(switch.settle(MonthlyView.LIST, october, first).isLoading)
        assertFalse(switch.settle(MonthlyView.LIST, october, reloaded.loads.getValue(MonthlyView.LIST)).isLoading)
    }

    @Test
    fun theLoadingCardsOfTheListViewUseTheTextsOfTheFrame() {
        assertEquals("分類月度合計", MonthlyScreenTexts.TOTALS_LOADING_TITLE)
        assertEquals("紀錄清單", MonthlyScreenTexts.RECORDS)
        assertEquals("Loading…", MonthlyScreenTexts.LOADING_TEXT)
    }

    /** A record repository that runs one action when the next read starts, as a tap that comes while a read runs. */
    private class HookedRecords(private val inner: TransactionRepository) : TransactionRepository by inner {
        var onRead: (() -> Unit)? = null

        override fun getAllWithItems(): List<Transaction> {
            val hook = onRead
            onRead = null
            hook?.invoke()
            return inner.getAllWithItems()
        }
    }
}
