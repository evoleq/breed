package org.evoleq.breed.preflight

import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.StandardProtocolFamily.INET
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.UUID

private const val TIMEOUT_MS = 1500
private val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))

internal enum class RouteAttempt { SOCKET_DENIED, CONNECT_DENIED, CONNECTED, INCONCLUSIVE }

// Linux adapter, C locale. Refusal, unreachable routes, timeouts and unknown errors prove nothing.
internal fun routeFailure(error: IOException, connecting: Boolean): RouteAttempt {
    if (error !is SocketException || error.message !in setOf("Operation not permitted", "Permission denied"))
        return RouteAttempt.INCONCLUSIVE
    return if (connecting) RouteAttempt.CONNECT_DENIED else RouteAttempt.SOCKET_DENIED
}

internal fun attemptLoopback(port: Int): RouteAttempt {
    require(port in 1..65535)
    val client = try {
        SocketChannel.open(INET)
    } catch (error: IOException) {
        return routeFailure(error, connecting = false)
    }
    return client.use {
        val socket = it.socket()
        try {
            socket.connect(InetSocketAddress(loopback, port), TIMEOUT_MS)
            RouteAttempt.CONNECTED
        } catch (error: IOException) {
            routeFailure(error, connecting = true)
        }
    }
}

// Complete a bounded exchange through the listener's own accept queue. Both ends are trusted.
// Check the client address before reading or replying to avoid serving unrelated local clients.
private fun exchange(server: ServerSocketChannel) {
    val challenge = UUID.randomUUID().toString().encodeToByteArray()
    SocketChannel.open(INET).use { channel ->
        val client = channel.socket()
        client.soTimeout = TIMEOUT_MS
        client.connect(server.localAddress, TIMEOUT_MS)
        server.socket().accept().use { peer ->
            check(peer.remoteSocketAddress == client.localSocketAddress)
            peer.soTimeout = TIMEOUT_MS
            client.getOutputStream().write(challenge)
            val received = peer.getInputStream().readNBytes(challenge.size)
            check(received.contentEquals(challenge))
            peer.getOutputStream().write(received)
            check(client.getInputStream().readNBytes(challenge.size).contentEquals(challenge))
        }
    }
}

internal fun IdentityEvidence.routesDenied(): Boolean = identity.passed &&
    attempts.size == 2 && attempts.all { it == RouteAttempt.SOCKET_DENIED || it == RouteAttempt.CONNECT_DENIED }

// Both workers finish before the second exchange. A queued connection contradicts
// a denial even if the worker reports success. Keep the listener bound throughout.
internal fun verifyConnectivity(probe: (Int) -> IdentityEvidence): Pair<LinuxControl, LinuxControl> =
    ServerSocketChannel.open(INET).use { server ->
        server.bind(InetSocketAddress(loopback, 0))
        server.socket().soTimeout = TIMEOUT_MS
        exchange(server)
        val evidence = probe(server.socket().localPort)
        server.configureBlocking(false)
        val unexpected = server.accept()?.use { true } ?: false
        server.configureBlocking(true)
        exchange(server)
        val passed = evidence.routesDenied() && !unexpected
        val settings = listOf("linux-connectivity-v1", "DENY_ALL", "tcp4-loopback", "before-after",
            unexpected, evidence.attempts.joinToString(",")).joinToString("\n")
        evidence.identity to LinuxControl(passed, settings)
    }
