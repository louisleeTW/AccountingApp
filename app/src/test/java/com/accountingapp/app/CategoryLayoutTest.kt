package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The 分類列表 page as a phone draws it (the frames that `CategoryScreen.kt` names, 29:8 to 31:1320): the tabs 支出 and 收入, the button 新增分類, the category cards with
 * their action buttons, and the dialogs 新增分類, 改名 and 停用.
 */
class CategoryLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("分類列表", "支出", "收入", "新增分類", "改名", "停用", "啟用", "啟用中", "已停用") + BOTTOM_BAR

    private fun openList() {
        open()
        tab("分類")
        waitFor("新增分類")
        settle()
    }

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedTypical(it, today) }
        openList()

        val page = check("expense", tight = tight)

        assertOneRow("page action row", page.control("支出").rect, page.control("收入").rect, page.control("新增分類").rect)
        assertOneRow("card actions", page.controlsOf("改名").first().rect, page.controlsOf("停用").first().rect)
        if (designFont) {
            // The sizes that `CategoryScreen` draws at font scale 1.0: the button is 130 x 40, a card is 68 high and the cards are 12 apart.
            assertEquals(130f, page.control("新增分類").rect.width)
            assertEquals(40f, page.control("新增分類").rect.height)
            assertEquals(80f, page.text("交通").laidOut.top - page.text("餐飲").laidOut.top)
        }

        tap("收入")
        settle()
        check("income", tight = tight)
    }

    @Test
    fun withTheLongestNamesANameEndsWithAnEllipsisAndTheActionsStayOnTheCard() {
        seed { seedLongest(it, today) }
        openList()

        // A name takes one line and ends with an ellipsis.
        check("longest", Allowed(ellipsis = setOf(Longest.EXPENSE, Longest.EXPENSE_2)), tight)
    }

    @Test
    fun theAddDialogShowsItsFieldsAndButtonsWhole() {
        seed { seedTypical(it, today) }
        openList()
        tap("新增分類")
        waitFor("請輸入分類名稱")

        val page = check("add dialog", tight = setOf("新增分類", "類型 *", "支出", "收入", "名稱 *", "取消", "儲存"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("儲存").rect)
    }

    @Test
    fun theRenameDialogWithTheLongestNameShowsItsFieldAndButtonsWhole() {
        seed { seedLongest(it, today) }
        openList()
        tap("改名")
        waitFor("取消")

        val page = check("rename dialog", Allowed(ellipsis = setOf(Longest.EXPENSE, Longest.EXPENSE_2)), setOf("改名", "名稱 *", "取消", "儲存"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("儲存").rect)
    }

    @Test
    fun theDisableDialogWithTheLongestNameShowsItsTextAndButtonsWhole() {
        seed { seedLongest(it, today) }
        openList()
        tap("停用")
        waitFor("確認")

        val page = check(
            "disable dialog",
            Allowed(ellipsis = setOf(Longest.EXPENSE, Longest.EXPENSE_2), wraps = setOf("是否確認停用此分類*")),
            setOf("停用", "取消", "確認"),
            top = true,
        )

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("確認").rect)
    }
}
