package com.accountingapp.app

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import com.accountingapp.app.theme.SpinnerKind
import com.accountingapp.app.theme.TEAL_FINANCE_FETCH_RATE_BUTTON_DISABLED_ALPHA
import com.accountingapp.app.theme.TEAL_FINANCE_FETCH_RATE_SPINNER
import kotlin.test.Test
import kotlin.test.assertEquals

/** The values that the foreign currency parts of the record form draw (frames 75:184, 76:276, 80:190, 124:492). */
class RecordFormCurrencyStyleTest {
    private fun drawn(text: String) = ThousandsSeparatorTransformation.filter(AnnotatedString(text))

    @Test
    fun theDateFieldThatIsLockedWhileTheRateLoadsIsDrawnAtOpacity06LikeTheAccountField() {
        assertEquals(0.6f, fieldAlpha(FieldKind.LockedByRequest, enabled = false))
        assertEquals(1f, fieldAlpha(FieldKind.LockedByRequest, enabled = true))
    }

    @Test
    fun theFetchRateButtonThatCannotBePressedIsDrawnAtOpacity038WithTheSpinnerOfBox20() {
        assertEquals(0.38f, TEAL_FINANCE_FETCH_RATE_BUTTON_DISABLED_ALPHA)
        assertEquals(SpinnerKind.K5, TEAL_FINANCE_FETCH_RATE_SPINNER)
        assertEquals(20, TEAL_FINANCE_FETCH_RATE_SPINNER.box.value.toInt())
    }

    @Test
    fun theWholePartOfAnAmountWithDecimalsIsDrawnWithCommasAndTheDecimalsAsTyped() {
        assertEquals("1,234,567.89", drawn("1234567.89").text.text)
        assertEquals("30.00", drawn("30.00").text.text)
        assertEquals("1,000.", drawn("1000.").text.text)
        assertEquals("999,999,999.99", drawn("999999999.99").text.text)
    }

    @Test
    fun aTextWithTwoPointsOrALetterInTheDecimalsIsDrawnAsTyped() {
        assertEquals("1234.5.6", drawn("1234.5.6").text.text)
        assertEquals("1234.5a", drawn("1234.5a").text.text)
        assertEquals(".5", drawn(".5").text.text)
        assertEquals(OffsetMapping.Identity, drawn("1234.5.6").offsetMapping)
    }

    @Test
    fun theCursorOfAnAmountWithDecimalsMapsPastTheCommasInBothDirections() {
        val mapping = drawn("1234.50").offsetMapping // drawn as 1,234.50

        assertEquals(listOf(0, 2, 3, 4, 5, 6, 7, 8), (0..7).map { mapping.originalToTransformed(it) })
        assertEquals(listOf(0, 1, 1, 2, 3, 4, 5, 6, 7), (0..8).map { mapping.transformedToOriginal(it) })
    }
}
