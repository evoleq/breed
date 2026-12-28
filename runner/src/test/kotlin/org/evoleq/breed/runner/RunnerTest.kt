package org.evoleq.breed.runner

import org.evoleq.breed.core.*
import org.evoleq.breed.workflow.*
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

private val human = Participant("owner", Role.HUMAN)
private val reviewer = Participant("reviewer", Role.REVIEWER)
private val implementor = Participant("implementor", Role.IMPLEMENTOR)
private fun initial() = Cooperation.start("demo", listOf(human, reviewer, implementor))
private fun Runner.decide(command: Command) {
    val s = status().state
    check(human(Event(s.mission, "human-${s.revision}", s.revision, human, command)) is Transition.Applied)
}
private fun withStore(test: (Path) -> Unit) {
    val dir = Files.createTempDirectory("breed-runner-test-")
    try { test(dir) } finally { dir.toFile().deleteRecursively() }
}

private fun restartAndHandoffs() = withStore { dir ->
    val evidence = Evidence("a".repeat(40), listOf("test:demo"))
    val herd = Herd(RunnerSpec("review", reviewer, local(Agent { task -> when (task.phase) {
        Phase.REVIEWER_PLAN -> Command.Propose("Review plan")
        Phase.REVIEWER_DIALOGUE -> Command.Propose("Joint plan")
        Phase.REVIEW -> Command.Review(evidence, true, "OK")
        else -> error("unexpected phase")
    } })), RunnerSpec("implement", implementor, local(Agent { task -> when (task.phase) {
        Phase.IMPLEMENTOR_PLAN -> { check(task.reviewerPlan == null); Command.Propose("Implementation plan") }
        Phase.IMPLEMENTOR_DIALOGUE -> Command.Agree(task.proposal!!.id)
        Phase.IMPLEMENT -> if (task.answers.isEmpty()) Command.Ask("Unclear rule") else Command.Handover(evidence)
        else -> error("unexpected phase")
    } })))
    fun reopen() = Runner(FileMissionStore(dir, initial()), herd)
    var runner = reopen()
    check((runner.untilGate() as Tick.Gate).state.phase == Phase.INITIAL_GATE)
    runner = reopen(); runner.decide(Command.Approve(runner.status().state.reviewerPlan!!.id))
    check((runner.untilGate() as Tick.Gate).state.phase == Phase.PLAN_GATE)
    runner = reopen(); runner.decide(Command.Approve(runner.status().state.proposal!!.id))
    check((runner.untilGate() as Tick.Gate).state.phase == Phase.QUESTION)
    runner = reopen(); runner.decide(Command.Resolve("Use A"))
    check((runner.untilGate() as Tick.Gate).state.phase == Phase.FINAL_GATE)
    runner = reopen(); runner.decide(Command.Approve(runner.status().state.review!!.id))
    check((reopen().untilGate() as Tick.Gate).state.phase == Phase.DONE)
    println("PASS restartAndHandoffs")
}

private fun rejectedDialogue() = withStore { dir ->
    fun open(invalid: Boolean) = Runner(FileMissionStore(dir, initial()), Herd(
        RunnerSpec("review", reviewer, Environment { task ->
            if (invalid && task.phase == Phase.REVIEWER_DIALOGUE) Command.Agree(task.implementorPlan!!.id)
            else Command.Propose("Plan")
        }),
        RunnerSpec("implement", implementor, Environment { task ->
            task.proposal?.let { Command.Agree(it.id) } ?: Command.Propose("Independent plan")
        })
    ))
    val runner = open(true)
    runner.untilGate()
    runner.decide(Command.Approve(runner.status().state.reviewerPlan!!.id))
    val id = (runner.untilGate() as Tick.Blocked).claim!!.id
    val reopened = open(false)
    val before = reopened.status()
    check(reopened.output().next.kind == OutputKind.BLOCKED)
    check(reopened.next() is Tick.Pending)
    check(!reopened.releaseForRetry(reviewer, id))
    check(!reopened.releaseForRetry(human, "wrong"))
    check(reopened.releaseForRetry(human, id))
    check(!reopened.releaseForRetry(human, id))
    check(reopened.status() == before.copy(claim = null))
    check((reopened.untilGate() as Tick.Gate).state.phase == Phase.PLAN_GATE)
    check(reopened.status().usage.single { it.dispatchId == id }.outcome == DispatchOutcome.REJECTED)
    println("PASS rejectedDialogue")
}

