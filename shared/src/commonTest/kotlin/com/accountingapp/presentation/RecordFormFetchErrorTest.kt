package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.rate.RateFetchResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The message of each 取得匯率 result, one definition for the record form and the rule form. */
class RecordFormFetchErrorTest {
    private val request = RateFetchRequest(Currency.JPY, CalendarDate(2027, 2, 5), CalendarDate(2027, 2, 5))

    @Test
    fun aRateGivesNoMessage() {
        assertNull(RecordFormRules.fetchErrorOf(RateFetchResult.Success(ExchangeRate.parse("0.215")), request))
    }

    @Test
    fun eachFailureGivesItsMessage() {
        assertEquals(
            "取得匯率失敗，請檢查網路連線後重試，或手動輸入匯率。",
            RecordFormRules.fetchErrorOf(RateFetchResult.NoNetwork, request),
        )
        assertEquals(
            "取得匯率失敗，請稍後重試，或手動輸入匯率。",
            RecordFormRules.fetchErrorOf(RateFetchResult.ServiceFailure, request),
        )
        assertEquals(
            "查無 JPY 於 2027/02/05 的匯率，請手動輸入匯率。",
            RecordFormRules.fetchErrorOf(RateFetchResult.NoRateForDate, request),
        )
    }
}
