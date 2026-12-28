package org.evoleq.breed.claude

import kotlinx.serialization.json.*
import org.evoleq.breed.core.*
import org.evoleq.breed.reply.*
import org.evoleq.breed.runner.*
import org.evoleq.breed.workflow.Task
import java.nio.file.Files
import java.nio.file.Path

/** One fresh Claude Code turn. The project supplies a trusted workspace and an authenticated environment. */
class ClaudeEnvironment(
    private val executable: Path,
    private val workspace: Path,
    environment: Map<String, String>,
    private val model: String,
    private val instructions: String,
    private val timeoutSeconds: Long = 600,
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
        val write = !readOnly && task.mayWrite
        // User and repository settings could widen permissions or start hooks. Load neither.
        val argv = listOf(executable.toString(), "-p", "--output-format", "json", "--json-schema", replySchema,
            "--model", model, "--no-session-persistence", "--setting-sources", "", "--strict-mcp-config",
            "--disable-slash-commands", "--permission-mode", "dontAsk", "--permission-prompts", "none") +
            effort?.let { listOf("--effort", it) }.orEmpty() +
            if (write) writeAccess(workspace, protectedPaths) else readAccess(protectedPaths)
        return ProcessEnvironment(argv, workspace, environment, ClaudeCodec(instructions, readOnly = !write),
            timeoutSeconds, maxBytes = 8 * 1024 * 1024).report(task)
    }
}

/** Without allow rules, dontAsk admits workspace reads and Claude Code's read-only shell commands. */
private fun readAccess(protectedPaths: List<Path>): List<String> =
    listOf("--tools", "Bash,Read,Grep,Glob", "--settings",
        buildJsonObject { denyReads(protectedPaths) }.toString())

/** Shell commands run only inside the OS sandbox. The turn fails if the host cannot provide it. */
private fun writeAccess(workspace: Path, protectedPaths: List<Path>): List<String> {
    val settings = buildJsonObject {
        denyReads(protectedPaths)
        putJsonObject("sandbox") {
            put("enabled", true)
            put("failIfUnavailable", true)
            put("allowUnsandboxedCommands", false)
            putJsonObject("filesystem") {
                putJsonArray("allowWrite") { commitPaths(workspace).forEach { add(it.toString()) } }
                putJsonArray("denyRead") { protectedPaths.forEach { add(it.toString()) } }
            }
        }
    }
    return listOf("--tools", "Bash,Read,Grep,Glob,Edit,Write",
        "--allowedTools", "Bash,Edit(*),Write(*)", "--settings", settings.toString())
}

/** Deny the file tools and recognized shell reads. In rules, a leading `//` marks an absolute path. */
private fun JsonObjectBuilder.denyReads(paths: List<Path>) = putJsonObject("permissions") {
    putJsonArray("deny") {
        for (path in paths) {
            add("Read(/$path)")
            add("Read(/$path/**)")
        }
    }
}

/**
 * What `git commit` writes outside a linked worktree. The shared Git config and hooks are
 * excluded: a later unsandboxed Git command would execute them.
 */
internal fun commitPaths(workspace: Path): List<Path> {
    val link = workspace.resolve(".git")
    if (!Files.isRegularFile(link)) return emptyList()
    val gitDirectory = workspace.resolve(Files.readString(link).trim().removePrefix("gitdir: ")).normalize()
    val common = gitDirectory.resolve(Files.readString(gitDirectory.resolve("commondir")).trim()).normalize()
    return listOf(gitDirectory) + listOf("objects", "refs/heads", "logs/refs/heads").map(common::resolve)
}

/** Skipping repository settings also skips the project's instruction files, so the prompt names them. */
private const val projectInstructions =
    "Before anything else, read AGENTS.md and CLAUDE.md in the workspace root if they exist and follow them."

/** Claude Code denies a combined command as a whole if one part is not read-only. */
private const val readOnlyInstructions =
    "This turn is read-only. Run each read-only shell command on its own, for example git diff. Do not combine it " +
        "with tests or scripts: one denied part denies the whole command. After such a denial, " +
        "run the read-only parts separately before you report that access is missing."

internal class ClaudeCodec(private val instructions: String, private val readOnly: Boolean) : TaskCodec {
    override fun encode(task: Task): ByteArray = taskPrompt(
        listOfNotNull(projectInstructions, readOnlyInstructions.takeIf { readOnly }, instructions).joinToString("\n\n"), task)

    override fun decode(output: ByteArray): Command = decodeReport(output).command

    override fun decodeReport(output: ByteArray): AgentOutput {
        val result = result(output) ?: throw ProcessFailed(detail = "Claude did not return a result")
        val usage = usage(result)
        try {
            // An API error can carry the subtype "success"; is_error is authoritative.
            check(result.string("type") == "result" && result.string("subtype") == "success")
            check((result["is_error"] as? JsonPrimitive)?.booleanOrNull == false)
            val reply = decodeReply(result.getValue("structured_output").jsonObject)
            return AgentOutput(reply.command, reply.messages, usage, reply.codeSelections)
        } catch (_: IllegalArgumentException) {
            throw ProcessFailed(usage, "Claude did not return a valid Breed reply")
        } catch (_: IllegalStateException) {
            throw ProcessFailed(usage, "Claude did not return a valid Breed reply")
        } catch (_: NoSuchElementException) {
            throw ProcessFailed(usage, "Claude did not return a valid Breed reply")
        }
    }

    override fun failed(exitCode: Int, output: ByteArray): Nothing {
        // A failed turn may already have used tools, also when it hit a usage limit.
        // Leave the claim for reconciliation.
        val result = result(output)
        val status = (result?.get("api_error_status") as? JsonPrimitive)?.intOrNull
        throw ProcessFailed(result?.let(::usage) ?: UsageReport(),
            "Claude exited with code $exitCode" + status?.let { " (API status $it)" }.orEmpty())
    }

    private fun result(output: ByteArray): JsonObject? =
        runCatching { Json.parseToJsonElement(output.decodeToString()) as? JsonObject }.getOrNull()

    /**
     * One receipt per model for the turn, not per API request. Claude reports cached input
     * separately; the sum matches the ledger's input count, which includes cached tokens.
     * The CLI's cost is a list-price estimate and is left out.
     */
    private fun usage(result: JsonObject): UsageReport {
        val session = result.string("session_id") ?: return UsageReport()
        val receipts = (result["modelUsage"] as? JsonObject).orEmpty().mapNotNull { (model, value) ->
            val counts = value as? JsonObject ?: return@mapNotNull null
            val input = listOf("inputTokens", "cacheReadInputTokens", "cacheCreationInputTokens")
                .map { counts.number(it) }
            RequestUsage("$session:$model", "Anthropic", model,
                if (null in input) null else input.filterNotNull().sum(), counts.number("outputTokens"),
                evidenceRef = "claude:$session:modelUsage:$model")
        }
        return if (receipts.isEmpty()) UsageReport() else UsageReport(UsageCoverage.PARTIAL, receipts)
    }
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.number(key: String) = (get(key) as? JsonPrimitive)
    ?.takeUnless { it.isString }?.longOrNull?.takeIf { it >= 0 }
