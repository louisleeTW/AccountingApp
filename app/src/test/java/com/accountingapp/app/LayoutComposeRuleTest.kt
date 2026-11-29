package com.accountingapp.app

import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import kotlin.test.assertSame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.Rule
import kotlin.test.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Compose rule of the layout tests ([layoutComposeRule]) runs the coroutines of a screen as the app does: a screen reads its
 * data off the main thread (`AppContainer.db`, `Dispatchers.IO`) and the code after the read runs on the main thread again. With
 * the default rule the code after the read ran on the IO thread: it wrote the state of the screen there, and a frame of the
 * test clock could then run on that thread (CalledFromWrongThreadException, a failure that came only under host load).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class LayoutComposeRuleTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phones.narrow(1f))

    @get:Rule(order = 1)
    val compose = layoutComposeRule()

    @Test
    fun theCodeAfterAReadOffTheMainThreadRunsOnTheMainThread() {
        val main = Thread.currentThread()
        var after: Thread? = null
        var shown by mutableStateOf("")

        compose.setContent {
            Text(shown)
            LaunchedEffect(Unit) {
                val read = withContext(Dispatchers.IO) { "read ended" }
                after = Thread.currentThread()
                shown = read
            }
        }
        compose.waitUntil(WAIT_MS) { after != null }
        compose.waitForIdle()

        assertSame(main, after, "the code after the read runs on the main thread, not on ${after?.name}")
        compose.onNodeWithText("read ended").assertExists()
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
