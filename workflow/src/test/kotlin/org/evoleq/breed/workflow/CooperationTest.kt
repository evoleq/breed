package org.evoleq.breed.workflow

import org.evoleq.breed.core.*

private val human = Participant("owner", Role.HUMAN)
private val reviewer = Participant("reviewer", Role.REVIEWER)
private val implementor = Participant("implementor", Role.IMPLEMENTOR)
private val participants = listOf(human, reviewer, implementor)
private val a = Evidence("a".repeat(40), listOf("artifact:a"))
private val b = Evidence("b".repeat(40), listOf("artifact:b"))
private fun Cooperation.event(command: Command, role: Role = phase.actor!!, id: String = "e-$revision") =
    Event(mission, id, revision, participants.getValue(role), command)
private fun Cooperation.apply(command: Command): Cooperation =
    (evolve(this, event(command)) as Transition.Applied).state

private fun cooperationLifecycle() {
    var s = Cooperation.start("Example", participants)
    fun apply(command: Command): Event {
        val e = s.event(command)
        s = (evolve(s, e) as Transition.Applied).state
        return e
    }
    fun reject(command: Command, role: Role = s.phase.actor!!) {
        check(evolve(s, s.event(command, role)) is Transition.Rejected)
    }
    reject(Command.Propose("early"), Role.IMPLEMENTOR)
    val first = apply(Command.Propose("Independent review plan"))
    check(evolve(s, first) is Transition.Duplicate)
    check(evolve(s, first.copy(command = Command.Propose("changed"))) is Transition.Rejected)
    check(evolve(s, first.copy(id = "new")) is Transition.Rejected)
    check(evolve(s, first.copy(mission = "other")) is Transition.Rejected)
    reject(Command.Approve("wrong"))
    apply(Command.Approve(first.id))
    check(s.task()?.reviewerPlan == null)
    apply(Command.Propose("Independent implementation plan"))
    val proposal = apply(Command.Propose("Joint plan"))
    reject(Command.Agree("wrong"))
    apply(Command.Agree(proposal.id))
    reject(Command.Handover(a), Role.IMPLEMENTOR)
    reject(Command.Approve("wrong"))
    apply(Command.Approve(proposal.id))
    apply(Command.Ask("Unresolved business decision"))
    check(s.phase == Phase.QUESTION && s.task() == null)
    reject(Command.Resolve("invented"), Role.REVIEWER)
    apply(Command.Resolve("Human answer"))
    check(s.task()?.answers?.single()?.text == "Human answer")
    reject(Command.Handover(a.copy(references = emptyList())))
    val refs = mutableListOf("artifact:a")
    apply(Command.Handover(a.copy(references = refs)))
    refs.clear()
    check(s.handover == a)
    reject(Command.Review(b, true, "Wrong commit"))
    apply(Command.Review(a, false, "Correct remaining problem"))
    apply(Command.Handover(b))
    val passed = apply(Command.Review(b, true, "Verified"))
    check(s.phase == Phase.FINAL_GATE)
    reject(Command.Approve("wrong"))
    apply(Command.Approve(passed.id))
    check(s.phase == Phase.DONE && s.approved?.id == proposal.id)
    check(evolve(s, s.event(Command.Stop("late"), Role.HUMAN)) is Transition.Rejected)
    // The local state can be reconstructed by replaying the accepted journal.
    val replay = s.journal.fold(Cooperation.start(s.mission, participants)) { state, event ->
        (evolve(state, event) as Transition.Applied).state
    }
    check(replay == s)
    println("PASS cooperationLifecycle")
}

private fun budgetAndRevocation() {
    val limited = Cooperation.start("Budget", participants, 1)
    val asked = (turn(limited, "q", Agent { Command.Ask("Question") }) as Transition.Applied).state
    check(asked.phase == Phase.QUESTION)
    val halted = asked.apply(Command.Resolve("Answer"))
    check(halted.phase == Phase.HALTED && halted.turns == 1)
    check(turn(asked, "no", Agent { error("must not invoke") }) is Transition.Rejected)
    check(evolve(limited, Event(limited.mission, "x", 0, Participant("other", Role.REVIEWER), Command.Propose("fake"))) is Transition.Rejected)
    val stopped = (evolve(limited, limited.event(Command.Stop("Withdraw delegation"), Role.HUMAN)) as Transition.Applied).state
    check(stopped.phase == Phase.HALTED)
    check(turn(limited, "", Agent { error("must not invoke") }) is Transition.Rejected)
    println("PASS budgetAndRevocation")
}

