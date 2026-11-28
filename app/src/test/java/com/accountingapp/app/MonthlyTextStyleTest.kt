package com.accountingapp.app

import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.accountingapp.app.theme.TEAL_FINANCE_FULL_LINE_HEIGHT_STYLE
import com.accountingapp.app.theme.TealFinanceTypography
import com.accountingapp.app.theme.exactLineBox
import com.accountingapp.app.theme.tealFinanceColorScheme
import com.accountingapp.app.theme.tealFinanceExtraColors
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The text styles of the month list, from the Figma text layers of frames 102:2 and 102:186 (get_design_context): each text has the
 * size and the weight of its layer, and its line height is the height of its layer box, so a line is as high as in the frame and a
 * wrapped line has the pitch of the frame (the title 玉山銀行活存帳戶 → 美元活存帳戶 is 2 x 19 = 38 high).
 */
class MonthlyTextStyleTest {
    private fun style(role: MonthTextRole) = monthTextStyle(role, TealFinanceTypography)

    private fun assertStyle(role: MonthTextRole, size: Int, weight: FontWeight, line: Int) {
        val style = style(role)
        assertEquals(size.sp, style.fontSize, "size of $role")
        assertEquals(weight, style.fontWeight, "weight of $role")
        assertEquals(line.sp, style.lineHeight, "line height of $role")
        assertEquals(role.lineHeight, style.lineHeight, "the box and the style of $role have one line height")
        assertEquals(line.sp, role.lineHeight, "line height of the role $role")
        assertEquals(TEAL_FINANCE_FULL_LINE_HEIGHT_STYLE, style.lineHeightStyle, "line height style of $role")
        assertEquals(line.dp, role.lineBox, "line box of $role")
    }

    @Test
    fun theTitleOfARecordCardIs16MediumIn19() = assertStyle(MonthTextRole.CardTitle, 16, FontWeight.Medium, 19)

    @Test
    fun aSummaryLineOfARecordCardIs14RegularIn17() = assertStyle(MonthTextRole.Summary, 14, FontWeight.Normal, 17)

    @Test
    fun theFirstAmountLineIs18BoldIn22() = assertStyle(MonthTextRole.AmountFirst, 18, FontWeight.Bold, 22)

    @Test
    fun theTwdValueOfAForeignRecordIs14RegularIn17() = assertStyle(MonthTextRole.AmountSecond, 14, FontWeight.Normal, 17)

    @Test
    fun theAmountInOfATransferIs16MediumIn19() = assertStyle(MonthTextRole.TransferIn, 16, FontWeight.Medium, 19)

    @Test
    fun theTitleOfATableIs16BoldIn19() = assertStyle(MonthTextRole.TableTitle, 16, FontWeight.Bold, 19)

    @Test
    fun theHeaderRowOfATableIs14RegularIn17() = assertStyle(MonthTextRole.TableHeader, 14, FontWeight.Normal, 17)

    @Test
    fun theNoDataTextOfATableHasTheStyleOfTheHeaderRow() = assertStyle(MonthTextRole.TableEmpty, 14, FontWeight.Normal, 17)

    @Test
    fun aCategoryRowOfATableIs16RegularIn19() = assertStyle(MonthTextRole.TableRow, 16, FontWeight.Normal, 19)

    @Test
    fun theSumRowOfATableIs16BoldIn19() = assertStyle(MonthTextRole.TableSum, 16, FontWeight.Bold, 19)

    @Test
    fun theLabelRecordListIs14MediumIn17() = assertStyle(MonthTextRole.Label, 14, FontWeight.Medium, 17)

    @Test
    fun theMonthOfTheSwitcherIs16MediumIn19() = assertStyle(MonthTextRole.Switcher, 16, FontWeight.Medium, 19)

    @Test
    fun theTextsOfARecordCardKeepTheFontFamilyOfTheTheme() {
        for (role in MonthTextRole.entries) {
            assertEquals(TealFinanceTypography.bodyLarge.fontFamily, style(role).fontFamily, "font family of $role")
        }
    }

    // ---- wrapping and the line box ----

    @Test
    fun onlyTheTitleTheSummaryLinesAndTheNoDataTextWrap() {
        val wrapping = MonthTextRole.entries.filter { it.wraps }.toSet()

        assertEquals(setOf(MonthTextRole.CardTitle, MonthTextRole.Summary, MonthTextRole.TableEmpty), wrapping)
    }

