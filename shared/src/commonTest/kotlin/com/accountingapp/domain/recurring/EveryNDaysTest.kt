package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.errorOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The cycle 每 N 天 (週期紀錄.md 到期日規則 and 編輯規則的影響): the due dates, the check of N, and the six rows of the table that
 * says where the due dates go after a change of the cycle or of N.
 */
class EveryNDaysTest {
    private val f = RecurringFixture()

    private fun expenseEvery(days: Int, start: CalendarDate) = f.expense(RecurringPeriod.EVERY_N_DAYS, start).copy(intervalDays = days)

    private fun catchUp(today: CalendarDate) = f.recurring.catchUp(today)

    // ---- the due dates ----

    @Test
    fun every30DaysFrom20261024HasTheDueDatesOfTheSpecificationExample() {
        val dates = RecurringPeriod.EVERY_N_DAYS.dueDates(date(2026, 10, 24), intervalDays = 30).take(4).toList()

        assertEquals(listOf(date(2026, 10, 24), date(2026, 11, 23), date(2026, 12, 23), date(2027, 1, 22)), dates)
    }

    @Test
    fun aRuleOfEvery30DaysFrom20261024GeneratesARecordOnEachOfThoseDatesAndOnNoOtherDay() {
        f.today = date(2026, 10, 24)
        f.recurring.create(expenseEvery(30, date(2026, 10, 24)), f.today)

        catchUp(date(2027, 1, 22))

        assertEquals(listOf(date(2026, 10, 24), date(2026, 11, 23), date(2026, 12, 23), date(2027, 1, 22)), f.recordDates())
    }

    @Test
    fun theDueDatesAfterTheLastOneThatAnEarlierRunHandledAreNotGeneratedAgain() {
        f.today = date(2026, 10, 24)
        f.recurring.create(expenseEvery(30, date(2026, 10, 24)), f.today)
        catchUp(date(2026, 12, 1))

        catchUp(date(2027, 1, 21))

        assertEquals(listOf(date(2026, 10, 24), date(2026, 11, 23), date(2026, 12, 23)), f.recordDates())
    }

    @Test
    fun theFirstDueDateOfEveryNDaysIsTheStartDate() {
        for (days in listOf(2, 30, 365)) {
            assertEquals(date(2027, 6, 15), RecurringPeriod.EVERY_N_DAYS.dueDates(date(2027, 6, 15), days).first())
        }
    }

    @Test
    fun everyNDaysCountsNDaysAcrossTheEndOfAMonthAndALeapDay() {
        assertEquals(
            listOf(date(2028, 2, 27), date(2028, 2, 29), date(2028, 3, 2), date(2028, 3, 4)),
            RecurringPeriod.EVERY_N_DAYS.dueDates(date(2028, 2, 27), 2).take(4).toList(),
        )
    }

    @Test
    fun every365DaysFrom20270101ReachesTheLastDayOfALeapYearAfterTheSecondStep() {
        assertEquals(
            listOf(date(2027, 1, 1), date(2028, 1, 1), date(2028, 12, 31)),
            RecurringPeriod.EVERY_N_DAYS.dueDates(date(2027, 1, 1), 365).take(3).toList(),
        )
    }

    @Test
    fun theOtherCyclesIgnoreTheIntervalThatIsGivenToTheSchedule() {
        for (period in listOf(RecurringPeriod.DAILY, RecurringPeriod.WEEKLY, RecurringPeriod.MONTHLY, RecurringPeriod.YEARLY)) {
            assertEquals(period.dueDates(date(2027, 1, 31)).take(5).toList(), period.dueDates(date(2027, 1, 31), 30).take(5).toList())
        }
    }

    // ---- the check of N ----

    @Test
    fun nOf2And365AreSavedAndKeptOnTheRule() {
        val low = f.recurring.create(expenseEvery(2, date(2027, 3, 1)), f.today).rule
        val high = f.recurring.create(expenseEvery(365, date(2027, 3, 1)), f.today).rule

        assertEquals(2, f.recurring.get(low.id)!!.intervalDays)
        assertEquals(365, f.recurring.get(high.id)!!.intervalDays)
        assertEquals(RecurringPeriod.EVERY_N_DAYS, f.recurring.get(low.id)!!.period)
    }

    @Test
    fun nOf0And1And366AreRefusedAndNoRuleIsCreated() {
        for (days in listOf(0, 1, 366, -5)) {
            assertEquals(
                DomainError.RecurringIntervalInvalid,
                errorOf { f.recurring.create(expenseEvery(days, date(2027, 3, 1)), f.today) },
                "N = $days",
            )
        }
        assertEquals(emptyList(), f.recurring.list())
    }

