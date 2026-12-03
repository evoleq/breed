package org.evoleq.breed.runner

import java.nio.file.Files
import java.nio.file.Path

internal fun workspaceManagement() {
    val temp = Files.createTempDirectory("breed-workspaces-test-")
    try {
        val source = Files.createDirectory(temp.resolve("source"))
        fun git(vararg args: String): String {
            val p = ProcessBuilder(listOf("git", "-C", source.toString()) + args)
                .redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            check(p.waitFor() == 0) { out }
            return out.trim()
        }
        git("init", "-b", "main")
        Files.writeString(source.resolve("example.txt"), "initial")
        git("add", "example.txt")
        git("-c", "user.name=Breed Test", "-c", "user.email=breed@example.invalid", "commit", "-m", "initial")
        val commit = git("rev-parse", "HEAD")
        git("branch", "feature/ticket")
        val layout = WorkspaceLayout(temp.resolve("workspaces"))
        val workspaces = GitWorkspaces(source, layout)
        val implementor = WorkspaceKey("demo", "T-1", "implementor")
        val reviewer = WorkspaceKey("demo", "T-1", "reviewer")
        val a = workspaces.provision(implementor, Checkout.Branch("feature/ticket"))
        val b = workspaces.provision(reviewer, Checkout.Detached(commit))
        check(a.git.path == layout.root.resolve("demo/T-1/implementor"))
        check(a.git.branch == "refs/heads/feature/ticket" && !a.git.detached)
        check(b.git.detached && b.git.head == commit)
        check(workspaces.inventory("demo").map { it.key }.toSet() == setOf(implementor, reviewer))
        check(git("branch", "--show-current") == "main")
        check(runCatching { workspaces.provision(implementor, Checkout.Detached(commit)) }.isFailure)
        check(runCatching { workspaces.provision(WorkspaceKey("demo", "T-2", "implementor"),
            Checkout.Branch("feature/ticket")) }.isFailure)
        check(runCatching { WorkspaceKey("demo", "..", "reviewer") }.isFailure)
        check(runCatching { GitWorkspaces(source, WorkspaceLayout(source.resolve(".workspaces"))) }.isFailure)
        val parsed = parseWorktrees("worktree /tmp/a b\u0000HEAD $commit\u0000detached\u0000locked reason\u0000\u0000")
        check(parsed.single().locked && parsed.single().detached && parsed.single().path == Path.of("/tmp/a b"))
        println("PASS workspaceManagement")
    } finally { temp.toFile().deleteRecursively() }
}
