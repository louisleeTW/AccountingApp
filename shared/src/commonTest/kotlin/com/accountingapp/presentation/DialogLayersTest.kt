package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DialogLayersTest {
    @Test
    fun noDialogIsOpenAtFirstAndThePageIsNotDimmed() {
        assertEquals(0, NO_DIALOG_OPEN)
        assertFalse(pageIsDimmed(NO_DIALOG_OPEN))
    }

    @Test
    fun anOpenDialogDimsThePage() {
        val count = dialogCountAfterOpen(NO_DIALOG_OPEN)

        assertEquals(1, count)
        assertTrue(pageIsDimmed(count))
    }

    @Test
    fun theClosingOfTheOnlyDialogEndsTheDim() {
        val count = dialogCountAfterClose(dialogCountAfterOpen(NO_DIALOG_OPEN))

        assertEquals(0, count)
        assertFalse(pageIsDimmed(count))
    }

    @Test
    fun theDimStaysWhileOneOfTwoDialogsIsStillOpen() {
        val both = dialogCountAfterOpen(dialogCountAfterOpen(NO_DIALOG_OPEN))
        val one = dialogCountAfterClose(both)

        assertEquals(2, both)
        assertTrue(pageIsDimmed(one))
        assertFalse(pageIsDimmed(dialogCountAfterClose(one)))
    }

    @Test
    fun aCloseWithoutAnOpenDialogNeverGoesBelowZero() {
        assertEquals(0, dialogCountAfterClose(NO_DIALOG_OPEN))
    }

    @Test
    fun thePageIsDimmedByFortyPercentWhileOneOrTwoDialogsAreOpenAndNotWhenNoneIs() {
        assertEquals(0.4f, DIALOG_DIM_AMOUNT)
        assertEquals(0f, pageDimAmount(NO_DIALOG_OPEN))
        assertEquals(0.4f, pageDimAmount(1))
        assertEquals(0.4f, pageDimAmount(2))
    }

    @Test
    fun theDialogWindowDimsNothingWhenThePageDrawsTheDimSoTheSnackbarIsNotDimmed() {
        assertEquals(0f, dialogWindowDimAmount(pageDrawsTheDim = true))
    }

    @Test
    fun theDialogWindowDimsThePageByFortyPercentWhenNoPageDrawsTheDim() {
        assertEquals(0.4f, dialogWindowDimAmount(pageDrawsTheDim = false))
    }
}
