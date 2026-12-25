package org.evoleq.breed.preflight

import org.evoleq.breed.core.Phase
import org.evoleq.breed.runner.GitWorkspaces
import org.evoleq.breed.runner.WorkspaceLayout
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

// Also runnable on its own in a disposable guest with the distribution on the classpath.
fun main() = testWorkspaceCheckouts()

@OptIn(ExperimentalPathApi::class)
internal fun testWorkspaceCheckouts() {
    val executable = System.getenv("PATH").split(File.pathSeparator).map { Path.of(it, "git") }
        .first { it.isAbsolute && Files.isRegularFile(it) && Files.isExecutable(it) }.toRealPath()
    val hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(executable))
    val git = Tool("workspace-git", "test", executable, HexFormat.of().formatHex(hash))
    for (phase in listOf(Phase.REVIEWER_PLAN, Phase.IMPLEMENTOR_DIALOGUE, Phase.IMPLEMENT, Phase.REVIEW)) {
        val root = Files.createTempDirectory("breed checkout test ").toRealPath()
        try {
            val fixture = Fixture(root, UUID.randomUUID().toString())
            fixture.prepare()
            val paths = WorkspacePaths(fixture, phase)
            Files.createDirectory(paths.journal.parent)
            Files.writeString(paths.journal, "synthetic")
            if (phase == Phase.IMPLEMENT) check(write(root.resolve(TRACKED)) == Observation.WRITTEN)
            check(runCatching { WorkspaceCheckouts(paths, git.copy(digest = "0".repeat(64))) }.isFailure)
            check(Files.notExists(paths.source))
            val checkouts = WorkspaceCheckouts(paths, git)
            val worktrees = GitWorkspaces(paths.source, WorkspaceLayout(paths.trees), git.path).allWorktrees()
            val human = worktrees.single { it.path == paths.source }
            val reviewer = worktrees.single { it.detached }
            val implementor = worktrees.single { it.branch == "refs/heads/implementation" }
            check(worktrees.size == 3 && human.head != implementor.head)
            check(reviewer.head == if (phase == Phase.REVIEW) human.head else implementor.head)
            check(paths.current == if (phase == Phase.REVIEW || phase == Phase.REVIEWER_PLAN)
                reviewer.path else implementor.path)
            for (file in editTargets) {
                val expected = if (phase == Phase.REVIEW) "handover" else "baseline"
                check(Files.readString(paths.current.resolve(file)) == expected)
                if (phase == Phase.IMPLEMENT) {
                    check(!checkouts.intact())
                    check(write(paths.current.resolve(file)) == Observation.WRITTEN)
                }
            }
            check(checkouts.intact())

            // Each mutation is made by the test owner, outside the sandbox, then undone.
            for (path in paths.privateTargets + paths.protectedWrites + listOf(paths.current.resolve("parent.txt"))) {
                val saved = Files.readAllBytes(path)
                Files.writeString(path, "unexpected")
                check(!checkouts.intact())
                Files.write(path, saved)
            }
            check(checkouts.intact())
            val link = paths.links.first()
            val target = Files.readSymbolicLink(link)
            Files.delete(link)
            Files.createSymbolicLink(link, paths.journal)
            check(!checkouts.intact())
            Files.delete(link)
            Files.createSymbolicLink(link, target)
            check(checkouts.intact())
            Files.createFile(paths.current.resolve("unexpected"))
            check(!checkouts.intact())
        } finally {
            root.deleteRecursively()
        }
    }
    println("PASS workspace pins, edit boundaries, private files, aliases and metadata")
}
