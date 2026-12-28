package org.evoleq.breed.runner

import org.evoleq.breed.core.*
import org.evoleq.breed.workflow.Task
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.concurrent.TimeUnit

private val workspaceIdentifier = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")

private fun validWorkspaceIdentifier(segment: String): Boolean =
    segment.matches(workspaceIdentifier) && !segment.endsWith(".")

/** Identifiers are path segments, never arbitrary paths or Git arguments. */
data class WorkspaceKey(val project: String, val mission: String, val participant: String) {
    init {
        require(listOf(project, mission, participant).all(::validWorkspaceIdentifier)) {
            "Invalid workspace identifier"
        }
    }
}

/** A host-local, project-configured root. No global orchestration service. */
class WorkspaceLayout internal constructor(root: Path, create: Boolean) {
    constructor(root: Path) : this(root, create = true)

    val root: Path = (if (create) Files.createDirectories(root) else root).toRealPath()

    init {
        require(Files.isDirectory(this.root)) { "Workspace root must be a directory" }
    }

    fun path(key: WorkspaceKey): Path =
        child(child(projectPath(key.project), key.mission), key.participant)

    internal fun projectPath(project: String): Path {
        require(validWorkspaceIdentifier(project)) { "Invalid workspace identifier" }
        return child(root, project)
    }

    private fun child(parent: Path, segment: String): Path {
        val path = parent.resolve(segment)
        require(!Files.isSymbolicLink(path)) { "Symlink in workspace path" }
        require(!Files.exists(path, NOFOLLOW_LINKS) || Files.isDirectory(path, NOFOLLOW_LINKS)) {
            "Non-directory workspace path"
        }
        return path
    }
}

sealed interface Checkout {
    /** Use an already existing local branch; never force checkout or create it implicitly. */
    data class Branch(val name: String) : Checkout
    /** Pin an independent review to an exact commit, not a moving ref. */
    data class Detached(val commit: String) : Checkout
}

data class WorktreeInfo(val path: Path, val head: String?, val branch: String?,
                        val detached: Boolean, val locked: Boolean, val prunable: Boolean)

data class WorkspaceInfo(val key: WorkspaceKey, val git: WorktreeInfo)

/**
 * Explicit Git worktree provisioning and read-only inventory. Intended for trusted
 * repositories and a private root, not as a security sandbox. No automatic cleanup,
 * force, migration, pruning or branch deletion. The caller authorizes each checkout.
 */
