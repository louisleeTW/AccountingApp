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
}
