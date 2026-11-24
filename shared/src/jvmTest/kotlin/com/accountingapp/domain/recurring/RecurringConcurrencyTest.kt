package com.accountingapp.domain.recurring

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A rule write that another thread starts while a catch-up run is writing. The run is held at its first record write
 * for up to [WINDOW_MS] or until the other write ends, whichever comes first. A write that is not serialized with the
 * run ends inside the window; a serialized write waits and ends after the run.
 */
class RecurringConcurrencyTest {
    private val f = RecurringFixture()

    /** Runs [catchUpDay] on one thread and [userWrite] on another thread during its first record write. */
    private fun <T> catchUpWithUserWrite(
        catchUpDay: com.accountingapp.domain.CalendarDate,
        userWrite: () -> T,
    ): Pair<CatchUpResult, T> {
        val entered = CountDownLatch(1)
        val userDone = CountDownLatch(1)
        val first = AtomicBoolean(true)
        f.transactionRepo.onSave = {
            if (first.getAndSet(false)) {
                entered.countDown()
                userDone.await(WINDOW_MS, TimeUnit.MILLISECONDS)
            }
        }
        val pool = Executors.newFixedThreadPool(2)
        try {
            val run = pool.submit<CatchUpResult> { f.recurring.catchUp(catchUpDay) }
            check(entered.await(10, TimeUnit.SECONDS)) { "the catch-up run never wrote a record" }
            val write = pool.submit<T> {
                try {
                    userWrite()
                } finally {
                    userDone.countDown()
                }
            }
            return run.get(30, TimeUnit.SECONDS) to write.get(30, TimeUnit.SECONDS)
        } finally {
            pool.shutdown()
            f.transactionRepo.onSave = {}
        }
    }

    @Test
    fun savingARuleThatStartsTodayDuringACatchUpGivesOneRecordOfTodayInTotal() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today).rule

        val (run, saved) = catchUpWithUserWrite(date(2027, 3, 1)) {
            f.recurring.update(rule.id, f.expense(RecurringPeriod.DAILY, date(2027, 3, 1), amount = 200), date(2027, 3, 1))
        }

        assertEquals(CatchUpResult.Done(1), run)
        assertEquals(0, saved.generated)
        assertEquals(listOf(date(2027, 3, 1)), f.recordDates())
    }

    @Test
    fun aPauseSavedDuringACatchUpStaysPaused() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today).rule

        val (run, _) = catchUpWithUserWrite(date(2027, 3, 3)) { f.recurring.pause(rule.id) }

        assertEquals(CatchUpResult.Done(3), run)
        assertEquals(RecurringState.PAUSED, f.recurring.get(rule.id)!!.state)
        assertEquals(CatchUpResult.Done(0), f.recurring.catchUp(date(2027, 3, 5)))
        assertEquals(3, f.records().size)
    }

    @Test
    fun aRuleDeletedDuringACatchUpStaysDeleted() {
        val rule = f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 1)), f.today).rule

        val (run, _) = catchUpWithUserWrite(date(2027, 3, 3)) { f.recurring.delete(rule.id) }

        assertEquals(CatchUpResult.Done(3), run)
        assertNull(f.recurring.get(rule.id))
        assertEquals(CatchUpResult.Done(0), f.recurring.catchUp(date(2027, 3, 5)))
        assertEquals(3, f.records().size)
    }

    @Test
    fun aSecondCatchUpRequestOnAnotherThreadStartsNoRunAndTheRecordsAndBalanceAreOnceEach() {
        f.today = date(2027, 3, 8)
        f.recurring.create(f.expense(RecurringPeriod.DAILY, date(2027, 3, 8)), f.today)

        val (first, second) = catchUpWithUserWrite(date(2027, 3, 10)) { f.recurring.catchUp(date(2027, 3, 10)) }

        assertEquals(CatchUpResult.Done(2), first)
        assertEquals(CatchUpResult.AlreadyRunning, second)
        assertEquals(listOf(date(2027, 3, 8), date(2027, 3, 9), date(2027, 3, 10)), f.recordDates())
        assertEquals(9_700L, f.balanceOf(f.bank.id))
        assertEquals(CatchUpResult.Done(0), f.recurring.catchUp(date(2027, 3, 10)))
        assertEquals(3, f.records().size)
    }

    private companion object {
        const val WINDOW_MS = 1_000L
    }
}
