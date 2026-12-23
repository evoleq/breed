package org.evoleq.breed.lab.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.evoleq.breed.core.Phase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MissionGalleryTest {
    @Test
    fun darkBadgesHaveDistinctFillsAndReadableLabels() {
        val examples = galleryExamples.distinctBy { it.tone(GalleryViewer.OWNER) }
        val cards = examples.map { it.card(dark = true) }
        assertEquals(BadgeTone.entries.size, cards.map { it.badgeFill }.toSet().size)
        for ((example, card) in examples.zip(cards)) {
            val contrast = (card.badgeInk.luminance() + 0.05) / (card.badgeFill.luminance() + 0.05)
            assertTrue(contrast >= 4.5, "${example.tone(GalleryViewer.OWNER)} contrast: $contrast")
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
        assertEquals(listOf("In Bearbeitung", "Wartet auf Kontingent", "Korrektur offen", "Freigabe blockiert"),
            variants.map { it.card().badge })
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

class GalleryAttentionTest {
    private val sample = org.evoleq.breed.lab.LocalMission(
        "Preview", java.nio.file.Path.of("synthetic"), Phase.IMPLEMENT, 1, "Next",
    )
    private val openApprovalLabels = mapOf(
        Phase.INITIAL_GATE to "Freigabe offen",
        Phase.PLAN_GATE to "Freigabe offen",
        Phase.FINAL_GATE to "Abnahme offen",
    )

    @Test
    fun currentOpenApprovalsNameWhoMustDecideForEachViewer() {
        for (phase in openApprovalLabels.keys) {
            val gate = galleryExamples.single { it.phase == phase && it.variant == null }
            for (dark in listOf(false, true)) for (viewer in GalleryViewer.entries) {
                val panel = previewPanel(sample, gate, PanelCondition.NORMAL, 0, false, dark, viewer)
                val card = requireNotNull(panel.card)
                val expected = when (viewer) {
                    GalleryViewer.OWNER -> "Deine Freigabe"
                    GalleryViewer.OBSERVER -> "Wartet auf Owner"
                }
                val scenario = "$phase, $viewer, dark=$dark"
                assertEquals(expected, card.badge, scenario)
                assertEquals("Next · Mission Owner", card.responsibilityHeading, scenario)
                assertEquals(gate.card(dark, viewer).copy(badge = expected), card, scenario)
            }
        }
    }

    @Test
    fun readOnlyApprovalsKeepTheirOriginalLabels() {
        for ((phase, label) in openApprovalLabels) {
            val gate = galleryExamples.single { it.phase == phase && it.variant == null }
            for (dark in listOf(false, true)) for (viewer in GalleryViewer.entries) {
                val communication = previewPanel(sample, gate, PanelCondition.COMMUNICATION, 0, false, dark, viewer)
                val replay = previewPanel(sample, gate, PanelCondition.REPLAY, 0, false, dark, viewer)
                val scenario = "$phase, $viewer, dark=$dark"
                assertEquals(label, requireNotNull(communication.card).badge, "Communication, $scenario")
                assertEquals("Verlauf · $label", requireNotNull(replay.card).badge, "Replay, $scenario")
            }
        }
    }

    @Test
    fun busyAndStaleBadgesOverrideOpenApprovalWording() {
        for (phase in openApprovalLabels.keys) {
            val gate = galleryExamples.single { it.phase == phase && it.variant == null }
            for (dark in listOf(false, true)) for (viewer in GalleryViewer.entries) {
                for (condition in listOf(PanelCondition.RETAINED_BUSY, PanelCondition.STALE)) {
                    val panel = previewPanel(sample, gate, condition, 0, false, dark, viewer)
                    val card = requireNotNull(panel.card)
                    val stale = condition == PanelCondition.STALE
                    val expected = if (stale) "Veraltete Daten" else "Aktualisierung läuft"
                    val colors = (if (stale) BadgeTone.WARNING else BadgeTone.INFO).colors(dark, replay = false)
                    val scenario = "$phase, $condition, $viewer, dark=$dark"
                    assertEquals(expected, card.badge, scenario)
                    assertEquals(colors.ink, card.badgeInk, scenario)
                    assertEquals(colors.fill, card.badgeFill, scenario)
                    assertEquals("Next · Mission Owner", card.responsibilityHeading, scenario)
                }
            }
        }
    }

    @Test
    fun otherCurrentExamplesKeepTheirOriginalCards() {
        val unchanged = galleryExamples.filter {
            it.phase != Phase.QUESTION && (it.phase !in openApprovalLabels || it.variant != null)
        }
        for (example in unchanged) for (dark in listOf(false, true)) for (viewer in GalleryViewer.entries) {
            val panel = previewPanel(sample, example, PanelCondition.NORMAL, 0, false, dark, viewer)
            val scenario = "${example.title}, $viewer, dark=$dark"
            assertEquals(example.card(dark, viewer), panel.card, scenario)
            if (example.variant == GalleryVariant.OPEN_FEEDBACK) {
                assertEquals("Freigabe blockiert", requireNotNull(panel.card).badge, scenario)
            }
        }
    }

    @Test
    fun planningWorkAndVerificationShareOneInformationalColor() {
        for (dark in listOf(false, true)) {
            val info = galleryExamples.filter { it.phase in listOf(Phase.REVIEWER_PLAN, Phase.IMPLEMENT, Phase.VERIFICATION) && it.variant == null }
            assertEquals(1, info.map { it.card(dark).badgeFill }.distinct().size)
        }
    }

    @Test
    fun blockedQuotaAndAcceptedRiskRetainTheWarningColorEvenWithoutAnAction() {
        val warnings = galleryExamples.filter {
            it.phase in listOf(Phase.HALTED, Phase.DONE_WITH_ACCEPTED_RISK) || it.variant == GalleryVariant.QUOTA_WAIT
        }
        assertEquals(3, warnings.size)
        assertEquals(1, warnings.map { it.card().badgeFill }.distinct().size)
    }

    private fun saturation(c: Color) =
        maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)

    @Test
    fun completionKeepsAQuietGreenAndDoesNotMuteAcceptedRisk() {
        val done = galleryExamples.single { it.phase == Phase.DONE }
        val risk = galleryExamples.single { it.phase == Phase.DONE_WITH_ACCEPTED_RISK }
        for (dark in listOf(false, true)) {
            val card = done.card(dark)
            val previous = if (dark) BadgeColors(Color(0xFFB6F4D1), Color(0xFF154C36))
                else BadgeColors(Color(0xFF0C6034), Color(0xFFD8F6E5))
            for ((current, original) in listOf(card.badgeInk to previous.ink, card.badgeFill to previous.fill)) {
                assertTrue(current.green > maxOf(current.red, current.blue))
                assertTrue(saturation(current) < saturation(original))
                assertEquals(1f, current.alpha)
            }
            assertEquals(BadgeTone.WARNING.colors(dark, replay = false).fill, risk.card(dark).badgeFill)
        }
    }

    @Test
    fun historicalBadgesRetainColorButAreLessSaturatedThanTheirCurrentCounterpart() {
        for (e in galleryExamples) for (dark in listOf(false, true)) {
            val now = e.card(dark)
            val then = requireNotNull(previewPanel(sample, e, PanelCondition.REPLAY, 0, false, dark).card)
            assertTrue(saturation(then.badgeFill) in 0.01f..<saturation(now.badgeFill))
            assertTrue(saturation(then.badgeInk) in 0.01f..<saturation(now.badgeInk))
            assertEquals(ResponsibilityContext.REPLAY, then.responsibilityContext)
            assertEquals(now.responsibility, then.responsibility)
        }
    }

    @Test
    fun badgesNameOnlyTheStatusAndMarkPastStatesOnce() {
        val expected = listOf(
            "Planung", "Freigabe offen", "Planung", "Abstimmung",
            "Abstimmung", "Freigabe offen", "Geplant", "Antwort offen",
            "Nachweis offen", "Review offen", "Abnahme offen", "Erledigt",
            "Erledigt mit Restrisiko", "Limit erreicht", "In Bearbeitung", "Wartet auf Kontingent",
            "Korrektur offen", "Freigabe blockiert",
        )
        for (dark in listOf(false, true)) for (viewer in GalleryViewer.entries) {
            assertEquals(expected.filterIndexed { index, _ -> galleryExamples[index].phase != Phase.QUESTION },
                galleryExamples.filter { it.phase != Phase.QUESTION }.map { it.card(dark, viewer).badge })
            assertEquals(expected.map { "Verlauf · $it" },
                galleryExamples.map { it.card(dark, viewer, ResponsibilityContext.REPLAY).badge })
        }
    }

    @Test
    fun currentQuestionNamesWhoMustAnswerForEachViewer() {
        val question = galleryExamples.single { it.phase == Phase.QUESTION }
        for (dark in listOf(false, true)) for (viewer in GalleryViewer.entries) {
            val card = requireNotNull(previewPanel(sample, question, PanelCondition.NORMAL, 0, false, dark, viewer).card)
            val expected = when (viewer) {
                GalleryViewer.OWNER -> "Deine Antwort"
                GalleryViewer.OBSERVER -> "Wartet auf Owner"
            }
            assertEquals(expected, card.badge, "$viewer, dark=$dark")
            assertEquals("Next · Mission Owner", card.responsibilityHeading)
        }
    }

    @Test
    fun readOnlyQuestionKeepsNeutralBadgesForBothViewers() {
        val question = galleryExamples.single { it.phase == Phase.QUESTION }
        for (dark in listOf(false, true)) for (viewer in GalleryViewer.entries) {
            val communication = previewPanel(sample, question, PanelCondition.COMMUNICATION, 0, false, dark, viewer)
            val replay = previewPanel(sample, question, PanelCondition.REPLAY, 0, false, dark, viewer)
            assertEquals("Antwort offen", requireNotNull(communication.card).badge, "$viewer, dark=$dark")
            assertEquals("Verlauf · Antwort offen", requireNotNull(replay.card).badge, "$viewer, dark=$dark")
        }
    }

    @Test
    fun meaningFollowsTheViewerWithoutChangingMissionResponsibility() {
        for (e in galleryExamples) {
            val owner = e.tone(GalleryViewer.OWNER)
            val observer = e.tone(GalleryViewer.OBSERVER)
            val ownerAction = e.phase in setOf(Phase.INITIAL_GATE, Phase.PLAN_GATE, Phase.QUESTION, Phase.FINAL_GATE)
            assertEquals(ownerAction, owner == BadgeTone.ACTION)
            assertEquals(if (ownerAction) BadgeTone.INFO else owner, observer)
            assertEquals(e.card().responsibility, e.card(viewer = GalleryViewer.OBSERVER).responsibility)
            assertEquals(e.phase == Phase.DONE, owner == BadgeTone.SUCCESS)
            if (e.phase != Phase.QUESTION) {
                assertEquals(e.card().badge, e.card(viewer = GalleryViewer.OBSERVER).badge)
            }
        }
    }

    @Test
    fun replayNeverAsksForActionAndAllBadgePairsRemainReadable() {
        for (e in galleryExamples) for (viewer in GalleryViewer.entries) {
            for (dark in listOf(false, true)) for (context in ResponsibilityContext.entries) {
                val card = e.card(dark, viewer, context)
                val ink = card.badgeInk.luminance()
                val fill = card.badgeFill.luminance()
                val contrast = (maxOf(ink, fill) + 0.05) / (minOf(ink, fill) + 0.05)
                assertTrue(contrast >= 4.5, "${e.title} $viewer $dark $context: $contrast")
                if (context == ResponsibilityContext.REPLAY) {
                    assertTrue(card.badge.startsWith("Verlauf · "))
                    assertTrue("Du bist dran" !in card.badge)
                    assertEquals("Read-only", card.instruction)
                }
            }
        }
    }

    @Test
    fun oldOrRefreshingDataDoesNotInviteAnOwnerDecision() {
        val gate = galleryExamples.single { it.phase == Phase.INITIAL_GATE }
        for (condition in listOf(PanelCondition.STALE, PanelCondition.RETAINED_BUSY)) {
            val panel = previewPanel(sample, gate, condition, 0, false)
            val card = requireNotNull(panel.card)
            assertTrue("Du bist dran" !in card.badge)
            assertEquals(null, panel.missions.single().approvalTarget)
            val stale = condition == PanelCondition.STALE
            assertEquals(if (stale) "Veraltete Daten" else "Aktualisierung läuft", card.badge)
            val tone = if (stale) BadgeTone.WARNING else BadgeTone.INFO
            assertEquals(tone.colors(darkTheme = false, replay = false).fill, card.badgeFill)
        }
    }

    @Test
    fun observerSeesWhoOwnsTheDecisionWithoutAnImperative() {
        val gate = galleryExamples.single { it.phase == Phase.INITIAL_GATE }
        val observer = gate.card(viewer = GalleryViewer.OBSERVER)
        assertEquals("Mission Owner", observer.responsibility)
        assertEquals("Der Mission Owner entscheidet.", observer.instruction)
        assertEquals(gate.card().message, observer.message)
    }
}
