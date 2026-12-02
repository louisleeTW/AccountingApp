package com.accountingapp.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceExtraColors
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.recurring.InMemoryRecurringRuleRepository
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RecurringRuleRepository
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.ActionOutcome
import com.accountingapp.presentation.RecurringAction
import com.accountingapp.presentation.RecurringListMemory
import com.accountingapp.presentation.RecurringListModel
import com.accountingapp.presentation.RecurringListState
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A rule store whose list read can be told to fail: the query failure of the page 週期紀錄. */
private class FailingReads(private val inner: RecurringRuleRepository) : RecurringRuleRepository by inner {
    var failReads = false

    override fun getAll(): List<RecurringRule> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }
}

/**
 * The services over in-memory stores for the tests of the totals, charts, and rows of the page 週期紀錄. [today] is before every start date of the
 * frames (2026/10/05 to 2026/11/05), so a rule can be created with the date of its frame. The accounts 活存帳戶, 儲蓄帳戶, 現金, 舊現金帳戶 (TWD) and
 * 美元帳戶 (USD), the card 旅遊卡 on 活存帳戶, and the categories of the frames exist.
 */
private class ListWorld {
    val today = CalendarDate(2026, 9, 30)
    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val cardRepo = InMemoryCardRepository()
    val pointsRepo = InMemoryPointsRecordRepository()
    val transactionRepo = InMemoryTransactionRepository()
    val transactions = TransactionService(
        transactionRepo, accountRepo, categoryRepo, clock = { 5_000L }, stores = InMemoryStoreRepository(), cards = cardRepo,
        payments = InMemoryCardPaymentRepository(), pointsRecords = pointsRepo,
    )
    val ruleRepo = InMemoryRecurringRuleRepository(transactionRepo)
    val failing = FailingReads(ruleRepo)
    val recurring = RecurringService(ruleRepo, transactions, accountRepo, categoryRepo, cards = cardRepo)
    private val readService = RecurringService(failing, transactions, accountRepo, categoryRepo, cards = cardRepo)
    val accounts = AccountService(accountRepo, pointsRepo, cardRepo)
    val cards = CardService(cardRepo, accountRepo)
    val categories = CategoryService(categoryRepo)
    val memory = RecurringListMemory()

    init {
        categories.ensureFixedCategories()
    }

    val bank: Account = accounts.create("活存帳戶", AccountType.CURRENT, 1_000_000)
    val savings: Account = accounts.create("儲蓄帳戶", AccountType.CURRENT, 500_000)
    val cash: Account = accounts.create("現金", AccountType.CASH, 10_000)
    val old: Account = accounts.create("舊現金帳戶", AccountType.CURRENT, 0)
    val usd: Account = accounts.create("美元帳戶", AccountType.CURRENT, 1_000_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32"))
    val travel: Card = cards.create(CardDraft("旅遊卡", bank.id))

    fun expenseCategory(name: String): Category = categories.add(CategoryType.EXPENSE, name)

    fun incomeCategory(name: String): Category = categories.add(CategoryType.INCOME, name)

    fun date(month: Int, day: Int) = CalendarDate(2026, month, day)

    fun model() = RecurringListModel(readService, accounts, categories, today = { today }, memory = memory, cards = cards)

    fun create(draft: RecurringRuleDraft): RecurringRule = recurring.create(draft, today).rule

    fun income(amount: Long, categoryId: String, account: Account = bank, start: CalendarDate = date(10, 5), note: String = "", rate: ExchangeRate? = null) =
        RecurringRuleDraft(TransactionType.INCOME, amount, account.id, null, categoryId, RecurringPeriod.MONTHLY, start, note, rate = rate)

    fun expense(
        amount: Long,
        categoryId: String,
        account: Account = bank,
        period: RecurringPeriod = RecurringPeriod.MONTHLY,
        start: CalendarDate = date(10, 5),
        note: String = "",
        intervalDays: Int? = null,
        card: Card? = null,
        consumption: Currency = Currency.TWD,
        rate: ExchangeRate? = null,
    ) = RecurringRuleDraft(
        TransactionType.EXPENSE, amount, account.id, null, categoryId, period, start, note, rate = rate, intervalDays = intervalDays,
        cardId = card?.id, consumptionCurrency = consumption,
    )

    /** The state that the screen holds after it entered the page and read the rules. */
    fun opened(): RecurringListState {
        val m = model()
        m.open()
        return m.load()
    }

    /**
     * The eight rules of the specification (計算範例) with the data of the frame `stage-4 週期紀錄 清單 載入成功 統計與圖表`, created from the oldest
     * (收入 NT$ 50,000) to the newest (支出 NT$ 500 of 舊現金帳戶, which is archived after it is created). The part of the fee is named by the
     * rule of the specification (the category, here 手續費, and the note in brackets when the rule has one): the frame draws `手續費` although
     * the rule of its card has the note 定期儲蓄, so [transferNote] lets a test draw both.
     */
    fun createTheEightRules(transferNote: String = "定期儲蓄") {
        val salary = incomeCategory("薪資")
        val invest = incomeCategory("投資")
        val home = expenseCategory("家用")
        val food = expenseCategory("餐飲")
        val subscription = expenseCategory("訂閱")
        val leisure = expenseCategory("娛樂")
        val transport = expenseCategory("交通")
        create(income(50_000, salary.id, start = date(10, 5)))
        create(income(10_000, invest.id, account = usd, start = date(11, 5), note = "股息", rate = ExchangeRate.parse("32")))
        create(expense(1_200, home.id, period = RecurringPeriod.WEEKLY, start = date(10, 26), note = "超市採買"))
        create(
            expense(
                1_000, subscription.id, period = RecurringPeriod.EVERY_N_DAYS, start = date(10, 24), note = "雲端儲存", intervalDays = 30,
                card = travel, consumption = Currency.USD, rate = ExchangeRate.parse("32.5"),
            ),
        )
        create(expense(100, food.id, account = cash, period = RecurringPeriod.DAILY, start = date(11, 1), note = "早餐咖啡"))
        create(
            RecurringRuleDraft(
                TransactionType.TRANSFER, 10_000, bank.id, savings.id, null, RecurringPeriod.MONTHLY, date(11, 1), transferNote, fee = 30,
            ),
        )
        val paused = create(expense(800, leisure.id, start = date(10, 5), note = "串流服務"))
        recurring.pause(paused.id)
        create(expense(500, transport.id, account = old, start = date(11, 5)))
        accounts.archive(old.id)
    }
}

private val noop: () -> Unit = {}
private val noopId: (String) -> Unit = {}

/** Sets the content of this rule to the page 週期紀錄 over the state that [read] gives, in the light or the dark theme, and waits until it is drawn. */
private fun ComposeContentTestRule.showRecurringPage(dark: Boolean = false, read: () -> RecurringListState) {
    setContent {
        AccountingAppTheme(dark = dark) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                RecurringListPage(read(), onAdd = noop, onEdit = noopId, onPause = noopId, onResume = noopId, onDelete = noopId)
            }
        }
    }
    waitForIdle()
}

/**
 * The screen decisions that the page 週期紀錄 adds for its totals and charts (週期紀錄-清單.md 統計, 圖表, 資料表格, 情境): which parts the page draws
 * for a state, how the figures of `:shared` become bars and ring parts, how tall a bar is, how wide a ring part is, which colour each part gets, and
 * where a tap on the ring lands. The figures themselves are tested in `:shared` (`RecurringStatsTest`, `RecurringListStatsTest`).
 */
class RecurringListStatsScreenTest {
    private val world = ListWorld()

    // --- the height of a bar: frames 240:2 (110 and 18), 240:3108 (110 and a line of 2) ---

    @Test
    fun theLargestBarIs110HighAndTheOtherOneIsInProportionToIt() {
        assertEquals(listOf(110.dp, 18.dp), barHeights(listOf(53_200, 8_601)))
        assertEquals(listOf(110.dp, 18.dp), barHeights(listOf(638_400, 103_214)))
    }

    @Test
    fun theHeightOfASmallerBarIsRoundedToWholeDpAndNotTiedToTheKindOfTheBar() {
        assertEquals(listOf(110.dp, 66.dp), barHeights(listOf(50_000, 30_189)))
        assertEquals(listOf(11.dp, 110.dp), barHeights(listOf(10, 100)))
    }

    @Test
    fun aBarOfZeroIsALineOfTwoDpAndAValueTooSmallToSeeKeepsTheLine() {
        assertEquals(listOf(110.dp, 2.dp), barHeights(listOf(50_000, 0)))
        assertEquals(listOf(110.dp, 2.dp), barHeights(listOf(1_000_000, 1)))
        assertEquals(listOf(2.dp, 2.dp), barHeights(listOf(0, 0)))
    }

    // --- the width of a ring part and where a tap lands ---

