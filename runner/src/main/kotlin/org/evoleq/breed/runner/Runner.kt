package org.evoleq.breed.runner

import org.evoleq.breed.core.*
import org.evoleq.breed.workflow.*
import java.time.Clock
import java.time.Instant
import java.util.UUID

/** A project-supplied execution boundary; no provider or hosting assumptions. */
data class AgentOutput(val command: Command, val messages: List<Message> = emptyList(),
                       val usage: UsageReport = UsageReport(),
                       val codeSelections: List<CodeSelection> = emptyList())

fun interface Environment {
    fun execute(task: Task): Command
    fun report(task: Task): AgentOutput = AgentOutput(execute(task))
}

/** For adapters that return explicit informational messages alongside a command. */
fun reporting(block: (Task) -> AgentOutput): Environment = object : Environment {
    override fun execute(task: Task): Command = block(task).command
    override fun report(task: Task): AgentOutput = block(task)
}
fun local(agent: Agent): Environment = Environment(agent::respond)

data class RunnerSpec(val id: String, val participant: Participant, val environment: Environment) {
    init { require(id.isNotBlank() && participant.role in setOf(Role.REVIEWER, Role.IMPLEMENTOR)) }
}

class Herd(vararg runners: RunnerSpec) {
    private val byRole = runners.associateBy { it.participant.role }
    init { require(byRole.size == runners.size && runners.map { it.id }.distinct().size == runners.size) }
    fun runner(task: Task): RunnerSpec? = byRole[task.participant.role]?.takeIf { it.participant == task.participant }
}

data class Claim(val id: String, val revision: Long, val participant: Participant, val runnerId: String)
/** An adapter may signal this only when it can establish that no task effects occurred. */
class QuotaDeferred(val retryAt: Instant?, val usage: UsageReport = UsageReport()) : Exception()

data class QuotaWait(val dispatchId: String, val retryAt: Instant)

data class Snapshot(val state: Cooperation, val claim: Claim? = null,
                    val usage: List<UsageRecord> = emptyList(), val quotaWait: QuotaWait? = null)
data class Update<T>(val snapshot: Snapshot, val result: T)

/** [NO_LOCK]: the turn was started by a version without turn locks and may still be running. */
enum class TurnState { RUNNING, ENDED, NO_LOCK }

/** Atomic, durable transaction boundary. Never execute an agent inside a transaction. */
interface MissionStore {
    fun <T> transact(change: (Snapshot) -> Update<T>): T

    /** Shows other processes that this turn is running, until it is closed or this process ends. */
    fun startTurn(dispatchId: String): AutoCloseable = AutoCloseable {}
    /** Local immutable selection, under the transaction and BEFORE turnlock/visible claim. */
    fun prepareClaim(claim: Claim) {}
    /** Known local required supplemental source BEFORE the outcome becomes visible. */
    fun prepareRejected(claim: Claim, reply: AgentOutput, reason: String) {}

    /** Whether a Breed process still runs this turn. A store that cannot tell answers [TurnState.RUNNING]. */
    fun turnState(dispatchId: String): TurnState = TurnState.RUNNING
}

sealed interface Tick {
    data class Advanced(val state: Cooperation) : Tick
    data class Gate(val state: Cooperation) : Tick
    data class Pending(val claim: Claim) : Tick
    data class WaitingForQuota(val wait: QuotaWait) : Tick
    data class Blocked(val reason: String, val claim: Claim? = null) : Tick
    data class Revoked(val state: Cooperation) : Tick
}

/** Keeps a finished reply that was not accepted, only for reading. Returns a sentence for the operator. */
fun interface RejectedReplies { fun keep(claim: Claim, reply: AgentOutput, reason: String): String }

/** Work of an agent turn may change the workspace only here. Turns in other phases are read-only and safe to repeat. */
internal val Phase.mayHaveEffects: Boolean get() = this == Phase.IMPLEMENT

/** The attempt whose handover is repeated. It comes back if the provider had no quota for the repetition. */
private data class Replaced(val claim: Claim, val attempt: UsageRecord)

private data class Repeat(val dispatchId: String, val commit: String)

