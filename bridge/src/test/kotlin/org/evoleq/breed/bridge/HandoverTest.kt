package org.evoleq.breed.bridge

import java.time.Duration
import java.time.Instant
import org.evoleq.breed.bridge.HandoverFailure.*

private val implementor = ClientId("implementor-a")
private val secondImplementor = ClientId("implementor-b")
private val reviewer = ClientId("reviewer-a")
private val secondReviewer = ClientId("reviewer-b")
private val stranger = ClientId("stranger")
private val roster = Roster(mapOf(
    implementor to HandoverRole.IMPLEMENTOR, secondImplementor to HandoverRole.IMPLEMENTOR,
    reviewer to HandoverRole.REVIEWER, secondReviewer to HandoverRole.REVIEWER
))
private val now = Instant.parse("2026-01-01T00:00:00Z")
private val firstCommit = Commit("a".repeat(40))
private val secondCommit = Commit("b".repeat(40))

private fun order(id: String = "order-0001", commit: Commit = firstCommit, number: Int = 7) = ReviewOrder(
    OrderId(id), reviewer, PullRequest("example/project", number), commit, "Please review.\nRead only.", now + Duration.ofDays(1)
)

/** Fixed references, one per order identifier, so that the scenarios stay readable. */
private fun reference(id: String = "order-0001") = Reference(id.takeLast(2).padStart(32, '0'))

private fun report(id: String = "order-0001", commit: Commit = firstCommit, findings: String = "One finding.") =
    ReviewReport(reference(id), commit, ReviewOutcome.CHANGES_REQUESTED, findings)

private fun <T> done(result: HandoverResult<T>): T = when (result) {
    is HandoverResult.Accepted -> result.value
    is HandoverResult.Rejected -> error("Expected acceptance, got ${result.reason}")
}

private fun refused(result: HandoverResult<*>, expected: HandoverFailure) =
    check(result == HandoverResult.Rejected(expected)) { "Expected $expected, got $result" }

private fun Mailbox.submit(
    roster: Roster, participant: ClientId, order: ReviewOrder, now: Instant, reference: Reference = reference(order.id.value)
) = submit(roster, participant, order, reference, now)

private fun withOrder(order: ReviewOrder = order()) = done(Mailbox().submit(roster, implementor, order, now))

private fun reviewTravelsToTheReviewerAndBack() {
    val sent = withOrder()
    check(done(sent.openOrders(roster, reviewer, now)) == listOf(OpenOrder(reference(), order())))
    check(done(sent.status(roster, implementor, OrderId("order-0001"), now)) == HandoverStatus(null, superseded = false))
    val answered = done(sent.report(roster, reviewer, report(), now))
    check(done(answered.openOrders(roster, reviewer, now)).isEmpty())
    check(done(answered.status(roster, implementor, OrderId("order-0001"), now)) == HandoverStatus(report(), superseded = false))
}

private fun implementorCannotActAsReviewer() {
    val sent = withOrder()
    refused(sent.report(roster, implementor, report(), now), WRONG_ROLE)
    refused(sent.openOrders(roster, implementor, now), WRONG_ROLE)
    refused(sent.submit(roster, reviewer, order("order-0002"), now), WRONG_ROLE)
    refused(sent.submit(roster, implementor, order("order-0002").copy(reviewer = secondImplementor), now), UNKNOWN_REVIEWER)
}

private fun unknownOrRemovedParticipantIsRefused() {
    val sent = withOrder()
    refused(sent.submit(roster, stranger, order("order-0002"), now), UNKNOWN_PARTICIPANT)
    val withoutReviewer = Roster(mapOf(implementor to HandoverRole.IMPLEMENTOR))
    refused(sent.openOrders(withoutReviewer, reviewer, now), UNKNOWN_PARTICIPANT)
    refused(sent.report(withoutReviewer, reviewer, report(), now), UNKNOWN_PARTICIPANT)
    val withoutImplementor = Roster(mapOf(reviewer to HandoverRole.REVIEWER))
    refused(sent.status(withoutImplementor, implementor, OrderId("order-0001"), now), UNKNOWN_PARTICIPANT)
}

private fun othersNeitherSeeNorAnswerAHandover() {
    val sent = withOrder()
    check(done(sent.openOrders(roster, secondReviewer, now)).isEmpty())
    refused(sent.report(roster, secondReviewer, report(), now), UNKNOWN_ORDER)
    refused(sent.status(roster, secondImplementor, OrderId("order-0001"), now), UNKNOWN_ORDER)
}

private fun reportMustNameTheOrderedCommit() {
    refused(withOrder().report(roster, reviewer, report(commit = secondCommit), now), WRONG_COMMIT)
}

