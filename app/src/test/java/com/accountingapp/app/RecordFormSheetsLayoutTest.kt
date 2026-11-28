package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The sheets of the record form as a phone draws them (frame 36:566 of the bottom sheet, and the frames that `RecordItemsAndStore.kt` names): the options of an account and of a
 * category, the date sheet, 選擇商店 with its sort field and the dialog 新增商店, and 從過去品項帶入.
 */
class RecordFormSheetsLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private fun openAddForm() {
        open()
        tap("新增紀錄")
        waitFor("新增收支紀錄")
        waitFor("金額 *")
        settle()
    }

    @Test
    fun theAccountOptionsWithTheLongestNamesShowWhole() {
        seed { seedLongest(it, today) }
        openAddForm()
        tap("帳戶 *")
        waitFor("選擇帳戶")
        settle()

        // An option is the name of an account: the longest name may take a second line.
        check("account options", Allowed(wraps = Longest.ACCOUNT_NAME_STARTS), setOf("選擇帳戶"), top = true)
    }

    @Test
    fun theCategoryOptionsWithTheLongestNamesShowWhole() {
        seed { seedLongest(it, today) }
        openAddForm()
        tap("分類 *")
        waitFor("選擇分類")
        settle()

        check("category options", Allowed(wraps = setOf(Longest.EXPENSE, Longest.EXPENSE_2)), setOf("選擇分類"), top = true)
    }

    @Test
    fun theDateSheetShowsItsButtonsWhole() {
        seed { seedTypical(it, today) }
        openAddForm()
        tap("日期 *")
        waitFor("確認")

        // The calendar is the date picker of Material 3: the test checks the buttons of the app under it.
        val page = audit()
        assertEquals(emptyList(), page.findingsOf(setOf("取消", "確認")), "date sheet on $phone")
        assertOneRow("sheet buttons", page.topControl("取消").rect, page.topControl("確認").rect)
    }

    @Test
    fun theStoreSheetWithTheLongestNamesShowsItsRowsAndButtonsWhole() {
        seed { seedLongest(it, today) }
        openAddForm()
        tap("商店")
        waitFor("選擇商店")
        settle()

        // The name of a store may take a second line.
        val sheet = check("store sheet", Allowed(wraps = setOf(Longest.STORE, Longest.STORE_2)), setOf("選擇商店", "排序", "預設順序", "新增商店", "取消"), top = true)

        assertOneRow("sheet buttons", sheet.topControl("新增商店").rect, sheet.topControl("取消").rect)
    }

    @Test
    fun theAddStoreDialogAboveTheStoreSheetShowsItsFieldsAndButtonsWhole() {
        seed { seedTypical(it, today) }
        openAddForm()
        tap("商店")
        waitFor("選擇商店")
        settle()
        tapTop("新增商店")
        waitFor("請輸入商店名稱")

        val dialog = check("add store dialog", tight = setOf("名稱 *", "位置", "使用目前位置", "備註", "儲存"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", dialog.topControl("取消").rect, dialog.topControl("儲存").rect)
    }

    @Test
    fun theSheetOfThePastItemsWithTheLongestNamesShowsItsRowsAndButtonsWhole() {
        seed { seedLongest(it, today) }
        openAddForm()
        pick("帳戶 *", Longest.ACCOUNT_A)
        pick("商店", Longest.STORE)
        tap("從過去品項帶入")
        waitFor("帶入")
        settle()

        // The name of an item may take more than one line.
        val sheet = check(
            "past items sheet",
            Allowed(wraps = setOf(Longest.ITEM, Longest.ITEM_2, Longest.ACCOUNT_A, Longest.STORE)),
            setOf("從過去品項帶入", "帶入", "取消"),
            top = true,
        )

        assertOneRow("sheet buttons", sheet.topControl("取消").rect, sheet.topControl("帶入").rect)
    }
}
