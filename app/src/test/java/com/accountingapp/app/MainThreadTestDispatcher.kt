// TestDispatcher has an internal constructor; the Compose rule takes only a TestDispatcher as the dispatcher of its coroutines.
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.accountingapp.app

import android.os.Handler
import android.os.Looper
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestDispatcher

/**
 * The dispatcher of the Compose rule of the layout tests ([layoutComposeRule]): it runs every coroutine of a screen on the main thread,
 * as the main dispatcher of the app does. A coroutine that resumes on the main thread runs at once (as on the unconfined dispatcher of
 * the default rule; a resume inside a running one waits until that one suspends, so the stack does not grow). A coroutine that resumes
 * on another thread, for example after a read on the IO dispatcher (`AppContainer.db`), is posted to the main thread: the code after
 * the read, and each frame of the test clock that it starts, run there. A delay waits for the test clock of [scheduler].
 *
 * The dispatcher always says that a dispatch is needed: the Compose rule asks this once, on the main thread, when a coroutine starts,
 * and keeps the answer for every later resume of it.
 */
class MainThreadTestDispatcher(override val scheduler: TestCoroutineScheduler) : TestDispatcher() {
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Runnable>()
    private var running = false

    override fun isDispatchNeeded(context: CoroutineContext): Boolean = true

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        if (!Looper.getMainLooper().isCurrentThread) {
            main.post { dispatch(context, block) }
            return
        }
        queue.addLast(block)
        if (running) return
        running = true
        try {
            while (true) queue.removeFirstOrNull()?.run() ?: break
        } finally {
            running = false
        }
    }

    override fun toString(): String = "MainThreadTestDispatcher"
}