private fun newerOrderReplacesTheOlderOne() {
    val newer = order("order-0002", secondCommit)
    val both = done(withOrder().submit(roster, implementor, newer, now))
    check(done(both.openOrders(roster, reviewer, now)) == listOf(OpenOrder(reference("order-0002"), newer)))
    refused(both.report(roster, reviewer, report(), now), SUPERSEDED)
    done(both.report(roster, reviewer, report("order-0002", secondCommit), now))
    val otherPullRequest = done(withOrder().submit(roster, implementor, order("order-0003", number = 8), now))
    check(done(otherPullRequest.openOrders(roster, reviewer, now)).size == 2)
}

private fun followUp(id: String = "order-0002", previous: String = "order-0001") =
    FollowUp(OrderId(id), OrderId(previous), secondCommit, "Findings fixed.", now + Duration.ofDays(1))

private fun Mailbox.followUp(participant: ClientId, next: FollowUp, now: Instant = org.evoleq.breed.bridge.now) =
    followUp(roster, participant, next, reference(next.id.value), now)

private fun followUpStaysWithThePullRequestAndReviewer() {
    val next = done(withOrder().followUp(implementor, followUp()))
    val expected = order("order-0002", secondCommit).copy(assignment = "Findings fixed.")
    check(done(next.openOrders(roster, reviewer, now)) == listOf(OpenOrder(reference("order-0002"), expected)))
    refused(next.report(roster, reviewer, report(), now), SUPERSEDED)
    val third = done(next.followUp(implementor, followUp("order-0003", previous = "order-0002")))
    check(done(third.openOrders(roster, reviewer, now)).single().order.pullRequest == order().pullRequest)
}

private fun followUpContinuesTheNamedOrderAmongSeveral() {
    val other = order("order-0003", number = 8).copy(reviewer = secondReviewer)
    val both = done(withOrder().submit(roster, implementor, other, now))
    val next = done(both.followUp(implementor, followUp(previous = "order-0001")))
    val continued = done(next.openOrders(roster, reviewer, now)).single().order
    check(continued.id == OrderId("order-0002") && continued.pullRequest == order().pullRequest)
    check(done(next.openOrders(roster, secondReviewer, now)) == listOf(OpenOrder(reference("order-0003"), other)))
}

private fun followUpNeedsAnOwnUnexpiredOrder() {
    val sent = withOrder()
    refused(sent.followUp(implementor, followUp(previous = "order-0009")), UNKNOWN_ORDER)
    refused(sent.followUp(secondImplementor, followUp()), UNKNOWN_ORDER)
    refused(sent.followUp(implementor, followUp(), order().expiresAt), UNKNOWN_ORDER)
    refused(sent.followUp(reviewer, followUp()), WRONG_ROLE)
    refused(sent.followUp(stranger, followUp()), UNKNOWN_PARTICIPANT)
}

private fun repeatedFollowUpIsSafeButCannotChangeContent() {
    val next = done(withOrder().followUp(implementor, followUp()))
    check(done(next.followUp(implementor, followUp())) == next)
    refused(next.followUp(implementor, followUp().copy(commit = firstCommit)), CONFLICTING_REPEAT)
    refused(next.followUp(implementor, followUp(id = "order-0001")), CONFLICTING_REPEAT)
}

private fun replacedOrderDoesNotReturnWhenTheNewerOneExpires() {
    val brief = order("order-0002", secondCommit).copy(expiresAt = now + Duration.ofHours(1))
    val both = done(withOrder().submit(roster, implementor, brief, now))
    val later = now + Duration.ofHours(2)
    check(done(both.openOrders(roster, reviewer, later)).isEmpty())
    refused(both.report(roster, reviewer, report(), later), SUPERSEDED)
}

private fun existingReportIsMarkedOnceANewCommitIsOrdered() {
    val answered = done(withOrder().report(roster, reviewer, report(), now))
    val renewed = done(answered.submit(roster, implementor, order("order-0002", secondCommit), now))
    check(done(renewed.status(roster, implementor, OrderId("order-0001"), now)) == HandoverStatus(report(), superseded = true))
}

private fun repetitionIsSafeButCannotChangeContent() {
    val sent = withOrder()
    check(done(sent.submit(roster, implementor, order(), now)) == sent)
    refused(sent.submit(roster, implementor, order(commit = secondCommit), now), CONFLICTING_REPEAT)
    val answered = done(sent.report(roster, reviewer, report(), now))
    check(done(answered.report(roster, reviewer, report(), now)) == answered)
    refused(answered.report(roster, reviewer, report(findings = "Changed."), now), CONFLICTING_REPEAT)
}

private fun lateReportNeverReachesALaterOrder() {
    val expired = withOrder()
    val later = order().expiresAt
    val again = order().copy(expiresAt = later + Duration.ofDays(1))
    listOf(secondImplementor, implementor).forEach { sender ->
        val renewed = done(expired.submit(roster, sender, again, later, Reference("f".repeat(32))))
        refused(renewed.report(roster, reviewer, report(), later), UNKNOWN_ORDER)
        check(done(renewed.status(roster, sender, again.id, later)).report == null)
    }
}

