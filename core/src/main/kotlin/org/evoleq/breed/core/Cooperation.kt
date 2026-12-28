package org.evoleq.breed.core

/** Roles of the first reference protocol, not a closed list for future protocols. */
enum class Role { HUMAN, REVIEWER, IMPLEMENTOR, VERIFIER }

val cooperationRoles: Set<Role> = setOf(Role.HUMAN, Role.REVIEWER, Role.IMPLEMENTOR)

enum class Phase(val actor: Role?) {
    REVIEWER_PLAN(Role.REVIEWER), INITIAL_GATE(Role.HUMAN),
    IMPLEMENTOR_PLAN(Role.IMPLEMENTOR), REVIEWER_DIALOGUE(Role.REVIEWER),
    IMPLEMENTOR_DIALOGUE(Role.IMPLEMENTOR), PLAN_GATE(Role.HUMAN),
    IMPLEMENT(Role.IMPLEMENTOR), VERIFICATION(Role.VERIFIER), REVIEW(Role.REVIEWER), FINAL_GATE(Role.HUMAN),
    QUESTION(Role.HUMAN), DONE(null), DONE_WITH_ACCEPTED_RISK(null), HALTED(null)
}

data class Plan(val id: String, val author: Role, val text: String)
enum class CodeAspect { WORKFLOW, LOCAL_CONTRACT, BOUNDARY, TEST, TRADEOFF }

/** The longest source range one excerpt can show. */
const val maximumExcerptLines = 40

data class CodeSelection(val path: String, val firstLine: Int, val lastLine: Int,
                         val aspect: CodeAspect, val note: String) {
    fun valid(): Boolean = validationError() == null

    fun validationError(): String? = when {
        path.length !in 1..512 || path.startsWith("-") ||
            path.split('/').any { it.isBlank() || it in setOf(".", "..") } ||
            path.any { it.isISOControl() || it == ':' || it == '\\' } ->
            "use an exact repository-relative path without a leading slash or ./ prefix"
        firstLine <= 0 || lastLine < firstLine -> "use ascending, 1-based inclusive line numbers"
        lastLine - firstLine >= maximumExcerptLines -> "select at most $maximumExcerptLines lines"
        note.isBlank() || note.length > 2048 -> "provide a nonempty note of at most 2048 characters"
        else -> null
    }

    /**
     * A range that is too long but fits into two excerpts becomes two marked ones, so a miscount does
     * not cost a finished turn. Every other selection stays as it is and is validated as usual.
     */
    fun excerpts(): List<CodeSelection> {
        val lines = lastLine.toLong() - firstLine + 1
        if (note.isBlank() || lines !in maximumExcerptLines + 1L..2L * maximumExcerptLines) return listOf(this)
        fun part(number: Int, first: Int, last: Int) = copy(firstLine = first, lastLine = last,
            note = "[Breed split lines $firstLine-$lastLine, part $number of 2] $note")
        val parts = listOf(part(1, firstLine, firstLine + maximumExcerptLines - 1),
            part(2, firstLine + maximumExcerptLines, lastLine))
        return if (parts.all(CodeSelection::valid)) parts else listOf(this)
    }
}

/** Source, selected by an agent and read from the evidence commit by a trusted boundary. */
data class CodeExcerpt(val selection: CodeSelection, val source: String) {
    fun valid(): Boolean = selection.valid() && source.length <= 12_000 &&
        source.lineSequence().count() == selection.lastLine - selection.firstLine + 1
}

data class Evidence(val commit: String, val references: List<String>,
                    val code: List<CodeExcerpt> = emptyList()) {
    fun valid(): Boolean = commit.matches(Regex("[0-9a-f]{40}|[0-9a-f]{64}")) &&
        references.isNotEmpty() && references.all { it.isNotBlank() } &&
        code.size <= 10 && code.all(CodeExcerpt::valid)

    fun missingAspects(): Set<CodeAspect> = CodeAspect.entries.toSet() - code.map { it.selection.aspect }.toSet()

    fun coversCodeReview(): Boolean = missingAspects().isEmpty()
}
data class VerificationContract(val repository: String, val id: String, val verifierId: String,
                                val requireCodeReview: Boolean = false) {
    init { require(listOf(repository, id, verifierId).all { it.isNotBlank() && it.length <= 2048 }) }
    val verifier: Participant get() = Participant(verifierId, Role.VERIFIER)
}

