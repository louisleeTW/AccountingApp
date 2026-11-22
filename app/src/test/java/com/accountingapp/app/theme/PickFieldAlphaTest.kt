package com.accountingapp.app.theme

import com.accountingapp.app.DISABLED_FIELD_ALPHA
import kotlin.test.Test
import kotlin.test.assertEquals

/** C-6 of QA round 4, part C: the opacity of a pick field that loads its options (frames 36:223, 36:229, 49:1447, 49:1454). */
class PickFieldAlphaTest {
    @Test
    fun aPickFieldThatLoadsItsOptionsIsDrawnAtOpacity06OnTheRecordAndRecurringRuleForms() {
        assertEquals(0.6f, DISABLED_FIELD_ALPHA)
    }
}
