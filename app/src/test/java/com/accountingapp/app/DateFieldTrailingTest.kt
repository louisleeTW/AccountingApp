package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals

class DateFieldTrailingTest {
    @Test
    fun anIconFieldShowsTheCalendarIconWhetherOrNotADateIsChosen() {
        assertEquals(DateFieldTrailing(clear = false, icon = true), dateFieldTrailing(showIcon = true, clearable = true, hasDate = false))
        assertEquals(DateFieldTrailing(clear = true, icon = true), dateFieldTrailing(showIcon = true, clearable = true, hasDate = true))
    }

    @Test
    fun aChosenDateCanStillBeClearedOnlyWhenTheFieldIsClearable() {
        assertEquals(DateFieldTrailing(clear = true, icon = false), dateFieldTrailing(showIcon = false, clearable = true, hasDate = true))
        assertEquals(DateFieldTrailing(clear = false, icon = true), dateFieldTrailing(showIcon = true, clearable = false, hasDate = true))
    }

    @Test
    fun aPlainFieldShowsNothingAtTheEnd() {
        assertEquals(DateFieldTrailing(clear = false, icon = false), dateFieldTrailing(showIcon = false, clearable = false, hasDate = true))
    }
}