private fun rejectedReadOnlyTurns() {
    val contract = VerificationContract("breed", "verify-v1", "local-verifier", requireCodeReview = true)
    val evidence = Evidence("a".repeat(40), listOf("test:demo"), CodeAspect.entries.map {
        CodeExcerpt(CodeSelection("example.kt", 1, 1, it, "Example"), "val example = true") })
    val usage = UsageReport(UsageCoverage.PARTIAL, listOf(RequestUsage("r1", "fixture", evidenceRef = "receipt:r1")))
    val incomplete = AgentOutput(Command.Review(evidence.copy(code = evidence.code.drop(1)), true, "Looks good"), usage = usage)

    /** Runs a mission up to [phase], whose first turn answers with [first]. Later turns answer correctly. */
    fun mission(phase: Phase, first: (Path) -> AgentOutput, test: (Runner, List<String>) -> Unit) = withStore { dir ->
        var failed = false
        val kept = mutableListOf<String>()
        lateinit var runner: Runner
        val agent = reporting { task ->
            if (task.phase == phase && !failed) { failed = true; first(dir) } else AgentOutput(when (task.phase) {
                Phase.IMPLEMENTOR_DIALOGUE -> Command.Agree(task.proposal!!.id)
                Phase.IMPLEMENT -> Command.Handover(evidence)
                Phase.REVIEW -> Command.Review(evidence, true, "Checked again")
                else -> Command.Propose("Plan")
            })
        }
        val genesis = Cooperation.start("demo", listOf(human, reviewer, implementor), verificationContract = contract)
        runner = Runner(FileMissionStore(dir, genesis),
            Herd(RunnerSpec("review", reviewer, agent), RunnerSpec("implement", implementor, agent)),
            rejectedReplies = { claim, reply, reason ->
                check(runner.status().usage.last().outcome != DispatchOutcome.STARTED) { "The outcome must be stored first" }
                kept += "${claim.id} $reason ${reply.command}"; "Kept as ${claim.id}"
            })
        while (runner.status().state.phase != phase) when (runner.status().state.phase) {
            Phase.INITIAL_GATE -> runner.decide(Command.Approve(runner.status().state.reviewerPlan!!.id))
            Phase.PLAN_GATE -> runner.decide(Command.Approve(runner.status().state.proposal!!.id))
            Phase.VERIFICATION -> check(runner.verified(contract.verifier, "verified", VerificationReceipt(contract.repository,
                contract.id, runner.status().state.handoverId!!, evidence.commit, true, "test", "report")) is Transition.Applied)
            else -> runner.next()
        }
        test(runner, kept)
    }
    fun invalidEvidence(): Nothing = throw EvidenceRejected(incomplete, "Invalid source evidence: example.kt")

    for (first in listOf<(Path) -> AgentOutput>({ incomplete }, { invalidEvidence() })) mission(Phase.REVIEW, first) { runner, kept ->
        val before = runner.status().state
        val blocked = runner.next() as Tick.Blocked
        val id = blocked.claim!!.id
        check("Kept as $id" in blocked.reason && kept.single().startsWith(id) && "Looks good" in kept.single())
        check("Missing code excerpts for: WORKFLOW" in blocked.reason || "example.kt" in blocked.reason) { blocked.reason }
        check(runner.status().state == before && runner.status().usage.last().outcome == DispatchOutcome.REJECTED)
        check(runner.status().usage.last().report == usage)
        check("The owner can release" in runner.output().next.text && runner.next() is Tick.Pending && kept.size == 1)
        check(!runner.releaseForRetry(reviewer, id) && !runner.releaseForRetry(human, "wrong"))
        check(runner.releaseForRetry(human, id) && !runner.releaseForRetry(human, id))
        check(runner.status().state == before)
        check((runner.untilGate() as Tick.Gate).state.phase == Phase.FINAL_GATE)
        check(runner.status().state.review!!.command.explanation == "Checked again")
        check(runner.status().usage.single { it.dispatchId == id }.outcome == DispatchOutcome.REJECTED)
    }
    // An implementation turn may have changed something. Its rejected handover must not start the work again.
    mission(Phase.IMPLEMENT, { AgentOutput(Command.Handover(evidence.copy(code = emptyList()))) }) { runner, kept ->
        val id = (runner.next() as Tick.Blocked).claim!!.id
        check(kept.size == 1 && runner.status().usage.last().outcome == DispatchOutcome.REJECTED)
        check("cannot be released" in runner.output().next.text && !runner.releaseForRetry(human, id))
    }
    mission(Phase.IMPLEMENT, { invalidEvidence() }) { runner, kept ->
        val blocked = runner.next() as Tick.Blocked
        check("Reply rejected" in blocked.reason && kept.size == 1)
        check(runner.status().usage.last().outcome == DispatchOutcome.REJECTED && !runner.releaseForRetry(human, blocked.claim!!.id))
    }
    // Stopped by the owner while the reviewer was working.
    mission(Phase.REVIEW, { dir ->
        Runner(FileMissionStore(dir, Cooperation.start("demo", listOf(human, reviewer, implementor),
            verificationContract = contract)), Herd()).decide(Command.Stop("Withdraw"))
        invalidEvidence()
    }) { runner, kept ->
        check(runner.next() is Tick.Revoked && kept.isEmpty())
        check(runner.status().claim == null && runner.status().usage.last().outcome == DispatchOutcome.REVOKED)
    }
    println("PASS rejectedReadOnlyTurns")
}

