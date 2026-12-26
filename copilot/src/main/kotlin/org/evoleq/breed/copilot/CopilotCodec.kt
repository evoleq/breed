package org.evoleq.breed.copilot

import kotlinx.serialization.json.*
import org.evoleq.breed.core.Command
import org.evoleq.breed.reply.decodeReply
import org.evoleq.breed.reply.replySchema
import org.evoleq.breed.reply.taskPrompt
import org.evoleq.breed.runner.AgentOutput
import org.evoleq.breed.runner.ProcessFailed
import org.evoleq.breed.runner.TaskCodec
import org.evoleq.breed.workflow.Task

/** JSONL transport and strict reply validation for one Copilot CLI turn. */
internal class CopilotCodec(private val instructions: String, private val allowShell: Boolean = false) : TaskCodec {
    override fun encode(task: Task): ByteArray =
        taskPrompt("$instructions\n\nReturn exactly one JSON object matching this schema:\n$replySchema", task)

    override fun decode(output: ByteArray): Command = decodeReport(output).command

    override fun decodeReport(output: ByteArray): AgentOutput {
        try {
            val events = output.decodeToString(throwOnInvalidSequence = true).lineSequence()
                .filter(String::isNotBlank).map { Json.parseToJsonElement(it).jsonObject }.toList()
            check(events.none { it.string("type") == "session.error" })
            validateShellSandbox(events, allowShell)
            val result = events.last()
            check(result.string("type") == "result")
            val exitCode = result["exitCode"]?.jsonPrimitive
            check(exitCode != null && !exitCode.isString && exitCode.intOrNull == 0)
            val messageIndex = events.indexOfLast { it.string("type") == "assistant.message" }
            val turnEndIndex = events.indexOfLast { it.string("type") == "assistant.turn_end" }
            check(messageIndex >= 0 && turnEndIndex > messageIndex)
            val message = events[messageIndex].getValue("data").jsonObject
            check(message["toolRequests"]?.jsonArray?.isEmpty() != false)
            val content = message.required("content")
            val body = Json.parseToJsonElement(content)
            rejectDuplicateKeys(content)
            validate(body, Json.parseToJsonElement(replySchema).jsonObject)
            val reply = decodeReply(body.jsonObject)
            return AgentOutput(reply.command, reply.messages, codeSelections = reply.codeSelections)
        } catch (_: IllegalArgumentException) {
            throw ProcessFailed(detail = "Copilot did not return a valid Breed reply")
        } catch (_: IllegalStateException) {
            throw ProcessFailed(detail = "Copilot did not return a valid Breed reply")
        } catch (_: NoSuchElementException) {
            throw ProcessFailed(detail = "Copilot did not return a valid Breed reply")
        }
    }

    override fun failed(exitCode: Int, output: ByteArray): Nothing =
        throw ProcessFailed(detail = "Copilot exited with code $exitCode")
}

/** JSON parsers can otherwise silently replace earlier values for the same property. */
private fun rejectDuplicateKeys(text: String) {
    var position = 0
    fun whitespace() { while (position < text.length && text[position].isWhitespace()) position++ }
    fun string(): String {
        val start = position++
        while (position < text.length) {
            when (text[position++]) {
                '\\' -> position++
                '"' -> return Json.parseToJsonElement(text.substring(start, position)).jsonPrimitive.content
            }
        }
        error("Unterminated string")
    }
    fun value() {
        whitespace()
        when (text[position]) {
            '{' -> {
                position++
                whitespace()
                val keys = mutableSetOf<String>()
                if (text[position] != '}') {
                    while (true) {
                        whitespace()
                        require(keys.add(string()))
                        whitespace()
                        check(text[position++] == ':')
                        value()
                        whitespace()
                        if (text[position] != ',') break
                        position++
                    }
                }
                check(text[position++] == '}')
            }
            '[' -> {
                position++
                whitespace()
                if (text[position] != ']') {
                    while (true) {
                        value()
                        whitespace()
                        if (text[position] != ',') break
                        position++
                    }
                }
                check(text[position++] == ']')
            }
            '"' -> string()
            else -> while (position < text.length && text[position] !in charArrayOf(',', '}', ']', ' ', '\t', '\r', '\n')) position++
        }
    }
    value()
}

