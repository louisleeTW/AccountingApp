package com.accountingapp.domain.recurring

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The totals, bars, and rings of the page 週期紀錄 (週期紀錄-清單.md 統計, 計算範例, 圖表, 情境 圖表的空狀態 and 點擊圖表; decisions D-102, D-103,
 * D-105): the yearly amount of a rule, the rounding, the five largest parts, the share, and the texts.
 */
class RecurringStatsTest {
    private fun rate(text: String) = ExchangeRate.parse(text)

    /** A TWD rule: [amount] whole dollars. */
    private fun twd(
        kind: RecurringStatsKind,
        amount: Long,
        period: RecurringPeriod = RecurringPeriod.MONTHLY,
        n: Int? = null,
        name: String = "規則",
    ) = RecurringStatsEntry(kind, amount, Currency.TWD, null, period, n, name)

    private fun expense(amount: Long, period: RecurringPeriod = RecurringPeriod.MONTHLY, n: Int? = null, name: String = "規則") =
        twd(RecurringStatsKind.EXPENSE, amount, period, n, name)

    private fun income(amount: Long, period: RecurringPeriod = RecurringPeriod.MONTHLY, n: Int? = null, name: String = "規則") =
        twd(RecurringStatsKind.INCOME, amount, period, n, name)

    /** A foreign rule: [minor] in the smallest unit of [currency] at [rate]. */
    private fun foreign(
        kind: RecurringStatsKind,
        minor: Long,
        currency: Currency,
        rate: String,
        period: RecurringPeriod = RecurringPeriod.MONTHLY,
        n: Int? = null,
        name: String = "規則",
    ) = RecurringStatsEntry(kind, minor, currency, rate(rate), period, n, name)

    /** An expense rule with a monthly amount of exactly [monthly] TWD: USD 1.00 at the rate [monthly] paid every month. */
    private fun monthlyExpense(monthly: String, name: String) =
        foreign(RecurringStatsKind.EXPENSE, 100, Currency.USD, rate = monthly, name = name)

    private fun monthlyIncome(monthly: String, name: String) =
        foreign(RecurringStatsKind.INCOME, 100, Currency.USD, rate = monthly, name = name)

    // 計算範例: the eight rules

    /** The eight rules of the 計算範例 table; rules 7 and 8 do not count, so the caller never gives them. */
    private val example = listOf(
        income(50_000, RecurringPeriod.MONTHLY),
        foreign(RecurringStatsKind.INCOME, 10_000, Currency.USD, "32", RecurringPeriod.MONTHLY),
        expense(1_200, RecurringPeriod.WEEKLY),
        foreign(RecurringStatsKind.EXPENSE, 1_000, Currency.USD, "32.5", RecurringPeriod.EVERY_N_DAYS, n = 30),
        expense(100, RecurringPeriod.DAILY),
        // Rule 6: the fee of the transfer, an expense of NT$ 30 every month.
        expense(30, RecurringPeriod.MONTHLY, name = "手續費"),
    )

    @Test
    fun theEightRulesOfTheExampleGiveTheYearlyIncomeOf638400() {
        val stats = RecurringStats.of(example)

        assertEquals(638_400, stats.yearlyIncome)
        assertEquals("NT$ 638,400", stats.yearlyIncomeText)
    }

    @Test
    fun theEightRulesOfTheExampleGiveTheMonthlyIncomeOf53200() {
        val stats = RecurringStats.of(example)

        assertEquals(53_200, stats.monthlyIncome)
        assertEquals("NT$ 53,200", stats.monthlyIncomeText)
    }

    @Test
    fun theEightRulesOfTheExampleGiveTheYearlyExpenseOf103214() {
        val stats = RecurringStats.of(example)

        assertEquals(103_214, stats.yearlyExpense)
        assertEquals("NT$ 103,214", stats.yearlyExpenseText)
    }

