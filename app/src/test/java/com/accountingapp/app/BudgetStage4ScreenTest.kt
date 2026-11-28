package com.accountingapp.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceExtraColors
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.budget.BudgetService
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.budget.InMemoryBudgetRepository
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.systemToday
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.BudgetDialogState
import com.accountingapp.presentation.BudgetPageModel
import com.accountingapp.presentation.BudgetPageState
import com.accountingapp.presentation.BudgetRowItem
import com.accountingapp.presentation.BudgetTapResult
import com.accountingapp.presentation.SaveButtonLook
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// ---------------------------------------------------------------------------------------------------------------------------------
// The stage-4 budget page (預算管理-預算.md: 預算, 帳戶預算, 分類預算, 設定預算 Dialog; decisions D-91, D-114).
// Frames: `stage-4 預算 手續費、刷卡與對帳調整計入` (255:2), `stage-4 預算 固定分類未設預算 不設限` (255:178),
//         `stage-4 設定預算 Dialog 手續費` (255:350), `stage-4 設定預算 Dialog 對帳調整` (255:554).
// The rules (used amounts, rows, messages, field checks) are asserted in `:shared` (`BudgetStage4Test`, `BudgetPageStage4Test`,
// `BudgetPageModelTest`); the tests here show what the screen decides to draw from them.
// ---------------------------------------------------------------------------------------------------------------------------------

private fun row(
    name: String,
    budget: String = "5,000",
    used: String = "55",
    remaining: String = "4,945",
    overspent: Boolean = false,
    progress: Float? = 0.011f,
) = BudgetRowItem("id-$name", name, budget, used, remaining, overspent, progress)

private fun pageState(
    loading: Boolean = false,
    accounts: List<BudgetRowItem> = emptyList(),
    categories: List<BudgetRowItem> = emptyList(),
    accountsEmpty: String? = null,
    categoriesEmpty: String? = null,
) = BudgetPageState(YearMonth(2026, 11), loading, accounts, categories, accountsEmpty, categoriesEmpty, message = null)

/** The decisions of the screen that take no Compose runtime: which area of a table draws, how a card looks, what the dialog controls do, and the theme-only rule. */
class BudgetStage4ScreenTest {
    // ---- the area of a table (預算管理-預算.md 情境: 載入與切換月份) ----

    @Test
    fun aTableThatLoadsDrawsTheLoadingCardWhateverElseTheStateHolds() {
        assertEquals(BudgetArea.Loading, budgetAreaOf(loading = true, rows = emptyList(), emptyText = null))
        assertEquals(BudgetArea.Loading, budgetAreaOf(loading = true, rows = listOf(row("現金")), emptyText = "查無資料"))
    }

    @Test
    fun aTableWithTheMessageNoDataAfterALoadDrawsTheMessageAndNoRow() {
        assertEquals(BudgetArea.Empty, budgetAreaOf(loading = false, rows = emptyList(), emptyText = "查無資料"))
    }

    @Test
    fun aTableWithRowsDrawsTheRows() {
        assertEquals(BudgetArea.Rows, budgetAreaOf(loading = false, rows = listOf(row("現金")), emptyText = null))
    }

    @Test
    fun aTableOfAFirstLoadThatFailedDrawsNothing() {
        assertEquals(BudgetArea.Blank, budgetAreaOf(loading = false, rows = emptyList(), emptyText = null))
    }

    // ---- the look of a card (frames 255:2, 255:178) ----

    @Test
    fun aRowWithABudgetDrawsNormalTextsAndAPrimaryBar() {
        val look = budgetCardLook(row("餐飲", "8,000", "2,115", "5,885", progress = 0.26f))

        assertEquals(BudgetCardLook(BudgetTextRole.Normal, BudgetTextRole.Normal, BudgetBarRole.Primary), look)
    }

    @Test
    fun aFixedRowWithNoBudgetDrawsMutedBudgetAndRemainingTextAndNoBar() {
        val look = budgetCardLook(row("手續費", "不設限", "15", "-", progress = null))

        assertEquals(BudgetCardLook(BudgetTextRole.Muted, BudgetTextRole.Muted, null), look)
    }

    @Test
    fun anOverspentRowDrawsTheRemainingTextAndTheBarInTheWarningStyleAndKeepsTheBudgetNormal() {
        val look = budgetCardLook(row("手續費", "100", "120", "超支 20", overspent = true, progress = 1f))

        assertEquals(BudgetCardLook(BudgetTextRole.Normal, BudgetTextRole.Warning, BudgetBarRole.Warning), look)
    }

    @Test
    fun aRowThatUsedNothingDrawsTheEmptyBarAsABarOfNormalTexts() {
        val look = budgetCardLook(row("對帳調整", "1,000", "0", "1,000", progress = 0f))

        assertEquals(BudgetCardLook(BudgetTextRole.Normal, BudgetTextRole.Normal, BudgetBarRole.Primary), look)
    }

    // ---- the controls of the dialog (設定預算 Dialog 欄位說明, 情境) ----

