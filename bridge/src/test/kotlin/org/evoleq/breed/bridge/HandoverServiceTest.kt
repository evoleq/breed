package org.evoleq.breed.bridge

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Collections
import java.util.HexFormat

private const val id = "order-0001"
private val commit = "a".repeat(40)
private val newCommit = "b".repeat(40)

/** Real mutual TLS on loopback, real files and the same client as the command line. */
internal class HandoverServiceTest {
    private val server = Identity("server")
    private val implementor = Identity("implementor")
    private val otherImplementor = Identity("other")
    private val reviewer = Identity("reviewer")
    private val stranger = Identity("stranger")
    private val everyone = mapOf("copilot.implementor" to implementor, "claude.reviewer" to reviewer)

    fun reviewCompletesAcrossARestart() = inDirectory { data ->
        serving(data) { port ->
            call(port, implementor, "result", id).expect(1, "UNKNOWN_ORDER")
            send(port).expect(0)
            send(port).expect(0)
            call(port, implementor, "result", id).expect(3)
            check(Regex("[0-9a-f]{32} example/project#7 $commit\n").matches(call(port, reviewer, "inbox").output))
        }
        serving(data) { port ->
            val shown = call(port, reviewer, "show", reference(port)).output
            check("commit: $commit\n" in shown && shown.endsWith("\n\nBitte prüfen.\nNur lesen."))
            call(port, reviewer, "report", reference(port), commit, "NO_BLOCKING_FINDINGS", input = "Geprüft.").expect(0)
        }
        serving(data) { port ->
            val result = call(port, implementor, "result", id).expect(0).output
            check(result.substringAfter('\n') == "commit: $commit\noutcome: NO_BLOCKING_FINDINGS\n\nGeprüft.")
            check(call(port, reviewer, "inbox").output.isEmpty())
        }
    }

    fun followUpKeepsThePullRequestAcrossARestart() = inDirectory { data ->
        val next = "b".repeat(40)
        fun followUp(port: Int, previous: String = id) =
            call(port, implementor, "follow-up", "order-0002", previous, next, input = "Behoben.")
        serving(data) { port ->
            followUp(port).expect(1, "UNKNOWN_ORDER")
            send(port).expect(0)
            followUp(port).expect(0)
            followUp(port).expect(0)
            call(port, reviewer, "follow-up", "order-0003", id, next, input = "ok").expect(1, "WRONG_ROLE")
        }
        serving(data) { port ->
            check(Regex("[0-9a-f]{32} example/project#7 $next\n").matches(call(port, reviewer, "inbox").output))
            check("replaced by a newer one" in call(port, implementor, "result", id).expect(3).errors)
        }
    }

    fun printedTargetRevealsAWrongPreviousOrder() = inDirectory { data ->
        serving(data) { port ->
            send(port, "order-0001", "1").expect(0).printed("example/project#1 claude $commit\n")
            send(port, "order-0002", "2").expect(0).printed("example/project#2 claude $commit\n")
            // Meant for pull request 1, but names the order for pull request 2.
            continueReview(port, "order-0003", previous = "order-0002").expect(0).printed("example/project#2 claude $newCommit\n")
            val open = call(port, reviewer, "inbox").expect(0).output.trim().lines().map { it.substringAfter(' ') }
            check(open == listOf("example/project#1 $commit", "example/project#2 $newCommit"))
            // The correction needs a new order identifier.
            continueReview(port, "order-0003", previous = "order-0001").expect(1, "CONFLICTING_REPEAT").printed("")
            continueReview(port, "order-0004", previous = "order-0001").expect(0).printed("example/project#1 claude $newCommit\n")
        }
    }

    fun repeatedOrderPrintsTheSameTargetAndChangesNothing() = inDirectory { data ->
        fun first(port: Int) = send(port, "order-0001", "1").expect(0).printed("example/project#1 claude $commit\n")
        fun second(port: Int) =
            continueReview(port, "order-0002", previous = "order-0001").expect(0).printed("example/project#1 claude $newCommit\n")
        fun repeatBoth(port: Int) {
            val stored = Files.readAllBytes(data.resolve("mailbox"))
            val open = call(port, reviewer, "inbox").expect(0).output
            first(port)
            second(port)
            check(call(port, reviewer, "inbox").expect(0).output == open)
            check(Files.readAllBytes(data.resolve("mailbox")).contentEquals(stored))
        }
        serving(data) { port ->
            first(port)
            second(port)
            // Neither repeated order is the newest one.
            send(port, "order-0003", "2").expect(0)
            repeatBoth(port)
        }
        serving(data) { port -> repeatBoth(port) }
    }

