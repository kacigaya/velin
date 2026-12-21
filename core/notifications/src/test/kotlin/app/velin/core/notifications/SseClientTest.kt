package app.velin.core.notifications

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SseClientTest {
    private class Lines(private val lines: MutableList<String>) : SseStream {
        var closed = false
        override fun readLine(): String? = lines.removeFirstOrNull()
        override fun close() { closed = true }
    }
    private class Server(private val results: MutableList<() -> SseOpen>) : PushServer {
        val urls = mutableListOf<String>()
        val timeouts = mutableListOf<Long>()
        override fun open(url: String, timeoutSeconds: Long): SseOpen {
            urls += url; timeouts += timeoutSeconds
            return results.removeFirstOrNull()?.invoke() ?: SseOpen.Failed
        }
        override fun missed(url: String, user: String, lastProcessed: String?) = MissedResult.None
    }
    private class Events : SseClient.Listener {
        val log = mutableListOf<String>()
        var connect = true
        override fun onConnecting() = connect.also { log += "connecting" }
        override fun onEstablished() { log += "established" }
        override fun onLine(line: SseLine) { log += line.toString() }
        override fun onUnauthorized(target: SseTarget) { log += "unauthorized:" + target.users.first() }
        override fun onStopped() { log += "stopped" }
    }
    private val target = SseTarget("identifier", listOf("user1", "user2"))

    @Test
    fun linesReachTheListenerAndAnEndedStreamReconnects() = runTest {
        val stream = Lines(mutableListOf("data: heartbeatTimeout:30", ":", "data: notification"))
        val server = Server(mutableListOf({ SseOpen.Stream(stream) }))
        val events = Events()
        val client = SseClient(CoroutineScope(StandardTestDispatcher(testScheduler)), server, "https://app.tuta.com", events, { true }, { 30 },
            io = StandardTestDispatcher(testScheduler))
        client.connect(target)
        advanceUntilIdle()
        assertTrue(stream.closed)
        assertEquals(listOf("connecting", "established", "Timeout(seconds=30)", "Heartbeat", "Notification"), events.log.take(5))
        // Lines reset the count. The ended stream counts as one failure; three more stop the client.
        assertEquals(4, server.urls.size)
        assertEquals("stopped", events.log.last())
        assertFalse(client.running)
        // The body names only the first user, as the pinned release does.
        assertTrue(server.urls[0].contains("user1") && !server.urls[0].contains("user2"))
        assertEquals(30L, server.timeouts[0])
    }

    @Test
    fun withoutNetworkItStopsAndANetworkRestartsIt() = runTest {
        val server = Server(mutableListOf())
        val events = Events()
        var network = false
        val client = SseClient(CoroutineScope(StandardTestDispatcher(testScheduler)), server, "https://app.tuta.com", events, { network }, { 90 },
            io = StandardTestDispatcher(testScheduler))
        client.connect(target)
        advanceUntilIdle()
        assertEquals(listOf("connecting", "stopped"), events.log)
        network = true
        client.networkAvailable()
        advanceUntilIdle()
        assertEquals(1 + 4, server.urls.size)
    }

    @Test
    fun unauthorizedStopsAndNamesTheUser() = runTest {
        val server = Server(mutableListOf({ SseOpen.Unauthorized }))
        val events = Events()
        val client = SseClient(CoroutineScope(StandardTestDispatcher(testScheduler)), server, "https://app.tuta.com", events, { true }, { 90 },
            io = StandardTestDispatcher(testScheduler))
        client.connect(target)
        advanceUntilIdle()
        assertEquals(listOf("connecting", "unauthorized:user1"), events.log)
        assertEquals(1, server.urls.size)
    }

    @Test
    fun aDisconnectDuringOpenClosesTheOpenedStream() = runTest {
        val stream = Lines(mutableListOf("data: notification"))
        lateinit var client: SseClient
        val server = Server(mutableListOf({ client.disconnect(); SseOpen.Stream(stream) }))
        val events = Events()
        client = SseClient(CoroutineScope(StandardTestDispatcher(testScheduler)), server, "https://app.tuta.com", events, { true }, { 90 },
            io = StandardTestDispatcher(testScheduler))
        client.connect(target)
        advanceUntilIdle()
        assertTrue(stream.closed)
        assertEquals(listOf("connecting"), events.log)
        assertEquals(1, server.urls.size)
        assertFalse(client.running)
    }

    @Test
    fun aSecondUserKeepsTheConnectionAndANewIdentifierRestartsIt() = runTest {
        val server = Server(mutableListOf({ SseOpen.Stream(Lines(mutableListOf())) }))
        val events = Events()
        events.connect = false
        val client = SseClient(CoroutineScope(StandardTestDispatcher(testScheduler)), server, "https://app.tuta.com", events, { true }, { 90 },
            io = StandardTestDispatcher(testScheduler))
        client.connect(SseTarget("identifier", listOf("user1")))
        client.connect(SseTarget("identifier", listOf("user1", "user2")))
        advanceUntilIdle()
        assertEquals(listOf("connecting", "stopped"), events.log)
        client.connect(SseTarget("other", listOf("user1")))
        advanceUntilIdle()
        assertEquals(4, events.log.size)
        client.disconnect()
        client.networkAvailable()
        advanceUntilIdle()
        assertEquals(4, events.log.size)
    }
}
