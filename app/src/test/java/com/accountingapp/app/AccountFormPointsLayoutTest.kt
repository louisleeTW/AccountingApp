package com.accountingapp.app

import com.accountingapp.domain.account.AccountType
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The pages 新增帳戶 and 編輯帳戶 of a points account as a phone draws them (the stage-4 frames of `AccountFormScreen`): the type row with its
 * fourth option 點數, and the fields 點數單位 and 初始點數 with their messages. `AccountFormLayoutTest` checks the form of the other types.
 */
class AccountFormPointsLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("新增帳戶", "編輯帳戶", "返回", "類型 *", "活存", "定存", "隨身現金", "點數", "取消", "儲存")

    /** A message under a field (an error or a hint) may take more than one line. */
    private val messages = setOf("*。")

    private fun openAddPointsForm() {
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
        tap("新增帳戶")
        waitFor("請輸入帳戶名稱")
        tap("點數")
        waitFor("點數單位 *")
        settle()
    }

    @Test
    fun theTypeRowShowsItsFourOptionsWholeAndEachOneTakesTaps() {
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
        tap("新增帳戶")
        waitFor("請輸入帳戶名稱")

        val page = check("type row", Allowed(wraps = messages + setOf("單位 *", "選填*")), tight)

        // Each option shows whole inside the window: the fourth one is not pushed off the row.
        for (option in listOf("活存", "定存", "隨身現金", "點數")) {
            val control = page.control(option)
            assertTrue(control.rect.left >= 0f && control.rect.right <= phone.widthDp, "the option [$option] is inside the window: ${control.rect}")
            assertTrue(!page.text(option).cut, "the label [$option] shows whole")
        }
    }

    @Test
    fun theEmptyFormOfAPointsAccountShowsItsLabelsWholeAndTheButtonsOnOneRow() {
        openAddPointsForm()

        val page = check("add points", Allowed(wraps = messages), tight + setOf("名稱 *", "點數單位 *", "初始點數 *"))

        assertOneRow("button row", page.control("取消").rect, page.control("儲存").rect)
        // A points account has no balance, currency, or minimum balance field.
        assertTrue(page.texts.none { it.text == "初始餘額 *" || it.text == "幣別 *" || it.text == "存款下限" }, "only the fields of a points account show")
    }

    @Test
    fun theFormWithTheLongestNameTheLongestUnitAndTheLargestPointsShowsEveryFieldWhole() {
        openAddPointsForm()
        type("名稱 *", LongestStage4.POINTS)
        type("點數單位 *", LongestStage4.POINTS_UNIT)
        type("初始點數 *", "999999999")

        check("longest points", Allowed(wraps = messages), tight + setOf("名稱 *", "點數單位 *", "初始點數 *"))
    }

    @Test
    fun theMessagesOfWrongValuesShowWhole() {
        openAddPointsForm()
        type("名稱 *", LongestStage4.POINTS + "超過")
        type("點數單位 *", LongestStage4.POINTS_UNIT + "超")
        type("初始點數 *", "1.5")
        // The focus leaves the last field, so its message shows too.
        type("名稱 *", LongestStage4.POINTS + "超過")

        check("wrong values", Allowed(wraps = messages), tight + setOf("名稱 *", "點數單位 *", "初始點數 *"))
    }

    @Test
    fun theEditFormOfTheLongestPointsAccountShowsEveryFieldWhole() {
        seed { it.accounts.create(LongestStage4.POINTS, AccountType.POINTS, 0, pointsUnit = LongestStage4.POINTS_UNIT, initialPoints = LongestStage4.MAX_POINTS) }
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
        tap("編輯")
        waitFor("編輯帳戶")
        waitFor("點數單位 *")
        settle()

        val page = check("edit points", Allowed(wraps = messages), tight + setOf("名稱 *", "點數單位 *", "初始點數 *"))

        assertOneRow("button row", page.control("取消").rect, page.control("儲存").rect)
    }
}
