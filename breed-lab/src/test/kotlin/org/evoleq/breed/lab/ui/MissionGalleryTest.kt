package org.evoleq.breed.lab.ui

import androidx.compose.ui.graphics.luminance
import org.evoleq.breed.core.Phase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MissionGalleryTest {
    @Test
    fun darkBadgesHaveDistinctFillsAndReadableLabels() {
        val examples = galleryExamples.distinctBy { it.tone }
        val cards = examples.map { it.card(dark = true) }
        assertEquals(BadgeTone.entries.size, cards.map { it.badgeFill }.toSet().size)
        for ((example, card) in examples.zip(cards)) {
            val contrast = (card.badgeInk.luminance() + 0.05) / (card.badgeFill.luminance() + 0.05)
            assertTrue(contrast >= 4.5, "${example.tone} contrast: $contrast")
            assertEquals(example.card().badge, card.badge)
        }
    }

    @Test
    fun eachPhaseHasOneReadableExample() {
        val phases = galleryExamples.filter { it.variant == null }
        assertEquals(Phase.entries.size, phases.size)
        assertEquals(Phase.entries.toSet(), phases.map { it.phase }.toSet())
        assertEquals(
            listOf("Reviewer", "Mission Owner", "Implementor", "Reviewer", "Implementor",
                "Mission Owner", "Implementor", "Mission Owner", "Verifier", "Reviewer",
                "Mission Owner", "Keine Aktion offen", "Keine Aktion in dieser Mission", "Kein automatischer Folgeschritt"),
            phases.map { it.card().responsibility },
        )
        assertTrue(phases.all { it.card().badge.isNotBlank() && it.card().instruction.isNotBlank() })
    }

    @Test
    fun variantsPreservePhaseAndExplainExceptionalOutcomes() {
        val variants = galleryExamples.filter { it.variant != null }
        assertEquals(GalleryVariant.entries, variants.map { it.variant })
        assertEquals(listOf(Phase.IMPLEMENT, Phase.IMPLEMENT, Phase.IMPLEMENT, Phase.PLAN_GATE), variants.map { it.phase })
        assertEquals(listOf("In Bearbeitung", "Wartet auf Kontingent", "Korrektur angefordert", "Freigabe blockiert"), variants.map { it.card().badge })
        assertEquals(listOf("Implementor", "Warten", "Implementor", "Mission Owner"), variants.map { it.card().responsibility })
        assertEquals("Reviewer → Implementor", variants[2].card().message?.direction)
    }

    @Test
    fun communicationAndResponsibilityRemainIndependent() {
        val gate = galleryExamples.single { it.phase == Phase.INITIAL_GATE }.card()
        assertEquals("Mission Owner", gate.responsibility)
        assertEquals("Hinweis · Keine Antwort erforderlich", gate.message?.outcome)
        val verification = galleryExamples.single { it.phase == Phase.VERIFICATION }.card()
        assertEquals("Verifier", verification.responsibility)
        assertEquals("Implementor → Reviewer", verification.message?.direction)
    }

    @Test
    fun keyboardCycleVisitsEveryDirectSelectionAndWraps() {
        val indices = generateSequence(0, ::nextGalleryIndex).take(19).toList()
        assertEquals((0..17).toList() + 0, indices)
        assertEquals(18, galleryExamples.map { it.title }.toSet().size)
        assertEquals(8, nextGalleryIndex(7))
    }

    @Test
    fun panelConditionsKeepPhaseAndSupplyOnlySyntheticActions() {
        val example = galleryExamples.single { it.phase == Phase.INITIAL_GATE }
        val mission = org.evoleq.breed.lab.LocalMission(
            "Preview", java.nio.file.Path.of("synthetic"), Phase.IMPLEMENT, 1, "Next",
            approvalTarget = "must not reach preview",
        )
        fun panel(condition: PanelCondition, count: Int = 0) =
            previewPanel(mission, example, condition, count, statusOnly = false)

        for (condition in PanelCondition.entries) {
            val view = panel(condition)
            assertTrue(view.missions.all { it.approvalTarget == null })
            if (condition != PanelCondition.MISSING_ERROR) {
                assertTrue(view.missions.all { it.phase == example.phase })
            }
            assertEquals(condition != PanelCondition.REPLAY && condition != PanelCondition.COMMUNICATION, view.showRefresh)
        }
        assertTrue(panel(PanelCondition.LOADING).busy)
        assertTrue(panel(PanelCondition.LOADING).missions.isEmpty())
        assertTrue(panel(PanelCondition.RETAINED_BUSY).busy)
        assertEquals(1, panel(PanelCondition.RETAINED_BUSY).missions.size)
        assertTrue(panel(PanelCondition.EMPTY).missions.isEmpty())
        assertEquals(null, panel(PanelCondition.MISSING_ERROR).card)
        assertTrue(panel(PanelCondition.STALE).status.contains("previous data"))
        assertTrue(panel(PanelCondition.NORMAL, 1).busy)
        assertEquals(false, panel(PanelCondition.NORMAL).busy)

        for (condition in PanelCondition.entries) {
            val view = panel(condition)
            val card = view.card ?: continue
            assertEquals("Mission Owner", card.responsibility)
            if (condition == PanelCondition.REPLAY) {
                assertEquals("Next at this revision · Mission Owner", card.responsibilityHeading)
                assertTrue(view.status.contains("At revision 1 · read-only"))
            } else {
                assertEquals("Next · Mission Owner", card.responsibilityHeading)
            }
        }

        val unnamed = requireNotNull(panel(PanelCondition.MISSING_ATTRIBUTION).card)
        for (message in listOf(requireNotNull(unnamed.message)) + unnamed.additionalMessages) {
            assertEquals("Reviewer:", speakerPrefix(message.role, message.name))
        }
        val repeated = requireNotNull(panel(PanelCondition.REPEATED_MESSAGES).card)
        assertEquals(repeated.message, repeated.additionalMessages.single())
        assertEquals(PanelCondition.entries.toList() + PanelCondition.NORMAL,
            generateSequence(PanelCondition.NORMAL, PanelCondition::next)
                .take(PanelCondition.entries.size + 1).toList())
    }
}