    private val dialog = run {
        val world = BudgetWorld()
        world.secondExample()
        val model = world.model()
        model.open()
        model.load()
        assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(world.fixedId("手續費")))
        model.dialogState!!
    }

    @Test
    fun anOpenDialogThatDoesNotSaveHasThreeButtonsOnAndNoSavingMask() {
        val controls = budgetDialogControls(dialog)

        assertEquals(BudgetDialogControls(showsSavingMask = false, unlimitedEnabled = true, cancelEnabled = true, saveButton = dialog.saveButton), controls)
        assertEquals(SaveButtonLook.ENABLED, controls.saveButton)
    }

    @Test
    fun whileASaveRunsTheDialogDrawsTheSavingMaskAndSwitchesUnlimitedAndCancelOffAndSaveTakesNoTap() {
        val saving = dialog.copy(saving = true)

        val controls = budgetDialogControls(saving)

        assertTrue(controls.showsSavingMask)
        assertFalse(controls.unlimitedEnabled)
        assertFalse(controls.cancelEnabled)
        assertEquals(SaveButtonLook.SAVING, controls.saveButton)
        assertFalse(controls.saveButton.takesTap)
        assertFalse(controls.saveButton.drawnDisabled, "儲存 keeps its normal colours while the save runs")
    }

    @Test
    fun anEmptyOrInvalidAmountDrawsSaveDisabledAndAValidAmountDrawsSaveOn() {
        assertTrue(budgetDialogControls(dialog.copy(text = "")).saveButton.drawnDisabled)
        assertTrue(budgetDialogControls(dialog.copy(text = "0")).saveButton.drawnDisabled)
        assertTrue(budgetDialogControls(dialog.copy(text = "1000000000")).saveButton.drawnDisabled)
        assertFalse(budgetDialogControls(dialog.copy(text = "999999999")).saveButton.drawnDisabled)
        assertFalse(budgetDialogControls(dialog.copy(text = "1")).saveButton.drawnDisabled)
    }

    // ---- the theme only (the stack rule: no screen holds a literal colour, font size, or font family) ----

    private val main: File = listOf(File("src/main/java/com/accountingapp/app"), File("app/src/main/java/com/accountingapp/app")).first { it.isDirectory }

    /** The search terms of the rule; `Color.Transparent` and `Color.Unspecified` are allowed. */
    private val literals = mapOf(
        "a colour from hex" to Regex("""Color\(\s*0x"""),
        "a colour from a number or a named channel" to Regex("""Color\(\s*(\d|\.\d|red\s*=|green\s*=|blue\s*=|alpha\s*=)"""),
        "a named colour that is not Transparent or Unspecified" to Regex("""\bColor\.(?!Transparent\b|Unspecified\b)\w+"""),
        "a font size" to Regex("""fontSize"""),
        "a number in sp or em" to Regex("""[\d)]\w*\s*\.(sp|em)\b"""),
        "a text unit" to Regex("""TextUnit"""),
        "a font family" to Regex("""[fF]ontFamily"""),
    )

    private fun codeLines(path: String): List<Pair<Int, String>> {
        val file = File(main, path)
        check(file.isFile) { "missing file $path" }
        return file.readLines().withIndex()
            .map { (index, line) -> index + 1 to line.trim() }
            .filterNot { (_, line) -> line.startsWith("//") || line.startsWith("*") || line.startsWith("/*") }
    }

    @Test
    fun theBudgetScreenHoldsNoLiteralColourFontSizeLineHeightOrFontFamily() {
        val found = codeLines("BudgetScreen.kt").flatMap { (number, line) ->
            literals.filterValues { it.containsMatchIn(line) }.keys.map { "BudgetScreen.kt:$number ($it) $line" }
        }

        assertEquals(emptyList(), found, "literal colour, font size, or font family in the budget screen:\n${found.joinToString("\n")}")
    }

    /** The terms have to find a literal in each of its forms, else the scan above lets a literal pass; theme references stay free. */
    @Test
    fun theSearchTermsFindALiteralInEachOfItsFormsAndLetThemeReferencesPass() {
        val literalLines = listOf(
            "val a = Color(0xFF123456)",
            "val a = Color(255)",
            "val a = Color(red = 1f, green = 0f, blue = 0f)",
            "val a = Color.Red",
            "val a = TextStyle(fontSize = 12.sp)",
            "private val MIN = 8.sp",
            "style.copy(lineHeight = 48.sp)",
            "style.copy(lineHeight = 1.5.em)",
            "style.copy(lineHeight = TextUnit.Unspecified)",
            "val a = FontFamily.Serif",
        )
        val themeLines = listOf(
            "MaterialTheme.typography.bodySmall",
            "MaterialTheme.colorScheme.onSurface",
            "color = Color.Transparent",
            "val shape = RoundedCornerShape(16.dp)",
            "Modifier.height(56.dp)",
        )

        val missed = literalLines.filter { line -> literals.values.none { it.containsMatchIn(line) } }
        val wrong = themeLines.filter { line -> literals.values.any { it.containsMatchIn(line) } }

        assertEquals(emptyList(), missed, "literal lines that no term finds")
        assertEquals(emptyList(), wrong, "theme lines that a term reports")
    }
}