private fun repeatedHandover() {
    val commit = "a".repeat(40)
    val evidence = Evidence(commit, listOf("test:demo"))
    fun invalid(): Nothing = throw EvidenceRejected(AgentOutput(Command.Handover(evidence)), "Invalid source evidence")

    /** Implementation turns answer with [turns] in order. Each one records whether it was allowed to write. */
    fun mission(vararg turns: (Path) -> Command, test: (() -> Runner, List<Boolean>) -> Unit) = withStore { dir ->
        val writes = mutableListOf<Boolean>()
        val herd = Herd(RunnerSpec("review", reviewer, Environment { task ->
            if (task.phase == Phase.REVIEW) Command.Review(evidence, false, "Work is missing") else Command.Propose("Plan")
        }), RunnerSpec("implement", implementor, Environment { task -> when (task.phase) {
            Phase.IMPLEMENTOR_PLAN -> Command.Propose("Plan")
            Phase.IMPLEMENTOR_DIALOGUE -> Command.Agree(task.proposal!!.id)
            else -> { writes += task.mayWrite; check(task.mayWrite == (task.repeatHandoverOf != commit)); turns[writes.size - 1](dir) }
        } }))
        fun reopen() = Runner(FileMissionStore(dir, initial()), herd)
        reopen().run { untilGate(); decide(Command.Approve(status().state.reviewerPlan!!.id))
            untilGate(); decide(Command.Approve(status().state.proposal!!.id)) }
        test(::reopen, writes)
    }
    fun Runner.blockedId() = (next() as Tick.Blocked).claim!!.id
    fun Runner.repeat(id: String) = repeatHandover(human, id, commit)
    fun Runner.outcome() = status().usage.last().outcome

    // Rejected twice, once for a different commit and once for a question. Then accepted without write access.
    mission({ invalid() }, { Command.Handover(evidence.copy(commit = "b".repeat(40))) }, { Command.Ask("Continue?") },
        { Command.Handover(evidence) }, { Command.Ask("Which rule?") }) { reopen, writes ->
        val first = reopen().blockedId()
        val before = reopen().status()
        for (attempt in listOf<(Runner) -> Unit>({ it.repeatHandover(reviewer, first, commit) },
            { it.repeatHandover(human, "wrong", commit) }, { it.repeatHandover(human, first, "aaaaaaa") }))
            check(runCatching { attempt(reopen()) }.isFailure)
        check(reopen().status() == before && reopen().next() is Tick.Pending && writes == listOf(true))
        var id = first
        for (round in 1..2) {
            val blocked = reopen().repeat(id)
            check("Only a handover of commit $commit" in blocked.next.text && reopen().outcome() == DispatchOutcome.REJECTED)
            check(runCatching { reopen().repeat(id) }.isFailure) { "An authorization must not work twice" }
            id = reopen().status().claim!!.id
            check(!reopen().releaseForRetry(human, id) && reopen().status().state == before.state)
        }
        reopen().repeat(id)
        check(writes == listOf(true, false, false, false))
        reopen().status().let {
            check(it.claim == null && it.state.phase == Phase.REVIEW && it.state.handover == evidence)
            check(it.usage.takeLast(4).map { record -> record.outcome } ==
                List(3) { DispatchOutcome.REJECTED } + DispatchOutcome.APPLIED)
        }
        // The review requests changes. That is a new implementation turn with write access.
        check((reopen().untilGate() as Tick.Gate).state.phase == Phase.QUESTION && writes.last())
    }
    // A failed repetition must not open a way back to the implementation work, also after human feedback.
    mission({ invalid() }, { error("crash") }, { throw QuotaDeferred(Instant.now().minusSeconds(1)) }, { Command.Handover(evidence) }) {
        reopen, writes ->
        val first = reopen().blockedId()
        reopen().decide(Command.SubmitFeedback(FeedbackKind.OBSERVATION, Role.IMPLEMENTOR, Phase.FINAL_GATE, "Check the ranges"))
        reopen().repeat(first)
        val crashed = reopen().status().claim!!.id
        check(reopen().outcome() == DispatchOutcome.UNCERTAIN && !reopen().releaseForRetry(human, crashed))
        check("can only ask for a handover" in reopen().output().next.text)
        check("No provider quota" in reopen().repeat(crashed).next.text)
        reopen().status().let { check(it.claim!!.id == crashed && it.quotaWait == null && it.usage.last().outcome == DispatchOutcome.UNCERTAIN) }
        check(reopen().resumeDueQuota() == null && reopen().next() is Tick.Pending && writes.size == 3)
        reopen().repeat(crashed)
        check(reopen().status().state.phase == Phase.REVIEW && writes == listOf(true, false, false, false))
        check(reopen().status().usage.single { it.dispatchId == crashed }.outcome == DispatchOutcome.RECONCILED_RETRY)
    }
    // A crashed implementation can still be released, or its committed work can be handed over.
    mission({ error("crash") }, { error("crash") }, { Command.Handover(evidence) }) { reopen, writes ->
        check(reopen().releaseForRetry(human, reopen().blockedId()))
        reopen().repeat(reopen().blockedId())
        check(reopen().status().state.phase == Phase.REVIEW && writes == listOf(true, true, false))
    }
    // Two requests for the same dispatch: both pass the first check, but only one starts a turn.
    lateinit var again: () -> Unit
    mission({ invalid() }, { again(); Command.Ask("Not a handover") }) { reopen, writes ->
        val first = reopen().blockedId()
        again = {
            val active = reopen().status().claim!!.id
            for (id in listOf(first, active)) check(runCatching { reopen().repeat(id) }.isFailure)
            check(!reopen().releaseForRetry(human, active))
        }
        lateinit var winner: Snapshot
        val late = reopen().repeatHandover(human, first, commit) { reopen().repeat(first); winner = reopen().status() }
        check("The implementation turn changed" in late.next.text && writes == listOf(true, false))
        check(reopen().status() == winner && reopen().outcome() == DispatchOutcome.REJECTED)
    }
    // The lock ends with its implementation phase. A crash after the review requested changes can be released.
    mission({ invalid() }, { Command.Handover(evidence) }, { error("crash") }) { reopen, writes ->
        reopen().repeat(reopen().blockedId())
        check(reopen().next() is Tick.Advanced && reopen().status().state.phase == Phase.IMPLEMENT)
        check(reopen().releaseForRetry(human, reopen().blockedId()) && writes == listOf(true, false, true))
    }
    // Stopped by the owner during an implementation whose evidence is invalid.
    mission({ dir -> Runner(FileMissionStore(dir, initial()), Herd()).decide(Command.Stop("Withdraw")); invalid() }) { reopen, _ ->
        check(reopen().next() is Tick.Revoked && reopen().status().claim == null && reopen().outcome() == DispatchOutcome.REVOKED)
    }
    // Stopped by the owner during the repetition.
    mission({ invalid() }, { dir ->
        Runner(FileMissionStore(dir, initial()), Herd()).decide(Command.Stop("Withdraw")); Command.Handover(evidence)
    }) { reopen, _ ->
        reopen().repeat(reopen().blockedId())
        check(reopen().status().state.phase == Phase.HALTED && reopen().status().claim == null)
        check(reopen().outcome() == DispatchOutcome.REVOKED && reopen().status().state.handover == null)
    }
    println("PASS repeatedHandover")
}

