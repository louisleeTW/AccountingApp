package com.accountingapp.app

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceExtraColors
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.HomeAccount
import com.accountingapp.presentation.HomeBody
import com.accountingapp.presentation.HomePageModel
import com.accountingapp.presentation.HomePageState
import com.accountingapp.presentation.HomeState
import com.accountingapp.presentation.HomeView
import com.accountingapp.presentation.homeView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The data of the stage-4 frames of 首頁總覽-首頁 (frame names and node ids are listed in the dev log). */
private object HomeFrames {
    private val japan = HomeAccount("日本旅遊現金", "隨身現金", "JPY 12,000", id = "1", twdValueText = "約 NT$ 2,520")
    private val esun = HomeAccount("玉山銀行活存帳戶", "活存", "NT$ 52,300", id = "2", cardUnpaidText = "NT$ 12,800")
    private val usd = HomeAccount("美元活存帳戶", "活存", "USD 1,234.56", id = "3", twdValueText = "約 NT$ 39,506")
    private val post = HomeAccount("郵局定存", "定存", "NT$ 200,000", id = "4")
    private val points = HomeAccount("商店會員點數", "點數", "1,234 點", id = "5", isPoints = true)

    /** Frame 244:2: 信用卡未繳, 淨資產, the card amount of a row, and the group 點數. */
    val loaded = HomeState(
        "NT$ 294,326", listOf(japan, esun, usd, post, points), "NT$ 12,800", "NT$ 281,526", pointsGroupTitle = "點數",
    )

    /** Frame 244:108: the same page with the hint, and no points account. */
    val withHint = HomeState(
        "NT$ 294,326", listOf(japan, esun, usd, post), "NT$ 12,800", "NT$ 281,526", lastMonthUnreconciled = true,
    )

    /** Frame 244:212: marks below the minimum balance, a negative balance, an overpaid card. */
    val negative = HomeState(
        "NT$ 218,270",
        listOf(
            japan,
            esun.copy(cardUnpaidText = "-NT$ 200"),
            usd.copy(balanceText = "-USD 1,200.00", twdValueText = "約 -NT$ 38,400", belowMinimum = true),
            post,
            HomeAccount("隨身現金", "隨身現金", "NT$ 1,850", belowMinimum = true, id = "6"),
        ),
        "-NT$ 200", "NT$ 218,470",
    )

    /** Frame 244:314: only a points account. */
    val onlyPoints = HomeState("NT$ 0", listOf(points), "NT$ 0", "NT$ 0", pointsGroupTitle = "點數")

    /** Frame 244:387: no account at all. */
    val none = HomeState("NT$ 0", emptyList(), "NT$ 0", "NT$ 0")

    fun view(state: HomeState): HomeView = homeView(state, loading = false, loadFailed = false, holdLoading = false)

    /** The row of the account [name] on the page of [state] (a row of the other accounts, not a points row). */
    fun row(state: HomeState, name: String): HomeAccount = (view(state).body as HomeBody.Accounts).rows.first { it.name == name }
}

/**
 * The screen decisions that the stage-4 home page adds (首頁總覽-首頁.md 頁面操作, 純資料, 情境; frames `stage-4 首頁 ...`): which parts show,
 * which lines a row holds, and the hint. The rules behind them (figures, hint condition, group) are tested in `:shared` (`HomeStage4Test`).
 */
class HomeStage4SectionsTest {
    @Test
    fun theHintShowsOnlyWhenTheViewSaysSoAndItsTextIsTheTextOfTheFrame() {
        assertEquals("上個月尚未對帳", homeHint(HomeFrames.view(HomeFrames.withHint)))
        assertNull(homeHint(HomeFrames.view(HomeFrames.loaded)))
    }

    @Test
    fun noHintShowsWhileTheAreaLoadsAfterAFirstFailureOrWhileTheCatchUpHoldsTheHome() {
        val loading = homeView(null, loading = true, loadFailed = false, holdLoading = false)
        val failed = homeView(null, loading = false, loadFailed = true, holdLoading = false)
        val held = homeView(HomeFrames.withHint, loading = false, loadFailed = false, holdLoading = true)

        assertNull(homeHint(loading))
        assertNull(homeHint(failed))
        assertNull(homeHint(held))
    }

