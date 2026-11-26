package com.accountingapp.app

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The amount fields of the recurring rule form draw the currency code before the amount (週期紀錄-新增編輯.md 欄位說明; frames 108:2,
 * 109:317, 110:486: `USD 30.00`, `USD 1,000,000,000.00`), and no code for a TWD amount or an empty field (110:2, 110:311).
 */
class CurrencyPrefixTransformationTest {
    private fun drawn(text: String, code: String?) = amountTransformation(code).filter(AnnotatedString(text))

    @Test
    fun aForeignAmountIsDrawnWithItsCodeAndSpaceBeforeIt() {
        assertEquals("USD 30.00", drawn("30.00", "USD").text.text)
        assertEquals("USD 30.123", drawn("30.123", "USD").text.text)
        assertEquals("JPY 4,500", drawn("4500", "JPY").text.text)
    }

    @Test
    fun theCodeComesBeforeTheThousandsSeparators() {
        assertEquals("USD 1,000,000,000.00", drawn("1000000000.00", "USD").text.text)
        assertEquals("JPY 999,999,999", drawn("999999999", "JPY").text.text)
    }

    @Test
    fun anAmountWithNoCodeKeepsOnlyTheThousandsSeparators() {
        assertEquals("3,200", drawn("3200", null).text.text)
        assertEquals("1,000,000,000", drawn("1000000000", null).text.text)
        assertEquals("5", drawn("5", null).text.text)
    }

    @Test
    fun anEmptyAmountDrawsNoCodeSoThePlaceholderShowsAlone() {
        assertEquals("", drawn("", "USD").text.text)
        assertEquals(OffsetMapping.Identity, drawn("", "USD").offsetMapping)
    }

    @Test
    fun aTextThatIsNotANumberIsDrawnAsTypedAfterTheCode() {
        assertEquals("USD 1.5.2", drawn("1.5.2", "USD").text.text)
        assertEquals("USD -3", drawn("-3", "USD").text.text)
    }

    @Test
    fun aTypedPositionMapsToThePositionAfterTheCodeAndTheCommas() {
        val mapping = drawn("1234567", "USD").offsetMapping // drawn as USD 1,234,567

        assertEquals(listOf(4, 6, 7, 8, 10, 11, 12, 13), (0..7).map { mapping.originalToTransformed(it) })
    }

    @Test
    fun aDrawnPositionMapsBackToTheTypedPositionAndNeverInsideTheCode() {
        val mapping = drawn("1234567", "USD").offsetMapping // drawn as USD 1,234,567

        assertEquals(listOf(0, 0, 0, 0, 0, 1, 1, 2, 3, 4, 4, 5, 6, 7), (0..13).map { mapping.transformedToOriginal(it) })
    }

    @Test
    fun theCursorAtTheEndOfAShortAmountStaysAtTheEnd() {
        val mapping = drawn("30", "USD").offsetMapping

        assertEquals(6, mapping.originalToTransformed(2))
        assertEquals(2, mapping.transformedToOriginal(6))
    }

    @Test
    fun aDrawnPositionInsideTheCodeMapsToTheStartForAShortAmountAndForANonNumber() {
        val short = drawn("30", "USD").offsetMapping // drawn as USD 30
        val notNumber = drawn("1.5.2", "USD").offsetMapping // drawn as USD 1.5.2

        assertEquals(listOf(0, 0, 0, 0, 0, 1, 2), (0..6).map { short.transformedToOriginal(it) })
        assertEquals(listOf(0, 0, 0, 0, 0, 1, 2), (0..6).map { notNumber.transformedToOriginal(it) })
    }
}