/** In-memory services of the budget page, and the second calculation example of 預算管理.md (2026/11) written into them. */
internal class BudgetWorld {
    private val accountStore = InMemoryAccountRepository()
    private val cardStore = InMemoryCardRepository()
    private val categoryStore = InMemoryCategoryRepository()
    private val transactionStore = InMemoryTransactionRepository()
    private val paymentStore = InMemoryCardPaymentRepository()
    val accounts = AccountService(accountStore, InMemoryPointsRecordRepository(), cardStore)
    val cards = CardService(cardStore, accountStore)
    val categories = CategoryService(categoryStore)
    val transactions = TransactionService(
        transactionStore, accountStore, categoryStore, clock = { 5_000L }, stores = InMemoryStoreRepository(), cards = cardStore, payments = paymentStore,
    )
    val budgets = BudgetService(InMemoryBudgetRepository(), accounts, categories, transactionStore)
    val november = YearMonth(2026, 11)

    init {
        categories.ensureFixedCategories()
    }

    fun fixedId(name: String): String = categories.list(CategoryType.EXPENSE).first { it.fixed && it.name == name }.id

    fun accountId(name: String): String = accountStore.getAll().first { it.name == name }.id

    fun model(today: CalendarDate = CalendarDate(2026, 11, 21)) = BudgetPageModel(budgets, today = { today })

    /** 現金 and 銀行 with the budgets 5,000 and 10,000, 餐飲 8,000, 手續費 100, 對帳調整 1,000, and the records of the example (used 55, 2,115, 2,115, 15, 40). */
    fun secondExample() {
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        val cash = accounts.create("現金", AccountType.CASH, 0)
        val bank = accounts.create("銀行", AccountType.CURRENT, 0)
        val yushan = cards.create(CardDraft("玉山", bank.id))
        budgets.setAmount(BudgetTarget.account(cash.id), november, 5_000)
        budgets.setAmount(BudgetTarget.account(bank.id), november, 10_000)
        budgets.setAmount(BudgetTarget.category(food.id), november, 8_000)
        budgets.setAmount(BudgetTarget.category(fixedId("手續費")), november, 100)
        budgets.setAmount(BudgetTarget.category(fixedId("對帳調整")), november, 1_000)
        transactions.add(TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 11, 5), 2_000, cash.id, toAccountId = bank.id, fee = 15))
        transactions.add(TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 8), 1_800, bank.id, categoryId = food.id, cardId = yushan.id))
        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 11, 12), 1_000, bank.id, categoryId = food.id, cardId = yushan.id,
                consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.5"), twdAmount = 315,
            ),
        )
        transactions.add(TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 30), 40, cash.id, categoryId = fixedId("對帳調整")))
    }
}

