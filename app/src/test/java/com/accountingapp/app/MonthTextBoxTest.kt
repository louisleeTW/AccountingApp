package com.accountingapp.app

import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_RECORD_GAP
import com.accountingapp.app.theme.TEAL_FINANCE_MONTH_RECORD_PADDING_VERTICAL
import com.accountingapp.app.theme.tealFinanceCategoryTagHeight
import com.accountingapp.app.theme.tealFinanceMonthRecordCardHeight
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The box of a wrapping text of the month list (QA round 2: NORMAL-005, NORMAL-006, NORMAL-016). On the device a line with CJK
 * glyphs is as high as its font (title 62 px, store and note line 53 px) and not as high as its line box (50 px, 45 px): the
 * first and the last line of a paragraph never get shorter than the font line, only the lines between them take the line
 * height. So the card takes the box from the number of lines, not from the height of the text.
 * The numbers are the pixels of the QA device (420 dpi, font scale 1.0): the line box of a title is 19 dp = 50 px.
 */
class MonthTextBoxTest {
    @Test
    fun aOneLineTextWithCjkGlyphsIsExactlyItsLineBoxAndNotAsHighAsItsFont() {
        // Arrange: the title of an expense card, 19 dp line box = 50 px, the font line is 62 px.
        // Act
        val height = monthTextBoxHeightPx(lineCount = 1, lineBoxPx = 50, lineHeightPx = 50)

        // Assert
        assertEquals(50, height)
    }

    @Test
    fun aSummaryLineOfACardIs45PixelsAndNotThe53PixelsOfItsFont() {
        assertEquals(45, monthTextBoxHeightPx(lineCount = 1, lineBoxPx = 45, lineHeightPx = 45))
    }

    @Test
    fun aWrappedTextHasOneLineHeightForEachLine() {
        assertEquals(100, monthTextBoxHeightPx(lineCount = 2, lineBoxPx = 50, lineHeightPx = 50))
        assertEquals(150, monthTextBoxHeightPx(lineCount = 3, lineBoxPx = 50, lineHeightPx = 50))
    }

    @Test
    fun atALargerFontScaleTheBoxGrowsWithTheLineHeightOfTheText() {
        // Arrange: font scale 1.3, the line height 19 sp is 65 px, the line box 19 dp stays 50 px.
        // Act and assert
        assertEquals(65, monthTextBoxHeightPx(lineCount = 1, lineBoxPx = 50, lineHeightPx = 65))
        assertEquals(130, monthTextBoxHeightPx(lineCount = 2, lineBoxPx = 50, lineHeightPx = 65))
    }

    @Test
    fun theBoxIsNeverLowerThanTheLineBoxOfTheFrame() {
        // A small font scale (0.85) makes the line height 43 px; the frame line box is 50 px.
        assertEquals(50, monthTextBoxHeightPx(lineCount = 1, lineBoxPx = 50, lineHeightPx = 43))
    }

    @Test
    fun aTextWithoutAReportedLineCountHasOneLine() {
        // The line height is above the line box, so one line (the guard) and zero lines (the line box floor) give different boxes.
        assertEquals(65, monthTextBoxHeightPx(lineCount = 0, lineBoxPx = 50, lineHeightPx = 65))
    }

    @Test
    fun theTextIsCentredInItsBoxAndATallerTextMovesUp() {
        // The text of 62 px in a box of 50 px: 6 px above the box top and 6 px under the box bottom.
        assertEquals(-6, monthTextTopPx(boxHeightPx = 50, textHeightPx = 62))
        assertEquals(0, monthTextTopPx(boxHeightPx = 50, textHeightPx = 50))
        assertEquals(3, monthTextTopPx(boxHeightPx = 50, textHeightPx = 44))
    }

    @Test
    fun aTextInAParentWithABoundedHeightIsNotHigherThanTheParentAllows() {
        // Two lines are 100 px, the parent allows 40 px.
        assertEquals(40, monthTextBoxHeightPx(lineCount = 2, lineBoxPx = 50, lineHeightPx = 50, minHeightPx = 0, maxHeightPx = 40))
        // The parent allows more than the text needs: the box stays the height of the text.
        assertEquals(100, monthTextBoxHeightPx(lineCount = 2, lineBoxPx = 50, lineHeightPx = 50, minHeightPx = 0, maxHeightPx = 300))
    }

