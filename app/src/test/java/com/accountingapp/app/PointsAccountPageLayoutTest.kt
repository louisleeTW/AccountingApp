package com.accountingapp.app

import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.points.PointsRecordType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.performClick
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The points account page as a phone draws it (frames 214:103 to 215:1786 of `PointsAccountScreens.kt`): the bar with the account
 * name, the balance card, the record cards with their icons, the buttons 增加 and 減少 at the bottom, and the dialogs 增加點數,
 * 編輯減少紀錄, 捨棄變更 and 刪除. The page is opened with a tap on the card of the points account in the account list.
 */
class PointsAccountPageLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("返回", "目前餘額", "增加", "減少", "編輯", "刪除") + BOTTOM_BAR

    private fun seedFrameAccount(s: AccountingServices, name: String = "信用卡點數", note: String = "兌換機票折抵", initial: Long = 0): String {
        val id = s.accounts.create(name, AccountType.POINTS, 0, pointsUnit = "點", initialPoints = initial).id
        s.points.add(id, PointsRecordType.INCREASE, 2_000, CalendarDate(2026, 10, 30), "生日禮")
        s.points.add(id, PointsRecordType.INCREASE, 500, CalendarDate(2026, 11, 10), "活動贈點")
        s.points.add(id, PointsRecordType.DECREASE, 300, CalendarDate(2026, 11, 18), note)
        return id
    }

    private fun openPage(name: String) {
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
        tap(name)
        waitFor("目前餘額")
        settle()
    }

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")

        val page = check("typical", tight = tight + "信用卡點數")

        assertOneRow("page buttons", page.control("增加").rect, page.control("減少").rect)
        assertOneRow("card actions", page.controlsOf("編輯").first().rect, page.controlsOf("刪除").first().rect)
        assertTrue(page.text("兌換機票折抵").laidOut.right <= page.controlsOf("編輯").first().rect.left, "the note ends before the icons")
        if (designFont) {
            // Frame 214:153: the buttons are 40 high.
            assertEquals(40f, page.control("增加").rect.height)
            assertEquals(40f, page.control("減少").rect.height)
        }
    }

    @Test
    fun withTheLongestNameNoteAndLargestPointsTheNameAndTheNoteEndWithAnEllipsisAndTheBalanceShowsWhole() {
        seed { s ->
            val id = seedFrameAccount(s, name = Longest.ACCOUNT_A, note = Longest.NOTE, initial = 999_999_999)
            s.points.add(id, PointsRecordType.INCREASE, 999_999_999, CalendarDate(2026, 11, 20), Longest.NOTE)
        }
        openPage(Longest.ACCOUNT_A)

        val page = check("longest", Allowed(ellipsis = setOf(Longest.ACCOUNT_A, Longest.NOTE)), tight + Longest.ACCOUNT_A)

        // 999,999,999 initial points, 999,999,999 and 2,200 of the records: the balance has ten digits and shows whole.
        if (!largestFont) assertEquals(1, page.text("2,000,002,198 點").lines)
        assertOneRow("card actions", page.controlsOf("編輯").first().rect, page.controlsOf("刪除").first().rect)
    }

    @Test
    fun theAddDialogShowsItsFieldsAndButtonsWhole() {
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")
        tap("增加")
        waitFor("請輸入點數")

        val page = check("add dialog", tight = setOf("增加點數", "點數 *", "日期 *", "備註", "取消", "儲存"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("儲存").rect)
    }

    @Test
    fun theEditDialogWithTheLongestNoteShowsItsFieldsAndButtonsWhole() {
        seed { seedFrameAccount(it, note = Longest.NOTE) }
        openPage("信用卡點數")
        tap("編輯")
        waitFor("編輯減少紀錄")

        val page = check("edit dialog", Allowed(wraps = setOf(Longest.NOTE)), setOf("編輯減少紀錄", "點數 *", "日期 *", "備註", "取消", "儲存"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("儲存").rect)
    }

    @Test
    fun theDiscardDialogShowsItsTextAndButtonsWhole() {
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")
        tap("編輯")
        waitFor("編輯減少紀錄")
        type("點數 *", "301")
        tapTop("取消")
        waitFor("捨棄變更")

        val page = check("discard dialog", Allowed(wraps = setOf("尚有未儲存的變更*")), setOf("捨棄變更", "取消", "確認"), top = true)

        // 取消 is also a button of the record dialog below: the discard dialog is the last window.
        if (!largestFont) assertOneRow("dialog buttons", page.controlsOf("取消").last().rect, page.control("確認").rect)
    }

    @Test
    fun theDeleteDialogShowsItsTextAndButtonsWhole() {
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")
        tap("刪除")
        waitFor("是否確認刪除此筆點數紀錄？刪除後無法復原，點數餘額將重新計算。")

        val page = check("delete dialog", Allowed(wraps = setOf("是否確認刪除此筆點數紀錄*")), setOf("刪除", "取消", "確認"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("確認").rect)
    }

    @Test
    fun anAccountWithoutRecordsShowsTheEmptyCardWhole() {
        seed { it.accounts.create("信用卡點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0) }
        openPage("信用卡點數")

        check("empty", Allowed(wraps = setOf("尚無點數紀錄*")), tight + "信用卡點數")
    }

    @Test
    fun theBackArrowReturnsToTheAccountList() {
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")

        tap("返回")
        waitFor("新增帳戶")
        settle()

        assertEquals(emptyList(), audit().controlsOf("減少"))
        assertTrue(audit().texts.any { it.text == "信用卡點數" }, "the account list shows the card of the points account")
    }

    @Test
    fun theSystemBackKeyReturnsToTheAccountList() {
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")

        val activity = (compose as AndroidComposeTestRule<*, *>).activity
        compose.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("新增帳戶")
        settle()

        assertEquals(emptyList(), audit().controlsOf("減少"))
        assertTrue(audit().texts.any { it.text == "信用卡點數" }, "the account list shows the card of the points account")
    }

    // --- the wiring of each control of the real screen to its handler ---

    private fun shows(text: String): Boolean = audit().texts.any { it.text == text }

    @Test
    fun theButtonsOfThePageOpenTheDialogOfTheirType() {
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")

        tap("減少")
        waitFor("減少點數")
        val afterReduce = shows("增加點數")
        tapTop("取消")
        waitUntilGone("減少點數")
        tap("增加")
        waitFor("增加點數")
        val afterAdd = shows("減少點數")

        assertFalse(afterReduce, "the button 減少 opens the dialog 減少點數 only")
        assertFalse(afterAdd, "the button 增加 opens the dialog 增加點數 only")
    }

    @Test
    fun theSaveButtonSavesThePointsAndTheNoteOfTheFieldsAndTheRowComesBack() {
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")
        tap("增加")
        waitFor("增加點數")
        type("點數 *", "7")
        type("備註", "測試備註")

        tapTop("儲存")
        waitFor("新增成功，點數紀錄已建立。")
        waitFor("2,207 點")
        settle()
        // The list keeps its scroll position: at the largest font the new first row can be above the window.
        if (!largestFont) {
            assertTrue(shows("+7 點"), "the new row shows the points of the field")
            assertTrue(shows("測試備註"), "the new row shows the note of the field")
        }
    }

    @Test
    fun theDateOfTheDatePickerGoesToTheDialog() {
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")
        tap("增加")
        waitFor("增加點數")

        tap("日期 *")
        waitFor("確認")
        // A day of the picker is a button with a text like "Sunday, November 2, 2026". Skip the day that the dialog shows already (today),
        // so that a picker whose date does not reach the dialog changes nothing and the test fails on every day of the month.
        val dayDescription = Regex("[A-Z][a-z]+, [A-Z][a-z]+ (\\d+), \\d{4}")
        val dayCell = SemanticsMatcher("a day button of the date picker other than today") { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                dayDescription.matchEntire(it.text)?.groupValues?.get(1)?.toInt()?.let { day -> day != today.day } == true
            }
        }
        val picked = compose.onAllNodes(dayCell).onFirst()
        val day = picked.fetchSemanticsNode().config[SemanticsProperties.Text].firstNotNullOf { dayDescription.matchEntire(it.text) }.groupValues[1].toInt()
        picked.performClick()
        compose.waitForIdle()
        tapTop("確認")
        waitUntilGone("確認")

        assertTrue(shows("%d/%02d/%02d".format(today.year, today.month, day)), "the date field shows the day that was picked in the picker")
    }

    @Test
    fun theButtonsOfTheDeleteDialogKeepOrDeleteTheRecord() {
        val body = "是否確認刪除此筆點數紀錄？刪除後無法復原，點數餘額將重新計算。"
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")

        tap("刪除")
        waitFor(body)
        tapTop("取消")
        waitUntilGone(body)
        val afterCancel = audit().controlsOf("刪除").size
        tap("刪除")
        waitFor(body)
        tapTop("確認")

        waitFor("刪除成功，點數紀錄已被刪除。")
        waitFor("2,500 點")
        settle()
        assertEquals(3, afterCancel, "取消 keeps the record")
        assertEquals(2, audit().controlsOf("刪除").size, "確認 deletes the record")
    }

    @Test
    fun theButtonsOfTheDiscardDialogKeepTheInputOrDropIt() {
        seed { seedFrameAccount(it) }
        openPage("信用卡點數")
        tap("增加")
        waitFor("增加點數")
        type("點數 *", "5")
        tapTop("取消")
        waitFor("捨棄變更")

        tapTop("取消")
        waitUntilGone("捨棄變更")
        val stayed = shows("增加點數")
        tapTop("取消")
        waitFor("捨棄變更")
        tapTop("確認")
        waitUntilGone("增加點數")

        assertTrue(stayed, "取消 of the discard dialog keeps the record dialog")
        assertFalse(shows("捨棄變更"))
        assertEquals(3, audit().controlsOf("刪除").size, "the input was dropped, nothing was saved")
    }

    @Test
    fun anArchivedAccountShowsNeitherTheButtonsNorTheIcons() {
        seed { s ->
            val id = seedFrameAccount(s)
            s.accounts.archive(id)
        }
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
        compose.onNode(isToggleable()).performClick()
        // The list reads the archived accounts off the main thread: the loading card is not on the screen yet when the click
        // returns, so settle() alone can pass before the card of the archived account is drawn. Wait for the card itself.
        waitFor("信用卡點數")
        settle()
        tap("信用卡點數")
        waitFor("目前餘額")
        settle()

        val page = check("archived", tight = tight + "信用卡點數")

        assertEquals(emptyList(), page.controlsOf("增加") + page.controlsOf("減少") + page.controlsOf("編輯") + page.controlsOf("刪除"))
    }
}
