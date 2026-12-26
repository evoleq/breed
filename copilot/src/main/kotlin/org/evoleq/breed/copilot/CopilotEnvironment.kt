package org.evoleq.breed.copilot

import kotlinx.serialization.json.*
import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Phase
import org.evoleq.breed.core.Role
import org.evoleq.breed.runner.AgentOutput
import org.evoleq.breed.runner.Environment
import org.evoleq.breed.runner.ProcessEnvironment
import org.evoleq.breed.runner.ProcessFailed
import org.evoleq.breed.workflow.Task
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import kotlin.io.path.deleteRecursively

/** One fresh Copilot turn, using only an explicit token and a private, controlled CLI home. */
class CopilotEnvironment(
    private val executable: Path,
    private val workspace: Path,
    private val repository: Path,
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
        require(executable.isAbsolute && workspace.isAbsolute && repository.isAbsolute)
        require(model.isNotBlank() && instructions.isNotBlank())
        require(protectedPaths.all { it.isAbsolute })
        require(effort == null || effort.isNotBlank())
    }

    override fun execute(task: Task): Command = report(task).command

    @OptIn(kotlin.io.path.ExperimentalPathApi::class)
    override fun report(task: Task): AgentOutput {
        val managedHooks = Path.of("/etc/github-copilot/policy.d")
        require(!Files.exists(managedHooks) ||
            (Files.isDirectory(managedHooks) && Files.list(managedHooks).use { it.findAny().isEmpty })) {
            "Copilot managed policies may run unsandboxed hooks and are not supported"
        }
        val token = environment["COPILOT_GITHUB_TOKEN"]?.takeIf(String::isNotBlank)
            ?: throw ProcessFailed(detail = "Copilot requires COPILOT_GITHUB_TOKEN; saved sign-in is not supported")
        val home = Files.createTempDirectory("breed-copilot-").toRealPath()
        try {
            val write = !readOnly && task.participant.role == Role.IMPLEMENTOR && task.phase == Phase.IMPLEMENT
            Files.writeString(home.resolve("settings.json"), settings(write, home).toString())
            val argv = listOf(executable.toString(), "--model", model, "--no-auto-update", "--no-ask-user",
                "--disable-builtin-mcps", "--no-custom-instructions", "--disallow-temp-dir", "--sandbox",
                "--secret-env-vars=COPILOT_GITHUB_TOKEN", "--output-format", "json") +
                effort?.let { listOf("--reasoning-effort", it) }.orEmpty() +
                if (write) listOf("--available-tools=view,grep,glob,bash", "--allow-tool=shell,write")
                else listOf("--available-tools=view,grep,glob", "--deny-tool=shell,write")
            val processEnvironment = buildMap {
                environment["PATH"]?.let { put("PATH", it) }
                put("HOME", home.toString())
                put("COPILOT_HOME", home.toString())
                put("COPILOT_GITHUB_TOKEN", token)
                val packagedCache = Path.of("/opt/breed-copilot-cache")
                if (Files.isDirectory(packagedCache)) {
                    require(!Files.isWritable(packagedCache)) { "Copilot package cache must be read-only" }
                    put("XDG_CACHE_HOME", packagedCache.toString())
                }
            }
            val text = "Before anything else, read AGENTS.md in the workspace root if it exists and follow it.\n\n$instructions"
            return ProcessEnvironment(argv, workspace, processEnvironment, CopilotCodec(text, allowShell = write),
                timeoutSeconds, maxBytes = 8 * 1024 * 1024).report(task)
        } finally {
            home.deleteRecursively()
        }
    }

    private fun settings(write: Boolean, home: Path): JsonObject {
        val gitPaths = if (write) commitPaths(workspace, repository) else emptyList()
        return buildJsonObject {
            put("disableAllHooks", true)
            putJsonObject("sandbox") {
                put("enabled", true)
                put("allowBypass", false)
                put("allowDevToolAccess", false)
                putJsonObject("auth") { put("git", false); put("gh", false) }
                putJsonObject("userPolicy") {
                    putJsonObject("filesystem") {
                        putJsonArray("readonlyPaths") {
                            add(repository.toString())
                            val cache = Path.of("/opt/breed-copilot-cache")
                            if (Files.isDirectory(cache)) add(cache.toString())
                            add(home.resolve("settings.json").toString())
                            gitPaths.firstOrNull()?.let { add(it.resolve("config.worktree").toString()) }
                        }
                        putJsonArray("readwritePaths") { gitPaths.forEach { add(it.toString()) } }
                        putJsonArray("deniedPaths") {
                            (protectedPaths + home.resolve("settings.json") + home.resolve("config.json"))
                                .forEach { add(it.toString()) }
                        }
                    }
                    putJsonObject("network") {
                        put("allowOutbound", false)
                        put("allowLocalNetwork", false)
                    }
                }
            }
        }
    }
}

private fun commitPaths(workspace: Path, repository: Path): List<Path> {
    val link = workspace.resolve(".git")
    require(Files.isRegularFile(link)) { "Copilot implementation requires a linked Git worktree" }
    val content = Files.readString(link).trim()
    require(content.startsWith("gitdir: ")) { "Invalid Git worktree link" }
    val gitDirectory = workspace.resolve(content.removePrefix("gitdir: ")).toRealPath()
    val common = gitDirectory.resolve(Files.readString(gitDirectory.resolve("commondir")).trim()).toRealPath()
    require(common == repository.toRealPath().resolve(".git").toRealPath()) { "Unexpected Git common directory" }
    val config = gitDirectory.resolve("config.worktree")
    if (!Files.exists(config, NOFOLLOW_LINKS)) Files.createFile(config)
    require(Files.isRegularFile(config, NOFOLLOW_LINKS)) { "Invalid Git worktree configuration" }
    return listOf(gitDirectory) + listOf("objects", "refs/heads", "logs/refs/heads").map(common::resolve)
}
