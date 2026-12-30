package org.evoleq.breed.archive

import java.io.*
import java.nio.file.Path
import java.util.concurrent.*

/** Shared pinned age process boundary, independent of encryption recipients or decryption identities. */
internal class PinnedAgeTool(private val executable: Path, private val version: String,
    private val executableSha256: String, private val timeoutSeconds: Long) {
    fun verifyExecutable() {
        val observed = readRegular(executable, 67_108_864, 0).observation.sha256
        if (observed != executableSha256) throw RescueFailure(RescueCode.TOOL_MISMATCH)
    }
    fun verifyVersion() {
        verifyExecutable()
        val output = ByteArrayOutputStream()
        process(listOf("--version"), {}, output, 128)
        if (output.toString(Charsets.UTF_8).trim() != version) throw RescueFailure(RescueCode.TOOL_MISMATCH)
    }
    fun process(args: List<String>, input: (OutputStream) -> Unit, output: OutputStream, maxBytes: Long) {
        val builder = ProcessBuilder(listOf(executable.toString()) + args).directory(executable.parent.toFile())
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
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds)
        try {
            futures += workers.submit { process.outputStream.use(input) }
            futures += workers.submit { copy(process.inputStream, output, maxBytes) }
            futures += workers.submit { copy(process.errorStream, OutputStream.nullOutputStream(), 16_384) }
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) throw RescueFailure(RescueCode.ENCRYPTION_FAILED)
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
