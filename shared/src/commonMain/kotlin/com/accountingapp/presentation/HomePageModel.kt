package com.accountingapp.presentation

/**
 * What the home page holds between loads: the content of the last good load, whether a load runs, and whether the last
 * load failed. A value of this type is immutable, so the screen can keep it as one Compose state.
 */
data class HomePageState(
    val content: HomeState? = null,
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
) {
    /** What the page draws. [holdLoading] is true while the catch-up of the app start runs. */
    fun view(holdLoading: Boolean): HomeView = homeView(content, loading, loadFailed, holdLoading)

    /** True when a pull to refresh starts a read (no read runs, and the catch-up of the app start does not hold the home). */
    fun acceptsRefresh(holdLoading: Boolean): Boolean = acceptsHomeRefresh(loading, holdLoading)
}

/** The end of one load: the new page state, and the error message to show (null when the load worked). */
data class HomeLoadEnd(val page: HomePageState, val message: ActionOutcome.Failure?)

/**
 * Screen logic of the home page load (首頁總覽-首頁, 情境: 進入首頁, 查詢失敗, 下拉重新整理). The screen calls [beginLoad], then
 * [load] on the IO thread, and only stores what they return. A load that fails keeps the earlier content and gives the
 * query failure message; the next load that works replaces the content and clears the failure.
 */
class HomePageModel {
    var state: HomePageState = HomePageState()
        private set

    /** A load starts: the page shows Loading, with the earlier content kept. */
    fun beginLoad(): HomePageState {
        state = state.copy(loading = true)
        return state
    }

    /** Reads the home with [read]. A cancelled read is thrown again: it is no failure and changes nothing. */
    fun load(read: () -> HomeState): HomeLoadEnd {
        val end = try {
            HomeLoadEnd(HomePageState(content = read(), loading = false, loadFailed = false), message = null)
        } catch (e: Exception) {
            rethrowCancellation(e)
            HomeLoadEnd(state.copy(loading = false, loadFailed = true), ActionOutcome.Failure(QUERY_FAILED_MESSAGE))
        }
        state = end.page
        return end
    }
}
