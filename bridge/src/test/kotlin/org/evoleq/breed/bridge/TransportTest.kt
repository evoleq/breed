package org.evoleq.breed.bridge

import java.security.cert.CertificateExpiredException
import javax.net.ssl.SSLSocket
import org.evoleq.breed.bridge.PingFailure.*
import org.evoleq.breed.bridge.PingResult.Accepted
import org.evoleq.breed.bridge.PingResult.Rejected

/** Shared TLS material only. Every scenario has its own route lifetime and fresh sockets. */
internal class TransportTest {
    private val net = Loopback()
    private val route = net.route
    private val clock = net.clock

    fun distinctCurrentIdentitiesAreRequired() {
        invalid { GatewayRoute(route.target, route.gateway, route.caller, route.caller, clock.instant()) }
        invalid { LocalEndpoint(net.local.config, route.gateway, route.gateway, clock.instant()) }
        val afterExpiry = route.caller.notAfter.toInstant().plusSeconds(1)
        try {
            LocalEndpoint(net.local.config, route.caller, route.gateway, afterExpiry)
            error("Expired certificate accepted")
        } catch (_: CertificateExpiredException) {
            // Expected before a socket is acquired.
        }
    }

    fun callerAndResponderSeeDifferentNonces() {
        val gateway = PingGateway(route, clock)
        val (clientView, call) = net.exchange(gateway)
        val fromClient = accepted(clientView)
        val expected = fromClient.copy(nonce = Nonce("call-1"))
        check(fromClient.nonce != expected.nonce)
        check(accepted(call.atGateway) == expected)
        check(accepted(call.atCaller) == expected)
    }

    fun missingCredentialOrWrongRoleStopsBeforeClientAccess() {
        net.call(PingGateway(route, clock), asCaller = net.anonymousTls).denied(UNAUTHENTICATED)
        net.call(PingGateway(route, clock), asCaller = net.clientTls).denied(UNAUTHENTICATED)
    }

    fun callerCertificateCannotAnswerForTheClient() {
        val wrongRole = LocalEndpoint(net.local.config, route.caller, route.gateway, clock.instant())
        val (clientView, call) = net.exchange(PingGateway(route, clock), net.callerTls) {
            answerOnce(wrongRole, it, clock)
        }
        check(clientView is Rejected)
        call.denied(UNAUTHENTICATED)
    }

    fun invalidActionTargetAndOversizedInputStopBeforeClientAccess() {
        val gateway = PingGateway(route, clock)
        net.call(gateway, "PING/1 other call-1\n").denied(CLIENT_NOT_ALLOWED)
        for (frame in listOf(
            "CONFIG/1 test-client call-1\n", "PING/1 test-client invalid!\n",
            "PING/1 test-client a b\n", "PING/1  test-client a\n", "x".repeat(321)
        )) net.call(gateway, frame).denied(INVALID_FRAME)
    }

    fun offlineAfterSuccessHasNoCachedAnswer() {
        val gateway = PingGateway(route, clock)
        accepted(net.exchange(gateway).second.atCaller)
        net.call(gateway) { null }.denied(OFFLINE)
    }

    fun oldReplyFailsOnANewConnectionEvenWithTheSameCallerNonce() {
        val gateway = PingGateway(route, clock)
        val (first, original) = net.exchange(gateway)
        accepted(original.atCaller)
        val replay = accepted(first)
        val (_, second) = net.exchange(gateway) { socket ->
            respond(socket) { request ->
                check(request.nonce != replay.nonce)
                replay
            }
        }
        second.denied(WRONG_NONCE)
        accepted(net.exchange(gateway).second.atCaller)
    }

    fun localPolicyCanRefuseAnAuthenticatedGateway() {
        val other = LocalEndpoint(ClientConfig(ClientId("other")), route.responder, route.gateway, clock.instant())
        val (clientView, call) = net.exchange(PingGateway(route, clock)) { answerOnce(other, it, clock) }
        rejected(clientView, WRONG_CLIENT)
        call.denied(DISCONNECTED)
    }

    fun malformedReplyReleasesTheSlot() {
        val gateway = PingGateway(route, clock)
        val (_, call) = net.exchange(gateway) { socket ->
            readRequest(socket)
            socket.outputStream.write("PONG/1 test-client test invalid-time\n".toByteArray())
            socket.outputStream.flush()
            Rejected(INVALID_FRAME)
        }
        call.denied(INVALID_FRAME)
        accepted(net.exchange(gateway).second.atCaller)
    }

    fun stalledResponderTimesOutAndReleasesTheSlot() {
        val gateway = PingGateway(route, clock)
        val (_, call) = net.exchange(gateway) { socket ->
            readRequest(socket)
            socket.soTimeout = 10_000
            check(socket.inputStream.read() == -1)
            Rejected(DISCONNECTED)
        }
        call.denied(TIMEOUT)
        accepted(net.exchange(gateway).second.atCaller)
    }

    fun concurrentCallIsBusyAndRevocationWinsBeforePublication() {
        val gateway = PingGateway(route, clock)
        val (_, inFlight) = net.exchange(gateway) { socket ->
            respond(socket) { request ->
                net.call(gateway).denied(BUSY)
                gateway.revoke()
                accepted(answerPing(net.local.config, request, clock.instant()))
            }
        }
        inFlight.denied(REVOKED)
        net.call(gateway).denied(REVOKED)
    }

    private fun readRequest(socket: SSLSocket): PingRequest {
        socket.authenticate(route.responder, route.gateway, outbound = true, clock)
        return socket.inputStream.readChallenge()
    }

    private fun respond(socket: SSLSocket, answer: (PingRequest) -> PingReply): PingResult<PingReply> {
        val reply = answer(readRequest(socket))
        socket.outputStream.writeReply(reply)
        return Accepted(reply)
    }

    private fun CallOutcome.denied(reason: PingFailure) {
        rejected(atGateway, reason)
        check(atCaller is Rejected) { "Caller saw an answer after rejection" }
    }
}
