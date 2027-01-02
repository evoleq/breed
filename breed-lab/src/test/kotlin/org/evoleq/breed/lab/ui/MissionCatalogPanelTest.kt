package org.evoleq.breed.lab.ui

import kotlin.test.*
import org.evoleq.breed.lab.LocalMission
import java.nio.file.Path

class MissionCatalogPanelTest {
    @Test fun rejectedLongSourceRemainsReadableWithoutDisclosure() {
        val source = "project/" + "long-source/".repeat(40) + "pilot.properties"
        val rejected = LocalMission("same", Path.of(source), null, null, "", null, error = "unreadable")
        val normal = rejected.copy(config = Path.of("other/pilot.properties"), error = null)
        assertEquals(source, missionSourceLabels(listOf(rejected, normal))[0],
            "errored entries cannot use admitted Details to recover full provenance")
    }
    @Test fun actualListingDistinguishesConcreteJvmHashCollision() {
        val prefix = "p".repeat(50)
        val suffix = "s".repeat(50)
        val a = prefix + "Aa" + suffix
        val b = prefix + "BB" + suffix
        assertNotEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertEquals(missionSourceSummary(a), missionSourceSummary(b), "counterexample compact labels collide")
        val card = LocalMission("same", Path.of(a), null, null, "", null)
        val labels = missionSourceLabels(listOf(card, card.copy(config = Path.of(b))))
        assertNotEquals(labels[0], labels[1], "different exact sources must be distinguishable in the listing")
        assertTrue(labels[0].contains("Aa"))
        assertTrue(labels[1].contains("BB"))
    }

    @Test fun plainDecisionParagraphsPreserveCompleteTextAndLists() {
        val decision = "Owner decision\n\nRead the complete evidence before approval.\n\n• Keep source identity\n• Inspect remaining risks\n\nFinal choice stays with the owner."
        val paragraphs = missionTextParagraphs(decision)
        assertEquals(4, paragraphs.size)
        assertEquals(decision, paragraphs.joinToString("\n\n"))
        assertEquals("• Keep source identity\n• Inspect remaining risks", paragraphs[2])
    }
    @Test fun unbrokenTextAndEmptyParagraphsAreNotTruncated() {
        val long = "Long context ".repeat(1800)
        assertEquals(listOf(long), missionTextParagraphs(long))
        val text = "\n\nFirst\n\n\n\nLast\n\n"
        assertEquals(text, missionTextParagraphs(text).joinToString("\n\n"))
        assertEquals(listOf(""), missionTextParagraphs(""))
    }

    @Test fun collapsedSummaryDoesNotExposeDecisionApprovalOrHistory() {
        assertEquals(emptyList(), missionDetailParts(false))
    }
    @Test fun provenanceSummaryIsBoundedAndFullIdentityIsNotRewritten() {
        val source = "project/" + "long-source/".repeat(40) + "pilot.properties"
        assertTrue(missionSourceSummary(source).length < 110)
        assertEquals("a/pilot.properties", missionSourceSummary("a/pilot.properties"))
    }
    @Test fun expandedDecisionPrecedesUnchangedApprovalThenHistory() {
        assertEquals(listOf(MissionDetailPart.Decision, MissionDetailPart.Approval, MissionDetailPart.History), missionDetailParts(true))
    }
}
