package com.accountingapp.app.theme

import com.accountingapp.app.FieldKind
import com.accountingapp.app.fieldAlpha
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * C-6 of QA round 4, part C: the opacity of a pick field that loads its options (frames 36:223, 36:229, 49:1447,
 * 49:1454). `PressField` draws `fieldAlpha(kind, enabled)` and `OptionPickerField` names `FieldKind.OptionPick`, so
 * these assertions are the values that the field draws.
 */
class PickFieldAlphaTest {
    @Test
    fun aPickFieldThatCannotBeUsedIsDrawnAtOpacity06OnTheRecordAndRecurringRuleForms() {
        assertEquals(0.6f, fieldAlpha(FieldKind.OptionPick, enabled = false))
    }

    @Test
    fun aPickFieldThatCanBeUsedIsDrawnAtFullOpacity() {
        assertEquals(1f, fieldAlpha(FieldKind.OptionPick, enabled = true))
    }

    @Test
    fun aPlainFieldThatCannotBeUsedIsDrawnAtOpacity05AndAUsableOneAtFullOpacity() {
        assertEquals(0.5f, fieldAlpha(FieldKind.Plain, enabled = false))
        assertEquals(1f, fieldAlpha(FieldKind.Plain, enabled = true))
    }
}
