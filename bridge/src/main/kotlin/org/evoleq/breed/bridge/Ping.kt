package org.evoleq.breed.bridge

import java.time.Duration
import java.time.Instant

private val noncePattern = Regex("[A-Za-z0-9_-]{1,128}")
private val maximumLifetime = Duration.ofSeconds(30)

/** Correlation data only; a nonce supplied by a caller does not authenticate it. */
@JvmInline
value class Nonce(val value: String) {
    init { require(noncePattern.matches(value)) { "Invalid ping nonce" } }
}

data class PingRequest(
    val client: ClientId,
    val nonce: Nonce,
    val issuedAt: Instant,
    val deadline: Instant
)

data class PingReply(val client: ClientId, val nonce: Nonce, val observedAt: Instant)

enum class PingFailure {
    CLIENT_NOT_ALLOWED, WRONG_CLIENT, WRONG_NONCE,
    INVALID_TIME_WINDOW, NOT_YET_VALID, EXPIRED, INVALID_OBSERVATION_TIME,
    UNAUTHENTICATED, INVALID_FRAME, OFFLINE, TIMEOUT, DISCONNECTED, BUSY, REVOKED
}

sealed interface PingResult<out T> {
    data class Accepted<out T>(val value: T) : PingResult<T>
    data class Rejected(val reason: PingFailure) : PingResult<Nothing>
}

/** The server prepares a request only for a configured client. */
fun preparePing(
    config: ServerConfig, client: ClientId, nonce: Nonce, now: Instant, deadline: Instant
): PingResult<PingRequest> {
    if (!config.permits(client)) return PingResult.Rejected(PingFailure.CLIENT_NOT_ALLOWED)
    val request = PingRequest(client, nonce, now, deadline)
    timeFailure(request, now)?.let { return PingResult.Rejected(it) }
    return PingResult.Accepted(request)
}

/** The local client checks its own policy before answering. No I/O is performed. */
fun answerPing(config: ClientConfig, request: PingRequest, now: Instant): PingResult<PingReply> {
    if (request.client != config.client) return PingResult.Rejected(PingFailure.WRONG_CLIENT)
    timeFailure(request, now)?.let { return PingResult.Rejected(it) }
    return PingResult.Accepted(PingReply(config.client, request.nonce, now))
}

/**
 * Supply authenticatedPeer from verified credentials, never the payload.
 * This pure check neither authenticates the peer nor consumes a pending request.
 */
fun verifyPing(
    config: ServerConfig, request: PingRequest, authenticatedPeer: ClientId,
    reply: PingReply, now: Instant
): PingResult<PingReply> {
    if (!config.permits(request.client)) return PingResult.Rejected(PingFailure.CLIENT_NOT_ALLOWED)
    if (authenticatedPeer != request.client || reply.client != request.client)
        return PingResult.Rejected(PingFailure.WRONG_CLIENT)
    timeFailure(request, now)?.let { return PingResult.Rejected(it) }
    if (reply.nonce != request.nonce) return PingResult.Rejected(PingFailure.WRONG_NONCE)
    if (reply.observedAt < request.issuedAt || reply.observedAt > now)
        return PingResult.Rejected(PingFailure.INVALID_OBSERVATION_TIME)
    return PingResult.Accepted(reply)
}

/** The permitted time window is [issuedAt, deadline); no implicit clock skew allowance. */
private fun timeFailure(request: PingRequest, now: Instant): PingFailure? = when {
    request.deadline <= request.issuedAt -> PingFailure.INVALID_TIME_WINDOW
    Duration.between(request.issuedAt, request.deadline) > maximumLifetime -> PingFailure.INVALID_TIME_WINDOW
    now < request.issuedAt -> PingFailure.NOT_YET_VALID
    now >= request.deadline -> PingFailure.EXPIRED
    else -> null
}