    @Test
    fun theEightRulesOfTheExampleGiveTheMonthlyExpenseOf8601() {
        val stats = RecurringStats.of(example)

        assertEquals(8_601, stats.monthlyExpense)
        assertEquals("NT$ 8,601", stats.monthlyExpenseText)
    }

    // 每年金額: the count of each period

    private fun yearlyExpenseOf(entry: RecurringStatsEntry) = RecurringStats.of(listOf(entry)).yearlyExpense

    @Test
    fun aDailyRuleCounts365TimesAYear() {
        assertEquals(36_500, yearlyExpenseOf(expense(100, RecurringPeriod.DAILY)))
    }

    @Test
    fun aWeeklyRuleCounts52TimesAYear() {
        assertEquals(62_400, yearlyExpenseOf(expense(1_200, RecurringPeriod.WEEKLY)))
    }

    @Test
    fun aMonthlyRuleCounts12TimesAYear() {
        assertEquals(600_000, yearlyExpenseOf(expense(50_000, RecurringPeriod.MONTHLY)))
    }

    @Test
    fun aYearlyRuleCountsOnceAYear() {
        assertEquals(45_000, yearlyExpenseOf(expense(45_000, RecurringPeriod.YEARLY)))
    }

    @Test
    fun aRuleEveryNDaysCounts365DividedByNTimesAYear() {
        // 100 x 365 / 30 = 1,216.67
        assertEquals(1_217, yearlyExpenseOf(expense(100, RecurringPeriod.EVERY_N_DAYS, n = 30)))
        // 100 x 365 / 2 = 18,250 and 100 x 365 / 365 = 100
        assertEquals(18_250, yearlyExpenseOf(expense(100, RecurringPeriod.EVERY_N_DAYS, n = 2)))
        assertEquals(100, yearlyExpenseOf(expense(100, RecurringPeriod.EVERY_N_DAYS, n = 365)))
    }

    @Test
    fun aRuleEveryNDaysWithoutTheDaysCannotBeValuedAndDoesNotCount() {
        val stats = RecurringStats.of(listOf(expense(100, RecurringPeriod.EVERY_N_DAYS, n = null)))

        assertEquals(0, stats.yearlyExpense)
        assertTrue(stats.expenseParts.isEmpty())
    }

    @Test
    fun aForeignRuleCountsItsAmountTimesTheRateOfTheRule() {
        // USD 10.00 x 32.5 x 12 = 3,900
        assertEquals(
            3_900,
            yearlyExpenseOf(foreign(RecurringStatsKind.EXPENSE, 1_000, Currency.USD, "32.5")),
        )
        // JPY 12,000 x 0.215 x 12 = 30,960
        assertEquals(
            30_960,
            yearlyExpenseOf(foreign(RecurringStatsKind.EXPENSE, 12_000, Currency.JPY, "0.215")),
        )
    }

    @Test
    fun aForeignRuleWithoutARateCannotBeValuedAndDoesNotCount() {
        val noRate = RecurringStatsEntry(RecurringStatsKind.EXPENSE, 1_000, Currency.USD, null, RecurringPeriod.MONTHLY, null, "無匯率")

        val stats = RecurringStats.of(listOf(noRate, expense(100)))

        assertEquals(1_200, stats.yearlyExpense)
        assertEquals(listOf("規則"), stats.expenseParts.map { it.name })
    }

    // 四捨五入

    @Test
    fun theYearlyAmountsOfTheRulesAreNotRoundedBeforeTheTotal() {
        // Each rule is JPY 1 x 0.4 = 0.4 a year (3 x 0.4 = 1.2). Rounding each rule first would give 0.
        val rules = List(3) { foreign(RecurringStatsKind.EXPENSE, 1, Currency.JPY, "0.4", RecurringPeriod.YEARLY) }

        val stats = RecurringStats.of(rules)

        assertEquals(1, stats.yearlyExpense)
    }