    @Test
    fun aWrappingTextHasNoLineLimitAndAOneLineTextHasOneLine() {
        assertEquals(Int.MAX_VALUE, MonthTextRole.CardTitle.maxLines)
        assertEquals(Int.MAX_VALUE, MonthTextRole.Summary.maxLines)
        assertEquals(1, MonthTextRole.AmountFirst.maxLines)
        assertEquals(1, MonthTextRole.TableRow.maxLines)
    }

    @Test
    fun aOneLineTextIsExactlyItsLineBoxAtFontScaleOneAndHigherWithALargerFont() {
        // 1 px per dp, font scale 1.0: the box is the line box of the frame.
        val design = Density(1f, 1f)
        assertEquals(22, design.monthTextOneLineBoxHeightPx(MonthTextRole.AmountFirst))
        assertEquals(17, design.monthTextOneLineBoxHeightPx(MonthTextRole.Label))
        for (role in MonthTextRole.entries.filter { !it.wraps }) {
            assertEquals(with(design) { role.lineBox.roundToPx() }, design.monthTextOneLineBoxHeightPx(role), "box of $role at font scale 1.0")
            // A smaller font does not make the box lower than the line box of the frame.
            assertEquals(with(design) { role.lineBox.roundToPx() }, Density(1f, 0.85f).monthTextOneLineBoxHeightPx(role), "box of $role at font scale 0.85")
            // A larger font: the box is the line height of the style, so the glyphs do not go into the next line.
            val large = Density(1f, 2f)
            assertEquals(with(large) { role.lineHeight.roundToPx() }, large.monthTextOneLineBoxHeightPx(role), "box of $role at font scale 2.0")
            assertTrue(large.monthTextOneLineBoxHeightPx(role) > design.monthTextOneLineBoxHeightPx(role), "box of $role grows with the font")
        }
        // At 3 px per dp and font scale 1.0 the box is the line box in pixels.
        assertEquals(66, Density(3f, 1f).monthTextOneLineBoxHeightPx(MonthTextRole.AmountFirst))
    }

    @Test
    fun theLinesOfAWrappedTextThatAreFartherApartThanTheLineHeightMakeTheBoxHigher() {
        // One line has no distance between baselines.
        assertEquals(0, monthTextLineGrowthPx(lineCount = 1, baselineSpanPx = 0f, lineHeightPx = 19))
        // Three lines at the line height: 2 x 19 between the first and the last baseline, no growth.
        assertEquals(0, monthTextLineGrowthPx(lineCount = 3, baselineSpanPx = 38f, lineHeightPx = 19))
        // Three lines that are 20.3 apart (a CJK font with a large system font): 40.6 - 38 = 2.6, rounded up.
        assertEquals(3, monthTextLineGrowthPx(lineCount = 3, baselineSpanPx = 40.6f, lineHeightPx = 19))
        // Lines that are closer than the line height never make the box lower.
        assertEquals(0, monthTextLineGrowthPx(lineCount = 3, baselineSpanPx = 30f, lineHeightPx = 19))
    }

    @Test
    fun aWrappingTextIsNotTheExactLineBoxAndGrowsByItsLines() {
        for (role in MonthTextRole.entries.filter { it.wraps }) {
            assertNotEquals(Modifier.exactLineBox(role.lineBox), Modifier.monthTextBox(role, MonthLineCount()), "box of $role")
        }
        assertNotEquals(Modifier.exactLineBox(19.dp), Modifier.monthTextBox(MonthTextRole.CardTitle, MonthLineCount()))
    }

    // ---- the colour of a text ----

    @Test
    fun theColourOfATextFollowsItsRoleAndTheTypeOfTheRecord() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)

            assertEquals(scheme.error, monthTextColor(MonthText("x", MonthTextRole.AmountFirst, AmountRole.ByType), TransactionType.EXPENSE, scheme, extra))
            assertEquals(extra.success, monthTextColor(MonthText("x", MonthTextRole.AmountFirst, AmountRole.ByType), TransactionType.INCOME, scheme, extra))
            assertEquals(scheme.onSurface, monthTextColor(MonthText("x", MonthTextRole.AmountFirst, AmountRole.ByType), TransactionType.TRANSFER, scheme, extra))
            assertEquals(scheme.onSurfaceVariant, monthTextColor(MonthText("x", MonthTextRole.Summary, AmountRole.Muted), TransactionType.EXPENSE, scheme, extra))
            assertEquals(scheme.onSurface, monthTextColor(MonthText("x", MonthTextRole.CardTitle, AmountRole.Normal), TransactionType.EXPENSE, scheme, extra))
        }
    }
}
