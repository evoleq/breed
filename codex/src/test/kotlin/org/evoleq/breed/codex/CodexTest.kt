package org.evoleq.breed.codex

import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import org.evoleq.breed.workflow.task
import java.nio.file.Files

private val owner = Participant("owner", Role.HUMAN)
private val reviewer = Participant("reviewer", Role.REVIEWER)
private val implementor = Participant("implementor", Role.IMPLEMENTOR)
private val initial = Cooperation.start("codex-fixture", listOf(owner, reviewer, implementor))
private val codec = CodexCodec("fixture-model", "Project reviewer instructions")

private val completed = """
    {"type":"thread.started","thread_id":"thread-fixture"}
    {"type":"turn.started"}
    {"type":"item.completed","item":{"type":"agent_message","text":"{\"command\":\"PROPOSE\",\"text\":\"Check the export\",\"messages\":[{\"to\":\"HUMAN\",\"text\":\"Found the existing test\"}] }"}}
    {"type":"turn.completed","usage":{"input_tokens":800,"output_tokens":50,"cached_input_tokens":150}}
""".trimIndent()

private fun subprocessDispatch() {
    val directory = Files.createTempDirectory("breed-codex-fixture-")
    try {
        val executable = directory.resolve("codex-fixture")
        Files.writeString(executable, """
            #!/bin/sh
            set -eu
            test "$1" = "--ask-for-approval"
            test "$2" = "never"
            test "$3" = "exec"
            while [ "$#" -gt 0 ]; do
                case "$1" in
                    --sandbox) test "$2" = "read-only" ;;
                    --model) test "$2" = "fixture-model" ;;
                    --output-schema) test -s "$2" ;;
                esac
                shift
            done
            /bin/grep -q 'Mission: codex-fixture'
            /bin/cat <<'JSONL'
            ${completed.replace("\n", "\n            ")}
            JSONL
        """.trimIndent())
        check(executable.toFile().setExecutable(true))
        val adapter = CodexEnvironment(executable, directory, emptyMap(), "fixture-model",
            "Project reviewer instructions")
        val runner = Runner(FileMissionStore(directory.resolve("journal"), initial),
            Herd(RunnerSpec("codex", reviewer, adapter)))
        check((runner.untilGate() as Tick.Gate).state.phase == Phase.INITIAL_GATE)
        check(runner.output().notices.any { it.text == "Found the existing test" })
        val usage = runner.status().usage.last().report.requests.single()
        check(usage.inputTokens == 800L && usage.outputTokens == 50L && usage.totalTokens == null)
        check(usage.model == "fixture-model")
        val handoverAdapter = CodexEnvironment(executable, directory, emptyMap(), "fixture-model",
            "Prepare source evidence for the existing commit", readOnly = true)
        val implementationTask = checkNotNull(initial.task()).copy(
            participant = implementor, phase = Phase.IMPLEMENT)
        check(handoverAdapter.report(implementationTask).command is Command.Propose)
    } finally {
        directory.toFile().deleteRecursively()
    }
}

private fun accountQuotaSnapshot() {
    val result = """{"rateLimits":{"primary":{"usedPercent":100,"resetsAt":1761868800},"secondary":{"usedPercent":100,"resetsAt":1762387200}}}"""
    val snapshot = kotlinx.serialization.json.Json.parseToJsonElement(result) as kotlinx.serialization.json.JsonObject
    val pause = checkNotNull(exhaustedWindow(snapshot))
    check(pause.resetAt == java.time.Instant.ofEpochSecond(1762387200))
    val noReset = kotlinx.serialization.json.Json.parseToJsonElement(
        """{"rateLimits":{"primary":{"usedPercent":100,"resetsAt":null}}}"""
    ) as kotlinx.serialization.json.JsonObject
    check(checkNotNull(exhaustedWindow(noReset)).resetAt == null)
    val belowLimit = kotlinx.serialization.json.Json.parseToJsonElement(
        """{"rateLimits":{"primary":{"usedPercent":99}}}"""
    ) as kotlinx.serialization.json.JsonObject
    check(exhaustedWindow(belowLimit) == null)
}

private fun checksQuotaWithoutLaunchingAnAgent() {
    val directory = Files.createTempDirectory("breed-codex-quota-")
    try {
        val executable = directory.resolve("codex-quota-fixture")
        Files.writeString(executable, """
            #!/bin/sh
            set -eu
            test "$1" = "app-server" || { /usr/bin/touch agent-started; exit 1; }
            read -r initialize
            echo '{"id":1,"result":{}}'
            read -r initialized
            read -r limits
            echo '{"id":2,"result":{"rateLimits":{"primary":{"usedPercent":100,"resetsAt":1761868800}}}}'
        """.trimIndent())
        check(executable.toFile().setExecutable(true))
        val adapter = CodexEnvironment(executable, directory, emptyMap(), "fixture-model",
            "Project reviewer instructions", checkAccountQuota = true)
        val result = runCatching { adapter.report(checkNotNull(initial.task())) }
        val quota = result.exceptionOrNull() as QuotaDeferred
        check(quota.retryAt == java.time.Instant.ofEpochSecond(1761868800))
        check(!Files.exists(directory.resolve("agent-started")))
    } finally {
        directory.toFile().deleteRecursively()
    }
}

fun main() {
    checksQuotaWithoutLaunchingAnAgent()
    accountQuotaSnapshot()
    subprocessDispatch()
    val missingCompletion = completed.substringBeforeLast('\n').encodeToByteArray()
    check(runCatching { codec.decodeReport(missingCompletion) }.exceptionOrNull() is ProcessFailed)
    val invalidDecision = completed.replace("PROPOSE", "APPROVE").encodeToByteArray()
    val failed = runCatching { codec.decodeReport(invalidDecision) }.exceptionOrNull() as ProcessFailed
    check(failed.usage.requests.single().outputTokens == 50L)
    val quota = """{"type":"error","message":"Usage limit reached"}""".encodeToByteArray()
    check(runCatching { codec.failed(1, quota) }.exceptionOrNull() is ProcessFailed)
    println("PASS Codex subprocess, structured reply, partial usage and conservative failure handling")
}