private fun longTexts() {
    // 65,535 encoded bytes fit. Characters can need two or three of them, and an emoji needs six.
    for ((fits, tooLong) in listOf("a".repeat(65_535) to "a".repeat(65_536), "\u00e4".repeat(32_767) to "\u00e4".repeat(32_768),
        "\u20ac".repeat(21_845) to "\u20ac".repeat(21_846), "\ud83d\ude00".repeat(10_922) to "\ud83d\ude00".repeat(10_923))) withStore { dir ->
        val usage = UsageReport(UsageCoverage.PARTIAL, listOf(RequestUsage("r1", "fixture", evidenceRef = "receipt:r1")))
        val replies = ArrayDeque(listOf(tooLong, fits))
        var kept = ""
        val runner = Runner(FileMissionStore(dir, initial()), Herd(RunnerSpec("review", reviewer, reporting {
            AgentOutput(Command.Ask(replies.removeFirst()), usage = usage) })),
            rejectedReplies = { _, reply, _ -> kept = (reply.command as Command.Ask).text; "Kept" })
        val blocked = runner.next() as Tick.Blocked
        check("65,535 bytes" in blocked.reason && kept == tooLong)
        check(runner.status().usage.single().let { it.outcome == DispatchOutcome.REJECTED && it.report == usage })
        check(runner.releaseForRetry(human, blocked.claim!!.id) && runner.next() is Tick.Advanced)
        val before = Runner(FileMissionStore(dir, initial()), Herd()).status()
        check(before.state.question!!.text == fits)
        check(runner.human(Event("demo", "long", before.state.revision, human, Command.Resolve(tooLong))) is Transition.Rejected)
        check(runner.status() == before)
        runner.decide(Command.Resolve(fits))
    }
    withStore { dir ->
        val before = Runner(FileMissionStore(dir, initial()), Herd()).status()
        check(Runner(FileMissionStore(dir, initial()), Herd()).human(Event("demo", "e".repeat(65_536), 0, human,
            Command.Stop("Withdraw"))) is Transition.Rejected)
        check(Runner(FileMissionStore(dir, initial()), Herd()).status() == before)
    }
    println("PASS longTexts")
}

/** Too many entries reject the handover like any other rule. The finished work must not start again. */
private fun tooManyEntries() {
    val commit = "a".repeat(40)
    val handover = AgentOutput(Command.Handover(Evidence(commit, listOf("test:demo"))), usage = UsageReport(UsageCoverage.PARTIAL,
        listOf(RequestUsage("r1", "fixture", evidenceRef = "receipt:r1"))))
    fun messages(count: Int) = handover.copy(messages = List(count) { Message(Role.HUMAN, "Note $it") })
    fun references(count: Int) = handover.copy(command = Command.Handover(Evidence(commit, List(count) { "test:$it" })))
    for ((tooMany, fits) in listOf(messages(101) to messages(100), references(10_001) to references(10_000))) withStore { dir ->
        val replies = ArrayDeque(listOf(tooMany, fits))
        val writes = mutableListOf<Boolean>()
        var kept: AgentOutput? = null
        val runner = Runner(FileMissionStore(dir, initial()), Herd(
            RunnerSpec("review", reviewer, Environment { Command.Propose("Plan") }),
            RunnerSpec("implement", implementor, reporting { task -> when (task.phase) {
                Phase.IMPLEMENTOR_PLAN -> AgentOutput(Command.Propose("Plan"))
                Phase.IMPLEMENTOR_DIALOGUE -> AgentOutput(Command.Agree(task.proposal!!.id))
                else -> { writes += task.mayWrite; replies.removeFirst() }
            } })), rejectedReplies = { _, reply, _ -> kept = reply; "Kept" })
        runner.untilGate(); runner.decide(Command.Approve(runner.status().state.reviewerPlan!!.id))
        runner.untilGate(); runner.decide(Command.Approve(runner.status().state.proposal!!.id))
        val id = (runner.next() as Tick.Blocked).claim!!.id
        check(kept == tooMany && runner.status().usage.last().let { it.outcome == DispatchOutcome.REJECTED && it.report == handover.usage })
        check(runCatching { runner.markEnded(human, id) }.isFailure && !runner.releaseForRetry(human, id))
        runner.repeatHandover(human, id, commit)
        check(Runner(FileMissionStore(dir, initial()), Herd()).status().state.phase == Phase.REVIEW && writes == listOf(true, false))
    }
    println("PASS tooManyEntries")
}

/** Runs in its own process until the test kills it. */
private fun hangingTurn(directory: String) {
    Runner(FileMissionStore(Path.of(directory), initial()), Herd(RunnerSpec("review", reviewer, Environment {
        println("running"); Thread.sleep(60_000); error("too late") }))).next()
}

