package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.points.PointsService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The rules that the screen of the points account page takes from `:shared` (帳戶管理-點數帳戶.md, heading 點數帳戶; frames 214:103,
 * 214:236, 214:514, 214:591): the text of the balance card and of a record card, and the page kind of the points account page
 * (where its snackbar stands, and whether a catch-up reads it again).
 */
class PointsPageScreenRulesTest {
    private val today = CalendarDate(2026, 11, 28)
    private val accountStore = InMemoryAccountRepository()
    private val recordStore = InMemoryPointsRecordRepository()
    private val accounts = AccountService(accountStore, recordStore, InMemoryCardRepository())
    private val points = PointsService(recordStore, accountStore)

    @Test
    fun theBalanceCardHasTheLabelCurrentBalance() {
        assertEquals("目前餘額", PointsPageTexts.BALANCE_LABEL)
    }

    @Test
    fun aRecordCardTitleIsTheDateAndTheTypeJoinedByADot() {
        val account = accounts.create("信用卡點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 1000)
        points.add(account.id, PointsRecordType.DECREASE, 300, CalendarDate(2026, 11, 18), "兌換機票折抵")
        val model = PointsAccountPageModel(account.id, points, accounts, { today })
        model.open()

        val row = model.load().rows.single()

        assertEquals("2026/11/18 · 減少", row.titleText)
    }

    @Test
    fun anIncreaseRecordCardTitleNamesTheTypeIncrease() {
        val account = accounts.create("信用卡點數", AccountType.POINTS, 0, pointsUnit = "點")
        points.add(account.id, PointsRecordType.INCREASE, 234, CalendarDate(2026, 11, 20), "活動贈點")
        val model = PointsAccountPageModel(account.id, points, accounts, { today })
        model.open()

        assertEquals("2026/11/20 · 增加", model.load().rows.single().titleText)
    }

    @Test
    fun thePointsAccountPageShowsItsSnackbarAboveTheButtonRowAtTheStandardLook() {
        val placement = snackbarPlacement(PageKind.PointsAccount)

        assertEquals(SnackbarStyle.STANDARD, placement.style)
        assertEquals(96, placement.bottomOffsetDp)
    }

    @Test
    fun aCatchUpThatMadeRecordsReadsThePointsAccountPageAgainWhenNoDialogIsOpen() {
        val outcome = CatchUpOutcome("已補建 3 筆週期紀錄。", isError = false, reload = true)

        val effect = catchUpEffect(PageKind.PointsAccount, dialogOpen = false, outcome = outcome)

        assertTrue(effect.reload)
        assertFalse(effect.reloadWhenDialogCloses)
    }

    @Test
    fun aCatchUpThatMadeRecordsWaitsForTheDialogOfThePointsAccountPage() {
        val outcome = CatchUpOutcome("已補建 3 筆週期紀錄。", isError = false, reload = true)

        val effect = catchUpEffect(PageKind.PointsAccount, dialogOpen = true, outcome = outcome)

        assertFalse(effect.reload)
        assertTrue(effect.reloadWhenDialogCloses)
    }

    @Test
    fun thePointsAccountPageTakesNoKeyboardInsetBecauseItsDialogMovesWithTheKeyboardItself() {
        assertFalse(PageKind.PointsAccount.takesKeyboardInset())
    }
}
