package com.accountingapp.app.theme

import com.accountingapp.app.fieldAlpha
import com.accountingapp.app.pickFieldAlpha
import kotlin.test.Test
import kotlin.test.assertEquals

/** C-6 of QA round 4, part C: the opacity of a pick field that loads its options (frames 36:223, 36:229, 49:1447, 49:1454). */
class PickFieldAlphaTest {
    @Test
    fun aPickFieldThatCannotBeUsedIsDrawnAtOpacity06OnTheRecordAndRecurringRuleForms() {
        assertEquals(0.6f, pickFieldAlpha(enabled = false))
    }

    @Test
    fun aPickFieldThatCanBeUsedIsDrawnAtFullOpacity() {
        assertEquals(1f, pickFieldAlpha(enabled = true))
    }

    @Test
    fun aFieldThatCannotBeUsedTakesTheDisabledAlphaThatItIsGivenAndAUsableFieldTakesNone() {
        assertEquals(0.5f, fieldAlpha(enabled = false, disabledAlpha = 0.5f))
        assertEquals(1f, fieldAlpha(enabled = true, disabledAlpha = 0.5f))
    }
}
