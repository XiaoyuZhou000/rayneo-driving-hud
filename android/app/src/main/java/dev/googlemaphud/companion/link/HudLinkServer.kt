package dev.googlemaphud.companion.link

import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executor

/**
 * Loopback WebSocket server for the HUD (contracts/hud-link.md → Endpoint; research R7).
 *
 * - Binds to 127.0.0.1 only, never 0.0.0.0, so the speed stream can't be reached from the
 *   local network (spec FR-013). IPv4 explicitly: `InetAddress.getLoopbackAddress()` returned
 *   the IPv6 `::1` on the test phone, which the HUD's `ws://127.0.0.1` can't reach.
 * - One HUD at a time: a new connection replaces the old one.
 * - Callbacks run on [callbacks] (the service's main thread), so the session logic stays
 *   single-threaded.
 *
 * Adapted from the Phase 0 probe's LinkServer / LinkHub.
 */
class HudLinkServer(
    private val listener: Listener,
    private val callbacks: Executor,
    private val monoMs: () -> Long,
    port: Int = PORT,
) : WebSocketServer(InetSocketAddress(LOOPBACK_V4, port)) {

    interface Listener {
        fun onConnected()
        fun onMessage(message: Incoming, receivedMonoMs: Long)
        fun onDisconnected(detail: String)
        fun onServerError(detail: String)
    }

    @Volatile private var current: WebSocket? = null

    init {
        isReuseAddr = true
        // Library-level ping/pong timeout; the session's own ack timeout (5 s) is stricter.
        connectionLostTimeout = 10
    }

    override fun onStart() {}

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
        if (handshake.resourceDescriptor.substringBefore('?') != PATH) {
            conn.close(4004, "unknown path")
            return
        }
        val previous = current
        current = conn
        previous?.close(4001, "replaced by a new HUD connection")
        callbacks.execute { listener.onConnected() }
    }

    override fun onClose(conn: WebSocket, code: Int, reason: String?, remote: Boolean) {
        if (conn !== current) return
        current = null
        callbacks.execute { listener.onDisconnected("close $code ${reason ?: ""}".trim()) }
    }

    override fun onMessage(conn: WebSocket, message: String) {
        if (conn !== current) return
        val at = monoMs()
        val parsed = HudMessages.parse(message)
        callbacks.execute { listener.onMessage(parsed, at) }
    }

    override fun onError(conn: WebSocket?, ex: Exception) {
        // conn == null means the server itself failed (for example, the port is taken).
        if (conn == null) callbacks.execute { listener.onServerError(ex.toString()) }
    }

    val hasClient: Boolean get() = current?.isOpen == true

    /** Sends one frame to the current HUD. Returns false if no HUD is connected. */
    fun send(text: String): Boolean {
        val c = current ?: return false
        return try {
            c.send(text)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun shutdown() {
        try { stop(1000) } catch (_: Exception) { }
    }

    companion object {
        const val PORT = 8765
        val LOOPBACK_V4: InetAddress = InetAddress.getByAddress("localhost", byteArrayOf(127, 0, 0, 1))
        const val PATH = "/hud"
    }
}
