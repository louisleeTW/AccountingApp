package com.accountingapp.app

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.hasClickAction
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
        val esun = HomeFrames.view(HomeFrames.loaded).body.let { (it as HomeBody.Accounts).rows.first { row -> row.name == "玉山銀行活存帳戶" } }
        val usd = HomeFrames.view(HomeFrames.loaded).body.let { (it as HomeBody.Accounts).rows.first { row -> row.name == "美元活存帳戶" } }

        assertEquals(listOf("活存", "信用卡未繳 NT$ 12,800"), homeInfoLines(esun))
        assertEquals(listOf("活存"), homeInfoLines(usd))
    }

    @Test
    fun anOverpaidRowShowsTheNegativeAmountInItsLine() {
        val esun = (HomeFrames.view(HomeFrames.negative).body as HomeBody.Accounts).rows.first { it.name == "玉山銀行活存帳戶" }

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

    private var recurring = 0
    private var stores = 0
    private var reconciliation = 0
    private var added = 0
    private var refreshes = 0

    private fun show(view: HomeView, dark: Boolean = false, refreshing: Boolean = false) {
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                HomeContent(
                    view, refreshing, onRefresh = { refreshes++ }, onAddRecord = { added++ },
                    onOpenRecurring = { recurring++ }, onOpenStores = { stores++ }, onOpenReconciliation = { reconciliation++ },
                )
            }
        }
        compose.waitForIdle()
    }

    private val texts: List<String> get() = compose.shownTexts()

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
        ).forEach { assertTrue(it in texts, "the text [$it] of a row. Texts: $texts") }
        compose.assertNotShown("上個月尚未對帳", "載入中", "尚無帳戶，請先新增帳戶")
    }

    @Test
    fun theTopBarHoldsTheTitleAndTheThreeButtonsOfTheFrame() {
        show(HomeFrames.view(HomeFrames.loaded))

        assertTrue("首頁" in texts)
        listOf("週期紀錄", "商店", "對帳").forEach {
            assertEquals(1, compose.onAllNodes(hasClickAction() and hasText(it)).fetchSemanticsNodes().size, "button $it")
        }
    }

    @Test
    fun theButtonsOfTheTopBarAndTheAddButtonCallTheirOwnHandlerOnce() {
        show(HomeFrames.view(HomeFrames.loaded))

        compose.onNode(hasClickAction() and hasText("週期紀錄")).performClick()
        compose.onNode(hasClickAction() and hasText("商店")).performClick()
        compose.onNode(hasClickAction() and hasText("對帳")).performClick()
        compose.onNode(hasClickAction() and hasText("新增紀錄")).performClick()

        assertEquals(listOf(1, 1, 1, 1), listOf(recurring, stores, reconciliation, added))
    }

    @Test
    fun theCardUnpaidLineStandsUnderTheTypeOfItsRowAndAboveTheBottomOfThePointsGroup() {
        show(HomeFrames.view(HomeFrames.loaded))

        assertTrue(top("玉山銀行活存帳戶") < top("活存"))
        assertTrue(top("活存") < top("信用卡未繳 NT$ 12,800"))
        assertTrue(top("信用卡未繳 NT$ 12,800") < top("美元活存帳戶"))
        assertTrue(top("郵局定存") < top("點數"), "the group title comes after the other rows")
        assertEquals(1, texts.count { it == "信用卡未繳 NT$ 12,800" }, "only the row of the account has the line")
    }

    @Test
    fun thePointsRowDrawsNoSecondLineNoWarningAndNoCardAmount() {
        show(HomeFrames.view(HomeFrames.loaded))

        // After the title of the group: the name, the type, the balance, and nothing else (no 約 line, no card line, no warning mark).
        assertEquals(listOf("商店會員點數", "點數", "1,234 點"), texts.dropWhile { it != "點數" }.drop(1).sortedBy { listOf("商店會員點數", "點數", "1,234 點").indexOf(it) })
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

        assertEquals(1, reconciliation, "the hint opens the reconciliation page, as the button 對帳 does")
        assertEquals(0, recurring + stores + added)
    }

    private fun assertTheHintColours(dark: Boolean) {
        show(HomeFrames.view(HomeFrames.withHint), dark = dark)
        val scheme = tealFinanceColorScheme(dark)
        val extra = tealFinanceExtraColors(dark)
        val bounds = compose.onNode(hasClickAction() and hasText("上個月尚未對帳")).fetchSemanticsNode().boundsInRoot
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        val y = ((bounds.top + bounds.bottom) / 2).toInt()

        assertEquals(extra.warning.toArgb(), bitmap.getPixel(bounds.left.toInt(), y), "the border, dark=$dark")
        assertEquals(scheme.surface.toArgb(), bitmap.getPixel(bounds.left.toInt() + 6, y), "the fill, dark=$dark")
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
        assertTrue("信用卡未繳 -NT$ 200" in texts)
        assertTrue("-USD 1,200.00" in texts && "約 -NT$ 38,400" in texts)
        assertEquals(2, compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("餘額低於存款下限")).fetchSemanticsNodes().size)
    }

    // ---- frame 244:314 ----

    @Test
    fun theOnlyPointsPageDrawsThreeZeroFiguresAndTheGroupWithoutTheAccountsLabelOrTheEmptyText() {
        show(HomeFrames.view(HomeFrames.onlyPoints))

        compose.assertShownInOrder("總資產", "NT$ 0", "信用卡未繳", "淨資產", "NT$ 0", "NT$ 0", "新增紀錄", "點數", "商店會員點數", "1,234 點")
        compose.assertNotShown("帳戶", "尚無帳戶，請先新增帳戶", "載入中")
        assertEquals(3, texts.count { it == "NT$ 0" })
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
        assertEquals(3, texts.count { it == "—" })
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
        assertTrue("新增紀錄" in texts && "首頁" in texts)
    }

    // ---- pull to refresh ----

    @Test
    fun theLoadingStateDrawsTheSameTextsWhetherOrNotAPullToRefreshRuns() {
        show(HomeFrames.view(HomeFrames.loaded), refreshing = true)

        assertTrue("NT$ 294,326" in texts && "信用卡未繳 NT$ 12,800" in texts)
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

    private val texts: List<String> get() = compose.shownTexts()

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
        waitForText("上個月尚未對帳")

        tap("上個月尚未對帳")
        waitForText(lastMonthText)

        assertTrue("對帳" in texts, "the page is the reconciliation page. Texts: $texts")
        assertTrue(lastMonthText in texts, "the month of the page is the last month")
        assertFalse("總資產" in texts, "the home page is left")
    }

    @Test
    fun theHintHidesWhenTheLastMonthIsReconciledForEveryObject() {
        seedAccountCardAndPoints()
        seed { s ->
            val cardId = s.cards.list().first().id
            s.reconciliation.saveActual(ReconciliationTarget.OfAccount(accountId), lastMonth, 10_000, today)
            s.reconciliation.saveActual(ReconciliationTarget.OfCard(cardId), lastMonth, 1_343, today)
        }

        open()

        assertFalse("上個月尚未對帳" in texts, "every object is reconciled. Texts: $texts")
        assertTrue("NT$ 10,000" in texts)
    }

    @Test
    fun theHintDrawsAgainAfterTheLastMonthChangesBehindThePageAndTheHomeReadsAgain() {
        seedAccountCardAndPoints()
        seed { s ->
            val cardId = s.cards.list().first().id
            s.reconciliation.saveActual(ReconciliationTarget.OfAccount(accountId), lastMonth, 10_000, today)
            s.reconciliation.saveActual(ReconciliationTarget.OfCard(cardId), lastMonth, 1_343, today)
        }
        open()
        assertFalse("上個月尚未對帳" in texts)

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
        waitForText("上個月尚未對帳")
        compose.waitForIdle()

        assertTrue("上個月尚未對帳" in texts)
        assertTrue("NT$ 10,300" in texts, "the total assets include the record. Texts: $texts")
        assertTrue("NT$ 8,957" in texts, "the net assets include the record. Texts: $texts")
    }

    @Test
    fun theFiguresAndTheRowDrawAgainAfterAnEditBehindThePageAndATapOnTheHomeTab() {
        seedAccountCardAndPoints()
        open()
        assertTrue("NT$ 10,000" in texts)

        seed { s ->
            s.transactions.add(
                TransactionDraft(
                    TransactionType.INCOME, today, 500, accountId, categoryId = s.categories.list(CategoryType.INCOME).first().id,
                ),
            )
            s.cards.create(CardDraft("第二張卡", accountId, initialUnpaid = 200))
        }
        tap("首頁")
        waitForText("NT$ 10,500")
        compose.waitForIdle()

        assertTrue("NT$ 1,543" in texts, "the card unpaid is the sum of both cards. Texts: $texts")
        assertTrue("NT$ 8,957" in texts, "the net assets. Texts: $texts")
        assertTrue("信用卡未繳 NT$ 1,543" in texts, "the line of the row. Texts: $texts")
        assertFalse("NT$ 10,000" in texts)
    }

    @Test
    fun aCatchUpThatMadeARecordShowsItsMessageOnTheHomeAndTheHomeReadsAgain() {
        seedAccountCardAndPoints()
        open()
        assertTrue("NT$ 10,000" in texts)

        aCatchUpRunThatSavesARecordInTheLastMonth()
        waitForText("已補建 1 筆週期紀錄。")
        waitForText("NT$ 10,300")
        compose.waitForIdle()

        assertTrue("已補建 1 筆週期紀錄。" in texts, "the message shows on the home page. Texts: $texts")
        assertTrue("NT$ 8,957" in texts, "the net assets are read again. Texts: $texts")
    }

    @Test
    fun aFailedCatchUpShowsItsErrorMessageOnTheHomeAndKeepsTheContent() {
        seedAccountCardAndPoints()
        open()

        val started = app.catchUp.start(CoroutineScope(Job() + Dispatchers.Default)) { CatchUpResult.Failed }
        assertTrue(started)
        waitForText("補建週期紀錄失敗，將於下次開啟 App 或回到前景時重試。")
        compose.waitForIdle()

        assertTrue("NT$ 10,000" in texts, "the page keeps its content. Texts: $texts")
        assertTrue("NT$ 8,657" in texts)
    }

    @Test
    fun anAppWithNoAccountShowsTheEmptyPageWithThreeZeroFiguresAndNoHint() {
        open()

        compose.assertShownInOrder("總資產", "NT$ 0", "信用卡未繳", "淨資產", "NT$ 0", "NT$ 0", "新增紀錄", "帳戶", "尚無帳戶，請先新增帳戶")
        assertFalse("上個月尚未對帳" in texts)
    }

    @Test
    fun anAppWithOnlyAPointsAccountShowsThreeZeroFiguresAndOnlyTheGroup() {
        seed { s -> s.accounts.create("商店會員點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 1_234) }

        open()

        compose.assertShownInOrder("總資產", "NT$ 0", "信用卡未繳", "淨資產", "NT$ 0", "NT$ 0", "新增紀錄", "點數", "商店會員點數", "1,234 點")
        // Between the button and the group no label 帳戶 stands (the tab 帳戶 of the bottom bar is another text).
        assertEquals(emptyList(), texts.dropWhile { it != "新增紀錄" }.drop(1).takeWhile { it != "點數" })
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

    @Test
    fun aFailedLaterLoadShowsTheQueryFailureMessageAndKeepsTheContentAndTheHintThenTheNextGoodLoadClearsTheFailure() {
        seedAccountCardAndPoints()
        open()
        waitForText("上個月尚未對帳")

        renameTable("card", "card_unreadable")
        tap("首頁")
        waitForText("查詢失敗，請重新操作。")
        compose.waitForIdle()

        assertTrue("NT$ 10,000" in texts && "NT$ 8,657" in texts, "the page keeps the earlier figures. Texts: $texts")
        assertTrue("信用卡未繳 NT$ 1,343" in texts && "商店會員點數" in texts, "the page keeps the earlier rows. Texts: $texts")
        assertTrue("上個月尚未對帳" in texts, "the hint of the earlier content stays. Texts: $texts")

        renameTable("card_unreadable", "card")
        seed { s -> s.cards.create(CardDraft("第二張卡", accountId, initialUnpaid = 200)) }
        tap("首頁")
        waitForText("NT$ 1,543")
        compose.waitForIdle()

        assertTrue("NT$ 8,457" in texts, "the next good load replaces the content. Texts: $texts")
    }

    @Test
    fun aFailedFirstLoadShowsTheQueryFailureMessageAndNoFigureNoLabelAndNoList() {
        seedAccountCardAndPoints()
        renameTable("card", "card_unreadable")

        open()
        waitForText("查詢失敗，請重新操作。")
        compose.waitForIdle()

        compose.assertNotShown("總資產", "信用卡未繳", "淨資產", "載入中", "—", "玉山銀行活存帳戶", "點數", "上個月尚未對帳")
        assertTrue("新增紀錄" in texts)
    }

    @Test
    fun theHintOfADarkThemeAppShowsTheSameTextAndOpensThePage() {
        seedAccountCardAndPoints()
        open(dark = true)
        waitForText("上個月尚未對帳")

        tap("上個月尚未對帳")
        waitForText(lastMonthText)

        assertTrue(lastMonthText in texts)
    }
}