    fun refusalPrintsNoTarget() = inDirectory { data ->
        serving(data) { port ->
            send(port).expect(0)
            send(port, number = "8").expect(1, "CONFLICTING_REPEAT").printed("")
            continueReview(port, "order-0002", previous = "order-0009").expect(1, "UNKNOWN_ORDER").printed("")
            send(port, "order-0003", sender = reviewer).expect(1, "WRONG_ROLE").printed("")
            continueReview(port, "order-0003", previous = id, sender = reviewer).expect(1, "WRONG_ROLE").printed("")
        }
    }

    fun targetsOfOtherSendersStayHidden() = inDirectory { data ->
        serving(data, everyone + ("gemini.implementor" to otherImplementor)) { port ->
            // The second round repeats both orders.
            repeat(2) {
                send(port, id, "1").expect(0).printed("example/project#1 claude $commit\n")
                send(port, id, "2", otherImplementor).expect(0).printed("example/project#2 claude $commit\n")
            }
            send(port, "order-0002", "3", otherImplementor).expect(0)
            continueReview(port, "order-0003", previous = "order-0002").expect(1, "UNKNOWN_ORDER").printed("")
        }
    }

    fun missingTargetIsStatedClearly() = servingWithoutTargets { port ->
        val notice = "Accepted, but the server did not say where the order went. Ask the reviewer to check with inbox."
        send(port).expect(0, notice).printed("")
        continueReview(port, "order-0002", previous = id).expect(0, notice).printed("")
        val report = call(port, reviewer, "report", "f".repeat(32), commit, "INCOMPLETE", input = "ok")
        val inbox = call(port, reviewer, "inbox")
        listOf(report, inbox).forEach { check(it.expect(0).printed("").errors.isEmpty()) }
    }

    fun certificateDecidesTheRole() = inDirectory { data ->
        serving(data) { port ->
            send(port).expect(0)
            call(port, implementor, "inbox").expect(1, "WRONG_ROLE")
            call(port, implementor, "report", reference(port), commit, "NO_BLOCKING_FINDINGS", input = "ok").expect(1, "WRONG_ROLE")
            call(port, reviewer, "report", reference(port), "b".repeat(40), "INCOMPLETE", input = "ok").expect(1, "WRONG_COMMIT")
            call(port, stranger, "inbox").expect(4)
        }
    }

    fun removedParticipantIsBlockedAndOthersContinue() = inDirectory { data ->
        serving(data) { port -> send(port).expect(0) }
        serving(data, everyone - "claude.reviewer") { port ->
            call(port, reviewer, "inbox").expect(4)
            call(port, implementor, "result", id).expect(3)
        }
    }

    fun clientRefusesAnotherServer() = inDirectory { data ->
        serving(data) { port -> call(port, reviewer, "inbox", trusting = stranger).expect(4) }
    }

    fun stalledConnectionsDoNotBlockParticipants() = inDirectory { data ->
        serving(data) { port ->
            // The first bytes of a TLS handshake, so that the server starts reading and has to wait.
            val stalled = List(40) {
                Socket(InetAddress.getLoopbackAddress(), port).apply { getOutputStream().write(byteArrayOf(22, 3, 1)) }
            }
            try {
                val started = System.nanoTime()
                call(port, reviewer, "inbox").expect(0)
                check(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(4)) { "Stalled connections delay others" }
            } finally {
                stalled.forEach { it.close() }
            }
        }
    }

    fun damagedOrSharedMailboxStopsTheStart() = inDirectory { data ->
        serving(data) { port ->
            send(port).expect(0)
            check(runCatching { MailboxStore(data, Clock.systemUTC()) }.isFailure)
        }
        val file = data.resolve("mailbox")
        val intact = Files.readAllBytes(file)
        listOf(intact.copyOf(intact.size - 1), intact + 0, ByteArray(0), ByteArray(8) { -1 }).forEach { damaged ->
            Files.write(file, damaged)
            check(runCatching { MailboxStore(data, Clock.systemUTC()).close() }.exceptionOrNull() is IOException)
            check(Files.readAllBytes(file).contentEquals(damaged))
        }
        Files.write(file, intact)
        MailboxStore(data, Clock.systemUTC()).close()
    }

    fun failedSaveIsNeitherAcknowledgedNorVisible() = inDirectory { data ->
        serving(data) { port ->
            Files.createDirectory(data.resolve("mailbox.pending"))
            send(port).expect(4).printed("")
            check(call(port, reviewer, "inbox").output.isEmpty())
            Files.delete(data.resolve("mailbox.pending"))
            send(port).expect(0)
        }
    }

