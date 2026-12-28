package org.evoleq.breed.copilot

import kotlinx.serialization.json.*
import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Phase
import org.evoleq.breed.core.Role
import org.evoleq.breed.runner.ProcessFailed
import org.evoleq.breed.workflow.task
import java.nio.file.Files

private val body = """
    {"command":"PROPOSE","text":"fixture","targetId":null,"commit":null,"references":[],
     "accepted":null,"feedbackStatus":null,"evidence":null,"messages":[],"codeSelections":[]}
""".trimIndent()

private fun output(content: String, result: Int = 0): ByteArray {
    val message = buildJsonObject {
        put("type", "assistant.message")
        putJsonObject("data") { put("content", content); putJsonArray("toolRequests") {} }
    }
    return listOf(
        """{"type":"session.start","data":{"sessionId":"fixture"}}""",
        message.toString(),
        """{"type":"assistant.turn_end","data":{"turnId":"0"}}""",
        """{"type":"result","exitCode":$result}"""
    ).joinToString("\n").encodeToByteArray()
}

fun main() {
    val codec = CopilotCodec("Fixture instructions")
    check(codec.decode(output(body)) == Command.Propose("fixture"))
    fun invalid(bytes: ByteArray) {
        check(runCatching { codec.decode(bytes) }.exceptionOrNull() is ProcessFailed)
    }
    invalid(output(body.replace("PROPOSE", "APPROVE")))
    invalid(output(body.replace("\"targetId\":null,", "")))
    invalid(output(body.replace("\"references\":[]", "\"references\":[1]")))
    invalid(output(body.replace("\"messages\":[]", "\"messages\":[],\"unexpected\":true")))
    invalid(output(body.replace("\"text\":\"fixture\"", "\"text\":true")))
    invalid(output(body.replace("\"text\":\"fixture\"", "\"text\":\"other\",\"text\":\"fixture\"")))
    invalid(output(body.replace("\"text\":\"fixture\"", "\"te\\u0078t\":\"other\",\"text\":\"fixture\"")))
    invalid(output(body, result = 1))
    invalid(output(body).decodeToString().replace("\"exitCode\":0", "\"exitCode\":\"0\"").encodeToByteArray())
    invalid(output(body).decodeToString().substringBeforeLast('\n').encodeToByteArray())
    invalid(output(body).decodeToString().replace(
        "\"type\":\"assistant.turn_end\"", "\"type\":\"assistant.idle\"").encodeToByteArray())
    invalid("not JSON".encodeToByteArray())
    fun withShell(enforcement: String) = (
        """{"type":"assistant.message","data":{"toolRequests":[{"name":"bash","toolCallId":"shell-1"}]}}""" + "\n" +
        """{"type":"tool.execution_start","data":{"toolCallId":"shell-1","toolName":"bash"}}""" + "\n" +
        """{"type":"tool.execution_complete","data":{"toolCallId":"shell-1","sandboxed":true,"sandboxEnforcement":$enforcement}}""" + "\n" +
        output(body).decodeToString()
    ).encodeToByteArray()
    val implementationCodec = CopilotCodec("Fixture instructions", allowShell = true)
    check(implementationCodec.decode(withShell("""{"engagedCount":1,"outcomeObserved":true}""")) == Command.Propose("fixture"))
    invalid(withShell("""{"engagedCount":1,"outcomeObserved":true}"""))
    check(runCatching { implementationCodec.decode(withShell("""{"failedCount":1}""")) }
        .exceptionOrNull() is ProcessFailed)
    check(runCatching { implementationCodec.decode(withShell("""{"engagedCount":1,"failedCount":1}""")) }
        .exceptionOrNull() is ProcessFailed)
    fun withDenied(result: String = """"success":false,"error":{"code":"denied"},"sandboxed":true,"sandboxEnforcement":{"decisionCount":0},"toolTelemetry":{"properties":{"shell_error_category":"permission_denied"}}""") = (
        """{"type":"assistant.message","data":{"toolRequests":[{"name":"bash","toolCallId":"shell-1"}]}}""" + "\n" +
        """{"type":"tool.execution_start","data":{"toolCallId":"shell-1","toolName":"bash"}}""" + "\n" +
        """{"type":"tool.execution_complete","data":{"toolCallId":"shell-1",$result}}""" + "\n" +
        output(body).decodeToString()
    ).encodeToByteArray()
    check(codec.decode(withDenied()) == Command.Propose("fixture"))
    check(implementationCodec.decode(withDenied()) == Command.Propose("fixture"))
    val denied = """"success":false,"error":{"code":"denied"},"sandboxed":true,"sandboxEnforcement":{"decisionCount":0},"toolTelemetry":{"properties":{"shell_error_category":"permission_denied"}}"""
    val contradictory = listOf(
        "$denied,\"shellExecution\":{\"exitCode\":0}",
        denied.replace("\"decisionCount\":0", "\"decisionCount\":1"),
        denied.replace("\"decisionCount\":0", "\"decisionCount\":0,\"engagedCount\":1"),
        denied.replace("\"permission_denied\"", "\"sandbox_failed\""),
        denied.replace("\"permission_denied\"", "\"permission_denied\",\"sandboxApplied\":\"true\""),
        denied.replace("\"permission_denied\"", "\"permission_denied\",\"executionMode\":\"sync\""),
        denied.replace("\"code\":\"denied\"", "\"code\":\"error\""),
        denied.replace("\"success\":false", "\"success\":true"),
        """"success":false,"error":{"code":"denied"},"sandboxed":true,"sandboxEnforcement":{"engagedCount":1,"outcomeObserved":true},"shellExecution":{"exitCode":0}""",
        """"success":false,"error":{"code":"denied"}"""
    )
    contradictory.forEach { result ->
        invalid(withDenied(result))
        check(runCatching { implementationCodec.decode(withDenied(result)) }.exceptionOrNull() is ProcessFailed)
    }
    val notFound = """"success":false,"error":{"message":"Tool 'bash' does not exist.","code":"failure"},"toolTelemetry":{"properties":{"failure_reason":"not_found"}},"sandboxed":true,"sandboxEnforcement":{"decisionCount":0}"""
    check(codec.decode(withDenied(notFound)) == Command.Propose("fixture"))
    listOf(
        "$notFound,\"shellExecution\":{\"exitCode\":0}",
        notFound.replace("\"decisionCount\":0", "\"decisionCount\":0,\"engagedCount\":1"),
        notFound.replace("\"not_found\"", "\"other\""),
        notFound.replace("\"success\":false", "\"success\":true"),
        notFound.replace("\"failure_reason\":\"not_found\"", "\"failure_reason\":\"not_found\",\"executionMode\":\"sync\""),
        notFound.replace("\"code\":\"failure\"", "\"code\":\"other\"")
    ).forEach { invalid(withDenied(it)) }
    val executed = """"success":true,"sandboxed":true,"sandboxEnforcement":{"engagedCount":1,"outcomeObserved":true},"shellExecution":{"exitCode":0}"""
    invalid(withDenied(executed))
    check(implementationCodec.decode(withDenied(executed)) == Command.Propose("fixture"))
    val shell = withShell("""{"engagedCount":1,"outcomeObserved":true}""").decodeToString()
    listOf(
        shell.lineSequence().filterNot { it.contains("tool.execution_start") }.joinToString("\n"),
        shell.lineSequence().filterNot { it.contains("tool.execution_complete") }.joinToString("\n"),
        shell.replace("\"toolCallId\":\"shell-1\"", "\"toolCallId\":\"other\"", ignoreCase = false)
            .replaceFirst("\"toolCallId\":\"other\"", "\"toolCallId\":\"shell-1\""),
        shell.replaceFirst("\"type\":\"assistant.message\"", "\"type\":\"other.message\"")
    ).forEach { check(runCatching { implementationCodec.decode(it.encodeToByteArray()) }.exceptionOrNull() is ProcessFailed) }
    subprocess()
    println("PASS Copilot JSONL reply, schema validation and interrupted turns")
}

