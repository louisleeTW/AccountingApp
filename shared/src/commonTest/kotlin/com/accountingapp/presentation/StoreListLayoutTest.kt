package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The widths of the page action row of the store list (frames 90:2 and 90:34 at 390 dp, and a narrower phone). */
class StoreListLayoutTest {
    @Test
    fun atTheWidthOfTheFrameTheSortFieldIs220AndTheAddButtonIs130() {
        // 390 dp screen, 16 dp page padding on each side.
        val widths = StoreListLayout.actionRow(availableDp = 358)

        assertEquals(220, widths.sortFieldDp)
        assertEquals(130, widths.addButtonDp)
    }

    @Test
    fun onA360DpPhoneTheAddButtonKeepsItsWidthSoItsLabelStaysOnOneLineAndTheSortFieldTakesWhatIsLeft() {
        // 360 dp screen, 16 dp page padding on each side: 328 dp.
        val widths = StoreListLayout.actionRow(availableDp = 328)

        assertEquals(130, widths.addButtonDp)
        assertEquals(190, widths.sortFieldDp)
    }

    @Test
    fun theTwoWidthsAndTheGapNeverNeedMoreThanTheAvailableWidth() {
        for (available in 200..700) {
            val widths = StoreListLayout.actionRow(available)

            assertTrue(
                widths.sortFieldDp + StoreListLayout.ACTION_GAP_DP + widths.addButtonDp <= available,
                "row too wide at $available dp",
            )
        }
    }

    @Test
    fun aWiderScreenKeepsTheWidthsOfTheFrame() {
        val widths = StoreListLayout.actionRow(availableDp = 700)

        assertEquals(220, widths.sortFieldDp)
        assertEquals(130, widths.addButtonDp)
    }

    @Test
    fun whenEvenTheAddButtonDoesNotFitTheSortFieldIsZeroAndTheAddButtonKeepsItsWidth() {
        val widths = StoreListLayout.actionRow(availableDp = 100)

        assertEquals(0, widths.sortFieldDp)
        assertEquals(130, widths.addButtonDp)
    }
}