/** The page as the Compose runtime draws it, from the state of the real [BudgetPageModel] (frames 255:2, 255:178, 255:350, 255:554). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class BudgetStage4ContentTest {
    // A tall phone: the page shows its five cards without scrolling, so every text is in the tree.
    private val phone = Phone(360, 1800, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = BudgetWorld()
    private lateinit var model: BudgetPageModel
    private var state by mutableStateOf(pageState(loading = true))
    private var dialogState by mutableStateOf<BudgetDialogState?>(null)
    private val taps = mutableListOf<String>()

    private fun show(dark: Boolean = false, init: () -> Unit = {}) {
        init()
        model = world.model()
        state = model.open()
        state = model.load()
        draw(dark)
    }

    /** Draws the content for [state] and [dialogState]: the callbacks do what the screen does with the model, without a thread. */
    private fun draw(dark: Boolean) {
        compose.setContent {
            AccountingAppTheme(dark = dark) {
                BudgetPageContent(
                    state = state,
                    dialogState = dialogState,
                    onPreviousMonth = { taps += "previous"; state = model.previousMonth(); state = model.load() },
                    onNextMonth = { taps += "next"; state = model.nextMonth(); state = model.load() },
                    onTapAccount = { taps += "account:$it"; model.tapAccount(it); dialogState = model.dialogState },
                    onTapCategory = { taps += "category:$it"; model.tapCategory(it); dialogState = model.dialogState },
                    onEdit = { dialogState = model.editAmount(it) },
                    onCancel = { taps += "cancel"; model.cancelDialog(); dialogState = null },
                    onSave = { dialog, text -> taps += "save"; model.beginSave(); dialogState = model.dialogState; model.saveAmount(dialog, text); dialogState = model.dialogState; state = model.state; state = model.load() },
                    onUnlimited = { dialog -> taps += "unlimited"; model.beginSave(); dialogState = model.dialogState; model.saveUnlimited(dialog); dialogState = model.dialogState; state = model.state; state = model.load() },
                )
            }
        }
        compose.waitForIdle()
    }

    private val texts get() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()

    /** The texts of the page in reading order (top to bottom, then left to right), the dialog window left out. */
    private fun pageTexts(): List<String> {
        val page = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().root
        return texts.filter { it.root === page }
            .sortedWith(compareBy({ it.boundsInRoot.top.toInt() }, { it.boundsInRoot.left }))
            .map { it.config[SemanticsProperties.Text].joinToString("") { part -> part.text } }
    }

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun textColors(text: String): List<Color> {
        val nodes = compose.onAllNodes(hasText(text), useUnmergedTree = true)
        return (0 until nodes.fetchSemanticsNodes().size).map { index ->
            val layouts = mutableListOf<TextLayoutResult>()
            nodes[index].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            layouts.first().layoutInput.style.color
        }
    }

    private fun cardBounds(name: String) = compose.onAllNodes(hasClickAction() and hasText(name)).fetchSemanticsNodes().first().boundsInRoot

    private fun field(): SemanticsNode = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().single()

    private fun fieldText(): String = field().config[SemanticsProperties.EditableText].text

    // ---- frame 255:2 `stage-4 預算 手續費、刷卡與對帳調整計入` ----

    private val firstFrameTexts = listOf(
        "預算", "2026/11", "帳戶預算",
        "現金", "預算", "已用金額", "剩餘金額", "5,000", "55", "4,945",
        "銀行", "預算", "已用金額", "剩餘金額", "10,000", "2,115", "7,885",
        "分類預算",
        "餐飲", "預算", "已用金額", "剩餘金額", "8,000", "2,115", "5,885",
        "手續費", "預算", "已用金額", "剩餘金額", "100", "15", "85",
        "對帳調整", "預算", "已用金額", "剩餘金額", "1,000", "40", "960",
    )

    private fun assertFrameTexts(expected: List<String>) {
        // Each card draws its name first and then the labels and the values in two rows: sort inside a card by label row, so the check holds the texts, not pixel rows.
        val actual = pageTexts()
        assertEquals(expected.sorted(), actual.sorted(), "the texts of the page")
        assertEquals(expected.first(), actual.first(), "the bar title comes first")
    }

    @Test
    fun theFirstFrameShowsTheBarTheMonthTheTwoSectionsAndTheFiveCardsWithTheTextsOfTheFrame() {
        show { world.secondExample() }

        assertFrameTexts(firstFrameTexts)
        val names = pageTexts().filter { it in setOf("現金", "銀行", "餐飲", "手續費", "對帳調整", "帳戶預算", "分類預算") }
        // The frame draws 餐飲 before the two fixed rows; the document (預算管理-預算.md 分類預算: the order of the category list, 收支分類-分類列表.md 排序:
        // fixed categories first) puts 手續費 and 對帳調整 first, and `BudgetStage4Test` of :shared asserts that order. The screen draws the rows as the model gives them.
        assertEquals(listOf("帳戶預算", "現金", "銀行", "分類預算", "手續費", "對帳調整", "餐飲"), names, "sections, then the cards in the order of the document")
    }

    @Test
    fun theFirstFrameInTheDarkThemeShowsTheSameTexts() {
        show(dark = true) { world.secondExample() }

        assertFrameTexts(firstFrameTexts)
    }

    @Test
    fun noCardOfTheFirstFrameShowsNoLimitAndEachOfTheFiveCardsIs137High() {
        show { world.secondExample() }

        assertEquals(0, count("不設限"))
        listOf("現金", "銀行", "餐飲", "手續費", "對帳調整").forEach { assertEquals(137f, cardBounds(it).height, "card $it (frames 255:108 to 255:164)") }
    }

    @Test
    fun theTextsThatOnlyScreensJsonHasAreNotDrawn() {
        show { world.secondExample() }

        val drawn = pageTexts().joinToString("\n")
        listOf(
            "已用金額計入轉帳手續費", "固定分類「手續費」", "設定預算：手續費", "設定預算：對帳調整", "情境訊息",
            "手續費、刷卡與對帳調整計入", "固定分類未設預算", "進入頁面或切換月份時",
        ).forEach { assertFalse(it in drawn, "[$it] only screens.json has; no frame draws it") }
    }

    // ---- frame 255:178 `stage-4 預算 固定分類未設預算 不設限` ----

    private fun withoutBudgetsOfTheFixedRows() {
        world.secondExample()
        val month = world.november
        world.budgets.setUnlimited(BudgetTarget.category(world.fixedId("手續費")), month)
        world.budgets.setUnlimited(BudgetTarget.category(world.fixedId("對帳調整")), month)
    }

    private val secondFrameTexts = listOf(
        "預算", "2026/11", "帳戶預算",
        "現金", "預算", "已用金額", "剩餘金額", "5,000", "55", "4,945",
        "銀行", "預算", "已用金額", "剩餘金額", "10,000", "2,115", "7,885",
        "分類預算",
        "餐飲", "預算", "已用金額", "剩餘金額", "8,000", "2,115", "5,885",
        "手續費", "預算", "已用金額", "剩餘金額", "不設限", "15", "-",
        "對帳調整", "預算", "已用金額", "剩餘金額", "不設限", "40", "-",
    )

    @Test
    fun theFixedRowsWithNoBudgetShowNoLimitTheUsedAmountAndADashAsInTheSecondFrame() {
        show { withoutBudgetsOfTheFixedRows() }

        assertFrameTexts(secondFrameTexts)
    }

    @Test
    fun aFixedRowWithNoBudgetIs117HighBecauseItHasNoBarAndTheRowsWithABudgetAre137() {
        show { withoutBudgetsOfTheFixedRows() }

        assertEquals(117f, cardBounds("手續費").height)
        assertEquals(117f, cardBounds("對帳調整").height)
        assertEquals(137f, cardBounds("餐飲").height)
    }

    private fun assertNoLimitRowsAreMuted(dark: Boolean) {
        val muted = tealFinanceSecondaryTextColor(tealFinanceColorScheme(dark))
        show(dark) { withoutBudgetsOfTheFixedRows() }

        assertEquals(listOf(muted, muted), textColors("不設限"), "不設限 of the two rows")
        assertEquals(listOf(muted, muted), textColors("-"), "the dash of the two rows")
        assertEquals(listOf(tealFinanceColorScheme(dark).onSurface), textColors("15"), "the used amount keeps the normal colour")
    }

    @Test
    fun noLimitAndTheDashOfAFixedRowAreDrawnInTheMutedColourInTheLightTheme() = assertNoLimitRowsAreMuted(dark = false)

    @Test
    fun noLimitAndTheDashOfAFixedRowAreDrawnInTheMutedColourInTheDarkTheme() = assertNoLimitRowsAreMuted(dark = true)

    // ---- states of the table (載入與切換月份) ----

    @Test
    fun whileTheMonthLoadsEachTableDrawsOneLoadingCardAndNoRow() {
        show { world.secondExample() }
        state = model.nextMonth()
        compose.waitForIdle()

        assertEquals(2, count("載入中"), "one loading card for each table")
        assertEquals(0, count("現金") + count("銀行") + count("餐飲") + count("手續費"), "no row while it loads")
        assertEquals(1, count("帳戶預算"))
        assertEquals(1, count("分類預算"))
        assertEquals(1, count("2026/12"), "the switcher shows the month that loads")
    }

    @Test
    fun anEmptyAccountTableDrawsNoDataAndTheCategoryTableKeepsItsRows() {
        show()

        assertEquals(1, count("查無資料"), "the accounts table only")
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasText("手續費")).fetchSemanticsNodes().size, "the fixed category rows are there with no account")
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasText("對帳調整")).fetchSemanticsNodes().size)
        assertEquals(0, count("載入中"))
    }

    @Test
    fun whenBothTablesHaveNoRowEachDrawsTheMessageNoData() {
        state = pageState(accountsEmpty = "查無資料", categoriesEmpty = "查無資料")
        model = world.model()
        draw(dark = false)

        assertEquals(2, count("查無資料"))
        assertEquals(0, count("載入中"))
    }

    @Test
    fun aFirstLoadThatFailedDrawsTheSectionTitlesAndTheMonthButNoRowNoLoadingAndNoMessageInTheTables() {
        state = pageState()
        model = world.model()
        draw(dark = false)

        assertEquals(listOf("預算", "2026/11", "帳戶預算", "分類預算"), pageTexts())
    }

    // ---- taps ----

    @Test
    fun aTapOnACardOfAnAccountOrACategoryAsksForThatRowAndTheMonthButtonsSwitchTheMonth() {
        show { world.secondExample() }

        compose.onAllNodes(hasClickAction() and hasText("現金"))[0].performClick()
        compose.onAllNodes(hasClickAction() and hasText("手續費"))[0].performClick()
        compose.onAllNodes(hasClickAction() and hasContentDescription("上個月"))[0].performClick()
        compose.onAllNodes(hasClickAction() and hasContentDescription("下個月"))[0].performClick()

        assertEquals(listOf("account:${world.accountId("現金")}", "category:${world.fixedId("手續費")}", "previous", "next"), taps)
    }

    // ---- the dialog: frames 255:350 and 255:554 ----

    private fun openDialogOf(name: String) {
        compose.onAllNodes(hasClickAction() and hasText(name))[0].performClick()
        compose.waitForIdle()
    }

    private val dialogTexts get() = texts.map { it.config[SemanticsProperties.Text].joinToString("") { part -> part.text } }

    @Test
    fun theRowFeeOpensTheDialogWithItsNameAndMonthAndTheFrameTexts() {
        show { world.secondExample() }

        openDialogOf("手續費")

        listOf("設定預算", "手續費（2026/11）", "預算金額", "此變更也會套用到之後沒有自己金額的月份", "不設限", "取消", "儲存").forEach {
            assertTrue(dialogTexts.any { text -> text == it }, "the dialog of frame 255:350 draws [$it]; texts: $dialogTexts")
        }
        assertEquals("100", fieldText(), "the amount in effect (frame 255:350 draws 100)")
    }

    @Test
    fun theRowAdjustmentOpensTheDialogWithItsNameAndMonthAndTheAmountWithAThousandsSeparator() {
        show { world.secondExample() }

        openDialogOf("對帳調整")

        assertTrue(dialogTexts.any { it == "對帳調整（2026/11）" }, "the subject line of frame 255:554; texts: $dialogTexts")
        assertEquals("1,000", fieldText(), "frame 255:554 draws the amount 1,000 with its separator")
        assertEquals("1000", dialogState!!.text, "the text of the model stays digits")
    }

    @Test
    fun theDialogInTheDarkThemeDrawsTheSameTexts() {
        show(dark = true) { world.secondExample() }

        openDialogOf("對帳調整")

        listOf("設定預算", "對帳調整（2026/11）", "預算金額", "此變更也會套用到之後沒有自己金額的月份", "不設限", "取消", "儲存").forEach {
            assertTrue(dialogTexts.any { text -> text == it }, "[$it] in the dark dialog")
        }
        assertEquals("1,000", fieldText())
    }

    @Test
    fun aFixedRowWithNoBudgetOpensTheDialogWithADashAndSaveOff() {
        show { withoutBudgetsOfTheFixedRows() }

        openDialogOf("手續費")

        assertEquals("-", fieldText(), "the empty value of a row with no budget is displayed as a dash")
        assertEquals("", dialogState!!.text, "the dash is not text")
        assertEquals(1, compose.onAllNodes(hasText("儲存") and !isEnabled()).fetchSemanticsNodes().size, "儲存 is off")
    }

    @Test
    fun anInvalidAmountDrawsTheMessageOfTheFieldAndSaveOffAndAValidAmountTakesItAway() {
        show { world.secondExample() }
        openDialogOf("手續費")
        val message = "預算金額須為 1 至 999,999,999 的整數。"
        assertEquals(0, count(message), "no message at open")

        compose.onNode(hasSetTextAction()).performTextReplacement("0")
        compose.waitForIdle()
        assertEquals(1, count(message), "0 is out of range")
        assertEquals(1, compose.onAllNodes(hasText("儲存") and !isEnabled()).fetchSemanticsNodes().size, "儲存 is off with the message")

        compose.onNode(hasSetTextAction()).performTextReplacement("1000000000")
        compose.waitForIdle()
        assertEquals(1, count(message), "1,000,000,000 is out of range")

        compose.onNode(hasSetTextAction()).performTextReplacement("250")
        compose.waitForIdle()
        assertEquals(0, count(message), "a valid amount takes the message away")
        assertEquals("250", fieldText())
        assertEquals(0, compose.onAllNodes(hasText("儲存") and !isEnabled()).fetchSemanticsNodes().size, "儲存 is on")
    }

    @Test
    fun aTypedAmountIsDrawnWithItsThousandsSeparator() {
        show { world.secondExample() }
        openDialogOf("手續費")

        compose.onNode(hasSetTextAction()).performTextReplacement("1234567")
        compose.waitForIdle()

        assertEquals("1,234,567", fieldText())
        assertEquals("1234567", dialogState!!.text)
    }

    @Test
    fun whileTheSaveRunsTheDialogDrawsTheSavingMaskWithItsLabelAndUnlimitedAndCancelAreOffAndSaveTakesNoTap() {
        show { world.secondExample() }
        openDialogOf("手續費")
        assertEquals(0, count("儲存中"), "no mask before the save")

        assertTrue(model.beginSave())
        dialogState = model.dialogState
        compose.waitForIdle()

        assertEquals(1, count("儲存中"), "the saving mask shows its label")
        listOf("不設限", "取消").forEach {
            assertEquals(0, compose.onAllNodes(hasText(it) and hasClickAction() and isEnabled()).fetchSemanticsNodes().size, "$it is off while saving")
        }
        compose.onAllNodes(hasClickAction() and hasText("儲存")).onLast().performClick()
        compose.onAllNodes(hasClickAction() and hasText("不設限")).onLast().performClick()
        assertEquals(listOf("category:${world.fixedId("手續費")}"), taps, "a tap on 儲存 or 不設限 starts nothing while the save runs")
    }

    @Test
    fun theButtonsSaveUnlimitedAndCancelDoWhatTheModelDoesAndTheDialogClosesWithTheNewRow() {
        show { world.secondExample() }
        openDialogOf("手續費")
        compose.onNode(hasSetTextAction()).performTextReplacement("250")
        compose.onAllNodes(hasClickAction() and hasText("儲存")).onLast().performClick()
        compose.waitForIdle()

        assertEquals(null, dialogState, "the dialog closes after the save")
        assertEquals(1, count("250"), "the row of 手續費 shows the new budget")
        assertEquals(1, count("235"), "and the remaining 250 - 15")

        openDialogOf("手續費")
        compose.onAllNodes(hasClickAction() and hasText("不設限")).onLast().performClick()
        compose.waitForIdle()

        assertEquals(null, dialogState)
        assertEquals(1, count("不設限"), "the row of 手續費 shows no limit")

        openDialogOf("手續費")
        compose.onAllNodes(hasClickAction() and hasText("取消")).onLast().performClick()
        compose.waitForIdle()
        assertEquals(null, dialogState, "取消 closes the dialog")
        assertEquals(listOf("category:${world.fixedId("手續費")}", "save", "category:${world.fixedId("手續費")}", "unlimited", "category:${world.fixedId("手續費")}", "cancel"), taps)
    }

    // ---- an overspent row ----

    private fun assertOverspentRowIsWarning(dark: Boolean) {
        val extra = tealFinanceExtraColors(dark)
        state = pageState(
            accounts = listOf(row("現金", "100", "120", "超支 20", overspent = true, progress = 1f)),
            categories = listOf(row("餐飲")),
        )
        model = world.model()
        draw(dark)

        assertEquals(listOf(extra.warning), textColors("超支 20"))
        assertEquals(listOf(tealFinanceColorScheme(dark).onSurface), textColors("4,945"), "a row with room keeps the normal colour")
    }

    @Test
    fun anOverspentRowDrawsTheTextOverspentInTheWarningColourOfTheLightTheme() = assertOverspentRowIsWarning(dark = false)

    @Test
    fun anOverspentRowDrawsTheTextOverspentInTheWarningColourOfTheDarkTheme() = assertOverspentRowIsWarning(dark = true)
}