data class VerificationReceipt(
    val repository: String,
    val contractId: String,
    val handoverId: String,
    val commit: String,
    val passed: Boolean,
    val environment: String,
    val artifact: String
) {
    fun matches(contract: VerificationContract, candidate: Evidence, candidateId: String): Boolean =
        repository == contract.repository && contractId == contract.id &&
            handoverId == candidateId && commit == candidate.commit &&
            listOf(environment, artifact).all { it.isNotBlank() && it.length <= 10_000 }
}

/** A project/CI receipt bound to the exact candidate being closed. */
data class CiReceipt(
    val repository: String,
    val contractId: String,
    val commit: String,
    val runId: String,
    val jobId: String,
    val passed: Boolean,
    val environment: String,
    val artifact: String
) {
    init {
        require(listOf(repository, contractId, commit, runId, jobId, environment, artifact)
            .all { it.isNotBlank() && it.length <= 10_000 })
    }

    fun matches(contract: VerificationContract, candidate: Evidence): Boolean =
        repository == contract.repository && contractId == contract.id && commit == candidate.commit
}

/** Human closure decision retained in the journal through Command.Close. */
data class CloseDecision(
    val eventId: String,
    val targetId: String,
    val decidedBy: Participant,
    val candidateCommit: String,
    val ciReceipt: CiReceipt,
    val acceptedRisk: Boolean,
    val rationale: String,
    val followUps: List<String>
) {
    init {
        require(eventId.isNotBlank() && targetId.isNotBlank() && candidateCommit.isNotBlank())
        require(rationale.isNotBlank() && rationale.length <= 10_000)
        require(followUps.size <= 100 && followUps.all { it.isNotBlank() && it.length <= 512 })
        require(acceptedRisk == !ciReceipt.passed)
        require(ciReceipt.commit == candidateCommit)
        if (acceptedRisk) require(followUps.isNotEmpty())
    }
}

data class Question(val phase: Phase, val from: Role, val text: String)
data class Answer(val question: Question, val text: String)

/** An informational message, not an instruction, approval or blocking question. */
data class Message(val to: Role, val text: String)
data class ReceivedMessage(val eventId: String, val from: Participant, val message: Message)

enum class FeedbackKind { OBSERVATION, HYPOTHESIS, QUESTION, REQUIREMENT, DECISION }
enum class FeedbackStatus { OPEN, ACKNOWLEDGED, INVESTIGATING, RESOLVED, DEFERRED }

data class HumanFeedback(
    val id: String,
    val input: Command.SubmitFeedback,
    val status: FeedbackStatus = FeedbackStatus.OPEN,
    val disposition: Command.AddressFeedback? = null
) {
    val pending: Boolean get() = status != FeedbackStatus.RESOLVED && status != FeedbackStatus.DEFERRED
}

sealed interface Command {
    data class SubmitFeedback(
        val kind: FeedbackKind,
        val recipient: Role,
        val gate: Phase,
        val text: String,
        val source: String? = null,
        val repeats: String? = null
    ) : Command
    data class AddressFeedback(
        val feedbackId: String,
        val status: FeedbackStatus,
        val explanation: String,
        val evidence: String? = null
    ) : Command
    data class Propose(val text: String) : Command
    data class Agree(val proposalId: String) : Command
    data class Approve(val targetId: String) : Command
    data class Ask(val text: String) : Command
    data class Resolve(val text: String) : Command
    data class Handover(val evidence: Evidence) : Command
    data class Review(val evidence: Evidence, val accepted: Boolean, val explanation: String) : Command
    data class Verify(val receipt: VerificationReceipt) : Command
    data class Close(val targetId: String, val receipt: CiReceipt,
                     val rationale: String, val followUps: List<String>) : Command
    data class Stop(val reason: String) : Command
}

/** Identity is supplied by a trusted boundary, never inferred from untrusted message text. */
data class Participant(val id: String, val role: Role)
data class Event(val mission: String, val id: String, val revision: Long,
                 val participant: Participant, val command: Command,
                 val messages: List<Message> = emptyList())
data class ReviewRecord(val id: String, val command: Command.Review)