    @Test
    fun theAccountsLabelShowsWithRowsOfOtherAccountsAndNotWhenOnlyPointsAccountsShow() {
        val withOthers = homeSections(HomeFrames.view(HomeFrames.loaded).body)
        val onlyPoints = homeSections(HomeFrames.view(HomeFrames.onlyPoints).body)

        assertEquals(HomeSections(showsTotalCard = true, showsAccountsLabel = true, showsAccountArea = true), withOthers)
        assertEquals(HomeSections(showsTotalCard = true, showsAccountsLabel = false, showsAccountArea = true), onlyPoints)
    }

    @Test
    fun theAccountsLabelStaysForTheEmptyCardTheLoadingCardAndTheCatchUpHold() {
        val empty = homeSections(HomeFrames.view(HomeFrames.none).body)
        val loading = homeSections(homeView(null, loading = true, loadFailed = false, holdLoading = false).body)

        assertEquals(HomeSections(true, true, true), empty)
        assertEquals(HomeSections(true, true, true), loading)
    }

    @Test
    fun theLeftColumnOfARowHoldsTheTypeAndThenTheCardUnpaidLineOnlyWhenTheRowHasOne() {
        val esun = HomeFrames.row(HomeFrames.loaded, "玉山銀行活存帳戶")
        val usd = HomeFrames.row(HomeFrames.loaded, "美元活存帳戶")

        assertEquals(listOf("活存", "信用卡未繳 NT$ 12,800"), homeInfoLines(esun))
        assertEquals(listOf("活存"), homeInfoLines(usd))
    }

    @Test
    fun anOverpaidRowShowsTheNegativeAmountInItsLine() {
        val esun = HomeFrames.row(HomeFrames.negative, "玉山銀行活存帳戶")

        assertEquals(listOf("活存", "信用卡未繳 -NT$ 200"), homeInfoLines(esun))
    }

    @Test
    fun aPointsRowHoldsItsTypeAndItsPointsBalanceAndNothingElse() {
        val points = (HomeFrames.view(HomeFrames.loaded).body as HomeBody.Accounts).pointsRows.single()

        assertEquals(listOf("點數"), homeInfoLines(points))
        assertEquals(listOf("1,234 點"), homeBalanceLines(points))
    }

    @Test
    fun theOtherRowsComeFirstAndThePointsGroupWithItsTitleComesAfterThem() {
        val body = HomeFrames.view(HomeFrames.loaded).body as HomeBody.Accounts

        assertEquals(listOf("日本旅遊現金", "玉山銀行活存帳戶", "美元活存帳戶", "郵局定存"), body.otherRows.map { it.name })
        assertEquals(listOf("商店會員點數"), body.pointsRows.map { it.name })
        assertEquals("點數", body.pointsGroupTitle)
    }

    @Test
    fun theHintColoursAreTheWarningBorderAndTheSurfaceFillOfTheThemeInBothSchemes() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)

            val colours = homeHintColors(scheme, extra)

            assertEquals(extra.warning, colours.border, "border, dark=$dark")
            assertEquals(scheme.surface, colours.fill, "fill, dark=$dark")
            assertEquals(scheme.onSurface, colours.text, "text, dark=$dark")
            assertEquals(scheme.onSurfaceVariant, colours.chevron, "chevron, dark=$dark")
        }
    }

    @Test
    fun theFilesOfTheHomePageHoldNoLiteralColourFontSizeOrFontFamily() {
        val found = ThemeOnlyScan.literalsFoundIn(listOf("RecordScreens.kt")).filterNot { hit -> ThemeOnlyScan.monthTextStyleLines.any { hit.endsWith(it) } }

        assertEquals(emptyList(), found, "literal colour, font size, or font family:\n${found.joinToString("\n")}")
    }
}

