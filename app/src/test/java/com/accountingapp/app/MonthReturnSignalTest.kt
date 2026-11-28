package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The signal of `AppRoot` that tells the month list whether its entry is the return from the edit of a record (月度檢視-月份清單 情境
 * 點擊紀錄列: 從編輯返回時，回到原本所選的月份並重新載入); every other entry opens the current month.
 */
class MonthReturnSignalTest {
    @Test
    fun aNewSignalIsNotAReturn() {
        // A recreated composition (activity) starts here and shows Home.
        assertFalse(MonthReturnSignal().returning)
    }

    @Test
    fun theEndOfARecordEditThatWasOpenedFromTheMonthListIsAReturn() {
        val signal = MonthReturnSignal()

        signal.onBackFromRecord(Tab.Month)

        assertTrue(signal.returning)
    }

    @Test
    fun theEndOfARecordOrAccountEditThatWasOpenedFromAnotherTabIsNotAReturn() {
        for (tab in Tab.entries - Tab.Month) {
            val signal = MonthReturnSignal()
            signal.onBackFromRecord(Tab.Month)

            signal.onBackFromRecord(tab)

            assertFalse(signal.returning, "back to $tab")
        }
    }

    @Test
    fun aTapOnTheBottomBarAfterAReturnEndsTheReturn() {
        val signal = MonthReturnSignal()
        signal.onBackFromRecord(Tab.Month)

        signal.onBarTap()

        assertFalse(signal.returning)
    }

    @Test
    fun eachTabGivesTheReturnOnlyForTheMonthTab() {
        assertEquals(
            listOf(Tab.Month),
            Tab.entries.filter { tab -> MonthReturnSignal().also { it.onBackFromRecord(tab) }.returning },
        )
    }

    @Test
    fun aSecondReturnAfterAReturnIsStillAReturn() {
        val signal = MonthReturnSignal()
        signal.onBackFromRecord(Tab.Month)

        signal.onBackFromRecord(Tab.Month)

        assertTrue(signal.returning)
    }

    @Test
    fun aTapOnTheBottomBarOnASignalThatIsNotAReturnStaysNotAReturn() {
        val signal = MonthReturnSignal()

        signal.onBarTap()

        assertFalse(signal.returning)
    }

    @Test
    fun twoTapsOnTheBottomBarAfterAReturnGiveNoReturn() {
        val signal = MonthReturnSignal()
        signal.onBackFromRecord(Tab.Month)

        signal.onBarTap()
        signal.onBarTap()

        assertFalse(signal.returning)
    }
}
