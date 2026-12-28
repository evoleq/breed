package org.evoleq.breed.runner

import org.evoleq.breed.core.*

enum class OutputKind { MESSAGE, QUESTION, APPROVAL_REQUIRED, BLOCKED, PENDING, WAITING_FOR_QUOTA, HANDOVER, VERIFICATION, REVIEW, CODE_REVIEW, HUMAN_FEEDBACK, STATUS, DONE, HALTED }

data class Notice(
    val kind: OutputKind,
    val from: Role?,
    val to: Role?,
    val text: String,
    val eventId: String? = null,
    val targetId: String? = null,
    val requiresResponse: Boolean = false
)

data class RunOutput(
    val mission: String,
    val revision: Long,
    val phase: Phase,
    val notices: List<Notice>,
    val next: Notice,
    val usage: List<UsageRecord> = emptyList(),
    val codeReview: List<Notice> = emptyList()
) {
    /** Plain text for trusted project-controlled consoles, not a wire format. */
    fun render(): String = buildString {
        fun safe(text: String): String = text.map { if (it.isDisguising()) ' ' else it }.joinToString("")
        fun line(n: Notice) {
            append("[${n.kind}]")
            n.from?.let { append(" from=$it") }
            n.to?.let { append(" to=$it") }
            n.eventId?.let { append(" event=${safe(it)}") }
            n.targetId?.let { append(" target=${safe(it)}") }
            append(" response-required=${n.requiresResponse}\n")
            n.text.lineSequence().forEach { append("  | ${safe(it)}\n") }
        }
        append("Mission: ${safe(mission)} | Revision: $revision | Phase: $phase\n")
        codeReview.forEach(::line)
        append("NEXT ACTION\n"); line(next)
        if (notices.isNotEmpty()) { append("EVENTS\n"); notices.forEach(::line) }
        if (usage.isNotEmpty()) {
            append("[USAGE] ticket-dispatches=${usage.size} incomplete-coverage=${usage.count { it.report.coverage != UsageCoverage.COMPLETE }} conflicting-receipts=${usage.conflictingReceipts()}\n")
            for (record in usage) {
                append("  dispatch=${safe(record.dispatchId)} role=${record.role} outcome=${record.outcome} coverage=${record.report.coverage}\n")
                if (record.report.requests.isEmpty()) append("    requests/consumption: ${if (record.report.coverage == UsageCoverage.COMPLETE) "no model requests reported" else "unknown"}\n")
                for (q in record.report.requests) {
                    append("    request=${safe(q.requestId)} provider=${safe(q.provider)} model=${safe(q.model ?: "unknown")}\n")
                    append("    input=${q.inputTokens ?: "unknown"} output=${q.outputTokens ?: "unknown"} total=${q.totalTokens ?: "unknown"}")
                    append(" credits=${q.credits?.toPlainString() ?: "unknown"} ${safe(q.creditUnit ?: "")}\n")
                    append("    source=${safe(q.evidenceRef)}\n")
                }
            }
            append("  KNOWN SUBTOTALS (not necessarily complete)\n")
            for (total in usage.knownUsage()) append("    ${safe(total.provider)} / ${safe(total.model ?: "unknown")} / ${safe(total.unit)}: ${total.amount.toPlainString()} (${total.measuredRequests} reported requests)\n")
        }
    }
}

/** Pure projection of committed events, the current gate and the latest execution outcome.
 * Notices are not commands. afterRevision is a consumer cursor over accepted events. */
