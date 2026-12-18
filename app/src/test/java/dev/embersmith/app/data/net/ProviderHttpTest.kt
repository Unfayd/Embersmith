package dev.embersmith.app.data.net

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderHttpTest {

    @Test
    fun `an auth error never shows the response body`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":"key-marker-should-not-be-shown"}"""),
        )
        server.start()

        try {
            val error = runCatching {
                ProviderHttp().stream(
                    Request.Builder().url(server.url("/sse")).build(),
                ).collect { }
            }.exceptionOrNull()

            assertEquals("The provider rejected the key", error?.message)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `cancelling the collector cancels a stalled call`() = runBlocking {
        val server = MockWebServer()
        // Headers land, then the body stalls. The streaming client has no read timeout, so
        // only cancellation can free the socket.
        server.enqueue(
            MockResponse()
                .setBody("data: {\"a\":1}\n\n")
                .setBodyDelay(3, TimeUnit.SECONDS),
        )
        server.start()

        val events = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .eventListener(object : EventListener() {
                override fun canceled(call: Call) {
                    events += "canceled"
                }
            })
            .build()

        try {
            val job = launch(Dispatchers.IO) {
                ProviderHttp(client)
                    .stream(Request.Builder().url(server.url("/sse")).build())
                    .collect { }
            }
            withTimeout(5_000) {
                while (server.requestCount == 0) delay(10)
            }
            delay(100)

            job.cancel()
            // Without cancellation this would wait for the 3 s body delay.
            withTimeout(1_000) { job.join() }
            withTimeout(1_000) {
                while (events.isEmpty()) delay(10)
            }

            assertEquals(listOf("canceled"), events)
        } finally {
            server.shutdown()
        }
    }
}
