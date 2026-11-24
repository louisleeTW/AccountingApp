package com.accountingapp.presentation

/**
 * Lets one user confirmation start one action. A screen asks [tryStart] on every tap and does nothing when it returns false.
 *
 * The gate is closed while the action runs, and after it ended until the screen shows the new state (dialog gone, list reloaded):
 * a tap in that gap still lands on the old button, and a second action would report a wrong failure.
 * A failed save that the user can try again ([ActionOutcome.Failure.retryable]) opens the gate at once; the dialog is still open.
 * Call all functions from one thread (the main thread of the screen).
 */
class ActionGate {
    private enum class Phase { IDLE, RUNNING, SETTLING }

    private var phase = Phase.IDLE

    /** True when the action may start; the gate is then closed until [finish] and [screenShowsNewState]. */
    fun tryStart(): Boolean {
        if (phase != Phase.IDLE) return false
        phase = Phase.RUNNING
        return true
    }

    /** The action ended with [outcome]. */
    fun finish(outcome: ActionOutcome) {
        phase = if (outcome is ActionOutcome.Failure && outcome.retryable) Phase.IDLE else Phase.SETTLING
    }

    /** The screen drew the state after the action. It does nothing while an action runs. */
    fun screenShowsNewState() {
        if (phase == Phase.SETTLING) phase = Phase.IDLE
    }
}
