package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DialogButtonLookTest {
    @Test
    fun theButtonsTakeATapAndAreDrawnNormallyWhileNoWriteRuns() {
        val look = dialogButtonLook(writeRuns = false)

        assertEquals(DialogButtonLook.READY, look)
        assertTrue(look.takesTap)
        assertFalse(look.drawnBusy)
    }

    @Test
    fun theButtonsTakeNoTapAndAreDrawnBusyWhileTheWriteRuns() {
        val look = dialogButtonLook(writeRuns = true)

        assertEquals(DialogButtonLook.BUSY, look)
        assertFalse(look.takesTap)
        assertTrue(look.drawnBusy)
    }
}
