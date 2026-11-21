package com.accountingapp.app

import androidx.compose.ui.graphics.Color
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

    @Test
    fun aPlaceholderDisplayIsDrawnInThePlaceholderColourOverItsWholeText() {
        val result = EmptyValueDisplay("請輸入金額", Color.Gray).filter(AnnotatedString(""))

        assertEquals("請輸入金額", result.text.text)
        assertEquals(listOf(Color.Gray), result.text.spanStyles.map { it.item.color })
        assertEquals(0, result.text.spanStyles.single().start)
        assertEquals(5, result.text.spanStyles.single().end)
    }

    @Test
    fun aDisplayWithoutAColourKeepsTheTextColourOfTheField() {
        val result = EmptyValueDisplay("-").filter(AnnotatedString(""))

        assertEquals(emptyList(), result.text.spanStyles)
    }

    @Test
    fun aTypedValueAfterAPlaceholderDisplayIsDrawnWithoutThePlaceholderColour() {
        val result = EmptyValueDisplay("請輸入金額", Color.Gray).filter(AnnotatedString("999999999"))

        assertEquals("999999999", result.text.text)
        assertEquals(emptyList(), result.text.spanStyles)
    }
}
