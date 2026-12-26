package org.evoleq.breed.codex

import kotlinx.serialization.json.*
import org.evoleq.breed.core.*
import org.evoleq.breed.reply.*
import org.evoleq.breed.runner.*
import org.evoleq.breed.workflow.Task
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively

/** One fresh Codex turn. The project supplies a trusted workspace and an authenticated environment. */
class CodexEnvironment(
    private val executable: Path,
    private val workspace: Path,
    environment: Map<String, String>,
    private val model: String,
    private val instructions: String,
    private val timeoutSeconds: Long = 600,
    private val checkAccountQuota: Boolean = false,
    private val readOnly: Boolean = false,
    private val protectedPaths: List<Path> = emptyList(),
    private val effort: String? = null
) : Environment {
    private val environment = environment.toMap()

    init {
        require(executable.isAbsolute && workspace.isAbsolute)
        require(model.isNotBlank() && instructions.isNotBlank())
        require(protectedPaths.all { it.isAbsolute })
        require(effort == null || effort.isNotBlank())
    }

    override fun execute(task: Task): Command = report(task).command

    override fun report(task: Task): AgentOutput {
        if (checkAccountQuota) {
            val pause = CodexQuotaProbe(executable, workspace, environment).exhausted()
            if (pause != null) throw QuotaDeferred(pause.resetAt)
        }
        return withCodexScratch(workspace) { scratch ->
            val directory = scratch.parent
            val schema = directory.resolve("schema.json")
            Files.writeString(schema, replySchema)
            val write = !readOnly && task.participant.role == Role.IMPLEMENTOR && task.phase == Phase.IMPLEMENT
            withCodexSandbox(write, protectedPaths, scratch) { options ->
                val argv = listOf(executable.toString(), "--ask-for-approval", "never", "exec",
                    "--json", "--ephemeral", "--ignore-user-config", "--color", "never", "--model", model) +
                    effort?.let { listOf("--config", "model_reasoning_effort=\"$it\"") }.orEmpty() +
                    options + listOf("--output-schema", schema.toString(), "-")
                val processEnvironment = environment + ("TMPDIR" to scratch.toString())
                ProcessEnvironment(argv, workspace, processEnvironment, CodexCodec(model, instructions),
                    timeoutSeconds, maxBytes = CODEX_MAX_BYTES).report(task)
            }
        }
    }
}

const val CODEX_MAX_BYTES = 8 * 1024 * 1024

/** Keep the schema outside writable scratch and discard both on every exit path. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
fun <T> withCodexScratch(workspace: Path, operation: (Path) -> T): T {
    val temp = Files.createTempDirectory("breed-codex-")
    try {
        val scratch = Files.createDirectory(temp.toRealPath().resolve("scratch"))
        val checkout = workspace.toRealPath()
        require(!scratch.startsWith(checkout) && !checkout.startsWith(scratch)) {
            "Scratch and workspace must be disjoint"
        }
        return operation(scratch)
    } finally {
        temp.deleteRecursively()
    }
}

internal class CodexCodec(private val model: String, private val instructions: String) : TaskCodec {
    override fun encode(task: Task): ByteArray = taskPrompt(instructions, task)

    override fun decode(output: ByteArray): Command = decodeReport(output).command

    override fun decodeReport(output: ByteArray): AgentOutput {
        val events = events(output)
        val usage = usage(events)
        try {
            check(events.lastOrNull()?.string("type") == "turn.completed")
            check(events.none { it.string("type") == "turn.failed" || it.string("type") == "error" })
            val message = events.asSequence().filter { it.string("type") == "item.completed" }
                .mapNotNull { it["item"] as? JsonObject }
                .last { it.string("type") == "agent_message" }
            val reply = decodeReply(Json.parseToJsonElement(message.required("text")).jsonObject)
            return AgentOutput(reply.command, reply.messages, usage, reply.codeSelections)
        } catch (_: IllegalArgumentException) {
            throw ProcessFailed(usage, "Codex did not return a valid Breed reply")
        } catch (_: IllegalStateException) {
            throw ProcessFailed(usage, "Codex did not return a valid Breed reply")
        } catch (_: NoSuchElementException) {
            throw ProcessFailed(usage, "Codex did not return a valid Breed reply")
        }
    }

    override fun failed(exitCode: Int, output: ByteArray): Nothing {
        // The CLI error stream can contain plain text or describe a failed turn after tool calls.
        // Leave the claim for reconciliation unless an adapter can prove it was safe to retry.
        throw ProcessFailed(runCatching { usage(events(output)) }.getOrDefault(UsageReport()),
            "Codex exited with code $exitCode")
    }

    private fun events(output: ByteArray): List<JsonObject> =
        output.decodeToString(throwOnInvalidSequence = true).lineSequence()
            .filter { it.isNotBlank() }.map { Json.parseToJsonElement(it).jsonObject }.toList()

    private fun usage(events: List<JsonObject>): UsageReport {
        val threadId = events.singleOrNull { it.string("type") == "thread.started" }
            ?.string("thread_id") ?: return UsageReport()
        val receipts = events.filter { it.string("type") == "turn.completed" }
            .mapIndexedNotNull { i, turn ->
                val counts = turn["usage"] as? JsonObject ?: return@mapIndexedNotNull null
                RequestUsage("$threadId:${i + 1}", "OpenAI", model,
                    counts.number("input_tokens"), counts.number("output_tokens"), counts.number("total_tokens"),
                    evidenceRef = "codex:$threadId:turn.completed:${i + 1}")
            }
        return if (receipts.isEmpty()) UsageReport() else UsageReport(UsageCoverage.PARTIAL, receipts)
    }
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.required(key: String) = requireNotNull(string(key)) { "Missing $key" }
private fun JsonObject.number(key: String) = (get(key) as? JsonPrimitive)
    ?.takeUnless { it.isString }?.longOrNull?.takeIf { it >= 0 }
