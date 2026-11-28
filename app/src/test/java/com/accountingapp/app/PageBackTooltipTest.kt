package com.accountingapp.app

import com.accountingapp.presentation.StoreListTexts
import kotlin.test.Test
import kotlin.test.assertEquals

/** The tooltip of the `arrow_back` button of a page title row (商店-商店清單.md: 提示（Tooltip）為「返回」). */
class PageBackTooltipTest {
    @Test
    fun theTooltipOfTheBackButtonIsTheSpecWording() {
        assertEquals("返回", PAGE_BACK_TOOLTIP)
    }

    @Test
    fun theTooltipAndTheDescriptionOfTheBackButtonAreOneTextThatTheStoreListPageNames() {
        assertEquals(StoreListTexts.BACK, PAGE_BACK_TOOLTIP)
        assertEquals(PAGE_BACK_TOOLTIP, PAGE_BACK_DESCRIPTION)
    }
}
