package org.evoleq.breed.bridge

import java.time.Clock
import java.util.concurrent.atomic.AtomicBoolean

internal class StatusRelay(private val route: ResponderRoute, private val clock: Clock) {
    private val busy = AtomicBoolean()

    fun status(takeClient: () -> AuthenticatedResponder?): PingResult<WorkstationStatus> = transport {
        if (!busy.compareAndSet(false, true)) return@transport PingResult.Rejected(PingFailure.BUSY)
        try {
            val client = takeClient() ?: return@transport PingResult.Rejected(PingFailure.OFFLINE)
            client.use { responder ->
                val socket = responder.claim(route, clock)
                socket.soTimeout = 5_000
                socket.outputStream.writeStatusRequest(route.target)
                val requested = socket.inputStream.readStatusRequest()
                if (requested != route.target) return@transport PingResult.Rejected(PingFailure.WRONG_CLIENT)
                val reply = socket.inputStream.readStatusReply()
                if (reply.client != route.target) return@transport PingResult.Rejected(PingFailure.WRONG_CLIENT)
                if (reply.observedAt > clock.instant()) return@transport PingResult.Rejected(PingFailure.INVALID_OBSERVATION_TIME)
                PingResult.Accepted(reply)
            }
        } finally {
            busy.set(false)
        }
    }
}