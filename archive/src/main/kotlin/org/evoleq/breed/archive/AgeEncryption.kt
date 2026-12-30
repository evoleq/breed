package org.evoleq.breed.archive

import java.io.*
import java.util.concurrent.*

internal interface Encryption {
    fun encrypt(plaintext: (OutputStream) -> Unit, ciphertext: OutputStream, maxBytes: Long)
}

/** Local pinned tool only; no shell, plugins, credentials, inherited environment or raw diagnostics. */
internal class AgeEncryption(private val config: AgeConfiguration) : Encryption {
    private val tool = PinnedAgeTool(config.executable, config.version, config.executableSha256, config.timeoutSeconds)
    private fun verifyExecutable() = tool.verifyExecutable()

    override fun encrypt(plaintext: (OutputStream) -> Unit, ciphertext: OutputStream, maxBytes: Long) {
        try {
            tool.verifyVersion()
            val recipients = readRegular(config.recipients, 65_536, 65_536)
            if (recipients.observation.sha256 != config.recipientsSha256) throw RescueFailure(RescueCode.TOOL_MISMATCH)
            val keys = recipients.prefix.toString(Charsets.UTF_8).lineSequence().map(String::trim)
                .filter { it.isNotEmpty() && !it.startsWith('#') }.toList()
            val native = Regex("age1pq1[023456789acdefghjklmnpqrstuvwxyz]{100,4000}")
            if (keys.size !in 1..16 || keys.any { !native.matches(it) }) throw RescueFailure(RescueCode.POLICY_BLOCKED)
            // Revalidate immediately before starting. Tool and ancestors must be owner-controlled.
            verifyExecutable()
            process(listOf("--encrypt") + keys.flatMap { listOf("--recipient", it) }, plaintext, ciphertext, maxBytes)
        } catch (error: Exception) {
            val producerFailure = (error as? ExecutionException)?.cause
            if (producerFailure is RescueFailure) throw producerFailure
            if (error is InterruptedException) {
                Thread.currentThread().interrupt()
                throw RescueFailure(RescueCode.INTERRUPTED)
            }
            throw if (error is RescueFailure) error else RescueFailure(RescueCode.ENCRYPTION_FAILED)
        }
    }

    private fun process(args: List<String>, input: (OutputStream) -> Unit, output: OutputStream, maxBytes: Long) =
        tool.process(args, input, output, maxBytes)
}
