package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The fixed categories of the 分類 page as a phone draws them (stage 4, `CategoryScreen.kt`): 手續費 and 對帳調整 on the tab 支出, 信用卡回饋 and
 * 對帳調整 on the tab 收入. A fixed row shows the tag 固定 and has no button 改名 and no button 停用. `CategoryLayoutTest` checks the other rows.
 */
class CategoryFixedLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("分類列表", "支出", "收入", "新增分類", "改名", "停用", "啟用", "啟用中", "已停用", "固定", "手續費", "對帳調整", "信用卡回饋") + BOTTOM_BAR

    private fun openList() {
        open()
        tab("分類")
        waitFor("新增分類")
        settle()
    }

    /** The fixed rows of the tab that shows: each one has the tag 固定 on the row of its name, inside the window, and no action button on that row. */
    private fun assertFixedRows(page: LayoutAudit, names: List<String>) {
        for (name in names) {
            val text = page.text(name)
            val tag = page.textsOf("固定").firstOrNull { it.ink.top < text.ink.bottom && it.ink.bottom > text.ink.top }
            assertTrue(tag != null, "the row [$name] shows the tag 固定. Texts: ${page.texts.map { it.text }}")
            assertTrue(!tag.cut && tag.lines == 1, "the tag of [$name] shows whole on one line: $tag")
            assertTrue(tag.shown.right <= phone.widthDp, "the tag of [$name] is inside the window: ${tag.shown}")
            val actions = page.controls.filter { it.label in setOf("改名", "停用", "啟用") && it.rect.top < text.ink.bottom && it.rect.bottom > text.ink.top }
            assertEquals(emptyList(), actions.map { it.label }, "the fixed row [$name] has no action button")
        }
    }

    @Test
    fun theFixedExpenseCategoriesShowTheTagWholeAndNoActionButton() {
        seed { seedTypical(it, today) }
        openList()

        val page = check("fixed expense", tight = tight)

        assertFixedRows(page, listOf("手續費", "對帳調整"))
    }

    @Test
    fun theFixedIncomeCategoriesShowTheTagWholeAndNoActionButton() {
        seed { seedTypical(it, today) }
        openList()
        tap("收入")
        waitFor("信用卡回饋")
        settle()

        val page = check("fixed income", tight = tight)

        assertFixedRows(page, listOf("信用卡回饋", "對帳調整"))
    }

    @Test
    fun theFixedCategoriesAboveTheLongestNamesKeepTheirTag() {
        seed { seedLongest(it, today) }
        openList()

        val page = check("fixed with longest", Allowed(ellipsis = setOf(Longest.EXPENSE, Longest.EXPENSE_2)), tight)

        assertFixedRows(page, listOf("手續費", "對帳調整"))
    }
}