private fun subprocess() {
    val directory = Files.createTempDirectory("breed-copilot-fixture-")
    try {
        val source = Files.createDirectory(directory.resolve("source"))
        val gitDirectory = Files.createDirectories(source.resolve(".git/worktrees/working"))
        Files.writeString(gitDirectory.resolve("commondir"), "../..\n")
        val workspace = Files.createDirectory(directory.resolve("working"))
        Files.writeString(workspace.resolve(".git"), "gitdir: $gitDirectory\n")
        val executable = directory.resolve("fixture")
        val wire = output(body).decodeToString()
        Files.writeString(executable, """
            #!/bin/sh
            set -eu
            printf '%s\n' "${'$'}@" > arguments
            printf '%s\n' "${'$'}COPILOT_HOME" > home-path
            cp "${'$'}COPILOT_HOME/settings.json" settings
            env | sort > environment
            cat > prompt
            cat <<'JSONL'
        """.trimIndent() + "\n" + wire + "\nJSONL\n")
        check(executable.toFile().setExecutable(true))
        val owner = Participant("owner", Role.HUMAN)
        val reviewer = Participant("reviewer", Role.REVIEWER)
        val implementor = Participant("implementor", Role.IMPLEMENTOR)
        val task = checkNotNull(Cooperation.start("fixture", listOf(owner, reviewer, implementor)).task())
        val environment = mapOf("PATH" to "/usr/bin:/bin", "COPILOT_GITHUB_TOKEN" to "fixture-token",
            "GH_TOKEN" to "not-forwarded", "COPILOT_PROVIDER_URL" to "not-forwarded")
        fun run(readOnly: Boolean, phase: Phase, role: Participant, repeatHandoverOf: String? = null) =
            CopilotEnvironment(executable, workspace, source, environment, "fixture-model", "Fixture instructions",
                readOnly = readOnly, protectedPaths = listOf(directory.resolve("journal")))
                .report(task.copy(phase = phase, participant = role, repeatHandoverOf = repeatHandoverOf))
        run(false, Phase.REVIEWER_PLAN, reviewer)
        var args = Files.readAllLines(workspace.resolve("arguments"))
        check("--sandbox" in args && "--deny-tool=shell,write" in args && "--allow-tool=shell,write" !in args)
        check(Files.readString(workspace.resolve("prompt")).contains("\"additionalProperties\": false"))
        check(!Files.exists(java.nio.file.Path.of(Files.readString(workspace.resolve("home-path")).trim())))
        val passedEnvironment = Files.readString(workspace.resolve("environment"))
        check("GH_TOKEN=" !in passedEnvironment && "COPILOT_PROVIDER_URL=" !in passedEnvironment)
        check("COPILOT_GITHUB_TOKEN=fixture-token" in passedEnvironment)
        run(false, Phase.IMPLEMENT, implementor, repeatHandoverOf = "a".repeat(40))
        args = Files.readAllLines(workspace.resolve("arguments"))
        check("--deny-tool=shell,write" in args && "--allow-tool=shell,write" !in args)
        check("only repeats the handover of the finished commit ${"a".repeat(40)}" in Files.readString(workspace.resolve("prompt")))
        run(false, Phase.IMPLEMENT, implementor)
        args = Files.readAllLines(workspace.resolve("arguments"))
        check("--allow-tool=shell,write" in args && "--secret-env-vars=COPILOT_GITHUB_TOKEN" in args)
        val settings = Json.parseToJsonElement(Files.readString(workspace.resolve("settings"))).jsonObject
        val sandbox = settings.getValue("sandbox").jsonObject
        check(sandbox.getValue("allowBypass").jsonPrimitive.boolean == false)
        val filesystem = sandbox.getValue("userPolicy").jsonObject.getValue("filesystem").jsonObject
        check(gitDirectory.toString() in filesystem.getValue("readwritePaths").jsonArray.map { it.jsonPrimitive.content })
        check(gitDirectory.resolve("config.worktree").toString() in
            filesystem.getValue("readonlyPaths").jsonArray.map { it.jsonPrimitive.content })
        check(Files.isRegularFile(gitDirectory.resolve("config.worktree")))
        check(Files.readString(gitDirectory.resolve("config.worktree")).isEmpty())
        val home = Files.readString(workspace.resolve("home-path")).trim()
        check(java.nio.file.Path.of(home).resolve("settings.json").toString() in
            filesystem.getValue("readonlyPaths").jsonArray.map { it.jsonPrimitive.content })
        check(directory.resolve("journal").toString() in filesystem.getValue("deniedPaths").jsonArray.map { it.jsonPrimitive.content })
        run(true, Phase.IMPLEMENT, implementor)
        check("--deny-tool=shell,write" in Files.readAllLines(workspace.resolve("arguments")))
        val failure = runCatching {
            CopilotEnvironment(executable, workspace, source, emptyMap(), "fixture-model", "Fixture instructions")
                .report(task)
        }.exceptionOrNull()
        check(failure is ProcessFailed && failure.message.orEmpty().contains("COPILOT_GITHUB_TOKEN"))
    } finally {
        directory.toFile().deleteRecursively()
    }
}
