package com.accountingapp.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.VisualTransformation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The amount fields of the recurring rule form draw the currency code before the amount (週期紀錄-新增編輯.md 欄位說明; frames 108:2,
 * 109:317, 110:486: `USD 30.00`, `USD 1,000,000,000.00`), and no code for a TWD amount (110:2, 110:311). An empty amount of a foreign
 * account draws the code before the placeholder too (週期紀錄-新增編輯.md 欄位說明: 外幣帳戶時欄位內金額前顯示幣別代碼).
 */
class CurrencyPrefixTransformationTest {
    private val placeholder = "請輸入金額"
    private val placeholderColor = Color(0xFF123456)

    // The choice is the production function of the field; an amount field of the rule form passes the thousands separators.
    private fun drawn(text: String, code: String?) =
        fieldVisualTransformation(null, code, ThousandsSeparatorTransformation, placeholder, placeholderColor).filter(AnnotatedString(text))

    private fun chosen(emptyDisplay: String? = null, code: String? = null, valueTransformation: VisualTransformation? = null) =
        fieldVisualTransformation(emptyDisplay, code, valueTransformation, placeholder, placeholderColor)

    @Test
    fun theFieldDrawsAnEmptyDisplayBeforeAnyOtherChoice() {
        val onlyDisplay = chosen(emptyDisplay = "0")
        val withCode = chosen(emptyDisplay = "0", code = "USD")
        val withAll = chosen(emptyDisplay = "0", code = "USD", valueTransformation = ThousandsSeparatorTransformation)

        assertTrue(onlyDisplay is EmptyValueDisplay)
        assertTrue(withCode is EmptyValueDisplay)
        assertTrue(withAll is EmptyValueDisplay)
        assertEquals("0", withAll.filter(AnnotatedString("")).text.text)
    }

    @Test
    fun theCurrencyCodeComesBeforeTheValueTransformationOfTheField() {
        val withBoth = chosen(code = "USD", valueTransformation = ThousandsSeparatorTransformation)
        val onlyCode = chosen(code = "JPY")

        assertTrue(withBoth is CurrencyPrefixTransformation)
        assertTrue(onlyCode is CurrencyPrefixTransformation)
        assertEquals("USD 請輸入金額", withBoth.filter(AnnotatedString("")).text.text)
        assertEquals("USD 1,234.50", withBoth.filter(AnnotatedString("1234.50")).text.text)
        assertEquals("JPY 請輸入金額", onlyCode.filter(AnnotatedString("")).text.text)
    }

    @Test
    fun aFieldWithOnlyAValueTransformationUsesIt() {
        val transformation = chosen(valueTransformation = ThousandsSeparatorTransformation)

        assertEquals(ThousandsSeparatorTransformation, transformation)
        assertEquals("1,234.50", transformation.filter(AnnotatedString("1234.50")).text.text)
    }

    @Test
    fun aFieldWithNoChoiceDrawsTheTextAsTyped() {
        val transformation = chosen()

        assertEquals(VisualTransformation.None, transformation)
        assertEquals("1234.50", transformation.filter(AnnotatedString("1234.50")).text.text)
        assertEquals("", transformation.filter(AnnotatedString("")).text.text)
    }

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
    fun anEmptyAmountOfAForeignAccountDrawsTheCodeBeforeThePlaceholder() {
        assertEquals("USD 請輸入金額", drawn("", "USD").text.text)
        assertEquals("JPY 請輸入金額", drawn("", "JPY").text.text)
    }

    @Test
    fun theCodeOfAnEmptyAmountKeepsTheValueColourAndThePlaceholderTakesItsOwn() {
        val shown = drawn("", "USD").text

        assertEquals(listOf(AnnotatedString.Range(androidx.compose.ui.text.SpanStyle(color = placeholderColor), 4, shown.length)), shown.spanStyles)
    }

    @Test
    fun theCursorOfAnEmptyAmountStandsAfterTheCodeAndNoDrawnPositionMapsInsideTheTypedText() {
        val mapping = drawn("", "USD").offsetMapping // drawn as USD 請輸入金額

        assertEquals(4, mapping.originalToTransformed(0))
        assertEquals(List(10) { 0 }, (0..9).map { mapping.transformedToOriginal(it) })
    }

    @Test
    fun theFirstDigitReplacesThePlaceholderAndKeepsTheCode() {
        assertEquals("USD 3", drawn("3", "USD").text.text)
        assertEquals(listOf(), drawn("3", "USD").text.spanStyles)
    }

    @Test
    fun anEmptyAmountWithNoCodeDrawsNothingSoThePlaceholderShowsAlone() {
        assertEquals("", drawn("", null).text.text)
        assertEquals(OffsetMapping.Identity, drawn("", null).offsetMapping)
    }

    @Test
    fun theFieldDrawsItsOwnPlaceholderTextOnlyWhileThereIsNoValueNoEmptyDisplayAndNoCode() {
        assertTrue(drawsPlaceholderText(valueIsEmpty = true, emptyDisplay = null, currencyCode = null))
        assertFalse(drawsPlaceholderText(valueIsEmpty = true, emptyDisplay = null, currencyCode = "USD")) // the transformation draws it
        assertFalse(drawsPlaceholderText(valueIsEmpty = true, emptyDisplay = "0", currencyCode = null))
        assertFalse(drawsPlaceholderText(valueIsEmpty = false, emptyDisplay = null, currencyCode = null))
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