/** The finished implementation turn whose handover the owner may ask for again. */
private fun Snapshot.repeatable(dispatchId: String): Replaced? {
    val active = claim?.takeIf { it.id == dispatchId && state.phase.mayHaveEffects } ?: return null
    return usage.lastOrNull { it.dispatchId == dispatchId }
        ?.takeIf { it.outcome == DispatchOutcome.REJECTED || it.outcome == DispatchOutcome.UNCERTAIN }
        ?.let { Replaced(active, it) }
}

/**
 * An implementation reply was rejected since the mission entered this phase. From then on only the
 * handover may be repeated, also if a repetition itself fails.
 */
internal val Snapshot.handoverRejected: Boolean get() {
    val entered = state.journal.lastOrNull {
        it.command !is Command.SubmitFeedback && it.command !is Command.AddressFeedback
    }?.let { it.revision + 1 } ?: 0
    return state.phase.mayHaveEffects && usage.any {
        it.role == Role.IMPLEMENTOR && it.outcome == DispatchOutcome.REJECTED && it.revision >= entered
    }
}

private sealed interface Dispatch {
    data class Ready(val claim: Claim, val task: Task, val runner: RunnerSpec, val replaced: Replaced?,
                     val running: AutoCloseable) : Dispatch
    data class Idle(val tick: Tick) : Dispatch
}

/**
 * One mission, one persisted claim at a time. Multiple projects need no shared service.
 * Without [rejectedReplies], the text of a rejected reply is lost.
 */
