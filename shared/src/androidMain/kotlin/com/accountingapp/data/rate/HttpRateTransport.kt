package com.accountingapp.data.rate

import com.accountingapp.domain.rate.NoConnectionException
import com.accountingapp.domain.rate.RateTransport
import com.accountingapp.domain.rate.TransportAnswer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Gets one URL with a plain `GET` and sends nothing but the URL (no body, no cookie, no key) and fixed headers that hold no device or runtime data. The read runs on the IO
 * dispatcher; a cancellation (for example the 15 second limit of [com.accountingapp.domain.rate.RateFetcher]) closes the
 * connection, so a blocked read ends at once.
 */
class HttpRateTransport(ioDispatcher: CoroutineDispatcher = Dispatchers.IO) : RateTransport {
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    override suspend fun get(url: String): TransportAnswer = suspendCancellableCoroutine { continuation ->
        val open = AtomicReference<HttpURLConnection?>(null)
        ioScope.launch {
            try {
                if (!continuation.isActive) return@launch // cancelled before the job started: open nothing
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = TIMEOUT_MILLIS
                    readTimeout = TIMEOUT_MILLIS
                    useCaches = false
                    setRequestProperty("Accept", "application/json")
                    // A fixed agent text: no OS, build, or device model leaves the device (only the code and the date are sent).
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                open.set(connection)
                if (!continuation.isActive) return@launch // the finally block disconnects; nothing was sent yet
                val status = connection.responseCode
                val body = if (status in 200..299) connection.inputStream.use { readLimited(it) } else ""
                continuation.resume(TransportAnswer(status, body))
            } catch (e: Exception) {
                if (continuation.isActive) continuation.resumeWithException(if (e.isNoConnection()) NoConnectionException(e) else e)
            } finally {
                open.get()?.disconnect()
            }
        }
        continuation.invokeOnCancellation { open.get()?.disconnect() }
    }

    private fun readLimited(stream: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            if (out.size() + count > MAX_BODY_BYTES) throw IOException("Answer is too large")
            out.write(buffer, 0, count)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun Exception.isNoConnection(): Boolean =
        this is UnknownHostException || this is ConnectException || this is NoRouteToHostException

    private companion object {
        const val TIMEOUT_MILLIS = 15_000
        const val MAX_BODY_BYTES = 1_000_000
        const val USER_AGENT = "AccountingApp"
    }
}