    @Test
    fun aRuleOfEveryNDaysWithoutNIsRefused() {
        assertEquals(
            DomainError.RecurringIntervalInvalid,
            errorOf { f.recurring.create(f.expense(RecurringPeriod.EVERY_N_DAYS, date(2027, 3, 1)), f.today) },
        )
    }

    @Test
    fun anEditThatSetsNTo1Or366IsRefusedAndTheRuleKeepsItsN() {
        val rule = f.recurring.create(expenseEvery(30, date(2027, 3, 1)), f.today).rule

        for (days in listOf(1, 366)) {
            assertEquals(DomainError.RecurringIntervalInvalid, errorOf { f.recurring.update(rule.id, expenseEvery(days, date(2027, 3, 1)), f.today) })
        }

        assertEquals(30, f.recurring.get(rule.id)!!.intervalDays)
    }

    @Test
    fun theOtherCyclesStoreNoNEvenWhenTheDraftHasOne() {
        val created = f.recurring.create(f.expense(RecurringPeriod.MONTHLY, date(2027, 3, 1)).copy(intervalDays = 30), f.today).rule
        val edited = f.recurring.update(created.id, f.expense(RecurringPeriod.WEEKLY, date(2027, 3, 1)).copy(intervalDays = 7), f.today).rule

        assertNull(created.intervalDays)
        assertNull(edited.intervalDays)
    }

    @Test
    fun theCheckOfNComesBeforeTheCheckOfTheStartDate() {
        val draft = expenseEvery(1, date(2027, 2, 19))

        assertEquals(DomainError.RecurringIntervalInvalid, errorOf { f.recurring.create(draft, f.today) })
        assertEquals(DomainError.StartDateBeforeToday, errorOf { f.recurring.create(draft.copy(intervalDays = 30), f.today) })
    }

    @Test
    fun theCheckOfTheAmountComesBeforeTheCheckOfN() {
        val draft = expenseEvery(1, date(2027, 3, 1)).copy(amount = 0)

        assertEquals(DomainError.AmountOutOfRange, errorOf { f.recurring.create(draft, f.today) })
    }

    // ---- the six rows of 編輯規則的影響 ----