fun Snapshot.output(afterRevision: Long = 0, result: Tick? = null): RunOutput {
    require(afterRevision >= 0)
    val s = state
    val notices = s.journal.filter { it.revision >= afterRevision }.flatMap { e ->
        val from = e.participant.role
        val commandNotice = when (val c = e.command) {
            is Command.Ask -> Notice(OutputKind.QUESTION, from, Role.HUMAN, c.text, e.id)
            is Command.Propose -> Notice(OutputKind.MESSAGE, from, null, c.text, e.id)
            is Command.Agree -> Notice(OutputKind.STATUS, from, null, "Agreed to proposal", e.id, c.proposalId)
            is Command.Approve -> Notice(OutputKind.STATUS, from, null, "Approved", e.id, c.targetId)
            is Command.Resolve -> Notice(OutputKind.STATUS, from, null, "Answered: ${c.text}", e.id)
            is Command.Handover -> Notice(OutputKind.HANDOVER, from, Role.REVIEWER,
                "Commit: ${c.evidence.commit}\nEvidence: ${c.evidence.references.joinToString()}", e.id)
            is Command.Review -> Notice(OutputKind.REVIEW, from, if (c.accepted) Role.HUMAN else Role.IMPLEMENTOR,
                "${if (c.accepted) "Accepted" else "Changes required"}: ${c.explanation}\nCommit: ${c.evidence.commit}\nEvidence: ${c.evidence.references.joinToString()}", e.id)
            is Command.SubmitFeedback -> Notice(OutputKind.HUMAN_FEEDBACK, from, c.recipient,
                "${c.kind}: ${c.text}", e.id)
            is Command.AddressFeedback -> Notice(OutputKind.HUMAN_FEEDBACK, from, Role.HUMAN,
                "${c.status}: ${c.explanation}", e.id, c.feedbackId)
            is Command.Verify -> Notice(OutputKind.VERIFICATION, from,
                if (c.receipt.passed) Role.REVIEWER else Role.IMPLEMENTOR,
                "${if (c.receipt.passed) "Passed" else "Failed"}: ${c.receipt.commit} · ${c.receipt.contractId} · ${c.receipt.artifact}",
                e.id, c.receipt.handoverId)
            is Command.Close -> Notice(OutputKind.DONE, from, null,
                "${if (c.receipt.passed) "Closed" else "Closed with accepted risk"}: " +
                    "${c.receipt.commit} · CI ${c.receipt.runId}/${c.receipt.jobId}\n${c.rationale}",
                e.id, c.targetId)
            is Command.Stop -> Notice(OutputKind.HALTED, from, null, c.reason, e.id)
        }
        listOf(commandNotice) + e.messages.map { Notice(OutputKind.MESSAGE, from, it.to, it.text, e.id) }
    }
    val next = nextNotice(result)
    val codeReview = s.journal.filter { it.id == s.handoverId || it.id == s.review?.id }
        .flatMap { event ->
            val evidence = when (val command = event.command) {
                is Command.Handover -> command.evidence
                is Command.Review -> command.evidence
                else -> return@flatMap emptyList()
            }
            evidence.code.map { excerpt ->
                val selection = excerpt.selection
                val lines = excerpt.source.lineSequence().mapIndexed { index, text ->
                    "${selection.firstLine + index}  $text"
                }.joinToString("\n")
                Notice(OutputKind.CODE_REVIEW, event.participant.role, Role.HUMAN,
                    "${selection.aspect} · ${evidence.commit}:${selection.path}:" +
                        "${selection.firstLine}–${selection.lastLine}\n${selection.note}\n$lines", event.id)
            }
        }
    return RunOutput(s.mission, s.revision, s.phase, notices, next, usage, codeReview)
}

/** Control and invisible format characters could disguise untrusted text when it is displayed. */
fun Char.isDisguising(): Boolean = isISOControl() || category == CharCategory.FORMAT

