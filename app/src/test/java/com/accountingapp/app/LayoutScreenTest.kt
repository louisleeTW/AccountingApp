package com.accountingapp.app

import android.app.Application
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.data.AccountingServices
import com.accountingapp.data.SqlDelightCategoryRepository
import com.accountingapp.data.openAccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.systemToday
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The base of a layout test of one screen. A test class runs once for each phone of [Phones.ALL]: it fills the database of the
 * app, shows the whole app ([AppRoot], as `MainActivity` does) on that phone, goes to its screen with taps, and checks what the
 * real layout drew with [check].
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
abstract class LayoutScreenTest(protected val phone: Phone) {
    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = layoutComposeRule()

    private val app: AppContainer by lazy { AppContainer(ApplicationProvider.getApplicationContext<Application>()) }

    /** Today, the date that the app reads: the month page and the budget page open on its month. */
    protected val today: CalendarDate = systemToday()

    /** Writes the data of the test with the services of the app, before the app shows. */
    protected fun seed(block: (AccountingServices) -> Unit) = runBlocking { app.db(block) }

    /**
     * Leaves no enabled expense category, for the screens that show the hint 尚無可用分類. The app always has the fixed categories
     * 手續費 and 對帳調整, and no service can disable them (stage 4), so a second handle of the same database file turns them
     * into ordinary disabled categories after the app opened it; the screen then reads the same state as an app with no category.
     */
    protected fun seedWithoutEnabledExpenseCategories() {
        seed { s -> s.categories.list(CategoryType.EXPENSE).filterNot { it.fixed }.forEach { s.categories.disable(it.id) } }
        val categories = SqlDelightCategoryRepository(openAccountingDatabase(ApplicationProvider.getApplicationContext<Application>()))
        categories.getAll().filter { it.fixed && it.type == CategoryType.EXPENSE }.forEach { categories.save(it.copy(enabled = false, fixed = false)) }
        // The layout case needs this state: a write that changed nothing fails here, not as a test of another screen state.
        val enabled = categories.getAll().filter { it.type == CategoryType.EXPENSE && it.enabled }
        check(enabled.isEmpty()) { "An expense category is still enabled: ${enabled.map { it.name }}" }
    }

    /** Shows the app. The home page is the first page. [dark] chooses the colour scheme (light by default). */
    protected fun open(dark: Boolean = false) {
        compose.setContent { AccountingAppTheme(dark = dark) { AppRoot(app) } }
        waitFor("新增紀錄")
        settle()
    }