/**
 * State of one local cooperation, reconstructed from trusted inputs/events.
 * Do not deserialize arbitrary external input directly into this type. The reducer is
 * the mutation boundary. Kotlin read-only collections are not a security sandbox.
 */
data class Cooperation internal constructor(
    val mission: String,
    val participants: Map<Role, Participant>,
    val turnLimit: Int,
    val phase: Phase = Phase.REVIEWER_PLAN,
    val revision: Long = 0,
    val turns: Int = 0,
    val reviewerPlan: Plan? = null,
    val implementorPlan: Plan? = null,
    val proposal: Plan? = null,
    val approved: Plan? = null,
    val handover: Evidence? = null,
    val review: ReviewRecord? = null,
    val question: Question? = null,
    val answers: List<Answer> = emptyList(),
    val journal: List<Event> = emptyList(),
    val feedback: Map<String, HumanFeedback> = emptyMap(),
    val verificationContract: VerificationContract? = null,
    val handoverId: String? = null,
    val verification: VerificationReceipt? = null,
    val closeDecision: CloseDecision? = null
) {
    fun feedbackBlockingApproval(): List<HumanFeedback> =
        feedback.values.filter { it.pending && (it.input.gate == phase || phase == Phase.FINAL_GATE) }

    companion object {
        fun start(mission: String, participants: List<Participant>, turnLimit: Int = 30,
                  verificationContract: VerificationContract? = null): Cooperation {
            require(mission.isNotBlank() && turnLimit > 0)
            require(participants.size == cooperationRoles.size &&
                participants.map { it.role }.toSet() == cooperationRoles)
            require(participants.all { it.id.isNotBlank() } &&
                participants.map { it.id }.distinct().size == participants.size)
            val verifier = verificationContract?.verifier
            require(verifier == null || participants.none { it.id == verifier.id })
            return Cooperation(mission, (participants + listOfNotNull(verifier)).associateBy { it.role },
                turnLimit, verificationContract = verificationContract)
        }
    }
}

sealed interface Transition {
    data class Applied(val state: Cooperation) : Transition
    data class Duplicate(val state: Cooperation) : Transition
    data class Rejected(val reason: String) : Transition
}

private fun Event.snapshot(): Event = copy(command = when (val c = command) {
    is Command.Handover -> c.copy(evidence = c.evidence.copy(references = c.evidence.references.toList(), code = c.evidence.code.toList()))
    is Command.Review -> c.copy(evidence = c.evidence.copy(references = c.evidence.references.toList(), code = c.evidence.code.toList()))
    else -> c
}, messages = messages.toList())

