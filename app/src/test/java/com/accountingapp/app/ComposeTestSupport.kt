package com.accountingapp.app

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

/** A composition with no output: the tests of the redraw read the Compose state of a screen in it and count what it draws. */
private object NoApplier : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
}

/**
 * Runs [body] with a composition that runs [draw] on every composition, through the Compose runtime and its recomposer. The
 * `nextFrame` function that [body] gets sends the snapshot changes to the recomposer and runs one frame, so a change of a
 * Compose state that [draw] read draws again (a change that left the value equal draws nothing).
 */
internal fun withComposition(draw: @Composable () -> Unit, body: suspend (nextFrame: suspend () -> Unit) -> Unit) = runBlocking {
    val clock = BroadcastFrameClock()
    val job = Job()
    val recomposer = Recomposer(coroutineContext + clock + job)
    val running = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
    yield()
    val composition = Composition(NoApplier, recomposer)
    composition.setContent { draw() }
    var time = 0L
    val nextFrame: suspend () -> Unit = {
        Snapshot.sendApplyNotifications()
        yield()
        clock.sendFrame(time++)
        yield()
    }
    nextFrame()
    body(nextFrame)
    composition.dispose()
    recomposer.cancel()
    running.cancelAndJoin()
    job.cancel()
}
