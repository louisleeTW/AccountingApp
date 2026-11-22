package com.accountingapp.presentation

import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the home page keeps and shows when one load ends (首頁總覽-首頁, 情境: 進入首頁, 查詢失敗, 下拉重新整理). */
class HomeLoadResultTest {
    private val firstRows = listOf(HomeAccount("玉山", "活存", "NT$ 52,300"))
    private val first = HomeState("NT$ 52,300", firstRows)
    private val changedRows = listOf(HomeAccount("玉山", "活存", "NT$ 40,000"), HomeAccount("現金", "隨身現金", "NT$ 1,000"))
    private val changed = HomeState("NT$ 41,000", changedRows)

    private fun failingRead(): HomeState = throw IllegalStateException("database cannot open")

    @Test
    fun aNewPageIsLoadingWithNoContentAndNoFailure() {
        val model = HomePageModel()

        assertEquals(HomePageState(content = null, loading = true, loadFailed = false), model.state)
    }

    @Test
    fun aGoodLoadShowsTheTotalAndTheRowsWithoutAMessage() {
        val model = HomePageModel()
        model.beginLoad()

        val end = model.load { first }

        assertNull(end.message)
        assertFalse(end.page.loading)
        assertFalse(end.page.loadFailed)
        assertEquals("NT$ 52,300", end.page.view(holdLoading = false).totalText)
        assertEquals(HomeBody.Accounts(firstRows), end.page.view(holdLoading = false).body)
        assertEquals(end.page, model.state)
    }

    @Test
    fun aLoadThatFailsAfterAGoodOneKeepsTheEarlierTotalAndRowsAndGivesTheErrorMessage() {
        val model = HomePageModel()
        model.beginLoad()
        model.load { first }
        model.beginLoad()

        val end = model.load(::failingRead)

        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), end.message)
        assertFalse(end.page.loading)
        assertTrue(end.page.loadFailed)
        assertEquals("NT$ 52,300", end.page.view(holdLoading = false).totalText)
        assertEquals(HomeBody.Accounts(firstRows), end.page.view(holdLoading = false).body)
    }

    @Test
    fun aRefreshThatWorksAfterAFailureReplacesTheContentClearsTheFlagAndGivesNoMessage() {
        val model = HomePageModel()
        model.beginLoad()
        model.load { first }
        model.beginLoad()
        model.load(::failingRead)
        assertTrue(model.state.acceptsRefresh(holdLoading = false))

        val loading = model.beginLoad()
        val end = model.load { changed }

        assertTrue(loading.loading)
        assertNull(end.message)
        assertFalse(end.page.loadFailed)
        assertFalse(end.page.loading)
        assertEquals("NT$ 41,000", end.page.view(holdLoading = false).totalText)
        assertEquals(HomeBody.Accounts(changedRows), end.page.view(holdLoading = false).body)
    }

    @Test
    fun aFirstLoadThatFailsShowsTheDashAndTheSkeletonRowsWithTheErrorMessage() {
        val model = HomePageModel()
        model.beginLoad()

        val end = model.load(::failingRead)

        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), end.message)
        assertEquals(HomeBody.Unavailable, end.page.view(holdLoading = false).body)
        assertEquals("—", end.page.view(holdLoading = false).totalText)
    }

    @Test
    fun aRetryAfterAFirstFailureShowsLoadingThenTheRows() {
        val model = HomePageModel()
        model.beginLoad()
        model.load(::failingRead)

        val loading = model.beginLoad()
        assertEquals(HomeBody.Loading, loading.view(holdLoading = false).body)
        val end = model.load { first }

        assertEquals(HomeBody.Accounts(firstRows), end.page.view(holdLoading = false).body)
        assertFalse(end.page.loadFailed)
    }

    @Test
    fun aReloadKeepsTheEarlierContentWhileItRuns() {
        val model = HomePageModel()
        model.beginLoad()
        model.load { first }

        val loading = model.beginLoad()

        assertTrue(loading.loading)
        assertEquals(HomeBody.Accounts(firstRows), loading.view(holdLoading = false).body)
    }

    @Test
    fun theHomeStaysLoadingWhileTheCatchUpOfTheAppStartRunsAndTakesNoRefresh() {
        val model = HomePageModel()
        model.beginLoad()
        model.load { first }

        assertEquals(HomeBody.Loading, model.state.view(holdLoading = true).body)
        assertEquals("—", model.state.view(holdLoading = true).totalText)
        assertFalse(model.state.acceptsRefresh(holdLoading = true))
        assertTrue(model.state.acceptsRefresh(holdLoading = false))
        assertFalse(model.beginLoad().acceptsRefresh(holdLoading = false))
    }

    @Test
    fun aCancelledLoadIsNoFailureAndKeepsTheState() {
        val model = HomePageModel()
        model.beginLoad()
        model.load { first }
        model.beginLoad()

        assertFailsWith<CancellationException> { model.load { throw CancellationException("left the screen") } }

        assertFalse(model.state.loadFailed)
        assertEquals(first, model.state.content)
    }
}