/**
 * The real [BudgetScreen] over the database of the app (the model, the Compose states, and the threads of the screen), as the redraw proof of
 * an edit: a change of the text in the dialog draws the field, the message, and 儲存 again, and a save draws the row again. The state values
 * of the screen are immutable data classes held in `mutableStateOf`, so a new value compares unequal and draws again; this test shows it on
 * the real screen, not on the model.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class BudgetScreenRedrawTest {
    private val phone = Phone(360, 1800, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val app: AppContainer by lazy { AppContainer(ApplicationProvider.getApplicationContext<Application>()) }
    private val today = systemToday()
    private val month = "%d/%02d".format(today.year, today.month)
    private val messages = mutableListOf<Pair<String, Boolean>>()

    /** The second example of 預算管理.md in the month of today: 現金 55 of 5,000, 銀行 2,115 of 10,000, 手續費 15 of 100, 對帳調整 40 of 1,000. */
    private fun seedSecondExample() = runBlocking {
        app.db { s ->
            val ym = YearMonth(today.year, today.month)
            val first = CalendarDate(today.year, today.month, 1)
            val cash = s.accounts.create("現金", AccountType.CASH, 0)
            val bank = s.accounts.create("銀行", AccountType.CURRENT, 0)
            val yushan = s.cards.create(CardDraft("玉山", bank.id))
            val food = s.categories.list(CategoryType.EXPENSE).first { it.name == "餐飲" }
            val fee = s.categories.list(CategoryType.EXPENSE).first { it.fixed && it.name == "手續費" }
            val adjustment = s.categories.list(CategoryType.EXPENSE).first { it.fixed && it.name == "對帳調整" }
            s.budgets.setAmount(BudgetTarget.account(cash.id), ym, 5_000)
            s.budgets.setAmount(BudgetTarget.account(bank.id), ym, 10_000)
            s.budgets.setAmount(BudgetTarget.category(food.id), ym, 8_000)
            s.budgets.setAmount(BudgetTarget.category(fee.id), ym, 100)
            s.budgets.setAmount(BudgetTarget.category(adjustment.id), ym, 1_000)
            s.transactions.add(TransactionDraft(TransactionType.TRANSFER, first, 2_000, cash.id, toAccountId = bank.id, fee = 15))
            s.transactions.add(TransactionDraft(TransactionType.EXPENSE, first, 1_800, bank.id, categoryId = food.id, cardId = yushan.id))
            s.transactions.add(
                TransactionDraft(
                    TransactionType.EXPENSE, first, 1_000, bank.id, categoryId = food.id, cardId = yushan.id,
                    consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.5"), twdAmount = 315,
                ),
            )
            s.transactions.add(TransactionDraft(TransactionType.EXPENSE, first, 40, cash.id, categoryId = adjustment.id))
        }
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        try {
            compose.waitUntil(10_000, condition)
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("not true after 10 s: $what; texts: ${compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString("") { p -> p.text } }}", e)
        }
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun cardTexts(name: String): List<String> =
        compose.onAllNodes(hasClickAction() and hasText(name)).fetchSemanticsNodes().first().config[SemanticsProperties.Text].map { it.text }

    private fun fieldText() = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().single().config[SemanticsProperties.EditableText].text

    private fun saveEnabled() = compose.onAllNodes(hasClickAction() and hasText("儲存") and isEnabled()).fetchSemanticsNodes().isNotEmpty()

    private fun openScreen() {
        seedSecondExample()
        compose.setContent { AccountingAppTheme(dark = false) { BudgetScreen(app, 0) { text, error -> messages += text to error } } }
        waitUntil("the rows are drawn") { shows("現金") && !shows("載入中") }
    }

    private fun tapCard(name: String) {
        val card = hasClickAction() and hasText(name)
        compose.onAllNodes(card)[0].performClick()
        waitUntil("the dialog of $name is open") { shows("設定預算") }
    }

    private fun waitForTheDialogToClose() = waitUntil("the dialog is closed and the page is loaded") { !shows("設定預算") && !shows("載入中") }

    @Test
    fun theRowsOfTheScreenShowTheSecondExampleOfTheDocument() {
        openScreen()

        assertEquals(listOf("手續費", "預算", "已用金額", "剩餘金額", "100", "15", "85").sorted(), cardTexts("手續費").sorted())
        assertEquals(listOf("對帳調整", "預算", "已用金額", "剩餘金額", "1,000", "40", "960").sorted(), cardTexts("對帳調整").sorted())
        assertEquals(listOf("現金", "預算", "已用金額", "剩餘金額", "5,000", "55", "4,945").sorted(), cardTexts("現金").sorted())
        assertEquals(listOf("銀行", "預算", "已用金額", "剩餘金額", "10,000", "2,115", "7,885").sorted(), cardTexts("銀行").sorted())
        assertEquals(1, count(month), "the switcher shows the month of today")
    }

    @Test
    fun theRowFeeOpensTheDialogWithItsNameAndMonthAndTheRowAdjustmentTheSameWithItsOwn() {
        openScreen()

        tapCard("手續費")
        assertTrue(shows("手續費（$month）"), "the dialog names the row and the month")
        assertEquals("100", fieldText())
        compose.onAllNodes(hasClickAction() and hasText("取消")).onLast().performClick()
        waitForTheDialogToClose()

        tapCard("對帳調整")
        assertTrue(shows("對帳調整（$month）"))
        assertEquals("1,000", fieldText())
        compose.onAllNodes(hasClickAction() and hasText("取消")).onLast().performClick()
        waitForTheDialogToClose()
        assertEquals(emptyList(), messages, "a cancel shows no message")
    }

    @Test
    fun anEditOfTheAmountDrawsTheFieldTheMessageAndTheSaveButtonAgainAndASaveDrawsTheRowAgain() {
        openScreen()
        tapCard("手續費")
        val message = "預算金額須為 1 至 999,999,999 的整數。"
        assertTrue(saveEnabled(), "the amount in effect is valid")

        compose.onNode(hasSetTextAction()).performTextReplacement("0")
        compose.waitForIdle()
        assertEquals("0", fieldText(), "the field draws the typed text")
        assertEquals(1, count(message), "the message of the field draws")
        assertFalse(saveEnabled(), "儲存 is off")

        compose.onNode(hasSetTextAction()).performTextReplacement("")
        compose.waitForIdle()
        assertEquals(0, count(message), "an empty field has no message")
        assertFalse(saveEnabled(), "儲存 is off for an empty amount")

        compose.onNode(hasSetTextAction()).performTextReplacement("250")
        compose.waitForIdle()
        assertEquals("250", fieldText())
        assertEquals(0, count(message))
        assertTrue(saveEnabled(), "儲存 is on again")

        compose.onAllNodes(hasClickAction() and hasText("儲存")).onLast().performClick()
        waitForTheDialogToClose()

        assertEquals(listOf("手續費", "預算", "已用金額", "剩餘金額", "250", "15", "235").sorted(), cardTexts("手續費").sorted(), "the row draws the new budget and remaining amount")
        assertEquals(listOf("設定成功，此對象(手續費)的預算已更新。" to false), messages)
    }

    @Test
    fun theButtonNoLimitDrawsTheRowWithNoLimitAndASecondSaveShowsTheSameMessageAgain() {
        openScreen()
        tapCard("手續費")
        compose.onAllNodes(hasClickAction() and hasText("不設限")).onLast().performClick()
        waitForTheDialogToClose()

        assertEquals(listOf("手續費", "預算", "已用金額", "剩餘金額", "不設限", "15", "-").sorted(), cardTexts("手續費").sorted())

        tapCard("手續費")
        assertEquals("-", fieldText(), "the dialog of a row with no budget draws the dash")
        compose.onNode(hasSetTextAction()).performTextReplacement("300")
        compose.onAllNodes(hasClickAction() and hasText("儲存")).onLast().performClick()
        waitForTheDialogToClose()

        assertEquals(listOf("手續費", "預算", "已用金額", "剩餘金額", "300", "15", "285").sorted(), cardTexts("手續費").sorted())
        assertEquals(List(2) { "設定成功，此對象(手續費)的預算已更新。" to false }, messages, "the same text shows again on a second action")
    }
}