    @Test
    fun theYearlyTotalRoundsHalfUp() {
        // JPY 1 x 0.5 = 0.5 a year rounds up to 1; JPY 1 x 0.49 = 0.49 rounds down to 0.
        val half = RecurringStats.of(listOf(foreign(RecurringStatsKind.EXPENSE, 1, Currency.JPY, "0.5", RecurringPeriod.YEARLY)))
        val below = RecurringStats.of(listOf(foreign(RecurringStatsKind.EXPENSE, 1, Currency.JPY, "0.49", RecurringPeriod.YEARLY)))

        assertEquals(1, half.yearlyExpense)
        assertEquals(0, below.yearlyExpense)
    }

    @Test
    fun theYearlyIncomeRoundsHalfUpToo() {
        val half = RecurringStats.of(listOf(foreign(RecurringStatsKind.INCOME, 1, Currency.JPY, "0.5", RecurringPeriod.YEARLY)))

        assertEquals(1, half.yearlyIncome)
    }

    @Test
    fun theMonthlyTotalIsTheUnroundedYearlyTotalDividedBy12ThenRoundedHalfUp() {
        // 6 a year = 0.5 a month rounds up to 1; 5 a year = 0.4167 rounds down to 0.
        assertEquals(1, RecurringStats.of(listOf(expense(6, RecurringPeriod.YEARLY))).monthlyExpense)
        assertEquals(0, RecurringStats.of(listOf(expense(5, RecurringPeriod.YEARLY))).monthlyExpense)
        assertEquals(1, RecurringStats.of(listOf(income(6, RecurringPeriod.YEARLY))).monthlyIncome)
        assertEquals(0, RecurringStats.of(listOf(income(5, RecurringPeriod.YEARLY))).monthlyIncome)
    }

    @Test
    fun theMonthlyTotalDoesNotUseTheRoundedYearlyTotal() {
        // USD 1.00 x 77.5 a year: yearly 77.5 rounds to 78 and 78 / 12 = 6.5 would give 7; 77.5 / 12 = 6.458 gives 6.
        val stats = RecurringStats.of(listOf(foreign(RecurringStatsKind.EXPENSE, 100, Currency.USD, "77.5", RecurringPeriod.YEARLY)))

        assertEquals(78, stats.yearlyExpense)
        assertEquals(6, stats.monthlyExpense)
    }

    @Test
    fun rulesWithDifferentNAddUpExactly() {
        // NT$ 1 every 2 days is 182.5 a year and NT$ 2 every 4 days is 182.5 a year: the exact sum is 365.
        val stats = RecurringStats.of(
            listOf(
                expense(1, RecurringPeriod.EVERY_N_DAYS, n = 2),
                expense(2, RecurringPeriod.EVERY_N_DAYS, n = 4),
            ),
        )

        assertEquals(365, stats.yearlyExpense)
        assertEquals(30, stats.monthlyExpense)
    }

    @Test
    fun rulesWithTheSameNAddUpExactly() {
        // 100 x 365 / 30 = 1,216.67 each: the exact sum of the two is 2,433.33, not 1,216.67 (one N counts once in the denominator).
        val twoRules = RecurringStats.of(
            listOf(
                expense(100, RecurringPeriod.EVERY_N_DAYS, n = 30),
                expense(100, RecurringPeriod.EVERY_N_DAYS, n = 30),
            ),
        )
        val withAnotherN = RecurringStats.of(
            listOf(
                expense(100, RecurringPeriod.EVERY_N_DAYS, n = 30),
                expense(100, RecurringPeriod.EVERY_N_DAYS, n = 30),
                expense(1, RecurringPeriod.EVERY_N_DAYS, n = 2),
            ),
        )

        assertEquals(2_433, twoRules.yearlyExpense)
        // 2,433.33 + 182.5 = 2,615.83
        assertEquals(2_616, withAnotherN.yearlyExpense)
    }

