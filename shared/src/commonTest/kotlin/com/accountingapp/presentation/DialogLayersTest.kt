package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DialogLayersTest {
    @Test
    fun noDialogIsOpenAtFirstAndThePageIsNotDimmedAndShowsTheSnackbar() {
        assertEquals(emptyList<Int>(), OpenDialogs.NONE.keys)
        assertFalse(pageIsDimmed(OpenDialogs.NONE))
        assertTrue(pageShowsSnackbar(OpenDialogs.NONE))
    }

    @Test
    fun anOpenDialogDimsThePageWithItsOwnWindowBy040() {
        val open = OpenDialogs.NONE.afterOpen(1)

        assertEquals(listOf(1), open.keys)
        assertTrue(pageIsDimmed(open))
        assertEquals(0.4f, dialogWindowDimAmount(open, 1))
    }

    @Test
    fun aDialogWindowDimsAlreadyBeforeItsDialogIsRegisteredSoTheDimHasNoGapAtTheOpen() {
        assertEquals(0.4f, dialogWindowDimAmount(OpenDialogs.NONE, 1))
    }

    @Test
    fun onlyTheWindowOfTheTopDialogDimsSoThePageIsDimmedOnceBy040() {
        val both = OpenDialogs.NONE.afterOpen(1).afterOpen(2)

        assertEquals(0f, dialogWindowDimAmount(both, 1))
        assertEquals(0.4f, dialogWindowDimAmount(both, 2))
        assertEquals(0.4f, dialogWindowDimAmount(both.afterClose(2), 1))
    }

    @Test
    fun theClosingOfTheOnlyDialogEndsTheDimAndGivesTheSnackbarBackToThePage() {
        val open = OpenDialogs.NONE.afterOpen(1).afterClose(1)

        assertEquals(OpenDialogs.NONE, open)
        assertFalse(pageIsDimmed(open))
        assertTrue(pageShowsSnackbar(open))
    }

    @Test
    fun aCloseOfADialogThatIsNotOpenChangesNothing() {
        val open = OpenDialogs.NONE.afterOpen(1)

        assertEquals(open, open.afterClose(7))
        assertEquals(OpenDialogs.NONE, OpenDialogs.NONE.afterClose(1))
    }

    @Test
    fun withoutTheAppRootTheDialogWindowDimsThePageBy040() {
        assertEquals(0.4f, dialogWindowDimAmount(null, 1))
        assertEquals(0.4f, DIALOG_DIM_AMOUNT)
    }

    @Test
    fun whileADialogIsOpenOnlyTheTopDialogShowsTheSnackbarSoItShowsOnceAboveTheDim() {
        val one = OpenDialogs.NONE.afterOpen(1)
        val both = one.afterOpen(2)

        assertFalse(pageShowsSnackbar(one))
        assertTrue(dialogShowsSnackbar(one, 1))
        assertFalse(pageShowsSnackbar(both))
        assertFalse(dialogShowsSnackbar(both, 1))
        assertTrue(dialogShowsSnackbar(both, 2))
        assertFalse(dialogShowsSnackbar(OpenDialogs.NONE, 1))
    }

    @Test
    fun theSnackbarOfADialogIsAtThePlaceOfThePageSnackbarOnTheScreen() {
        // Slot of the page snackbar on the screen: left 42 px, bottom 2148 px; snackbar 129 px high.
        val inWholeScreenWindow = dialogSnackbarPosition(slotLeftOnScreen = 42, slotBottomOnScreen = 2148, windowLeftOnScreen = 0, windowTopOnScreen = 0, snackbarHeight = 129)
        val inLowerWindow = dialogSnackbarPosition(slotLeftOnScreen = 42, slotBottomOnScreen = 2148, windowLeftOnScreen = 10, windowTopOnScreen = 128, snackbarHeight = 129)

        assertEquals(WindowPosition(42, 2019), inWholeScreenWindow)
        assertEquals(WindowPosition(32, 1891), inLowerWindow)
    }
}
