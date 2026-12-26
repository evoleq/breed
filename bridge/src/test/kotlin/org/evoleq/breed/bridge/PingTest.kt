package org.evoleq.breed.bridge

import java.time.Instant

private val client = ClientId("client-a")
private val other = ClientId("client-b")
private val nonce = Nonce("example-challenge")
private val issued = Instant.parse("2026-01-01T00:00:00Z")
private val deadline = issued.plusSeconds(10)
private val observed = issued.plusSeconds(1)
private val received = issued.plusSeconds(2)
private val server = ServerConfig(listOf(client))
private val local = ClientConfig(client)

internal fun <T> accepted(result: PingResult<T>): T = when (result) {
    is PingResult.Accepted -> result.value
    is PingResult.Rejected -> error("Expected acceptance, got ${result.reason}")
}

internal fun rejected(result: PingResult<*>, expected: PingFailure) {
    check(result == PingResult.Rejected(expected)) { "Expected $expected, got $result" }
}

internal fun invalid(block: () -> Unit) {
    val failure = runCatching(block).exceptionOrNull()
    check(failure is IllegalArgumentException) { "Expected invalid input" }
}

private fun request() = accepted(preparePing(server, client, nonce, issued, deadline))

private fun pingCompletesWithMatchingClientAndNonce() {
    val request = request()
    val reply = accepted(answerPing(local, request, observed))
    val verified = accepted(verifyPing(server, request, client, reply, received))
    check(verified == PingReply(client, nonce, observed))
}

private fun configurationIsExplicitAndImmutable() {
    invalid { ServerConfig(emptyList()) }
    invalid { ServerConfig(listOf(client, client)) }
    val supplied = mutableListOf(client)
    val config = ServerConfig(supplied)
    supplied.add(other)
    supplied.remove(client)
    check(config.permits(client))
    check(!config.permits(other))
}

private fun invalidIdentifiersAndNoncesAreRejected() {
    listOf("", "../client", "client/a", "a\n", "a".repeat(64), "A").forEach { invalid { ClientId(it) } }
    listOf("", "a b", "a\n", "x".repeat(129)).forEach { invalid { Nonce(it) } }
    check(Nonce("x".repeat(128)).value.length == 128)
}

private fun unconfiguredTargetIsRejected() {
    rejected(preparePing(server, other, nonce, issued, deadline), PingFailure.CLIENT_NOT_ALLOWED)
}

private fun clientCannotBeRetargeted() {
    rejected(answerPing(ClientConfig(other), request(), observed), PingFailure.WRONG_CLIENT)
}

private fun responseMustMatchAuthenticatedPeerAndTarget() {
    val request = request()
    val reply = accepted(answerPing(local, request, observed))
    rejected(verifyPing(server, request, other, reply, received), PingFailure.WRONG_CLIENT)
    rejected(verifyPing(server, request, client, reply.copy(client = other), received), PingFailure.WRONG_CLIENT)
    rejected(verifyPing(ServerConfig(listOf(other)), request, client, reply, received), PingFailure.CLIENT_NOT_ALLOWED)
}

private fun responseMustMatchNonce() {
    val request = request()
    val reply = accepted(answerPing(local, request, observed))
    rejected(verifyPing(server, request, client, reply.copy(nonce = Nonce("different")), received), PingFailure.WRONG_NONCE)
}

private fun timeWindowMustBeBounded() {
    rejected(preparePing(server, client, nonce, issued, issued), PingFailure.INVALID_TIME_WINDOW)
    rejected(preparePing(server, client, nonce, issued, issued.minusSeconds(1)), PingFailure.INVALID_TIME_WINDOW)
    rejected(preparePing(server, client, nonce, issued, issued.plusSeconds(31)), PingFailure.INVALID_TIME_WINDOW)
    accepted(preparePing(server, client, nonce, issued, issued.plusSeconds(30)))
    rejected(answerPing(local, request().copy(deadline = issued.plusSeconds(31)), observed), PingFailure.INVALID_TIME_WINDOW)
}

private fun earlyAndLateMessagesAreRejected() {
    val request = request()
    val reply = accepted(answerPing(local, request, observed))
    rejected(answerPing(local, request, issued.minusNanos(1)), PingFailure.NOT_YET_VALID)
    rejected(answerPing(local, request, deadline), PingFailure.EXPIRED)
    rejected(verifyPing(server, request, client, reply, deadline), PingFailure.EXPIRED)
    accepted(verifyPing(server, request, client, reply, deadline.minusNanos(1)))
}

private fun observationCannotPredateRequestOrFollowReceipt() {
    val request = request()
    val reply = accepted(answerPing(local, request, observed))
    rejected(verifyPing(server, request, client, reply.copy(observedAt = issued.minusNanos(1)), received), PingFailure.INVALID_OBSERVATION_TIME)
    rejected(verifyPing(server, request, client, reply.copy(observedAt = received.plusNanos(1)), received), PingFailure.INVALID_OBSERVATION_TIME)
}

private fun pureVerificationDoesNotConsumeRequest() {
    val request = request()
    val reply = accepted(answerPing(local, request, observed))
    val first = verifyPing(server, request, client, reply, received)
    check(first == PingResult.Accepted(reply))
    check(first == verifyPing(server, request, client, reply, received))
    // The transport must consume a pending request atomically before reporting live success.
}

fun main() {
    val protocol = listOf(
        ::pingCompletesWithMatchingClientAndNonce,
        ::configurationIsExplicitAndImmutable,
        ::invalidIdentifiersAndNoncesAreRejected,
        ::unconfiguredTargetIsRejected,
        ::clientCannotBeRetargeted,
        ::responseMustMatchAuthenticatedPeerAndTarget,
        ::responseMustMatchNonce,
        ::timeWindowMustBeBounded,
        ::earlyAndLateMessagesAreRejected,
        ::observationCannotPredateRequestOrFollowReceipt,
        ::pureVerificationDoesNotConsumeRequest
    )
    runScenarios(protocol)
    val transport = TransportTest()
    val connections = listOf(
        transport::distinctCurrentIdentitiesAreRequired,
        transport::callerAndResponderSeeDifferentNonces,
        transport::missingCredentialOrWrongRoleStopsBeforeClientAccess,
        transport::callerCertificateCannotAnswerForTheClient,
        transport::invalidActionTargetAndOversizedInputStopBeforeClientAccess,
        transport::offlineAfterSuccessHasNoCachedAnswer,
        transport::oldReplyFailsOnANewConnectionEvenWithTheSameCallerNonce,
        transport::localPolicyCanRefuseAnAuthenticatedGateway,
        transport::malformedReplyReleasesTheSlot,
        transport::stalledResponderTimesOutAndReleasesTheSlot,
        transport::concurrentCallIsBusyAndRevocationWinsBeforePublication
    )
    runScenarios(connections)
    val service = ServiceTest()
    val endpoints = listOf(
        service::oneCallerCannotSupplyAnInvalidOrAmbiguousToken,
        service::authorizedPingUsesExactlyOneAuthenticatedConnection,
        service::rejectedPeerCannotReplaceWaitingClient,
        service::stopBreaksTheIdleReadAndPreventsReconnect
    )
    runScenarios(endpoints)
    val handover = handoverScenarios + HandoverServiceTest().scenarios
    runScenarios(handover)
    println("${protocol.size + connections.size + endpoints.size + handover.size} bridge scenarios passed")
}

private fun runScenarios(scenarios: List<kotlin.reflect.KFunction0<Unit>>) {
    scenarios.forEach { scenario ->
        scenario()
        println("PASS ${scenario.name}")
    }
}
