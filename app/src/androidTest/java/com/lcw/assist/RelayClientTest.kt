package com.lcw.assist

import androidx.test.platform.app.InstrumentationRegistry
import com.lcw.assist.data.Prefs
import com.lcw.assist.net.RelayClient
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RelayClientTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val attempts = LinkedBlockingQueue<Socket>()
    private val events = LinkedBlockingQueue<String>()
    private val client = RelayClient(Prefs(instrumentation.targetContext)) {
        object : WebSocket.Factory {
            override fun newWebSocket(request: Request, listener: WebSocketListener) =
                Socket(request, listener).also { attempts.add(it) }
        }
    }

    private fun connect() = client.autoReconnectCtl("test", { true },
        { events.add("open") }, { events.add("message") },
        { code, _ -> events.add("closed $code") }, { events.add("error") })

    @After fun close() = client.shutdown()

    @Test fun disconnectRetriesOnceAndTerminalCloseStopsRetries() {
        connect()
        val first = attempts.poll(4, TimeUnit.SECONDS)!!
        first.listener.onFailure(first, IOException("offline"), null)
        assertEquals("error", events.poll(3, TimeUnit.SECONDS))
        val second = attempts.poll(4, TimeUnit.SECONDS)!!
        first.listener.onMessage(first, "{}")
        first.listener.onClosed(first, 4003, "old")
        second.open()
        second.listener.onMessage(second, "{}")
        second.listener.onClosed(second, 4003, "unpaired")
        assertEquals("open", events.poll(3, TimeUnit.SECONDS))
        assertEquals("message", events.poll(3, TimeUnit.SECONDS))
        assertEquals("closed 4003", events.poll(3, TimeUnit.SECONDS))
        assertNull(attempts.poll(1600, TimeUnit.MILLISECONDS))
        assertTrue(events.isEmpty())
    }

    @Test fun stopCancelsPendingSocketAndIgnoresLateEvents() {
        val stop = connect()
        val socket = attempts.poll(4, TimeUnit.SECONDS)!!
        stop()
        assertEquals("cancel", socket.stops.poll(3, TimeUnit.SECONDS))
        socket.listener.onMessage(socket, "{}")
        socket.listener.onClosed(socket, 4001, "late")
        instrumentation.waitForIdleSync()
        assertTrue(events.isEmpty())
    }

    @Test fun stopClosesAnOpenSocketOnlyOnce() {
        val stop = connect()
        val socket = attempts.poll(4, TimeUnit.SECONDS)!!
        socket.open()
        assertEquals("open", events.poll(3, TimeUnit.SECONDS))
        stop(); stop()
        assertEquals("close 1000", socket.stops.poll(3, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
        assertTrue(socket.stops.isEmpty())
    }

    private class Socket(private val request: Request, val listener: WebSocketListener) : WebSocket {
        val stops = LinkedBlockingQueue<String>()
        fun open() = listener.onOpen(this, Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(101).message("Switching Protocols").build())
        override fun request() = request
        override fun queueSize() = 0L
        override fun send(text: String) = true
        override fun send(bytes: ByteString) = true
        override fun close(code: Int, reason: String?) = stops.add("close $code")
        override fun cancel() { stops.add("cancel") }
    }
}
