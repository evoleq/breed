package org.evoleq.breed.runner

import org.evoleq.breed.core.Command
import org.evoleq.breed.workflow.Task
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import java.util.concurrent.FutureTask

/** Project-defined wire format. Model output is data, never an executable command line. */
interface TaskCodec {
    fun encode(task: Task): ByteArray
    fun decode(output: ByteArray): Command
    fun decodeReport(output: ByteArray): AgentOutput = AgentOutput(decode(output))
    fun failed(exitCode: Int, output: ByteArray): Nothing = throw ProcessFailed()
}

open class ProcessFailed(val usage: UsageReport = UsageReport(),
                    detail: String = "Process failed") : Exception(detail)

/** The agent finished, but its source selection is unusable. [reply] is not accepted and only for reading. */
class EvidenceRejected(val reply: AgentOutput, detail: String) : ProcessFailed(reply.usage, detail)

/**
 * Local subprocess adapter for a trusted executable/bridge. Fixed argv, explicit cwd
 * and environment, bounded input/output and timeout. NOT an OS security sandbox.
 * A failed or interrupted process may have caused effects; the runner retains its claim.
 */
class ProcessEnvironment(
    argv: List<String>, workingDirectory: Path,
    environment: Map<String, String>, private val codec: TaskCodec,
    timeoutSeconds: Long = 120, maxBytes: Int = 1_048_576
) : Environment {
    private val process = BoundedProcess(argv, workingDirectory, environment, timeoutSeconds, maxBytes)

    override fun execute(task: Task): Command = report(task).command

    override fun report(task: Task): AgentOutput {
        val result = process.run(codec.encode(task))
        if (result.exitCode != 0) codec.failed(result.exitCode, result.output)
        return codec.decodeReport(result.output)
    }
}

class ProcessOutputLimitExceeded(val channel: String, val maxBytes: Int) :
    ProcessFailed(detail = "Process $channel exceeded $maxBytes bytes")

data class ProcessResult(val exitCode: Int, val output: ByteArray)

/** Shared process supervision for task execution and deterministic offline workloads. */
class BoundedProcess(
    argv: List<String>, private val workingDirectory: Path, environment: Map<String, String>,
    private val timeoutSeconds: Long, private val maxBytes: Int
) {
    private val argv = argv.toList()
    private val environment = environment.toMap()
    init {
        require(argv.isNotEmpty() && Path.of(argv.first()).isAbsolute)
        require(timeoutSeconds in 1..86_400 && maxBytes in 1..16_777_216)
    }

    fun run(input: ByteArray, observe: (Process) -> Unit = {}): ProcessResult {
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
            fun drain(stream: java.io.InputStream, channel: String): FutureTask<ByteArray> {
                val future = FutureTask {
                    stream.use {
                        val bytes = it.readNBytes(maxBytes + 1)
                        if (bytes.size > maxBytes) {
                            kill()
                            throw ProcessOutputLimitExceeded(channel, maxBytes)
                        }
                        bytes
                    }
                }
                Thread(future, "breed-process-drain").apply { isDaemon = true; start() }
                return future
            }
            fun collect(stream: FutureTask<ByteArray>, channel: String): ByteArray =
                try {
                    stream.get(1, TimeUnit.SECONDS)
                } catch (e: ExecutionException) {
                    throw (e.cause as? ProcessFailed)
                        ?: ProcessFailed(detail = "Could not read process $channel")
                } catch (_: TimeoutException) {
                    throw ProcessFailed(detail = "Timed out draining process $channel")
                }
            val stdout = drain(process.inputStream, "stdout")
            val stderr = drain(process.errorStream, "stderr")
            try {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds)
                observe(process)
                if (!process.waitFor(deadline - System.nanoTime(), TimeUnit.NANOSECONDS))
                    throw ProcessFailed(detail = "Process exceeded ${timeoutSeconds}s")
                val out = collect(stdout, "stdout")
                collect(stderr, "stderr")
                return ProcessResult(process.exitValue(), out)
            } finally {
                if (process.isAlive) kill()
                stdout.cancel(true); stderr.cancel(true)
            }
        } finally { Files.deleteIfExists(temp) }
    }
}
