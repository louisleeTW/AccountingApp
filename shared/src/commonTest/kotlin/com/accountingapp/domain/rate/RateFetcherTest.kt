package com.accountingapp.domain.rate

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 取得匯率 (收支紀錄.md 匯率與新台幣價值; 收支紀錄-新增編輯.md 情境「點擊取得匯率」). Every answer below is a sample of a
 * real service answer (fact-1.md) given by a fake transport; no test calls the real network.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RateFetcherTest {
    private val today = CalendarDate(2026, 11, 25)
    private val pastDay = CalendarDate(2026, 11, 2)

    private val frankfurterPast = "https://api.frankfurter.dev/v2/rates?base=USD&quotes=TWD&date=2026-11-02"
    private val frankfurterLatest = "https://api.frankfurter.dev/v2/rates?base=USD&quotes=TWD"
    private val jsdelivrPast = "https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@2026-11-02/v1/currencies/usd.json"
    private val jsdelivrLatest = "https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.json"
    private val mirrorPast = "https://2026-11-02.currency-api.pages.dev/v1/currencies/usd.json"

    private fun frankfurter(base: String, rate: String, date: String = "2026-11-02") =
        """[{"date":"$date","base":"$base","quote":"TWD","rate":$rate}]"""

    private fun fawaz(base: String, rate: String, date: String = "2026-11-02") =
        """{"date":"$date","$base":{"eur":0.91022824,"jpy":159.11094604,"twd":$rate,"usd":1}}"""

    /**
     * A fake transport: each URL has an answer or an exception. A URL with no entry throws an [AssertionError]: the
     * fetcher catches every [Exception] but not an [Error], so a request that the test did not expect fails the test.
     */
    private class FakeTransport(private val answers: Map<String, suspend () -> TransportAnswer>) : RateTransport {
        val requests = mutableListOf<String>()
        override suspend fun get(url: String): TransportAnswer {
            requests += url
            return (answers[url] ?: throw AssertionError("unexpected request $url"))()
        }
    }

    private fun ok(body: String): suspend () -> TransportAnswer = { TransportAnswer(200, body) }
    private fun status(code: Int): suspend () -> TransportAnswer = { TransportAnswer(code, "") }
    private fun noConnection(): suspend () -> TransportAnswer = { throw NoConnectionException() }
    private fun ioFailure(): suspend () -> TransportAnswer = { throw IllegalStateException("socket reset") }

    private fun success(text: String) = RateFetchResult.Success(ExchangeRate.parse(text))

    private suspend fun fetchRate(
        transport: RateTransport,
        date: CalendarDate = pastDay,
        currency: Currency = Currency.USD,
    ): RateFetchResult = RateFetcher(transport).fetch(currency, date, today)

    /** The result for a Frankfurter answer that holds [text] as the rate; the other sources fail, so they never decide. */
    private suspend fun rateOf(text: String): RateFetchResult = fetchRate(
        FakeTransport(mapOf(frankfurterPast to ok(frankfurter("USD", text)), jsdelivrPast to status(500), mirrorPast to status(500))),
    )

    // ---- success and the direction of the rate ----

    @Test
    fun aSuccessAnswerForUsdGivesOneUsdEqualsTheRateInTwd() = runTest {
        val transport = FakeTransport(mapOf(frankfurterPast to ok(frankfurter("USD", "32.5"))))

        val result = fetchRate(transport)

        assertEquals(success("32.5"), result)
        assertEquals(32_500_000L, (result as RateFetchResult.Success).rate.micros)
    }

    @Test
    fun aSuccessAnswerForAnotherCurrencyGivesOneUnitOfThatCurrencyInTwd() = runTest {
        val url = "https://api.frankfurter.dev/v2/rates?base=JPY&quotes=TWD&date=2026-11-02"
        val transport = FakeTransport(mapOf(url to ok(frankfurter("JPY", "0.20613"))))

        val result = fetchRate(transport, currency = Currency.JPY)

        assertEquals(success("0.20613"), result)
    }

    @Test
    fun theSampleAnswerOfTheTwoQuotesCaseTakesTheTwdEntryOnly() = runTest {
        val body = """[{"date":"2026-11-02","base":"USD","quote":"JPY","rate":157.72},""" +
            """{"date":"2026-11-02","base":"USD","quote":"TWD","rate":32.5}]"""
        val transport = FakeTransport(mapOf(frankfurterPast to ok(body)))

        assertEquals(success("32.5"), fetchRate(transport))
    }

    // ---- rounding to 6 decimals, .5 up ----

    @Test
    fun aRateWithMoreThanSixDecimalsIsRoundedToSixDecimalsAndHalfGoesUp() = runTest {
        assertEquals(success("32.987655"), rateOf("32.9876545"), ".5 goes up")
        assertEquals(success("32.987654"), rateOf("32.9876544"), "below .5 goes down")
        assertEquals(success("1.234568"), rateOf("1.2345675"), ".5 goes up on an even digit too")
        assertEquals(success("32.966532"), rateOf("32.966532"), "exactly 6 decimals stay")
        assertEquals(success("32.966533"), rateOf("32.96653257934"), "many decimals")
        assertEquals(success("33.0"), rateOf("32.9999995"), "the carry runs into the whole part")
        assertEquals(success("0.000015"), rateOf("1.5e-5"), "an exponent form is read")
        assertEquals(success("1500.0"), rateOf("1.5E3"), "a positive exponent is read")
    }

    @Test
    fun aRateThatRoundsToZeroGivesNoRateForTheDate() = runTest {
        assertEquals(RateFetchResult.NoRateForDate, rateOf("0.0000004"))
        assertEquals(RateFetchResult.NoRateForDate, rateOf("0"))
        assertEquals(success("0.000001"), rateOf("0.0000005"))
    }

    @Test
    fun aRateFarBelowOneMillionthGivesNoRateAndAnAbsurdExponentGivesServiceFailure() = runTest {
        assertEquals(RateFetchResult.NoRateForDate, rateOf("0.00000004"), "fewer digits than the dropped decimals")
        assertEquals(RateFetchResult.NoRateForDate, rateOf("4e-8"), "an exponent form below one millionth")
        assertEquals(RateFetchResult.ServiceFailure, rateOf("1e-1001"), "an exponent below the lower bound")
        assertEquals(RateFetchResult.ServiceFailure, rateOf("1e1001"), "an exponent above the upper bound")
    }

    // ---- the request: past date, future date, only the code and the date ----

    @Test
    fun aPastDateAsksForThatDateAndTheRequestHoldsOnlyTheCurrencyCodeAndTheDate() = runTest {
        val transport = FakeTransport(mapOf(frankfurterPast to ok(frankfurter("USD", "32.5"))))

        fetchRate(transport)

        assertEquals(listOf(frankfurterPast), transport.requests)
    }

    @Test
    fun aFutureDateAsksForTheLatestRate() = runTest {
        val transport = FakeTransport(mapOf(frankfurterLatest to ok(frankfurter("USD", "32.985", "2026-11-25"))))

        val result = fetchRate(transport, date = CalendarDate(2026, 11, 26))

        assertEquals(success("32.985"), result)
        assertEquals(listOf(frankfurterLatest), transport.requests)
    }

    @Test
    fun todayIsNotAFutureDateAndAsksForThatDate() = runTest {
        val url = "https://api.frankfurter.dev/v2/rates?base=USD&quotes=TWD&date=2026-11-25"
        val transport = FakeTransport(mapOf(url to ok(frankfurter("USD", "32.985", "2026-11-25"))))

        fetchRate(transport, date = today)

        assertEquals(listOf(url), transport.requests)
    }

    @Test
    fun theSecondSourceGetsTheSameKindOfRequestForAPastDateAndForAFutureDate() = runTest {
        val past = FakeTransport(mapOf(frankfurterPast to status(503), jsdelivrPast to ok(fawaz("usd", "32.63721794"))))
        fetchRate(past)
        assertEquals(listOf(frankfurterPast, jsdelivrPast), past.requests)

        val future = FakeTransport(mapOf(frankfurterLatest to status(503), jsdelivrLatest to ok(fawaz("usd", "32.9"))))
        fetchRate(future, date = CalendarDate(2027, 1, 1))
        assertEquals(listOf(frankfurterLatest, jsdelivrLatest), future.requests)
    }

    @Test
    fun todayAsksTheLatestReleaseOfTheSecondSourceAndItsMirrorBecauseTheDatedReleaseMayNotExistYet() = runTest {
        val frankfurterToday = "https://api.frankfurter.dev/v2/rates?base=USD&quotes=TWD&date=2026-11-25"
        val mirrorLatest = "https://latest.currency-api.pages.dev/v1/currencies/usd.json"
        val viaCdn = FakeTransport(mapOf(frankfurterToday to status(503), jsdelivrLatest to ok(fawaz("usd", "32.99", "2026-11-24"))))
        assertEquals(success("32.99"), fetchRate(viaCdn, date = today))
        assertEquals(listOf(frankfurterToday, jsdelivrLatest), viaCdn.requests)

        val viaMirror = FakeTransport(
            mapOf(frankfurterToday to status(503), jsdelivrLatest to status(502), mirrorLatest to ok(fawaz("usd", "32.98", "2026-11-24"))),
        )
        assertEquals(success("32.98"), fetchRate(viaMirror, date = today))
        assertEquals(listOf(frankfurterToday, jsdelivrLatest, mirrorLatest), viaMirror.requests)
    }

    @Test
    fun anUnreadableAnswerOfTheSecondSourceGivesServiceFailure() = runTest {
        for (body in listOf("<html>Challenge</html>", "[1]", """{"date":"2026-11-02","usd":5}""")) {
            val transport = FakeTransport(mapOf(frankfurterPast to status(500), jsdelivrPast to ok(body), mirrorPast to status(500)))
            assertEquals(RateFetchResult.ServiceFailure, fetchRate(transport), body)
        }
    }

    // ---- no rate for the date ----

    @Test
    fun anAnswerWithoutTheCurrencyGivesNoRateForTheDate() = runTest {
        suspend fun resultOf(body: String) = fetchRate(FakeTransport(mapOf(frankfurterPast to ok(body))))

        assertEquals(RateFetchResult.NoRateForDate, resultOf("[]"), "an empty list")
        assertEquals(
            RateFetchResult.NoRateForDate,
            resultOf("""[{"date":"2026-11-02","base":"USD","quote":"JPY","rate":157.72}]"""),
            "no TWD entry",
        )
        assertEquals(
            RateFetchResult.NoRateForDate,
            resultOf("""[{"date":"2026-11-02","base":"EUR","quote":"TWD","rate":35.1}]"""),
            "a rate of another base",
        )
        assertEquals(
            RateFetchResult.NoRateForDate,
            resultOf("""[{"date":"2026-11-02","base":"USD","quote":"TWD","rate":null}]"""),
            "a null rate",
        )
    }

    @Test
    fun anAnswerWithoutTheDateGivesNoRateForTheDate() = runTest {
        suspend fun resultOf(body: String) = fetchRate(FakeTransport(mapOf(frankfurterPast to ok(body))))

        assertEquals(
            RateFetchResult.NoRateForDate,
            resultOf("""[{"base":"USD","quote":"TWD","rate":32.5}]"""),
            "no date field",
        )
        assertEquals(
            RateFetchResult.NoRateForDate,
            resultOf("""[{"date":"","base":"USD","quote":"TWD","rate":32.5}]"""),
            "an empty date",
        )
    }

    @Test
    fun aNoRateAnswerOfTheSecondSourceGivesNoRateForTheDate() = runTest {
        suspend fun resultOf(body: String) = fetchRate(
            FakeTransport(mapOf(frankfurterPast to status(500), jsdelivrPast to ok(body))),
        )

        assertEquals(RateFetchResult.NoRateForDate, resultOf("""{"date":"2026-11-02","usd":{"jpy":159.1}}"""), "no twd key")
        assertEquals(RateFetchResult.NoRateForDate, resultOf("""{"usd":{"twd":32.6}}"""), "no date")
        assertEquals(RateFetchResult.NoRateForDate, resultOf("""{"date":"2026-11-02"}"""), "no usd object")
        assertEquals(RateFetchResult.NoRateForDate, resultOf("""{"date":"2026-11-02","usd":{"twd":0}}"""), "a zero rate")
    }

    @Test
    fun aNoRateAnswerOfTheFirstSourceIsFinalAndTheSecondSourceIsNotAsked() = runTest {
        val transport = FakeTransport(mapOf(frankfurterPast to ok("[]")))

        val result = fetchRate(transport)

        assertEquals(RateFetchResult.NoRateForDate, result)
        assertEquals(listOf(frankfurterPast), transport.requests)
    }

    // ---- service failure ----

    @Test
    fun anErrorAnswerGivesServiceFailure() = runTest {
        for (code in listOf(400, 404, 429, 500, 503)) {
            val transport = FakeTransport(
                mapOf(frankfurterPast to status(code), jsdelivrPast to status(code), mirrorPast to status(code)),
            )
            assertEquals(RateFetchResult.ServiceFailure, fetchRate(transport), "status $code")
        }
    }

    @Test
    fun anAnswerThatCannotBeReadGivesServiceFailure() = runTest {
        suspend fun resultOf(body: String) = fetchRate(
            FakeTransport(mapOf(frankfurterPast to ok(body), jsdelivrPast to status(500), mirrorPast to status(500))),
        )

        assertEquals(RateFetchResult.ServiceFailure, resultOf("<html>Challenge Validation</html>"), "not JSON")
        assertEquals(RateFetchResult.ServiceFailure, resultOf(""), "an empty body")
        assertEquals(RateFetchResult.ServiceFailure, resultOf("""{"message":"not found"}"""), "an object where a list is expected")
        assertEquals(RateFetchResult.ServiceFailure, resultOf("""[1,2]"""), "a list of numbers")
        assertEquals(
            RateFetchResult.ServiceFailure,
            resultOf("""[{"date":"2026-11-02","base":"USD","quote":"TWD","rate":"abc"}]"""),
            "a rate that is text",
        )
        assertEquals(
            RateFetchResult.ServiceFailure,
            resultOf("""[{"date":"2026-11-02","base":"USD","quote":"TWD","rate":-3}]"""),
            "a negative rate",
        )
        assertEquals(
            RateFetchResult.ServiceFailure,
            resultOf("""[{"date":"2026-11-02","base":"USD","quote":"TWD","rate":99999999999999999999999}]"""),
            "a rate too big for the stored value",
        )
    }

    @Test
    fun aTransportErrorOtherThanNoConnectionGivesServiceFailure() = runTest {
        val transport = FakeTransport(mapOf(frankfurterPast to ioFailure(), jsdelivrPast to ioFailure(), mirrorPast to ioFailure()))

        assertEquals(RateFetchResult.ServiceFailure, fetchRate(transport))
    }

    @Test
    fun noAnswerWithinFifteenSecondsGivesServiceFailure() = runTest {
        val never = CompletableDeferred<TransportAnswer>()
        val transport = FakeTransport(mapOf(frankfurterPast to { never.await() }))
        val fetching = async { fetchRate(transport) }

        advanceTimeBy(14_999)
        runCurrent()
        assertFalse(fetching.isCompleted, "still waiting after 14.999 seconds")

        advanceTimeBy(1)
        runCurrent()
        assertTrue(fetching.isCompleted, "finished at 15 seconds")
        assertEquals(RateFetchResult.ServiceFailure, fetching.await())
        assertEquals(15_000L, currentTime)
    }

    @Test
    fun theFifteenSecondsCountFromTheStartAndCoverTheSecondSourceToo() = runTest {
        val transport = FakeTransport(
            mapOf(
                frankfurterPast to { delay(10_000); TransportAnswer(500, "") },
                jsdelivrPast to { delay(10_000); TransportAnswer(200, fawaz("usd", "32.6")) },
            ),
        )

        val result = fetchRate(transport)

        assertEquals(RateFetchResult.ServiceFailure, result)
        assertEquals(15_000L, currentTime)
    }

    @Test
    fun aSlowFirstSourceThatAnswersInTimeStillGivesItsRate() = runTest {
        val transport = FakeTransport(mapOf(frankfurterPast to { delay(14_000); TransportAnswer(200, frankfurter("USD", "32.5")) }))

        assertEquals(success("32.5"), fetchRate(transport))
        assertEquals(14_000L, currentTime)
    }

    // ---- no network ----

    @Test
    fun noConnectionGivesNoNetwork() = runTest {
        val transport = FakeTransport(mapOf(frankfurterPast to noConnection(), jsdelivrPast to noConnection(), mirrorPast to noConnection()))

        assertEquals(RateFetchResult.NoNetwork, fetchRate(transport))
    }

    @Test
    fun noConnectionGivesNoNetworkAtOnceWithoutWaitingForTheFifteenSecondLimit() = runTest {
        val transport = FakeTransport(mapOf(frankfurterPast to noConnection(), jsdelivrPast to noConnection(), mirrorPast to noConnection()))

        val result = fetchRate(transport)

        assertEquals(RateFetchResult.NoNetwork, result)
        assertEquals(0L, currentTime)
    }

    @Test
    fun aSourceThatAnsweredWithAnErrorMakesTheResultServiceFailureNotNoNetwork() = runTest {
        val transport = FakeTransport(mapOf(frankfurterPast to status(500), jsdelivrPast to noConnection(), mirrorPast to noConnection()))

        assertEquals(RateFetchResult.ServiceFailure, fetchRate(transport))
    }

    // ---- the second source ----

    @Test
    fun whenTheFirstSourceFailsTheSecondSourceIsAskedAndItsAnswerGivesTheResult() = runTest {
        val transport = FakeTransport(mapOf(frankfurterPast to status(500), jsdelivrPast to ok(fawaz("usd", "32.63721794"))))

        val result = fetchRate(transport)

        assertEquals(success("32.637218"), result)
        assertEquals(listOf(frankfurterPast, jsdelivrPast), transport.requests)
    }

    @Test
    fun theSecondSourceIsAlsoAskedWhenTheFirstOneCannotBeReachedOrReadOrFailsInTransport() = runTest {
        for (first in listOf(noConnection(), ioFailure(), ok("<html></html>"), status(404))) {
            val transport = FakeTransport(mapOf(frankfurterPast to first, jsdelivrPast to ok(fawaz("usd", "32.6"))))
            assertEquals(success("32.6"), fetchRate(transport))
            assertEquals(2, transport.requests.size)
        }
    }

    @Test
    fun theMirrorOfTheSecondSourceIsAskedWhenTheSecondSourceFails() = runTest {
        val transport = FakeTransport(
            mapOf(frankfurterPast to status(500), jsdelivrPast to status(502), mirrorPast to ok(fawaz("usd", "32.6372179"))),
        )

        assertEquals(success("32.637218"), fetchRate(transport))
        assertEquals(listOf(frankfurterPast, jsdelivrPast, mirrorPast), transport.requests)
    }

    @Test
    fun theSecondSourceTakesTheRateOfTheCurrencyInLowerCaseKeys() = runTest {
        val url = "https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@2026-11-02/v1/currencies/krw.json"
        val first = "https://api.frankfurter.dev/v2/rates?base=KRW&quotes=TWD&date=2026-11-02"
        val body = """{"date":"2026-11-02","krw":{"twd":0.0243,"usd":0.00075}}"""
        val transport = FakeTransport(mapOf(first to status(500), url to ok(body)))

        assertEquals(success("0.0243"), fetchRate(transport, currency = Currency.KRW))
    }

    // ---- cancellation and misuse ----

    @Test
    fun aCancelledFetchIsNotAServiceFailure() = runTest {
        val never = CompletableDeferred<TransportAnswer>()
        val transport = FakeTransport(mapOf(frankfurterPast to { never.await() }))
        val fetching = async { fetchRate(transport) }
        runCurrent()

        fetching.cancel()
        runCurrent()

        assertTrue(fetching.isCancelled)
        assertEquals(listOf(frankfurterPast), transport.requests, "no second source after the cancel")
    }

    @Test
    fun twdHasNoRateToFetch() = runTest {
        val transport = FakeTransport(emptyMap())

        val failure = runCatching { fetchRate(transport, currency = Currency.TWD) }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(emptyList(), transport.requests)
    }

    @Test
    fun theSameFetcherServesManyFetchesInARow() = runTest {
        val transport = FakeTransport(mapOf(frankfurterPast to ok(frankfurter("USD", "32.5"))))
        val fetcher = RateFetcher(transport)

        val first = fetcher.fetch(Currency.USD, pastDay, today)
        val second = fetcher.fetch(Currency.USD, pastDay, today)

        assertEquals(first, second)
        assertEquals(2, transport.requests.size)
    }

    @Test
    fun aFailedFetchLeavesNothingThatChangesTheNextFetchOfTheSameFetcher() = runTest {
        val allFail = mapOf<String, suspend () -> TransportAnswer>(
            frankfurterPast to status(500), jsdelivrPast to status(500), mirrorPast to status(500),
        )
        val noNetwork = mapOf<String, suspend () -> TransportAnswer>(
            frankfurterPast to noConnection(), jsdelivrPast to noConnection(), mirrorPast to noConnection(),
        )
        val firstSourceAnswers = mapOf(frankfurterPast to ok(frankfurter("USD", "32.985")))
        val answers = allFail.toMutableMap()
        val transport = FakeTransport(answers)
        val fetcher = RateFetcher(transport)
        fun switchTo(next: Map<String, suspend () -> TransportAnswer>) {
            answers.clear()
            answers.putAll(next)
            transport.requests.clear()
        }

        val first = fetcher.fetch(Currency.USD, pastDay, today)
        switchTo(firstSourceAnswers)
        val second = fetcher.fetch(Currency.USD, pastDay, today)
        val secondRequests = transport.requests.toList()
        switchTo(noNetwork)
        val third = fetcher.fetch(Currency.USD, pastDay, today)
        switchTo(firstSourceAnswers)
        val fourth = fetcher.fetch(Currency.USD, pastDay, today)

        assertEquals(RateFetchResult.ServiceFailure, first)
        assertEquals(success("32.985"), second)
        assertEquals(listOf(frankfurterPast), secondRequests)
        assertEquals(RateFetchResult.NoNetwork, third)
        assertEquals(success("32.985"), fourth)
        assertEquals(listOf(frankfurterPast), transport.requests)
    }
}