    @Test
    fun aTextInAParentWithAMinimumHeightIsAtLeastThatHigh() {
        assertEquals(60, monthTextBoxHeightPx(lineCount = 1, lineBoxPx = 50, lineHeightPx = 50, minHeightPx = 60, maxHeightPx = 60))
        // A minimum above the maximum (a parent that cannot be satisfied): the minimum wins and nothing throws.
        assertEquals(60, monthTextBoxHeightPx(lineCount = 1, lineBoxPx = 50, lineHeightPx = 50, minHeightPx = 60, maxHeightPx = 40))
    }

    @Test
    fun theTextCanBeMeasuredWithAnyHeightUpToTheMaximumOfTheParent() {
        // Arrange
        val parent = Constraints(minWidth = 5, maxWidth = 200, minHeight = 60, maxHeight = 100)

        // Act
        val child = monthTextChildConstraints(parent)

        // Assert: only the minimum height is dropped, the box (not the text) takes it.
        assertEquals(Constraints(minWidth = 5, maxWidth = 200, minHeight = 0, maxHeight = 100), child)
    }

    @Test
    fun theLineHeightInPixelsIsRoundedUpAtAFractionalDensity() {
        // 17 sp at 2.6 px per dp is 44.2 px: a line that is 44 px high would cut the glyphs, so it is 45 px.
        val density = Density(2.6f, 1f)
        assertEquals(45, density.monthTextLineHeightPx(MonthTextRole.Summary))
        assertEquals(ceil(with(density) { MonthTextRole.Summary.lineBox.toPx() }).toInt(), density.monthTextLineHeightPx(MonthTextRole.Summary))
        // 19 sp at 2.625 px per dp is 49.875 px.
        assertEquals(50, Density(2.625f, 1f).monthTextLineHeightPx(MonthTextRole.CardTitle))
    }

    @Test
    fun aLineHeightOfWholePixelsIsNotRoundedUpFurther() {
        // 17 sp and 19 sp at 3 px per dp are 51 px and 57 px, at 2 px per dp 34 px and 38 px: no fraction, so no rounding up.
        for ((px, summary, title) in listOf(Triple(3f, 51, 57), Triple(2f, 34, 38))) {
            val density = Density(px, 1f)
            assertEquals(summary, density.monthTextLineHeightPx(MonthTextRole.Summary), "summary at $px")
            assertEquals(title, density.monthTextLineHeightPx(MonthTextRole.CardTitle), "title at $px")
        }
    }

    /** A box of [role] at [density] px per dp and [fontScale]: [oneLine] px for one line, [twoLines] px for two lines. */
    private data class RoleBox(val density: Float, val fontScale: Float, val role: MonthTextRole, val oneLine: Int, val twoLines: Int)

    @Test
    fun theBoxOfARoleAtAWholePixelDensityIsTheExactLineBoxAndLineHeight() {
        // Arrange: at 3 px per dp the line box of a summary is 51 px and of a title 57 px, at 2 px per dp 34 px and 38 px. At font
        // scale 1.0 the line height is the same number of pixels; at 0.85 it is lower (43.35 px -> 44 px, 48.45 px -> 49 px,
        // 28.9 px -> 29 px, 32.3 px -> 33 px), so one line is the line box of the frame and two lines are two line heights.
        val cases = listOf(
            RoleBox(3f, 1f, MonthTextRole.Summary, 51, 102),
            RoleBox(3f, 1f, MonthTextRole.CardTitle, 57, 114),
            RoleBox(2f, 1f, MonthTextRole.Summary, 34, 68),
            RoleBox(2f, 1f, MonthTextRole.CardTitle, 38, 76),
            RoleBox(3f, 0.85f, MonthTextRole.Summary, 51, 88),
            RoleBox(3f, 0.85f, MonthTextRole.CardTitle, 57, 98),
            RoleBox(2f, 0.85f, MonthTextRole.Summary, 34, 58),
            RoleBox(2f, 0.85f, MonthTextRole.CardTitle, 38, 66),
        )
        for (case in cases) {
            val density = Density(case.density, case.fontScale)

            // Act
            val oneLine = density.monthTextRoleBoxHeightPx(case.role, lineCount = 1, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE)
            val twoLines = density.monthTextRoleBoxHeightPx(case.role, lineCount = 2, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE)

            // Assert
            assertEquals(case.oneLine, oneLine, "one line of $case")
            assertEquals(case.twoLines, twoLines, "two lines of $case")
        }
    }