/**
 * What the stage-4 home page draws for each state of its frames (首頁總覽-首頁.md 純資料, 情境; frames `stage-4 首頁 ...`), in light and dark
 * theme. [HomeContent] is the page without its state holders, so each state of the frames is drawn from the view that `:shared` gives for it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class HomeStage4ContentTest {
    // A tall phone: the page shows its cards without scrolling, so every text is in the tree.
    private val phone = Phone(360, 2400, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = layoutComposeRule()

    private var recurringTaps = 0
    private var storesTaps = 0
    private var reconciliationTaps = 0
    private var addTaps = 0
    private var refreshCalls = 0

    private fun show(view: HomeView, dark: Boolean = false, refreshing: Boolean = false) {
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                HomeContent(
                    view, refreshing, onRefresh = { refreshCalls++ }, onAddRecord = { addTaps++ },
                    onOpenRecurring = { recurringTaps++ }, onOpenStores = { storesTaps++ }, onOpenReconciliation = { reconciliationTaps++ },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun top(text: String): Float = compose.onAllNodes(hasText(text))[0].fetchSemanticsNode().boundsInRoot.top

    // ---- frame 244:2 ----

    @Test
    fun theLoadedPageDrawsTheThreeFiguresTheRowsAndThePointsGroupInTheOrderOfTheFrame() {
        show(HomeFrames.view(HomeFrames.loaded))

        compose.assertShownInOrder(
            "總資產", "NT$ 294,326", "信用卡未繳", "淨資產", "NT$ 12,800", "NT$ 281,526", "新增紀錄", "帳戶",
            "日本旅遊現金", "玉山銀行活存帳戶", "信用卡未繳 NT$ 12,800", "美元活存帳戶", "郵局定存", "點數", "商店會員點數", "1,234 點",
        )
        listOf(
            "隨身現金", "JPY 12,000", "約 NT$ 2,520", "活存", "NT$ 52,300", "USD 1,234.56", "約 NT$ 39,506", "定存", "NT$ 200,000",
        ).forEach { assertTrue(it in compose.shownTexts(), "the text [$it] of a row. Texts: ${compose.shownTexts()}") }
        compose.assertNotShown("上個月尚未對帳", "載入中", "尚無帳戶，請先新增帳戶")
    }

    @Test
    fun theTopBarHoldsTheTitleAndTheThreeButtonsOfTheFrame() {
        show(HomeFrames.view(HomeFrames.loaded))

        assertTrue("首頁" in compose.shownTexts())
        listOf("週期紀錄", "商店", "對帳").forEach {
            assertEquals(1, compose.onAllNodes(hasClickAction() and hasText(it)).fetchSemanticsNodes().size, "button $it")
        }
    }

    @Test
    fun theRecurringButtonCallsOnlyItsOwnHandlerOnce() {
        show(HomeFrames.view(HomeFrames.loaded))

        compose.onNode(hasClickAction() and hasText("週期紀錄")).performClick()

        // Only the handler of this button moved; the four counters are compared as a whole.
        assertEquals(listOf(1, 0, 0, 0), listOf(recurringTaps, storesTaps, reconciliationTaps, addTaps))
    }

    @Test
    fun theStoresButtonCallsOnlyItsOwnHandlerOnce() {
        show(HomeFrames.view(HomeFrames.loaded))

        compose.onNode(hasClickAction() and hasText("商店")).performClick()

        // Only the handler of this button moved; the four counters are compared as a whole.
        assertEquals(listOf(0, 1, 0, 0), listOf(recurringTaps, storesTaps, reconciliationTaps, addTaps))
    }

    @Test
    fun theReconciliationButtonCallsOnlyItsOwnHandlerOnce() {
        show(HomeFrames.view(HomeFrames.loaded))

        compose.onNode(hasClickAction() and hasText("對帳")).performClick()

        // Only the handler of this button moved; the four counters are compared as a whole.
        assertEquals(listOf(0, 0, 1, 0), listOf(recurringTaps, storesTaps, reconciliationTaps, addTaps))
    }

    @Test
    fun theAddButtonCallsOnlyItsOwnHandlerOnce() {
        show(HomeFrames.view(HomeFrames.loaded))

        compose.onNode(hasClickAction() and hasText("新增紀錄")).performClick()

        // Only the handler of this button moved; the four counters are compared as a whole.
        assertEquals(listOf(0, 0, 0, 1), listOf(recurringTaps, storesTaps, reconciliationTaps, addTaps))
    }

    @Test
    fun theCardUnpaidLineStandsUnderTheTypeOfItsRowAndAboveTheBottomOfThePointsGroup() {
        show(HomeFrames.view(HomeFrames.loaded))

        assertTrue(top("玉山銀行活存帳戶") < top("活存"))
        assertTrue(top("活存") < top("信用卡未繳 NT$ 12,800"))
        assertTrue(top("信用卡未繳 NT$ 12,800") < top("美元活存帳戶"))
        assertTrue(top("郵局定存") < top("點數"), "the group title comes after the other rows")
        assertEquals(1, compose.shownTexts().count { it == "信用卡未繳 NT$ 12,800" }, "only the row of the account has the line")
    }

    @Test
    fun thePointsRowDrawsNoSecondLineAndNoWarningMark() {
        show(HomeFrames.view(HomeFrames.loaded))

        // After the title of the group: the name, the type, the balance, and nothing else (no 約 line, no card line).
        // That a points row has no card amount is a rule of `:shared` (`cardUnpaidText` is null there); the fixture row has none, so the screen is not asked.
        val rowTexts = compose.shownTexts().dropWhile { it != "點數" }.drop(1)
        assertEquals(setOf("商店會員點數", "點數", "1,234 點"), rowTexts.toSet())
        assertEquals(3, rowTexts.size)
        // The warning mark is an icon with a description, not a text: no row of this page is below its minimum, so no mark shows anywhere.
        assertEquals(0, compose.onAllNodes(hasContentDescription("餘額低於存款下限")).fetchSemanticsNodes().size, "no warning mark on the loaded page")
    }

    @Test
    fun theLoadedPageUnderTheDarkSchemeDrawsTheSameTexts() {
        show(HomeFrames.view(HomeFrames.loaded), dark = true)

        compose.assertShownInOrder(
            "總資產", "NT$ 294,326", "信用卡未繳", "淨資產", "NT$ 12,800", "NT$ 281,526", "新增紀錄", "帳戶", "日本旅遊現金",
            "信用卡未繳 NT$ 12,800", "點數", "商店會員點數", "1,234 點",
        )
    }

    // ---- frame 244:108 ----

    @Test
    fun theHintStandsAboveTheTotalCardAndIsOneButtonThatOpensTheReconciliationPage() {
        show(HomeFrames.view(HomeFrames.withHint))

        compose.assertShownInOrder("上個月尚未對帳", "總資產", "NT$ 294,326", "新增紀錄", "帳戶")
        compose.assertNotShown("點數")
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasText("上個月尚未對帳")).fetchSemanticsNodes().size)

        compose.onNode(hasClickAction() and hasText("上個月尚未對帳")).performClick()

        assertEquals(1, reconciliationTaps, "the hint opens the reconciliation page, as the button 對帳 does")
        assertEquals(0, recurringTaps + storesTaps + addTaps)
    }

    /** True when a pixel of the box ([left], [top]) to ([right], [bottom]) of [bitmap] has exactly the colour [color]. */
    private fun anyPixel(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int, color: Int): Boolean =
        (top until bottom).any { y -> (left until right).any { x -> bitmap.getPixel(x, y) == color } }

    private fun assertTheHintColours(dark: Boolean) {
        show(HomeFrames.view(HomeFrames.withHint), dark = dark)
        val scheme = tealFinanceColorScheme(dark)
        val extra = tealFinanceExtraColors(dark)
        val bounds = compose.onNode(hasClickAction() and hasText("上個月尚未對帳")).fetchSemanticsNode().boundsInRoot
        val text = compose.onNode(hasText("上個月尚未對帳"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        val y = ((bounds.top + bounds.bottom) / 2).toInt()

        assertEquals(extra.warning.toArgb(), bitmap.getPixel(bounds.left.toInt(), y), "the border, dark=$dark")
        assertEquals(scheme.surface.toArgb(), bitmap.getPixel(bounds.left.toInt() + 6, y), "the fill, dark=$dark")
        // The three parts inside the card, each in a box that only that part draws in (the density is 1, so a dp is a pixel): the 20 dp mark after the
        // 16 dp start padding, the text between the mark and the chevron, the 18 dp chevron before the 12 dp end padding.
        val markLeft = bounds.left.toInt() + 16
        val chevronRight = bounds.right.toInt() - 12
        assertTrue(anyPixel(bitmap, markLeft, y - 9, markLeft + 20, y + 9, extra.warning.toArgb()), "the mark in the warning colour, dark=$dark")
        assertTrue(anyPixel(bitmap, text.left.toInt(), text.top.toInt(), text.right.toInt(), text.bottom.toInt(), scheme.onSurface.toArgb()), "the text in onSurface, dark=$dark")
        assertTrue(anyPixel(bitmap, chevronRight - 18, y - 9, chevronRight, y + 9, scheme.onSurfaceVariant.toArgb()), "the chevron in onSurfaceVariant, dark=$dark")
        // The text box holds no pixel of the border colour, and the chevron box none of the text colour: a part drawn in another part's colour shows here.
        assertFalse(anyPixel(bitmap, text.left.toInt(), text.top.toInt(), text.right.toInt(), text.bottom.toInt(), extra.warning.toArgb()), "no warning colour in the text, dark=$dark")
        assertFalse(anyPixel(bitmap, chevronRight - 18, y - 9, chevronRight, y + 9, extra.warning.toArgb()), "no warning colour in the chevron, dark=$dark")
    }

    @Test
    fun theHintDrawsTheWarningBorderAndTheSurfaceFillUnderTheLightScheme() = assertTheHintColours(dark = false)

    @Test
    fun theHintDrawsTheWarningBorderAndTheSurfaceFillUnderTheDarkScheme() = assertTheHintColours(dark = true)

    // ---- frame 244:212 ----

    @Test
    fun theNegativePageDrawsTheMinusFiguresTheNegativeCardLineAndTheTwoWarningMarks() {
        show(HomeFrames.view(HomeFrames.negative))

        compose.assertShownInOrder("總資產", "NT$ 218,270", "信用卡未繳", "淨資產", "-NT$ 200", "NT$ 218,470")
        assertTrue("信用卡未繳 -NT$ 200" in compose.shownTexts())
        assertTrue("-USD 1,200.00" in compose.shownTexts() && "約 -NT$ 38,400" in compose.shownTexts())
        assertEquals(2, compose.onAllNodes(hasContentDescription("餘額低於存款下限")).fetchSemanticsNodes().size)
    }

    // ---- frame 244:314 ----

    @Test
    fun theOnlyPointsPageDrawsThreeZeroFiguresAndTheGroupWithoutTheAccountsLabelOrTheEmptyText() {
        show(HomeFrames.view(HomeFrames.onlyPoints))

        compose.assertShownInOrder("總資產", "NT$ 0", "信用卡未繳", "淨資產", "NT$ 0", "NT$ 0", "新增紀錄", "點數", "商店會員點數", "1,234 點")
        compose.assertNotShown("帳戶", "尚無帳戶，請先新增帳戶", "載入中")
        assertEquals(3, compose.shownTexts().count { it == "NT$ 0" })
    }

    // ---- frame 244:387 ----

    @Test
    fun theEmptyPageDrawsThreeZeroFiguresTheAccountsLabelAndTheEmptyTextWithoutAList() {
        show(HomeFrames.view(HomeFrames.none))

        compose.assertShownInOrder("總資產", "NT$ 0", "信用卡未繳", "淨資產", "NT$ 0", "NT$ 0", "新增紀錄", "帳戶", "尚無帳戶，請先新增帳戶")
        compose.assertNotShown("點數", "上個月尚未對帳", "載入中")
    }

    // ---- frame 244:452 ----

    @Test
    fun theLoadingPageDrawsThreeDashesTheAccountsLabelAndTheLoadingCardWithNoHint() {
        show(homeView(null, loading = true, loadFailed = false, holdLoading = false))

        compose.assertShownInOrder("總資產", "—", "信用卡未繳", "淨資產", "—", "—", "新增紀錄", "帳戶", "載入中")
        assertEquals(3, compose.shownTexts().count { it == "—" })
        compose.assertNotShown("上個月尚未對帳", "點數")
    }

    @Test
    fun theFirstOpenOfThePageIsTheLoadingPage() {
        // A page model that never loaded (the first composition of the page) gives the Loading view, as the frame draws it.
        show(HomePageState().view(holdLoading = false))

        compose.assertShownInOrder("總資產", "—", "信用卡未繳", "淨資產", "—", "—", "帳戶", "載入中")
    }

    @Test
    fun theCatchUpOfTheAppStartHoldsTheLoadedContentBackAndDrawsTheLoadingPage() {
        show(HomePageState(content = HomeFrames.withHint, loading = false).view(holdLoading = true))

        compose.assertShownInOrder("總資產", "—", "信用卡未繳", "淨資產", "—", "—", "帳戶", "載入中")
        compose.assertNotShown("NT$ 294,326", "上個月尚未對帳", "玉山銀行活存帳戶")
    }

    // ---- frames 244:520, 244:620 ----

    @Test
    fun aFailedLaterLoadKeepsTheEarlierContentTheHintAndThePointsGroup() {
        val page = HomePageModel().apply { beginLoad(); load { HomeFrames.withHint }; beginLoad(); load { error("read failed") } }.state

        show(page.view(holdLoading = false))

        compose.assertShownInOrder("上個月尚未對帳", "總資產", "NT$ 294,326", "信用卡未繳", "淨資產", "NT$ 12,800", "NT$ 281,526", "帳戶", "日本旅遊現金")
    }

    @Test
    fun aFailedFirstLoadDrawsOnlyTheTopBarAndTheAddButton() {
        val page = HomePageModel().apply { beginLoad(); load { error("read failed") } }.state

        show(page.view(holdLoading = false))

        compose.assertNotShown("總資產", "信用卡未繳", "淨資產", "帳戶", "載入中", "—", "上個月尚未對帳", "尚無帳戶，請先新增帳戶")
        assertTrue("新增紀錄" in compose.shownTexts() && "首頁" in compose.shownTexts())
    }

    // ---- pull to refresh ----

    @Test
    fun theLoadingStateDrawsTheSameTextsWhetherOrNotAPullToRefreshRuns() {
        show(HomeFrames.view(HomeFrames.loaded), refreshing = true)

        assertTrue("NT$ 294,326" in compose.shownTexts() && "信用卡未繳 NT$ 12,800" in compose.shownTexts())
    }
}

/**
 * The stage-4 home page in the whole app, over the real database (首頁總覽-首頁.md 頁面操作, 純資料, 補建週期紀錄, 情境). A catch-up run that
 * saves a record, a change made behind the page, and a tap on the hint go the way of the app: root, page state, model.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class HomeStage4AppTest : ReconciliationCatchUpScreenTest() {
    private fun seed(block: (com.accountingapp.data.AccountingServices) -> Unit) = kotlinx.coroutines.runBlocking { app.db(block) }

    /** Waits until the text shows; the main thread runs its queued work before each check (a tap or a catch-up starts a read off the main thread). */
    private fun waitAfterIdle(text: String) = compose.waitUntilAfterIdle(WAIT_MS) { shows(text) }

    private fun open(dark: Boolean = false) {
        compose.setContent { AccountingAppTheme(dark = dark) { AppRoot(app) } }
        waitForText("新增紀錄")
        compose.waitUntilAfterIdle(WAIT_MS) { !shows("載入中") }
    }

    /** An account of 10,000, a card on it with 1,343 unpaid, and a points account of 1,234 points. */
    private fun seedAccountCardAndPoints() {
        seed { s ->
            accountId = s.accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, 10_000).id
            s.cards.create(CardDraft("玉山卡", accountId, initialUnpaid = 1_343))
            s.accounts.create("商店會員點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 1_234)
        }
    }

    /** Saves the actual amounts of the account (10,000) and of its card (1,343) for the last month, so that every object of the last month is reconciled. */
    private fun reconcileLastMonth() {
        seed { s ->
            val cardId = s.cards.list().first().id
            s.reconciliation.saveActual(ReconciliationTarget.OfAccount(accountId), lastMonth, 10_000, today)
            s.reconciliation.saveActual(ReconciliationTarget.OfCard(cardId), lastMonth, 1_343, today)
        }
    }

    @Test
    fun theRealDataGivesTheThreeFiguresTheCardLineOfTheRowAndThePointsGroup() {
        seedAccountCardAndPoints()

        open()

        compose.assertShownInOrder(
            "總資產", "NT$ 10,000", "信用卡未繳", "淨資產", "NT$ 1,343", "NT$ 8,657", "新增紀錄", "帳戶",
            "玉山銀行活存帳戶", "活存", "信用卡未繳 NT$ 1,343", "點數", "商店會員點數", "1,234 點",
        )
    }

    @Test
    fun theHintOpensTheReconciliationPageOnTheLastMonth() {
        seedAccountCardAndPoints()
        open()
        waitAfterIdle("上個月尚未對帳")

        tap("上個月尚未對帳")
        waitAfterIdle(lastMonthText)

        assertTrue("對帳" in compose.shownTexts(), "the page is the reconciliation page. Texts: ${compose.shownTexts()}")
        assertTrue(lastMonthText in compose.shownTexts(), "the month of the page is the last month")
        assertFalse("總資產" in compose.shownTexts(), "the home page is left")
    }

    @Test
    fun theHintHidesWhenTheLastMonthIsReconciledForEveryObject() {
        seedAccountCardAndPoints()
        reconcileLastMonth()

        open()

        assertFalse("上個月尚未對帳" in compose.shownTexts(), "every object is reconciled. Texts: ${compose.shownTexts()}")
        assertTrue("NT$ 10,000" in compose.shownTexts())
    }

    @Test
    fun theHintDrawsAgainAfterTheLastMonthChangesBehindThePageAndTheHomeReadsAgain() {
        seedAccountCardAndPoints()
        reconcileLastMonth()
        open()
        assertFalse("上個月尚未對帳" in compose.shownTexts())

        // A record in the last month (an edit made by another page) sets the account back to not reconciled.
        seed { s ->
            s.transactions.add(
                TransactionDraft(
                    TransactionType.INCOME, CalendarDate(lastMonth.year, lastMonth.month, 10), 300, accountId,
                    categoryId = s.categories.list(CategoryType.INCOME).first().id,
                ),
            )
        }
        tap("首頁")
        waitAfterIdle("上個月尚未對帳")
        compose.waitForIdle()

        assertTrue("上個月尚未對帳" in compose.shownTexts())
        assertTrue("NT$ 10,300" in compose.shownTexts(), "the total assets include the record. Texts: ${compose.shownTexts()}")
        assertTrue("NT$ 8,957" in compose.shownTexts(), "the net assets include the record. Texts: ${compose.shownTexts()}")
    }

    @Test
    fun theFiguresAndTheRowDrawAgainAfterAnEditBehindThePageAndATapOnTheHomeTab() {
        seedAccountCardAndPoints()
        open()
        assertTrue("NT$ 10,000" in compose.shownTexts())

        seed { s ->
            s.transactions.add(
                TransactionDraft(
                    TransactionType.INCOME, today, 500, accountId, categoryId = s.categories.list(CategoryType.INCOME).first().id,
                ),
            )
            s.cards.create(CardDraft("第二張卡", accountId, initialUnpaid = 200))
        }
        tap("首頁")
        waitAfterIdle("NT$ 10,500")
        compose.waitForIdle()

        assertTrue("NT$ 1,543" in compose.shownTexts(), "the card unpaid is the sum of both cards. Texts: ${compose.shownTexts()}")
        assertTrue("NT$ 8,957" in compose.shownTexts(), "the net assets. Texts: ${compose.shownTexts()}")
        assertTrue("信用卡未繳 NT$ 1,543" in compose.shownTexts(), "the line of the row. Texts: ${compose.shownTexts()}")
        assertFalse("NT$ 10,000" in compose.shownTexts())
    }

    @Test
    fun aCatchUpThatMadeARecordShowsItsMessageOnTheHomeAndTheHomeReadsAgain() {
        seedAccountCardAndPoints()
        open()
        assertTrue("NT$ 10,000" in compose.shownTexts())

        aCatchUpRunThatSavesARecordInTheLastMonth()
        waitAfterIdle("已補建 1 筆週期紀錄。")
        waitAfterIdle("NT$ 10,300")
        compose.waitForIdle()

        assertTrue("已補建 1 筆週期紀錄。" in compose.shownTexts(), "the message shows on the home page. Texts: ${compose.shownTexts()}")
        assertTrue("NT$ 8,957" in compose.shownTexts(), "the net assets are read again. Texts: ${compose.shownTexts()}")
    }

    @Test
    fun aFailedCatchUpShowsItsErrorMessageOnTheHomeAndKeepsTheContent() {
        seedAccountCardAndPoints()
        open()

        val started = app.catchUp.start(CoroutineScope(Job() + Dispatchers.Default)) { CatchUpResult.Failed }
        assertTrue(started)
        waitAfterIdle("補建週期紀錄失敗，將於下次開啟 App 或回到前景時重試。")
        compose.waitForIdle()

        assertTrue("NT$ 10,000" in compose.shownTexts(), "the page keeps its content. Texts: ${compose.shownTexts()}")
        assertTrue("NT$ 8,657" in compose.shownTexts())
    }

    @Test
    fun anAppWithNoAccountShowsTheEmptyPageWithThreeZeroFiguresAndNoHint() {
        open()

        compose.assertShownInOrder("總資產", "NT$ 0", "信用卡未繳", "淨資產", "NT$ 0", "NT$ 0", "新增紀錄", "帳戶", "尚無帳戶，請先新增帳戶")
        assertFalse("上個月尚未對帳" in compose.shownTexts())
    }

    @Test
    fun anAppWithOnlyAPointsAccountShowsThreeZeroFiguresAndOnlyTheGroup() {
        seed { s -> s.accounts.create("商店會員點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 1_234) }

        open()

        compose.assertShownInOrder("總資產", "NT$ 0", "信用卡未繳", "淨資產", "NT$ 0", "NT$ 0", "新增紀錄", "點數", "商店會員點數", "1,234 點")
        // Between the button and the group no label 帳戶 stands (the tab 帳戶 of the bottom bar is another text).
        assertEquals(emptyList(), compose.shownTexts().dropWhile { it != "新增紀錄" }.drop(1).takeWhile { it != "點數" })
        compose.assertNotShown("尚無帳戶，請先新增帳戶", "上個月尚未對帳")
    }

    /** Renames the table [from] of the real database of the app under its open connection, so that the next read of it fails (a broken file). */
    private fun renameTable(from: String, to: String) {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val database = SQLiteDatabase.openDatabase(context.getDatabasePath("accounting.db").path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            database.execSQL("ALTER TABLE $from RENAME TO $to")
        } finally {
            database.close()
        }
    }

    /** Opens the page with good data, then makes the next load fail (the table of the cards is renamed) and waits for the failure message. */
    private fun openThenFailTheNextLoad() {
        seedAccountCardAndPoints()
        open()
        waitAfterIdle("上個月尚未對帳")

        renameTable("card", "card_unreadable")
        tap("首頁")
        waitAfterIdle("查詢失敗，請重新操作。")
        compose.waitForIdle()
    }

    @Test
    fun aFailedLaterLoadShowsTheQueryFailureMessageAndKeepsTheContentAndTheHint() {
        openThenFailTheNextLoad()

        assertTrue("NT$ 10,000" in compose.shownTexts() && "NT$ 8,657" in compose.shownTexts(), "the page keeps the earlier figures. Texts: ${compose.shownTexts()}")
        assertTrue("信用卡未繳 NT$ 1,343" in compose.shownTexts() && "商店會員點數" in compose.shownTexts(), "the page keeps the earlier rows. Texts: ${compose.shownTexts()}")
        assertTrue("上個月尚未對帳" in compose.shownTexts(), "the hint of the earlier content stays. Texts: ${compose.shownTexts()}")
    }

    @Test
    fun theNextGoodLoadAfterAFailedLaterLoadReplacesTheContentWithTheNewFigures() {
        openThenFailTheNextLoad()
        renameTable("card_unreadable", "card")
        seed { s -> s.cards.create(CardDraft("第二張卡", accountId, initialUnpaid = 200)) }

        tap("首頁")
        waitAfterIdle("NT$ 1,543")
        compose.waitForIdle()

        assertTrue("NT$ 8,457" in compose.shownTexts(), "the next good load replaces the content. Texts: ${compose.shownTexts()}")
    }

    @Test
    fun aFailedFirstLoadShowsTheQueryFailureMessageAndNoFigureNoLabelAndNoList() {
        seedAccountCardAndPoints()
        renameTable("card", "card_unreadable")

        open()
        waitAfterIdle("查詢失敗，請重新操作。")
        compose.waitForIdle()

        compose.assertNotShown("總資產", "信用卡未繳", "淨資產", "載入中", "—", "玉山銀行活存帳戶", "點數", "上個月尚未對帳")
        assertTrue("新增紀錄" in compose.shownTexts())
    }

    @Test
    fun theHintOfADarkThemeAppShowsTheSameTextAndOpensThePage() {
        seedAccountCardAndPoints()
        open(dark = true)
        waitAfterIdle("上個月尚未對帳")

        tap("上個月尚未對帳")
        waitAfterIdle(lastMonthText)

        assertTrue(lastMonthText in compose.shownTexts())
    }
}
