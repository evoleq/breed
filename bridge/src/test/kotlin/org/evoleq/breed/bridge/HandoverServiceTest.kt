package org.evoleq.breed.bridge

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Duration

private const val id = "order-0001"
private val commit = "a".repeat(40)

/** Real mutual TLS on loopback, real files and the same client as the command line. */
internal class HandoverServiceTest {
    private val server = Identity("server")
    private val implementor = Identity("implementor")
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
            send(port).expect(4)
            check(call(port, reviewer, "inbox").output.isEmpty())
            Files.delete(data.resolve("mailbox.pending"))
            send(port).expect(0)
        }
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

    private fun send(port: Int) =
        call(port, implementor, "send", id, "claude", "example/project", "7", commit, input = "Bitte prüfen.\nNur lesen.")

    private class Outcome(val status: Int, val output: String, val errors: String) {
        fun expect(expected: Int, reason: String = "") = apply {
            check(status == expected && reason in errors) { "Expected $expected $reason, got $status $output $errors" }
        }
    }

    private fun call(port: Int, participant: Identity, vararg command: String, input: String = "", trusting: Identity = server): Outcome {
        val credentials = inDirectory { participant.mount(it, trusting.certificate); BridgeIdentity.load(it) }
        val output = ByteArrayOutputStream()
        val errors = ByteArrayOutputStream()
        val status = HandoverClient(credentials, URI("https://127.0.0.1:$port"), Clock.systemUTC())
            .run(command.toList(), input.byteInputStream(), PrintStream(output), PrintStream(errors))
        return Outcome(status, output.toString(Charsets.UTF_8), errors.toString(Charsets.UTF_8))
    }

    private fun serving(data: Path, participants: Map<String, Identity> = everyone, scenario: (Int) -> Unit) =
        HandoverServer(identity(participants), data, Clock.systemUTC(), InetSocketAddress(InetAddress.getLoopbackAddress(), 0))
            .use { scenario(it.port) }

    private fun identity(participants: Map<String, Identity>) = inDirectory { directory ->
        server.mount(directory, server.certificate)
        val files = Files.createDirectory(directory.resolve("participants"))
        participants.forEach { (name, participant) -> Files.write(files.resolve("$name.pem"), participant.certificate.encoded) }
        HandoverIdentity.load(directory)
    }

    private fun <T> inDirectory(use: (Path) -> T): T {
        val directory = Files.createTempDirectory("handover-test-")
        return try { use(directory) } finally { directory.toFile().deleteRecursively() }
    }

    val scenarios = listOf(
        ::reviewCompletesAcrossARestart, ::followUpKeepsThePullRequestAcrossARestart, ::certificateDecidesTheRole, ::removedParticipantIsBlockedAndOthersContinue,
        ::clientRefusesAnotherServer, ::stalledConnectionsDoNotBlockParticipants, ::damagedOrSharedMailboxStopsTheStart,
        ::failedSaveIsNeitherAcknowledgedNorVisible, ::participantFilesAreChecked, ::malformedMessagesAreRefused
    )
}
