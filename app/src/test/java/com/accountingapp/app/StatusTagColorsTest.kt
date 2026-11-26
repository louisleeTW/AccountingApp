package com.accountingapp.app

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
}
