package org.evoleq.breed.codex

import kotlinx.serialization.json.*
import java.io.BufferedInputStream
import java.nio.file.Path
import java.time.Instant
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal data class ExhaustedQuota(val resetAt: Instant?)

/** Queries the signed-in account without starting a model turn. */
internal class CodexQuotaProbe(
    private val executable: Path,
    private val workspace: Path,
    private val environment: Map<String, String>
) {
    fun exhausted(): ExhaustedQuota? {
        val process = try {
            ProcessBuilder(executable.toString(), "app-server", "--listen", "stdio://")
                .directory(workspace.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD)
                .apply { environment().apply { clear(); putAll(this@CodexQuotaProbe.environment) } }
                .start()
        } catch (_: java.io.IOException) {
            return null
        }
        val query = FutureTask {
            val input = BufferedInputStream(process.inputStream)
            val output = process.outputStream.bufferedWriter(Charsets.UTF_8)
            fun send(message: String) {
                output.write(message)
                output.newLine()
                output.flush()
            }
            send("""{"id":1,"method":"initialize","params":{"clientInfo":{"name":"breed","title":"Breed","version":"0.1.0"}}}""")
            if (input.response(1) == null) return@FutureTask null
            send("""{"method":"initialized"}""")
            send("""{"id":2,"method":"account/rateLimits/read"}""")
            input.response(2)?.let(::exhaustedWindow)
        }
        Thread(query, "breed-codex-quota").apply { isDaemon = true; start() }
        return try {
            query.get(10, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            null
        } catch (_: ExecutionException) {
            null
        } finally {
            query.cancel(true)
            process.descendants().use { descendants -> descendants.forEach { it.destroyForcibly() } }
            process.destroyForcibly()
        }
    }
}

private fun BufferedInputStream.response(id: Int): JsonObject? {
    repeat(64) {
        val bytes = java.io.ByteArrayOutputStream()
        while (true) {
            val byte = read()
            if (byte == -1) return null
            if (byte == '\n'.code) break
            if (bytes.size() >= 65_536) return null
            bytes.write(byte)
        }
        val message = Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as? JsonObject ?: return null
        if ((message["id"] as? JsonPrimitive)?.intOrNull == id) return message["result"] as? JsonObject
    }
    return null
}

internal fun exhaustedWindow(snapshot: JsonObject): ExhaustedQuota? {
    val byId = snapshot["rateLimitsByLimitId"] as? JsonObject
    val bucket = byId?.get("codex") as? JsonObject ?: snapshot["rateLimits"] as? JsonObject ?: return null
    val exhausted = listOf("primary", "secondary").mapNotNull { bucket[it] as? JsonObject }
        .filter { ((it["usedPercent"] as? JsonPrimitive)?.intOrNull ?: -1) >= 100 }
    if (exhausted.isEmpty()) return null
    val reset = exhausted.mapNotNull { (it["resetsAt"] as? JsonPrimitive)?.longOrNull }
        .filter { it > 0 }.maxOrNull()?.let { runCatching { Instant.ofEpochSecond(it) }.getOrNull() }
    return ExhaustedQuota(reset)
}
