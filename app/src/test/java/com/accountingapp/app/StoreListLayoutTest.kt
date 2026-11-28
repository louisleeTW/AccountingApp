package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 商店清單 page as a phone draws it (frames 90:34 to 94:1496 of `StoreScreens.kt`): the sort field and the button 新增商店, the store cards with their
 * action buttons, the sort options, and the dialogs 新增商店, 編輯商店 and 停用. `StoreListActionRowLayoutTest` checks the action row
 * alone at more widths.
 */
class StoreListLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("商店清單", "返回", "新增商店", "編輯", "停用", "啟用", "啟用中", "已停用") + BOTTOM_BAR

    private fun openList() {
        open()
        tap("商店")
        waitFor("新增商店")
        settle()
    }

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedTypical(it, today) }
        openList()

        val page = check("typical", tight = tight)

        assertOneRow("page action row", page.text("預設順序").laidOut, page.control("新增商店").rect)
        assertOneRow("card actions", page.controlsOf("編輯").first().rect, page.controlsOf("停用").first().rect)
        assertTrue(page.text("全聯福利中心").laidOut.right <= page.controlsOf("編輯").first().rect.left, "the name ends before the action buttons")
        assertOneRow("tag and location", page.textsOf("啟用中").first().laidOut, page.text("位置 已設定").laidOut)
        if (designFont) {
            // Frames 90:34, 90:46: the button is 130 x 40; a card is 92 high and the cards are 8 apart.
            assertEquals(130f, page.control("新增商店").rect.width)
            assertEquals(40f, page.control("新增商店").rect.height)
            assertEquals(100f, page.text("路易莎咖啡").laidOut.top - page.text("全聯福利中心").laidOut.top)
        }
    }

    @Test
    fun withTheLongestNameAndNoteTheyEndWithAnEllipsisAndTheActionsStayOnTheCard() {
        seed { seedLongest(it, today) }
        openList()

        // The name and the note of a card take one line and end with an ellipsis (open item A4 of stage 3: the whole text shows in the edit dialog).
        val page = check("longest", Allowed(ellipsis = setOf(Longest.STORE, Longest.STORE_2, "備註 *")), tight)

        val name = page.text(Longest.STORE)
        val note = page.textStarting("備註 ")
        assertTrue(name.ellipsis && name.lines == 1, "the longest name takes one line that ends with an ellipsis")
        assertTrue(note.ellipsis && note.lines == 1, "the longest note takes one line that ends with an ellipsis")
        assertOneRow("card actions", page.controlsOf("編輯").first().rect, page.controlsOf("停用").first().rect)
        assertTrue(name.laidOut.right <= page.controlsOf("編輯").first().rect.left, "the name ends before the action buttons")
    }

    @Test
    fun theSortOptionsShowWhole() {
        seed { seedTypical(it, today) }
        openList()
        tap("排序")
        compose.waitForIdle()

        check("sort options", tight = setOf("預設順序", "距離由近到遠"), top = true)
    }

    @Test
    fun theAddDialogShowsItsFieldsAndButtonsWhole() {
        seed { seedTypical(it, today) }
        openList()
        tap("新增商店")
        waitFor("請輸入商店名稱")

        val page = check("add dialog", tight = setOf("新增商店", "名稱 *", "位置", "使用目前位置", "備註", "取消", "儲存"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("儲存").rect)
    }

    @Test
    fun theEditDialogOfAStoreWithALocationShowsBothLocationButtonsWithTheirLabelsOnOneLine() {
        seed { seedLongest(it, today) }
        openList()
        tap("編輯")
        waitFor("清除位置")

        val page = check(
            "edit dialog",
            Allowed(ellipsis = setOf(Longest.STORE, Longest.STORE_2, "備註 *")),
            setOf("編輯商店", "名稱 *", "位置", "使用目前位置", "清除位置", "備註", "取消", "儲存"),
            top = true,
        )

        // The two buttons leave 8 of the dialog width at font scale 1.0: they are on one row there, and 清除位置 is on a second row
        // with a larger font. The label of each button takes one line with every font (the check above).
        if (designFont) assertOneRow("location buttons", page.control("使用目前位置").rect, page.control("清除位置").rect)
        assertEquals(1, page.text("清除位置").lines)
        assertEquals(1, page.text("使用目前位置").lines)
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
            Allowed(ellipsis = setOf(Longest.STORE, Longest.STORE_2, "備註 *"), wraps = setOf("是否確認停用*")),
            setOf("停用", "取消", "確認"),
            top = true,
        )

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("確認").rect)
    }
}
