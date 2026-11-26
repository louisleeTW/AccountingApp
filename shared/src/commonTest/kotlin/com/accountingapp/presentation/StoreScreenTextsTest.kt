package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The texts of the store list screen that depend on data or are drawn from `:shared` (frames 90:2, 90:46, 93:2). */
class StoreScreenTextsTest {
    private fun row(locationText: String = "已設定", distanceText: String? = null, noteText: String = "-") = StoreRow(
        id = "s1",
        number = 1,
        name = "A店",
        locationText = locationText,
        distanceText = distanceText,
        noteText = noteText,
        enabled = true,
        stateText = "啟用中",
        actions = storeActions(true),
    )

    @Test
    fun thePageTitleIsTheNameOfTheStoreList() {
        assertEquals("商店清單", StoreListTexts.TITLE)
    }

    @Test
    fun theCardShowsTheLocationAfterTheWordLocation() {
        assertEquals("位置 已設定", row(locationText = "已設定").summaryLocation)
        assertEquals("位置 -", row(locationText = "-").summaryLocation)
    }

    @Test
    fun theCardShowsTheDistanceAfterTheWordDistanceOnlyInTheDistanceOrder() {
        assertEquals("距離 1.2 km", row(distanceText = "1.2 km").summaryDistance)
        assertEquals("距離 -", row(distanceText = "-").summaryDistance)
        assertNull(row(distanceText = null).summaryDistance)
    }

    @Test
    fun theCardShowsTheNoteAfterTheWordNote() {
        assertEquals("備註 -", row(noteText = "-").summaryNote)
        assertEquals("備註 近公司", row(noteText = "近公司").summaryNote)
    }

    @Test
    fun theNameFieldOfTheDialogIsMarkedAsRequired() {
        assertEquals("名稱 *", StoreFormTexts.NAME_LABEL_REQUIRED)
    }
}
