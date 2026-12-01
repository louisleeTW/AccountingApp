package com.accountingapp.app

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import com.accountingapp.app.theme.AccountingAppTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The month chart widgets of `Charts.kt` for the inputs that the page never gives but that their signatures allow (a selection that has no item
 * in the list), and the choice of the labels under the plot.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MonthChartsDrawingTest {
    @get:Rule(order = 0)
    val device = PhoneRule(Phones.narrow(1f))

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val bars = (0 until 11).map { ChartMonthBar("26/%02d".format(it + 1), 100L, 50L, "in $it", "out $it") }
    private val points = (0 until 11).map { ChartLinePoint("26/%02d".format(it + 1), 1000L * it, "point $it") }
    private val legend = listOf("收入" to ChartBarKind.Income, "支出" to ChartBarKind.Expense)

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aBarsCardWithASelectedBarThatTheListDoesNotHoldDrawsTheCardWithoutADetail() {
        compose.setContent { AccountingAppTheme { MonthBarsCard("近 12 個月收支", legend, bars, null, 11 to ChartBarSide.Expense, onSelect = { _, _ -> }) } }
        compose.waitForIdle()

        assertEquals(true, shows("近 12 個月收支"), "the card is drawn")
        assertEquals(false, (0 until 11).any { shows("out $it") || shows("in $it") }, "no detail is drawn")
    }

    @Test
    fun aBarsCardWithASelectedBarThatTheListHoldsDrawsItsDetail() {
        compose.setContent { AccountingAppTheme { MonthBarsCard("近 12 個月收支", legend, bars, null, 10 to ChartBarSide.Expense, onSelect = { _, _ -> }) } }
        compose.waitForIdle()

        assertEquals(true, shows("out 10"), "the detail of the last bar is drawn")
    }

    @Test
    fun aLineCardWithASelectedPointThatTheListDoesNotHoldDrawsTheCardWithoutADetail() {
        compose.setContent { AccountingAppTheme { MonthLineCard("淨資產走勢", points, null, 11, onSelect = {}) } }
        compose.waitForIdle()

        assertEquals(true, shows("淨資產走勢"), "the card is drawn")
        assertEquals(false, (0 until 11).any { shows("point $it") }, "no detail is drawn")
    }

    @Test
    fun aLineCardWithASelectedPointThatTheListHoldsDrawsItsDetail() {
        compose.setContent { AccountingAppTheme { MonthLineCard("淨資產走勢", points, null, 10, onSelect = {}) } }
        compose.waitForIdle()

        assertEquals(true, shows("point 10"), "the detail of the last point is drawn")
    }

    @Test
    fun everySecondMonthHasALabelByDefaultAndEveryFourthWhenTheStepIsFour() {
        assertEquals(listOf(1, 3, 5, 7, 9, 11), monthAxisLabelIndexes(12))
        assertEquals(listOf(3, 7, 11), monthAxisLabelIndexes(12, step = 4))
        assertEquals(listOf(2, 6, 10), monthAxisLabelIndexes(11, step = 4))
        assertEquals(listOf(0), monthAxisLabelIndexes(1, step = 4))
        assertEquals(emptyList(), monthAxisLabelIndexes(0, step = 4))
    }
}