    @Test
    fun aTotalThatIsExactlyHalfRoundsUpWhateverThePartsAre() {
        // 182.5 a year from one rule every 2 days; the other rules every 3 and 7 days add exactly whole amounts.
        val stats = RecurringStats.of(
            listOf(
                expense(1, RecurringPeriod.EVERY_N_DAYS, n = 2),
                expense(3, RecurringPeriod.EVERY_N_DAYS, n = 3),
                expense(7, RecurringPeriod.EVERY_N_DAYS, n = 7),
            ),
        )

        // 182.5 + 365 + 365 = 912.5
        assertEquals(913, stats.yearlyExpense)
    }

    // 沒有計入的規則

    @Test
    fun noCountedRuleGivesFourTimesNtZero() {
        val stats = RecurringStats.of(emptyList())

        assertEquals(listOf("NT$ 0", "NT$ 0", "NT$ 0", "NT$ 0"), listOf(stats.monthlyIncomeText, stats.monthlyExpenseText, stats.yearlyIncomeText, stats.yearlyExpenseText))
        assertEquals(RecurringStats.Empty, stats)
    }

    @Test
    fun anIncomeRuleDoesNotChangeTheExpenseAndAnExpenseRuleDoesNotChangeTheIncome() {
        val stats = RecurringStats.of(listOf(income(1_000), expense(200)))

        assertEquals(12_000, stats.yearlyIncome)
        assertEquals(2_400, stats.yearlyExpense)
    }

    // 圖表: the bars

    @Test
    fun theMonthlyBarsAreTheIncomeAndThenTheExpenseWithTheirTapTexts() {
        val stats = RecurringStats.of(example)

        assertEquals(listOf("每月收入" to 53_200L, "每月支出" to 8_601L), stats.monthlyBars.map { it.name to it.amount })
        assertEquals(listOf("每月收入 NT$ 53,200", "每月支出 NT$ 8,601"), stats.monthlyBars.map { it.tapText })
    }

    @Test
    fun theYearlyBarsAreTheIncomeAndThenTheExpenseWithTheirTapTexts() {
        val stats = RecurringStats.of(example)

        assertEquals(listOf("每年收入" to 638_400L, "每年支出" to 103_214L), stats.yearlyBars.map { it.name to it.amount })
        assertEquals(listOf("每年收入 NT$ 638,400", "每年支出 NT$ 103,214"), stats.yearlyBars.map { it.tapText })
    }

    @Test
    fun bothTotalsAreZeroShowsTheBarsEmptyState() {
        val stats = RecurringStats.of(emptyList())

        assertEquals("尚無可統計的規則", stats.barsEmptyText)
    }

    @Test
    fun anyTotalAboveZeroKeepsTheBars() {
        assertNull(RecurringStats.of(listOf(income(1_000))).barsEmptyText)
        assertNull(RecurringStats.of(listOf(expense(1_000))).barsEmptyText)
    }

    @Test
    fun aYearlyTotalAboveZeroKeepsTheBarsEvenWhenBothMonthlyTotalsAreZero() {
        // NT$ 5 a year is 0.4167 a month, which rounds to 0.
        val stats = RecurringStats.of(listOf(expense(5, RecurringPeriod.YEARLY)))

        assertEquals(0, stats.monthlyExpense)
        assertEquals(0, stats.monthlyIncome)
        assertEquals(5, stats.yearlyExpense)
        assertNull(stats.barsEmptyText)
        assertEquals(listOf("每年收入" to 0L, "每年支出" to 5L), stats.yearlyBars.map { it.name to it.amount })
    }

    // 圖表: the rings

    @Test
    fun theRingPartsOfTheExampleAreTheCountedExpenseRulesLargestFirst() {
        val stats = RecurringStats.of(example)

        // Monthly: 5,200 (weekly 1,200), 3,041.67 (daily 100), 329.51 (USD 10 every 30 days), 30 (the fee).
        assertEquals(listOf(5_200L, 3_042L, 330L, 30L), stats.expenseParts.map { it.amount })
        assertEquals(listOf("規則", "規則", "規則", "手續費"), stats.expenseParts.map { it.name })
    }

