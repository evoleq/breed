package org.evoleq.breed.bridge

import java.io.IOException
import java.io.InputStream
import java.io.PrintStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpConnectTimeoutException
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.temporal.ChronoUnit
import javax.net.ssl.SSLParameters

private const val usage = """Usage:
  send ORDER REVIEWER OWNER/REPOSITORY PULL_REQUEST COMMIT   first assignment on standard input
  follow-up ORDER PREVIOUS_ORDER COMMIT                     next assignment for the same pull request and reviewer
  result ORDER                                              report, or exit code 3 while it is missing
  inbox                                                     reference, pull request and commit of open orders
  show REFERENCE                                            one open order
  report REFERENCE COMMIT OUTCOME                               findings on standard input
OUTCOME: NO_BLOCKING_FINDINGS, CHANGES_REQUESTED or INCOMPLETE. ORDER: 8 to 64 of a-z, 0-9 and "-", chosen by the sender."""

/** Includes the TLS handshake. Five seconds were too short on a host with very little CPU time. */
private val connectTimeout = Duration.ofSeconds(15)

private val expiryNotice = Duration.ofDays(30)

/** The server answers these with the target of the stored order. An older server answers with nothing. */
private val targetCommands = setOf("send", "follow-up")

/** One request per call and no polling. Received text goes to standard output and nowhere else. */
internal class HandoverClient(private val identity: BridgeIdentity, private val server: URI, private val clock: Clock) {
    private val http = HttpClient.newBuilder().sslContext(identity.tls)
        .sslParameters(SSLParameters().apply { protocols = arrayOf("TLSv1.3") })
        .version(HttpClient.Version.HTTP_1_1).connectTimeout(connectTimeout)
        .followRedirects(HttpClient.Redirect.NEVER).build()

    /** Returns 0 for success, 1 for a refusal, 2 for wrong usage, 3 for a missing report and 4 if the server is unreachable. */
    fun run(arguments: List<String>, input: InputStream, output: PrintStream, errors: PrintStream): Int {
        val request = try {
            request(arguments, input)
        } catch (invalid: IllegalArgumentException) {
            errors.println(invalid.message)
            return 2
        }
        if (request == null) {
            errors.println(usage)
            return 2
        }
        if (!certificatesAreValid(errors)) return 4
        val response = try {
            http.send(request.timeout(Duration.ofSeconds(30)).build(), BodyHandlers.ofByteArray())
        } catch (_: ConnectException) {
            errors.println("Could not connect to the server. Repeating the same command is safe.")
            return 4
        } catch (_: HttpConnectTimeoutException) {
            errors.println("The connection to the server timed out. Repeating the same command is safe.")
            return 4
        } catch (_: IOException) {
            errors.println("No confirmed answer from the server. Repeating the same command is safe. " +
                "If this happens every time, ask the operator whether your certificate is blocked.")
            return 4
        }
        val status = show(response, output, errors)
        if (response.statusCode() == 200 && response.body().isEmpty() && arguments.first() in targetCommands)
            errors.println("Accepted, but the server did not say where the order went. Ask the reviewer to check with inbox.")
        return status
    }

    /** TLS accepts a pinned server certificate even after it expired, so the dates are checked here. */
    private fun certificatesAreValid(errors: PrintStream): Boolean {
        val now = clock.instant()
        return listOf("server" to identity.peer, "own" to identity.local).all { (owner, certificate) ->
            val end = certificate.notAfter.toInstant()
            certificate.isValidAt(now).also { valid ->
                if (!valid) errors.println("The $owner certificate is not valid now. It is valid from ${certificate.notBefore.toInstant()} to $end. Nothing was sent.")
                else if (end < now + expiryNotice) errors.println("The $owner certificate expires at $end. Ask the operator for a new one.")
            }
        }
    }