    /**
     * Waits until a text [text] is on the screen (a page reads its data off the main thread). A tap can land while a field still
     * reads its options or a sheet still moves, and then it opens nothing: when the text does not come, the last tap is made again.
     */
    protected fun waitFor(text: String) {
        val shows = { compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        repeat(TAP_RETRIES) {
            if (comesWithin(RETRY_MS, shows)) return
            lastTap?.invoke()
        }
        waitUntil("the text [$text] is on the screen", shows)
    }

    /** The last tap of the test, kept for [waitFor]; a step that is not a tap clears it. */
    private var lastTap: (() -> Unit)? = null

    /** True when [condition] holds within [millis]. */
    private fun comesWithin(millis: Long, condition: () -> Boolean): Boolean =
        try {
            compose.waitUntil(millis, condition)
            true
        } catch (e: ComposeTimeoutException) {
            false
        }

    /** Waits until [condition] holds; a wait that ends without it fails with the texts and the controls of the screen. */
    private fun waitUntil(what: String, condition: () -> Boolean) {
        try {
            compose.waitUntil(WAIT_MS, condition)
        } catch (e: ComposeTimeoutException) {
            val screen = audit()
            throw AssertionError("On $phone, after $WAIT_MS ms not true: $what. Texts: ${screen.texts.map { it.text }}. Controls: ${screen.controls.map { it.label }}", e)
        }
    }

    /**
     * Waits until the page or the sheet has read its data: no loading card (載入中) is on the screen, and no Loading card of the month page
     * (its word is Loading…, frames `stage-4 月份清單 Loading (切換檢視)`).
     */
    protected fun settle() {
        compose.waitForIdle()
        waitUntilGone("載入中")
        waitUntilGone("Loading…")
        compose.waitForIdle()
    }

    /**
     * Waits until a form has read its options: no loading ring is on the screen. A form shows its fields at once and reads the options
     * (the bound account, the default amount, the hint) afterwards off the main thread, with the ring in its pick field meanwhile; it draws
     * no text 載入中, so [settle] alone returns before the read ends. The ring is drawn from the first frame of the form, so the wait
     * cannot pass before the read began.
     */
    protected fun settleOptions() {
        compose.waitForIdle()
        waitUntil("no loading ring is on the screen") {
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
        settle()
    }

    /** Waits until no text [text] is on the screen. */
    protected fun waitUntilGone(text: String) {
        waitUntil("no text [$text] is on the screen") { compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
    }

    /** Taps the control with the text or the description [label]; [index] chooses one when the screen has more than one. */
    protected fun tap(label: String, index: Int = 0) {
        val matcher: SemanticsMatcher = hasClickAction() and (hasText(label) or hasContentDescription(label))
        val nodes = compose.onAllNodes(matcher)
        // A list draws only the rows that show: a row below the window comes into it first.
        if (nodes.fetchSemanticsNodes().size <= index) {
            runCatching { compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(matcher) }
            compose.waitForIdle()
        }
        val count = nodes.fetchSemanticsNodes().size
        if (count <= index) error("No control [$label] number $index on the screen. Controls: ${audit().controls.map { it.label }}")
        val click = {
            // A part of a form that is below the window comes into it first (a list has no such part: it draws only what shows).
            runCatching { nodes[index].performScrollTo() }
            nodes[index].performClick()
            compose.waitForIdle()
        }
        lastTap = click
        click()
    }

    /** Taps the last control with the text [label]: the one of the top window (a sheet or a menu above the page). */
    protected fun tapTop(label: String) {
        val matcher: SemanticsMatcher = hasClickAction() and hasText(label)
        val count = compose.onAllNodes(matcher).fetchSemanticsNodes().size
        if (count == 0) error("No control [$label] on the screen. Controls: ${audit().controls.map { it.label }}")
        val click = {
            compose.onAllNodes(matcher).onLast().performClick()
            compose.waitForIdle()
        }
        lastTap = click
        click()
    }

    /** Opens the options of the field [field] and picks [option]. */
    protected fun pick(field: String, option: String) {
        tap(field)
        settle()
        // The options are a second control with this text; the tap on the field is made again when they do not come.
        val options = { compose.onAllNodes(hasClickAction() and hasText(option)).fetchSemanticsNodes().isNotEmpty() }
        repeat(TAP_RETRIES) {
            if (comesWithin(RETRY_MS, options)) return@repeat
            lastTap?.invoke()
            settle()
        }
        tapTop(option)
        settle()
        lastTap = null
    }

    /** Types [text] in the text field with the label [label]. */
    protected fun type(label: String, text: String, index: Int = 0) {
        val field = compose.onAllNodes(hasSetTextAction() and hasText(label))
        if (field.fetchSemanticsNodes().size <= index) error("No text field [$label] number $index on the screen. Controls: ${audit().controls.map { it.label }}")
        runCatching { field[index].performScrollTo() }
        field[index].performTextReplacement(text)
        compose.waitForIdle()
        lastTap = null
    }

    /** Goes to a page of the bottom bar. */
    protected fun tab(label: String) {
        val click = {
            compose.onAllNodes(hasText(label) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))[0].performClick()
            compose.waitForIdle()
        }
        lastTap = click
        click()
    }

    /** Reads the screen. */
    protected fun audit(): LayoutAudit = compose.audit(phone)

    /**
     * Reads the screen and fails when it has a defect that [allowed] does not allow: a wrapped or cut text, clipped glyphs, a part
     * outside the window, parts on each other, or a touch area below 48 x 48. With the largest font scale ([Phones.LARGEST_FONT])
     * a wrap or an ellipsis counts only in the tight blocks, the parts whose text or label is in [tight]
     * ([LayoutAudit.findingsOf]). With [top] only the top window counts: the dialog, the sheet or the menu above the page (the
     * test of the page checks the page). The list of every part and every defect of the screen is written to
     * `build/reports/layout-audit`.
     */
    protected fun check(case: String, allowed: Allowed = Allowed(), tight: Set<String> = emptySet(), top: Boolean = false): LayoutAudit {
        val first = audit()
        val audits = mutableListOf(first)
        // The rest of a list or a form that scrolls: the same checks at each scroll position.
        var steps = 0
        while (steps++ < MAX_SCROLL_STEPS && scrollDown(top, first.topWindow)) audits += audit()
        val found = audits.flatMap { audit ->
            val all = if (largestFont) audit.findingsOf(tight, allowed) else audit.findings(allowed)
            if (top) all.filter { it.window == audit.topWindow } else all
        }.distinctBy { it.kind to it.subject }
        val file = File("build/reports/layout-audit/${this::class.java.simpleName}/${"$case $phone".replace(Regex("[^A-Za-z0-9._-]+"), "_")}.txt")
        file.parentFile?.mkdirs()
        file.writeText(
            audits.withIndex().joinToString("\n") { (i, a) -> "scroll position $i\n${a.dump()}all defects of this position:\n${a.findings(allowed).joinToString("\n")}\n" } +
                "\ndefects that fail the test:\n${found.joinToString("\n")}\n",
        )
        assertEquals(emptyList(), found, "$case on $phone: layout defects\n${found.joinToString("\n")}\n")
        return first
    }

    /**
     * The checks of [check] for a page that shows the detail [detail] of a bar or a point of a chart. The detail floats over the plot, above the
     * columns that take the taps of the bars and the points (test tag [CHART_TAP_COLUMN_TAG]), so the audit finds the detail text on such a column:
     * that overlap is the design of the frames and is the only finding that this check leaves out. A finding of the detail text on any other
     * control, on a text, or of any other kind fails, and so does a cut of the detail or a detail outside the window. The left-out findings are
     * written to the report in `build/reports/layout-audit` too.
     */
    protected fun checkChartDetail(case: String, allowed: Allowed, tight: Set<String>, detail: String) {
        val shown = audit().texts.firstOrNull { it.text == detail } ?: error("No detail [$detail] on the screen. Texts: ${audit().texts.map { it.text }}")
        assertTrue(!shown.cut, "the detail [$detail] shows whole: $shown")
        assertTrue(shown.shown.left >= 0f && shown.shown.right <= phone.widthDp, "the detail [$detail] is inside the window: ${shown.shown}")
        val all = mutableListOf<Finding>()
        val dropped = mutableListOf<Finding>()
        var steps = 0
        do {
            val audit = audit()
            // The ids of the nodes change when a list draws new rows: the columns are read at the same scroll position as the audit.
            val columns = compose.onAllNodes(hasTestTag(CHART_TAP_COLUMN_TAG), useUnmergedTree = true).fetchSemanticsNodes().map { it.id }.toSet()
            for (finding in if (largestFont) audit.findingsOf(tight, allowed) else audit.findings(allowed)) {
                if (finding.isDetailOnTapColumn(audit, detail, columns)) dropped += finding else all += finding
            }
        } while (steps++ < MAX_SCROLL_STEPS && scrollDown())
        val found = all.distinctBy { it.kind to it.subject }
        val file = File("build/reports/layout-audit/${this::class.java.simpleName}/${"$case $phone".replace(Regex("[^A-Za-z0-9._-]+"), "_")}.txt")
        file.parentFile?.mkdirs()
        file.writeText(
            "detail [$detail]\nleft out (${dropped.size}): the detail on a tap column\n${dropped.joinToString("\n")}\n" +
                "\ndefects that fail the test:\n${found.joinToString("\n")}\n",
        )
        assertEquals(emptyList(), found, "$case on $phone: layout defects\n${found.joinToString("\n")}\n")
    }

    /** True when this finding is the detail text [detail] on a control of [audit] that is a tap column of a chart (its id is in [columns]). */
    private fun Finding.isDetailOnTapColumn(audit: LayoutAudit, detail: String, columns: Set<Int>): Boolean {
        if (kind != Finding.Kind.OVERLAP || subject != detail || !this.detail.startsWith("on control [")) return false
        val label = this.detail.removePrefix("on control [").substringBeforeLast("] by ")
        val controls = audit.controlsOf(label)
        // Every control with this label must be a tap column: a label that a tap column shares with another control does not leave the finding out.
        return controls.isNotEmpty() && controls.all { it.id in columns }
    }

    /**
     * Scrolls the last list or form of the screen down by most of its height; with [top], the last one of the window [topWindow].
     * False when nothing scrolls there, or it is at its end.
     */
    protected fun scrollDown(top: Boolean = false, topWindow: Int = 0): Boolean {
        fun scrollable(): SemanticsNode? {
            val all = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
            if (!top) return all.lastOrNull()
            val root = compose.onAllNodes(isRoot()).fetchSemanticsNodes().getOrNull(topWindow)?.root ?: return null
            return all.lastOrNull { it.root === root }
        }
        val before = scrollable() ?: return false
        val range = before.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: return false
        val start = range.value()
        if (start >= range.maxValue()) return false
        before.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, before.size.height * SCROLL_SHARE) ?: return false
        compose.waitForIdle()
        val end = scrollable()?.config?.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke() ?: return false
        return end > start
    }

    /** The font scale is the largest one of the system: a test checks only the tight blocks. */
    protected val largestFont: Boolean get() = phone.fontScale >= Phones.LARGEST_FONT

    /** The font scale is 1.0: the sizes of the design frames hold. */
    protected val designFont: Boolean get() = phone.fontScale == 1f

    companion object {
        private const val WAIT_MS = 10_000L

        /** How long [waitFor] waits before it makes the last tap again, and how many times it does so. */
        private const val RETRY_MS = 2_000L
        private const val TAP_RETRIES = 3
        private const val MAX_SCROLL_STEPS = 30

        /** A scroll step is a part of the height of the scroll area, so every part shows whole in one of the positions. */
        private const val SCROLL_SHARE = 0.6f

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun phones(): List<Array<Any>> = Phones.ALL.map { arrayOf<Any>(it) }
    }
}

/**
 * The Compose rule of the layout tests. Its coroutines (a `LaunchedEffect`, a `rememberCoroutineScope`) run as on the main dispatcher of
 * the app ([MainThreadTestDispatcher]): the code after a read off the main thread (`AppContainer.db`) runs on the main thread of the test
 * again. The default rule runs them on an unconfined dispatcher: the code after the read ran on the IO thread, wrote the state of the
 * screen there, and could run a frame of the test clock there (CalledFromWrongThreadException under host load).
 */
@OptIn(ExperimentalTestApi::class)
fun layoutComposeRule() = createComposeRule(effectContext = MainThreadTestDispatcher(TestCoroutineScheduler()))

/**
 * Waits until [condition] is true, and lets the main thread run its queued work before each check. Under Robolectric, `waitUntil` of the
 * Compose rule only advances the test clock and sleeps: it does not run the main looper. With [layoutComposeRule], the code after a read or
 * a save off the main thread is posted to the main looper ([MainThreadTestDispatcher]), so a condition that reads no node (for example a
 * list that an `onDone` callback fills) stayed false for the whole wait when the save ended after the last wait for idle.
 */
fun ComposeContentTestRule.waitUntilAfterIdle(timeoutMillis: Long, condition: () -> Boolean) =
    waitUntil(timeoutMillis) {
        waitForIdle()
        condition()
    }

/** The ids of the data that [seedTypical] wrote. */
class Seeded(
    val salary: String,
    val deposit: String,
    val cash: String,
    val usd: String,
    val food: String,
    val transport: String,
    val salaryIncome: String,
    val market: String,
    val cafe: String,
)

/**
 * Data of the lengths that the design frames show: four accounts (TWD current, fixed deposit, cash below its minimum balance, USD),
 * an archived account, the default categories with one disabled, three stores, records of every type in the month of [today],
 * budgets, and recurring rules.
 */
fun seedTypical(s: AccountingServices, today: CalendarDate): Seeded {
    val month = YearMonth(today.year, today.month)
    val first = CalendarDate(today.year, today.month, 1)
    val salary = s.accounts.create("薪資帳戶", AccountType.CURRENT, 85_000).id
    val deposit = s.accounts.create(
        "定存一年期", AccountType.FIXED_DEPOSIT, 200_000,
        maturityDate = CalendarDate(today.year + 1, 6, 30), interestRate = InterestRate.parse("1.6"),
    ).id
    val cash = s.accounts.create("現金", AccountType.CASH, 3_200, minimumBalance = 5_000).id
    val usd = s.accounts.create("美元帳戶", AccountType.CURRENT, 150_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32.5")).id
    val old = s.accounts.create("舊帳戶", AccountType.CURRENT, 0).id
    s.accounts.archive(old)

    val expense = s.categories.list(CategoryType.EXPENSE)
    val income = s.categories.list(CategoryType.INCOME)
    val food = expense.first { it.name == "餐飲" }.id
    val transport = expense.first { it.name == "交通" }.id
    val salaryIncome = income.first { it.name == "薪資" }.id
    s.categories.disable(expense.first { it.name == "娛樂" }.id)

    val market = s.stores.add(StoreDraft("全聯福利中心", GeoPoint(25.033, 121.5654), "週三會員日")).id
    val cafe = s.stores.add(StoreDraft("路易莎咖啡")).id
    val closed = s.stores.add(StoreDraft("已歇業的早餐店", note = "已搬家")).id
    s.stores.disable(closed)

    s.transactions.add(TransactionDraft(TransactionType.INCOME, first, 62_000, salary, categoryId = salaryIncome, note = "十一月薪資"))
    s.transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, first, 250, salary, categoryId = food, note = "晚餐食材", storeId = market,
            lineItems = listOf(LineItem("鮮奶", 95, 2, 10), LineItem("雞蛋", 78, 1, 0)), receiptDiscount = 8,
        ),
    )
    s.transactions.add(TransactionDraft(TransactionType.EXPENSE, first, 1_280, cash, categoryId = transport, note = "悠遊卡加值"))
    s.transactions.add(TransactionDraft(TransactionType.INCOME, first, 1_280_000, salary, categoryId = income.first { it.name == "獎金" }.id, note = "年終獎金"))
    s.transactions.add(TransactionDraft(TransactionType.TRANSFER, first, 5_000, salary, toAccountId = cash))
    s.transactions.add(TransactionDraft(TransactionType.EXPENSE, first, 2_599, usd, categoryId = food, rate = ExchangeRate.parse("32.5"), storeId = cafe))
    s.transactions.add(TransactionDraft(TransactionType.TRANSFER, first, 32_500, salary, toAccountId = usd, rate = ExchangeRate.parse("32.5"), amountIn = 100_000))

