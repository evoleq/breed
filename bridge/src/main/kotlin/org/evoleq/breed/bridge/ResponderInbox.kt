package org.evoleq.breed.bridge

import java.io.IOException
import java.net.ServerSocket
import java.net.SocketException
import java.time.Clock
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket

/** Authentication precedes admission. No pending slot can contain a raw socket. */
internal class AuthenticatedResponder(
    private val socket: SSLSocket,
    route: ResponderRoute,
    clock: Clock,
    private val timers: ScheduledExecutorService? = null
) : AutoCloseable {
    private var deadline: ScheduledFuture<*>? = null
    val closed get() = socket.isClosed

    init {
        try {
            expireAfter(6)
            socket.authenticate(route.gateway, route.responder, outbound = false, clock)
            expireAfter(45)
        } catch (failure: Exception) {
            close()
            throw failure
        }
    }

    fun claim(route: ResponderRoute, clock: Clock): SSLSocket {
        expireAfter(6)
        socket.checkIdentity(route.gateway, route.responder, clock)
        return socket
    }

    private fun expireAfter(seconds: Long) {
        deadline?.cancel(false)
        try {
            deadline = timers?.schedule({ socket.close() }, seconds, TimeUnit.SECONDS)
        } catch (_: RejectedExecutionException) {
            throw SocketException("Gateway stopping")
        }
    }

    override fun close() {
        deadline?.cancel(false)
        socket.close()
    }
}

/** One accept loop, one waiting peer. Only an authenticated replacement displaces it. */
internal class ResponderInbox(
    private val route: ResponderRoute,
    private val clock: Clock,
    private val timers: ScheduledExecutorService
) : AutoCloseable {
    private var stopped = false
    private var waiting: AuthenticatedResponder? = null

    fun listen(listener: ServerSocket) {
        while (!listener.isClosed) {
            val socket = try {
                listener.accept() as SSLSocket
            } catch (failure: IOException) {
                if (listener.isClosed) return
                throw failure
            }
            val result = transport { PingResult.Accepted(AuthenticatedResponder(socket, route, clock, timers)) }
            if (result is PingResult.Accepted) replace(result.value)?.closeQuietly()
        }
    }

    @Synchronized private fun replace(next: AuthenticatedResponder?): AuthenticatedResponder? {
        if (stopped) return next
        val old = waiting
        waiting = next
        return old
    }

    fun take(): AuthenticatedResponder? = replace(null)?.takeUnless { it.closed }

    @Synchronized internal fun ready() = waiting?.closed == false

    override fun close() {
        val peer = synchronized(this) {
            val last = replace(null)
            stopped = true
            last
        }
        peer?.closeQuietly()
    }

    private fun AuthenticatedResponder.closeQuietly() {
        try { close() } catch (_: IOException) { /* Already detached. */ }
    }
}