private fun automaticHandoffs() {
    val agents = mapOf(
        Role.REVIEWER to Agent { t -> when (t.phase) {
            Phase.REVIEWER_PLAN -> Command.Propose("Check requirements")
            Phase.REVIEWER_DIALOGUE -> Command.Propose("Shared contract")
            Phase.REVIEW -> Command.Review(a, true, "Verified")
            else -> error("unexpected reviewer turn")
        } },
        Role.IMPLEMENTOR to Agent { t -> when (t.phase) {
            Phase.IMPLEMENTOR_PLAN -> {
                check(t.reviewerPlan == null)
                Command.Propose("Implement requirements")
            }
            Phase.IMPLEMENTOR_DIALOGUE -> Command.Agree(t.proposal!!.id)
            Phase.IMPLEMENT -> if (t.answers.isEmpty()) Command.Ask("Unclear rule") else Command.Handover(a)
            else -> error("unexpected implementor turn")
        } }
    )
    fun run(s: Cooperation): Cooperation = (simulateUntilGate(s, agents) as Transition.Applied).state
    var s = run(Cooperation.start("Simulation", participants))
    check(s.phase == Phase.INITIAL_GATE && s.turns == 1)
    s = run(s.apply(Command.Approve(s.reviewerPlan!!.id)))
    check(s.phase == Phase.PLAN_GATE && s.turns == 4)
    s = run(s.apply(Command.Approve(s.proposal!!.id)))
    check(s.phase == Phase.QUESTION && s.turns == 5)
    s = run(s.apply(Command.Resolve("Use rule A")))
    check(s.phase == Phase.FINAL_GATE && s.turns == 7)
    s = run(s.apply(Command.Approve(s.review!!.id)))
    check(s.phase == Phase.DONE)
    println("PASS automaticHandoffs")
}

/** A rejected handover or review names what is missing, so the owner need not guess. */
private fun evidenceReasons() {
    val contract = VerificationContract("example", "checks-v1", "verifier", requireCodeReview = true)
    val full = a.copy(code = CodeAspect.entries.map {
        CodeExcerpt(CodeSelection("a.kt", 1, 1, it, "Example"), "val a = 1") })
    fun without(vararg aspects: CodeAspect) = full.copy(code = full.code.filter { it.selection.aspect !in aspects })
    fun Cooperation.reason(command: Command) = (evolve(this, event(command)) as Transition.Rejected).reason
    val general = "Invalid transition or target"

    var s = Cooperation.start("Reasons", participants, verificationContract = contract)
    check(s.reason(Command.Agree("early")) == general)
    s = s.apply(Command.Propose("Review plan"))
    s = s.apply(Command.Approve(s.reviewerPlan!!.id)).apply(Command.Propose("Plan")).apply(Command.Propose("Joint plan"))
    check(s.reason(Command.Handover(without(CodeAspect.TRADEOFF))) == general)
    s = s.apply(Command.Agree(s.proposal!!.id))
    s = s.apply(Command.Approve(s.proposal!!.id))

    check(s.reason(Command.Handover(without(CodeAspect.TRADEOFF))) == "Missing code excerpts for: TRADEOFF")
    check(s.reason(Command.Handover(without(CodeAspect.TEST, CodeAspect.WORKFLOW))) ==
        "Missing code excerpts for: WORKFLOW, TEST")
    check(s.reason(Command.Handover(full.copy(references = emptyList()))).startsWith("Invalid evidence:"))
    check(s.reason(Command.Review(full, true, "Wrong phase")) == general)
    s = s.apply(Command.Handover(full))
    val receipt = VerificationReceipt("example", "checks-v1", s.handoverId!!, full.commit, true, "test", "report")
    s = (evolve(s, Event(s.mission, "verified", s.revision, contract.verifier, Command.Verify(receipt)))
        as Transition.Applied).state

    check(s.reason(Command.Review(without(CodeAspect.BOUNDARY), true, "Good")) == "Missing code excerpts for: BOUNDARY")
    check(s.reason(Command.Review(full.copy(commit = b.commit), true, "Other commit")) ==
        "The review must name the handed over commit ${full.commit}")
    check(s.reason(Command.Review(full, true, " ")) == "The review needs an explanation")
    // A negative review needs no excerpts, and complete evidence still passes.
    check(s.apply(Command.Review(a, false, "Fix it")).phase == Phase.IMPLEMENT)
    check(s.apply(Command.Review(full, true, "Good")).phase == Phase.FINAL_GATE)
    println("PASS evidenceReasons")
}

fun main() {
    cooperationLifecycle()
    budgetAndRevocation()
    automaticHandoffs()
    evidenceReasons()
    println("All 4 cooperation scenarios passed.")
}
