package com.accountingapp.domain.rate

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.isoText
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The day that a request asks for: a past or present date, or the latest rate (for a future date).
 * [On.isToday] is true for the device date of today: a source that publishes one release per UTC day has no release
 * for that date while the device date is ahead of UTC, so such a source asks its latest release instead.
 */
internal sealed interface RateDay {
    data object Latest : RateDay
    data class On(val date: CalendarDate, val isToday: Boolean = false) : RateDay
}

/** One key-free public rate service: the URL of a request and the reading of its answer. */
internal interface RateSource {
    /** The URL holds the currency code and the day only. */
    fun requestUrl(currency: Currency, day: RateDay): String

    /** Never [RateFetchResult.NoNetwork]. An answer that cannot be read is [RateFetchResult.ServiceFailure]. */
    fun read(currency: Currency, body: String): RateFetchResult
}

/** Frankfurter v2: `[{"date":"2026-11-02","base":"USD","quote":"TWD","rate":32.5}]`, one entry per quote. */
internal object FrankfurterSource : RateSource {
    override fun requestUrl(currency: Currency, day: RateDay): String {
        val dateQuery = if (day is RateDay.On) "&date=${day.date.isoText()}" else ""
        return "https://api.frankfurter.dev/v2/rates?base=${currency.name}&quotes=TWD$dateQuery"
    }

    override fun read(currency: Currency, body: String): RateFetchResult {
        val entries = parseJson(body) as? JsonArray ?: return RateFetchResult.ServiceFailure
        val entry = entries.firstNotNullOfOrNull { element ->
            val item = element as? JsonObject ?: return RateFetchResult.ServiceFailure
            item.takeIf { it.text("quote") == "TWD" && it.text("base") == currency.name }
        } ?: return RateFetchResult.NoRateForDate
        return rateResult(date = entry.text("date"), value = entry["rate"])
    }
}

/**
 * fawazahmed0 currency-api: `{"date":"2026-11-02","usd":{"twd":32.63721794,"jpy":159.1}}`, the codes in lower case.
 * [host] builds the URL of the file for a version (`latest` or `yyyy-MM-dd`): the jsDelivr CDN or its mirror.
 */
internal class CurrencyApiSource(private val host: (version: String, file: String) -> String) : RateSource {
    override fun requestUrl(currency: Currency, day: RateDay): String {
        val version = if (day is RateDay.On && !day.isToday) day.date.isoText() else "latest"
        return host(version, "${currency.name.lowercase()}.json")
    }

    override fun read(currency: Currency, body: String): RateFetchResult {
        val answer = parseJson(body) as? JsonObject ?: return RateFetchResult.ServiceFailure
        val rates = when (val element = answer[currency.name.lowercase()]) {
            null, JsonNull -> return RateFetchResult.NoRateForDate
            is JsonObject -> element
            else -> return RateFetchResult.ServiceFailure
        }
        return rateResult(date = answer.text("date"), value = rates["twd"])
    }

    companion object {
        val jsDelivr = CurrencyApiSource { version, file ->
            "https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@$version/v1/currencies/$file"
        }
        val mirror = CurrencyApiSource { version, file -> "https://$version.currency-api.pages.dev/v1/currencies/$file" }
    }
}

private fun parseJson(body: String): JsonElement? = try {
    Json.parseToJsonElement(body)
} catch (e: SerializationException) {
    null
} catch (e: IllegalArgumentException) {
    null
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/**
 * The result for one answer. An answer without the date, or with a missing, null, or zero rate, has no rate for the
 * date. A rate that is no number, is negative, or does not fit is an answer that cannot be read.
 */
private fun rateResult(date: String?, value: JsonElement?): RateFetchResult {
    if (date.isNullOrBlank()) return RateFetchResult.NoRateForDate
    if (value == null || value is JsonNull) return RateFetchResult.NoRateForDate
    val primitive = value as? JsonPrimitive ?: return RateFetchResult.ServiceFailure
    if (primitive.isString) return RateFetchResult.ServiceFailure
    val micros = roundedRateMicros(primitive.content) ?: return RateFetchResult.ServiceFailure
    return if (micros == 0L) RateFetchResult.NoRateForDate else RateFetchResult.Success(ExchangeRate.ofMicros(micros))
}
