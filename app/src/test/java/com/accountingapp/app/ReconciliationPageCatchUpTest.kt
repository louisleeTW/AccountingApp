package com.accountingapp.app

import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import kotlinx.coroutines.runBlocking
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
class ReconciliationPageCatchUpTest : ReconciliationCatchUpScreenTest() {
    private fun seed(block: (AccountingServices) -> Unit) = runBlocking { app.db(block) }

    private val texts: List<String> get() = compose.shownTexts()

    /** An account of 5,000 that is reconciled for the last month, then the app on the reconciliation page of the last month. */
    private fun openThePageOfAReconciledMonth() {
        seed { s ->
            accountId = s.accounts.create("活存", AccountType.CURRENT, 5_000).id
            s.reconciliation.saveActual(ReconciliationTarget.OfAccount(accountId), lastMonth, 5_000, today)
        }
        openThePage(ready = "已對帳")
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
}
