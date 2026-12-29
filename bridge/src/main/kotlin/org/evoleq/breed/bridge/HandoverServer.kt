package org.evoleq.breed.bridge

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpHandler
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsExchange
import com.sun.net.httpserver.HttpsParameters
import com.sun.net.httpserver.HttpsServer
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Path
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.time.Clock
import java.util.HexFormat
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLPeerUnverifiedException

private const val maximumRequestBytes = 66 * 1024

/** Terminates mutual TLS itself, because the client certificate decides who is speaking. */
internal class HandoverServer(
    private val identity: HandoverIdentity, directory: Path, clock: Clock, address: InetSocketAddress, log: HandoverLog
) : AutoCloseable {
    private val store = MailboxStore(directory, clock)
    // A stalled handshake occupies a worker. The image bounds connections and request time, see compose.handover.yaml.
    private val workers = Executors.newCachedThreadPool()
    private val cleanup = Executors.newSingleThreadScheduledExecutor()
    private val server = try {
        HttpsServer.create(address, 8)
    } catch (failure: Exception) {
        store.close()
        throw failure
    }

    init {
        server.httpsConfigurator = object : HttpsConfigurator(identity.tls) {
            override fun configure(parameters: HttpsParameters) =
                parameters.setSSLParameters(sslContext.defaultSSLParameters.apply {
                    needClientAuth = true
                    protocols = arrayOf("TLSv1.3")
                })
        }
        server.executor = workers
        server.createContext("/", HandoverHttp(identity, store, clock, log))
        cleanup.scheduleWithFixedDelay(store::removeExpired, 1, 1, TimeUnit.HOURS)
        server.start()
    }

    val port get() = server.address.port

    override fun close() {
        server.stop(1)
        cleanup.shutdownNow()
        workers.shutdown()
        workers.awaitTermination(5, TimeUnit.SECONDS)
        store.close()
    }
}

/** Translates each action into the mailbox rules. It neither decides nor starts anything itself. */
private class HandoverHttp(
    private val identity: HandoverIdentity, private val store: MailboxStore, private val clock: Clock, private val log: HandoverLog
) : HttpHandler {
    override fun handle(exchange: HttpExchange) {
        val certificate = (exchange as HttpsExchange).certificate()
        val participant = certificate?.let(identity::participant)
        var outcome = "FAILED"
        try {
            exchange.use {
                outcome = when {
                    participant == null -> it.answer(403, "UNKNOWN_PARTICIPANT")
                    !certificate.isCurrent() -> it.answer(403, "CERTIFICATE_NOT_VALID_NOW")
                    else -> it.route(participant)
                }
            }
        } catch (_: StorageFailure) {
            outcome = "STORAGE_FAILED"
        } catch (_: IOException) {
            // A change may be stored. The client can repeat the same request safely. See OrderId.
            outcome = "CONNECTION_LOST"
        } finally {
            if (participant == null) log.refused(certificate) else log.answered(participant, exchange.action(), outcome)
        }
    }

    /** Returns the outcome for the log. */
    private fun HttpExchange.route(participant: ClientId): String {
        val path = requestURI.toString()
        return try {
            when {
                requestMethod == "POST" && path == "/v1/orders" -> {
                    val order = readOrder(readBody())
                    val result = store.change { box, now -> box.submit(identity.roster, participant, order, newReference(), now) }
                    acknowledgeOrder(result, participant, order.id)
                }
                requestMethod == "POST" && path == "/v1/follow-ups" -> {
                    val next = readFollowUp(readBody())
                    val result = store.change { box, now -> box.followUp(identity.roster, participant, next, newReference(), now) }
                    acknowledgeOrder(result, participant, next.id)
                }
                requestMethod == "GET" && path == "/v1/orders" ->
                    publish(openOrders(participant)) { orders -> orders.joinToString("") { it.summary() }.toByteArray() }
                requestMethod == "GET" && path.startsWith("/v1/orders/") -> {
                    val reference = Reference(path.removePrefix("/v1/orders/"))
                    publish(openOrders(participant).single { it.reference == reference }) { it.toDocument().encode() }
                }
                requestMethod == "POST" && path == "/v1/reports" -> {
                    val report = readReport(readBody())
                    acknowledge(store.change { box, now -> box.report(identity.roster, participant, report, now) })
                }
                requestMethod == "GET" && path.startsWith("/v1/reports/") -> {
                    val id = OrderId(path.removePrefix("/v1/reports/"))
                    publishStatus(store.read { box, now -> box.status(identity.roster, participant, id, now) })
                }
                else -> answer(404, "UNKNOWN_ACTION")
            }
        } catch (_: IllegalArgumentException) {
            answer(400, "INVALID_MESSAGE")
        }
    }

    private fun openOrders(participant: ClientId) =
        store.read { box, now -> box.openOrders(identity.roster, participant, now) }

    /** The TLS layer has verified possession of the key. */
    private fun HttpsExchange.certificate(): X509Certificate? = try {
        sslSession.peerCertificates.first() as X509Certificate
    } catch (_: SSLPeerUnverifiedException) {
        null
    }

    /** Checked for each request, because a connection can outlive its certificate. */
    private fun X509Certificate.isCurrent() = isValidAt(clock.instant())

    private fun HttpExchange.readBody(): ByteArray {
        require("Transfer-Encoding" !in requestHeaders && "Content-Encoding" !in requestHeaders)
        val size = requireNotNull(requestHeaders["Content-Length"]?.singleOrNull()?.toIntOrNull())
        require(size in 1..maximumRequestBytes)
        return requestBody.readNBytes(size).also { require(it.size == size) }
    }

    private fun HttpExchange.acknowledge(result: HandoverResult<Mailbox>) = publish(result) { ByteArray(0) }

    /** Names the target of the stored order, not of the request, so that the sender can notice a mistake. */
    private fun HttpExchange.acknowledgeOrder(result: HandoverResult<Mailbox>, participant: ClientId, id: OrderId) =
        publish(result) { box ->
            // The order is already stored, so a missing one is a defect here and not an invalid message.
            checkNotNull(box.sent(participant, id)) { "An accepted order must be in the mailbox" }.order.target().toByteArray()
        }

    private fun HttpExchange.publishStatus(result: HandoverResult<HandoverStatus>): String {
        if (result is HandoverResult.Accepted) {
            responseHeaders.set("Superseded", result.value.superseded.toString())
            if (result.value.report == null) {
                sendResponseHeaders(204, -1)
                return "NO_REPORT"
            }
        }
        return publish(result) { checkNotNull(it.report).toDocument().encode() }
    }

    private fun <T> HttpExchange.publish(result: HandoverResult<T>, encode: (T) -> ByteArray): String = when (result) {
        is HandoverResult.Accepted -> "OK".also { send(200, encode(result.value)) }
        is HandoverResult.Rejected -> answer(result.reason.status(), result.reason.name)
    }

    private fun HttpExchange.answer(status: Int, reason: String) = reason.also { send(status, "$it\n".toByteArray()) }

    private fun HttpExchange.send(status: Int, body: ByteArray) {
        responseHeaders.set("Cache-Control", "no-store")
        responseHeaders.set("Content-Type", "text/plain; charset=utf-8")
        sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
        if (body.isNotEmpty()) responseBody.use { it.write(body) }
    }
}