private fun identifiersOfOthersCannotBeProbed() {
    val taken = withOrder()
    val attempts = listOf(
        order(), order(commit = secondCommit), order().copy(reviewer = stranger), order().copy(expiresAt = now)
    )
    attempts.forEach { attempt ->
        fun answer(box: Mailbox) = when (val result = box.submit(roster, secondImplementor, attempt, now, Reference("f".repeat(32)))) {
            is HandoverResult.Accepted -> "accepted"
            is HandoverResult.Rejected -> result.reason.name
        }
        check(answer(taken) == answer(Mailbox())) { "The answer reveals an identifier of another sender" }
    }
    val both = done(taken.submit(roster, secondImplementor, order(commit = secondCommit), now, Reference("f".repeat(32))))
    check(done(both.openOrders(roster, reviewer, now)).map { it.order.commit } == listOf(firstCommit, secondCommit))
    val answered = done(both.report(roster, reviewer, report(), now))
    check(done(answered.status(roster, implementor, OrderId("order-0001"), now)).report == report())
    check(done(answered.status(roster, secondImplementor, OrderId("order-0001"), now)).report == null)
}

private fun expiredHandoverDisappears() {
    val sent = withOrder()
    val expiry = order().expiresAt
    check(done(sent.openOrders(roster, reviewer, expiry.minusNanos(1))).size == 1)
    check(done(sent.openOrders(roster, reviewer, expiry)).isEmpty())
    refused(sent.report(roster, reviewer, report(), expiry), UNKNOWN_ORDER)
    check(sent.without(expiredAt = expiry) == Mailbox())
    refused(Mailbox().submit(roster, implementor, order(), expiry), INVALID_EXPIRY)
    val week = now + Duration.ofDays(7)
    withOrder(order().copy(expiresAt = week))
    refused(Mailbox().submit(roster, implementor, order().copy(expiresAt = week.plusNanos(1)), now), INVALID_EXPIRY)
}

private fun oneSenderCannotFillTheMailbox() {
    val full = (1..20).fold(Mailbox()) { box, n ->
        done(box.submit(roster, implementor, order("order-%04d".format(n), number = n), now))
    }
    refused(full.submit(roster, implementor, order("order-0021", number = 21), now), MAILBOX_FULL)
    done(full.submit(roster, secondImplementor, order("order-0021", number = 21), now))
}

private fun malformedContentCannotBeBuilt() {
    listOf("", "short", "UPPER-CASE", "order/../0001", "a".repeat(65)).forEach { invalid { OrderId(it) } }
    listOf("", "f".repeat(31), "F".repeat(32), "order-0001").forEach { invalid { Reference(it) } }
    listOf("", "abc", "A".repeat(40), "a".repeat(41)).forEach { invalid { Commit(it) } }
    listOf("project", "../project", "a/b/c", "a/..", "a b/c", "a/b\n").forEach { invalid { PullRequest(it, 1) } }
    invalid { PullRequest("example/project", 0) }
    listOf("", " \n", "x".repeat(8193), "ä".repeat(4097), "\u001b[2J", "a\u0000", "a\u202eb", "a\r\nb")
        .forEach { invalid { order().copy(assignment = it) } }
    order().copy(assignment = "ä".repeat(4096))
    val hidden = listOf(0xE0072, 0xE0100, 0xE0002, 0x2028, 0x2029, 0x200B, 0x034F, 0x3164, 0xFE00, 0xFE0D)
    hidden.forEach { invalid { order().copy(assignment = "Hallo" + Character.toString(it)) } }
    invalid { report(findings = "Hallo" + Character.toString(0xE0072)) }
    order().copy(assignment = "Prüfen \u26a0\ufe0f \ud83d\ude80 \u4e2d\u6587\tOK\n")
    invalid { followUp().copy(assignment = "x".repeat(8193)) }
    invalid { report(findings = "x".repeat(65537)) }
    report(findings = "x".repeat(65536))
}

internal val handoverScenarios = listOf(
    ::reviewTravelsToTheReviewerAndBack,
    ::implementorCannotActAsReviewer,
    ::unknownOrRemovedParticipantIsRefused,
    ::othersNeitherSeeNorAnswerAHandover,
    ::reportMustNameTheOrderedCommit,
    ::newerOrderReplacesTheOlderOne,
    ::followUpStaysWithThePullRequestAndReviewer,
    ::followUpContinuesTheNamedOrderAmongSeveral,
    ::followUpNeedsAnOwnUnexpiredOrder,
    ::repeatedFollowUpIsSafeButCannotChangeContent,
    ::replacedOrderDoesNotReturnWhenTheNewerOneExpires,
    ::existingReportIsMarkedOnceANewCommitIsOrdered,
    ::repetitionIsSafeButCannotChangeContent,
    ::lateReportNeverReachesALaterOrder,
    ::identifiersOfOthersCannotBeProbed,
    ::expiredHandoverDisappears,
    ::oneSenderCannotFillTheMailbox,
    ::malformedContentCannotBeBuilt
)
