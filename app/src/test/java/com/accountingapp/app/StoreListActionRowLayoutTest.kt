package com.accountingapp.app

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.presentation.StoreListTexts
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The action row of the 商店清單 page, laid out with the real text layout (frame 90:34). The label 新增商店 stays on one line when the
 * system font is larger than 1.0, the button stays inside the row, and the sort field stays on the same row, left of the button.
 * At font scale 1.0 the button has the 130 of the design.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The screen of the test is wider than the widest row of the tests, so the row gets the width that a test gives it.
@Config(sdk = [35], qualifiers = "w600dp-h1000dp-mdpi")
class StoreListActionRowLayoutTest {
    /** The activity that the Compose rule starts is not in the manifest of the app: it is added for the test. */
    @get:Rule(order = 0)
    val hostActivity = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<android.app.Application>()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app.packageName, ComponentActivity::class.java.name))
        }
    }

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private data class Row(val labelLines: Int, val labelCut: Boolean, val buttonLeft: Float, val buttonRight: Float, val sortLeft: Float, val sortRight: Float, val sortTop: Float, val sortBottom: Float, val buttonTop: Float, val buttonBottom: Float, val rowWidth: Float)

    /** Lays the row out [rowWidthDp] wide at [fontScale] (density 1, so a pixel is a dp) and reads where its parts are. */
    private fun layOut(fontScale: Float, rowWidthDp: Int): Row {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = fontScale)) {
                AccountingAppTheme(dark = false) {
                    Box(Modifier.width(rowWidthDp.dp).testTag("row")) {
                        StoreListActionRow(
                            sortField = { Box(Modifier.fillMaxWidth().height(60.dp).testTag("sort")) },
                            onAdd = {},
                        )
                    }
                }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        val label = compose.onNodeWithText(StoreListTexts.ADD, useUnmergedTree = true)
        label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val button = compose.onNodeWithText(StoreListTexts.ADD).fetchSemanticsNode().boundsInRoot
        val sort = compose.onNodeWithTag("sort").fetchSemanticsNode().boundsInRoot
        val row = compose.onNodeWithTag("row").fetchSemanticsNode().boundsInRoot
        val text = layouts.single()
        // The label is cut off when its box is narrower than the width that its text needs on one line.
        val cut = text.size.width < ceil(text.multiParagraph.maxIntrinsicWidth).toInt()
        return Row(text.lineCount, cut, button.left, button.right, sort.left, sort.right, sort.top, sort.bottom, button.top, button.bottom, row.width)
    }

    private fun assertOneLineInsideTheRow(row: Row) {
        assertEquals(1, row.labelLines, "lines of the label 新增商店")
        assertFalse(row.labelCut, "the label 新增商店 is cut off")
        assertTrue(row.buttonRight <= row.rowWidth, "the button ends inside the row: ${row.buttonRight} <= ${row.rowWidth}")
        assertTrue(row.sortRight <= row.buttonLeft, "the sort field is left of the button: ${row.sortRight} <= ${row.buttonLeft}")
        assertTrue(row.sortRight - row.sortLeft > 0f, "the sort field has a width")
        assertTrue(row.sortTop < row.buttonBottom && row.buttonTop < row.sortBottom, "the sort field and the button are on the same row")
    }

    @Test
    fun atFontScaleOneTheButtonHasTheWidthOfTheDesignAndTheLabelIsOnOneLine() {
        val row = layOut(fontScale = 1f, rowWidthDp = 358)

        assertOneLineInsideTheRow(row)
        assertEquals(358f, row.rowWidth)
        assertEquals(130f, row.buttonRight - row.buttonLeft)
        assertEquals(220f, row.sortRight - row.sortLeft)
    }

    @Test
    fun withASystemFontOf115PercentTheLabelStaysOnOneLine() {
        val row = layOut(fontScale = 1.15f, rowWidthDp = 358)

        assertOneLineInsideTheRow(row)
        assertTrue(row.buttonRight - row.buttonLeft > 130f, "the button is wider than the 130 of the design: ${row.buttonRight - row.buttonLeft}")
    }

    @Test
    fun withASystemFontOf130PercentTheLabelStaysOnOneLine() {
        assertOneLineInsideTheRow(layOut(fontScale = 1.3f, rowWidthDp = 358))
    }

    @Test
    fun withTheLargestSystemFontOnANarrowPhoneTheLabelStaysOnOneLine() {
        assertOneLineInsideTheRow(layOut(fontScale = 2f, rowWidthDp = 328))
    }
}
