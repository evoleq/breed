package org.evoleq.breed.pilot

import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import java.nio.file.*
import java.time.Instant

/** Synthetic helper tests. Neither pilot(), provider environments, nor application commands run. */
private class Fixture : AutoCloseable {
    val root = Files.createTempDirectory("breed77-synthetic-pilot-helper-")
    val events = mutableListOf<String>()
    var failPrepare = false
    var failConfirm = false
    var expectedBefore = localBytesHash(byteArrayOf())
    val hook = object : LocalFileCapture {
        override fun recover(name: String, currentSha256: String?) { events += "recover:$name" }
        override fun prepare(name: String, beforeSha256: String?, candidate: Path, revision: Long?, phase: String?): CaptureToken {
            events += "prepare:$name"
            check(Files.size(candidate) > 0)
            if (name == "role-settings.log") {
                check(expectedBefore == beforeSha256)
                // The producer still owns this lock. Do not reopen that inode here.
            } else check(!Files.exists(root.resolve(name)))
            if (failPrepare) error("Invented preparation failure")
            return CaptureToken(name)
        }
        override fun committed(token: CaptureToken) {
            check(Files.size(root.resolve(token.id)) > 0)
            events += "confirmed:${token.id}"
            if (failConfirm) error("Invented confirmation failure")
        }
    }
    fun choice(capture: LocalFileCapture? = hook, model: String = "invented-small") {
        // Compute before the producer opens/locks the log. Never reopen that inode from a callback.
        expectedBefore = localFileHash(root.resolve("role-settings.log")) ?: localBytesHash(byteArrayOf())
        recordChoice(root, "reviewer", 7, AgentChoice(Provider.CODEX, model, "low"), "Invented reason", Instant.EPOCH, capture)
    }
    fun reject(capture: LocalFileCapture? = hook) = RejectedReplyFiles(root, capture).keep(
        Claim("invented-dispatch", 7, Participant("invented-reviewer", Role.REVIEWER), "invented-runner"),
        AgentOutput(Command.Propose("Invented invalid reply")), "Invented rejection")
    override fun close() { root.toFile().deleteRecursively() }
}
private fun choicesCaptureBeforeAppendAndAfterSync() = Fixture().use { f ->
    f.choice()
    check(f.events == listOf("recover:role-settings.log", "prepare:role-settings.log", "confirmed:role-settings.log"))
    val bytes = Files.readAllBytes(f.root.resolve("role-settings.log")); f.events.clear(); f.choice()
    check(f.events == listOf("recover:role-settings.log") && bytes.contentEquals(Files.readAllBytes(f.root.resolve("role-settings.log"))))
    f.events.clear(); f.failPrepare = true
    check(runCatching { f.choice(model = "invented-large") }.exceptionOrNull() is CapturePreparationFailed)
    check(bytes.contentEquals(Files.readAllBytes(f.root.resolve("role-settings.log"))))
}
private fun rejectedEvidenceUsesSeparatePrecommitBoundary() = Fixture().use { f ->
    f.reject()
    val name = "rejected-replies/reviewer-7-invented-dispatch.txt"
    check(f.events == listOf("recover:$name", "prepare:$name", "confirmed:$name"))
    check(Files.exists(f.root.resolve(".rejected-capture.lock")))
}
private fun failuresDistinguishPublicationFromPreparation() {
    Fixture().use { f ->
        f.failPrepare = true
        check(runCatching { f.reject() }.exceptionOrNull() is CapturePreparationFailed)
        check(!Files.exists(f.root.resolve("rejected-replies/reviewer-7-invented-dispatch.txt")))
    }
    Fixture().use { f ->
        f.failConfirm = true
        check(runCatching { f.choice() }.exceptionOrNull() is CaptureConfirmationRequired)
        check(Files.size(f.root.resolve("role-settings.log")) > 0)
    }
}
private fun disabledHelpersPreserveOriginalBehavior() = Fixture().use { f ->
    f.choice(null); f.reject(null)
    check(f.events.isEmpty() && !Files.exists(f.root.resolve(".rejected-capture.lock")))
    check(Files.readString(f.root.resolve("role-settings.log")).contains("invented-small"))
}
private fun reentrantSupplementalWriterIsRejectedBeforeOpeningLockInode() {
    withSupplementalCaptureWriter {
        check(runCatching { withSupplementalCaptureWriter { error("must not run") } }.exceptionOrNull() is CaptureRecoveryRequired)
    }
}
fun main() {
    val checks = listOf(::choicesCaptureBeforeAppendAndAfterSync, ::rejectedEvidenceUsesSeparatePrecommitBoundary,
        ::failuresDistinguishPublicationFromPreparation, ::disabledHelpersPreserveOriginalBehavior,
        ::reentrantSupplementalWriterIsRejectedBeforeOpeningLockInode)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS pilot capture helpers: ${checks.size} synthetic scenarios; no application or providers")
}