    s.budgets.setAmount(BudgetTarget.account(salary), month, 30_000)
    s.budgets.setAmount(BudgetTarget.category(food), month, 8_000)

    val start = CalendarDate(today.year + 1, 1, 5)
    s.recurring.create(RecurringRuleDraft(TransactionType.EXPENSE, 12_000, salary, categoryId = food, period = RecurringPeriod.MONTHLY, startDate = start, note = "房租"), today)
    val paused = s.recurring.create(RecurringRuleDraft(TransactionType.INCOME, 62_000, salary, categoryId = salaryIncome, period = RecurringPeriod.MONTHLY, startDate = start), today).rule.id
    s.recurring.pause(paused)
    s.recurring.create(RecurringRuleDraft(TransactionType.TRANSFER, 3_000, salary, toAccountId = cash, period = RecurringPeriod.WEEKLY, startDate = start, note = "零用金"), today)
    s.recurring.create(
        RecurringRuleDraft(TransactionType.EXPENSE, 1_099, usd, categoryId = food, period = RecurringPeriod.YEARLY, startDate = start, rate = ExchangeRate.parse("32.5"), note = "訂閱"),
        today,
    )
    return Seeded(salary, deposit, cash, usd, food, transport, salaryIncome, market, cafe)
}

/** The longest texts that the app accepts: 20 characters for an account or a category, 30 and 100 for a store, 100 for a note, 50 for an item. */
object Longest {
    /** A text of exactly [length] characters, made of [phrase]. */
    private fun exactly(length: Int, phrase: String): String = buildString { while (this.length < length) append(phrase) }.take(length)

