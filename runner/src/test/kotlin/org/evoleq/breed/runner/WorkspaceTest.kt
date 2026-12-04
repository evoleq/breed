package org.evoleq.breed.runner

import org.evoleq.breed.core.*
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
        val owner = Participant("owner", Role.HUMAN)
        val reviewerParticipant = Participant("reviewer", Role.REVIEWER)
        val state = Cooperation.start("T-1", listOf(owner, reviewerParticipant,
            Participant("implementor", Role.IMPLEMENTOR)))
        val environment = managedWorktree("demo", workspaces, { Checkout.Detached(commit) }) { path ->
            check(path == b.git.path)
            Environment { Command.Propose("Review in the reused worktree") }
        }
        val runner = Runner(FileMissionStore(temp.resolve("journal"), state),
            Herd(RunnerSpec("review", reviewerParticipant, environment)))
        check((runner.untilGate() as Tick.Gate).state.phase == Phase.INITIAL_GATE)
        Files.writeString(a.git.path.resolve("example.txt"), "second")
        git("-C", a.git.path.toString(), "-c", "user.name=Breed Test", "-c",
            "user.email=breed@example.invalid", "commit", "-am", "second")
        val next = git("-C", a.git.path.toString(), "rev-parse", "HEAD")
        check(workspaces.acquire(reviewer, Checkout.Detached(next)).git.head == next)
        Files.writeString(b.git.path.resolve("local.txt"), "keep this")
        check(runCatching { workspaces.acquire(reviewer, Checkout.Detached(commit)) }.isFailure)
        check(git("-C", b.git.path.toString(), "rev-parse", "HEAD") == next)
        check(Files.readString(b.git.path.resolve("local.txt")) == "keep this")
        val selection = CodeSelection("example.txt", 1, 1, CodeAspect.WORKFLOW, "Main workflow")
        Files.writeString(a.git.path.resolve("example.txt"), "uncommitted")
        check(workspaces.readCode(next, selection).source == "second")
        check(workspaces.readCode(commit, selection).source == "initial")
        fun rejection(invalid: CodeSelection) =
            checkNotNull(runCatching { workspaces.readCode(next, invalid) }.exceptionOrNull()).message.orEmpty()
        check("WORKFLOW example.txt:1-2: candidate file has only 1 lines" in rejection(selection.copy(lastLine = 2)))
        check("repository-relative path" in rejection(selection.copy(path = "../example.txt")))
        check("at most 40 lines" in rejection(selection.copy(lastLine = 41)))
        check("nonempty note" in rejection(selection.copy(note = "")))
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
