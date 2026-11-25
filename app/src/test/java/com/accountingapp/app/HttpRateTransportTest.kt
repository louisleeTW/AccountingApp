package com.accountingapp.app

import com.accountingapp.data.rate.HttpRateTransport
import kotlinx.coroutines.runBlocking
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HttpRateTransportTest {
    @Test
    fun aRateRequestSendsAFixedAgentTextAndNoHeaderWithRuntimeOrDeviceData() {
        // Arrange: a local server that keeps the header lines of the request and answers with an empty list.
        val received = mutableListOf<String>()
        ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            val worker = thread {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        received += line
                    }
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\n[]".toByteArray())
                        flush()
                    }
                }
            }

            // Act
            val answer = runBlocking {
                HttpRateTransport().get("http://127.0.0.1:${server.localPort}/v2/rates?base=USD&quotes=TWD&date=2026-11-02")
            }
            worker.join()

            // Assert
            assertEquals(200, answer.status)
            assertEquals("[]", answer.body)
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
            for ((name, value) in headers) {
                assertTrue(runtimeText.none { value.contains(it) }, "Header $name holds runtime data: $value")
            }
        }
    }
}
