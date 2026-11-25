package com.accountingapp.domain.rate

import com.accountingapp.domain.money.ExchangeRate

/** The four results of 取得匯率 (收支紀錄-新增編輯.md 情境「點擊取得匯率」). */
sealed interface RateFetchResult {
    /** 1 unit of the currency = [rate] TWD, rounded to 6 decimals (.5 up). */
    data class Success(val rate: ExchangeRate) : RateFetchResult

    /** 裝置沒有網路連線. */
    data object NoNetwork : RateFetchResult

    /** 匯率服務失敗: an error answer, an answer that cannot be read, or no answer within 15 seconds. */
    data object ServiceFailure : RateFetchResult

    /** 服務沒有提供紀錄日期的匯率: the service answered, but holds no rate of the currency for the date. */
    data object NoRateForDate : RateFetchResult
}

/** One answer of a rate service: the HTTP status and the body text. */
class TransportAnswer(val status: Int, val body: String)

/** Gets the text of one URL. Any exception other than [NoConnectionException] and a cancellation counts as a service failure. */
interface RateTransport {
    /** Throws [NoConnectionException] when the device has no connection to the host. */
    suspend fun get(url: String): TransportAnswer
}

/** The device cannot reach the host: no network connection. */
class NoConnectionException(cause: Throwable? = null) : Exception("No network connection", cause)
