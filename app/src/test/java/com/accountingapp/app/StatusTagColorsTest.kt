package com.accountingapp.app

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.accountingapp.app.theme.TealFinanceTypography
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceExtraColors
import kotlin.test.Test
import kotlin.test.assertEquals

/** The colours of a state tag (frame 29:23, 90:49): an enabled state in success with a success outline, any other state muted with a quiet outline. */
class StatusTagColorsTest {
    @Test
    fun anEnabledStateIsDrawnInSuccessWithASuccessOutline() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)

            val colors = statusTagColors(enabled = true, scheme, extra)

            assertEquals(extra.success, colors.text)
            assertEquals(extra.success, colors.outline)
        }
    }

    @Test
    fun aDisabledStateIsDrawnMutedWithTheQuietOutline() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)

            val colors = statusTagColors(enabled = false, scheme, extra)

            assertEquals(scheme.onSurfaceVariant, colors.text)
            assertEquals(scheme.outlineVariant, colors.outline)
        }
    }

    @Test
    fun aTagOfTheMonthListHasItsOutlineInTheColourOfItsText() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)
            val expected = mapOf(
                MonthTagKind.Expense to scheme.error,
                MonthTagKind.Income to extra.success,
                MonthTagKind.Transfer to scheme.primary,
                MonthTagKind.ItemCount to scheme.onSurfaceVariant,
            )

            for ((kind, colour) in expected) {
                val colors = monthTagColors(kind, scheme, extra)
                assertEquals(colour, colors.text, "text of $kind")
                assertEquals(colour, colors.outline, "outline of $kind")
            }
        }
    }

    @Test
    fun theTextOfAnOutlineTagIs12Medium() {
        // Frames 102:2, 102:186: the tag texts are Noto Sans TC Medium 12.
        val style = tealFinanceOutlineTagTextStyle(TealFinanceTypography)

        assertEquals(12.sp, style.fontSize)
        assertEquals(FontWeight.Medium, style.fontWeight)
        assertEquals(TealFinanceTypography.labelMedium, style)
    }
}