private fun validateShellSandbox(events: List<JsonObject>, allowShell: Boolean) {
    val messages = events.filter { it.string("type") == "assistant.message" }
    val requests = messages.flatMap { event ->
        (event["data"] as? JsonObject)?.get("toolRequests")?.jsonArray.orEmpty()
    }.map { it.jsonObject }.filter { it.string("name") in setOf("bash", "shell") }
    val starts = events.filter { it.string("type") == "tool.execution_start" }
        .map { it.getValue("data").jsonObject }
    val completions = events.filter { it.string("type") == "tool.execution_complete" }
        .map { it.getValue("data").jsonObject }
    val shellStarts = starts.filter {
        it.string("toolName") in setOf("bash", "shell") || "shellToolInfo" in it
    }
    check(shellStarts.size == requests.size)
    check(requests.map { it.required("toolCallId") }.distinct().size == requests.size)
    for (request in requests) {
        val id = request.required("toolCallId")
        check(shellStarts.count { it.string("toolCallId") == id } == 1)
        val result = completions.single { it.string("toolCallId") == id }
        val error = result["error"] as? JsonObject
        val telemetry = result["toolTelemetry"] as? JsonObject
        val properties = telemetry?.get("properties") as? JsonObject
        val enforcement = result["sandboxEnforcement"] as? JsonObject
        val rejectedBeforeExecution = result["success"]?.jsonPrimitive?.booleanOrNull == false &&
            "shellExecution" !in result &&
            result["sandboxed"]?.jsonPrimitive?.booleanOrNull == true &&
            enforcement != null && enforcement.keys == setOf("decisionCount") &&
            enforcement["decisionCount"]?.jsonPrimitive?.intOrNull == 0 &&
            properties != null && (
                error?.string("code") == "denied" && properties.keys == setOf("shell_error_category") &&
                    properties.string("shell_error_category") == "permission_denied" ||
                error?.string("code") == "failure" && properties.keys == setOf("failure_reason") &&
                    properties.string("failure_reason") == "not_found"
            )
        if (rejectedBeforeExecution) continue
        check(error?.string("code") != "denied")
        check(allowShell)
        check(result["sandboxed"]?.jsonPrimitive?.booleanOrNull == true)
        val executedEnforcement = result.getValue("sandboxEnforcement").jsonObject
        check((executedEnforcement["engagedCount"]?.jsonPrimitive?.intOrNull ?: 0) > 0)
        check((executedEnforcement["failedCount"]?.jsonPrimitive?.intOrNull ?: 0) == 0)
        check(executedEnforcement["outcomeObserved"]?.jsonPrimitive?.booleanOrNull == true)
    }
}

/** Validates the subset used by replySchema, including required and additional properties. */
private fun validate(value: JsonElement, schema: JsonObject) {
    val type = schema.getValue("type")
    val types = if (type is JsonArray) type.map { it.jsonPrimitive.content } else listOf(type.jsonPrimitive.content)
    fun matches(name: String): Boolean = when (name) {
        "null" -> value is JsonNull
        "object" -> value is JsonObject
        "array" -> value is JsonArray
        "string" -> value is JsonPrimitive && value.isString
        "boolean" -> value is JsonPrimitive && !value.isString && value.booleanOrNull != null
        "integer" -> value is JsonPrimitive && !value.isString && value.longOrNull != null
        else -> error("Unsupported schema type: $name")
    }
    require(types.any(::matches))
    schema["enum"]?.jsonArray?.let { require(value in it) }
    when (value) {
        is JsonObject -> {
            val properties = schema.getValue("properties").jsonObject
            val required = schema.getValue("required").jsonArray.map { it.jsonPrimitive.content }
            require(value.keys.containsAll(required) && properties.keys.containsAll(value.keys))
            value.forEach { (key, entry) -> validate(entry, properties.getValue(key).jsonObject) }
        }
        is JsonArray -> value.forEach { validate(it, schema.getValue("items").jsonObject) }
        else -> Unit
    }
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.required(key: String) = requireNotNull(string(key)) { "Missing $key" }