    @Test
    fun theBoxOfARoleAtAFractionalDensityTakesTheRoundedUpLineHeightAndTheNearestLineBox() {
        // Arrange: at 2.6 px per dp, 17 dp and 19 dp are 44.2 px and 49.4 px. The line box rounds to the nearest pixel (44 px,
        // 49 px) and the line height rounds up (45 px, 50 px), so one line is the line height and two lines are two line heights.
        val density = Density(2.6f, 1f)

        // Act and assert
        assertEquals(45, density.monthTextRoleBoxHeightPx(MonthTextRole.Summary, lineCount = 1, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE))
        assertEquals(90, density.monthTextRoleBoxHeightPx(MonthTextRole.Summary, lineCount = 2, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE))
        assertEquals(50, density.monthTextRoleBoxHeightPx(MonthTextRole.CardTitle, lineCount = 1, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE))
        assertEquals(100, density.monthTextRoleBoxHeightPx(MonthTextRole.CardTitle, lineCount = 2, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE))
    }

    @Test
    fun theTopOfATextWithAnOddDifferenceToItsBoxDropsTheHalfPixelTowardsZero() {
        // A difference of 5 px gives 2 px above the text (not 3), -13 px gives -6 px (not -7), -1 px and 1 px give 0 px.
        assertEquals(2, monthTextTopPx(boxHeightPx = 50, textHeightPx = 45))
        assertEquals(-6, monthTextTopPx(boxHeightPx = 50, textHeightPx = 63))
        assertEquals(0, monthTextTopPx(boxHeightPx = 50, textHeightPx = 51))
        assertEquals(0, monthTextTopPx(boxHeightPx = 51, textHeightPx = 50))
    }

    @Test
    fun theLineHeightInPixelsGrowsWithTheFontScaleButTheLineBoxOfTheFrameDoesNot() {
        // Arrange: font scale 1.3 at 2.625 px per dp (the font scale of the platform is not linear, so the pixels are read from it).
        val density = Density(2.625f, 1.3f)
        val summary = MonthTextRole.Summary
        val sp = with(density) { summary.lineHeight.toPx() }

        // Act
        val lineHeight = density.monthTextLineHeightPx(summary)
        val box = density.monthTextRoleBoxHeightPx(summary, lineCount = 2, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE)

        // Assert: the line grows, rounded up, and the box grows by whole lines; the line box of the frame stays.
        assertEquals(ceil(sp).toInt(), lineHeight)
        assertTrue(lineHeight > with(density) { summary.lineBox.roundToPx() }, "line height $lineHeight px")
        assertEquals(2 * lineHeight, box)
    }

    @Test
    fun theBoxOfARoleUsesItsFrameLineBoxAsTheFloorAndTheClampOfTheParent() {
        val density = Density(2.625f, 1f)
        val lineBox = with(density) { MonthTextRole.CardTitle.lineBox.roundToPx() }

        assertEquals(lineBox, density.monthTextRoleBoxHeightPx(MonthTextRole.CardTitle, lineCount = 1, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE))
        assertEquals(lineBox, density.monthTextRoleBoxHeightPx(MonthTextRole.CardTitle, lineCount = 0, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE))
        assertEquals(40, density.monthTextRoleBoxHeightPx(MonthTextRole.CardTitle, lineCount = 2, minHeightPx = 0, maxHeightPx = 40))
        assertEquals(2 * lineBox, density.monthTextRoleBoxHeightPx(MonthTextRole.CardTitle, lineCount = 2, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE))
    }

