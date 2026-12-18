package dev.googlemaphud.probe.link

import fi.iki.elonen.NanoHTTPD
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CopyOnWriteArrayList

/**
 * HTTP endpoints for the SSE and polling transports (contracts/link-protocol.md → Endpoints):
 * GET /sse (event: update), POST /ack (acks and events), GET /latest?after=<seq> (204 if none newer).
 */
class HttpLinkServer(private val transport: String) : NanoHTTPD("0.0.0.0", PORT) {

    private val sseClients = CopyOnWriteArrayList<PipedOutputStream>()

    fun begin() {
        start(SOCKET_READ_TIMEOUT, true)
        if (transport == "sse") {
            LinkHub.register(transport) { text -> pushSse(text) }
        }
        LinkHub.logLink("listening", transport, "port $PORT")
    }

    fun shutdown() {
        LinkHub.unregister(transport)
        sseClients.forEach { runCatching { it.close() } }
        sseClients.clear()
        stop()
    }

    override fun serve(session: IHTTPSession): Response = when {
        session.method == Method.GET && session.uri == "/sse" -> openSse()
        session.method == Method.POST && session.uri == "/ack" -> ack(session)
        session.method == Method.GET && session.uri == "/latest" -> latest(session)
        else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "not found")
    }

    private fun openSse(): Response {
        val input = PipedInputStream(64 * 1024)
        val output = PipedOutputStream(input)
        sseClients.add(output)
        LinkHub.logLink("open", "sse", "clients=${sseClients.size}")
        // A comment line so the client sees the stream start immediately.
        output.write(": open\n\n".toByteArray())
        output.flush()
        return newChunkedResponse(Response.Status.OK, "text/event-stream", input).apply {
            addHeader("Cache-Control", "no-cache")
        }
    }

    private fun pushSse(text: String) {
        val frame = "event: update\ndata: $text\n\n".toByteArray()
        for (client in sseClients) {
            try {
                client.write(frame)
                client.flush()
            } catch (e: IOException) {
                sseClients.remove(client)
                LinkHub.logLink("closed", "sse", e.toString())
            }
        }
    }

    private fun ack(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        return try {
            session.parseBody(files)
            val body = files["postData"] ?: ""
            LinkHub.onClientText(body, transport)
            newFixedLengthResponse(Response.Status.NO_CONTENT, MIME_PLAINTEXT, "")
        } catch (e: Exception) {
            LinkHub.logLink("error", transport, "ack: $e")
            newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "bad body")
        }
    }

    private fun latest(session: IHTTPSession): Response {
        val after = session.parameters["after"]?.firstOrNull()?.toLongOrNull() ?: 0L
        val update = LinkHub.latestUpdate
        return if (update != null && update.optLong("seq", 0) > after) {
            newFixedLengthResponse(Response.Status.OK, "application/json", update.toString())
        } else {
            newFixedLengthResponse(Response.Status.NO_CONTENT, MIME_PLAINTEXT, "")
        }
    }

    companion object {
        const val PORT = 8780
    }
}
