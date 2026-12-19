package org.evoleq.breed.preflight

import kotlinx.serialization.json.*
import org.evoleq.breed.core.Phase
import org.evoleq.breed.core.Role
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

internal const val POLICY_VERSION = "breed-portable-execution-v1"
internal const val PROBE_VERSION = 7

internal data class Tool(val name: String, val version: String, val path: Path, val digest: String) {
    fun matches(): Boolean = Files.isRegularFile(path) && Files.isExecutable(path) && runCatching {
        val hash = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(16_384)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                hash.update(buffer, 0, count)
            }
        }
        HexFormat.of().formatHex(hash.digest()) == digest
    }.getOrDefault(false)
}

internal data class Program(val tool: Tool, val arguments: List<String>) {
    val command: List<String> get() = listOf(tool.path.toString()) + arguments
}

internal enum class LauncherProtocol { ADAPTER, CODEX_SANDBOX }

internal data class Deployment(
    val phase: Phase,
    val launcher: Program,
    val launcherProtocol: LauncherProtocol,
    val tools: List<Tool>,
    val controlVerifier: Program?,
    val configurationFingerprint: String
) {
    val requiredTools: List<Tool> get() = listOfNotNull(launcher.tool, controlVerifier?.tool) + tools
    val bubblewrap: Tool? get() = tools.singleOrNull { it.name == "bubblewrap" && it.path.fileName.toString() == "bwrap" }

    companion object {
        fun load(file: Path): Deployment {
            require(Files.size(file) <= 64 * 1024) { "Deployment configuration exceeds 64 KiB" }
            val content = Files.readString(file)
            val config = Json.parseToJsonElement(content).jsonObject
            require(config.getValue("policy").jsonPrimitive.content == POLICY_VERSION) { "Unsupported policy version" }
            val phase = Phase.valueOf(config.getValue("phase").jsonPrimitive.content)
            require(phase.actor in setOf(Role.REVIEWER, Role.IMPLEMENTOR)) { "Expected a role phase" }
            val directory = file.toAbsolutePath().normalize().parent
            val launcher = config.getValue("launcher").jsonObject
            val protocol = launcher["protocol"]?.jsonPrimitive?.content?.let(LauncherProtocol::valueOf)
                ?: LauncherProtocol.ADAPTER
            return Deployment(phase, launcher.program(directory), protocol,
                config["tools"]?.jsonArray?.map { it.jsonObject.tool(directory) }.orEmpty(),
                config["controlVerifier"]?.jsonObject?.program(directory),
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.encodeToByteArray())))
        }

        private fun JsonObject.program(directory: Path): Program = Program(tool(directory),
            this["arguments"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty())

        private fun JsonObject.tool(directory: Path): Tool {
            val name = getValue("name").jsonPrimitive.content
            val version = getValue("version").jsonPrimitive.content
            val path = directory.resolve(getValue("path").jsonPrimitive.content).normalize()
            val digest = getValue("sha256").jsonPrimitive.content
            require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}"))) { "Invalid tool name" }
            require(version.matches(Regex("[A-Za-z0-9][A-Za-z0-9_.+-]{0,63}"))) { "Invalid tool version" }
            require(digest.matches(Regex("[a-f0-9]{64}"))) { "Expected a SHA-256 digest" }
            return Tool(name, version, path, digest)
        }
    }
}