    @Test
    fun atASmallerFontScaleTheBoxOfARoleIsNotLowerThanTheLineBoxOfTheFrame() {
        // Arrange: font scale 0.85, so the line height in pixels is lower than the frame line box in pixels. Two densities: at
        // 2.625 px per dp the line box rounds up (17 dp = 44.625 px -> 45 px), at 2.6 px per dp it rounds down (17 dp = 44.2 px ->
        // 44 px), so the floor must be rounded to the nearest pixel, not truncated and not rounded up.
        val cases = listOf(
            Triple(Density(2.625f, 0.85f), MonthTextRole.Summary, 45),
            Triple(Density(2.625f, 0.85f), MonthTextRole.CardTitle, 50),
            Triple(Density(2.6f, 0.85f), MonthTextRole.Summary, 44),
            Triple(Density(2.6f, 0.85f), MonthTextRole.CardTitle, 49),
        )
        for ((density, role, lineBox) in cases) {
            val lineHeight = density.monthTextLineHeightPx(role)
            assertTrue(lineHeight < lineBox, "line height $lineHeight px of $role at ${density.density}")

            // Act and assert: one line and zero lines are the line box of the frame, not the line height.
            for (lineCount in listOf(1, 0)) {
                val box = density.monthTextRoleBoxHeightPx(role, lineCount, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE)
                assertEquals(lineBox, box, "$lineCount lines of $role at ${density.density}")
            }
        }
    }

    @Test
    fun theBoxOfARoleIsAtLeastTheMinimumHeightOfTheParent() {
        val density = Density(2.625f, 1f)

        assertEquals(80, density.monthTextRoleBoxHeightPx(MonthTextRole.CardTitle, lineCount = 1, minHeightPx = 80, maxHeightPx = 200))
        // A minimum above the maximum: the minimum wins.
        assertEquals(80, density.monthTextRoleBoxHeightPx(MonthTextRole.Summary, lineCount = 1, minHeightPx = 80, maxHeightPx = 60))
    }

    @Test
    fun withoutLimitsOfAParentTheBoxIsNeitherRaisedNorCapped() {
        assertEquals(0, monthTextBoxHeightPx(lineCount = 1, lineBoxPx = 0, lineHeightPx = 0))
        assertEquals(Int.MAX_VALUE, monthTextBoxHeightPx(lineCount = 1, lineBoxPx = 0, lineHeightPx = Int.MAX_VALUE))
    }

    @Test
    fun aTextHasOneLineBeforeItReportsItsLines() {
        assertEquals(1, MonthLineCount().value)
    }

    /**
     * The height in pixels of a record card of [summaryLines] summary lines on [density], built from the parts of the production
     * code: the padding, the title box, the tag, and one gap and one summary box for each summary line.
     */
    private fun cardHeightPx(density: Density, summaryLines: Int): Int = with(density) {
        fun box(role: MonthTextRole) = monthTextRoleBoxHeightPx(role, lineCount = 1, minHeightPx = 0, maxHeightPx = Int.MAX_VALUE)
        val gap = TEAL_FINANCE_MONTH_RECORD_GAP.roundToPx()
        TEAL_FINANCE_MONTH_RECORD_PADDING_VERTICAL.roundToPx() * 2 + box(MonthTextRole.CardTitle) + gap +
            tealFinanceCategoryTagHeight().roundToPx() + (gap + box(MonthTextRole.Summary)) * summaryLines
    }

    @Test
    fun theCardsHaveTheHeightOfTheFrameOnTheQaDevice() {
        // Arrange: the QA device is 420 dpi (2.625 px per dp) with font scale 1.0. The frame heights are 132 dp (expense, three
        // summary lines) and 111 dp (transfer, two summary lines); the limit of the manager is 2 dp.
        val density = Density(2.625f, 1f)

        // Act
        val expense = cardHeightPx(density, summaryLines = 3)
        val transfer = cardHeightPx(density, summaryLines = 2)

        // Assert: the card is as high as the layout constants say, and as the frame says.
        with(density) {
            val limit = 2.dp.toPx()
            assertTrue(abs(expense - tealFinanceMonthRecordCardHeight(3).toPx()) <= limit, "expense card $expense px")
            assertTrue(abs(transfer - tealFinanceMonthRecordCardHeight(2).toPx()) <= limit, "transfer card $transfer px")
            assertTrue(abs(expense - 132.dp.toPx()) <= limit, "expense card $expense px against 132 dp")
            assertTrue(abs(transfer - 111.dp.toPx()) <= limit, "transfer card $transfer px against 111 dp")
        }
    }
}
