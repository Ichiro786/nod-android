package io.github.ichiro786.nodandroid.data

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import org.junit.Assert.*
import org.junit.Test

class EventTransportTest {
    @Test fun rapidlyFlappingStreamsBackOffEvenIfHeadersOpened() {
        val backoff = LinkBackoff { 0L }
        assertEquals(listOf(500L, 1000L, 2000L, 4000L, 8000L, 16000L, 20000L, 20000L),
            List(8) { backoff.next(openMs = 120) })
        assertEquals(500L, backoff.next(openMs = 15_000))
    }

    @Test fun realSseParserIgnoresHostHeartbeatCommentsAndDeliversRefreshBeforeEof() {
        val pair = checkNotNull(Pairing.create("https://nod.example.com", "x".repeat(48)))
        val frames = mutableListOf<String>()
        val closed = CountDownLatch(1)
        val api = NodApi(pair, Interceptor { chain ->
            val request = chain.request()
            frames += "${request.url.encodedPath} ${request.header("Cache-Control")} ${request.header("Accept-Encoding")}"
            val body = ": keepalive\n\ndata: {\"type\":\"refresh\",\"eventRevision\":\"42\"}\n\n: keepalive\n\n"
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("text/event-stream".toMediaType())).build()
        })
        val source = api.events(object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                frames += data
            }
            override fun onClosed(eventSource: EventSource) = closed.countDown()
        })
        try {
            assertTrue(closed.await(5, TimeUnit.SECONDS))
            assertEquals(listOf("/api/events no-cache identity", """{"type":"refresh","eventRevision":"42"}"""), frames)
        } finally {
            source.cancel()
        }
    }
}