/** A fixed word per action. The path itself comes from the sender and does not belong into the log. */
private fun HttpExchange.action(): String {
    val path = requestURI.toString()
    return when {
        requestMethod == "POST" && path == "/v1/orders" -> "send"
        requestMethod == "POST" && path == "/v1/follow-ups" -> "follow-up"
        requestMethod == "GET" && path == "/v1/orders" -> "inbox"
        requestMethod == "GET" && path.startsWith("/v1/orders/") -> "show"
        requestMethod == "POST" && path == "/v1/reports" -> "report"
        requestMethod == "GET" && path.startsWith("/v1/reports/") -> "result"
        else -> "unknown"
    }
}

private val random = SecureRandom()

private fun newReference() = Reference(HexFormat.of().formatHex(ByteArray(16).also(random::nextBytes)))

private fun OpenOrder.summary() =
    "${reference.value} ${order.pullRequest.repository}#${order.pullRequest.number} ${order.commit.value}\n"

private fun ReviewOrder.target() =
    "${pullRequest.repository}#${pullRequest.number} ${reviewer.value} ${commit.value}\n"

private fun <T> HandoverResult<List<T>>.single(matches: (T) -> Boolean): HandoverResult<T> = when (this) {
    is HandoverResult.Rejected -> this
    is HandoverResult.Accepted -> value.find(matches)?.let { HandoverResult.Accepted(it) }
        ?: HandoverResult.Rejected(HandoverFailure.UNKNOWN_ORDER)
}

private fun HandoverFailure.status() = when (this) {
    HandoverFailure.UNKNOWN_PARTICIPANT, HandoverFailure.WRONG_ROLE -> 403
    HandoverFailure.UNKNOWN_ORDER -> 404
    HandoverFailure.UNKNOWN_REVIEWER, HandoverFailure.INVALID_EXPIRY -> 400
    HandoverFailure.MAILBOX_FULL -> 429
    HandoverFailure.CONFLICTING_REPEAT, HandoverFailure.WRONG_COMMIT, HandoverFailure.SUPERSEDED -> 409
}