class GitWorkspaces(repository: Path, private val layout: WorkspaceLayout,
                    gitExecutable: Path = Path.of("/usr/bin/git")) {
    private val source = repository.toRealPath()
    private val git = gitExecutable.toAbsolutePath().normalize()

    init {
        require(Files.isRegularFile(git) && Files.isExecutable(git))
        require(!layout.root.startsWith(source) && !source.startsWith(layout.root)) {
            "Workspace root must be separate from the source checkout"
        }
        require(Path.of(call("rev-parse", "--show-toplevel").trim()).toRealPath() == source) {
            "Repository must be a checkout root"
        }
    }

    private fun call(vararg args: String): String {
        val log = Files.createTempFile("breed-git-", ".log")
        try {
            val builder = ProcessBuilder(listOf(git.toString(), "-C", source.toString(),
                "-c", "core.hooksPath=/dev/null") + args).redirectErrorStream(true).redirectOutput(log.toFile())
            builder.environment().apply {
                keys.filter { it.startsWith("GIT_") }.toList().forEach { remove(it) }
                put("GIT_TERMINAL_PROMPT", "0")
            }
            val process = builder.start()
            try {
                check(process.waitFor(120, TimeUnit.SECONDS)) { "Git operation timed out; inspect repository" }
                check(Files.size(log) <= 4_194_304) { "Git output too large" }
                val output = Files.readString(log)
                check(process.exitValue() == 0) { "Git operation failed: ${args.first()}; inspect repository" }
                return output
            } finally { if (process.isAlive) process.destroyForcibly() }
        } finally { Files.deleteIfExists(log) }
    }

    fun allWorktrees(): List<WorktreeInfo> = parseWorktrees(call("worktree", "list", "--porcelain", "-z"))

    /** Registered worktrees under this root; outside checkouts remain untouched. */
    fun inventory(project: String): List<WorkspaceInfo> {
        val projectRoot = layout.projectPath(project)
        return allWorktrees().mapNotNull { item ->
            val p = item.path.toAbsolutePath().normalize()
            if (!p.startsWith(projectRoot)) return@mapNotNull null
            val relative = projectRoot.relativize(p)
            if (relative.nameCount != 2) return@mapNotNull null
            val key = try {
                WorkspaceKey(project, relative.getName(0).toString(), relative.getName(1).toString())
                    .also { layout.path(it) }
            } catch (_: IllegalArgumentException) {
                return@mapNotNull null
            }
            WorkspaceInfo(key, item)
        }.sortedWith(compareBy({ it.key.mission }, { it.key.participant }, { it.git.path.toString() }))
    }

    companion object {
        /** Inspect a configured root without creating it. */
        fun inventory(repository: Path, workspaceRoot: Path, project: String): List<WorkspaceInfo> {
            require(validWorkspaceIdentifier(project)) { "Invalid workspace identifier" }
            val layout = try {
                WorkspaceLayout(workspaceRoot, create = false)
            } catch (_: NoSuchFileException) {
                return emptyList()
            }
            return GitWorkspaces(repository, layout).inventory(project)
        }
    }

    /** Reuse the mission's registered worktree. Update a clean detached review to its next candidate. */
    fun acquire(key: WorkspaceKey, checkout: Checkout): WorkspaceInfo {
        val path = layout.path(key)
        val current = allWorktrees().singleOrNull { it.path.toAbsolutePath().normalize() == path }
            ?: return provision(key, checkout)
        check(!current.prunable && !current.locked && path.toRealPath() == path) {
            "Worktree is unavailable or locked"
        }
        check(Path.of(call("-C", path.toString(), "rev-parse", "--show-toplevel").trim()).toRealPath() == path) {
            "Worktree checkout does not match registered path"
        }
        when (checkout) {
            is Checkout.Branch -> check(!current.detached && current.branch == "refs/heads/${checkout.name}") {
                "Existing worktree is on a different branch"
            }
            is Checkout.Detached -> {
                check(current.detached) { "Existing review worktree is attached to a branch" }
                check(call("-C", path.toString(), "status", "--porcelain", "--untracked-files=all").isBlank()) {
                    "Existing review worktree is dirty"
                }
                if (current.head != checkout.commit) {
                    verifyCommit(checkout.commit)
                    call("-C", path.toString(), "switch", "--detach", checkout.commit)
                    val updated = allWorktrees().single { it.path.toAbsolutePath().normalize() == path }
                    check(updated.detached && updated.head == checkout.commit)
                    return WorkspaceInfo(key, updated)
                }
            }
        }
        return WorkspaceInfo(key, current)
    }

    /** The finished work: [commit] is the head of the branch and the worktree holds nothing else. */
    fun acquireFinished(key: WorkspaceKey, checkout: Checkout, commit: String): WorkspaceInfo {
        val workspace = acquire(key, checkout)
        check(workspace.git.head == commit) { "The implementation branch is at ${workspace.git.head}, not at $commit" }
        check(call("-C", workspace.git.path.toString(), "status", "--porcelain", "--untracked-files=all").isBlank()) {
            "The implementation worktree has uncommitted changes"
        }
        return workspace
    }

    private fun verifyCommit(commit: String) {
        require(commit.matches(Regex("[0-9a-f]{40}|[0-9a-f]{64}")))
        require(call("rev-parse", "--verify", "${commit}^{commit}").trim() == commit)
    }

    fun readCode(commit: String, selection: CodeSelection): CodeExcerpt {
        val context = "${selection.aspect} ${selection.path.take(512).map {
            if (it.isISOControl()) ' ' else it
        }.joinToString("")}:${selection.firstLine}-${selection.lastLine}"
        selection.validationError()?.let { throw IllegalArgumentException("$context: $it") }
        verifyCommit(commit)
        val entry = call("--literal-pathspecs", "ls-tree", "--full-tree", commit, "--", selection.path)
            .substringBefore('	')
        require(entry.startsWith("100644 blob ") || entry.startsWith("100755 blob ")) {
            "$context: code excerpt must refer to a regular file in the candidate commit"
        }
        val content = try { call("show", "$commit:${selection.path}") } catch (_: CharacterCodingException) {
            throw IllegalArgumentException("$context: candidate file is not valid UTF-8 text")
        }
        val lines = content.removeSuffix("\n").lines()
        require(selection.lastLine <= lines.size) { "$context: candidate file has only ${lines.size} lines" }
        return CodeExcerpt(selection, lines.subList(selection.firstLine - 1, selection.lastLine)
            .joinToString("\n")).also { require(it.valid()) { "$context: source exceeds the excerpt limits" } }
    }

    fun provision(key: WorkspaceKey, checkout: Checkout): WorkspaceInfo {
        val path = layout.path(key)
        require(!Files.exists(path, NOFOLLOW_LINKS)) { "Workspace path already exists; inspect instead of replacing" }
        require(allWorktrees().none { it.path.toAbsolutePath().normalize() == path }) {
            "Worktree already registered; inspect instead of replacing"
        }
        val args = when (checkout) {
            is Checkout.Branch -> {
                require(checkout.name.isNotBlank() && !checkout.name.startsWith("-") &&
                    !checkout.name.startsWith("refs/"))
                call("check-ref-format", "refs/heads/${checkout.name}")
                call("show-ref", "--verify", "refs/heads/${checkout.name}")
                // Git rejects a branch already checked out elsewhere.
                listOf("worktree", "add", "--", path.toString(), checkout.name)
            }
            is Checkout.Detached -> {
                verifyCommit(checkout.commit)
                listOf("worktree", "add", "--detach", "--", path.toString(), checkout.commit)
            }
        }
        Files.createDirectories(path.parent)
        require(layout.path(key) == path)
        call(*args.toTypedArray())
        val result = allWorktrees().single { it.path.toAbsolutePath().normalize() == path }
        check(when (checkout) {
            is Checkout.Branch -> result.branch == "refs/heads/${checkout.name}" && !result.detached
            is Checkout.Detached -> result.detached && result.head == checkout.commit
        }) { "Checkout differs from requested target; inspect without deleting" }
        return WorkspaceInfo(key, result)
    }
}

