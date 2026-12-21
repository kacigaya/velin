package app.velin.core.notifications

import kotlin.random.Random
import kotlinx.coroutines.*

internal data class SseTarget(val identifier: String, val users: List<String>)

/**
 * Upstream SseClient.kt. The read timeout is 1.2 times the heartbeat timeout, so a silent connection fails and
 * reconnects after a random wait. After [RECONNECT_ATTEMPTS] failures in a row, or without a network, it stops until
 * [networkAvailable] or the next [connect].
 */
internal class SseClient(
    private val scope: CoroutineScope,
    private val server: PushServer,
    private val origin: String,
    private val listener: Listener,
    private val hasNetwork: () -> Boolean,
    private val timeoutSeconds: () -> Long,
    private val random: Random = Random.Default,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    interface Listener {
        /** False skips this connect and stops. */
        fun onConnecting(): Boolean
        /** The first line arrived. */
        fun onEstablished()
        fun onLine(line: SseLine)
        /** The server refused the connection for [target]. Upstream then forgets the user. */
        fun onUnauthorized(target: SseTarget)
        fun onStopped()
    }

    private var target: SseTarget? = null
    private var job: Job? = null
    @Volatile private var stream: SseStream? = null

    val running: Boolean @Synchronized get() = job?.isActive == true

    /** SseClient.kt:45-67: restart only when the request changes. More users keep the connection. */
    @Synchronized fun connect(next: SseTarget) {
        val previous = target
        target = next
        if (running && previous?.identifier == next.identifier && previous.users.firstOrNull() == next.users.firstOrNull()) return
        restart()
    }

    @Synchronized fun disconnect() {
        target = null
        job?.cancel()
        job = null
        stream?.close()
    }

    @Synchronized fun networkAvailable() {
        if (!running && target != null) restart()
    }

    private fun restart() {
        job?.cancel()
        stream?.close()
        val current = target ?: return
        job = scope.launch { run(current) }
    }

    private suspend fun run(target: SseTarget) {
        var failures = 0
        val url = SseProtocol.url(origin, SseProtocol.body(target.identifier, target.users.take(1), random))
        while (true) {
            if (!listener.onConnecting()) { listener.onStopped(); return }
            val timeout = timeoutSeconds()
            var late: SseOpen? = null
            val opened = try { withContext(io) { server.open(url, timeout).also { late = it } } }
                catch (e: CancellationException) { (late as? SseOpen.Stream)?.stream?.close(); throw e }
                catch (_: Exception) { SseOpen.Failed }
            when (opened) {
                SseOpen.Unauthorized -> { listener.onUnauthorized(target); return }
                SseOpen.Failed -> {}
                is SseOpen.Stream -> try {
                    stream = opened.stream
                    currentCoroutineContext().ensureActive()
                    withContext(io) {
                        var established = false
                        while (true) {
                            val line = opened.stream.readLine() ?: break
                            failures = 0
                            if (!established) { established = true; listener.onEstablished() }
                            listener.onLine(SseProtocol.parse(line))
                        }
                    }
                } catch (e: CancellationException) { throw e
                } catch (_: Exception) {
                } finally {
                    opened.stream.close()
                    stream = null
                }
            }
            currentCoroutineContext().ensureActive()
            if (++failures > RECONNECT_ATTEMPTS || !hasNetwork()) { listener.onStopped(); return }
            delay(SseProtocol.reconnectDelaySeconds(timeout, random) * 1000)
        }
    }

    companion object {
        const val RECONNECT_ATTEMPTS = 3
    }
}