private fun breedEndsDuringTurn() = withStore { dir ->
    val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
    val process = ProcessBuilder(java, "-cp",
        System.getProperty("java.class.path"), "org.evoleq.breed.runner.RunnerTestKt", "hang", dir.toString())
        .redirectErrorStream(true).start()
    val runner = Runner(FileMissionStore(dir, initial()), Herd(RunnerSpec("review", reviewer, Environment { Command.Propose("Plan") })))
    try {
        check(process.inputStream.bufferedReader().readLine() == "running")
        val id = runner.status().claim!!.id
        // Repeated, because a check must not drop the lock.
        repeat(2) { check("still running" in runCatching { runner.markEnded(human, id) }.exceptionOrNull()?.message.orEmpty()) }
        check("mark it as ended" in runner.output().next.text)
        process.destroyForcibly().waitFor()
        val before = runner.status()
        check(before.usage.single().outcome == DispatchOutcome.STARTED && !runner.releaseForRetry(human, id))
        for (attempt in listOf({ runner.markEnded(reviewer, id) }, { runner.markEnded(human, "wrong") }))
            check(runCatching(attempt).isFailure && runner.status() == before)
        check(runner.markEnded(human, id)) { "Breed knows that this turn has ended" }
        check(runner.status().usage.single().outcome == DispatchOutcome.UNCERTAIN && runner.next() is Tick.Pending)
        check(runCatching { runner.markEnded(human, id) }.isFailure)
        check(runner.releaseForRetry(human, id) && runner.next() is Tick.Advanced)
    } finally { process.destroyForcibly() }
    check(Files.list(dir).use { files -> files.noneMatch { it.fileName.toString().startsWith("turn-") } })

    // Within one process, a running turn is protected as well, also after a stop.
    val other = Files.createDirectory(dir.resolve("same-process"))
    lateinit var same: Runner
    same = Runner(FileMissionStore(other, initial()), Herd(RunnerSpec("review", reviewer, Environment {
        val id = same.status().claim!!.id
        check(runCatching { same.markEnded(human, id) }.isFailure)
        // The refused attempt must not have dropped the lock for other processes.
        val answer = ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
            "org.evoleq.breed.runner.RunnerTestKt", "ended", other.toString(), id).redirectErrorStream(true).start()
        check(answer.inputStream.bufferedReader().readText().trim() == "RUNNING")
        same.decide(Command.Stop("Withdraw"))
        check(runCatching { same.markEnded(human, id) }.isFailure)
        Command.Propose("Late")
    })))
    check(same.next() is Tick.Revoked)
    // A turn from a version without the lock, or a store that cannot tell.
    val store = FileMissionStore(Files.createDirectory(dir.resolve("old")), initial())
    val claim = Claim("old-turn", 0, reviewer, "review")
    store.transact { Update(it.copy(claim = claim).recordUsage(claim, DispatchOutcome.STARTED), Unit) }
    val unknown = object : MissionStore { override fun <T> transact(change: (Snapshot) -> Update<T>): T = store.transact(change) }
    check(runCatching { Runner(unknown, Herd()).markEnded(human, claim.id) }.isFailure)
    check(!Runner(store, Herd()).markEnded(human, claim.id)) { "Without a lock Breed must say that it could not check" }
    check(store.transact { Update(it, it) }.usage.single().outcome == DispatchOutcome.UNCERTAIN)
    println("PASS breedEndsDuringTurn")
}

private fun durableClaim() = withStore { dir ->
    val store = FileMissionStore(dir, initial())
    var executions = 0
    lateinit var runner: Runner
    val herd = Herd(RunnerSpec("review", reviewer, Environment {
        executions++
        check(Runner(FileMissionStore(dir, initial()), Herd()).next() is Tick.Pending)
        error("uncertain external effect")
    }))
    runner = Runner(store, herd)
    val failed = runner.next() as Tick.Blocked
    val reopened = Runner(FileMissionStore(dir, initial()), herd)
    check((reopened.next() as Tick.Pending).claim == failed.claim && executions == 1)
    check(reopened.output().usage.single().outcome == DispatchOutcome.UNCERTAIN)
    check(reopened.output().usage.single().report.coverage == UsageCoverage.UNKNOWN)
    reopened.decide(Command.Stop("Withdraw"))
    check(reopened.status().state.phase == Phase.HALTED)
    println("PASS durableClaim")
}

private fun operatorReconcilesUncertainDispatch() = withStore { dir ->
    lateinit var runner: Runner
    val herd = Herd(RunnerSpec("review", reviewer, Environment {
        val active = checkNotNull(runner.status().claim)
        check(!runner.releaseForRetry(human, active.id))
        error("effect outcome unknown")
    }))
    runner = Runner(FileMissionStore(dir, initial()), herd)
    val failed = runner.next() as Tick.Blocked
    val id = checkNotNull(failed.claim).id
    val reopened = Runner(FileMissionStore(dir, initial()), herd)
    check(!reopened.releaseForRetry(reviewer, id))
    check(!reopened.releaseForRetry(human, "different-dispatch"))
    check(reopened.releaseForRetry(human, id))
    check(!reopened.releaseForRetry(human, id))
    val recovered = Runner(FileMissionStore(dir, initial()), herd).status()
    check(recovered.claim == null && recovered.state.revision == 0L)
    check(recovered.usage.single().outcome == DispatchOutcome.RECONCILED_RETRY)
    println("PASS operatorReconcilesUncertainDispatch")
}

private fun revokeDuringEffect() = withStore { dir ->
    val store = FileMissionStore(dir, initial())
    val herd = Herd(RunnerSpec("review", reviewer, Environment {
        Runner(FileMissionStore(dir, initial()), Herd()).decide(Command.Stop("Withdraw"))
        Command.Propose("Late result")
    }))
    val runner = Runner(store, herd)
    check(runner.next() is Tick.Revoked)
    check(runner.status().state.phase == Phase.HALTED && runner.status().claim == null)
    check(runner.output().usage.single().outcome == DispatchOutcome.REVOKED)
    println("PASS revokeDuringEffect")
}

private fun subprocess() = withStore { dir ->
    val executable = Path.of(System.getProperty("java.home"), "bin", "java").toString()
    val cp = System.getProperty("java.class.path").split(java.io.File.pathSeparator)
        .joinToString(java.io.File.pathSeparator) { Path.of(it).toAbsolutePath().toString() }
    val codec = object : TaskCodec {
        override fun encode(task: Task) = task.mission.toByteArray()
        override fun decode(output: ByteArray) = Command.Propose(output.toString(Charsets.UTF_8))
    }
    val environment = ProcessEnvironment(listOf(executable, "-cp", cp, "org.evoleq.breed.runner.RunnerTestKt", "worker"),
        dir, emptyMap(), codec, timeoutSeconds = 10)
    val runner = Runner(FileMissionStore(dir, initial()), Herd(RunnerSpec("process", reviewer, environment)))
    check((runner.next() as Tick.Advanced).state.reviewerPlan!!.text == "plan:demo")
    val bounded = ProcessEnvironment(listOf(executable, "-cp", cp,
        "org.evoleq.breed.runner.RunnerTestKt", "worker"), dir, emptyMap(), codec,
        timeoutSeconds = 10, maxBytes = 8)
    val failure = runCatching { bounded.report(checkNotNull(initial().task())) }.exceptionOrNull()
    check(failure is ProcessOutputLimitExceeded && failure.message == "Process stdout exceeded 8 bytes")
    check(failure.channel == "stdout" && failure.maxBytes == 8)
    println("PASS subprocess")
}

