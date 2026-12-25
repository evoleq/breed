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
    private val relay = PingRelay(route.channel, clock)

    fun revoke() = relay.revoke()

    fun ping(caller: SSLSocket, takeClient: () -> SSLSocket?): PingResult<PingReply> = transport {
        caller.use {
            relay.ping(
                authorize = {
                    caller.authenticate(route.gateway, route.caller, outbound = false, clock)
                    caller.inputStream.readCall()
                },
                takeClient = {
                    takeClient()?.let { AuthenticatedResponder(it, route.channel, clock) }
                },
                publish = { caller.outputStream.writeReply(it) }
            )
        }
    }
}

/** Both adapters use one decision, one slot and one challenge per authorized call. */
internal class PingRelay(private val route: ResponderRoute, private val clock: Clock) {
    private enum class State { IDLE, PENDING, COMMITTED, REVOKED }
    private val state = AtomicReference(State.IDLE)
    private val random = SecureRandom()

    fun revoke() { state.set(State.REVOKED) }

    fun ping(
        authorize: () -> PingCall,
        takeClient: () -> AuthenticatedResponder?,
        publish: (PingReply) -> Unit
    ): PingResult<PingReply> = transport {
        if (!state.compareAndSet(State.IDLE, State.PENDING))
            return@transport Rejected(if (state.get() == State.REVOKED) REVOKED else BUSY)
        try {
            val call = authorize()
            if (!route.policy.permits(call.target)) return@transport Rejected(CLIENT_NOT_ALLOWED)
            if (state.get() == State.REVOKED) return@transport Rejected(REVOKED)

            val client = takeClient() ?: return@transport Rejected(OFFLINE)
            val verified = when (val result = client.use { challenge(it.claim(route, clock)) }) {
                is Rejected -> return@transport result
                is Accepted -> result.value
            }

            // Commit once, before publication. Revocation that won the race stays terminal.
            if (!state.compareAndSet(State.PENDING, State.COMMITTED)) return@transport Rejected(REVOKED)
            val reply = verified.copy(nonce = call.nonce)
            publish(reply)
            Accepted(reply)
        } finally {
            state.updateAndGet { if (it == State.REVOKED) it else State.IDLE }
        }
    }

    private fun challenge(client: SSLSocket): PingResult<PingReply> {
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
internal fun answerConnection(
    endpoint: LocalEndpoint, socket: SSLSocket, clock: Clock, waitMillis: Int = 5_000
): PingResult<PingReply> = transport {
    socket.use {
        socket.authenticate(endpoint.identity, endpoint.gateway, outbound = true, clock)
        socket.soTimeout = waitMillis
        val fields = socket.inputStream.readFrameFields()
        when (fields.firstOrNull()) {
            "CHALLENGE/1" -> {
                if (fields.size != 5) return@transport Rejected(INVALID_FRAME)
                val request = try {
                    PingRequest(ClientId(fields[1]), Nonce(fields[2]), java.time.Instant.parse(fields[3]), java.time.Instant.parse(fields[4]))
                } catch (_: Exception) {
                    return@transport Rejected(INVALID_FRAME)
                }
                val result = answerPing(endpoint.config, request, clock.instant())
                if (result is Accepted) socket.outputStream.writeReply(result.value)
                result
            }
            "STATUS/1" -> {
                if (fields.size != 2) return@transport Rejected(INVALID_FRAME)
                val target = try { ClientId(fields[1]) } catch (_: Exception) { return@transport Rejected(INVALID_FRAME) }
                if (target != endpoint.config.client) return@transport Rejected(WRONG_CLIENT)
                socket.outputStream.writeStatusReply(localWorkstationStatus(endpoint.config.client, clock.instant()))
                Accepted(PingReply(endpoint.config.client, Nonce("status"), clock.instant()))
            }
            else -> Rejected(INVALID_FRAME)
        }
    }
}

internal fun answerOnce(
    endpoint: LocalEndpoint, socket: SSLSocket, clock: Clock, waitMillis: Int = 5_000
): PingResult<PingReply> = transport {
    socket.use {
        socket.authenticate(endpoint.identity, endpoint.gateway, outbound = true, clock)
        socket.soTimeout = waitMillis
        val request = socket.inputStream.readChallenge()
        val result = answerPing(endpoint.config, request, clock.instant())
        if (result is Accepted) socket.outputStream.writeReply(result.value)
        result
    }
}