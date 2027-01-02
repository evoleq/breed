package org.evoleq.breed.lab.ui

import kotlin.test.*

class MissionCatalogPanelTest {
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