    @Test
    fun theFeeOfTheExampleIsAPartWithTheTapTextOfTheSpecification() {
        val fee = RecurringStats.of(example).expenseParts.single { it.name == "手續費" }

        assertEquals(30, fee.amount)
        // 30 / 8,601.18 = 0.349%
        assertEquals("0.3%", fee.shareText)
        assertEquals("手續費 NT$ 30（0.3%）", fee.tapText)
    }

    @Test
    fun theIncomeRingHoldsOnlyTheIncomeRules() {
        val stats = RecurringStats.of(example)

        assertEquals(listOf(50_000L, 3_200L), stats.incomeParts.map { it.amount })
    }

    /** The ring example: A, four larger rules, and B and C that are merged into 其他; the monthly total is exactly 2,000. */
    private val ringExample = listOf(
        monthlyExpense("10.6", "A"),
        expense(500, name = "甲"),
        expense(500, name = "乙"),
        expense(500, name = "丙"),
        monthlyExpense("468.6", "丁"),
        monthlyExpense("10.4", "B"),
        monthlyExpense("10.4", "C"),
    )

    @Test
    fun thePartAIsRoundedToNt11AndItsShareIsTakenFromTheUnroundedValues() {
        val a = RecurringStats.of(ringExample).expenseParts.single { it.name == "A" }

        assertEquals(11, a.amount)
        // 10.6 / 2,000 = 0.53%; the rounded 11 would give 0.55% and 0.6%.
        assertEquals("0.5%", a.shareText)
        assertEquals("A NT$ 11（0.5%）", a.tapText)
    }

    @Test
    fun otherIsTheSumOfTheUnroundedMergedPartsThenRounded() {
        val other = RecurringStats.of(ringExample).expenseParts.last()

        assertEquals("其他", other.name)
        assertTrue(other.isOther)
        // 10.4 + 10.4 = 20.8 rounds to 21; adding the rounded 10 + 10 would give 20.
        assertEquals(21, other.amount)
        // 20.8 / 2,000 = 1.04%
        assertEquals("1.0%", other.shareText)
        assertEquals("其他 NT$ 21（1.0%）", other.tapText)
    }

    @Test
    fun theShareUsesTheUnroundedMonthlyTotalNotTheDisplayedOne() {
        // Total 400.4 a month (displayed 400): 1 / 400.4 = 0.2498% gives 0.2%; 1 / 400 = 0.25% would give 0.3%.
        val stats = RecurringStats.of(listOf(monthlyExpense("1", "小"), monthlyExpense("399.4", "大")))

        assertEquals(400, stats.monthlyExpense)
        assertEquals("0.2%", stats.expenseParts.single { it.name == "小" }.shareText)
    }

    @Test
    fun theShareRoundsToOneDecimalHalfUp() {
        // 1 / 400 = 0.25% rounds up to 0.3%; 1 / 401 = 0.2494% rounds down to 0.2%.
        val half = RecurringStats.of(listOf(monthlyExpense("1", "小"), monthlyExpense("399", "大")))
        val below = RecurringStats.of(listOf(monthlyExpense("1", "小"), monthlyExpense("400", "大")))

        assertEquals("0.3%", half.expenseParts.single { it.name == "小" }.shareText)
        assertEquals("0.2%", below.expenseParts.single { it.name == "小" }.shareText)
    }

    @Test
    fun theSharesAreRoundedOneByOneSoTheyNeedNotAddUpTo100() {
        val stats = RecurringStats.of(listOf(expense(100), expense(100), expense(100)))

        assertEquals(listOf("33.3%", "33.3%", "33.3%"), stats.expenseParts.map { it.shareText })
    }

    @Test
    fun aSinglePartHasTheShareOf100() {
        val stats = RecurringStats.of(listOf(expense(100)))

        assertEquals("100.0%", stats.expenseParts.single().shareText)
    }

