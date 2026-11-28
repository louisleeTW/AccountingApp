package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The look of 取得匯率 (frame 76:276; 週期紀錄-新增編輯.md 情境「點擊取得匯率」): while the rate loads, the button draws the spinner before
 * the label, is dimmed and takes no tap; with no load it draws the label alone. The tests compose [FetchRateButtonBody], the body that
 * [FetchRateButton] draws, with slots that record what the button draws.
 */
class FetchRateButtonLookTest {
    private fun drawnBy(loading: Boolean, enabled: Boolean = true): Pair<List<String>, List<String>> {
        val drawn = mutableListOf<String>()
        val pill = mutableListOf<String>()
        withComposition(
            draw = {
                FetchRateButtonBody(
                    loading = loading,
                    enabled = enabled,
                    pill = { tappable, dimmed, content ->
                        pill += "tappable=$tappable|dimmed=$dimmed"
                        content()
                    },
                    spinner = { drawn += "spinner" },
                    gap = { drawn += "gap" },
                    label = { drawn += "label" },
                )
            },
            body = { },
        )
        return drawn to pill
    }

    @Test
    fun whileTheRateLoadsTheButtonDrawsTheSpinnerBeforeTheLabelAndIsDimmedAndTakesNoTap() {
        val (drawn, pill) = drawnBy(loading = true)

        assertEquals(listOf("spinner", "gap", "label"), drawn)
        assertEquals(listOf("tappable=false|dimmed=true"), pill)
    }

    @Test
    fun withNoLoadTheButtonDrawsTheLabelAloneAtFullOpacityAndTakesATap() {
        val (drawn, pill) = drawnBy(loading = false)

        assertEquals(listOf("label"), drawn)
        assertEquals(listOf("tappable=true|dimmed=false"), pill)
    }

    @Test
    fun aButtonThatIsOffDrawsNoSpinnerIsDimmedAndTakesNoTap() {
        val (drawn, pill) = drawnBy(loading = false, enabled = false)

        assertEquals(listOf("label"), drawn)
        assertEquals(listOf("tappable=false|dimmed=true"), pill)
    }

    @Test
    fun theLookDecisionFollowsLoadingAndEnabled() {
        assertTrue(fetchRateButtonLook(loading = true, enabled = true).showsSpinner)
        assertTrue(fetchRateButtonLook(loading = true, enabled = false).showsSpinner)
        assertFalse(fetchRateButtonLook(loading = false, enabled = true).showsSpinner)
        assertEquals(FetchRateButtonLook(showsSpinner = false, tappable = true, dimmed = false), fetchRateButtonLook(loading = false, enabled = true))
        assertEquals(FetchRateButtonLook(showsSpinner = true, tappable = false, dimmed = true), fetchRateButtonLook(loading = true, enabled = true))
        assertEquals(FetchRateButtonLook(showsSpinner = false, tappable = false, dimmed = true), fetchRateButtonLook(loading = false, enabled = false))
    }
}