    @Test
    fun theSweepOfAPartIsItsShareOfTheCircleAndTheSweepsMakeTheWholeCircle() {
        val sweeps = ringSweeps(listOf(18_000, 6_000, 2_400, 1_800, 990, 999))

        assertEquals(360f, sweeps.sum(), 0.01f)
        assertEquals(18_000f / 30_189f * 360f, sweeps.first(), 0.01f)
        assertEquals(999f / 30_189f * 360f, sweeps.last(), 0.01f)
    }

    @Test
    fun aSinglePartIsTheWholeCircleAndPartsThatAllRoundToZeroShareItEqually() {
        assertEquals(listOf(360f), ringSweeps(listOf(50_000)))
        assertEquals(listOf(180f, 180f), ringSweeps(listOf(0, 0)))
        assertEquals(emptyList(), ringSweeps(emptyList()))
    }

    /** The point in the band of a ring (140 across, band 28) at [degrees] clockwise from the top. */
    private fun ringPoint(degrees: Double): Offset {
        val r = Math.toRadians(degrees)
        return Offset(70f + 56f * sin(r).toFloat(), 70f - 56f * cos(r).toFloat())
    }

    @Test
    fun aPartOfWeightZeroKeepsAnArcOfFourDegreesAndTheOthersShareTheRestInProportion() {
        assertEquals(listOf(356f, 4f), ringSweeps(listOf(100_000, 0)), "the part of 0 is the last one")
        assertEquals(listOf(4f, 356f), ringSweeps(listOf(0, 100_000)), "the part of 0 is the first one")
        assertEquals(listOf(4f, 267f, 89f), ringSweeps(listOf(0, 300, 100)), "the rest is shared in proportion: 356 x 3/4 and 356 x 1/4")
        assertEquals(listOf(352f, 4f, 4f), ringSweeps(listOf(100_000, 0, 0)), "two parts of 0")
    }

    @Test
    fun aPartThatTheSharingOfTheRestWouldTakeBelowTheMinimumKeepsTheMinimumToo() {
        // 100 of 9,000 is 4.0 degrees; after the part of 0 took 4, the share of the rest would give it 3.96.
        val sweeps = ringSweeps(listOf(8_900, 100, 0))

        assertEquals(listOf(352f, 4f, 4f), sweeps.map { Math.round(it * 100f) / 100f })
        assertEquals(360f, sweeps.sum(), 0.01f)
    }

    @Test
    fun aPartOfTheSmallShareOfTheSpecificationExampleKeepsFourDegrees() {
        // 手續費 NT$ 30 of 8,601 (0.3 %) is 1.08 degrees of the circle.
        val sweeps = ringSweeps(listOf(5_200, 3_042, 330, 30))

        assertEquals(4f, sweeps.last(), 0.001f)
        assertEquals(360f, sweeps.sum(), 0.01f)
        assertEquals(5_200f / 8_572f * 356f, sweeps.first(), 0.05f)
    }

    @Test
    fun aTapInTheMiddleOfTheArcOfEveryPartLandsOnThatPartWhateverItsWeight() {
        val lists = listOf(
            listOf(100_000L, 0L), listOf(0L, 100_000L), listOf(100_000L, 0L, 0L), listOf(8_900L, 100L, 0L), listOf(5_200L, 3_042L, 330L, 30L),
            listOf(1L, 1L, 1L, 1L, 1L, 1L), listOf(1L, 1L, 1L, 1L, 1L, 1_000_000L), listOf(0L, 0L, 0L), listOf(50_000L), listOf(18_000L, 6_000L, 2_400L, 1_800L, 990L, 999L),
        )
        lists.forEach { weights ->
            val sweeps = ringSweeps(weights)
            var start = 0.0
            sweeps.forEachIndexed { index, sweep ->
                assertTrue(sweep >= 4f - 0.001f, "the part $index of $weights has an arc of $sweep degrees")
                assertEquals(index, ringPartAt(ringPoint(start + sweep / 2.0), 140f, 28f, sweeps), "a tap in the middle of the arc of the part $index of $weights")
                start += sweep
            }
            assertEquals(360f, sweeps.sum(), 0.01f, "the whole circle of $weights")
        }
    }

    @Test
    fun aTapOnTheRingLandsOnThePartWhoseArcHoldsItClockwiseFromTheTop() {
        val sweeps = listOf(90f, 90f, 180f)
        fun at(degrees: Double, radius: Float): Offset {
            val r = Math.toRadians(degrees)
            return Offset(70f + radius * sin(r).toFloat(), 70f - radius * cos(r).toFloat())
        }

        assertEquals(0, ringPartAt(at(45.0, 56f), 140f, 28f, sweeps))
        assertEquals(1, ringPartAt(at(135.0, 56f), 140f, 28f, sweeps))
        assertEquals(2, ringPartAt(at(270.0, 56f), 140f, 28f, sweeps))
        assertEquals(2, ringPartAt(at(359.0, 56f), 140f, 28f, sweeps))
        assertEquals(0, ringPartAt(at(1.0, 56f), 140f, 28f, sweeps))
    }

    @Test
    fun aTapInTheHoleOrOutsideTheRingLandsOnNoPart() {
        val sweeps = listOf(180f, 180f)

        assertNull(ringPartAt(Offset(70f, 70f), 140f, 28f, sweeps))
        assertNull(ringPartAt(Offset(70f + 41f, 70f), 140f, 28f, sweeps))
        assertEquals(0, ringPartAt(Offset(70f + 43f, 70f), 140f, 28f, sweeps))
        assertEquals(0, ringPartAt(Offset(70f + 69f, 70f), 140f, 28f, sweeps))
        assertNull(ringPartAt(Offset(0f, 0f), 140f, 28f, sweeps))
        assertNull(ringPartAt(Offset(70f + 71f, 70f), 140f, 28f, sweeps))
    }

    // --- bars and totals stand side by side while the figures fit, and one above the other when they do not ---

    @Test
    fun figuresStandSideBySideWhileEachIsAtMostAQuarterWiderThanItsColumnAndOtherwiseOneAboveTheOther() {
        assertTrue(fitsSideBySide(listOf(100, 139), 139f))
        assertTrue(fitsSideBySide(listOf(173), 139f), "a quarter wider than the column still shrinks into it")
        assertFalse(fitsSideBySide(listOf(100, 175), 139f), "more than a quarter wider")
        assertFalse(fitsSideBySide(listOf(432), 139f))
        assertTrue(fitsSideBySide(emptyList(), 139f))
    }

    // --- where the detail of a bar shows ---

    @Test
    fun theDetailOfABarStandsTwentyFourToTheLeftOfItsColumnWhenItFitsInsideTheCard() {
        // The frame (390 wide): the area is 324 wide from x 33, the second column starts at x 223 and the bubble is 148 wide, at x 199.
        assertEquals(166, barTooltipLeft(columnLeft = 190, areaWidth = 324, tooltipWidth = 148, shift = 24))
    }

    @Test
    fun theBarsGetNoRoomWhenTheDetailStandsBesideTheTitleAsInTheFrame() {
        // The frame (390 wide, font 1.0): the title is 0 to 98 wide and 29 to 12 above the area; the detail of the tallest bar is 36 high at x 178
        // and its column starts 23 below the top of the bars, so the detail stands beside the title, inside the card.
        assertEquals(0, barDetailTopRoom(tipLeft = 178, tipWidth = 147, tipHeight = 36, gap = 17, columnTop = 23, titleLeft = 0, titleRight = 98, titleTop = -29, titleBottom = -12, cardPadding = 17))
        assertEquals(0, barDetailTopRoom(tipLeft = 98, tipWidth = 147, tipHeight = 36, gap = 17, columnTop = 23, titleLeft = 0, titleRight = 98, titleTop = -29, titleBottom = -12, cardPadding = 17), "touching the end of the title")
    }

    @Test
    fun theBarsMoveDownSoThatADetailUnderTheTitleStaysBelowIt() {
        // The detail shares a part of the width of the title: its top must be at the bottom of the title (-12), so the bars move down by 18.
        assertEquals(18, barDetailTopRoom(tipLeft = 97, tipWidth = 147, tipHeight = 36, gap = 17, columnTop = 23, titleLeft = 0, titleRight = 98, titleTop = -29, titleBottom = -12, cardPadding = 17))
        assertEquals(0, barDetailTopRoom(tipLeft = 0, tipWidth = 147, tipHeight = 36, gap = 17, columnTop = 41, titleLeft = 0, titleRight = 98, titleTop = -29, titleBottom = -12, cardPadding = 17), "the free room is enough")
    }

