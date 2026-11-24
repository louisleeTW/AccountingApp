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

    @Test
    fun aPressedButtonShowsItsPressLayerWhileNoWriteRuns() {
        assertTrue(dialogButtonLook(writeRuns = false).showsPressLayer)
    }

    @Test
    fun whileTheWriteRunsNoPressLayerIsDrawnSoTheFillIsOnlyTheFillOfTheBusyLook() {
        // Frames 24:814, 24:816: 確認 just tapped, the write runs, the fill is the text token at 0.12 with no layer on it.
        assertFalse(dialogButtonLook(writeRuns = true).showsPressLayer)
    }
}
