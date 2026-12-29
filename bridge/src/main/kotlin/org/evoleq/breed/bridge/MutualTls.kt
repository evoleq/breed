package org.evoleq.breed.bridge

import java.io.IOException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.time.Clock
import java.time.Instant
import java.util.Date
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket

/** Operator-provided leaf certificates. Private keys stay in the host's JSSE context. */
internal class ResponderRoute(
    val target: ClientId,
    val gateway: X509Certificate,
    val responder: X509Certificate,
    at: Instant
) {
    val policy = ServerConfig(listOf(target))
    init { validatePins(at, gateway, responder) }
}

internal class GatewayRoute(
    val target: ClientId,
    val gateway: X509Certificate,
    val caller: X509Certificate,
    val responder: X509Certificate,
    at: Instant
) {
    val channel = ResponderRoute(target, gateway, responder, at)
    init { validatePins(at, gateway, caller, responder) }
}

internal class LocalEndpoint(
    val config: ClientConfig,
    val identity: X509Certificate,
    val gateway: X509Certificate,
    at: Instant
) {
    init { validatePins(at, identity, gateway) }
}

private fun validatePins(at: Instant, vararg pins: X509Certificate) {
    require(pins.map { it.publicKey }.distinct().size == pins.size) { "Roles must use distinct keys" }
    pins.forEach { it.checkValidity(Date.from(at)) }
}

internal fun X509Certificate.isValidAt(at: Instant) = !at.isBefore(notBefore.toInstant()) && !at.isAfter(notAfter.toInstant())

/** Takes a fresh, connected socket from the host, before any handshake or application I/O. */
internal fun SSLSocket.authenticate(
    local: X509Certificate, peer: X509Certificate, outbound: Boolean, clock: Clock
) {
    if (useClientMode != outbound) throw SSLPeerUnverifiedException("Wrong connection direction")
    soTimeout = 5_000
    enabledProtocols = arrayOf("TLSv1.3")
    if (outbound) sslParameters = sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
    else needClientAuth = true
    startHandshake()
    checkIdentity(local, peer, clock)
}

/** Recheck validity when consuming a connection that was authenticated while idle. */
internal fun SSLSocket.checkIdentity(local: X509Certificate, peer: X509Certificate, clock: Clock) {
    val established = session
    if (established.localCertificates?.firstOrNull() != local || established.peerCertificates.firstOrNull() != peer)
        throw SSLPeerUnverifiedException("Wrong connection identity")
    val now = Date.from(clock.instant())
    local.checkValidity(now)
    peer.checkValidity(now)
}

// Only expected boundary failures become protocol outcomes. Never forward provider diagnostics.
internal fun <T> transport(exchange: () -> PingResult<T>): PingResult<T> = try {
    exchange()
} catch (_: ProtocolException) {
    PingResult.Rejected(PingFailure.INVALID_FRAME)
} catch (_: SocketTimeoutException) {
    PingResult.Rejected(PingFailure.TIMEOUT)
} catch (_: SSLException) {
    PingResult.Rejected(PingFailure.UNAUTHENTICATED)
} catch (_: CertificateException) {
    PingResult.Rejected(PingFailure.UNAUTHENTICATED)
} catch (_: IOException) {
    PingResult.Rejected(PingFailure.DISCONNECTED)
}
