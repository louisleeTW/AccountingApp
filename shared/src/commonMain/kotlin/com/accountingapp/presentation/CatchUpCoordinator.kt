package com.accountingapp.presentation

import com.accountingapp.domain.recurring.CatchUpResult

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
 * The screen asks [tryStart] at every start of the activity (the first start of the process is the app start, each later
 * one a return to the foreground) and calls the service only when it returns true, so only one run goes on at a time.
 * Call all functions from the main thread. The container of the app holds one instance for the whole process.
 */
class CatchUpCoordinator {
    var state: CatchUpState = CatchUpState()
        private set

    private var started = false

    /** True when a run may start. False while another run goes on: a return to the foreground then starts nothing. */
    fun tryStart(): Boolean {
        if (state.running) return false
        state = CatchUpState(running = true, holdsHome = !started)
        started = true
        return true
    }

    /** The run ended with [result]. */
    fun finish(result: CatchUpResult): CatchUpOutcome {
        state = CatchUpState()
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
    fun failed(error: Exception): CatchUpOutcome {
        state = CatchUpState()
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