private fun explicitOutput() = withStore { dir ->
    val agent = reporting { AgentOutput(Command.Ask("Which domain rule applies?"),
        listOf(Message(Role.HUMAN, "Sources checked."), Message(Role.IMPLEMENTOR, "Context for later."))) }
    val herd = Herd(RunnerSpec("review", reviewer, agent))
    val runner = Runner(FileMissionStore(dir, initial()), herd)
    val report = runner.runWithOutput()
    check(report.next.kind == OutputKind.QUESTION && report.next.requiresResponse)
    check(report.next.to == Role.HUMAN)
    check(report.notices.count { it.kind == OutputKind.MESSAGE } == 2)
    check(report.render().contains("[QUESTION]") && report.render().contains("[MESSAGE]"))
    val reopened = Runner(FileMissionStore(dir, initial()), herd)
    check(reopened.output() == report)
    check(reopened.output(report.revision).notices.isEmpty())
    check(reopened.output(report.revision).next.requiresResponse)
    reopened.decide(Command.Resolve("Rule A"))
    val planRunner = Runner(FileMissionStore(dir, initial()),
        Herd(RunnerSpec("review", reviewer, local(Agent { Command.Propose("Plan") }))))
    val gate = planRunner.runWithOutput()
    check(gate.next.kind == OutputKind.APPROVAL_REQUIRED && gate.next.targetId != null)
    planRunner.decide(Command.Approve(gate.next.targetId!!))
    check(planRunner.status().state.task()!!.messages.isEmpty())
    val noAdapter = Runner(FileMissionStore(dir, initial()), Herd()).runWithOutput()
    check(noAdapter.next.kind == OutputKind.BLOCKED && noAdapter.next.requiresResponse)
    println("PASS explicitOutput")
}

private fun usageAccounting() = withStore { dir ->
    val q = RequestUsage("r1", "fixture", "model-a", 1200, 300, 1500,
        "0.5".toBigDecimal(), "fixture-credit", "receipt:r1")
    val agent = reporting { AgentOutput(Command.Ask("Which rule?"),
        usage = UsageReport(UsageCoverage.COMPLETE, listOf(q))) }
    val runner = Runner(FileMissionStore(dir, initial()), Herd(RunnerSpec("review", reviewer, agent)))
    val report = runner.runWithOutput()
    check(report.next.kind == OutputKind.QUESTION)
    check(report.usage.single().outcome == DispatchOutcome.APPLIED)
    check(report.usage.single().report.requests.single() == q)
    check(report.render().contains("[USAGE]") && report.render().contains("total=1500"))
    val reopened = Runner(FileMissionStore(dir, initial()), Herd())
    check(reopened.output() == report)
    reopened.decide(Command.Resolve("Rule A"))
    val bad = reporting { AgentOutput(Command.Approve("not-authorized"),
        usage = UsageReport(UsageCoverage.PARTIAL, listOf(q.copy(requestId = "r2", credits = null, creditUnit = null)))) }
    val rejected = Runner(FileMissionStore(dir, initial()), Herd(RunnerSpec("review", reviewer, bad))).runWithOutput()
    check(rejected.next.kind == OutputKind.BLOCKED)
    check(rejected.usage.last().outcome == DispatchOutcome.REJECTED)
    check(reopened.releaseForRetry(human, rejected.usage.last().dispatchId))
    check(rejected.usage.knownUsage().single { it.unit == "total_tokens" }.amount == "3000".toBigDecimal())
    check(rejected.usage.knownUsage().single { it.unit == "credits:fixture-credit" }.amount == "0.5".toBigDecimal())
    check(rejected.render().contains("credits=unknown"))
    check((report.usage + report.usage).knownUsage() == report.usage.knownUsage())
    check((report.usage + rejected.usage.last().copy(report = UsageReport(UsageCoverage.COMPLETE,
        listOf(q.copy(totalTokens = 1700))))).conflictingReceipts() == 1)
    println("PASS usageAccounting")
}

private fun feedbackSurvivesHandoffAndBlocksApproval() = withStore { dir ->
    val evidence = Evidence("a".repeat(40), listOf("test:export"))
    val feedbackId = "human-2"
    val herd = Herd(RunnerSpec("review", reviewer, local(Agent { task -> when (task.phase) {
        Phase.REVIEWER_PLAN -> Command.Propose("Check export")
        Phase.REVIEWER_DIALOGUE -> Command.Propose("Review export on candidate")
        Phase.REVIEW -> {
            check(task.feedback.single().id == feedbackId)
            check(task.feedback.single().status == FeedbackStatus.ACKNOWLEDGED)
            Command.Review(evidence, true, "Export tested under an alternate hypothesis")
        }
        else -> error("unexpected phase")
    } })), RunnerSpec("implement", implementor, local(Agent { task -> when (task.phase) {
        Phase.IMPLEMENTOR_PLAN -> Command.Propose("Investigate export")
        Phase.IMPLEMENTOR_DIALOGUE -> Command.Agree(task.proposal!!.id)
        Phase.IMPLEMENT -> if (task.feedback.single().status == FeedbackStatus.OPEN)
            Command.AddressFeedback(feedbackId, FeedbackStatus.ACKNOWLEDGED, "Will check role assignment")
        else Command.Handover(evidence)
        else -> error("unexpected phase")
    } })))
    fun reopen() = Runner(FileMissionStore(dir, initial()), herd)
    val runner = reopen()
    check((runner.untilGate() as Tick.Gate).state.phase == Phase.INITIAL_GATE)
    runner.decide(Command.Approve(runner.status().state.reviewerPlan!!.id))
    runner.decide(Command.SubmitFeedback(FeedbackKind.HYPOTHESIS, Role.IMPLEMENTOR,
        Phase.FINAL_GATE, "Export is disabled because the auction role was not assigned"))
    check((reopen().untilGate() as Tick.Gate).state.phase == Phase.PLAN_GATE)
    runner.decide(Command.Approve(runner.status().state.proposal!!.id))
    check((runner.untilGate() as Tick.Gate).state.phase == Phase.FINAL_GATE)
    val restarted = reopen()
    val state = restarted.status().state
    check(restarted.output().next.kind == OutputKind.HUMAN_FEEDBACK)
    val reviewId = checkNotNull(state.review).id
    val prematureApproval = Event(state.mission, "premature", state.revision, human,
        Command.Approve(reviewId))
    check(restarted.human(prematureApproval) is Transition.Rejected)
    restarted.decide(Command.AddressFeedback(feedbackId, FeedbackStatus.DEFERRED, "Separate follow-up"))
    restarted.decide(Command.Approve(reviewId))
    check(reopen().status().state.phase == Phase.DONE)
    println("PASS feedbackSurvivesHandoffAndBlocksApproval")
}