/** Pure local evolution of one cooperation. No network, clock, model, or global scheduler. */
fun evolve(state: Cooperation, input: Event): Transition {
    val event = input.snapshot()
    fun reject(reason: String) = Transition.Rejected(reason)
    val actor = event.participant
    if (event.mission != state.mission) return reject("Wrong mission")
    if (state.participants[actor.role] != actor) return reject("Unknown participant")
    if (event.id.isBlank()) return reject("Missing event identity")
    if (event.messages.size > 100 || event.messages.any { it.text.isBlank() || it.text.length > 10_000 })
        return reject("Invalid informational message")
    state.journal.firstOrNull { it.id == event.id }?.let {
        return if (it == event) Transition.Duplicate(state) else reject("Conflicting event identity")
    }
    if (event.revision != state.revision) return reject("Stale revision")
    if (state.phase.actor == null) return reject("Terminal cooperation")
    val command = event.command
    if ((actor.role == Role.VERIFIER) != (command is Command.Verify))
        return reject("Verification boundary only")
    if (command is Command.Verify) {
        val contract = state.verificationContract ?: return reject("No verification contract")
        val candidate = state.handover ?: return reject("No candidate")
        val candidateId = state.handoverId ?: return reject("No handover identity")
        if (state.phase != Phase.VERIFICATION || !command.receipt.matches(contract, candidate, candidateId))
            return reject("Verification receipt does not match pending candidate and contract")
        val phase = when {
            state.turns >= state.turnLimit -> Phase.HALTED
            command.receipt.passed -> Phase.REVIEW
            else -> Phase.IMPLEMENT
        }
        return Transition.Applied(state.copy(phase = phase, verification = command.receipt,
            revision = state.revision + 1, journal = state.journal + event))
    }
    val human = actor.role == Role.HUMAN
    fun feedbackApplied(records: Map<String, HumanFeedback>, agentTurn: Boolean): Transition {
        val turns = state.turns + if (agentTurn) 1 else 0
        val phase = if (agentTurn && turns >= state.turnLimit) Phase.HALTED else state.phase
        return Transition.Applied(state.copy(feedback = records, phase = phase, turns = turns,
            revision = state.revision + 1, journal = state.journal + event))
    }
    when (command) {
        is Command.SubmitFeedback -> {
            if (!human || command.recipient !in setOf(Role.REVIEWER, Role.IMPLEMENTOR) ||
                command.gate !in setOf(Phase.INITIAL_GATE, Phase.PLAN_GATE, Phase.FINAL_GATE) ||
                !command.text.validFeedbackText() ||
                command.source?.validFeedbackText() == false ||
                command.repeats?.let { it !in state.feedback } == true)
                return reject("Invalid human feedback")
            return feedbackApplied(state.feedback + (event.id to HumanFeedback(event.id, command)), false)
        }
        is Command.AddressFeedback -> {
            val record = state.feedback[command.feedbackId] ?: return reject("Unknown feedback")
            if (!record.pending || !command.explanation.validFeedbackText() ||
                command.evidence?.validFeedbackText() == false)
                return reject("Invalid feedback disposition")
            val authorized = when (command.status) {
                FeedbackStatus.OPEN -> false
                FeedbackStatus.ACKNOWLEDGED -> !human && record.status == FeedbackStatus.OPEN
                FeedbackStatus.INVESTIGATING -> !human
                FeedbackStatus.DEFERRED -> human
                FeedbackStatus.RESOLVED -> command.evidence != null &&
                    (human || record.input.kind !in setOf(FeedbackKind.REQUIREMENT, FeedbackKind.DECISION))
            }
            if (!authorized || (!human && (actor.role != record.input.recipient ||
                    state.phase.actor != actor.role || state.turns >= state.turnLimit)))
                return reject("Unauthorized feedback disposition")
            return feedbackApplied(state.feedback + (record.id to record.copy(
                status = command.status, disposition = command)), !human)
        }
        else -> Unit
    }
    if (human && command is Command.Approve && state.feedbackBlockingApproval().isNotEmpty())
        return reject("Open human feedback for this approval")
    if (human && command is Command.Close && state.feedbackBlockingApproval().isNotEmpty())
        return reject("Open human feedback for this closure")
    val isHumanStop = actor.role == Role.HUMAN && command is Command.Stop
    if (!isHumanStop && state.phase.actor != actor.role) return reject("Wrong role")
    if (actor.role != Role.HUMAN && state.turns >= state.turnLimit) return reject("Turn budget")
    val next = when {
        command is Command.Stop && command.reason.isNotBlank() ->
            state.copy(phase = Phase.HALTED, question = null)
        command is Command.Ask && actor.role != Role.HUMAN && command.text.isNotBlank() ->
            state.copy(phase = Phase.QUESTION, question = Question(state.phase, actor.role, command.text))
        state.phase == Phase.QUESTION && command is Command.Resolve && command.text.isNotBlank() -> {
            val q = state.question ?: return reject("Missing question")
            state.copy(phase = q.phase, question = null, answers = state.answers + Answer(q, command.text))
        }
        state.phase == Phase.REVIEWER_PLAN && command is Command.Propose && command.text.isNotBlank() ->
            state.copy(phase = Phase.INITIAL_GATE, reviewerPlan = Plan(event.id, actor.role, command.text))
        state.phase == Phase.INITIAL_GATE && command is Command.Approve &&
            command.targetId == state.reviewerPlan?.id -> state.copy(phase = Phase.IMPLEMENTOR_PLAN)
        state.phase == Phase.IMPLEMENTOR_PLAN && command is Command.Propose && command.text.isNotBlank() ->
            state.copy(phase = Phase.REVIEWER_DIALOGUE, implementorPlan = Plan(event.id, actor.role, command.text))
        state.phase in setOf(Phase.REVIEWER_DIALOGUE, Phase.IMPLEMENTOR_DIALOGUE) &&
            command is Command.Propose && command.text.isNotBlank() ->
            state.copy(phase = if (actor.role == Role.REVIEWER) Phase.IMPLEMENTOR_DIALOGUE else Phase.REVIEWER_DIALOGUE,
                proposal = Plan(event.id, actor.role, command.text))
        state.phase in setOf(Phase.REVIEWER_DIALOGUE, Phase.IMPLEMENTOR_DIALOGUE) &&
            command is Command.Agree && state.proposal != null &&
            state.proposal.author != actor.role && command.proposalId == state.proposal.id ->
            state.copy(phase = Phase.PLAN_GATE)
        state.phase == Phase.PLAN_GATE && command is Command.Approve &&
            command.targetId == state.proposal?.id ->
            state.copy(phase = Phase.IMPLEMENT, approved = state.proposal)
        state.phase == Phase.IMPLEMENT && state.approved != null && command is Command.Handover &&
            command.evidence.valid() &&
            (state.verificationContract?.requireCodeReview != true || command.evidence.coversCodeReview()) ->
            state.copy(
                phase = if (state.verificationContract == null) Phase.REVIEW else Phase.VERIFICATION,
                handover = command.evidence, review = null, handoverId = event.id, verification = null)
        state.phase == Phase.REVIEW && command is Command.Review &&
            command.evidence.valid() && command.evidence.commit == state.handover?.commit &&
            command.explanation.isNotBlank() &&
            (!command.accepted || state.verificationContract?.requireCodeReview != true ||
                command.evidence.coversCodeReview()) ->
            state.copy(phase = if (command.accepted) Phase.FINAL_GATE else Phase.IMPLEMENT,
                review = ReviewRecord(event.id, command))
        state.phase == Phase.FINAL_GATE && command is Command.Approve &&
            command.targetId == state.review?.id && state.review.command.accepted == true &&
            state.verificationContract == null ->
            state.copy(phase = Phase.DONE)
        state.phase == Phase.FINAL_GATE && command is Command.Close &&
            command.targetId == state.review?.id && state.review.command.accepted == true &&
            state.verificationContract != null && state.handover != null &&
            command.receipt.matches(state.verificationContract, state.handover) &&
            command.rationale.isNotBlank() && command.followUps.all(String::isNotBlank) -> {
            val decision = CloseDecision(event.id, command.targetId, actor,
                state.handover.commit, command.receipt, !command.receipt.passed,
                command.rationale, command.followUps)
            state.copy(phase = if (command.receipt.passed) Phase.DONE else Phase.DONE_WITH_ACCEPTED_RISK,
                closeDecision = decision)
        }
        else -> return reject(state.evidenceProblem(command) ?: "Invalid transition or target")
    }
    val turns = state.turns + if (actor.role == Role.HUMAN) 0 else 1
    val bounded = if (turns >= state.turnLimit && next.phase.actor != null &&
        next.phase.actor in setOf(Role.REVIEWER, Role.IMPLEMENTOR)) next.copy(phase = Phase.HALTED) else next
    return Transition.Applied(bounded.copy(
        revision = state.revision + 1, turns = turns, journal = state.journal + event
    ))
}

/** Names what a handover or review in its own phase lacks. Explains a rejection and never decides one. */
private fun Cooperation.evidenceProblem(command: Command): String? {
    val evidence = when {
        phase == Phase.IMPLEMENT && approved != null && command is Command.Handover -> command.evidence
        phase == Phase.REVIEW && command is Command.Review -> command.evidence
        else -> return null
    }
    val needsCode = verificationContract?.requireCodeReview == true && (command as? Command.Review)?.accepted != false
    return when {
        !evidence.valid() -> "Invalid evidence: provide a full commit id, nonblank references and at most 10 valid code excerpts"
        command is Command.Review && evidence.commit != handover?.commit ->
            "The review must name the handed over commit ${handover?.commit}"
        command is Command.Review && command.explanation.isBlank() -> "The review needs an explanation"
        needsCode && !evidence.coversCodeReview() ->
            "Missing code excerpts for: ${evidence.missingAspects().joinToString()}"
        else -> null
    }
}

private fun String.validFeedbackText(): Boolean = isNotBlank() && length <= 10_000
