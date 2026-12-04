package org.evoleq.breed.runner

import org.evoleq.breed.core.Command
import org.evoleq.breed.workflow.Task
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.FutureTask

/** Project-defined wire format. Model output is data, never an executable command line. */
interface TaskCodec {
    fun encode(task: Task): ByteArray
    fun decode(output: ByteArray): Command
    fun decodeReport(output: ByteArray): AgentOutput = AgentOutput(decode(output))
    fun failed(exitCode: Int, output: ByteArray): Nothing = throw ProcessFailed()
}

class ProcessFailed(val usage: UsageReport = UsageReport(),
                    detail: String = "Process failed") : Exception(detail)

/**
 * Local subprocess adapter for a trusted executable/bridge. Fixed argv, explicit cwd
 * and environment, bounded input/output and timeout. NOT an OS security sandbox.
 * A failed or interrupted process may have caused effects; the runner retains its claim.
 */
class ProcessEnvironment(
    argv: List<String>, private val workingDirectory: Path,
    environment: Map<String, String>, private val codec: TaskCodec,
    private val timeoutSeconds: Long = 120, private val maxBytes: Int = 1_048_576
) : Environment {
    private val argv = argv.toList()
    private val environment = environment.toMap()
    init {
        require(argv.isNotEmpty() && Path.of(argv.first()).isAbsolute)
        require(timeoutSeconds in 1..86_400 && maxBytes in 1..16_777_216)
    }

    override fun execute(task: Task): Command = report(task).command

    override fun report(task: Task): AgentOutput {
        val input = codec.encode(task)
        require(input.size <= maxBytes)
        val temp = Files.createTempFile("breed-task-", ".bin")
        try {
            Files.write(temp, input)
            val builder = ProcessBuilder(argv).directory(workingDirectory.toFile()).redirectInput(temp.toFile())
            builder.environment().apply { clear(); putAll(environment) }
            val process = builder.start()
            fun kill() {
                process.descendants().use { children -> children.forEach { it.destroyForcibly() } }
                process.destroyForcibly()
            }
            fun drain(stream: java.io.InputStream): FutureTask<ByteArray> {
                val future = FutureTask {
                    stream.use {
                        val bytes = it.readNBytes(maxBytes + 1)
                        if (bytes.size > maxBytes) { kill(); error("Output limit") }
                        bytes
                    }
                }
                Thread(future, "breed-process-drain").apply { isDaemon = true; start() }
                return future
            }
            val stdout = drain(process.inputStream)
            val stderr = drain(process.errorStream)
            try {
                check(process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) { "Process timeout" }
                val out = stdout.get(1, TimeUnit.SECONDS)
                stderr.get(1, TimeUnit.SECONDS)
                if (process.exitValue() != 0) codec.failed(process.exitValue(), out)
                return codec.decodeReport(out)
            } finally {
                if (process.isAlive) kill()
                stdout.cancel(true); stderr.cancel(true)
            }
        } finally { Files.deleteIfExists(temp) }
    }
}
