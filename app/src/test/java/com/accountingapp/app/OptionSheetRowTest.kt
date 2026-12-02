package com.accountingapp.app

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import com.accountingapp.app.theme.AccountingAppTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * One option row of a bottom sheet (`OptionSheetRow`, drawn by the option sheets of the record screens and of the card form): 56 high when its
 * text fits in one line, taller when the text wraps, and the check mark of the chosen row stays beside the text. The density of the test is 1,
 * so a pixel is a dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class OptionSheetRowTest {
    private val phone = Phones.narrow(Phones.LARGEST_FONT)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val longText = "玉山銀行活存帳戶（新台幣）薪資轉帳專用戶名稱特別特別長的帳戶"

    private fun draw(text: String, selected: Boolean) {
        compose.setContent { AccountingAppTheme { OptionSheetRow(text, selected) {} } }
        compose.waitForIdle()
    }

    private fun rowBounds(): Rect = compose.onNode(isSelectable()).fetchSemanticsNode().boundsInRoot

    private fun textBounds(text: String): Rect = compose.onNode(hasText(text), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    @Test
    fun aShortOptionTextKeepsItsRowAt56() {
        draw("現金", selected = false)

        assertEquals(56f, rowBounds().height)
    }

    @Test
    fun aLongOptionTextMakesItsRowTallerThan56AndShowsAllItsLines() {
        draw(longText, selected = false)

        val row = rowBounds()
        val text = textBounds(longText)
        assertTrue(row.height > 56f, "row height ${row.height}")
        assertTrue(text.height <= row.height, "text ${text.height} high in a row ${row.height} high")
    }

    @Test
    fun theCheckMarkOfTheChosenRowStaysBesideAWrappedText() {
        draw(longText, selected = true)

        val row = rowBounds()
        val text = textBounds(longText)
        // The check mark is 24 wide at the end of the row: the weighted text ends before it.
        assertTrue(text.right <= row.right - 24f, "text ends at ${text.right}, row ends at ${row.right}")
        assertTrue(row.height > 56f, "row height ${row.height}")
    }

    @Test
    fun theChosenRowOfAShortTextIsStill56High() {
        draw("現金", selected = true)

        val row = rowBounds()
        assertEquals(56f, row.height)
        assertTrue(textBounds("現金").right <= row.right - 24f)
    }
}
