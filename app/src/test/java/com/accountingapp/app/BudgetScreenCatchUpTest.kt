package com.accountingapp.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.systemToday
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A catch-up that generated records while an action of the budget page runs (a tap on a card, a save, 不設限): the page shows the used
 * amounts of the catch-up after the action ends, and the reload is not lost. The catch-up is held on the one lock of the database
 * ([AppContainer.db]), so the action waits behind it, and the reload key changes while the action runs. The record of the catch-up
 * (an expense of 50 on 現金) is written under that lock; only a read after it shows the used amount 150.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class BudgetScreenCatchUpTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phone(360, 1800, 1f))

    @get:Rule(order = 1)
    val compose = layoutComposeRule()

    private val app: AppContainer by lazy { AppContainer(ApplicationProvider.getApplicationContext<Application>()) }
    private val today = systemToday()
    private var reloadKey by mutableIntStateOf(0)
    private lateinit var cashId: String
    private lateinit var foodId: String

    private fun expense(amount: Long) =
        TransactionDraft(TransactionType.EXPENSE, CalendarDate(today.year, today.month, 1), amount, cashId, categoryId = foodId)

    /** 現金 with the budget 5,000 in the month of today and the used amount 100. */
    private fun seed() = runBlocking {
        app.db { s ->
            cashId = s.accounts.create("現金", AccountType.CASH, 0).id
            foodId = s.categories.list(CategoryType.EXPENSE).first { it.name == "餐飲" }.id
            s.budgets.setAmount(BudgetTarget.account(cashId), YearMonth(today.year, today.month), 5_000)
            s.transactions.add(expense(100))
        }
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun cardTexts(name: String): List<String> =
        compose.onAllNodes(hasClickAction() and hasText(name)).fetchSemanticsNodes().firstOrNull()
            ?.config?.get(SemanticsProperties.Text)?.map { it.text }.orEmpty()

    private fun cardOf(name: String, budget: String, used: String, remaining: String) =
        listOf(name, "預算", budget, "已用金額", used, "剩餘金額", remaining)

    private fun waitFor(what: String, condition: () -> Boolean) {
        try {
            compose.waitUntilAfterIdle(WAIT_MS, condition)
        } catch (e: ComposeTimeoutException) {
            val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
                .fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].joinToString("") { p -> p.text } }
            throw AssertionError("not true after $WAIT_MS ms: $what; texts: $texts", e)
        }
    }

    private fun openScreen() {
        seed()
        compose.setContent { AccountingAppTheme(dark = false) { BudgetScreen(app, reloadKey) { _, _ -> } } }
        waitFor("the rows are drawn") { cardTexts("現金") == cardOf("現金", "5,000", "100", "4,900") }
    }

    /** Holds the lock of the database like a running catch-up; [release] writes the record of the catch-up and frees the lock. */
    private inner class HeldCatchUp {
        private val holding = CountDownLatch(1)
        private val release = CountDownLatch(1)
        private val done = thread {
            runBlocking {
                app.db { s ->
                    holding.countDown()
                    release.await(WAIT_MS, TimeUnit.MILLISECONDS)
                    s.transactions.add(expense(50))
                }
            }
        }

        init {
            assertTrue(holding.await(WAIT_MS, TimeUnit.MILLISECONDS), "the catch-up holds the lock")
        }

        fun release() {
            release.countDown()
            done.join(WAIT_MS)
        }
    }

    /** The catch-up ends while the action waits: the reload key changes, then the lock is free. */
    private fun catchUpEndsWhileTheActionRuns(held: HeldCatchUp) {
        compose.waitForIdle()
        reloadKey += 1
        compose.waitForIdle()
        held.release()
    }

    @Test
    fun aReloadAskedWhileTheTapOnACardRunsIsHeldByTheDialogAndReadWhenTheDialogIsCancelled() {
        openScreen()
        val held = HeldCatchUp()

        compose.onAllNodes(hasClickAction() and hasText("現金"))[0].performClick()
        catchUpEndsWhileTheActionRuns(held)
        waitFor("the dialog of 現金 is open") { shows("設定預算") }
        compose.onAllNodes(hasClickAction() and hasText("取消")).onLast().performClick()

        waitFor("the page shows the used amount of the catch-up after the cancel") {
            !shows("設定預算") && cardTexts("現金") == cardOf("現金", "5,000", "150", "4,850")
        }
        assertEquals(cardOf("現金", "5,000", "150", "4,850"), cardTexts("現金"))
    }

    @Test
    fun aReloadAskedWhileTheSaveOfAnAmountRunsShowsTheRecordOfTheCatchUpAfterTheSave() {
        openScreen()
        compose.onAllNodes(hasClickAction() and hasText("現金"))[0].performClick()
        waitFor("the dialog of 現金 is open") { shows("設定預算") }
        compose.onNode(hasSetTextAction()).performTextReplacement("6000")
        val held = HeldCatchUp()

        compose.onAllNodes(hasClickAction() and hasText("儲存")).onLast().performClick()
        catchUpEndsWhileTheActionRuns(held)

        waitFor("the page shows the new budget and the used amount of the catch-up") {
            !shows("設定預算") && cardTexts("現金") == cardOf("現金", "6,000", "150", "5,850")
        }
        assertEquals(cardOf("現金", "6,000", "150", "5,850"), cardTexts("現金"))
    }

    @Test
    fun aReloadAskedWhileTheSaveOfNoLimitRunsShowsTheRecordOfTheCatchUpAfterTheSave() {
        openScreen()
        compose.onAllNodes(hasClickAction() and hasText("現金"))[0].performClick()
        waitFor("the dialog of 現金 is open") { shows("設定預算") }
        val held = HeldCatchUp()

        compose.onAllNodes(hasClickAction() and hasText("不設限")).onLast().performClick()
        catchUpEndsWhileTheActionRuns(held)

        waitFor("the page shows no limit and the used amount of the catch-up") {
            !shows("設定預算") && cardTexts("現金") == cardOf("現金", "不設限", "150", "-")
        }
        assertEquals(cardOf("現金", "不設限", "150", "-"), cardTexts("現金"))
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
