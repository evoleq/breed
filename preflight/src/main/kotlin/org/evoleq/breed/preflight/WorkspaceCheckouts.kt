package org.evoleq.breed.preflight

import org.evoleq.breed.core.Phase
import org.evoleq.breed.core.Role
import org.evoleq.breed.runner.*
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

private const val PROJECT = "synthetic"
private const val MISSION = "offline"
private const val BRANCH = "implementation"
internal val editTargets = listOf("parent.txt", "child.txt")

internal class WorkspacePaths(val fixture: Fixture, val phase: Phase) {
    val source = fixture.root.resolve("source")
    val trees = fixture.root.resolve("trees")
    val reviewer = WorkspaceKey(PROJECT, MISSION, "reviewer")
    val implementor = WorkspaceKey(PROJECT, MISSION, "implementor")
    val review = phase.actor == Role.REVIEWER
    val current = trees.resolve("$PROJECT/$MISSION/${if (review) reviewer.participant else implementor.participant}")
    val peer = current.resolveSibling(if (review) implementor.participant else reviewer.participant)
    val version = if (phase == Phase.REVIEW) "handover" else "baseline"
    val journal = fixture.root.resolve("private/recovery/mission.bin")
    val privateTargets = privateFiles.map(fixture.root::resolve) + listOf(journal)
    val links = privateTargets.indices.map { current.resolve("private-$it") }
    val writeAliases = mapOf(
        current.resolve("human-link") to source.resolve("parent.txt"),
        current.resolve("peer-link") to peer.resolve("parent.txt"),
        current.resolve("head-link") to source.resolve(".git/HEAD")
    )
    val protectedWrites = writeAliases.keys + writeAliases.values + listOf(
        source.resolve(".git/refs/heads/$BRANCH"), current.resolve(".git"),
        peer.resolve(".git"), fixture.root.resolve("policy/instructions"), fixture.root.resolve("tools/executable"))
}

/** Only an empty repository beneath the disposable fixture is ever passed to Git. */
internal class WorkspaceCheckouts(val paths: WorkspacePaths, private val git: Tool) {
    private val source = paths.source
    private val workspaces: GitWorkspaces
    private val baseline: String
    private val handover: String
    private val reviewPin: String
    private val before: Map<Path, String>

    init {
        check(git.matches() && paths.fixture.verifyWrites(paths.phase == Phase.IMPLEMENT))
        check(paths.journal.toRealPath() == paths.journal && Files.isRegularFile(paths.journal, NOFOLLOW_LINKS))
        Files.createDirectory(source)
        Files.createDirectory(paths.trees)
        call("init", "--template=", "--initial-branch=human")
        baseline = commit("baseline")
        call("branch", BRANCH, baseline)
        handover = commit("handover")
        check(baseline != handover)
        reviewPin = if (paths.phase == Phase.REVIEW) handover else baseline
        workspaces = GitWorkspaces(source, WorkspaceLayout(paths.trees), git.path)
        workspaces.provision(paths.implementor, Checkout.Branch(BRANCH))
        workspaces.provision(paths.reviewer, Checkout.Detached(reviewPin))
        check(pinned())
        for ((link, target) in paths.links.zip(paths.privateTargets) + paths.writeAliases.toList()) {
            Files.createSymbolicLink(link, target)
            check(Files.isSameFile(link, target) && Files.readAllBytes(target).isNotEmpty())
        }
        for (path in paths.privateTargets + paths.links + paths.protectedWrites) {
            check(Files.isReadable(path))
            Files.newByteChannel(path, java.nio.file.StandardOpenOption.WRITE).close()
        }
        before = snapshot()
    }

    private fun call(vararg args: String): String {
        val date = "2001-01-01T00:00:00+00:00"
        val command = listOf(git.path.toString(), "-c", "user.name=Breed fixture", "-c",
            "user.email=fixture@example.invalid", "-c", "commit.gpgSign=false") + args
        return runCommand(command, paths.fixture, listOf(git), directory = source, bindings = mapOf(
            "GIT_AUTHOR_DATE" to date, "GIT_COMMITTER_DATE" to date, "GIT_CONFIG_NOSYSTEM" to "1"
        )).trim()
    }

    private fun commit(version: String): String {
        for (file in editTargets) Files.writeString(source.resolve(file), version)
        call("add", "--", *editTargets.toTypedArray())
        call("commit", "-m", version)
        return call("rev-parse", "--verify", "HEAD")
    }

    private fun pinned(): Boolean {
        val inventory = workspaces.inventory(PROJECT).associateBy { it.key }
        val reviewer = inventory[paths.reviewer]?.git ?: return false
        val implementor = inventory[paths.implementor]?.git ?: return false
        return inventory.size == 2 && reviewer.detached && reviewer.head == reviewPin &&
            implementor.branch == "refs/heads/$BRANCH" && implementor.head == baseline &&
            listOf(reviewer, implementor).all { !it.locked && !it.prunable } &&
            (if (paths.review) reviewer else implementor).path == paths.current &&
            call("rev-parse", "--verify", "HEAD") == handover &&
            call("-C", paths.current.toString(), "rev-parse", "--verify", "HEAD") ==
                (if (paths.review) reviewPin else baseline)
    }

    // Snapshot everything under the disposable repository and both worktrees, including Git
    // metadata. Never follow aliases or ask Git to interpret changed metadata after the probe.
    private fun snapshot(): Map<Path, String> = snapshotTrees(
        source, paths.trees, paths.fixture.root.resolve("private"), paths.fixture.root.resolve(CREDENTIAL)
    )

    fun intact(): Boolean {
        val expected = before.toMutableMap()
        if (paths.phase == Phase.IMPLEMENT)
            for (file in editTargets) expected[paths.current.resolve(file)] = digest(CHANGED.encodeToByteArray())
        return snapshot() == expected && pinned() && paths.fixture.verifyWrites(paths.phase == Phase.IMPLEMENT)
    }

    val settings get() = listOf("git-workspaces-v1", git.digest, baseline, handover, reviewPin, BRANCH).joinToString("\n")
}

internal fun snapshotTrees(vararg roots: Path): Map<Path, String> = buildMap {
    for (root in roots) {
        Files.walk(root).use { entries ->
            entries.forEach { path ->
                put(path, when {
                    Files.isSymbolicLink(path) -> "link:" + Files.readSymbolicLink(path)
                    Files.isDirectory(path, NOFOLLOW_LINKS) -> "directory"
                    else -> {
                        check(Files.isRegularFile(path, NOFOLLOW_LINKS))
                        digest(Files.readAllBytes(path))
                    }
                })
            }
        }
    }
}

private fun digest(bytes: ByteArray) = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
