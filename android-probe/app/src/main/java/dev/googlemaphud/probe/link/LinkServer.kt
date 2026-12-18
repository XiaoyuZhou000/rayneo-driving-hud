package dev.googlemaphud.probe.link

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.DefaultSSLWebSocketServerFactory
import org.java_websocket.server.WebSocketServer
import java.math.BigInteger
import java.net.InetSocketAddress
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.security.auth.x500.X500Principal

/**
 * WebSocket server for the probe link (contracts/link-protocol.md → Endpoints).
 * `ws` listens on 0.0.0.0:8765, the TLS fallback `wss` on 0.0.0.0:8766 (research.md R2).
 */
class LinkServer private constructor(port: Int, private val transport: String) :
    WebSocketServer(InetSocketAddress("0.0.0.0", port)) {

    init {
        isReuseAddr = true
        connectionLostTimeout = 10
    }

    override fun onStart() {
        LinkHub.register(transport) { text -> broadcast(text) }
        LinkHub.logLink("listening", transport, "port ${address.port}")
    }

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
        if (handshake.resourceDescriptor.substringBefore('?') != "/link") {
            conn.close(4004, "unknown path")
            return
        }
        LinkHub.logLink("open", transport, conn.remoteSocketAddress?.toString() ?: "")
    }

    override fun onClose(conn: WebSocket, code: Int, reason: String?, remote: Boolean) {
        LinkHub.logLink("closed", transport, "code=$code remote=$remote reason=${reason ?: ""}")
    }

    override fun onMessage(conn: WebSocket, message: String) {
        LinkHub.onClientText(message, transport)
    }

    override fun onError(conn: WebSocket?, ex: Exception) {
        LinkHub.logLink("error", transport, ex.toString())
    }

    fun shutdown() {
        LinkHub.unregister(transport)
        try { stop(1000) } catch (_: Exception) { }
    }

    companion object {
        const val WS_PORT = 8765
        const val WSS_PORT = 8766
        private const val KEY_ALIAS = "phase0-probe-wss"

        fun plain(): LinkServer = LinkServer(WS_PORT, "ws")

        /** TLS server using a self-signed EC key kept in AndroidKeyStore. Throws if TLS is unavailable. */
        fun tls(): LinkServer {
            val server = LinkServer(WSS_PORT, "wss")
            server.setWebSocketFactory(DefaultSSLWebSocketServerFactory(sslContext()))
            return server
        }

        /** SHA-256 fingerprint (lowercase hex) of the self-signed certificate, for webSocketTrust. */
        fun certificateSha256(): String? = try {
            ensureKey()
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val cert = ks.getCertificate(KEY_ALIAS)
            MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                .joinToString("") { "%02x".format(it) }
        } catch (e: Exception) { null }

        private fun sslContext(): SSLContext {
            ensureKey()
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            kmf.init(ks, null)
            return SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, null, null) }
        }

        private fun ensureKey() {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) return
            val now = System.currentTimeMillis()
            val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(
                    KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256,
                    KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512,
                )
                .setCertificateSubject(X500Principal("CN=phase0-probe"))
                .setCertificateSerialNumber(BigInteger.valueOf(now))
                .setCertificateNotBefore(Date(now - 86_400_000L))
                .setCertificateNotAfter(Date(now + 365L * 86_400_000L))
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                initialize(spec)
                generateKeyPair()
            }
        }
    }
}
