package com.accountingapp.app

import com.accountingapp.data.rate.HttpRateTransport
import com.accountingapp.domain.rate.NoConnectionException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HttpRateTransportTest {
    private val loopback: InetAddress = InetAddress.getByName("127.0.0.1")

    /**
     * Runs [block] with the URL of a local server that reads the request header lines, keeps them in [received], and
     * writes [response] as the answer. The server thread ends before [block] returns.
     */
    private fun serverAnswering(
        response: String,
        received: MutableList<String> = mutableListOf(),
        block: (url: String) -> Unit,
    ) {
        ServerSocket(0, 1, loopback).use { server ->
            val worker = thread {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        received += line
                    }
                    // A client that stops reading early closes the socket; the write then fails and the server just ends.
                    runCatching {
                        socket.getOutputStream().apply {
                            write(response.toByteArray())
                            flush()
                        }
                    }
                }
            }
            block("http://127.0.0.1:${server.localPort}/v2/rates?base=USD&quotes=TWD&date=2026-11-02")
            worker.join()
        }
    }

    /** The names of the headers whose value holds one of the [runtimeText] texts. */
    private fun headersHoldingRuntimeData(headers: Map<String, String>, runtimeText: List<String>): List<String> =
        // The Host value is the address of the local test server (a random port), never device or runtime data.
        (headers - "host").filterValues { value -> runtimeText.any { value.contains(it) } }.keys.toList()

    @Test
    fun aRateRequestSendsAFixedAgentTextAndNoHeaderWithRuntimeOrDeviceData() {
        // Arrange: a local server that keeps the header lines of the request and answers with an empty list.
        val received = mutableListOf<String>()
        serverAnswering("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\n[]", received) { url ->
            // Act
            val answer = runBlocking { HttpRateTransport().get(url) }

            // Assert
            assertEquals(200, answer.status)
            assertEquals("[]", answer.body)
        }
        assertEquals("GET /v2/rates?base=USD&quotes=TWD&date=2026-11-02 HTTP/1.1", received.first())
        val headers = received.drop(1).associate { it.substringBefore(":").lowercase() to it.substringAfter(":").trim() }
        assertEquals("AccountingApp", headers["user-agent"])
        val allowedNames = setOf("host", "accept", "user-agent", "connection", "cache-control", "pragma")
        assertTrue(headers.keys.all { it in allowedNames }, "Unexpected headers: $headers")
        val runtimeText = listOfNotNull(
            System.getProperty("java.version"),
            System.getProperty("os.name"),
            System.getProperty("http.agent"),
        ).filter { it.isNotBlank() }
        assertEquals(emptyList(), headersHoldingRuntimeData(headers, runtimeText), "Headers with runtime data: $headers")
    }

    @Test
    fun theHostHeaderWithThePortOfTheTestServerIsNotRuntimeData() {
        // Arrange: a JDK text without dots (for example 21) is found inside a port such as 52156.
        val headers = mapOf("host" to "127.0.0.1:52156", "user-agent" to "AccountingApp")

        // Act
        val holding = headersHoldingRuntimeData(headers, listOf("21"))

        // Assert
        assertEquals(emptyList(), holding)
        assertEquals(listOf("user-agent"), headersHoldingRuntimeData(headers + ("user-agent" to "AccountingApp 21"), listOf("21")))
    }

    @Test
    fun anErrorStatusGivesTheStatusAndAnEmptyBody() {
        serverAnswering("HTTP/1.1 404 Not Found\r\nContent-Length: 4\r\nConnection: close\r\n\r\nnope") { url ->
            val answer = runBlocking { HttpRateTransport().get(url) }

            assertEquals(404, answer.status)
            assertEquals("", answer.body)
        }
    }

    @Test
    fun aRefusedConnectionIsNoConnection() {
        val port = ServerSocket(0, 1, loopback).use { it.localPort } // closed again, so nothing listens

        assertFailsWith<NoConnectionException> { runBlocking { HttpRateTransport().get("http://127.0.0.1:$port/x") } }
    }

    @Test
    fun anAnswerAboveOneMillionBytesIsAFailureNotATruncatedBody() {
        val body = "x".repeat(1_000_001)
        serverAnswering("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body") { url ->
            assertFailsWith<IOException> { runBlocking { HttpRateTransport().get(url) } }
        }
    }

    @Test
    fun anAnswerOfExactlyOneMillionBytesIsRead() {
        val body = "x".repeat(1_000_000)
        serverAnswering("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body") { url ->
            val answer = runBlocking { HttpRateTransport().get(url) }

            assertEquals(body.length, answer.body.length)
        }
    }

    /** An executor that waits [setupMillis] before it runs each job: a slow first call (cold JVM, busy host) on purpose. */
    private fun slowExecutor(setupMillis: Long): ExecutorService {
        val real = Executors.newSingleThreadExecutor()
        return object : AbstractExecutorService() {
            override fun execute(command: Runnable) = real.execute {
                Thread.sleep(setupMillis)
                command.run()
            }

            override fun shutdown() = real.shutdown()
            override fun shutdownNow(): MutableList<Runnable> = real.shutdownNow()
            override fun isShutdown(): Boolean = real.isShutdown
            override fun isTerminated(): Boolean = real.isTerminated
            override fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean = real.awaitTermination(timeout, unit)
        }
    }

    /**
     * The server accepts, reads the request, never answers, and reports when the client side closes (a read returns
     * -1). The call is cancelled only after the server has read the first request byte, so no timer decides the result;
     * the limits below only end a hang.
     */
    private fun assertACancelledCallClosesTheConnection(transport: HttpRateTransport) {
        // Arrange
        val requestSeen = CountDownLatch(1)
        val clientClosed = AtomicBoolean(false)
        ServerSocket(0, 1, loopback).use { server ->
            server.soTimeout = 10_000
            val worker = thread {
                server.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val input = socket.getInputStream()
                    runCatching {
                        if (input.read() >= 0) requestSeen.countDown()
                        while (input.read() >= 0) {
                            // the rest of the request bytes
                        }
                        clientClosed.set(true)
                    }
                }
            }

            // Act: the call is cancelled after the request reached the server, while the client waits for an answer.
            val call = runBlocking {
                val call = async(start = CoroutineStart.UNDISPATCHED) { transport.get("http://127.0.0.1:${server.localPort}/x") }
                assertTrue(requestSeen.await(10, TimeUnit.SECONDS), "The request did not reach the server")
                call.cancelAndJoin()
                call
            }
            worker.join(5_000)

            // Assert
            assertTrue(call.isCancelled)
            assertTrue(clientClosed.get(), "The server did not see the connection close")
        }
    }

    @Test
    fun aCancelledCallClosesTheConnection() {
        assertACancelledCallClosesTheConnection(HttpRateTransport())
    }

    @Test
    fun aCancelledCallClosesTheConnectionAlsoWhenTheSetupOfTheCallIsSlow() {
        val executor = slowExecutor(setupMillis = 600)

        assertACancelledCallClosesTheConnection(HttpRateTransport(executor.asCoroutineDispatcher()))

        executor.shutdown()
        executor.awaitTermination(5, TimeUnit.SECONDS)
    }

    @Test
    fun aCallCancelledBeforeTheRequestStartsSendsNoRequest() {
        // Arrange: one IO thread that is busy, so the job of the call starts only after the call was cancelled.
        val executor = Executors.newSingleThreadExecutor()
        val busy = CountDownLatch(1)
        val release = CountDownLatch(1)
        executor.execute {
            busy.countDown()
            release.await()
        }
        busy.await()
        // The queued job of the call is the next task of the executor; a marker queued after it runs when that job ended.
        val accepted = AtomicBoolean(false)
        val jobEnded = CountDownLatch(1)
        ServerSocket(0, 1, loopback).use { server ->
            val acceptor = thread {
                // A request would be accepted at once (and closed, so a client that sent one fails and ends its job).
                runCatching { server.accept().use { accepted.set(true) } }
            }
            val transport = HttpRateTransport(executor.asCoroutineDispatcher())

            // Act
            runBlocking {
                val call = async(start = CoroutineStart.UNDISPATCHED) { transport.get("http://127.0.0.1:${server.localPort}/x") }
                call.cancel()
                executor.execute { jobEnded.countDown() }
                release.countDown()
                call.join()
            }
            assertTrue(jobEnded.await(10, TimeUnit.SECONDS), "The job of the call did not end")
            server.close() // ends the accept of a server that got no request
            acceptor.join(5_000)

            // Assert
            assertFalse(accepted.get(), "A request reached the server after the call was cancelled")
        }
        executor.shutdown()
        executor.awaitTermination(5, TimeUnit.SECONDS)
    }
}