class Runner(private val store: MissionStore, private val herd: Herd,
             private val clock: Clock = Clock.systemUTC(),
             private val rejectedReplies: RejectedReplies? = null) {
    fun next(): Tick = next(expectedWait = null)

    /** One authenticated credit-funded implementation turn, bound to the exact deferred dispatch. */
    fun resumeImplementationOnce(operator: Participant, dispatchId: String): RunOutput {
        val before = status()
        val wait = requireNotNull(before.quotaWait) { "No pending quota wait" }
        require(before.state.participants[Role.HUMAN] == operator && wait.dispatchId == dispatchId &&
            before.state.phase == Phase.IMPLEMENT && before.claim == null) { "Invalid implementation authorization" }
        val result = next(wait, before.state.revision)
        return status().output(before.state.revision, result)
    }

    /** Exactly one turn, only if [role] is still next at [revision]. */
    fun runOnce(operator: Participant, role: Role, revision: Long): RunOutput {
        val before = status()
        require(before.state.participants[Role.HUMAN] == operator) { "Only the owner may authorize a single turn" }
        require(before.nextTurn() == Turn(role, revision)) { "The next turn is not $role at revision $revision" }
        val result = next(expectedWait = null, onlyTurn = Turn(role, revision))
        return status().output(revision, result)
    }

    /**
     * Exactly one read-only turn that may only hand over [commit]. The implementation work never starts again.
     * The caller establishes that the earlier turn has ended and that [commit] is its finished work.
     * [inspect] runs after the authorization is checked and before the turn is claimed. It may refuse by throwing.
     */
    fun repeatHandover(operator: Participant, dispatchId: String, commit: String, inspect: () -> Unit = {}): RunOutput {
        val before = status()
        require(before.state.participants[Role.HUMAN] == operator) { "Only the owner may ask for a handover again" }
        require(before.repeatable(dispatchId) != null) { "No matching implementation turn with a repeatable handover" }
        require(commit.matches(Regex("[0-9a-f]{40}|[0-9a-f]{64}"))) { "The full commit ID is required" }
        inspect()
        val result = next(expectedWait = null, repeat = Repeat(dispatchId, commit))
        return status().output(before.state.revision, result)
    }

    private data class Turn(val role: Role, val revision: Long)

    private fun Snapshot.nextTurn(): Turn? =
        if (claim != null || quotaWait != null) null else state.task()?.let { Turn(it.participant.role, it.revision) }

    private fun next(expectedWait: QuotaWait?, fundedRevision: Long? = null, onlyTurn: Turn? = null,
                     repeat: Repeat? = null): Tick {
        var running: AutoCloseable? = null
        val dispatch = try { store.transact<Dispatch> { snapshot ->
            val state = snapshot.state
            val task = state.task()?.copy(repeatHandoverOf = repeat?.commit)
            val replaced = repeat?.let { snapshot.repeatable(it.dispatchId) }
            val active = snapshot.claim
            val runner = task?.let(herd::runner)
            val quotaWait = snapshot.quotaWait
            when {
                expectedWait != null && quotaWait != expectedWait -> Update(snapshot, Dispatch.Idle(Tick.Gate(state)))
                fundedRevision != null && (state.revision != fundedRevision || state.phase != Phase.IMPLEMENT) ->
                    Update(snapshot, Dispatch.Idle(Tick.Gate(state)))
                repeat != null && replaced == null ->
                    Update(snapshot, Dispatch.Idle(Tick.Blocked("The implementation turn changed", active)))
                active != null && repeat == null -> Update(snapshot, Dispatch.Idle(Tick.Pending(active)))
                onlyTurn != null && snapshot.nextTurn() != onlyTurn -> Update(snapshot, Dispatch.Idle(Tick.Gate(state)))
                task == null -> Update(snapshot, Dispatch.Idle(Tick.Gate(state)))
                fundedRevision == null && quotaWait != null && clock.instant() < quotaWait.retryAt ->
                    Update(snapshot, Dispatch.Idle(Tick.WaitingForQuota(quotaWait)))
                runner == null -> Update(snapshot, Dispatch.Idle(Tick.Blocked("No configured runner for participant")))
                else -> {
                    val claim = Claim(UUID.randomUUID().toString(), task.revision, task.participant, runner.id)
                    val reconciled = if (replaced?.attempt?.outcome == DispatchOutcome.UNCERTAIN)
                        snapshot.recordUsage(replaced.claim, DispatchOutcome.RECONCILED_RETRY, replaced.attempt.report)
                    else snapshot
                    store.prepareClaim(claim)
                    // Before the claim is visible, so a running turn never looks ended.
                    val started = store.startTurn(claim.id).also { running = it }
                    Update(reconciled.copy(claim = claim, quotaWait = null).recordUsage(claim, DispatchOutcome.STARTED),
                        Dispatch.Ready(claim, task, runner, replaced, started))
                }
            }
        } } catch (e: Throwable) { running?.close(); throw e }
        return when (dispatch) {
            is Dispatch.Idle -> dispatch.tick
            // Released only after the outcome is stored.
            is Dispatch.Ready -> dispatch.running.use { execute(dispatch, repeat) }
        }
    }

    private fun execute(dispatch: Dispatch.Ready, repeat: Repeat?): Tick {
        val claim = dispatch.claim
        // The claim is committed before the effect. Failure is ambiguous, not a retry signal.
        val report = try { dispatch.runner.environment.report(dispatch.task) }
        catch (e: QuotaDeferred) {
            return store.transact { snapshot ->
                when {
                    snapshot.claim != claim -> Update(snapshot, Tick.Blocked("Claim changed", claim))
                    snapshot.state.phase == Phase.HALTED -> Update(
                        snapshot.copy(claim = null).recordUsage(claim, DispatchOutcome.REVOKED, e.usage),
                        Tick.Revoked(snapshot.state))
                    else -> {
                        val now = clock.instant()
                        val retryAt = e.retryAt?.takeIf { it > now } ?: now.plusSeconds(300)
                        val wait = QuotaWait(claim.id, retryAt)
                        val deferred = snapshot.recordUsage(claim, DispatchOutcome.QUOTA_DEFERRED, e.usage)
                        val replaced = dispatch.replaced
                        // A stored wait would later start an ordinary turn with write access.
                        if (replaced != null) Update(deferred.copy(claim = replaced.claim)
                            .recordUsage(replaced.claim, replaced.attempt.outcome, replaced.attempt.report),
                            Tick.Blocked("No provider quota until $retryAt. Ask for the handover again after that.", replaced.claim))
                        else Update(deferred.copy(claim = null, quotaWait = wait), Tick.WaitingForQuota(wait))
                    }
                }
            }
        }
        catch (e: EvidenceRejected) { return evidenceRejected(claim, e) }
        catch (e: Exception) {
            if (e is InterruptedException) Thread.currentThread().interrupt()
            return store.transact { snapshot ->
                val updated = if (snapshot.claim == claim)
                    snapshot.recordUsage(claim, DispatchOutcome.UNCERTAIN,
                        (e as? ProcessFailed)?.usage ?: UsageReport()) else snapshot
                val detail = (e as? ProcessFailed)?.message ?: e.javaClass.simpleName
                Update(updated, Tick.Blocked("Execution outcome uncertain: $detail", claim))
            }
        }
        var rejection: String? = null
        val tick = store.transact<Tick> { snapshot ->
            val state = snapshot.state
            when {
                snapshot.claim != claim -> Update(snapshot, Tick.Blocked("Claim changed", claim))
                state.phase == Phase.HALTED -> Update(snapshot.copy(claim = null).recordUsage(claim, DispatchOutcome.REVOKED, report.usage), Tick.Revoked(state))
                else -> when (val result = complete(state, claim, report, repeat)) {
                    is Transition.Applied -> Update(snapshot.copy(state = result.state, claim = null).recordUsage(claim, DispatchOutcome.APPLIED, report.usage), Tick.Advanced(result.state))
                    is Transition.Rejected -> {
                        rejection = result.reason
                        store.prepareRejected(claim, report, result.reason)
                        Update(snapshot.recordUsage(claim, DispatchOutcome.REJECTED, report.usage), Tick.Blocked(result.reason, claim))
                    }
                    is Transition.Duplicate -> Update(snapshot.recordUsage(claim, DispatchOutcome.UNCERTAIN, report.usage), Tick.Blocked("Unexpected duplicate completion", claim))
                }
            }
        }
        return rejection?.let { Tick.Blocked(keeping(claim, report, it, it), claim) } ?: tick
    }

    private fun complete(state: Cooperation, claim: Claim, report: AgentOutput, repeat: Repeat?): Transition {
        val handedOver = (report.command as? Command.Handover)?.evidence?.commit
        return if (repeat != null && handedOver != repeat.commit)
            Transition.Rejected("Only a handover of commit ${repeat.commit} is allowed in this turn")
        else evolveStorable(state, Event(state.mission, claim.id, state.revision, claim.participant, report.command, report.messages))
    }

    /** The mission rules decide first. Only an accepted event has to fit into the journal. */
    private fun evolveStorable(state: Cooperation, event: Event): Transition = evolve(state, event).let {
        if (it !is Transition.Applied || event.fitsJournal()) it
        else Transition.Rejected("Too large to store: at most 65,535 bytes per text and 10,000 references")
    }

    /** The agent ended normally, so the outcome is known even if the turn changed the workspace. */
    private fun evidenceRejected(claim: Claim, failure: EvidenceRejected): Tick {
        val reason = failure.message.orEmpty()
        val stopped = store.transact { snapshot ->
            when {
                snapshot.claim != claim -> Update(snapshot, Tick.Blocked("Claim changed", claim))
                snapshot.state.phase == Phase.HALTED -> Update(
                    snapshot.copy(claim = null).recordUsage(claim, DispatchOutcome.REVOKED, failure.usage),
                    Tick.Revoked(snapshot.state))
                else -> {
                    store.prepareRejected(claim, failure.reply, reason)
                    Update<Tick?>(snapshot.recordUsage(claim, DispatchOutcome.REJECTED, failure.usage), null)
                }
            }
        }
        return stopped ?: Tick.Blocked(keeping(claim, failure.reply, reason, "Reply rejected: $reason"), claim)
    }

    /** Runs after the outcome is stored, so a failure to keep the text never changes the mission. */
    private fun keeping(claim: Claim, reply: AgentOutput, reason: String, text: String): String =
        listOfNotNull(text, rejectedReplies?.keep(claim, reply, reason)).joinToString(". ")

    /** Ordinary handoffs need no user input. Return at a gate or uncertain effect. */
    fun untilGate(): Tick {
        while (true) {
            val result = next()
            if (result !is Tick.Advanced) return result
        }
    }

    /** The caller must authenticate the human outside Breed. Never accept role claims from an agent. */
    fun human(event: Event): Transition = store.transact { snapshot ->
        val result = when {
            event.participant.role != Role.HUMAN -> Transition.Rejected("Human boundary only")
            snapshot.claim != null && event.command !is Command.Stop &&
                event.command !is Command.SubmitFeedback -> Transition.Rejected("Effect in flight")
            else -> evolveStorable(snapshot.state, event)
        }
        Update(if (result is Transition.Applied) snapshot.copy(state = result.state,
            quotaWait = snapshot.quotaWait.takeUnless { result.state.phase == Phase.HALTED })
        else snapshot, result)
    }

    /**
     * The owner has checked that no agent process of this turn is left. Breed itself refuses while a Breed
     * process still runs the turn. The outcome becomes uncertain, and nothing starts again by itself.
     * Returns false if Breed found no lock and therefore could not check this.
     */
    fun markEnded(operator: Participant, dispatchId: String): Boolean = store.transact { snapshot ->
        val claim = snapshot.claim
        require(operator == snapshot.state.participants[Role.HUMAN]) { "Only the owner may mark a turn as ended" }
        require(claim?.id == dispatchId && snapshot.usage.lastOrNull { it.dispatchId == dispatchId }?.outcome ==
            DispatchOutcome.STARTED) { "No matching turn without an outcome" }
        val turn = store.turnState(dispatchId)
        check(turn != TurnState.RUNNING) { "A Breed process is still running this turn, or the store cannot tell" }
        Update(snapshot.recordUsage(claim, DispatchOutcome.UNCERTAIN), turn == TurnState.ENDED)
    }

    /** The operator has inspected an uncertain effect or the rejected reply of a completed read-only turn. */
    fun releaseForRetry(operator: Participant, dispatchId: String): Boolean = store.transact { snapshot ->
        val claim = snapshot.claim
        val attempt = snapshot.usage.lastOrNull { it.dispatchId == dispatchId }
        if (operator != snapshot.state.participants[Role.HUMAN] ||
            claim?.id != dispatchId || snapshot.state.phase == Phase.HALTED ||
            attempt == null) {
            Update(snapshot, false)
        } else if (attempt.outcome == DispatchOutcome.REJECTED &&
            !snapshot.state.phase.mayHaveEffects) {
            // Preserve the rejection and its receipt. A new turn gets its own dispatch ID.
            Update(snapshot.copy(claim = null), true)
        } else if (attempt.outcome == DispatchOutcome.UNCERTAIN && !snapshot.handoverRejected) {
            Update(snapshot.copy(claim = null)
                .recordUsage(claim, DispatchOutcome.RECONCILED_RETRY, attempt.report), true)
        } else Update(snapshot, false)
    }

    /** Import from the project's authenticated verification boundary. The caller verifies the artifact. */
    fun verified(verifier: Participant, eventId: String, receipt: VerificationReceipt): Transition =
        store.transact { snapshot ->
            val state = snapshot.state
            val previous = state.journal.firstOrNull { it.id == eventId }
            val result = if (verifier.role != Role.VERIFIER || (snapshot.claim != null && previous == null))
                Transition.Rejected("Verification boundary unavailable")
            else evolve(state, Event(state.mission, eventId, previous?.revision ?: state.revision,
                verifier, Command.Verify(receipt)))
            Update(if (result is Transition.Applied) snapshot.copy(state = result.state) else snapshot, result)
        }

    /** Structured output for the whole invocation, including intermediate handoffs. */
    fun runWithOutput(): RunOutput {
        val before = status().state.revision
        val result = untilGate()
        return status().output(afterRevision = before, result = result)
    }

    /** Scheduler entry point. The durable claim atomically consumes the exact wait being resumed. */
    fun resumeDueQuota(): RunOutput? {
        val status = status()
        val wait = status.quotaWait ?: return null
        if (clock.instant() < wait.retryAt) return null
        val first = next(wait)
        val result = if (first is Tick.Advanced) untilGate() else first
        return this.status().output(afterRevision = status.state.revision, result = result)
    }

    /** Reconstruct visible messages and open action from durable state after a restart. */
    fun output(afterRevision: Long = 0): RunOutput = status().output(afterRevision)

    fun status(): Snapshot = store.transact { Update(it, it) }
}
