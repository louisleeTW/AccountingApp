package com.accountingapp.presentation

import com.accountingapp.domain.recurring.CatchUpResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * [running] is true from the start of a run until it ends. [holdsHome] is true only for the run of the app start:
 * the account area of the home page stays Loading until that run ends.
 */
data class CatchUpState(val running: Boolean = false, val holdsHome: Boolean = false)

/**
 * What the screen does when a run ends: show [message] (an error when [isError]) on the page that is open, and reload
 * the list and overview pages when [reload]. Forms and dialogs never reload; they only show the message.
 */
data class CatchUpOutcome(val message: String?, val isError: Boolean, val reload: Boolean)

/**
 * Decides when the catch-up of recurring records runs and what its end shows (首頁總覽-首頁, 補建週期紀錄).
 * A screen never starts a run itself: the container of the app calls [start] at every start of the activity (the first
 * start of the process is the app start, each later one a return to the foreground), and a screen observes [stateFlow]
 * and [outcomes]. Only one run goes on at a time.
 * Call [start] from the main thread. The container of the app holds one instance for the whole process.
 *
 * The run belongs to the process, not to the screen: [start] launches it in a scope that the caller holds for the whole
 * process, so a screen that is destroyed and created again (rotation, system theme change) during the run does not
 * cancel it. A screen only observes: [stateFlow] holds the state that is current at any time, and [outcomes] holds
 * the end of each run until one screen collects it.
 */
class CatchUpCoordinator {
    private val current = MutableStateFlow(CatchUpState())
    private val ended = Channel<CatchUpOutcome>(Channel.UNLIMITED)

    val state: CatchUpState get() = current.value

    /** The current state. A screen that starts during a run reads the state of that run, and the end of the run changes it. */
    val stateFlow: StateFlow<CatchUpState> get() = current

    /**
     * The end of each run that has something to show (a message, or a reload). It is kept until a screen collects it, so
     * a run that ends while no screen exists shows its message on the next one. Collect it from one screen at a time.
     */
    val outcomes: Flow<CatchUpOutcome> = ended.receiveAsFlow()

    private var started = false

    /**
     * Starts one run in [scope] (a scope of the process, never one of a screen) when none goes on, and returns true.
     * False when a run goes on: nothing starts. [run] does the work; its end, or its failure, is published as the
     * state and, when it has something to show, as an outcome.
     */
    fun start(scope: CoroutineScope, run: suspend () -> CatchUpResult): Boolean {
        if (!tryStart()) return false
        var bodyRan = false
        val job = scope.launch {
            bodyRan = true
            val outcome = try {
                finish(run())
            } catch (e: Exception) {
                failed(e)
            }
            if (outcome.message != null || outcome.reload) ended.send(outcome)
        }
        // A scope that is already cancelled never runs the body, so nothing else frees the state. A body that ran
        // frees it itself, and this handler then leaves a later run alone.
        job.invokeOnCompletion { if (!bodyRan) current.value = CatchUpState() }
        return true
    }

    /** True when a run may start. False while another run goes on: a return to the foreground then starts nothing. */
    internal fun tryStart(): Boolean {
        if (state.running) return false
        current.value = CatchUpState(running = true, holdsHome = !started)
        started = true
        return true
    }

    /** The run ended with [result]. */
    internal fun finish(result: CatchUpResult): CatchUpOutcome {
        current.value = CatchUpState()
        return when (result) {
            is CatchUpResult.Done ->
                if (result.generated > 0) CatchUpOutcome(generatedMessage(result.generated), isError = false, reload = true)
                else NOTHING
            CatchUpResult.AlreadyRunning -> NOTHING
            CatchUpResult.Failed -> FAILED
        }
    }

    /**
     * The run broke off with [error] outside the service (for example the database cannot open). A cancellation ends
     * the run and is thrown again: it is no failure. Any other error gives the failure message.
     */
    internal fun failed(error: Exception): CatchUpOutcome {
        current.value = CatchUpState()
        rethrowCancellation(error)
        return FAILED
    }

    companion object {
        const val FAILURE_MESSAGE = "補建週期紀錄失敗，將於下次開啟 App 或回到前景時重試。"

        fun generatedMessage(count: Int) = "已補建 $count 筆週期紀錄。"

        private val NOTHING = CatchUpOutcome(null, isError = false, reload = false)
        private val FAILED = CatchUpOutcome(FAILURE_MESSAGE, isError = true, reload = false)
    }
}
