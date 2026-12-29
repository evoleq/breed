package org.evoleq.breed.bridge

import java.time.Duration
import java.time.Instant
import org.evoleq.breed.bridge.HandoverFailure.*
import org.evoleq.breed.bridge.HandoverResult.Accepted
import org.evoleq.breed.bridge.HandoverResult.Rejected

private val referencePattern = Regex("[0-9a-f]{32}")
private val orderIdPattern = Regex("[a-z0-9][a-z0-9-]{7,63}")
private val repositoryPattern = Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_-][A-Za-z0-9._-]{0,99}")
private val commitPattern = Regex("[0-9a-f]{40}")
private const val maximumAssignmentBytes = 8 * 1024
private const val maximumReportBytes = 64 * 1024
private const val maximumOrdersPerSender = 20
private val maximumRetention = Duration.ofDays(7)

/** Chosen by the sender and unique only for that sender, so that repeating a submission is safe. */
@JvmInline
internal value class OrderId(val value: String) {
    init { require(orderIdPattern.matches(value)) { "Invalid order identifier" } }
}

/** Chosen at random by the server for one accepted order and never reused, not even after it expires. */
@JvmInline
internal value class Reference(val value: String) {
    init { require(referencePattern.matches(value)) { "Invalid order reference" } }
}

@JvmInline
internal value class Commit(val value: String) {
    init { require(commitPattern.matches(value)) { "A full commit is required" } }
}

internal data class PullRequest(val repository: String, val number: Int) {
    init {
        require(repositoryPattern.matches(repository)) { "Invalid repository" }
        require(number > 0) { "Invalid pull request number" }
    }
}

/** The text is information for the reviewer. It grants nothing and starts nothing. */
internal data class ReviewOrder(
    val id: OrderId,
    val reviewer: ClientId,
    val pullRequest: PullRequest,
    val commit: Commit,
    val assignment: String,
    val expiresAt: Instant
) {
    init { requireText(assignment, maximumAssignmentBytes) }
}

/** Continues the review of an earlier order. It names no pull request, so it cannot name a wrong one. */
internal data class FollowUp(
    val id: OrderId,
    val previous: OrderId,
    val commit: Commit,
    val assignment: String,
    val expiresAt: Instant
) {
    init { requireText(assignment, maximumAssignmentBytes) }
}

/** A reviewer's opinion about one commit, never an approval. */
internal enum class ReviewOutcome { NO_BLOCKING_FINDINGS, CHANGES_REQUESTED, INCOMPLETE }

internal data class ReviewReport(
    val reference: Reference,
    val commit: Commit,
    val outcome: ReviewOutcome,
    val findings: String
) {
    init { requireText(findings, maximumReportBytes) }
}

internal enum class HandoverRole { IMPLEMENTOR, REVIEWER }

/** The operator's list. Removing a participant blocks every further action. */
internal class Roster(participants: Map<ClientId, HandoverRole>) {
    private val roles = participants.toMap()
    fun roleOf(participant: ClientId): HandoverRole? = roles[participant]
}

internal enum class HandoverFailure {
    UNKNOWN_PARTICIPANT, WRONG_ROLE, UNKNOWN_REVIEWER, INVALID_EXPIRY, MAILBOX_FULL,
    CONFLICTING_REPEAT, UNKNOWN_ORDER, WRONG_COMMIT, SUPERSEDED
}

internal sealed interface HandoverResult<out T> {
    data class Accepted<out T>(val value: T) : HandoverResult<T>
    data class Rejected(val reason: HandoverFailure) : HandoverResult<Nothing>
}

internal data class Handover(
    val sender: ClientId,
    val reference: Reference,
    val order: ReviewOrder,
    val report: ReviewReport? = null,
    val superseded: Boolean = false
)

/**
 * All handovers in order of arrival. Each step returns a new mailbox and performs no I/O.
 * Supply `participant` from verified credentials, never from a message.
 */
internal data class Mailbox(val handovers: List<Handover> = emptyList()) {

    /** A newer order for the same pull request and reviewer replaces older ones, even after it expires. */
    fun submit(
        roster: Roster, participant: ClientId, order: ReviewOrder, reference: Reference, now: Instant
    ): HandoverResult<Mailbox> {
        roster.refuse(participant, HandoverRole.IMPLEMENTOR)?.let { return Rejected(it) }
        val current = without(expiredAt = now)
        current.sent(participant, order.id)?.let { known ->
            return if (known.order == order) Accepted(current) else Rejected(CONFLICTING_REPEAT)
        }
        require(handovers.none { it.reference == reference }) { "References must not be reused" }
        return when {
            roster.roleOf(order.reviewer) != HandoverRole.REVIEWER -> Rejected(UNKNOWN_REVIEWER)
            order.expiresAt <= now || order.expiresAt > now + maximumRetention -> Rejected(INVALID_EXPIRY)
            current.handovers.count { it.sender == participant } >= maximumOrdersPerSender -> Rejected(MAILBOX_FULL)
            else -> {
                val added = Handover(participant, reference, order)
                Accepted(Mailbox(current.handovers.map { if (it.sameReview(added)) it.copy(superseded = true) else it } + added))
            }
        }
    }