    val ACCOUNT_A = exactly(20, "國泰世華銀行信用卡自動扣款專用帳戶甲乙丙")
    val ACCOUNT_B = exactly(20, "台北富邦銀行數位存款高利活儲帳戶丁戊己庚")
    val ACCOUNT_USD = exactly(20, "中國信託銀行外幣綜合存款美元帳戶辛壬癸子")
    val ACCOUNT_DEPOSIT = exactly(20, "合作金庫銀行三年期整存整付定期存款丑寅卯")
    val ACCOUNT_ARCHIVED = exactly(20, "已結清的第一銀行薪資轉帳活期儲蓄存款帳戶")
    val EXPENSE = exactly(20, "交通與通勤費用含高鐵捷運公車計程車停車費")
    val EXPENSE_2 = exactly(20, "居家修繕與家電家具汰換及管理費水電瓦斯費")
    val INCOME = exactly(20, "年終獎金與績效獎金及員工分紅配股現金股利")
    val STORE = exactly(30, "全聯福利中心台北市信義區松仁路旗艦店地下一樓生鮮超市與烘焙坊專櫃")
    val STORE_2 = exactly(30, "家樂福量販店新北市板橋區文化路二段大遠百對面的那一間二十四小時店")
    val NOTE = exactly(100, "每週三會員日全館商品九折，需出示會員條碼並使用指定信用卡結帳才有額外百分之三的現金回饋。")
    val ITEM = exactly(50, "日本北海道十勝四葉特選鮮乳一公升家庭號保久包裝含運費")
    val ITEM_2 = exactly(50, "台灣屏東萬丹紅豆與花蓮有機糙米製成的無糖紅豆紫米粥禮盒十二入裝")

