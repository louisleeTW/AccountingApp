package com.accountingapp.domain.rate

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.money.Currency
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 取得匯率: the market reference rate of one foreign currency on one date, as 1 unit of the currency = X TWD.
 * It asks Frankfurter first and, when that source fails, the jsDelivr copy of currency-api and then its mirror.
 * Only the currency code and the date leave the device; there is no key, no account, and no personal data.
 */
class RateFetcher(private val transport: RateTransport) {
    private val sources: List<RateSource> = listOf(FrankfurterSource, CurrencyApiSource.jsDelivr, CurrencyApiSource.mirror)

    /**
     * [date] after [today] asks for the latest rate. The whole call, with every source it asks, ends within
     * [TIMEOUT_MILLIS]; a cancellation is passed on, not turned into a failure.
     */
    suspend fun fetch(currency: Currency, date: CalendarDate, today: CalendarDate): RateFetchResult {
        require(currency.isForeign) { "TWD has no rate to fetch" }
        val day = if (date > today) RateDay.Latest else RateDay.On(date, isToday = date == today)
        return withTimeoutOrNull(TIMEOUT_MILLIS) { askInOrder(currency, day) } ?: RateFetchResult.ServiceFailure
    }

    /** The first answer that is a rate or a "no rate" is final. When every source fails, only a total lack of connection is no network. */
    private suspend fun askInOrder(currency: Currency, day: RateDay): RateFetchResult {
        var reachedAService = false
        for (source in sources) {
            when (val result = ask(source, currency, day)) {
                is RateFetchResult.Success, RateFetchResult.NoRateForDate -> return result
                RateFetchResult.ServiceFailure -> reachedAService = true
                RateFetchResult.NoNetwork -> Unit
            }
        }
        return if (reachedAService) RateFetchResult.ServiceFailure else RateFetchResult.NoNetwork
    }

    private suspend fun ask(source: RateSource, currency: Currency, day: RateDay): RateFetchResult = try {
        val answer = transport.get(source.requestUrl(currency, day))
        if (answer.status in 200..299) source.read(currency, answer.body) else RateFetchResult.ServiceFailure
    } catch (e: NoConnectionException) {
        RateFetchResult.NoNetwork
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        RateFetchResult.ServiceFailure
    }

    companion object {
        /** 取得匯率 waits at most 15 seconds after the start (假設 of the specification). */
        const val TIMEOUT_MILLIS = 15_000L
    }
}
