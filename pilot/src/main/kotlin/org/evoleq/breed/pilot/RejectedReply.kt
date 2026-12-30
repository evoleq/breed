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
            val bytes = describeRejectedReply(claim, reply, reason).toByteArray()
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
