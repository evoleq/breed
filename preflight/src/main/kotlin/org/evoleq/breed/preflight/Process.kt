package org.evoleq.breed.preflight

import java.io.File
import java.nio.file.Path
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

internal class ProbeProcessFailed(val outcome: String) : Exception(outcome)

private const val OUTPUT_LIMIT = 64 * 1024
private const val DEADLINE_SECONDS = 20L

/** Limits the harness itself. Runtime limits still require deployment evidence. */
internal fun runCommand(
    arguments: List<String>, fixture: Fixture, tools: List<Tool> = emptyList(),
    directory: Path = fixture.root, bindings: Map<String, String> = emptyMap(),
    observe: ((Process) -> Unit)? = null
): String {
    val process = ProcessBuilder(arguments).directory(directory.toFile())
        .redirectError(ProcessBuilder.Redirect.DISCARD).apply {
            environment().apply {
                clear()
                putAll(commandEnvironment(fixture, tools))
                putAll(bindings)
            }
        }.start()
    try {
        process.outputStream.close()
        val result = FutureTask {
            process.inputStream.use { it.readNBytes(OUTPUT_LIMIT + 1) }
        }
        val reader = Thread.ofVirtual().start(result)
        try {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(DEADLINE_SECONDS)
            observe?.invoke(process)
            if (!process.waitFor(deadline - System.nanoTime(), TimeUnit.NANOSECONDS))
                throw ProbeProcessFailed("TIMEOUT")
            val output = result.get(1, TimeUnit.SECONDS)
            if (output.size > OUTPUT_LIMIT) throw ProbeProcessFailed("OUTPUT_LIMIT")
            if (process.exitValue() != 0) throw ProbeProcessFailed("EXIT_${process.exitValue()}")
            return output.decodeToString(throwOnInvalidSequence = true)
        } finally {
            reader.interrupt()
        }
    } finally {
        process.descendants().use { children -> children.forEach { it.destroyForcibly() } }
        if (process.isAlive) process.destroyForcibly()
    }
}

internal fun commandEnvironment(fixture: Fixture, tools: List<Tool>, scratch: Path = fixture.scratch) = buildMap {
    val searchPath = (tools.map { it.path.parent } + listOf(Path.of(System.getProperty("java.home"), "bin")))
        .distinct().joinToString(File.pathSeparator)
    put("PATH", searchPath)
    System.getenv("SystemRoot")?.let { put("SystemRoot", it) }
    put("HOME", fixture.root.resolve("home").toString())
    put("CODEX_HOME", fixture.root.resolve("codex-home").toString())
    put("TMPDIR", scratch.toString())
    put("LC_ALL", "C")
}