/** Current action without projecting journal history, source excerpts or usage. */
fun Snapshot.nextNotice(result: Tick? = null): Notice {
    val s = state
    fun approval(id: String?, text: String) = Notice(OutputKind.APPROVAL_REQUIRED, null, Role.HUMAN, text,
        targetId = id, requiresResponse = true)
    val blockingFeedback = s.feedbackBlockingApproval()
    return when {
        s.phase == Phase.HALTED -> Notice(OutputKind.HALTED, null, null,
            if (claim == null) "Cooperation stopped." else "Cooperation stopped; external effect still requires reconciliation.")
        s.phase == Phase.DONE -> Notice(OutputKind.DONE, null, null, "Cooperation complete.")
        s.phase == Phase.DONE_WITH_ACCEPTED_RISK -> Notice(OutputKind.DONE, null, null,
            "Cooperation complete with accepted risk. Follow-ups: " +
                (s.closeDecision?.followUps?.joinToString().orEmpty()))
        result is Tick.Blocked -> Notice(OutputKind.BLOCKED, result.claim?.participant?.role, Role.HUMAN,
            result.reason, result.claim?.id, requiresResponse = true)
        quotaWait != null -> Notice(OutputKind.WAITING_FOR_QUOTA, null, null,
            "Provider quota exhausted. Retry at ${quotaWait.retryAt}.", quotaWait.dispatchId)
        claim != null && usage.lastOrNull { it.dispatchId == claim.id }?.outcome == DispatchOutcome.REJECTED ->
            Notice(OutputKind.BLOCKED, claim.participant.role, Role.HUMAN,
                "Command rejected in ${s.phase}. Inspect before recovery. " +
                    if (s.phase.mayHaveEffects) "This turn cannot be released for retry. The owner can only ask for a handover of the exact commit."
                    else "The owner can release this dispatch for one new turn.", claim.id, requiresResponse = true)
        claim != null && handoverRejected && usage.lastOrNull { it.dispatchId == claim.id }?.outcome == DispatchOutcome.UNCERTAIN ->
            Notice(OutputKind.BLOCKED, claim.participant.role, Role.HUMAN,
                "The repeated handover has an uncertain outcome. After establishing that execution has ended, " +
                    "the owner can only ask for a handover of the exact commit.", claim.id, requiresResponse = true)
        claim != null && usage.lastOrNull { it.dispatchId == claim.id }?.outcome == DispatchOutcome.STARTED ->
            Notice(OutputKind.PENDING, claim.participant.role, null, "Execution claimed; await completion. " +
                "If Breed ended during this turn, the owner can mark it as ended. Do not retry blindly.", claim.id)
        claim != null -> Notice(OutputKind.PENDING, claim.participant.role, null,
            "Execution claimed; await completion or reconcile an uncertain outcome. Do not retry blindly.", claim.id)
        blockingFeedback.isNotEmpty() ->
            Notice(OutputKind.HUMAN_FEEDBACK, null, Role.HUMAN,
                "Address or defer before approval: " + blockingFeedback.joinToString { it.id },
                requiresResponse = true)
        else -> when (s.phase) {
            Phase.QUESTION -> {
                val q = requireNotNull(s.question)
                Notice(OutputKind.QUESTION, q.from, Role.HUMAN, q.text,
                    eventId = s.journal.lastOrNull()?.id, requiresResponse = true)
            }
            Phase.VERIFICATION -> Notice(OutputKind.VERIFICATION, null, Role.VERIFIER,
                "Waiting for ${s.verificationContract?.id} on ${s.handover?.commit}.", targetId = s.handoverId)
            Phase.INITIAL_GATE -> approval(s.reviewerPlan?.id, "Review the independent reviewer plan.\n${s.reviewerPlan?.text.orEmpty()}")
            Phase.PLAN_GATE -> approval(s.proposal?.id, "Review the shared cooperation plan.\n${s.proposal?.text.orEmpty()}")
            Phase.FINAL_GATE -> approval(s.review?.id,
                if (s.verificationContract == null)
                    "Review the final evidence and approve completion.\n${s.review?.command?.explanation.orEmpty()}"
                else
                    "Close with a CI receipt bound to ${s.handover?.commit}. " +
                        "Use DONE or DONE_WITH_ACCEPTED_RISK and record any follow-up tickets.\n" +
                        s.review?.command?.explanation.orEmpty())
            else -> Notice(OutputKind.STATUS, null, s.phase.actor, "Next agent turn: ${s.phase}")
        }
    }
}
