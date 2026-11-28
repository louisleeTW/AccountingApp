package com.accountingapp.app

import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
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
    fun aOneLineTextIsExactlyItsLineBox() {
        assertEquals(Modifier.exactLineBox(22.dp), Modifier.monthTextBox(MonthTextRole.AmountFirst, MonthLineCount()))
        assertEquals(Modifier.exactLineBox(17.dp), Modifier.monthTextBox(MonthTextRole.Label, MonthLineCount()))
        for (role in MonthTextRole.entries.filter { !it.wraps }) {
            assertEquals(Modifier.exactLineBox(role.lineBox), Modifier.monthTextBox(role, MonthLineCount()), "box of $role")
        }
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
