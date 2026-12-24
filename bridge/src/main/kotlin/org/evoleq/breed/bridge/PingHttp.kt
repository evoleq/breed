package org.evoleq.breed.bridge

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import java.io.IOException
import java.security.MessageDigest

/** One operator-provisioned caller. Its token is never a route or an MCP argument. */
internal class PingToken(secret: String) {
    init { require(Regex("[0-9a-f]{64}").matches(secret)) }
    private val expected = "Bearer $secret".toByteArray()

    fun accepts(values: List<String>?): Boolean {
        val candidate = values?.singleOrNull() ?: return false
        return MessageDigest.isEqual(expected, candidate.toByteArray())
    }
}

/** Internal HTTP only. The trusted ingress must terminate HTTPS before forwarding. */
internal class PingHttp(
    private val token: PingToken,
    private val target: ClientId,
    private val relay: PingRelay,
    private val takeClient: () -> AuthenticatedResponder?
) : HttpHandler {
    override fun handle(exchange: HttpExchange) {
        try {
            exchange.use { it.handlePing() }
        } catch (_: IOException) {
            // A response may have been committed. Never retry a call on client disconnect.
        }
    }

    private fun HttpExchange.handlePing() {
        responseHeaders.set("Cache-Control", "no-store")
        responseHeaders.set("Connection", "close")
        if (requestURI.toString() != "/v1/ping") return reject(404)
        if (requestMethod != "POST") {
            responseHeaders.set("Allow", "POST")
            return reject(405)
        }
        if (!token.accepts(requestHeaders["Authorization"])) {
            responseHeaders.set("WWW-Authenticate", "Bearer")
            return reject(401)
        }
        if (requestHeaders["Content-Type"]?.singleOrNull() != "text/plain") return reject(415)
        val nonce = readNonce() ?: return reject(400)
        val result = relay.ping({ PingCall(target, nonce) }, takeClient) { publish(it) }
        if (result is PingResult.Rejected && responseCode == -1) {
            reject(when (result.reason) {
                PingFailure.BUSY -> 409
                PingFailure.OFFLINE, PingFailure.REVOKED -> 503
                PingFailure.TIMEOUT -> 504
                else -> 502
            })
        }
    }

    private fun HttpExchange.readNonce(): Nonce? {
        if ("Transfer-Encoding" in requestHeaders || "Content-Encoding" in requestHeaders) return null
        val size = requestHeaders["Content-Length"]?.singleOrNull()?.toIntOrNull() ?: return null
        if (size !in 1..128) return null
        val bytes = requestBody.readNBytes(size)
        if (bytes.size != size) return null
        return try {
            Nonce(String(bytes, Charsets.US_ASCII))
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun HttpExchange.reject(status: Int) = sendResponseHeaders(status, -1)

    private fun HttpExchange.publish(reply: PingReply) {
        // Nonce is restricted to ASCII letters, digits, "_" and "-". Instant is UTC.
        val json = """{"status":"ok","via":"bridge","nonce":"${reply.nonce.value}","observedAt":"${reply.observedAt}"}"""
        val bytes = json.toByteArray()
        responseHeaders.set("Content-Type", "application/json")
        sendResponseHeaders(200, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }
}