    @Test
    fun aShareBelowOneTenthOfAPercentShowsZeroPointZero() {
        // 1 / 3,001 is 0.033%.
        val stats = RecurringStats.of(listOf(expense(1), expense(3_000)))

        assertEquals("0.0%", stats.expenseParts.single { it.amount == 1L }.shareText)
    }

    @Test
    fun sevenExpenseRulesGiveTheFiveLargestPartsAndOther() {
        val rules = (1..7).map { expense(it * 100L, name = "規則$it") }

        val parts = RecurringStats.of(rules).expenseParts

        assertEquals(listOf("規則7", "規則6", "規則5", "規則4", "規則3", "其他"), parts.map { it.name })
        // The rest are the rules 1 and 2: 100 + 200 = 300 a month.
        assertEquals(300, parts.last().amount)
        assertEquals(listOf(false, false, false, false, false, true), parts.map { it.isOther })
    }

    @Test
    fun sixRulesGiveFivePartsAndOtherHoldsTheSixth() {
        val rules = (1..6).map { expense(it * 100L, name = "規則$it") }

        val parts = RecurringStats.of(rules).expenseParts

        assertEquals(listOf("規則6", "規則5", "規則4", "規則3", "規則2", "其他"), parts.map { it.name })
        assertEquals(100, parts.last().amount)
    }

    @Test
    fun fiveRulesGiveFivePartsAndNoOther() {
        val rules = (1..5).map { expense(it * 100L, name = "規則$it") }

        val parts = RecurringStats.of(rules).expenseParts

        assertEquals(5, parts.size)
        assertTrue(parts.none { it.isOther })
    }

    @Test
    fun theIncomeRingKeepsTheFiveLargestPartsAndOtherToo() {
        val rules = (1..7).map { income(it * 100L, name = "收入$it") }

        val parts = RecurringStats.of(rules).incomeParts

        assertEquals(listOf("收入7", "收入6", "收入5", "收入4", "收入3", "其他"), parts.map { it.name })
        assertEquals(300, parts.last().amount)
    }

    @Test
    fun theFiveLargestAreChosenByTheUnroundedMonthlyAmount() {
        // 6 rules whose rounded amounts are all 10 but whose unrounded amounts are 10.4, 10.3, 10.2, 10.1, 10.0, 9.6 (the last is merged).
        val rules = listOf("10.4", "10.3", "10.2", "10.1", "10.0", "9.6").map { monthlyExpense(it, "x$it") }

        val parts = RecurringStats.of(rules.reversed()).expenseParts

        assertEquals(listOf("x10.4", "x10.3", "x10.2", "x10.1", "x10.0", "其他"), parts.map { it.name })
        assertEquals(10, parts.last().amount)
    }

    @Test
    fun equalAmountsKeepTheOrderOfTheRulesAndTheFirstFiveWin() {
        // Seven rules of the same amount: the first five given are the parts, the last two are merged.
        val rules = (1..7).map { expense(100, name = "同$it") }

        val parts = RecurringStats.of(rules).expenseParts

        assertEquals(listOf("同1", "同2", "同3", "同4", "同5", "其他"), parts.map { it.name })
        assertEquals(200, parts.last().amount)
    }

    @Test
    fun aRuleWithAMonthlyAmountOfZeroIsNotAPartAndDoesNotTakeOneOfTheFive() {
        val zero = expense(0, name = "零")
        val rules = listOf(zero) + (1..5).map { expense(it * 100L, name = "規則$it") }

        val parts = RecurringStats.of(rules).expenseParts

        assertEquals(listOf("規則5", "規則4", "規則3", "規則2", "規則1"), parts.map { it.name })
    }

