package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.recurring.RecurringFixture
import com.accountingapp.domain.recurring.RecurringPeriod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the end of a catch-up does on the page that is open (首頁總覽-首頁, 補建週期紀錄). */
class CatchUpEffectTest {
    private val listAndOverviewPages = listOf(
        PageKind.Home, PageKind.AccountList, PageKind.CategoryList, PageKind.MonthList, PageKind.Budget, PageKind.RecurringList,
        PageKind.PointsAccount, PageKind.CardPage,
    )
    private val formPages = listOf(PageKind.AccountForm, PageKind.RecordForm, PageKind.RecurringForm, PageKind.CardForm, PageKind.PaymentForm, PageKind.PaymentEditForm)

    private val generated = CatchUpOutcome("已補建 3 筆週期紀錄。", isError = false, reload = true)
    private val nothing = CatchUpOutcome(null, isError = false, reload = false)
    private val failed = CatchUpOutcome(CatchUpCoordinator.FAILURE_MESSAGE, isError = true, reload = false)

    @Test
    fun everyPageOfTheAppHasAKind() {
        assertEquals(14, PageKind.entries.size)
        assertEquals(listAndOverviewPages.toSet() + formPages.toSet(), PageKind.entries.toSet())
    }

    @Test
    fun oneOrMoreRecordsReloadEveryListAndOverviewPageAndShowTheMessage() {
        listAndOverviewPages.forEach { page ->
            val effect = catchUpEffect(page, dialogOpen = false, outcome = generated)

            assertEquals("已補建 3 筆週期紀錄。", effect.message, "$page message")
            assertFalse(effect.isError, "$page isError")
            assertTrue(effect.reload, "$page reload")
        }
    }

    @Test
    fun oneOrMoreRecordsNeverReloadAFormAndShowTheMessage() {
        formPages.forEach { page ->
            val effect = catchUpEffect(page, dialogOpen = false, outcome = generated)

            assertEquals("已補建 3 筆週期紀錄。", effect.message, "$page message")
            assertFalse(effect.reload, "$page reload")
            assertFalse(effect.reloadWhenDialogCloses, "$page reloadWhenDialogCloses")
        }
    }

    @Test
    fun aFormWithADialogOpenAlsoKeepsItsInputAndShowsTheMessage() {
        formPages.forEach { page ->
            val effect = catchUpEffect(page, dialogOpen = true, outcome = generated)

            assertEquals("已補建 3 筆週期紀錄。", effect.message, "$page message")
            assertFalse(effect.reload, "$page reload")
        }
    }

    @Test
    fun aListPageWithItsDialogOpenGivesTheMessageButNoReloadUntilTheDialogCloses() {
        listAndOverviewPages.forEach { page ->
            val effect = catchUpEffect(page, dialogOpen = true, outcome = generated)

            assertEquals("已補建 3 筆週期紀錄。", effect.message, "$page message")
            assertFalse(effect.reload, "$page reload")
            assertTrue(effect.reloadWhenDialogCloses, "$page reloadWhenDialogCloses")
        }
    }

    @Test
    fun zeroRecordsGiveNoMessageAndNoReloadOnEveryPage() {
        PageKind.entries.forEach { page ->
            listOf(false, true).forEach { dialogOpen ->
                val effect = catchUpEffect(page, dialogOpen, nothing)

                assertNull(effect.message, "$page message")
                assertFalse(effect.reload, "$page reload")
                assertFalse(effect.reloadWhenDialogCloses, "$page reloadWhenDialogCloses")
            }
        }
    }

    @Test
    fun aFailedRunGivesTheErrorMessageAndNoReloadOnEveryPage() {
        PageKind.entries.forEach { page ->
            listOf(false, true).forEach { dialogOpen ->
                val effect = catchUpEffect(page, dialogOpen, failed)

                assertEquals(CatchUpCoordinator.FAILURE_MESSAGE, effect.message, "$page message")
                assertTrue(effect.isError, "$page isError")
                assertFalse(effect.reload, "$page reload")
                assertFalse(effect.reloadWhenDialogCloses, "$page reloadWhenDialogCloses")
            }
        }
    }

    // The hold: a reload that waits for the dialog of the page.

    @Test
    fun theCategoryListAndTheRecurringListLoadAgainWhenTheirDialogClosesAfterACatchUp() {
        listOf(PageKind.CategoryList, PageKind.RecurringList).forEach { page ->
            val hold = CatchUpReloadHold()

            val effect = hold.onOutcome(page, dialogOpen = true, outcome = generated)

            assertFalse(effect.reload, "$page reload while open")
            assertFalse(hold.onDialogChanged(open = true), "$page still open")
            assertTrue(hold.onDialogChanged(open = false), "$page closes")
        }
    }

