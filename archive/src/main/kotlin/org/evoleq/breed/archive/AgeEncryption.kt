package org.evoleq.breed.archive

import java.io.*
import java.nio.file.Path
import java.util.concurrent.*

internal interface Encryption {
    fun encrypt(plaintext: (OutputStream) -> Unit, ciphertext: OutputStream, maxBytes: Long)
}

/** Local pinned tool only; no shell, plugins, credentials, inherited environment or raw diagnostics. */
internal class AgeEncryption(private val config: AgeConfiguration) : Encryption {
    private fun verifyExecutable() {
        val observed = readRegular(config.executable, 67_108_864, 0).observation.sha256
        if (observed != config.executableSha256) throw RescueFailure(RescueCode.TOOL_MISMATCH)
    }

    override fun encrypt(plaintext: (OutputStream) -> Unit, ciphertext: OutputStream, maxBytes: Long) {
        try {
            verifyExecutable()
            val version = ByteArrayOutputStream()
            process(listOf("--version"), {}, version, 128)
            if (version.toString(Charsets.UTF_8).trim() != config.version) throw RescueFailure(RescueCode.TOOL_MISMATCH)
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

    private fun process(args: List<String>, input: (OutputStream) -> Unit, output: OutputStream, maxBytes: Long) {
        val builder = ProcessBuilder(listOf(config.executable.toString()) + args).directory(config.executable.parent.toFile())
        builder.environment().apply {
            clear(); put("LANG", "C"); put("PATH", "")
            put("GOMAXPROCS", "1"); put("GOMEMLIMIT", "64MiB")
        }
        val process = builder.start()
        val workers = Executors.newFixedThreadPool(3) { runnable ->
            Thread(runnable, "breed-archive-encryption-io").apply { isDaemon = true }
        }
        fun copy(source: InputStream, target: OutputStream, limit: Long) {
            source.use {
                val buffer = ByteArray(8192)
                var bytes = 0L
                while (true) {
                    val n = it.read(buffer)
                    if (n < 0) break
                    bytes += n
                    if (bytes > limit) throw RescueFailure(RescueCode.BYTE_LIMIT)
                    target.write(buffer, 0, n)
                }
            }
        }
        val futures = mutableListOf<Future<*>>()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(config.timeoutSeconds)
        try {
            futures += workers.submit { process.outputStream.use(input) }
            futures += workers.submit { copy(process.inputStream, output, maxBytes) }
            futures += workers.submit { copy(process.errorStream, OutputStream.nullOutputStream(), 16_384) }
            if (!process.waitFor(config.timeoutSeconds, TimeUnit.SECONDS)) throw RescueFailure(RescueCode.ENCRYPTION_FAILED)
            futures.forEach { it.get(maxOf(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS) }
            if (process.exitValue() != 0) throw RescueFailure(RescueCode.ENCRYPTION_FAILED)
        } finally {
            if (process.isAlive) {
                process.descendants().use { children -> children.forEach { it.destroyForcibly() } }
                process.destroyForcibly()
            }
            futures.forEach { it.cancel(true) }
            workers.shutdownNow()
        }
    }
}
