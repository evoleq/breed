package org.evoleq.breed.lab.ui

import org.evoleq.breed.core.Phase
import org.evoleq.breed.lab.ReplayPosition
import org.evoleq.breed.lab.ReplaySelection
import kotlin.test.*

/** Calls the launcher's actual journal fixture; no theme, IDE, or private mission reads. */
class ReplayShowcaseFixtureTest {
    @Test fun recordedFixtureHas58AcceptedEventsAndSeparateQuestionAndAnswerFrames() {
        val fixture = recordedReplayShowcase()
        val replay = fixture.replay
        assertEquals(59, replay.revisions.size) // origin plus 58 accepted events
        assertEquals(58L, replay.snapshot.state.revision)
        assertEquals((0L..58L).toList(), replay.revisions.map { it.revision })
        assertEquals((0..27).flatMap { listOf("ask-$it", "answer-$it") } +
            listOf("long-question", "later-answer"), replay.revisions.mapNotNull { it.event?.id })
        val question = assertIs<ReplayPosition.Frame>(
            replay.position(ReplaySelection.AcceptedEvent("long-question")))
        val frame = replay.revisions[question.index]
        assertEquals(57L, frame.revision)
        assertEquals(Phase.QUESTION, frame.phase)
        assertEquals("Which recorded prefix supports this decision? ".repeat(40), frame.question?.text)
        assertFalse(replay.timelineAt(57).any { it.event?.id == "later-answer" })
        assertFalse(replay.graphThrough(57).edges.any { "later-answer" in it.eventIds })
        assertNull(replay.effectsAt(57))
        val latest = replay.revisions.last()
        assertEquals(58L, latest.revision)
        assertEquals(Phase.REVIEWER_PLAN, latest.phase)
        assertNull(latest.question)
        assertEquals("later-answer", replay.timelineAt(58).last().event?.id)
        assertEquals(replay.snapshot, replay.effectsAt(58))
    }

    @Test fun repeatedRealJournalFixtureHasDeterministicBytesHashAndReplay() {
        val first = recordedReplayShowcase()
        val second = recordedReplayShowcase()
        assertEquals(64, first.sha256.length)
        assertEquals(first.sha256, second.sha256)
        assertEquals(first.replay, second.replay)
    }
}