    @Test
    fun theHeldReloadHappensOnceOnly() {
        val hold = CatchUpReloadHold()
        hold.onOutcome(PageKind.CategoryList, dialogOpen = true, outcome = generated)

        assertTrue(hold.onDialogChanged(open = false))
        assertFalse(hold.onDialogChanged(open = false))
    }

    @Test
    fun aDialogThatClosesWithoutACatchUpBehindItLoadsNothing() {
        val hold = CatchUpReloadHold()

        assertFalse(hold.onDialogChanged(open = false))
    }

    @Test
    fun aCatchUpWithZeroRecordsOrAFailureHoldsNothing() {
        val hold = CatchUpReloadHold()
        hold.onOutcome(PageKind.RecurringList, dialogOpen = true, outcome = nothing)
        hold.onOutcome(PageKind.RecurringList, dialogOpen = true, outcome = failed)

        assertFalse(hold.onDialogChanged(open = false))
    }

    @Test
    fun aCatchUpWithNoDialogOpenReloadsAtOnceAndHoldsNothing() {
        val hold = CatchUpReloadHold()

        val effect = hold.onOutcome(PageKind.CategoryList, dialogOpen = false, outcome = generated)

        assertTrue(effect.reload)
        assertFalse(hold.onDialogChanged(open = false))
    }

    @Test
    fun aFormHoldsNothingForAReloadLater() {
        val hold = CatchUpReloadHold()
        hold.onOutcome(PageKind.RecordForm, dialogOpen = true, outcome = generated)

        assertFalse(hold.onDialogChanged(open = false))
    }

    // The recurring list reads again after a catch-up (the rows show data that the run changed).

    private val fx = RecurringFixture()

    private fun recurringList(): RecurringListModel {
        val model = RecurringListModel(fx.recurring, fx.accounts, fx.categories, today = { fx.today })
        model.open()
        model.load()
        return model
    }

    @Test
    fun theRecurringListReadsAgainAfterACatchUpAndShowsTheNewRows() {
        val model = recurringList()
        assertEquals(0, model.state.rows.size)
        fx.recurring.create(fx.expense(RecurringPeriod.MONTHLY, CalendarDate(2027, 3, 5)), fx.today)

        val loading = model.reloadAfterCatchUp()
        val after = model.load()

        assertTrue(loading != null && model.acceptsTaps)
        assertEquals(1, after.rows.size)
        assertNull(after.emptyText)
    }

    @Test
    fun theRecurringListKeepsItsRowsWhileTheReloadWaits() {
        fx.recurring.create(fx.expense(RecurringPeriod.MONTHLY, CalendarDate(2027, 3, 5)), fx.today)
        val model = recurringList()

        val loading = model.reloadAfterCatchUp()

        assertEquals(1, loading?.rows?.size)
        assertTrue(model.needsLoad)
        assertFalse(model.acceptsTaps)
    }

    @Test
    fun theRecurringListDoesNotReloadWhileItsDeleteDialogIsOpen() {
        val id = fx.recurring.create(fx.expense(RecurringPeriod.MONTHLY, CalendarDate(2027, 3, 5)), fx.today).rule.id
        val model = recurringList()
        model.tapDelete(id)

        assertNull(model.reloadAfterCatchUp())

        assertTrue(model.state.deleteDialog != null)
        assertFalse(model.needsLoad)
    }

    @Test
    fun theRecurringListDoesNotReloadWhileAnActionRunsOrAReadWaits() {
        val id = fx.recurring.create(fx.expense(RecurringPeriod.MONTHLY, CalendarDate(2027, 3, 5)), fx.today).rule.id
        val model = recurringList()
        assertTrue(model.beginAction())
        assertNull(model.reloadAfterCatchUp())
        model.pause(id)
        model.load()

        model.open()
        assertNull(model.reloadAfterCatchUp())
    }

    @Test
    fun theRecurringListLoadsAgainAfterTheDialogClosedWithoutAChangeOfTheRules() {
        val id = fx.recurring.create(fx.expense(RecurringPeriod.MONTHLY, CalendarDate(2027, 3, 5)), fx.today).rule.id
        val model = recurringList()
        model.tapDelete(id)
        assertNull(model.reloadAfterCatchUp())
        model.cancelDelete()

        assertTrue(model.reloadAfterCatchUp() != null)
        assertEquals(1, model.load().rows.size)
    }
}