    private fun request(arguments: List<String>, input: InputStream): HttpRequest.Builder? = when {
        arguments.firstOrNull() == "send" && arguments.size == 6 -> {
            val (id, reviewer, repository, number, commit) = arguments.drop(1)
            val pullRequest = PullRequest(repository, requireNotNull(number.toIntOrNull()) { "Invalid pull request number" })
            post("/v1/orders", ReviewOrder(OrderId(id), ClientId(reviewer), pullRequest, Commit(commit), input.text(), expiry()).toDocument())
        }
        arguments.firstOrNull() == "follow-up" && arguments.size == 4 -> {
            val (id, previous, commit) = arguments.drop(1)
            post("/v1/follow-ups", FollowUp(OrderId(id), OrderId(previous), Commit(commit), input.text(), expiry()).toDocument())
        }
        arguments.firstOrNull() == "report" && arguments.size == 4 -> {
            val (reference, commit, outcome) = arguments.drop(1)
            val known = requireNotNull(ReviewOutcome.entries.find { it.name == outcome }) { "Invalid outcome" }
            post("/v1/reports", ReviewReport(Reference(reference), Commit(commit), known, input.text()).toDocument())
        }
        arguments == listOf("inbox") -> get("/v1/orders")
        arguments.firstOrNull() == "show" && arguments.size == 2 -> get("/v1/orders/${Reference(arguments[1]).value}")
        arguments.firstOrNull() == "result" && arguments.size == 2 -> get("/v1/reports/${OrderId(arguments[1]).value}")
        else -> null
    }

    /** Midnight in three to four days, so that repeating a command on the same day sends the same order. */
    private fun expiry() = clock.instant().truncatedTo(ChronoUnit.DAYS).plus(Duration.ofDays(4))

    private fun get(path: String) = HttpRequest.newBuilder(server.resolve(path)).GET()
    private fun post(path: String, document: Document) =
        HttpRequest.newBuilder(server.resolve(path)).POST(BodyPublishers.ofByteArray(document.encode()))

    private fun show(response: HttpResponse<ByteArray>, output: PrintStream, errors: PrintStream): Int {
        if (response.headers().firstValue("Superseded").orElse("false") == "true")
            errors.println("This order was replaced by a newer one.")
        return when (response.statusCode()) {
            200 -> 0.also { output.write(response.body()); output.flush() }
            204 -> 3.also { errors.println("No report yet.") }
            else -> 1.also { errors.println("Refused: ${reason(response.body())}") }
        }
    }

    private fun reason(body: ByteArray) = String(body, Charsets.US_ASCII).trim().takeIf { Regex("[A-Z_]{1,40}").matches(it) } ?: "unknown reason"
}

private fun InputStream.text(): String = try {
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(readNBytes(256 * 1024))).toString().replace("\r\n", "\n")
} catch (_: CharacterCodingException) {
    throw IllegalArgumentException("The text must be UTF-8")
}

/** `server` needs its credentials in /run/bridge and a private data directory at /var/lib/bridge-handover. */
internal object HandoverService {
    @JvmStatic
    fun main(arguments: Array<String>) {
        val status = try {
            val credentials = Path.of("/run/bridge")
            if (arguments.toList() == listOf("server")) {
                val log = HandoverLog(Clock.systemUTC(), ::println)
                val server = HandoverServer(HandoverIdentity.load(credentials, log), Path.of("/var/lib/bridge-handover"),
                    Clock.systemUTC(), InetSocketAddress(9444), log)
                Runtime.getRuntime().addShutdownHook(Thread { server.close() })
                Thread.currentThread().join()
                0
            } else {
                val address = URI(requireNotNull(System.getenv("BRIDGE_HANDOVER_SERVER")))
                require(address.scheme == "https" && address.host != null)
                HandoverClient(BridgeIdentity.load(credentials), address, Clock.systemUTC())
                    .run(arguments.toList(), System.`in`, System.out, System.err)
            }
        } catch (_: Exception) {
            System.err.println("Handover stopped. Check address, mounts, identity, participants and mailbox file.")
            1
        }
        kotlin.system.exitProcess(status)
    }
}