    fun startSucceedsWhenExpiredOrdersCannotBeRemoved() = inDirectory { data ->
        serving(data) { port ->
            send(port).expect(0)
            // Stands for a full disk: the new file cannot be written.
            Files.createDirectory(data.resolve("mailbox.pending"))
        }
        val stored = Files.readAllBytes(data.resolve("mailbox"))
        MailboxStore(data, Clock.offset(Clock.systemUTC(), Duration.ofDays(5))).use { store ->
            val open = store.read { box, now -> box.openOrders(identity(everyone).roster, ClientId("claude"), now) }
            check(open == HandoverResult.Accepted(emptyList<OpenOrder>())) { "An expired order is visible" }
        }
        check(Files.readAllBytes(data.resolve("mailbox")).contentEquals(stored))
    }

    fun logNamesParticipantActionAndOutcomeButNoContent() = inDirectory { data ->
        val lines = Collections.synchronizedList(mutableListOf<String>())
        serving(data, log = lines::add) { port ->
            send(port).expect(0)
            call(port, implementor, "result", id).expect(3)
            call(port, implementor, "inbox").expect(1, "WRONG_ROLE")
            call(port, reviewer, "show", "f".repeat(32)).expect(1, "UNKNOWN_ORDER")
            Files.createDirectory(data.resolve("mailbox.pending"))
            send(port, "order-0002", "8").expect(4)
            Files.delete(data.resolve("mailbox.pending"))
            call(port, stranger, "inbox").expect(4)
        }
        val fingerprint = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(stranger.certificate.encoded))
        val expected = listOf(
            "copilot send OK", "copilot result NO_REPORT", "copilot inbox WRONG_ROLE", "claude show UNKNOWN_ORDER",
            "copilot send STORAGE_FAILED", "- refused UNKNOWN_CERTIFICATE $fingerprint"
        )
        check(lines.map { it.substringAfter(' ') }.distinct() == expected) { "Unexpected log: $lines" }
    }

    fun strangersCannotFillTheLog() {
        var now = Instant.parse("2026-01-01T00:00:00Z")
        val clock = object : Clock() {
            override fun instant() = now
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: ZoneId) = this
        }
        val lines = mutableListOf<String>()
        val log = HandoverLog(clock, lines::add)
        repeat(500) { log.refused(stranger.certificate) }
        check(lines.size == 10)
        log.answered(ClientId("claude"), "inbox", "OK")
        check(lines.last() == "2026-01-01T00:00:00Z claude inbox OK")
        now += Duration.ofMinutes(1)
        log.refused(stranger.certificate)
        check(lines.size == 13 && lines[11].endsWith("- refused 490 more"))
    }

    fun expiredCertificatesAreNamed() = inDirectory { data ->
        val inHundredDays = Clock.offset(Clock.systemUTC(), Duration.ofDays(100))
        serving(data) { port ->
            call(port, reviewer, "inbox", clock = inHundredDays).expect(4, "The server certificate is not valid now").printed("")
            call(port, reviewer, "inbox", clock = Clock.offset(Clock.systemUTC(), Duration.ofDays(70)))
                .expect(0, "The own certificate expires at")
            check(call(port, reviewer, "inbox").expect(0).errors.isEmpty())
        }
        serving(data, clock = inHundredDays) { port -> call(port, reviewer, "inbox").expect(1, "CERTIFICATE_NOT_VALID_NOW") }
    }

    fun participantFilesAreChecked() {
        invalid { identity(emptyMap()) }
        invalid { identity(mapOf("claude.admin" to reviewer)) }
        invalid { identity(mapOf("claude.reviewer" to reviewer, "claude.implementor" to implementor)) }
        invalid { identity(mapOf("claude.reviewer" to reviewer, "copilot.implementor" to reviewer)) }
        invalid { identity(mapOf("claude.reviewer" to server)) }
    }

    fun malformedMessagesAreRefused() {
        val order = "order: $id\nreviewer: claude\nrepository: a/b\npull-request: 1\ncommit: $commit\nexpires-at: 2026-01-01T00:00:00Z\n\nText"
        check(readOrder(order.toByteArray()).toDocument().encode().contentEquals(order.toByteArray()))
        listOf(
            "", "Text", order.replace("order: ", "id: "), order.replace("pull-request: 1", "pull-request: x"),
            order.replace("repository: a/b\n", ""), order.replace("\n\n", "\nextra: 1\n\n"), order.replace("2026-01-01T", "2026-13-01T")
        ).forEach { invalid { readOrder(it.toByteArray()) } }
        invalid { readOrder(order.toByteArray() + byteArrayOf(-1)) }
        call(1, implementor, "report", "f".repeat(32), commit, "APPROVED", input = "ok").expect(2)
        val next = "order: $id\nprevious: order-0000\ncommit: $commit\nexpires-at: 2026-01-01T00:00:00Z\n\nText"
        check(readFollowUp(next.toByteArray()).toDocument().encode().contentEquals(next.toByteArray()))
        invalid { readFollowUp(next.replace("\n\n", "\npull-request: 2\n\n").toByteArray()) }
        call(1, implementor, "follow-up", id, "order-0000", "abc", input = "ok").expect(2)
        call(1, implementor, "merge", id).expect(2)
    }

    private fun reference(port: Int) = call(port, reviewer, "inbox").expect(0).output.substringBefore(' ')

    private fun send(port: Int, order: String = id, number: String = "7", sender: Identity = implementor) =
        call(port, sender, "send", order, "claude", "example/project", number, commit, input = "Bitte prüfen.\nNur lesen.")

    private fun continueReview(port: Int, order: String, previous: String, sender: Identity = implementor) =
        call(port, sender, "follow-up", order, previous, newCommit, input = "Behoben.")

    private class Outcome(val status: Int, val output: String, val errors: String) {
        fun expect(expected: Int, reason: String = "") = apply {
            check(status == expected && reason in errors) { "Expected $expected $reason, got $status $output $errors" }
        }

        /** The complete standard output. Empty means that no target was printed. */
        fun printed(expected: String) = apply {
            check(output == expected) { "Expected output '$expected', got '$output'" }
        }
    }

    private fun call(port: Int, participant: Identity, vararg command: String, input: String = "", trusting: Identity = server,
        clock: Clock = Clock.systemUTC()): Outcome {
        val credentials = inDirectory { participant.mount(it, trusting.certificate); BridgeIdentity.load(it) }
        val output = ByteArrayOutputStream()
        val errors = ByteArrayOutputStream()
        val status = HandoverClient(credentials, URI("https://127.0.0.1:$port"), clock)
            .run(command.toList(), input.byteInputStream(), PrintStream(output), PrintStream(errors))
        return Outcome(status, output.toString(Charsets.UTF_8), errors.toString(Charsets.UTF_8))
    }

    private fun serving(
        data: Path, participants: Map<String, Identity> = everyone, clock: Clock = Clock.systemUTC(),
        log: (String) -> Unit = {}, scenario: (Int) -> Unit
    ) {
        val lines = HandoverLog(clock, log)
        HandoverServer(identity(participants, lines), data, clock, InetSocketAddress(InetAddress.getLoopbackAddress(), 0), lines)
            .use { scenario(it.port) }
    }

    /** Accepts everything with an empty answer, as servers did before they named the target. */
    private fun servingWithoutTargets(scenario: (Int) -> Unit) {
        val older = HttpsServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        older.httpsConfigurator = HttpsConfigurator(identity(everyone).tls)
        older.createContext("/") { exchange ->
            exchange.requestBody.readAllBytes()
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }
        older.start()
        try { scenario(older.address.port) } finally { older.stop(0) }
    }

    private fun identity(participants: Map<String, Identity>, log: HandoverLog = HandoverLog(Clock.systemUTC()) {}) = inDirectory { directory ->
        server.mount(directory, server.certificate)
        val files = Files.createDirectory(directory.resolve("participants"))
        participants.forEach { (name, participant) -> Files.write(files.resolve("$name.pem"), participant.certificate.encoded) }
        HandoverIdentity.load(directory, log)
    }

    private fun <T> inDirectory(use: (Path) -> T): T {
        val directory = Files.createTempDirectory("handover-test-")
        return try { use(directory) } finally { directory.toFile().deleteRecursively() }
    }

    val scenarios = listOf(
        ::reviewCompletesAcrossARestart, ::followUpKeepsThePullRequestAcrossARestart,
        ::printedTargetRevealsAWrongPreviousOrder, ::repeatedOrderPrintsTheSameTargetAndChangesNothing, ::refusalPrintsNoTarget,
        ::targetsOfOtherSendersStayHidden, ::missingTargetIsStatedClearly,
        ::certificateDecidesTheRole, ::removedParticipantIsBlockedAndOthersContinue,
        ::clientRefusesAnotherServer, ::stalledConnectionsDoNotBlockParticipants, ::damagedOrSharedMailboxStopsTheStart,
        ::failedSaveIsNeitherAcknowledgedNorVisible, ::startSucceedsWhenExpiredOrdersCannotBeRemoved,
        ::logNamesParticipantActionAndOutcomeButNoContent, ::strangersCannotFillTheLog, ::expiredCertificatesAreNamed,
        ::participantFilesAreChecked, ::malformedMessagesAreRefused
    )
}