    @Test
    fun aDetailBesideTheTitleStaysInsideTheCard() {
        // Beside the title, the detail may rise to the top of the card (17 above the title top) and not higher: here it needs 18 more.
        assertEquals(18, barDetailTopRoom(tipLeft = 178, tipWidth = 147, tipHeight = 60, gap = 17, columnTop = 13, titleLeft = 0, titleRight = 98, titleTop = -29, titleBottom = -12, cardPadding = 17))
    }

    @Test
    fun theDetailOfABarIsPushedBackInsideTheCardAtEitherEnd() {
        assertEquals(145, barTooltipLeft(columnLeft = 175, areaWidth = 294, tooltipWidth = 149, shift = 24), "pushed in from the right")
        assertEquals(0, barTooltipLeft(columnLeft = 10, areaWidth = 294, tooltipWidth = 149, shift = 24), "pushed in from the left")
        assertEquals(0, barTooltipLeft(columnLeft = 100, areaWidth = 100, tooltipWidth = 149, shift = 24), "wider than the area")
    }

    // --- colours: the parts take the chart colours of the theme, 其他 a neutral one ---

    @Test
    fun thePartsTakeTheAccentTheWarningTheDangerTheSuccessAndTheTextColourInThisOrderAndOtherIsMuted() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)

            val colours = (0..4).map { chartPartColor(it, false, scheme, extra) }

            assertEquals(listOf(scheme.primary, extra.warning, scheme.error, extra.success, scheme.onSurface), colours, "dark=$dark")
            assertEquals(scheme.onSurfaceVariant, chartPartColor(5, true, scheme, extra), "dark=$dark")
            assertEquals(scheme.onSurfaceVariant, chartPartColor(2, true, scheme, extra), "other is neutral at any place, dark=$dark")
            assertEquals(6, (colours + scheme.onSurfaceVariant).distinct().size, "six different colours, dark=$dark")
        }
    }

    @Test
    fun theIncomeBarIsGreenAndTheExpenseBarIsRed() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)

            assertEquals(extra.success, chartBarColor(ChartBarKind.Income, scheme, extra), "dark=$dark")
            assertEquals(scheme.error, chartBarColor(ChartBarKind.Expense, scheme, extra), "dark=$dark")
        }
    }

    // --- the figures of :shared become bars and ring parts ---

    @Test
    fun theBarsOfTheEightRulesAreIncomeThenExpenseWithTheTapTextOfShared() {
        world.createTheEightRules()
        val stats = assertNotNull(world.opened().stats)

        val monthly = recurringBars(stats.monthlyBars)
        val yearly = recurringBars(stats.yearlyBars)

        assertEquals(listOf("每月收入", "每月支出"), monthly.map { it.name })
        assertEquals(listOf(ChartBarKind.Income, ChartBarKind.Expense), monthly.map { it.kind })
        assertEquals(listOf("NT$ 53,200", "NT$ 8,601"), monthly.map { it.amountText })
        assertEquals(listOf(53_200L, 8_601L), monthly.map { it.value })
        assertEquals(listOf("每月收入 NT$ 53,200", "每月支出 NT$ 8,601"), monthly.map { it.tapText })
        assertEquals(listOf("每年收入", "每年支出"), yearly.map { it.name })
        assertEquals(listOf("NT$ 638,400", "NT$ 103,214"), yearly.map { it.amountText })
        assertEquals(listOf("每年收入 NT$ 638,400", "每年支出 NT$ 103,214"), yearly.map { it.tapText })
    }

    @Test
    fun thePartsOfTheExpenseRingOfTheEightRulesCarryNameAmountShareAndTheTapText() {
        world.createTheEightRules()
        val stats = assertNotNull(world.opened().stats)

        val parts = recurringParts(stats.expenseParts)

        assertEquals(listOf("家用（超市採買）", "餐飲（早餐咖啡）", "訂閱（雲端儲存）", "手續費（定期儲蓄）"), parts.map { it.name })
        assertEquals(listOf("NT$ 5,200", "NT$ 3,042", "NT$ 330", "NT$ 30"), parts.map { it.amountText })
        assertEquals(listOf("60.5%", "35.4%", "3.8%", "0.3%"), parts.map { it.shareText })
        assertEquals(listOf(5_200L, 3_042L, 330L, 30L), parts.map { it.weight })
        assertEquals("手續費（定期儲蓄） NT$ 30（0.3%）", parts.last().tapText)
        assertEquals(listOf(false, false, false, false), parts.map { it.isOther })
        assertEquals(listOf("薪資", "投資（股息）"), recurringParts(stats.incomeParts).map { it.name })
        assertEquals(listOf("NT$ 50,000", "NT$ 3,200"), recurringParts(stats.incomeParts).map { it.amountText })
    }

    @Test
    fun theMergedPartOtherIsNeutralAndLastInTheRing() {
        val salary = world.incomeCategory("薪資")
        world.create(world.income(50_000, salary.id))
        listOf("房租" to 18_000L, "餐飲2" to 6_000L, "交通2" to 2_400L, "娛樂2" to 1_800L, "訂閱2" to 990L, "購物" to 500L, "醫療" to 499L).forEach { (name, amount) ->
            world.create(world.expense(amount, world.expenseCategory(name).id))
        }
        val parts = recurringParts(assertNotNull(world.opened().stats).expenseParts)

        assertEquals(listOf("房租", "餐飲2", "交通2", "娛樂2", "訂閱2", "其他"), parts.map { it.name })
        assertEquals(listOf(false, false, false, false, false, true), parts.map { it.isOther })
        assertEquals("其他 NT$ 999（3.3%）", parts.last().tapText)
    }

    // --- which parts the page draws: 情境 載入 (frames 240:2685, 240:2513, 240:2, 240:1506) ---

    @Test
    fun whileThePageLoadsItDrawsOneLoadingCardForTheTotalsOneForTheChartsAndOneForTheRules() {
        val state = world.model().open()

        assertEquals(
            listOf(RecurringListSection.LoadingTotals, RecurringListSection.LoadingCharts, RecurringListSection.LoadingRules),
            recurringListSections(state),
        )
    }

    @Test
    fun aFailedFirstReadDrawsNoTotalsNoChartsAndNoRows() {
        world.createTheEightRules()
        world.failing.failReads = true

        val state = world.opened()

        assertNull(state.stats)
        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), state.message)
        assertEquals(emptyList(), recurringListSections(state))
    }

    @Test
    fun aPageWithRulesDrawsTheTotalsTheFourChartsAndTheRulesInThisOrder() {
        world.createTheEightRules()

        assertEquals(
            listOf(
                RecurringListSection.Totals, RecurringListSection.MonthlyBars, RecurringListSection.YearlyBars,
                RecurringListSection.ExpenseRing, RecurringListSection.IncomeRing, RecurringListSection.Rules,
            ),
            recurringListSections(world.opened()),
        )
    }

    @Test
    fun aPageWithoutRulesDrawsTheTotalsTheFourChartsAndTheMessageOfNoRules() {
        val state = world.opened()

        assertEquals(
            listOf(
                RecurringListSection.Totals, RecurringListSection.MonthlyBars, RecurringListSection.YearlyBars,
                RecurringListSection.ExpenseRing, RecurringListSection.IncomeRing, RecurringListSection.NoRules,
            ),
            recurringListSections(state),
        )
        assertEquals("尚無週期紀錄", state.emptyText)
    }

    @Test
    fun aFailedLaterReadKeepsTheSectionsOfTheLastSuccess() {
        world.createTheEightRules()
        val first = world.opened()
        world.failing.failReads = true

        val second = world.opened()

        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), second.message)
        assertEquals(recurringListSections(first), recurringListSections(second))
        assertEquals(first.stats, second.stats)
        assertEquals(first.rows, second.rows)
    }

    @Test
    fun theMaskOfAnActionDoesNotTakeAnyPartAway() {
        world.createTheEightRules()
        val m = world.model()
        m.open()
        m.load()

        assertTrue(m.beginAction())

        assertTrue(m.state.busy)
        assertEquals(6, recurringListSections(m.state).size)
    }

    // --- the texts of the page ---

    @Test
    fun theTitlesOfTheFourChartsAreTheTextsOfTheFrames() {
        assertEquals("每月收入與支出", RecurringListTexts.MONTHLY_BARS)
        assertEquals("每年收入與支出", RecurringListTexts.YEARLY_BARS)
        assertEquals("支出規則佔比", RecurringListTexts.EXPENSE_RING)
        assertEquals("收入規則佔比", RecurringListTexts.INCOME_RING)
        assertEquals("環形圖", RecurringListTexts.RING_DESCRIPTION)
    }

    // --- the file rules: no new library, the theme only ---

    @Test
    fun theChartFileImportsOnlyComposeKotlinAndTheAppItself() {
        val imports = ThemeOnlyScan.codeLines("Charts.kt").map { it.second }.filter { it.startsWith("import ") }.map { it.removePrefix("import ") }

        assertTrue(imports.isNotEmpty())
        val foreign = imports.filterNot { it.startsWith("androidx.compose.") || it.startsWith("kotlin.") || it.startsWith("com.accountingapp.") }
        assertEquals(emptyList(), foreign, "a library that is not in the project: $foreign")
    }

    @Test
    fun theChartFileHoldsNoLiteralColourFontSizeOrFontFamily() {
        val found = ThemeOnlyScan.literalsFoundIn(listOf("Charts.kt"))

        assertEquals(emptyList(), found, "literal colour, font size, or font family in Charts.kt:\n${found.joinToString("\n")}")
    }

    @Test
    fun noBuildFileOrCatalogNamesALibraryOfCharts() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "gradle/libs.versions.toml").isFile }
        val text = listOf("gradle/libs.versions.toml", "app/build.gradle.kts", "shared/build.gradle.kts", "build.gradle.kts")
            .map { File(root, it) }.filter { it.isFile }.joinToString("\n") { it.readText() }

        assertFalse(Regex("(?i)vico|mpandroidchart|charts?-?library|ycharts|aaainfographics|compose-charts").containsMatchIn(text))
    }
}

