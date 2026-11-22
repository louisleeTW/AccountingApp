package com.accountingapp.app

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import kotlin.test.Test
import kotlin.test.assertEquals

class ThousandsSeparatorTransformationTest {
    private fun drawn(text: String) = ThousandsSeparatorTransformation.filter(AnnotatedString(text))

    @Test
    fun aWholeNumberIsDrawnWithACommaEveryThreeDigits() {
        assertEquals("1,250", drawn("1250").text.text)
        assertEquals("35,000", drawn("35000").text.text)
        assertEquals("999,999,999", drawn("999999999").text.text)
        assertEquals("500", drawn("500").text.text)
        assertEquals("1,000", drawn("1000").text.text)
    }

    @Test
    fun anEmptyTextAndATextThatIsNotOnlyDigitsAreDrawnAsTyped() {
        assertEquals("", drawn("").text.text)
        assertEquals("1.5", drawn("1.5").text.text)
        assertEquals("-3", drawn("-3").text.text)
        assertEquals("1,5", drawn("1,5").text.text)
        assertEquals(OffsetMapping.Identity, drawn("1.5").offsetMapping)
    }

    @Test
    fun theCursorAtTheEndStaysAtTheEndWhenACommaIsAdded() {
        val mapping = drawn("1250").offsetMapping

        assertEquals(5, mapping.originalToTransformed(4))
        assertEquals(4, mapping.transformedToOriginal(5))
    }

    @Test
    fun aTypedPositionMapsToThePositionAfterTheCommasThatComeBeforeIt() {
        val mapping = drawn("1234567").offsetMapping // drawn as 1,234,567

        assertEquals(listOf(0, 2, 3, 4, 6, 7, 8, 9), (0..7).map { mapping.originalToTransformed(it) })
    }

    @Test
    fun aDrawnPositionMapsBackToTheTypedPosition() {
        val mapping = drawn("1234567").offsetMapping // drawn as 1,234,567

        assertEquals(listOf(0, 1, 1, 2, 3, 4, 4, 5, 6, 7), (0..9).map { mapping.transformedToOriginal(it) })
    }
}
