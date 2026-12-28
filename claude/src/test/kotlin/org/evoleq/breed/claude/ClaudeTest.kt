package org.evoleq.breed.claude

import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import org.evoleq.breed.workflow.Task
import org.evoleq.breed.workflow.task
import java.nio.file.Files
import java.nio.file.Path

private val owner = Participant("owner", Role.HUMAN)
private val reviewer = Participant("reviewer", Role.REVIEWER)
private val implementor = Participant("implementor", Role.IMPLEMENTOR)
private val initial = Cooperation.start("claude-fixture", listOf(owner, reviewer, implementor))
private val codec = ClaudeCodec("Project reviewer instructions", readOnly = true)

// Field names and nesting follow a recorded Claude Code 2.1.358 result.
private val completed = """{"type":"result","subtype":"success","is_error":false,"session_id":"session-fixture",""" +
    """"structured_output":{"command":"PROPOSE","text":"Check the export",""" +
    """"messages":[{"to":"HUMAN","text":"Found the existing test"}],"codeSelections":[]},""" +
    """"modelUsage":{"fixture-model":{"inputTokens":2,"outputTokens":50,"cacheReadInputTokens":700,""" +
    """"cacheCreationInputTokens":98,"costUSD":0.01}}}"""

private fun fixture(directory: Path): Path {
    val executable = directory.resolve("claude-fixture")
    Files.writeString(executable, """
        #!/bin/sh
        set -eu
        printf '%s\n' "${'$'}@" > arguments
        /bin/cat > prompt
        /bin/grep -q 'Mission: claude-fixture' prompt
        /bin/grep -q 'read AGENTS.md' prompt
        /bin/grep -q 'Project reviewer instructions' prompt
        /bin/cat <<'JSON'
        $completed
        JSON
    """.trimIndent())
    check(executable.toFile().setExecutable(true))
    return executable
}

private fun subprocessDispatch() {
    val directory = Files.createTempDirectory("breed-claude-fixture-")
    try {
        val executable = fixture(directory)
        fun environment(readOnly: Boolean = false) = ClaudeEnvironment(executable, directory, emptyMap(),
            "fixture-model", "Project reviewer instructions", readOnly = readOnly,
            protectedPaths = listOf(directory.resolve("journal")))
        fun arguments(): List<String> = Files.readAllLines(directory.resolve("arguments"))
        fun List<String>.option(name: String) = get(indexOf(name) + 1)

        val runner = Runner(FileMissionStore(directory.resolve("journal"), initial),
            Herd(RunnerSpec("claude", reviewer, environment())))
        check((runner.untilGate() as Tick.Gate).state.phase == Phase.INITIAL_GATE)
        check(runner.output().notices.any { it.text == "Found the existing test" })
        val usage = runner.status().usage.last().report
        check(usage.coverage == UsageCoverage.PARTIAL)
        val receipt = usage.requests.single()
        check(receipt.provider == "Anthropic" && receipt.model == "fixture-model")
        check(receipt.inputTokens == 800L && receipt.outputTokens == 50L)
        check(receipt.totalTokens == null && receipt.credits == null)

        fun checkReadOnly() {
            val arguments = arguments()
            check(arguments.option("--tools") == "Bash,Read,Grep,Glob")
            check(arguments.option("--permission-mode") == "dontAsk")
            check(arguments.option("--setting-sources").isEmpty())
            check("--allowedTools" !in arguments)
            check("\"Read(/$directory/journal/**)\"" in arguments.option("--settings"))
            check("allow" !in arguments.option("--settings"))
            check("one denied part denies the whole command" in Files.readString(directory.resolve("prompt")))
        }
        checkReadOnly()
        val implementation: Task = checkNotNull(initial.task()).copy(
            participant = implementor, phase = Phase.IMPLEMENT)
        environment(readOnly = true).report(implementation)
        checkReadOnly()
        environment().report(implementation.copy(phase = Phase.IMPLEMENTOR_PLAN))
        checkReadOnly()
        environment().report(implementation.copy(repeatHandoverOf = "a".repeat(40)))
        checkReadOnly()
        environment().report(implementation)
        val writing = arguments()
        check("This turn is read-only" !in Files.readString(directory.resolve("prompt")))
        check(writing.option("--allowedTools") == "Bash,Edit(*),Write(*)")
        val settings = writing.option("--settings")
        check("\"failIfUnavailable\":true" in settings && "\"allowUnsandboxedCommands\":false" in settings)
        check("\"denyRead\":[\"$directory/journal\"]" in settings)
        check("\"Read(/$directory/journal/**)\"" in settings)
        check(writing.none { "skip-permissions" in it || it == "bypassPermissions" })
    } finally {
        directory.toFile().deleteRecursively()
    }
}

private fun commitsFromALinkedWorktreeWithoutConfigAccess() {
    val directory = Files.createTempDirectory("breed-claude-worktree-").toRealPath()
    try {
        val common = directory.resolve("source/.git")
        val gitDirectory = Files.createDirectories(common.resolve("worktrees/implementor"))
        Files.writeString(gitDirectory.resolve("commondir"), "../..\n")
        val workspace = Files.createDirectory(directory.resolve("workspace"))
        Files.writeString(workspace.resolve(".git"), "gitdir: $gitDirectory\n")
        val paths = commitPaths(workspace)
        check(paths == listOf(gitDirectory, common.resolve("objects"), common.resolve("refs/heads"),
            common.resolve("logs/refs/heads")))
        check(paths.none { common.resolve("config").startsWith(it) || common.resolve("hooks").startsWith(it) })
    } finally {
        directory.toFile().deleteRecursively()
    }
}

private fun failure(block: () -> Unit) = runCatching(block).exceptionOrNull() as ProcessFailed

fun main() {
    subprocessDispatch()
    commitsFromALinkedWorktreeWithoutConfigAccess()
    fun decode(output: String) = failure { codec.decodeReport(output.encodeToByteArray()) }
    check(decode(completed.replace("PROPOSE", "APPROVE")).usage.requests.single().outputTokens == 50L)
    check(decode(completed.replace("\"is_error\":false", "\"is_error\":true")).usage.requests.size == 1)
    check(decode(completed.replace("structured_output", "other")).usage.requests.size == 1)
    check(decode("Not signed in").usage.coverage == UsageCoverage.UNKNOWN)
    val limited = completed.replace("\"is_error\":false", "\"is_error\":true,\"api_error_status\":429")
    val quota = failure { codec.failed(1, limited.encodeToByteArray()) }
    check(quota.message == "Claude exited with code 1 (API status 429)" && quota.usage.requests.size == 1)
    println("PASS Claude subprocess, access modes, structured reply, partial usage and conservative failure handling")
}
