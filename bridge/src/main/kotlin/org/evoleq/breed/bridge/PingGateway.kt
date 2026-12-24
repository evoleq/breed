package org.evoleq.breed.bridge

import java.security.SecureRandom
import java.time.Clock
import java.util.Base64
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLSocket
import org.evoleq.breed.bridge.PingFailure.*
import org.evoleq.breed.bridge.PingResult.Accepted
import org.evoleq.breed.bridge.PingResult.Rejected

/** One operator-owned route. Each call transfers exclusive ownership of fresh sockets. */
internal class PingGateway(private val route: GatewayRoute, private val clock: Clock) {
    private enum class State { IDLE, PENDING, COMMITTED, REVOKED }
    private val state = AtomicReference(State.IDLE)
    private val random = SecureRandom()

    fun revoke() { state.set(State.REVOKED) }

    fun ping(caller: SSLSocket, takeClient: () -> SSLSocket?): PingResult<PingReply> = transport {
        caller.use {
            if (!state.compareAndSet(State.IDLE, State.PENDING))
                return@transport Rejected(if (state.get() == State.REVOKED) REVOKED else BUSY)
            try {
                caller.authenticate(route.gateway, route.caller, outbound = false, clock)
                val call = caller.inputStream.readCall()
                if (!route.policy.permits(call.target)) return@transport Rejected(CLIENT_NOT_ALLOWED)
                if (state.get() == State.REVOKED) return@transport Rejected(REVOKED)

                val client = takeClient() ?: return@transport Rejected(OFFLINE)
                val verified = when (val result = client.use { challenge(it) }) {
                    is Rejected -> return@transport result
                    is Accepted -> result.value
                }

                // Commit once, before publication. Revocation that won the race stays terminal.
                if (!state.compareAndSet(State.PENDING, State.COMMITTED)) return@transport Rejected(REVOKED)
                val reply = verified.copy(nonce = call.nonce)
                caller.outputStream.writeReply(reply)
                Accepted(reply)
            } finally {
                state.updateAndGet { if (it == State.REVOKED) it else State.IDLE }
            }
        }
    }

    private fun challenge(client: SSLSocket): PingResult<PingReply> {
        client.authenticate(route.gateway, route.responder, outbound = false, clock)
        val bytes = ByteArray(32).also(random::nextBytes)
        val nonce = Nonce(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes))
        val now = clock.instant()
        val request = when (val prepared = preparePing(route.policy, route.target, nonce, now, now.plusSeconds(5))) {
            is Rejected -> return prepared
            is Accepted -> prepared.value
        }
        if (state.get() == State.REVOKED) return Rejected(REVOKED)
        client.outputStream.writeChallenge(request)
        val reply = client.inputStream.readReply()
        return verifyPing(route.policy, request, route.target, reply, clock.instant())
    }
}

/** The host dials out. A remote frame has no way to change the local policy. */
internal fun answerOnce(endpoint: LocalEndpoint, socket: SSLSocket, clock: Clock): PingResult<PingReply> =
    transport {
        socket.use {
            socket.authenticate(endpoint.identity, endpoint.gateway, outbound = true, clock)
            val request = socket.inputStream.readChallenge()
            val result = answerPing(endpoint.config, request, clock.instant())
            if (result is Accepted) socket.outputStream.writeReply(result.value)
            result
        }
    }
