package org.evoleq.breed.pilot

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Evidence
import org.evoleq.breed.runner.AgentOutput
import org.evoleq.breed.runner.Claim
import org.evoleq.breed.runner.RejectedReplies
import org.evoleq.breed.runner.isDisguising
import org.evoleq.breed.runner.*

/** One readable file per rejected dispatch in the private runtime directory. Nothing reads them back. */
internal class RejectedReplyFiles(private val directory: Path, private val capture: LocalFileCapture? = null) : RejectedReplies {
    override fun keep(claim: Claim, reply: AgentOutput, reason: String): String = if (capture == null) keepFile(claim, reply, reason) else
        withSupplementalCaptureWriter {
            java.nio.channels.FileChannel.open(directory.resolve(".rejected-capture.lock"),
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE).use { file ->
                val lock = file.tryLock() ?: throw CaptureRecoveryRequired()
                lock.use { keepFile(claim, reply, reason) }
            }
        }

    private fun keepFile(claim: Claim, reply: AgentOutput, reason: String): String = try {
        val folder = Files.createDirectories(directory.resolve("rejected-replies"))
        val name = "${claim.participant.role.name.lowercase()}-${claim.revision}-${claim.id}.txt"
        // A temporary file is readable only by its owner, and an incomplete one never gets the final name.
        val file = Files.createTempFile(folder, "incomplete-", ".tmp")
        var finished = false
        try {
            // Unlike writeString, this replaces invalid characters instead of failing.
            val bytes = describe(claim, reply, reason).toByteArray()
            if (capture == null) Files.write(file, bytes)
            else java.io.FileOutputStream(file.toFile()).use { out -> out.write(bytes); out.fd.sync() }
            val target = folder.resolve(name)
            val before = if (capture != null) localFileHash(target) else null
            capture?.recoverLocally("rejected-replies/$name", before)
            val token = capture?.prepareLocally("rejected-replies/$name", before, file, claim.revision, "SUPPLEMENTAL")
            Files.move(file, folder.resolve(name))
            if (token != null) capture?.confirmLocally(token)
            finished = true
        } finally { if (capture == null || finished) Files.deleteIfExists(file) }
        "The reply was not accepted. Read it in rejected-replies/$name in runtimeDirectory."
    } catch (failure: IOException) {
        if (capture == null) "The reply was not accepted and could not be kept: $failure"
        else "Rejected evidence persistence failed; local capture recovery is required"
    }
}

private fun describe(claim: Claim, reply: AgentOutput, reason: String): String {
    fun Evidence.text() = "of $commit\nReferences: $references"
    val command = reply.command
    val (content, evidence) = when (command) {
        is Command.Review -> "REVIEW ${command.evidence.text()}\naccepted=${command.accepted}\n\n${command.explanation}" to
            command.evidence
        is Command.Handover -> "HANDOVER ${command.evidence.text()}" to command.evidence
        else -> "$command" to null
    }
    // Selections are still raw if reading the source failed, and otherwise already part of the evidence.
    val selections = (reply.codeSelections + evidence?.code.orEmpty().map { it.selection }).joinToString("\n") {
        "${it.aspect} ${it.path}:${it.firstLine}-${it.lastLine}\n  ${it.note}"
    }
    val messages = reply.messages.joinToString("\n") { "To ${it.to}: ${it.text}" }
    return listOf("NOT ACCEPTED. This reply is no review result and changed nothing in the mission.",
        "Dispatch: ${claim.id}\nReason: $reason", content, "Selected source ranges:\n$selections", "Messages:\n$messages")
        .joinToString("\n\n", postfix = "\n")
        .map { if (it.isDisguising() && it != '\n' && it != '\t') ' ' else it }.joinToString("")
}
