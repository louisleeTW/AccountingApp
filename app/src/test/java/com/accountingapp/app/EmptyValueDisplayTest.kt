package com.accountingapp.app

import androidx.compose.ui.text.AnnotatedString
import kotlin.test.Test
import kotlin.test.assertEquals

class EmptyValueDisplayTest {
    @Test
    fun anEmptyValueIsDrawnAsTheDisplayWithTheCursorAtTheStart() {
        val result = EmptyValueDisplay("-").filter(AnnotatedString(""))

        assertEquals("-", result.text.text)
        assertEquals(0, result.offsetMapping.originalToTransformed(0))
        assertEquals(0, result.offsetMapping.transformedToOriginal(1))
    }

    @Test
    fun aTypedValueIsDrawnAsItIsEvenWhenItIsTheDisplayText() {
        val result = EmptyValueDisplay("-").filter(AnnotatedString("-5"))

        assertEquals("-5", result.text.text)
        assertEquals(2, result.offsetMapping.originalToTransformed(2))
    }
}