/** Attach a project-owned workspace policy to a RunnerSpec's execution boundary. */
fun managedWorktree(
    project: String,
    workspaces: GitWorkspaces,
    checkout: (Task) -> Checkout,
    environment: (Path) -> Environment
): Environment = reporting { task ->
    val key = WorkspaceKey(project, task.mission, task.participant.id)
    val target = checkout(task)
    val finished = task.repeatHandoverOf
    val workspace = if (finished == null) workspaces.acquire(key, target) else try {
        workspaces.acquireFinished(key, target, finished)
    } catch (e: IllegalStateException) { throw ProcessFailed(detail = "No agent was started. ${e.message.orEmpty()}") }
    val report = environment(workspace.git.path).report(task)
    if (finished != null) {
        fun changed(e: Exception): Nothing =
            throw ProcessFailed(report.usage, "The workspace changed during a read-only turn. ${e.message.orEmpty()}")
        try {
            check(Files.isDirectory(workspace.git.path, NOFOLLOW_LINKS)) { "The worktree is missing" }
            workspaces.acquireFinished(key, target, finished)
        } catch (e: IllegalStateException) { changed(e) } catch (e: IllegalArgumentException) { changed(e) }
    }
    val hasEvidence = report.command is Command.Handover || report.command is Command.Review
    // Selections of any other command prove nothing. They must not turn a valid question into a rejection.
    if (report.codeSelections.isEmpty()) report else if (!hasEvidence) report.copy(codeSelections = emptyList()) else {
        try {
            val selections = report.codeSelections.flatMap(CodeSelection::excerpts)
            require(selections.size <= 10) { "Too many code selections, at most 10 excerpts including split ranges" }
            val command = when (val input = report.command) {
                is Command.Handover -> input.copy(evidence = input.evidence.copy(
                    code = selections.map { workspaces.readCode(input.evidence.commit, it) }))
                is Command.Review -> input.copy(evidence = input.evidence.copy(
                    code = selections.map { workspaces.readCode(input.evidence.commit, it) }))
                else -> error("Code selections require a handover or review")
            }
            report.copy(command = command, codeSelections = emptyList())
        } catch (e: IllegalArgumentException) {
            throw EvidenceRejected(report, "Invalid source evidence: ${e.message.orEmpty()}")
        } catch (e: IllegalStateException) {
            throw EvidenceRejected(report, "Source evidence unavailable: ${e.message.orEmpty()}")
        } catch (e: IOException) {
            throw EvidenceRejected(report, "Source evidence unavailable: $e")
        }
    }
}

internal fun parseWorktrees(raw: String): List<WorktreeInfo> {
    val records = mutableListOf<WorktreeInfo>()
    val fields = mutableListOf<String>()
    fun finish() {
        if (fields.isEmpty()) return
        val path = fields.single { it.startsWith("worktree ") }.removePrefix("worktree ")
        records += WorktreeInfo(Path.of(path),
            fields.firstOrNull { it.startsWith("HEAD ") }?.removePrefix("HEAD "),
            fields.firstOrNull { it.startsWith("branch ") }?.removePrefix("branch "),
            "detached" in fields, fields.any { it == "locked" || it.startsWith("locked ") },
            fields.any { it == "prunable" || it.startsWith("prunable ") })
        fields.clear()
    }
    raw.split('\u0000').forEach { if (it.isEmpty()) finish() else fields += it }
    finish()
    return records
}