/**
 * The totals, the charts, and the rows of the page 週期紀錄 as the Compose runtime draws them (`RecurringListPage` over the state of a real
 * [RecurringListModel]): each frame of `recurring-record/design/figma.json` whose name starts with `stage-4 週期紀錄 清單`, in the light and the dark theme.
 * The window is tall so that the whole page is laid out.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecurringListStatsContentTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phone(360, 6000, 1f))

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = ListWorld()

    private fun show(state: RecurringListState, dark: Boolean = false) = showLive(dark) { state }

    /** Shows the page over the state that [read] gives; a test changes a `mutableStateOf` that [read] reads, and the page draws the new state. */
    private fun showLive(dark: Boolean = false, read: () -> RecurringListState) = compose.showRecurringPage(dark, read)

    private fun texts() = compose.shownTexts()

    private fun spinners() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun ring(index: Int) = compose.onAllNodes(hasContentDescription(RecurringListTexts.RING_DESCRIPTION))[index]

    /** Taps the ring [index] at [degrees] clockwise from the top, in the middle of the ring band. */
    private fun tapRing(index: Int, degrees: Double) {
        ring(index).performTouchInput {
            val r = Math.toRadians(degrees)
            click(Offset(center.x + 56f * sin(r).toFloat(), center.y - 56f * cos(r).toFloat()))
        }
        compose.waitForIdle()
    }

    private fun tapBar(name: String) {
        compose.onAllNodes(hasClickAction() and hasText(name)).assertCountEquals(1)
        compose.onNode(hasClickAction() and hasText(name)).performClick()
        compose.waitForIdle()
    }

    private fun drawWindow(): Bitmap {
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap
    }

    // --- frame 240:2 `stage-4 週期紀錄 清單 載入成功 統計與圖表` ---

    @Test
    fun theLoadedPageDrawsTheFourTotalsInTheOrderOfTheFrame() {
        world.createTheEightRules()
        show(world.opened())

        compose.assertShownInOrder("新增週期紀錄", "每月收入", "每月支出", "NT$ 53,200", "NT$ 8,601", "每年收入", "每年支出", "NT$ 638,400", "NT$ 103,214")
    }

    private fun assertTotalsStyle(dark: Boolean) {
        world.createTheEightRules()
        show(world.opened(), dark)
        val scheme = tealFinanceColorScheme(dark)
        val extra = tealFinanceExtraColors(dark)
        val bitmap = drawWindow()
        val income = extra.success.toArgb()
        val expense = scheme.error.toArgb()

        // The first node of each text is the figure of the totals (the charts below repeat it); its box holds the glyphs and the card colour only.
        listOf("NT$ 53,200" to true, "NT$ 638,400" to true, "NT$ 8,601" to false, "NT$ 103,214" to false).forEach { (text, isIncome) ->
            val node = compose.onAllNodes(hasText(text))[0].fetchSemanticsNode()
            val own = if (isIncome) income else expense
            val other = if (isIncome) expense else income
            assertTrue(colourPixels(bitmap, node.boundsInRoot, own) > 20, "$text is drawn in ${if (isIncome) "green" else "red"}, dark=$dark")
            assertEquals(0, colourPixels(bitmap, node.boundsInRoot, other), "$text has no pixel of the other colour, dark=$dark")
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val style = layouts.single().layoutInput.style
            assertEquals(20.sp, style.fontSize, "$text is 20, dark=$dark")
            assertEquals(FontWeight.Bold, style.fontWeight, "$text is bold, dark=$dark")
        }
    }

    @Test
    fun theFourTotalsAreGreenForIncomeAndRedForExpenseIn20BoldInTheLightTheme() = assertTotalsStyle(dark = false)

    @Test
    fun theFourTotalsAreGreenForIncomeAndRedForExpenseIn20BoldInTheDarkTheme() = assertTotalsStyle(dark = true)

    @Test
    fun theLoadedPageDrawsTheTwoBarChartsAndTheTwoRingsWithTheirLegendsInTheOrderOfTheFrame() {
        world.createTheEightRules()
        show(world.opened())

        compose.assertShownInOrder(
            "每月收入與支出", "每年收入與支出", "支出規則佔比", "每月支出", "NT$ 8,601",
            "家用（超市採買）", "NT$ 5,200（60.5%）", "餐飲（早餐咖啡）", "NT$ 3,042（35.4%）", "訂閱（雲端儲存）", "NT$ 330（3.8%）", "手續費（定期儲蓄）", "NT$ 30（0.3%）",
            "收入規則佔比", "每月收入", "NT$ 53,200", "薪資", "NT$ 50,000（94.0%）", "投資（股息）", "NT$ 3,200（6.0%）",
        )
        val all = texts()
        // A monthly figure: the total, the label of its bar, and the middle of its ring; a yearly figure: the total and the label of its bar.
        listOf("NT$ 53,200", "NT$ 8,601").forEach { value -> assertEquals(3, all.count { it == value }, value) }
        listOf("NT$ 638,400", "NT$ 103,214").forEach { value -> assertEquals(2, all.count { it == value }, value) }
        assertEquals(3, all.count { it == "每月收入" }, "每月收入: the label of the total, the name of the bar, the middle of the income ring")
        assertEquals(2, compose.onAllNodes(hasContentDescription(RecurringListTexts.RING_DESCRIPTION)).fetchSemanticsNodes().size)
    }

    @Test
    fun theRulesFollowTheChartsAndTheFirstCardHasTheNoteRowBetweenTheStartDateAndTheReason() {
        world.createTheEightRules()
        show(world.opened())

        compose.assertShownInOrder(
            "投資（股息）", "支出", "NT$ 500", "啟用中", "帳戶", "舊現金帳戶", "分類", "交通", "週期", "每月", "起始日", "2026/11/05", "備註", "-", "說明",
            "帳戶「舊現金帳戶」已封存，暫不產生紀錄",
        )
    }

    @Test
    fun theCardsDrawTheNoteOfTheRuleTheCardNameAndTheActionsOfTheState() {
        world.createTheEightRules()
        val state = world.opened()
        show(state)

        val all = texts()
        listOf("串流服務", "定期儲蓄", "早餐咖啡", "雲端儲存", "超市採買", "股息").forEach { assertTrue(it in all, "the note [$it] of a rule is on its card") }
        assertTrue("活存帳戶（旅遊卡）" in all)
        assertTrue("活存帳戶 → 儲蓄帳戶" in all)
        assertTrue("USD 10.00" in all)
        assertTrue("每 30 天" in all)
        assertEquals(setOf("編輯", "暫停", "恢復", "刪除"), state.rows.flatMap { it.actions }.map { it.label }.toSet())
        assertEquals(1, state.rows.count { RecurringAction.RESUME in it.actions })
        assertEquals(8, compose.onAllNodes(hasClickAction() and hasContentDescription("編輯")).fetchSemanticsNodes().size)
        assertEquals(7, compose.onAllNodes(hasClickAction() and hasContentDescription("暫停")).fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasContentDescription("恢復")).fetchSemanticsNodes().size)
    }

    @Test
    fun aLongPressOnTheNoteOfARuleShowsTheWholeNoteAsATooltipAndATapDoesNot() {
        // The card draws the note on one line (the line break is a space); the tooltip is the note as it was written, with its line break.
        val note = "第一行：" + "備".repeat(60) + "\n第二行"
        world.create(world.expense(500, world.expenseCategory("餐飲").id, note = note))
        val state = world.opened()
        val row = state.rows.single()
        assertEquals(note, row.noteTooltip)
        assertNotEquals(note, row.noteText)
        show(state)
        assertTrue(row.noteText in texts(), "the card draws the note on one line")
        compose.assertNotShown(note)

        compose.onNode(hasText(row.noteText)).performClick()
        compose.waitForIdle()
        compose.assertNotShown(note)
        compose.onNode(hasText(row.noteText)).performTouchInput { longClick() }
        compose.waitForIdle()

        assertEquals(1, texts().count { it == note }, "the whole note shows while the note is held")
    }

    @Test
    fun thePageOfTheDarkThemeDrawsTheSameTextsAndTheSameDetail() {
        world.createTheEightRules()
        show(world.opened(), dark = true)

        compose.assertShownInOrder("新增週期紀錄", "每月收入", "每月支出", "NT$ 53,200", "NT$ 8,601", "每年收入", "每年支出", "NT$ 638,400", "NT$ 103,214")
        compose.assertShownInOrder("支出規則佔比", "家用（超市採買）", "NT$ 5,200（60.5%）", "手續費（定期儲蓄）", "NT$ 30（0.3%）", "收入規則佔比", "薪資", "NT$ 50,000（94.0%）")
        tapBar("每月支出")
        assertEquals(1, texts().count { it == "每月支出 NT$ 8,601" })
        tapRing(0, 100.0)
        assertEquals(1, texts().count { it == "家用（超市採買） NT$ 5,200（60.5%）" })
    }

    // --- frame 240:502 `stage-4 週期紀錄 清單 點擊長條 顯示名稱與金額` ---

    @Test
    fun aTapOnTheExpenseBarShowsItsNameAndAmount() {
        world.createTheEightRules()
        show(world.opened())
        compose.assertNotShown("每月支出 NT$ 8,601")

        tapBar("每月支出")

        assertEquals(1, texts().count { it == "每月支出 NT$ 8,601" })
    }

    @Test
    fun aTapOnTheYearlyIncomeBarShowsItsNameAndAmountAndTheDetailOfTheMonthlyBarGoesAway() {
        world.createTheEightRules()
        show(world.opened())
        tapBar("每月支出")

        tapBar("每年收入")

        compose.assertNotShown("每月支出 NT$ 8,601")
        assertEquals(1, texts().count { it == "每年收入 NT$ 638,400" })
    }

    // --- frame 240:1004 `stage-4 週期紀錄 清單 點擊環形圖 顯示名稱金額與佔比` ---

    @Test
    fun aTapOnTheSmallestPartOfTheExpenseRingShowsItsNameAmountAndShare() {
        world.createTheEightRules(transferNote = "")
        show(world.opened())

        tapRing(0, 359.3)

        assertEquals(1, texts().count { it == "手續費 NT$ 30（0.3%）" })
    }

    @Test
    fun theNoteOfTheTransferRuleFollowsTheNameOfTheFeePartInBrackets() {
        world.createTheEightRules()
        show(world.opened())

        tapRing(0, 359.3)

        assertEquals(1, texts().count { it == "手續費（定期儲蓄） NT$ 30（0.3%）" })
    }

    @Test
    fun aTapOnTheFirstPartOfTheExpenseRingAndOnThePartOfTheIncomeRingShowEachItsOwnDetail() {
        world.createTheEightRules()
        show(world.opened())

        tapRing(0, 100.0)
        assertEquals(1, texts().count { it == "家用（超市採買） NT$ 5,200（60.5%）" })

        tapRing(1, 350.0)
        compose.assertNotShown("家用（超市採買） NT$ 5,200（60.5%）")
        assertEquals(1, texts().count { it == "投資（股息） NT$ 3,200（6.0%）" })
    }

    @Test
    fun aTapInTheHoleOfTheRingShowsNoDetail() {
        world.createTheEightRules()
        show(world.opened())

        ring(0).performTouchInput { click(center) }
        compose.waitForIdle()

        assertTrue(texts().none { it.contains("（") && it.startsWith("手續費 ") })
        assertEquals(0, texts().count { it == "家用（超市採買） NT$ 5,200（60.5%）" })
    }

    @Test
    fun aPartWhoseMonthlyAmountRoundsToZeroIsInTheRingAndATapOnItShowsItsNameAmountAndShare() {
        // NT$ 1 a year is 0.083 a month: it is a part of the ring (above 0 before the rounding), its amount is NT$ 0 and its share 0.0 %.
        world.create(world.expense(100_000, world.expenseCategory("家用").id))
        world.create(world.expense(1, world.expenseCategory("餐飲").id, period = RecurringPeriod.YEARLY))
        val state = world.opened()
        val parts = recurringParts(assertNotNull(state.stats).expenseParts)
        assertEquals(listOf("家用", "餐飲"), parts.map { it.name })
        assertEquals(listOf(100_000L, 0L), parts.map { it.weight })
        assertEquals("餐飲 NT$ 0（0.0%）", parts.last().tapText)
        show(state)
        assertTrue("NT$ 0（0.0%）" in texts(), "the legend has the part")

        tapRing(0, 358.0)

        assertEquals(1, texts().count { it == "餐飲 NT$ 0（0.0%）" })
        assertEquals(0, texts().count { it == "家用 NT$ 100,000（100.0%）" })
        tapRing(0, 100.0)
        assertEquals(1, texts().count { it == "家用 NT$ 100,000（100.0%）" })
        assertEquals(0, texts().count { it == "餐飲 NT$ 0（0.0%）" })
    }

    @Test
    fun aTapInTheMiddleOfTheArcOfEveryPartOfBothRingsShowsTheDetailOfThatPartOnly() {
        world.createTheEightRules()
        val stats = assertNotNull(world.opened().stats)
        show(world.opened())

        listOf(recurringParts(stats.expenseParts), recurringParts(stats.incomeParts)).forEachIndexed { ringIndex, parts ->
            val sweeps = ringSweeps(parts.map { it.weight })
            var start = 0.0
            parts.forEachIndexed { index, part ->
                tapRing(ringIndex, start + sweeps[index] / 2.0)
                start += sweeps[index]

                assertEquals(1, texts().count { it == part.tapText }, "the detail of ${part.name} in the ring $ringIndex")
                parts.filterIndexed { other, _ -> other != index }.forEach { assertEquals(0, texts().count { text -> text == it.tapText }, "${it.name} stays closed") }
            }
        }
    }

    // --- tap elsewhere closes the detail ---

    @Test
    fun aTapElsewhereOnThePageClosesTheDetailOfABarAndOfARingPart() {
        world.createTheEightRules()
        show(world.opened())
        tapBar("每月支出")
        assertEquals(1, texts().count { it == "每月支出 NT$ 8,601" })

        compose.onNode(hasText("支出規則佔比")).performClick()
        compose.waitForIdle()
        compose.assertNotShown("每月支出 NT$ 8,601")

        tapRing(0, 100.0)
        assertEquals(1, texts().count { it == "家用（超市採買） NT$ 5,200（60.5%）" })
        compose.onNode(hasText("每月收入與支出")).performClick()
        compose.waitForIdle()
        compose.assertNotShown("家用（超市採買） NT$ 5,200（60.5%）")
    }

    @Test
    fun aTapOnTheButtonAddAlsoClosesTheDetail() {
        world.createTheEightRules()
        show(world.opened())
        tapBar("每月支出")

        compose.onNode(hasClickAction() and hasText("新增週期紀錄")).performClick()
        compose.waitForIdle()

        compose.assertNotShown("每月支出 NT$ 8,601")
    }

    @Test
    fun theDetailGoesAwayWhenTheFiguresChange() {
        world.createTheEightRules()
        var state by mutableStateOf(world.opened())
        showLive { state }
        tapBar("每月支出")
        assertEquals(1, texts().count { it == "每月支出 NT$ 8,601" })

        world.recurring.pause(world.recurring.list().first { it.amount == 1_200L }.id)
        val after = world.opened()
        compose.change { state = after }

        // The figures changed, so no detail shows: neither the old one nor one of the new bar.
        val newMonthlyExpense = assertNotNull(after.stats).monthlyExpenseText
        assertNotEquals("NT$ 8,601", newMonthlyExpense)
        compose.assertNotShown("每月支出 NT$ 8,601", "每月支出 $newMonthlyExpense")
    }

    // --- the redraw after an action: the page draws the new state at once ---

    @Test
    fun theTotalsTheBarsTheRingsAndTheActionsAreDrawnAgainAfterARuleIsPaused() {
        world.createTheEightRules()
        var state by mutableStateOf(world.opened())
        showLive { state }
        assertTrue("NT$ 8,601" in texts())
        assertEquals(7, compose.onAllNodes(hasClickAction() and hasContentDescription("暫停")).fetchSemanticsNodes().size)

        val weekly = world.recurring.list().first { it.amount == 1_200L }
        val m = world.model()
        m.open()
        m.load()
        assertTrue(m.beginAction())
        compose.change { state = m.state }
        val busy = spinners()
        m.pause(weekly.id)
        compose.change { state = m.load() }

        assertTrue(busy >= 1, "the mask of the action shows a spinner")
        assertEquals(0, spinners())
        assertFalse("NT$ 8,601" in texts(), "the monthly expense changed after the pause")
        assertEquals(6, compose.onAllNodes(hasClickAction() and hasContentDescription("暫停")).fetchSemanticsNodes().size)
        assertEquals(2, compose.onAllNodes(hasClickAction() and hasContentDescription("恢復")).fetchSemanticsNodes().size)
    }

    // --- frame 240:1506 `stage-4 週期紀錄 清單 查詢失敗 維持前一次內容` ---

    @Test
    fun aFailedQueryOfALaterVisitKeepsTheTotalsTheChartsAndTheRowsOfTheLastSuccess() {
        world.createTheEightRules()
        world.opened()
        world.failing.failReads = true
        val state = world.opened()
        show(state)

        compose.assertShownInOrder("每月收入", "每月支出", "NT$ 53,200", "NT$ 8,601", "每年收入", "每年支出", "NT$ 638,400", "NT$ 103,214")
        assertTrue("家用（超市採買）" in texts())
        assertTrue("舊現金帳戶" in texts())
        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun aFailedFirstQueryDrawsOnlyTheButtonAdd() {
        world.createTheEightRules()
        world.failing.failReads = true
        show(world.opened())

        assertEquals(listOf("新增週期紀錄"), texts())
        assertEquals(0, spinners())
    }

    // --- frame 240:2008 `stage-4 週期紀錄 清單 環形圖 超過 5 個規則 其他合併` ---

    @Test
    fun sevenExpenseRulesDrawFiveLargestPartsAndOtherWithTheSharesOfTheFrame() {
        val salary = world.incomeCategory("薪資")
        world.create(world.income(50_000, salary.id))
        listOf("房租" to 18_000L, "餐飲2" to 6_000L, "交通2" to 2_400L, "娛樂2" to 1_800L, "訂閱2" to 990L, "購物" to 500L, "醫療" to 499L).forEach { (name, amount) ->
            world.create(world.expense(amount, world.expenseCategory(name).id))
        }
        show(world.opened())

        compose.assertShownInOrder(
            "每月收入", "每月支出", "NT$ 50,000", "NT$ 30,189", "每年收入", "每年支出", "NT$ 600,000", "NT$ 362,268",
            "支出規則佔比", "每月支出", "NT$ 30,189",
            "房租", "NT$ 18,000（59.6%）", "餐飲2", "NT$ 6,000（19.9%）", "交通2", "NT$ 2,400（7.9%）", "娛樂2", "NT$ 1,800（6.0%）",
            "訂閱2", "NT$ 990（3.3%）", "其他", "NT$ 999（3.3%）", "收入規則佔比",
        )
        tapRing(0, 359.0)
        assertEquals(1, texts().count { it == "其他 NT$ 999（3.3%）" })
    }

    @Test
    fun aSingleIncomePartIsTheWholeRingWithTheShareOf100() {
        val salary = world.incomeCategory("薪資")
        world.create(world.income(50_000, salary.id))
        show(world.opened())

        compose.assertShownInOrder("收入規則佔比", "每月收入", "NT$ 50,000", "薪資", "NT$ 50,000（100.0%）")
        tapRing(0, 30.0)
        assertEquals(1, texts().count { it == "薪資 NT$ 50,000（100.0%）" })
    }

    // --- frame 240:2513 `stage-4 週期紀錄 清單 尚無週期紀錄 統計為零與圖表空狀態` ---

    @Test
    fun aPageWithoutRulesDrawsFourTimesNtZeroTheFourEmptyChartsAndTheMessageOfNoRules() {
        show(world.opened())

        compose.assertShownInOrder(
            "新增週期紀錄", "每月收入", "每月支出", "NT$ 0", "NT$ 0", "每年收入", "每年支出", "NT$ 0", "NT$ 0",
            "每月收入與支出", "尚無可統計的規則", "每年收入與支出", "尚無可統計的規則", "支出規則佔比", "尚無支出規則", "收入規則佔比", "尚無收入規則", "尚無週期紀錄",
        )
        assertEquals(4, texts().count { it == "NT$ 0" })
        assertEquals(2, texts().count { it == "尚無可統計的規則" })
        assertEquals(0, compose.onAllNodes(hasContentDescription(RecurringListTexts.RING_DESCRIPTION)).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodes(hasClickAction() and hasText("每月支出")).fetchSemanticsNodes().size)
    }

    // --- frame 240:2685 `stage-4 週期紀錄 清單 載入中 統計圖表與清單` ---

    @Test
    fun whileThePageLoadsTheButtonAddAndThreeLoadingCardsShowAndNoFigure() {
        show(world.model().open())

        assertEquals(listOf("新增週期紀錄", "載入中", "載入中", "載入中"), texts())
        assertEquals(3, spinners())
    }

    // --- frame 240:2833 `stage-4 週期紀錄 清單 規則皆不計入 帳戶分類信用卡無法使用` ---

    private fun createTheBlockedRules() {
        val shopping = world.expenseCategory("購物")
        val trip = world.expenseCategory("旅遊")
        val transport = world.expenseCategory("交通2")
        val daily = world.cards.create(CardDraft("日常卡", world.old.id))
        world.create(world.expense(800, shopping.id, card = world.travel, note = "訂閱"))
        world.create(world.expense(500, transport.id, account = world.old, period = RecurringPeriod.EVERY_N_DAYS, start = world.date(11, 5), note = "通勤", intervalDays = 14, card = daily))
        world.create(world.expense(300, trip.id, start = world.date(11, 1)))
        world.cards.archive(world.travel.id)
        world.cards.archive(daily.id)
        world.accounts.archive(world.old.id)
        world.categories.disable(trip.id)
    }

    @Test
    fun rulesThatCannotGenerateDrawFourTimesNtZeroAndTheEmptyStatesWithTheirReasonsOnTheCards() {
        createTheBlockedRules()
        show(world.opened())

        compose.assertShownInOrder(
            "每月收入", "每月支出", "NT$ 0", "NT$ 0", "每年收入", "每年支出", "NT$ 0", "NT$ 0", "每月收入與支出", "尚無可統計的規則", "每年收入與支出", "尚無可統計的規則",
            "支出規則佔比", "尚無支出規則", "收入規則佔比", "尚無收入規則",
            "支出", "NT$ 300", "分類", "旅遊", "備註", "-", "說明", "分類「旅遊」已停用，暫不產生紀錄",
            "NT$ 500", "舊現金帳戶（日常卡）", "每 14 天", "通勤", "帳戶「舊現金帳戶」已封存，暫不產生紀錄", "信用卡「日常卡」已封存，暫不產生紀錄",
            "NT$ 800", "活存帳戶（旅遊卡）", "購物", "訂閱", "信用卡「旅遊卡」已封存，暫不產生紀錄",
        )
    }

    @Test
    fun theReasonOfARuleIsDrawnInTheTextColourOfTheFrameNotInTheWarningColour() {
        createTheBlockedRules()
        show(world.opened())
        val node = compose.onAllNodes(hasText("分類「旅遊」已停用，暫不產生紀錄"))[0].fetchSemanticsNode().boundsInRoot
        val bitmap = drawWindow()
        val warning = tealFinanceExtraColors(false).warning.toArgb()
        val text = tealFinanceColorScheme(false).onSurface.toArgb()

        var warm = 0
        var plain = 0
        for (x in node.left.toInt() until node.right.toInt()) for (y in node.top.toInt() until node.bottom.toInt()) {
            val pixel = bitmap.getPixel(x, y)
            if (pixel == warning) warm++
            if (pixel == text) plain++
        }

        assertEquals(0, warm, "no pixel of the reason has the warning colour")
        assertTrue(plain > 20, "the reason is drawn in the text colour, pixels: $plain")
    }

    // --- frame 240:3108 `stage-4 週期紀錄 清單 只有收入規則 尚無支出規則` ---

    @Test
    fun onlyAnIncomeRuleDrawsTheExpenseBarAsALineAndTheMessageOfNoExpenseRule() {
        val salary = world.incomeCategory("薪資")
        world.create(world.income(50_000, salary.id))
        show(world.opened())

        compose.assertShownInOrder("每月收入", "每月支出", "NT$ 50,000", "NT$ 0", "每年收入", "每年支出", "NT$ 600,000", "NT$ 0")
        compose.assertShownInOrder("每月收入與支出", "每年收入與支出", "支出規則佔比", "尚無支出規則", "收入規則佔比", "每月收入", "NT$ 50,000", "薪資")
        compose.assertNotShown("尚無可統計的規則", "尚無收入規則")
        assertEquals(1, compose.onAllNodes(hasContentDescription(RecurringListTexts.RING_DESCRIPTION)).fetchSemanticsNodes().size)
        val column = compose.onAllNodes(hasClickAction() and hasText("每月支出"))[0].fetchSemanticsNode().boundsInRoot
        val line = androidx.compose.ui.geometry.Rect(column.center.x, column.top, column.center.x + 1, column.bottom)
        assertEquals(2, colourPixels(drawWindow(), line, tealFinanceColorScheme(false).error.toArgb()), "a bar of 0 is a line of 2")
        tapBar("每月支出")
        assertEquals(1, texts().count { it == "每月支出 NT$ 0" })
    }

    // --- frame 240:3335 `stage-4 週期紀錄 清單 只有支出規則 尚無收入規則` ---

    @Test
    fun onlyAnExpenseRuleDrawsTheIncomeBarAsALineAndTheMessageOfNoIncomeRule() {
        world.create(world.expense(18_000, world.expenseCategory("房租").id, note = "月租"))
        show(world.opened())

        compose.assertShownInOrder("每月收入", "每月支出", "NT$ 0", "NT$ 18,000", "每年收入", "每年支出", "NT$ 0", "NT$ 216,000")
        compose.assertShownInOrder("支出規則佔比", "每月支出", "NT$ 18,000", "房租（月租）", "NT$ 18,000（100.0%）", "收入規則佔比", "尚無收入規則")
        compose.assertNotShown("尚無可統計的規則", "尚無支出規則")
        assertEquals(1, compose.onAllNodes(hasContentDescription(RecurringListTexts.RING_DESCRIPTION)).fetchSemanticsNodes().size)
    }

    // --- frame 278:2 `stage-4 週期紀錄 清單 支出規則的每月金額皆為 0 尚無支出規則` ---

    @Test
    fun anExpenseSideOfOnlyATransferWithoutAFeeDrawsTheMessageOfNoExpenseRule() {
        val salary = world.incomeCategory("薪資")
        world.create(world.income(50_000, salary.id))
        world.create(RecurringRuleDraft(TransactionType.TRANSFER, 10_000, world.bank.id, world.savings.id, null, RecurringPeriod.MONTHLY, world.date(11, 1)))
        show(world.opened())

        compose.assertShownInOrder("每月收入", "每月支出", "NT$ 50,000", "NT$ 0", "每年收入", "每年支出", "NT$ 600,000", "NT$ 0")
        compose.assertShownInOrder("支出規則佔比", "尚無支出規則", "收入規則佔比", "每月收入", "NT$ 50,000", "薪資")
        compose.assertNotShown("尚無可統計的規則")
        assertEquals(1, compose.onAllNodes(hasContentDescription(RecurringListTexts.RING_DESCRIPTION)).fetchSemanticsNodes().size)
        assertTrue("轉帳" in texts())
    }

    // --- where the detail shows: the bar at 17 above its column and 24 to the left of it (frame 240:502), the ring at the top end of its card (frame 240:1004) ---

    @Test
    fun theDetailOfABarShowsSeventeenAboveItsColumnAndTwentyFourLeftOfIt() {
        world.createTheEightRules()
        show(world.opened())
        tapBar("每月支出")

        val column = compose.onNode(hasClickAction() and hasText("每月支出")).fetchSemanticsNode().boundsInRoot
        val text = compose.onAllNodes(hasText("每月支出 NT$ 8,601"))[0].fetchSemanticsNode().boundsInRoot

        // The bubble is the text with 12 at each side and 8 above and below it. It stands 24 left of the column unless the card ends first (a window of 360
        // is narrower than the frame): the card content is 294 wide from x 33 to x 327.
        val width = text.width + 24f
        assertEquals(minOf(column.left - 24f, 327f - width), text.left - 12f, 1f, "left")
        assertEquals(column.top - 17f, text.bottom + 8f, 1f, "bottom")
    }

    @Test
    fun theDetailOfAPartShowsAtTheTopEndOfItsCardLevelWithTheTitle() {
        world.createTheEightRules()
        show(world.opened())
        tapRing(0, 100.0)

        val title = compose.onAllNodes(hasText(RecurringListTexts.EXPENSE_RING))[0].fetchSemanticsNode().boundsInRoot
        val text = compose.onAllNodes(hasText("家用（超市採買） NT$ 5,200（60.5%）"))[0].fetchSemanticsNode().boundsInRoot

        // The card is the window less the margin of the page (360 - 16); the bubble is 11 from its end and 9 from its top.
        assertEquals(360f - 16f - 11f, text.right + 12f, 1f, "right")
        assertEquals(title.top, text.top, 2f, "level with the title")
    }

    @Test
    fun theRingIs140AcrossAndInTheMiddleOfItsCard() {
        world.createTheEightRules()
        show(world.opened())

        val box = ring(0).fetchSemanticsNode().boundsInRoot

        assertEquals(140f, box.width, 0.5f)
        assertEquals(140f, box.height, 0.5f)
        assertEquals(180f, box.center.x, 0.5f, "the middle of a window of 360")
    }

    @Test
    fun theDetailStaysWhileAnActionMasksThePageAndTheFiguresAreTheSame() {
        world.createTheEightRules()
        var state by mutableStateOf(world.opened())
        showLive { state }
        tapBar("每月支出")

        compose.change { state = state.copy(busy = true) }

        assertEquals(1, texts().count { it == "每月支出 NT$ 8,601" })
        assertEquals(1, spinners())
    }

    // --- the colours and the heights that the frames draw, light and dark ---

    private fun colourPixels(bitmap: Bitmap, rect: androidx.compose.ui.geometry.Rect, colour: Int): Int {
        var n = 0
        for (x in rect.left.toInt() until rect.right.toInt()) for (y in rect.top.toInt() until rect.bottom.toInt()) if (bitmap.getPixel(x, y) == colour) n++
        return n
    }

    private fun assertBars(dark: Boolean) {
        world.createTheEightRules()
        show(world.opened(), dark)
        val scheme = tealFinanceColorScheme(dark)
        val extra = tealFinanceExtraColors(dark)
        val bitmap = drawWindow()
        val income = compose.onAllNodes(hasClickAction() and hasText("每月收入"))[0].fetchSemanticsNode().boundsInRoot
        val expense = compose.onAllNodes(hasClickAction() and hasText("每月支出"))[0].fetchSemanticsNode().boundsInRoot
        val middle = { r: androidx.compose.ui.geometry.Rect -> androidx.compose.ui.geometry.Rect(r.center.x, r.top, r.center.x + 1, r.bottom) }

        assertEquals(110, colourPixels(bitmap, middle(income), extra.success.toArgb()), "the income bar is 110 high and green, dark=$dark")
        assertEquals(18, colourPixels(bitmap, middle(expense), scheme.error.toArgb()), "the expense bar is 18 high and red, dark=$dark")
    }

    @Test
    fun theBarsAre110And18HighAndGreenAndRedInTheLightTheme() = assertBars(dark = false)

    @Test
    fun theBarsAre110And18HighAndGreenAndRedInTheDarkTheme() = assertBars(dark = true)

    private fun assertRingColours(dark: Boolean) {
        world.createTheEightRules()
        show(world.opened(), dark)
        val scheme = tealFinanceColorScheme(dark)
        val extra = tealFinanceExtraColors(dark)
        val bitmap = drawWindow()
        val box = ring(0).fetchSemanticsNode().boundsInRoot
        fun at(degrees: Double): Int {
            val r = Math.toRadians(degrees)
            return bitmap.getPixel((box.center.x + 56f * sin(r).toFloat()).toInt(), (box.center.y - 56f * cos(r).toFloat()).toInt())
        }

        assertEquals(scheme.primary.toArgb(), at(100.0), "家用 takes the accent, dark=$dark")
        assertEquals(extra.warning.toArgb(), at(280.0), "餐飲 takes the warning colour, dark=$dark")
        assertEquals(scheme.error.toArgb(), at(348.0), "訂閱 takes the danger colour, dark=$dark")
        assertEquals(scheme.surface.toArgb(), bitmapAtHole(bitmap, box), "the hole of the ring shows the card, dark=$dark")
    }

    private fun bitmapAtHole(bitmap: Bitmap, box: androidx.compose.ui.geometry.Rect): Int = bitmap.getPixel((box.center.x - 36f).toInt(), (box.center.y - 6f).toInt())

    @Test
    fun theRingPartsTakeTheChartColoursInTheLightTheme() = assertRingColours(dark = false)

    @Test
    fun theRingPartsTakeTheChartColoursInTheDarkTheme() = assertRingColours(dark = true)

    private fun assertBackgrounds(dark: Boolean) {
        world.createTheEightRules()
        val state = world.opened()
        show(state, dark)
        val scheme = tealFinanceColorScheme(dark)
        val bitmap = drawWindow()
        assertNotEquals(scheme.surface.toArgb(), scheme.background.toArgb())

        // The first text of each card is inside its padding of 17: the label of the totals, the four chart titles, and the type of each rule card. The
        // point is 4 left of and 2 above the glyphs, so only the card colour can draw it.
        val headCards = listOf("每月收入", "每月收入與支出", "每年收入與支出", "支出規則佔比", "收入規則佔比").map { compose.onAllNodes(hasText(it))[0].fetchSemanticsNode().boundsInRoot }
        val ruleCards = compose.onAllNodes(hasText("支出") or hasText("收入") or hasText("轉帳")).fetchSemanticsNodes().map { it.boundsInRoot }
        val cards = headCards + ruleCards
        assertEquals(5 + state.rows.size, cards.size, "the totals, the four charts, and one card for each of the ${state.rows.size} rules")
        cards.forEach { box ->
            assertEquals(scheme.surface.toArgb(), bitmap.getPixel(box.left.toInt() - 4, box.top.toInt() - 2), "the card at ${box.top}, dark=$dark")
        }
        assertEquals(scheme.background.toArgb(), bitmap.getPixel(2, 3000), "the page, dark=$dark")
    }

    @Test
    fun theBackgroundOfEveryCardIsTheSurfaceAndThePageIsTheBackgroundInTheLightTheme() = assertBackgrounds(dark = false)

    @Test
    fun theBackgroundOfEveryCardIsTheSurfaceAndThePageIsTheBackgroundInTheDarkTheme() = assertBackgrounds(dark = true)
}

