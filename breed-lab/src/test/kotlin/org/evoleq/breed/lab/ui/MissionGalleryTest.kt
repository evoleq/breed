package org.evoleq.breed.lab.ui

import org.evoleq.breed.core.Phase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MissionGalleryTest {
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
}