private fun feedbackDuringDispatchIsDurable() = withStore { dir ->
    lateinit var runner: Runner
    val herd = Herd(RunnerSpec("review", reviewer, local(Agent { task ->
        check(task.feedback.isEmpty())
        runner.decide(Command.SubmitFeedback(FeedbackKind.QUESTION, Role.REVIEWER,
            Phase.INITIAL_GATE, "Does this plan cover the permissions setup?"))
        check(runner.status().claim != null)
        Command.Propose("Review the existing export scenario")
    })))
    runner = Runner(FileMissionStore(dir, initial()), herd)
    check(runner.next() is Tick.Advanced)
    val reopened = Runner(FileMissionStore(dir, initial()), herd)
    val state = reopened.status().state
    check(state.phase == Phase.INITIAL_GATE && state.feedback.values.single().pending)
    check(reopened.output().next.kind == OutputKind.HUMAN_FEEDBACK)
    println("PASS feedbackDuringDispatchIsDurable")
}

private fun singleFundedTurn() = withStore { dir ->
    var implementations = 0
    val herd = Herd(RunnerSpec("review", reviewer, Environment { Command.Propose("Plan") }),
        RunnerSpec("implement", implementor, Environment { task ->
            when (task.phase) {
                Phase.IMPLEMENTOR_PLAN -> Command.Propose("Independent plan")
                Phase.IMPLEMENTOR_DIALOGUE -> Command.Agree(task.proposal!!.id)
                Phase.IMPLEMENT -> {
                    if (++implementations == 1) throw QuotaDeferred(Instant.now().plusSeconds(3600))
                    Command.Handover(Evidence("a".repeat(40), listOf("test:fixture")))
                }
                else -> error("Unexpected phase")
            }
        }))
    val r = Runner(FileMissionStore(dir, initial()), herd)
    r.untilGate()
    r.decide(Command.Approve(r.status().state.reviewerPlan!!.id))
    r.untilGate()
    r.decide(Command.Approve(r.status().state.proposal!!.id))
    val wait = r.untilGate() as Tick.WaitingForQuota
    val id = wait.wait.dispatchId
    check(runCatching { r.resumeImplementationOnce(reviewer, id) }.isFailure)
    check(runCatching { r.resumeImplementationOnce(human, "wrong") }.isFailure)
    check(r.next() == wait)
    r.resumeImplementationOnce(human, id)
    check(r.status().state.phase == Phase.REVIEW && r.status().claim == null)
    check(runCatching { r.resumeImplementationOnce(human, id) }.isFailure)
    check(implementations == 2)
    println("PASS singleFundedTurn")
}

private fun resumesAfterQuotaReset() = withStore { dir ->
    val start = Instant.parse("2026-12-03T08:00:00Z")
    val reset = start.plusSeconds(5 * 3600)
    var calls = 0
    val herd = Herd(RunnerSpec("review", reviewer, local(Agent {
        calls++
        if (calls == 1) throw QuotaDeferred(reset)
        Command.Propose("Review candidate after quota reset")
    })))
    fun runnerAt(time: Instant) = Runner(FileMissionStore(dir, initial()), herd,
        Clock.fixed(time, ZoneOffset.UTC))
    val waiting = runnerAt(start).untilGate() as Tick.WaitingForQuota
    val beforeReset = runnerAt(reset.minusSeconds(1))
    check(beforeReset.output().next.kind == OutputKind.WAITING_FOR_QUOTA)
    check(beforeReset.output().next.eventId == waiting.wait.dispatchId)
    check(beforeReset.next() == waiting && calls == 1)
    val afterReset = runnerAt(reset)
    check((afterReset.untilGate() as Tick.Gate).state.phase == Phase.INITIAL_GATE)
    check(runnerAt(reset).next() is Tick.Gate && calls == 2)
    val status = afterReset.status()
    check(status.quotaWait == null)
    check(status.usage.any { it.dispatchId == waiting.wait.dispatchId &&
        it.outcome == DispatchOutcome.QUOTA_DEFERRED })
    println("PASS resumesAfterQuotaReset")
}

