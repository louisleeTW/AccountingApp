package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SaveButtonLookTest {
    @Test
    fun saveIsOnWhenTheFormCanBeSavedAndNoSaveRuns() {
        val look = saveButtonLook(canSave = true, saving = false)

        assertEquals(SaveButtonLook.ENABLED, look)
        assertTrue(look.takesTap)
        assertFalse(look.drawnDisabled)
    }

    @Test
    fun saveIsDrawnDisabledAndTakesNoTapWhenTheFormCannotBeSaved() {
        val look = saveButtonLook(canSave = false, saving = false)

        assertEquals(SaveButtonLook.DISABLED, look)
        assertFalse(look.takesTap)
        assertTrue(look.drawnDisabled)
    }

    @Test
    fun saveKeepsItsNormalColoursButTakesNoTapWhileASaveRuns() {
        for (canSave in listOf(true, false)) {
            val look = saveButtonLook(canSave = canSave, saving = true)

            assertEquals(SaveButtonLook.SAVING, look)
            assertFalse(look.takesTap)
            assertFalse(look.drawnDisabled)
        }
    }
}
