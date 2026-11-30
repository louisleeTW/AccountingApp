package com.accountingapp.app

import android.app.Application
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.systemToday
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.ReconciliationPageTexts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The end of a catch-up that made records, with the reconciliation page open in the whole app (首頁總覽-首頁.md: 補建 1 筆以上時，列表與
 * 總覽頁面重新載入資料; 每月對帳.md: the user sees the object as not reconciled on the reconciliation page). The run of the catch-up is
 * the coordinator of the app with a body that saves a record in the reconciled month, as the records of a recurring rule do (the tracker
 * of the reconciled months sets the month back to not reconciled), so the outcome goes the way of a real run: root, hold, page.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ReconciliationPageCatchUpTest {
    // A tall phone: the page shows its cards without scrolling, so every text is in the tree.
    private val phone = Phone(360, 2400, 1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = layoutComposeRule()

    private val app: AppContainer by lazy { AppContainer(ApplicationProvider.getApplicationContext<Application>()) }
    private val today = systemToday()
    private val lastMonth = today.yearMonth.previous()
    private val lastMonthText = ReconciliationPageTexts.monthText(lastMonth)
    private lateinit var accountId: String

    private fun seed(block: (AccountingServices) -> Unit) = runBlocking { app.db(block) }

    private val texts: List<String> get() = compose.shownTexts()

    private fun shows(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitForText(text: String) =
        compose.waitUntil(WAIT_MS) { shows(text) }

    private fun controls(label: String) = compose.onAllNodes(hasClickAction() and (hasText(label) or hasContentDescription(label)))

    private fun tap(label: String) {
        controls(label)[0].performClick()
        compose.waitForIdle()
    }

    /** An account of 5,000 that is reconciled for the last month, then the app on the reconciliation page of the last month. */
    private fun openThePageOfAReconciledMonth() {
        seed { s ->
            accountId = s.accounts.create("活存", AccountType.CURRENT, 5_000).id
            s.reconciliation.saveActual(ReconciliationTarget.OfAccount(accountId), lastMonth, 5_000, today)
        }
        compose.setContent { AccountingAppTheme(dark = false) { AppRoot(app) } }
        waitForText("新增紀錄")
        tap("對帳")
        waitForText(lastMonthText)
        waitForText("已對帳")
        compose.waitForIdle()
    }

    /** A catch-up run that saves one record of 300 in the last month (the month of the page) and ends with one generated record. */
    private fun aCatchUpRunThatSavesARecordInTheLastMonth() {
        val started = app.catchUp.start(CoroutineScope(Job() + Dispatchers.Default)) {
            app.db { s ->
                s.transactions.add(
                    TransactionDraft(
                        TransactionType.INCOME, CalendarDate(lastMonth.year, lastMonth.month, 10), 300, accountId,
                        categoryId = s.categories.list(CategoryType.INCOME).first().id,
                    ),
                )
                CatchUpResult.Done(1)
            }
        }
        assertTrue(started, "the run of the catch-up started")
    }

    @Test
    fun theOpenPageShowsTheReconciledObjectAsNotReconciledAfterACatchUpThatMadeARecord() {
        openThePageOfAReconciledMonth()
        assertTrue("已對帳" in texts, "before the catch-up the object is reconciled. Texts: $texts")
        assertEquals(1, controls("取消對帳").fetchSemanticsNodes().size)
        assertFalse("未對帳" in texts)

        aCatchUpRunThatSavesARecordInTheLastMonth()
        waitForText("未對帳")
        compose.waitForIdle()

        assertFalse("已對帳" in texts, "the status tag of the object. Texts: $texts")
        assertTrue("NT$ 5,300" in texts, "the book amount of the record. Texts: $texts")
        assertTrue("-NT$ 300" in texts, "the difference of the record. Texts: $texts")
        assertEquals(0, controls("取消對帳").fetchSemanticsNodes().size, "no undo icon is left")
        assertEquals(1, controls("輸入實際金額").fetchSemanticsNodes().size)
        assertEquals(1, controls("建立調整紀錄").fetchSemanticsNodes().size)
        assertTrue("已補建 1 筆週期紀錄。" in texts, "the message of the catch-up. Texts: $texts")
        assertTrue(lastMonthText in texts, "the page stays on the month that it showed")
    }

    @Test
    fun theCancelDialogHoldsTheReadBackAndThePageReadsWhenTheDialogCloses() {
        openThePageOfAReconciledMonth()
        tap("取消對帳")
        waitForText("確認")

        aCatchUpRunThatSavesARecordInTheLastMonth()
        waitForText("已補建 1 筆週期紀錄。")
        compose.waitForIdle()

        assertTrue(shows("確認"), "the dialog stays open. Texts: $texts")
        assertTrue("已對帳" in texts, "the page behind the dialog keeps its state. Texts: $texts")
        assertFalse("未對帳" in texts)

        tap("取消")
        waitForText("未對帳")
        compose.waitForIdle()

        assertFalse(shows("確認"), "the dialog is closed")
        assertFalse("已對帳" in texts)
        assertTrue("NT$ 5,300" in texts, "the book amount of the record. Texts: $texts")
        assertEquals(1, controls("建立調整紀錄").fetchSemanticsNodes().size)
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
