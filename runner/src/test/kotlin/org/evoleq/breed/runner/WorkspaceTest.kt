package org.evoleq.breed.runner

import org.evoleq.breed.core.*
import org.evoleq.breed.workflow.task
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
        run {
            Files.writeString(a.git.path.resolve("long.txt"), (1..200).joinToString("\n", postfix = "\n") { "line $it" })
            Files.write(a.git.path.resolve("latin.txt"), "caf\u00e9\n".toByteArray(Charsets.ISO_8859_1))
            git("-C", a.git.path.toString(), "add", "long.txt", "latin.txt")
            git("-C", a.git.path.toString(), "-c", "user.name=Breed Test", "-c", "user.email=breed@example.invalid",
                "commit", "-m", "long file", "--", "long.txt", "latin.txt")
            val candidate = git("-C", a.git.path.toString(), "rev-parse", "HEAD")
            val usage = UsageReport(UsageCoverage.PARTIAL, listOf(RequestUsage("request-1", "Example", "model", 10, 5, evidenceRef = "test")))
            fun range(first: Int, last: Int, path: String = "long.txt", note: String = "Main workflow") =
                CodeSelection(path, first, last, CodeAspect.WORKFLOW, note)
            val evidence = Evidence(candidate, listOf("test:demo"))
            fun review(vararg selections: CodeSelection,
                       command: Command = Command.Review(evidence, true, "Complete review")): AgentOutput {
                val reply = AgentOutput(command, usage = usage, codeSelections = selections.toList())
                val task = checkNotNull(state.task())
                return managedWorktree("excerpts", workspaces, { Checkout.Detached(candidate) }) { reporting { reply } }.report(task)
            }
            fun excerpts(vararg selections: CodeSelection) = (review(*selections).command as Command.Review).evidence.code
            fun rejected(vararg selections: CodeSelection) =
                runCatching { review(*selections) }.exceptionOrNull() as EvidenceRejected

            fun rejectedPlan() =
                runCatching { review(range(1, 1), command = Command.Propose("Plan")) }.exceptionOrNull() as EvidenceRejected

            // The observed case: 43 lines instead of at most 40.
            val split = excerpts(range(81, 123))
            check(split.map { it.selection.firstLine to it.selection.lastLine } == listOf(81 to 120, 121 to 123))
            check(split.joinToString("\n") { it.source } == (81..123).joinToString("\n") { "line $it" })
            check(split.map { it.selection.note } == listOf("[Breed split lines 81-123, part 1 of 2] Main workflow",
                "[Breed split lines 81-123, part 2 of 2] Main workflow"))
            check(split.all { it.selection.aspect == CodeAspect.WORKFLOW && it.valid() })
            check(excerpts(range(1, 40)).single().selection == range(1, 40))
            check(excerpts(range(1, 41)).size == 2 && excerpts(range(1, 80)).size == 2)
            for ((selection, reason) in listOf(
                range(1, 81) to "at most 40 lines", range(1, Int.MAX_VALUE) to "at most 40 lines",
                range(0, 42) to "1-based", range(190, 235) to "only 200 lines", range(1, 1, "latin.txt") to "latin.txt:1-1: candidate file is not valid UTF-8", range(1, 43, "../long.txt") to "repository-relative",
                range(1, 43, note = " ") to "at most 40 lines", range(1, 43, note = "x".repeat(2048)) to "at most 40 lines")) {
                val failure = rejected(selection)
                check(reason in failure.message.orEmpty()) { "Expected '$reason', got ${failure.message}" }
                check(failure.usage == usage && failure.reply.codeSelections == listOf(selection))
                check((failure.reply.command as Command.Review).explanation == "Complete review")
            }
            val handover = review(range(81, 123), command = Command.Handover(evidence)).command as Command.Handover
            check(handover.evidence.copy(code = emptyList()) == evidence && handover.evidence.code == split)
            val nine = (1..9).map { range(it, it) }.toTypedArray()
            check(excerpts(*nine, range(1, 40)).size == 10)
            check("including split ranges" in rejected(*nine, range(1, 41)).message.orEmpty())
            println("PASS a range slightly too long is split visibly, other invalid evidence is still rejected")

            // A repeated handover needs exactly the finished commit and nothing else in the worktree.
            val branch = Checkout.Branch("feature/ticket")
            val file = a.git.path.resolve("example.txt")
            var started = 0
            fun repeat(commit: String, during: () -> Unit = {}) = runCatching {
                managedWorktree("demo", workspaces, { branch }) { reporting { started++; during()
                    AgentOutput(Command.Handover(evidence), usage = usage) } }.report(checkNotNull(state.task()).copy(
                    phase = Phase.IMPLEMENT, participant = Participant("implementor", Role.IMPLEMENTOR), repeatHandoverOf = commit))
            }
            fun refused(reason: String, result: Result<AgentOutput>) = (result.exceptionOrNull() as ProcessFailed).also {
                check(it !is EvidenceRejected && reason in it.message.orEmpty()) { "Expected '$reason', got ${it.message}" }
            }
            refused("uncommitted changes", repeat(candidate))
            check(Files.readString(file) == "uncommitted") { "Leftover changes must stay" }
            git("-C", a.git.path.toString(), "checkout", "--", "example.txt")
            Files.writeString(a.git.path.resolve("new.txt"), "untracked")
            refused("uncommitted changes", repeat(candidate))
            Files.delete(a.git.path.resolve("new.txt"))
            refused("not at $next", repeat(next))
            check(started == 0)
            check(repeat(candidate).getOrThrow().command == Command.Handover(evidence) && started == 1)
            val changed = refused("changed during a read-only turn", repeat(candidate) { Files.writeString(file, "changed") })
            check(changed.usage == usage && Files.readString(file) == "changed")
            val moved = temp.resolve("moved")
            val gone = refused("changed during a read-only turn", run {
                git("-C", a.git.path.toString(), "checkout", "--", "example.txt")
                repeat(candidate) { Files.move(a.git.path, moved); Files.createSymbolicLink(a.git.path, moved) }
            })
            check(gone.usage == usage)
            Files.delete(a.git.path); Files.move(moved, a.git.path)
            val removed = refused("worktree is missing", repeat(candidate) { git("worktree", "remove", a.git.path.toString()) })
            check(removed.usage == usage && !Files.exists(a.git.path))
            workspaces.provision(implementor, branch)
            println("PASS a repeated handover needs the finished commit in an unchanged worktree")

            // Superfluous selections do not reject a question, but a repeated handover still accepts no question.
            val question = AgentOutput(Command.Ask("Which rule?"), usage = usage, codeSelections = listOf(range(1, 200)))
            val replies = ArrayDeque(listOf(question, AgentOutput(Command.Handover(evidence), codeSelections = listOf(range(1, 200))),
                question, AgentOutput(Command.Handover(evidence), codeSelections = listOf(range(1, 40)))))
            val writes = mutableListOf<Boolean>()
            val mission = Runner(FileMissionStore(temp.resolve("question-journal"), state), Herd(
                RunnerSpec("review", reviewerParticipant, Environment { Command.Propose("Plan") }),
                RunnerSpec("implement", Participant("implementor", Role.IMPLEMENTOR),
                    managedWorktree("demo", workspaces, { branch }) { reporting { task -> when (task.phase) {
                        Phase.IMPLEMENTOR_PLAN -> AgentOutput(Command.Propose("Plan"))
                        Phase.IMPLEMENTOR_DIALOGUE -> AgentOutput(Command.Agree(task.proposal!!.id))
                        else -> { writes += task.mayWrite
                            check(task.answers.map { it.text } == if (writes.size == 1) emptyList() else listOf("Rule A"))
                            replies.removeFirst() }
                    } } })))
            fun decide(command: Command) = mission.status().state.let {
                check(mission.human(Event(it.mission, "human-${it.revision}", it.revision, owner, command)) is Transition.Applied) }
            mission.untilGate(); decide(Command.Approve(mission.status().state.reviewerPlan!!.id))
            mission.untilGate(); decide(Command.Approve(mission.status().state.proposal!!.id))
            check((mission.untilGate() as Tick.Gate).state.question?.text == "Which rule?" && mission.status().claim == null)
            check(mission.status().usage.last().let { it.outcome == DispatchOutcome.APPLIED && it.report == usage })
            decide(Command.Resolve("Rule A"))
            val rejectedHandover = (mission.next() as Tick.Blocked).claim!!.id
            val refusedQuestion = mission.repeatHandover(owner, rejectedHandover, candidate)
            check("Only a handover of commit $candidate" in refusedQuestion.next.text)
            check(mission.status().state.phase == Phase.IMPLEMENT && mission.status().usage.last().outcome == DispatchOutcome.REJECTED)
            mission.repeatHandover(owner, mission.status().claim!!.id, candidate)
            check(mission.status().state.phase == Phase.REVIEW && writes == listOf(true, true, false, false))
            // Other replies still need valid evidence or none at all.
            check("require a handover or review" in rejectedPlan().message.orEmpty())
            println("PASS a question with superfluous selections is accepted, but not in a repeated handover")
        }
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
