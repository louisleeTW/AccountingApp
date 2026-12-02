package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.recurring.RecurringFixture
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import kotlin.test.Test
import kotlin.test.assertEquals

/** The columns 週期 and 備註 of the rule list (週期紀錄-清單.md 資料表格). */
class RecurringListNoteTest {
    private val fx = RecurringFixture()
    private val model = RecurringListModel(fx.recurring, fx.accounts, fx.categories, today = { fx.today })
    private val later = CalendarDate(2027, 3, 1)

    private fun rows(): List<RecurringRowItem> {
        model.open()
        return model.load().rows
    }

    private fun create(draft: RecurringRuleDraft) = fx.recurring.create(draft, fx.today).rule

    // ---- 週期: 每 * 天 ----

    @Test
    fun aRuleOfEvery30DaysShowsEvery30DaysInThePeriodColumn() {
        create(fx.expense(RecurringPeriod.EVERY_N_DAYS, later).copy(intervalDays = 30))

        assertEquals("每 30 天", rows().single().periodText)
    }

    @Test
    fun theNumberOfDaysOfTheRuleIsTheNumberInTheText() {
        create(fx.expense(RecurringPeriod.EVERY_N_DAYS, later).copy(intervalDays = 2))
        create(fx.income(RecurringPeriod.EVERY_N_DAYS, later).copy(intervalDays = 365))

        assertEquals(listOf("每 365 天", "每 2 天"), rows().map { it.periodText })
    }

    @Test
    fun theOtherCyclesStillShowTheirOwnWord() {
        for (period in listOf(RecurringPeriod.DAILY, RecurringPeriod.WEEKLY, RecurringPeriod.MONTHLY, RecurringPeriod.YEARLY)) {
            create(fx.expense(period, later))
        }

        assertEquals(listOf("每年", "每月", "每週", "每日"), rows().map { it.periodText })
    }

    // ---- 備註 ----

    @Test
    fun aRuleWithTheNoteRentShowsTheNoteOnItsRow() {
        create(fx.expense(RecurringPeriod.MONTHLY, later, note = "房租"))

        val row = rows().single()

        assertEquals("房租", row.noteText)
        assertEquals("房租", row.noteTooltip)
    }

    @Test
    fun aRuleWithoutANoteShowsADashAndTheDashIsItsTooltip() {
        create(fx.expense(RecurringPeriod.MONTHLY, later))

        val row = rows().single()

        assertEquals("-", row.noteText)
        assertEquals("-", row.noteTooltip)
    }

    @Test
    fun aNoteOfOnlySpacesCountsAsNoNote() {
        create(fx.expense(RecurringPeriod.MONTHLY, later, note = "   "))

        assertEquals("-", rows().single().noteText)
    }

    @Test
    fun aNoteOfSeveralLinesShowsOnOneLineAndTheTooltipKeepsTheFullNote() {
        val note = "房租\n第二行\r\n第三行"
        create(fx.expense(RecurringPeriod.MONTHLY, later, note = note))

        val row = rows().single()

        assertEquals("房租 第二行 第三行", row.noteText)
        assertEquals(note, row.noteTooltip)
        assertEquals(false, '\n' in row.noteText || '\r' in row.noteText)
    }

    @Test
    fun aLongNoteIsGivenWholeToTheColumnWhichCutsItWithAnEllipsis() {
        val note = "雲".repeat(100)
        create(fx.expense(RecurringPeriod.MONTHLY, later, note = note))

        val row = rows().single()

        assertEquals(note, row.noteText)
        assertEquals(note, row.noteTooltip)
    }

    @Test
    fun theNoteOfEachRuleIsOnItsOwnRowAndTheDescriptionColumnIsNotChanged() {
        create(fx.expense(RecurringPeriod.MONTHLY, later, note = "房租"))
        create(fx.income(RecurringPeriod.MONTHLY, later))

        val rows = rows()

        assertEquals(listOf("-", "房租"), rows.map { it.noteText })
        assertEquals(listOf(listOf("-"), listOf("-")), rows.map { it.reasonLines })
    }
}