    /** The account names of [seedLongest]. */
    val ACCOUNT_NAMES = setOf(ACCOUNT_A, ACCOUNT_B, ACCOUNT_USD, ACCOUNT_DEPOSIT, ACCOUNT_ARCHIVED)

    /** The account names of [seedLongest], each as the start of a text (a name with something after it). */
    val ACCOUNT_NAME_STARTS = ACCOUNT_NAMES.map { "$it*" }.toSet()
    const val MAX_TWD = 999_999_999L
    /** USD 9,999,999.99: its TWD value has nine digits, as the largest TWD amount. */
    const val LARGE_USD_CENTS = 999_999_999L
}

/** The ids of the data that [seedLongest] wrote. */
class LongestSeeded(val a: String, val b: String, val usd: String, val expense: String, val store: String)

/**
 * Data with the longest names and the largest amounts that the app accepts, on every list: accounts (one below its minimum balance,
 * one foreign, one fixed deposit, one archived), categories, stores, records of every type in the month of [today], budgets and
 * recurring rules.
 */
fun seedLongest(s: AccountingServices, today: CalendarDate): LongestSeeded {
    val month = YearMonth(today.year, today.month)
    val first = CalendarDate(today.year, today.month, 1)
    val rate = ExchangeRate.parse("32.123456")
    val a = s.accounts.create(Longest.ACCOUNT_A, AccountType.CURRENT, Longest.MAX_TWD, minimumBalance = Longest.MAX_TWD).id
    val b = s.accounts.create(Longest.ACCOUNT_B, AccountType.CASH, -Longest.MAX_TWD).id
    val usd = s.accounts.create(Longest.ACCOUNT_USD, AccountType.CURRENT, Longest.LARGE_USD_CENTS, currency = Currency.USD, initialRate = rate, minimumBalance = Longest.LARGE_USD_CENTS).id
    s.accounts.create(
        Longest.ACCOUNT_DEPOSIT, AccountType.FIXED_DEPOSIT, Longest.MAX_TWD,
        maturityDate = CalendarDate(today.year + 1, 12, 31), interestRate = InterestRate.parse("12.34"), minimumBalance = Longest.MAX_TWD,
    )
    s.accounts.archive(s.accounts.create(Longest.ACCOUNT_ARCHIVED, AccountType.CURRENT, Longest.MAX_TWD).id)

    // The default categories go to the end of the lists (a disabled category is after the enabled ones). A fixed category (手續費,
    // 信用卡回饋, 對帳調整) can never be disabled (stage 4), so it stays enabled and heads its list.
    (s.categories.list(CategoryType.EXPENSE) + s.categories.list(CategoryType.INCOME)).filterNot { it.fixed }.forEach { s.categories.disable(it.id) }
    val expense = s.categories.add(CategoryType.EXPENSE, Longest.EXPENSE).id
    val expense2 = s.categories.add(CategoryType.EXPENSE, Longest.EXPENSE_2).id
    val income = s.categories.add(CategoryType.INCOME, Longest.INCOME).id

    val store = s.stores.add(StoreDraft(Longest.STORE, GeoPoint(25.033, 121.5654), Longest.NOTE)).id
    s.stores.disable(s.stores.add(StoreDraft(Longest.STORE_2, GeoPoint(-89.999999, -179.999999), Longest.NOTE)).id)

    s.transactions.add(TransactionDraft(TransactionType.EXPENSE, first, Longest.MAX_TWD, a, categoryId = expense, note = Longest.NOTE, storeId = store))
    s.transactions.add(TransactionDraft(TransactionType.EXPENSE, first, Longest.MAX_TWD, b, categoryId = expense2, note = Longest.NOTE))
    s.transactions.add(TransactionDraft(TransactionType.INCOME, first, Longest.MAX_TWD, a, categoryId = income, note = Longest.NOTE, storeId = store))
    s.transactions.add(TransactionDraft(TransactionType.TRANSFER, first, Longest.MAX_TWD, a, toAccountId = b, note = Longest.NOTE))
    s.transactions.add(TransactionDraft(TransactionType.EXPENSE, first, Longest.LARGE_USD_CENTS, usd, categoryId = expense, rate = rate, note = Longest.NOTE, storeId = store))
    s.transactions.add(TransactionDraft(TransactionType.TRANSFER, first, Longest.MAX_TWD, a, toAccountId = usd, rate = ExchangeRate.parse("1000"), amountIn = 100_000_000, note = Longest.NOTE))

    // A record with items, so the sheet 從過去品項帶入 of this store has rows: 999,999 x 999 + (1,000 - 2).
    s.transactions.add(
        TransactionDraft(
            TransactionType.EXPENSE, first, 998_999_999, a, categoryId = expense, storeId = store,
            lineItems = listOf(LineItem(Longest.ITEM, 999_999, 999, 0), LineItem(Longest.ITEM_2, 1_000, 1, 2)),
        ),
    )

    s.budgets.setAmount(BudgetTarget.account(a), month, Longest.MAX_TWD)
    s.budgets.setAmount(BudgetTarget.category(expense), month, Longest.MAX_TWD)

    val start = CalendarDate(today.year + 1, 12, 31)
    s.recurring.create(RecurringRuleDraft(TransactionType.EXPENSE, Longest.MAX_TWD, a, categoryId = expense, period = RecurringPeriod.MONTHLY, startDate = start, note = Longest.NOTE), today)
    s.recurring.create(RecurringRuleDraft(TransactionType.TRANSFER, Longest.MAX_TWD, a, toAccountId = b, period = RecurringPeriod.WEEKLY, startDate = start, note = Longest.NOTE), today)
    s.recurring.create(
        RecurringRuleDraft(TransactionType.EXPENSE, Longest.LARGE_USD_CENTS, usd, categoryId = expense, period = RecurringPeriod.YEARLY, startDate = start, rate = rate, note = Longest.NOTE),
        today,
    )
    return LongestSeeded(a, b, usd, expense, store)
}

/** The labels of the bottom bar. */
val BOTTOM_BAR = setOf("首頁", "帳戶", "分類", "月份", "預算")