    /** Reviewer and pull request come from the sender's previous order. All rules of [submit] apply. */
    fun followUp(
        roster: Roster, participant: ClientId, next: FollowUp, reference: Reference, now: Instant
    ): HandoverResult<Mailbox> {
        roster.refuse(participant, HandoverRole.IMPLEMENTOR)?.let { return Rejected(it) }
        val previous = without(expiredAt = now).sent(participant, next.previous)?.order ?: return Rejected(UNKNOWN_ORDER)
        val order = ReviewOrder(next.id, previous.reviewer, previous.pullRequest, next.commit, next.assignment, next.expiresAt)
        return submit(roster, participant, order, reference, now)
    }

    /** Reading does not consume. An order stays open until its report arrives or it expires. */
    fun openOrders(roster: Roster, participant: ClientId, now: Instant): HandoverResult<List<OpenOrder>> {
        roster.refuse(participant, HandoverRole.REVIEWER)?.let { return Rejected(it) }
        val current = without(expiredAt = now)
        return Accepted(current.handovers
            .filter { it.order.reviewer == participant && it.report == null && !it.superseded }
            .map { OpenOrder(it.reference, it.order) })
    }

    fun report(roster: Roster, participant: ClientId, report: ReviewReport, now: Instant): HandoverResult<Mailbox> {
        roster.refuse(participant, HandoverRole.REVIEWER)?.let { return Rejected(it) }
        val current = without(expiredAt = now)
        val known = current.handovers.find { it.reference == report.reference && it.order.reviewer == participant }
            ?: return Rejected(UNKNOWN_ORDER)
        return when {
            known.report == report -> Accepted(current)
            known.report != null -> Rejected(CONFLICTING_REPEAT)
            known.order.commit != report.commit -> Rejected(WRONG_COMMIT)
            known.superseded -> Rejected(SUPERSEDED)
            else -> Accepted(Mailbox(current.handovers.map { if (it === known) it.copy(report = report) else it }))
        }
    }

    /** Only the sender sees its handover. A missing report means that none has arrived yet. */
    fun status(roster: Roster, participant: ClientId, id: OrderId, now: Instant): HandoverResult<HandoverStatus> {
        roster.refuse(participant, HandoverRole.IMPLEMENTOR)?.let { return Rejected(it) }
        val current = without(expiredAt = now)
        val known = current.sent(participant, id) ?: return Rejected(UNKNOWN_ORDER)
        return Accepted(HandoverStatus(known.report, known.superseded))
    }

    fun without(expiredAt: Instant): Mailbox = Mailbox(handovers.filter { it.order.expiresAt > expiredAt })

    /** An order identifier belongs to its sender, so `sender` must come from verified credentials. */
    fun sent(sender: ClientId, id: OrderId) = handovers.find { it.sender == sender && it.order.id == id }
}

internal data class OpenOrder(val reference: Reference, val order: ReviewOrder)

/** A superseded report may still be read, but it describes an older request. */
internal data class HandoverStatus(val report: ReviewReport?, val superseded: Boolean)

private fun Handover.sameReview(other: Handover) = sender == other.sender &&
    order.reviewer == other.order.reviewer && order.pullRequest == other.order.pullRequest

private fun Roster.refuse(participant: ClientId, required: HandoverRole): HandoverFailure? =
    when (roleOf(participant)) {
        null -> UNKNOWN_PARTICIPANT
        required -> null
        else -> WRONG_ROLE
    }

/** Characters that show nothing although their Unicode category does not say so, for example variation selectors. */
private val invisibleCharacters = listOf(
    0x034F..0x034F, 0x115F..0x1160, 0x17B4..0x17B5, 0x180B..0x180F, 0x2065..0x2065, 0x3164..0x3164,
    0xFE00..0xFE0D, 0xFFA0..0xFFA0, 0xFFF0..0xFFF8, 0xE0000..0xE0FFF
)

private fun isHidden(character: Int) = when (Character.getType(character).toByte()) {
    Character.CONTROL -> character != '\n'.code && character != '\t'.code
    Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SURROGATE -> true
    else -> invisibleCharacters.any { character in it }
}

/**
 * Control characters could disguise text in a terminal. Invisible ones could hide instructions that only a model reads.
 * U+FE0E and U+FE0F stay allowed, because common symbols contain them.
 */
private fun requireText(text: String, maximumBytes: Int) {
    require(text.isNotBlank()) { "Text is required" }
    require(text.length <= maximumBytes && text.toByteArray().size <= maximumBytes) { "Text is too long" }
    require(text.codePoints().noneMatch(::isHidden)) { "Text contains control or invisible characters" }
}
