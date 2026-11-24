package com.accountingapp.presentation

import com.accountingapp.domain.recurring.CatchUpResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The run of the catch-up belongs to the process, not to the screen that asked for it (首頁總覽-首頁, 補建週期紀錄).
 * A screen is an observer: it can be destroyed and created again (rotation, system theme change) while the run goes on.
 * [CoroutineScope] with `Dispatchers.Unconfined` runs each step at once, so a test sets the order of the events.
 */
class CatchUpRunTest {
    private val coordinator = CatchUpCoordinator()
    private val processScope = CoroutineScope(Job() + Dispatchers.Unconfined)

    private class Observer(coordinator: CatchUpCoordinator) {
        val job = Job()
        val states = mutableListOf<CatchUpState>()
        val outcomes = mutableListOf<CatchUpOutcome>()
        private val scope = CoroutineScope(job + Dispatchers.Unconfined)

        init {
            scope.launch { coordinator.stateFlow.collect { states += it } }
            scope.launch { coordinator.outcomes.collect { outcomes += it } }
        }

        /** The screen is destroyed: its effects are cancelled. */
        fun destroy() = job.cancel()
    }

    @Test
    fun aScreenThatIsCreatedAgainDuringTheRunSeesTheEndOfTheRunAndItsMessage() {
        val gate = CompletableDeferred<CatchUpResult>()
        assertTrue(coordinator.start(processScope) { gate.await() })
        val first = Observer(coordinator)
        assertEquals(CatchUpState(running = true, holdsHome = true), first.states.last())
        first.destroy() // rotation: the old screen goes
        val second = Observer(coordinator) // the new screen starts while the run goes on
        assertEquals(CatchUpState(running = true, holdsHome = true), second.states.last())

        gate.complete(CatchUpResult.Done(3))

        assertEquals(CatchUpState(), second.states.last())
        assertEquals(listOf(CatchUpOutcome("已補建 3 筆週期紀錄。", isError = false, reload = true)), second.outcomes)
        assertEquals(1, first.states.size) // the destroyed screen sees nothing more
        assertTrue(first.outcomes.isEmpty())
    }

    @Test
    fun theStartOfTheNewScreenDuringTheRunStartsNoSecondRunAndTheRunStillEnds() {
        val gate = CompletableDeferred<CatchUpResult>()
        var runs = 0
        coordinator.start(processScope) { runs++; gate.await() }
        Observer(coordinator).destroy()

        assertFalse(coordinator.start(processScope) { runs++; CatchUpResult.Done(0) })
        gate.complete(CatchUpResult.Done(0))

        assertEquals(1, runs)
        assertEquals(CatchUpState(), coordinator.state)
    }

    @Test
    fun theMessageOfARunThatEndsBetweenTwoScreensIsShownByTheNextScreen() {
        val gate = CompletableDeferred<CatchUpResult>()
        coordinator.start(processScope) { gate.await() }
        Observer(coordinator).destroy()

        gate.complete(CatchUpResult.Done(2)) // no screen observes now
        val next = Observer(coordinator)

        assertEquals(CatchUpState(), next.states.last())
        assertEquals(listOf(CatchUpOutcome("已補建 2 筆週期紀錄。", isError = false, reload = true)), next.outcomes)
    }

    @Test
    fun aRunThatGeneratedNothingEndsWithTheStateOnlyAndNoMessage() {
        val observer = Observer(coordinator)

        coordinator.start(processScope) { CatchUpResult.Done(0) }

        assertEquals(CatchUpState(), observer.states.last())
        assertTrue(observer.outcomes.isEmpty())
    }

    @Test
    fun aRunThatBreaksOffGivesTheFailureMessageAndTheHomeIsFree() {
        val observer = Observer(coordinator)

        coordinator.start(processScope) { throw IllegalStateException("cannot open the database") }

        assertEquals(CatchUpState(), observer.states.last())
        assertEquals(listOf(CatchUpOutcome(CatchUpCoordinator.FAILURE_MESSAGE, isError = true, reload = false)), observer.outcomes)
    }

    @Test
    fun aRunThatTheProcessScopeCancelsFreesTheHomeAndShowsNoFailure() {
        val observer = Observer(coordinator)
        coordinator.start(processScope) { CompletableDeferred<CatchUpResult>().await() }
        assertEquals(CatchUpState(running = true, holdsHome = true), observer.states.last())

        processScope.coroutineContext[Job]!!.cancel(CancellationException("process scope closed"))

        assertEquals(CatchUpState(), observer.states.last())
        assertTrue(observer.outcomes.isEmpty())
    }

    @Test
    fun aRunThatIsLaunchedInAScopeThatIsAlreadyCancelledFreesTheHomeAndTheNextRunStarts() {
        val observer = Observer(coordinator)
        val deadScope = CoroutineScope(Job().apply { cancel() } + Dispatchers.Unconfined)
        var bodyRuns = 0

        assertTrue(coordinator.start(deadScope) { bodyRuns++; CatchUpResult.Done(1) })

        assertEquals(0, bodyRuns) // the cancelled scope never runs the body
        assertEquals(CatchUpState(), coordinator.state)
        assertEquals(CatchUpState(), observer.states.last())
        assertTrue(observer.outcomes.isEmpty())
        assertTrue(coordinator.start(processScope) { CatchUpResult.Done(1) })
        assertEquals(CatchUpState(), coordinator.state)
        assertEquals(listOf(CatchUpOutcome("已補建 1 筆週期紀錄。", isError = false, reload = true)), observer.outcomes)
    }

    @Test
    fun theSecondRunAfterTheFirstDoesNotHoldTheHomeAndTheAppStartRunIsTheFirstOne() {
        val observer = Observer(coordinator)
        coordinator.start(processScope) { CatchUpResult.Done(0) }
        val gate = CompletableDeferred<CatchUpResult>()

        assertTrue(coordinator.start(processScope) { gate.await() })

        assertEquals(CatchUpState(running = true, holdsHome = false), observer.states.last())
        gate.complete(CatchUpResult.Done(1))
        assertEquals(CatchUpState(), observer.states.last())
    }
}