    @Test
    fun aPartThatRoundsToZeroIsStillAPart() {
        // JPY 1 x 0.4 a year is 0.033 a month: above 0 before the rounding, so it is a part with NT$ 0.
        val stats = RecurringStats.of(listOf(foreign(RecurringStatsKind.EXPENSE, 1, Currency.JPY, "0.4", RecurringPeriod.YEARLY, name = "微")))

        val part = stats.expenseParts.single()

        assertEquals("微", part.name)
        assertEquals(0, part.amount)
        assertEquals("100.0%", part.shareText)
        assertEquals("微 NT$ 0（100.0%）", part.tapText)
    }

    @Test
    fun theShareTextOfAZeroSharePartIsZeroPointZeroPercent() {
        assertEquals("0.0%", RecurringRingPart("A", 0, 0).shareText)
        assertEquals("0.3%", RecurringRingPart("手續費", 30, 3).shareText)
        assertEquals("12.5%", RecurringRingPart("A", 1, 125).shareText)
        assertEquals("100.0%", RecurringRingPart("A", 1, 1000).shareText)
    }

    // 圖表的空狀態

    @Test
    fun noRuleShowsAllThreeEmptyStates() {
        val stats = RecurringStats.of(emptyList())

        assertEquals("尚無可統計的規則", stats.barsEmptyText)
        assertEquals("尚無支出規則", stats.expenseEmptyText)
        assertEquals("尚無收入規則", stats.incomeEmptyText)
        assertTrue(stats.expenseParts.isEmpty())
        assertTrue(stats.incomeParts.isEmpty())
    }

    @Test
    fun onlyIncomeRulesShowTheExpenseEmptyStateButKeepTheBarsAndTheIncomeRing() {
        val stats = RecurringStats.of(listOf(income(1_000)))

        assertNull(stats.barsEmptyText)
        assertEquals("尚無支出規則", stats.expenseEmptyText)
        assertNull(stats.incomeEmptyText)
    }

    @Test
    fun onlyExpenseRulesShowTheIncomeEmptyStateButKeepTheBarsAndTheExpenseRing() {
        val stats = RecurringStats.of(listOf(expense(1_000)))

        assertNull(stats.barsEmptyText)
        assertNull(stats.expenseEmptyText)
        assertEquals("尚無收入規則", stats.incomeEmptyText)
    }

    @Test
    fun onlyAnExpenseEntryOfZeroGivesTheExpenseEmptyStateAndTheBarsEmptyState() {
        // The fee 0 of a transfer: it holds no amount, so there is no part, and both totals are 0.
        val stats = RecurringStats.of(listOf(expense(0, name = "手續費")))

        assertEquals("尚無支出規則", stats.expenseEmptyText)
        assertEquals("尚無可統計的規則", stats.barsEmptyText)
        assertEquals(RecurringStats.Empty, stats)
    }

    // The range

    @Test
    fun aTotalThatDoesNotFitInA64BitIntegerFailsInsteadOfWrapping() {
        // 9,999,999,999.99 x 9,999.999999 x 365 is about 3.6e16 a year for one rule; many such rules exceed 9.2e18.
        val big = foreign(RecurringStatsKind.EXPENSE, 999_999_999_999, Currency.USD, "9999.999999", RecurringPeriod.DAILY)

        val error = errorOf { RecurringStats.of(List(400) { big }) }

        assertEquals(DomainError.TwdValueOutOfRange, error)
    }

    @Test
    fun aTotalOfExactlyTheLargestLongFitsAndOneMoreFails() {
        val largest = Long.MAX_VALUE

        val fits = RecurringStats.of(listOf(expense(largest, RecurringPeriod.YEARLY)))
        val error = errorOf { RecurringStats.of(listOf(expense(largest, RecurringPeriod.YEARLY), expense(1, RecurringPeriod.YEARLY))) }

        assertEquals(largest, fits.yearlyExpense)
        // 9,223,372,036,854,775,807 / 12 = 768,614,336,404,564,650.58
        assertEquals(768_614_336_404_564_651, fits.monthlyExpense)
        assertEquals(DomainError.TwdValueOutOfRange, error)
    }
}
