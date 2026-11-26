package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals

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
        assertEquals(50, monthTextBoxHeightPx(lineCount = 0, lineBoxPx = 50, lineHeightPx = 50))
    }

    @Test
    fun theTextIsCentredInItsBoxAndATallerTextMovesUp() {
        // The text of 62 px in a box of 50 px: 6 px above the box top and 6 px under the box bottom.
        assertEquals(-6, monthTextTopPx(boxHeightPx = 50, textHeightPx = 62))
        assertEquals(0, monthTextTopPx(boxHeightPx = 50, textHeightPx = 50))
        assertEquals(3, monthTextTopPx(boxHeightPx = 50, textHeightPx = 44))
    }

    @Test
    fun aCardOfThreeSummaryLinesHas132DpOnTheQaDevice() {
        // Arrange: px of the card parts at 2.625 px per dp: padding 13 dp (34 px) twice, title 50, tag 20 dp (53), gap 4 dp (11) four times.
        val padding = 34
        val title = monthTextBoxHeightPx(lineCount = 1, lineBoxPx = 50, lineHeightPx = 50)
        val summary = monthTextBoxHeightPx(lineCount = 1, lineBoxPx = 45, lineHeightPx = 45)
        val tag = 53
        val gap = 11

        // Act
        val card = padding * 2 + title + gap + tag + (gap + summary) * 3

        // Assert: 132 dp = 346.5 px; the limit of the manager is 2 dp = 5 px.
        assertEquals(true, kotlin.math.abs(card - 346.5) <= 5, "card $card px")
    }
}