    @Test
    fun row1MonthlyToYearlyHasTheDueDates20280228And20290228And20300228AfterTheLastProcessed20270228() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.MONTHLY, date(2027, 1, 31)), date(2027, 1, 31)).rule
        catchUp(date(2027, 2, 28))
        assertEquals(date(2027, 2, 28), f.recurring.get(rule.id)!!.lastProcessedDue)

        f.recurring.update(rule.id, f.expense(RecurringPeriod.YEARLY, date(2027, 1, 31)), date(2027, 2, 28))
        catchUp(date(2030, 12, 31))

        assertEquals(
            listOf(date(2028, 2, 28), date(2029, 2, 28), date(2030, 2, 28)),
            f.recordDates().filter { it > date(2027, 2, 28) },
        )
    }

    @Test
    fun row2WeeklyToMonthlyHasTheDueDates20270228And20270331And20270430AfterTheLastProcessedSunday20270131() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.WEEKLY, date(2027, 1, 3)), date(2027, 1, 3)).rule
        catchUp(date(2027, 1, 31))
        assertEquals(date(2027, 1, 31), f.recurring.get(rule.id)!!.lastProcessedDue)

        f.recurring.update(rule.id, f.expense(RecurringPeriod.MONTHLY, date(2027, 1, 3)), date(2027, 1, 31))
        catchUp(date(2027, 5, 15))

        assertEquals(
            listOf(date(2027, 2, 28), date(2027, 3, 31), date(2027, 4, 30)),
            f.recordDates().filter { it > date(2027, 1, 31) },
        )
    }

    @Test
    fun row3Every30DaysToEvery10DaysHasTheDueDates20270315And20270325And20270404AfterTheLastProcessed20270305() {
        f.today = date(2027, 1, 4)
        val rule = f.recurring.create(expenseEvery(30, date(2027, 1, 4)), f.today).rule
        catchUp(date(2027, 3, 5))
        assertEquals(date(2027, 3, 5), f.recurring.get(rule.id)!!.lastProcessedDue)

        f.recurring.update(rule.id, expenseEvery(10, date(2027, 1, 4)), date(2027, 3, 5))
        catchUp(date(2027, 4, 10))

        assertEquals(
            listOf(date(2027, 3, 15), date(2027, 3, 25), date(2027, 4, 4)),
            f.recordDates().filter { it > date(2027, 3, 5) },
        )
    }

    @Test
    fun aChangeOfNCountsNDaysFromTheLastProcessedDueDateAndNotOnTheGridOfTheStartDate() {
        f.today = date(2027, 1, 4)
        val rule = f.recurring.create(expenseEvery(30, date(2027, 1, 4)), f.today).rule
        catchUp(date(2027, 3, 5))

        f.recurring.update(rule.id, expenseEvery(7, date(2027, 1, 4)), date(2027, 3, 5))
        catchUp(date(2027, 3, 26))

        // The grid of 7 days from the start date 2027/01/04 would give 03/08, 03/15, 03/22.
        assertEquals(
            listOf(date(2027, 3, 12), date(2027, 3, 19), date(2027, 3, 26)),
            f.recordDates().filter { it > date(2027, 3, 5) },
        )
        assertEquals(date(2027, 3, 5), f.recurring.get(rule.id)!!.anchorDate)
    }

    @Test
    fun aChangeOfNOnALaterDaySkipsTheDueDatesOfTheNewCycleThatLieBeforeTodayAndMakesNoBackDatedRecord() {
        f.today = date(2027, 1, 4)
        val rule = f.recurring.create(expenseEvery(30, date(2027, 1, 4)), f.today).rule
        catchUp(date(2027, 3, 5))
        assertEquals(date(2027, 3, 5), f.recurring.get(rule.id)!!.lastProcessedDue)

        // The old cycle gives 2027/04/04 next, which is not before today; the new cycle gives 2027/03/15, which is.
        f.recurring.update(rule.id, expenseEvery(10, date(2027, 1, 4)), date(2027, 3, 20))
        catchUp(date(2027, 3, 20))

        assertEquals(date(2027, 3, 15), f.recurring.get(rule.id)!!.lastProcessedDue)
        assertEquals(listOf(date(2027, 1, 4), date(2027, 2, 3), date(2027, 3, 5)), f.recordDates())
        catchUp(date(2027, 3, 25))
        assertEquals(date(2027, 3, 25), f.recordDates().last())
        assertEquals(4, f.recordDates().size)
    }

    @Test
    fun aChangeOfTheCycleOnALaterDaySkipsTheDueDatesOfTheNewCycleThatLieBeforeToday() {
        f.today = date(2027, 3, 10)
        val rule = f.recurring.create(f.expense(RecurringPeriod.MONTHLY, date(2027, 3, 10)), f.today).rule
        assertEquals(date(2027, 3, 10), f.recurring.get(rule.id)!!.lastProcessedDue)

        // The new weekly cycle gives 2027/03/17 and 2027/03/24 after the last processed 2027/03/10 (Wednesday).
        f.recurring.update(rule.id, f.expense(RecurringPeriod.WEEKLY, date(2027, 3, 10)), date(2027, 3, 20))
        catchUp(date(2027, 3, 20))

        assertEquals(date(2027, 3, 17), f.recurring.get(rule.id)!!.lastProcessedDue)
        assertEquals(listOf(date(2027, 3, 10)), f.recordDates())
        catchUp(date(2027, 3, 24))
        assertEquals(listOf(date(2027, 3, 10), date(2027, 3, 24)), f.recordDates())
    }

    @Test
    fun aDueDateOfTheNewCycleThatFallsOnTodayIsNotSkippedAtTheEdit() {
        f.today = date(2027, 1, 4)
        val rule = f.recurring.create(expenseEvery(30, date(2027, 1, 4)), f.today).rule
        catchUp(date(2027, 3, 5))

        f.recurring.update(rule.id, expenseEvery(10, date(2027, 1, 4)), date(2027, 3, 15))
        catchUp(date(2027, 3, 15))

        assertEquals(date(2027, 3, 15), f.recordDates().last())
    }

    @Test
    fun row4Every10DaysToMonthlyHasTheDueDates20270425And20270525And20270625AfterTheLastProcessed20270325() {
        f.today = date(2027, 3, 5)
        val rule = f.recurring.create(expenseEvery(10, date(2027, 3, 5)), f.today).rule
        catchUp(date(2027, 3, 25))
        assertEquals(date(2027, 3, 25), f.recurring.get(rule.id)!!.lastProcessedDue)

        f.recurring.update(rule.id, f.expense(RecurringPeriod.MONTHLY, date(2027, 3, 5)), date(2027, 3, 25))
        catchUp(date(2027, 7, 10))

        assertEquals(
            listOf(date(2027, 4, 25), date(2027, 5, 25), date(2027, 6, 25)),
            f.recordDates().filter { it > date(2027, 3, 25) },
        )
    }

    @Test
    fun row5DailyToWeeklyHasTheDueDates20270317And20270324And20270331AfterTheLastProcessedWednesday20270310() {
        f.today = date(2027, 3, 8)
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 8)), f.today).rule
        catchUp(date(2027, 3, 10))
        assertEquals(date(2027, 3, 10), f.recurring.get(rule.id)!!.lastProcessedDue)

        f.recurring.update(rule.id, f.expense(RecurringPeriod.WEEKLY, date(2027, 3, 8)), date(2027, 3, 10))
        catchUp(date(2027, 4, 5))

        assertEquals(
            listOf(date(2027, 3, 17), date(2027, 3, 24), date(2027, 3, 31)),
            f.recordDates().filter { it > date(2027, 3, 10) },
        )
    }

    @Test
    fun row6DailyToWeeklyEditedWhilePausedMarks20270311And20270312SkippedAndAfterTheResumeOf20270320GeneratesFrom20270326() {
        f.today = date(2027, 3, 8)
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 8)), f.today).rule
        catchUp(date(2027, 3, 10))
        f.recurring.pause(rule.id)
        assertEquals(date(2027, 3, 10), f.recurring.get(rule.id)!!.lastProcessedDue)

        val edited = f.recurring.update(rule.id, f.expense(RecurringPeriod.WEEKLY, date(2027, 3, 8)), date(2027, 3, 13)).rule

        assertEquals(RecurringState.PAUSED, edited.state)
        assertEquals(date(2027, 3, 12), edited.lastProcessedDue)
        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 19)))
        val resumed = f.recurring.resume(rule.id, date(2027, 3, 20))
        assertEquals(date(2027, 3, 19), resumed.lastProcessedDue)
        assertEquals(CatchUpResult.Done(0), catchUp(date(2027, 3, 25)))
        assertEquals(CatchUpResult.Done(1), catchUp(date(2027, 3, 26)))
        assertEquals(
            listOf(date(2027, 3, 8), date(2027, 3, 9), date(2027, 3, 10), date(2027, 3, 26)),
            f.recordDates(),
        )
    }

    // ---- a change to or from 每 N 天 and a change of N alone ----

    @Test
    fun aRuleOfEveryNDaysThatHasProcessedNothingStartsFromTheStartDateAfterANChange() {
        val rule = f.recurring.create(expenseEvery(30, date(2027, 3, 1)), f.today).rule

        f.recurring.update(rule.id, expenseEvery(10, date(2027, 3, 1)), f.today)
        catchUp(date(2027, 3, 21))

        assertEquals(listOf(date(2027, 3, 1), date(2027, 3, 11), date(2027, 3, 21)), f.recordDates())
    }

    @Test
    fun monthlyToEvery7DaysCountsFromTheLastProcessedDueDate() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.MONTHLY, date(2027, 1, 31)), date(2027, 1, 31)).rule
        catchUp(date(2027, 2, 28))

        f.recurring.update(rule.id, expenseEvery(7, date(2027, 1, 31)), date(2027, 2, 28))
        catchUp(date(2027, 3, 21))

        assertEquals(
            listOf(date(2027, 3, 7), date(2027, 3, 14), date(2027, 3, 21)),
            f.recordDates().filter { it > date(2027, 2, 28) },
        )
    }

    @Test
    fun anEditThatKeepsTheCycleAndNKeepsTheAnchorOfTheDueDates() {
        f.today = date(2027, 1, 4)
        val rule = f.recurring.create(expenseEvery(30, date(2027, 1, 4)), f.today).rule
        catchUp(date(2027, 2, 3))

        val edited = f.recurring.update(rule.id, expenseEvery(30, date(2027, 1, 4)).copy(note = "新備註"), date(2027, 2, 3)).rule

        assertEquals(date(2027, 1, 4), edited.anchorDate)
        catchUp(date(2027, 3, 5))
        assertEquals(listOf(date(2027, 1, 4), date(2027, 2, 3), date(2027, 3, 5)), f.recordDates())
    }

    @Test
    fun aStartDateThatChangesBeforeTheFirstRecordIsTheBaseOfANewN() {
        val rule = f.recurring.create(expenseEvery(30, date(2027, 3, 1)), f.today).rule

        f.recurring.update(rule.id, expenseEvery(10, date(2027, 3, 5)), f.today)
        catchUp(date(2027, 3, 25))

        assertEquals(listOf(date(2027, 3, 5), date(2027, 3, 15), date(2027, 3, 25)), f.recordDates())
    }

    @Test
    fun theRecordsThatExistDoNotChangeWhenNChanges() {
        f.today = date(2027, 1, 4)
        val rule = f.recurring.create(expenseEvery(30, date(2027, 1, 4)), f.today).rule
        catchUp(date(2027, 2, 3))
        val before = f.records()

        f.recurring.update(rule.id, expenseEvery(10, date(2027, 1, 4)).copy(amount = 999), date(2027, 2, 3))

        assertEquals(before, f.records())
        assertEquals(listOf(100L, 100L), f.records().map { it.amount })
    }
}