private fun verificationBindsContractAndCandidate() = withStore { dir ->
    val contract = VerificationContract("breed", "verify-v1", "local-verifier", requireCodeReview = true)
    fun evidence(commit: String, description: String) = Evidence(commit, listOf(description),
        CodeAspect.entries.map { aspect -> CodeExcerpt(
            CodeSelection("example.kt", 1, 1, aspect, description), "val export = true") })
    val first = evidence("a".repeat(40), "export")
    val corrected = evidence("b".repeat(40), "export corrected")
    val genesis = Cooperation.start("verification", listOf(human, reviewer, implementor),
        verificationContract = contract)
    val herd = Herd(RunnerSpec("review", reviewer, local(Agent { task -> when (task.phase) {
        Phase.REVIEWER_PLAN -> Command.Propose("Independently review export")
        Phase.REVIEWER_DIALOGUE -> Command.Propose("Check export behavior on the tested commit")
        Phase.REVIEW -> {
            check(task.verification?.passed == true)
            Command.Review(corrected, true, "Export behavior and code checked")
        }
        else -> error("unexpected reviewer phase")
    } })), RunnerSpec("implement", implementor, local(Agent { task -> when (task.phase) {
        Phase.IMPLEMENTOR_PLAN -> Command.Propose("Implement export")
        Phase.IMPLEMENTOR_DIALOGUE -> Command.Agree(checkNotNull(task.proposal).id)
        Phase.IMPLEMENT -> {
            val receipt = task.verification
            if (receipt == null) Command.Handover(first)
            else {
                check(!receipt.passed && receipt.commit == first.commit)
                Command.Handover(corrected)
            }
        }
        else -> error("unexpected implementor phase")
    } })))
    fun reopen() = Runner(FileMissionStore(dir, genesis), herd)
    fun approvePlan() {
        val runner = reopen()
        check((runner.untilGate() as Tick.Gate).state.phase == Phase.INITIAL_GATE)
        runner.decide(Command.Approve(checkNotNull(runner.status().state.reviewerPlan).id))
        check((runner.untilGate() as Tick.Gate).state.phase == Phase.PLAN_GATE)
        runner.decide(Command.Approve(checkNotNull(runner.status().state.proposal).id))
    }
    approvePlan()
    val pending = (reopen().untilGate() as Tick.Gate).state
    check(pending.phase == Phase.VERIFICATION && pending.task() == null)
    val runner = reopen()
    check(runner.output().next.kind == OutputKind.VERIFICATION)
    val failed = VerificationReceipt(contract.repository, contract.id, checkNotNull(pending.handoverId),
        first.commit, false, "local test runner", "artifacts/export-failure.xml")
    check(runner.verified(contract.verifier, "wrong-contract", failed.copy(contractId = "other")) is Transition.Rejected)
    check(runner.verified(contract.verifier, "wrong-commit", failed.copy(commit = corrected.commit)) is Transition.Rejected)
    check(runner.verified(human, "wrong-actor", failed) is Transition.Rejected)
    check(runner.verified(contract.verifier, "failed", failed) is Transition.Applied)
    val candidate = (reopen().untilGate() as Tick.Gate).state
    check(candidate.phase == Phase.VERIFICATION && candidate.handover == corrected)
    check(runner.verified(contract.verifier, "old-candidate", failed.copy(passed = true)) is Transition.Rejected)
    val verified = failed.copy(handoverId = checkNotNull(candidate.handoverId), commit = corrected.commit,
        passed = true, artifact = "artifacts/export-pass.xml")
    check(runner.verified(contract.verifier, "passed", verified) is Transition.Applied)
    check(reopen().verified(contract.verifier, "passed", verified) is Transition.Duplicate)
    val awaitingReview = reopen().status().state
    check(evolve(awaitingReview, Event(awaitingReview.mission, "review-without-code",
        awaitingReview.revision, reviewer, Command.Review(corrected.copy(code = emptyList()),
            true, "Missing source excerpts"))) is Transition.Rejected)
    val reviewed = (reopen().untilGate() as Tick.Gate).state
    check(reviewed.phase == Phase.FINAL_GATE)
    val output = reopen().output(afterRevision = reviewed.revision)
    check(output.codeReview.map { it.from }.toSet() == setOf(Role.IMPLEMENTOR, Role.REVIEWER))
    val rendered = output.render()
    check(rendered.contains("1  val export = true"))
    check(rendered.indexOf("[CODE_REVIEW]") in 0 until rendered.indexOf("[APPROVAL_REQUIRED]"))
    check(runner.human(Event("verification", "missing-ci-close", reviewed.revision, human,
        Command.Approve(checkNotNull(reviewed.review).id))) is Transition.Rejected)
    val ciReceipt = CiReceipt(contract.repository, contract.id, corrected.commit,
        "ci-run-42", "e2e-job-7", false, "github-actions", "artifacts/e2e.xml")
    runner.decide(Command.Close(checkNotNull(reviewed.review).id, ciReceipt,
        "The remaining CI failures are flaky and tracked separately.", listOf("SMA-631", "SMA-632")))
    val closed = reopen().status().state
    check(closed.phase == Phase.DONE_WITH_ACCEPTED_RISK)
    check(closed.closeDecision?.ciReceipt == ciReceipt)
    check(closed.closeDecision?.decidedBy == human)
    check(reopen().output().render().contains("DONE_WITH_ACCEPTED_RISK"))
    check(reopen().output().render().contains("SMA-631, SMA-632"))
    println("PASS verificationBindsContractAndCandidate and persists accepted-risk closure")
}

fun main(args: Array<String>) {
    if (args.contentEquals(arrayOf("worker"))) {
        print("plan:" + System.`in`.bufferedReader().readText()); return
    }
    if (args.size == 2 && args[0] == "hang") { hangingTurn(args[1]); return }
    if (args.size == 3 && args[0] == "ended") { print(FileMissionStore(Path.of(args[1]), initial()).turnState(args[2])); return }
    longTexts(); tooManyEntries(); breedEndsDuringTurn()
    restartAndHandoffs(); durableClaim(); revokeDuringEffect(); subprocess(); explicitOutput(); workspaceManagement(); usageAccounting()
    feedbackSurvivesHandoffAndBlocksApproval()
    feedbackDuringDispatchIsDurable()
    resumesAfterQuotaReset()
    verificationBindsContractAndCandidate()
    operatorReconcilesUncertainDispatch()
    rejectedDialogue()
    rejectedReadOnlyTurns()
    repeatedHandover()
    singleFundedTurn()
    println("All 19 runner scenarios passed.")
}