/**
 * The detail of a chart when the page scrolls: the window is shorter than the page, so a drag moves it. A drag that scrolls the page is no tap, so
 * the detail stays; a tap elsewhere closes it (週期紀錄-清單.md 點擊圖表: 點擊其他位置時收起).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RecurringListStatsScrollTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phone(360, 700, 1f))

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = ListWorld()

    private fun texts() = compose.shownTexts()

    private fun barTop() = compose.onNode(hasClickAction() and hasText("每月支出")).fetchSemanticsNode().boundsInRoot.top

    private fun openTheDetailOfTheExpenseBar() {
        world.createTheEightRules()
        compose.showRecurringPage { world.opened() }
        compose.onNode(hasClickAction() and hasText("每月支出")).performClick()
        compose.waitForIdle()
        assertEquals(1, texts().count { it == "每月支出 NT$ 8,601" })
    }

    @Test
    fun aDragThatScrollsThePageIsNoTapAndKeepsTheDetailAndATapElsewhereThenClosesIt() {
        openTheDetailOfTheExpenseBar()
        val before = barTop()

        compose.onAllNodes(hasScrollToNodeAction()).onLast().performTouchInput {
            swipe(start = Offset(centerX, centerY), end = Offset(centerX, centerY - 120f))
        }
        compose.waitForIdle()

        assertTrue(barTop() < before - 40f, "the page scrolled: the bar moved from $before to ${barTop()}")
        assertEquals(1, texts().count { it == "每月支出 NT$ 8,601" }, "the drag did not close the detail")

        compose.onNode(hasText("每月收入與支出")).performClick()
        compose.waitForIdle()

        compose.assertNotShown("每月支出 NT$ 8,601")
    }

    @Test
    fun aDragThatStartsOnTheBarAndScrollsThePageKeepsTheDetailToo() {
        openTheDetailOfTheExpenseBar()
        val before = barTop()

        compose.onNode(hasClickAction() and hasText("每月支出")).performTouchInput { swipe(start = center, end = Offset(center.x, center.y - 120f)) }
        compose.waitForIdle()

        assertTrue(barTop() < before - 40f, "the page scrolled: the bar moved from $before to ${barTop()}")
        assertEquals(1, texts().count { it == "每月支出 NT$ 8,601" }, "the drag did not close the detail")
    }
}

/**
 * The whole app on each phone of the layout tests, with the services of the app over a database: the first open of the page 週期紀錄 reads the rules
 * and draws the totals, the charts, and the rows; an action of a row draws the new figures; and no text of the totals, charts, or rows wraps or is
 * cut up to the largest font scale.
 */
class RecurringListStatsLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("週期紀錄", "返回", "新增週期紀錄", "編輯", "暫停", "恢復", "刪除", "啟用中", "暫停中", "帳戶", "分類", "週期", "起始日", "備註", "說明")

    private fun openList() {
        open()
        tap("週期紀錄")
        waitFor("新增週期紀錄")
        settle()
    }

    private fun scrollTo(text: String) {
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text))
        compose.waitForIdle()
    }

    private fun shown(): List<String> = audit().texts.map { it.text }

    @Test
    fun theFirstOpenWithNoRuleDrawsFourTimesNtZeroTheEmptyChartsAndTheMessage() {
        openList()

        // The page draws only what shows: the first window holds the totals, and the rest comes when the page scrolls to it.
        val texts = shown()
        assertEquals(4, texts.count { it == "NT$ 0" }, texts.toString())
        scrollTo("尚無週期紀錄")
        val later = shown()
        listOf("尚無可統計的規則", "尚無支出規則", "尚無收入規則", "尚無週期紀錄").forEach { assertTrue(it in texts + later, "$it: ${texts + later}") }
        check("no rule", Allowed(wraps = setOf("尚無週期紀錄*")), tight)
    }

    @Test
    fun theFirstOpenWithRulesDrawsTheTotalsTheChartsAndTheRowsOfTheDesignData() {
        seed { seedTypical(it, today) }
        openList()

        // 房租 12,000 a month and 訂閱 USD 10.99 a year at 32.5: 12,029.76 a month, 144,357 a year; the paused income counts nothing.
        waitFor("NT$ 12,030")
        val texts = shown()
        assertTrue("NT$ 144,357" in texts, texts.toString())
        assertTrue(texts.count { it == "NT$ 0" } >= 2, "the monthly and the yearly income of a paused rule: $texts")
        scrollTo("轉帳")
        assertTrue("零用金" in shown(), "the note of a rule shows on its card")
        check("with rules", Allowed(), tight)
    }

    @Test
    fun aPauseDrawsTheNewFiguresTheBarsTheRingAndTheActionOfTheRowAtOnce() {
        seed { seedTypical(it, today) }
        openList()
        waitFor("NT$ 12,030")
        assertTrue("NT$ 144,357" in shown(), shown().toString())

        // The first 暫停 is the one of the newest rule, 訂閱 in USD.
        tap("暫停", index = 0)
        waitFor("暫停成功，此週期紀錄規則已暫停。")
        settle()
        scrollTo("每月收入與支出")

        val texts = shown()
        assertFalse("NT$ 12,030" in texts, "the monthly expense did not change: $texts")
        assertTrue("NT$ 144,000" in texts, texts.toString())
        assertTrue(texts.none { it == "NT$ 144,357" }, texts.toString())
        scrollTo("支出規則佔比")
        val ring = shown()
        assertTrue("餐飲（房租）" in ring, ring.toString())
        assertTrue(ring.none { it.startsWith("餐飲（訂閱）") }, "the paused rule is no part of the ring any more: $ring")
        scrollTo("USD 10.99")
        val card = audit()
        assertTrue(card.textsOf("暫停中").isNotEmpty(), "the card of the paused rule shows its state: ${card.texts.map { it.text }}")
        assertTrue(card.controlsOf("恢復").isNotEmpty(), "the card of the paused rule shows 恢復: ${card.controls.map { it.label }}")
    }

    @Test
    fun theRowOfACardRuleShowsTheNameOfItsCardAfterTheAccount() {
        seed { s ->
            val seeded = seedTypical(s, today)
            val card = s.cards.create(CardDraft("旅遊卡", seeded.salary))
            s.recurring.create(
                RecurringRuleDraft(
                    TransactionType.EXPENSE, 1_500, seeded.salary, categoryId = seeded.food, period = RecurringPeriod.MONTHLY,
                    startDate = CalendarDate(today.year + 1, 1, 5), note = "機票", cardId = card.id, consumptionCurrency = Currency.TWD,
                ),
                today,
            )
        }
        openList()

        scrollTo("機票")
        val texts = shown()
        assertTrue("薪資帳戶（旅遊卡）" in texts, texts.toString())
        assertTrue("機票" in texts)
    }

    @Test
    fun aLongestRuleShowsTheTotalsAndChartsWholeAtEveryFontScale() {
        seed { seedLongest(it, today) }
        openList()

        check("longest totals", Allowed(ellipsis = Longest.ACCOUNT_NAMES + setOf(Longest.EXPENSE, Longest.NOTE, "${Longest.ACCOUNT_A} → *", "${Longest.EXPENSE}（*")), tight)
    }
}
