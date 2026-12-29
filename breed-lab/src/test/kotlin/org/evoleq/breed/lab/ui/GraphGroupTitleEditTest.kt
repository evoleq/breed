package org.evoleq.breed.lab.ui

import kotlin.test.*

class GraphGroupTitleEditTest {
    private val target = GroupTitleTarget("view", "custom", "Old")
    private fun state() = GraphPositionState(
        positions = mapOf("node" to LayoutPoint(5f, 9f)),
        memberships = mapOf("node" to LayoutMembership.Group("custom")),
        groupBounds = mapOf("custom" to GraphBounds(0f, 0f, 200f, 100f)),
        groupTitles = mapOf("custom" to "Old", "other" to "Duplicate"),
        assignmentReady = true,
    )
    private fun decide(text: String = "New", current: GraphPositionState = state(),
        captured: GroupTitleTarget = target, scope: String = "view",
        declared: Set<String> = emptySet(), visible: Set<String> = setOf("custom"), available: Boolean = true
    ) = decideGroupTitle(current, scope, captured, text, declared, visible, available)
    private fun rejected(problem: GroupTitleProblem) = GroupTitleDecision.Rejected(problem)

    @Test fun acceptanceIsOnlyAnIntentAndPreservesAllAcceptedInputs() {
        val before = state()
        val snapshot = before.copy(positions = before.positions.toMap(), memberships = before.memberships.toMap(),
            groupBounds = before.groupBounds.toMap(), groupTitles = before.groupTitles.toMap())
        val declared = mutableSetOf("builtin")
        val visible = mutableSetOf("custom")
        val expected = GroupTitleDecision.Accepted(GroupTitleChange(target, "Prüfer"))
        assertEquals(expected, decideGroupTitle(before, "view", target, "  Prüfer  ", declared, visible))
        assertEquals(expected, decideGroupTitle(before, "view", target, "  Prüfer  ", declared, visible))
        assertEquals(snapshot, before)
        assertEquals("Old", before.groupTitles["custom"], "decision must not publish accepted state")
        assertEquals(setOf("builtin"), declared)
        assertEquals(setOf("custom"), visible)
        assertEquals(GroupTitleTarget("view", "custom", "Old"), target)
    }

    @Test fun scopeAndDeclaredProvenanceCannotAuthorizeCustomRename() {
        assertEquals(rejected(GroupTitleProblem.WrongScope), decide(scope = "foreign"))
        assertEquals(rejected(GroupTitleProblem.ReadOnly), decide(declared = setOf("custom")))
        assertEquals(rejected(GroupTitleProblem.ReadOnly), decide(current = state().copy(groupTitles = emptyMap()),
            declared = setOf("custom")))
    }

    @Test fun missingHiddenAndUnavailableTargetsAreRejected() {
        assertEquals(rejected(GroupTitleProblem.MissingTarget), decide(current = state().copy(groupTitles = emptyMap())))
        assertEquals(rejected(GroupTitleProblem.Hidden), decide(visible = emptySet()))
        assertEquals(rejected(GroupTitleProblem.Unavailable), decide(available = false))
    }

    @Test fun frameMustExistAndHaveFinitePositiveGeometry() {
        assertEquals(rejected(GroupTitleProblem.MissingFrame), decide(current = state().copy(groupBounds = emptyMap())))
        for (frame in listOf(GraphBounds(Float.NaN, 0f, 10f, 10f), GraphBounds(0f, Float.POSITIVE_INFINITY, 10f, 10f),
            GraphBounds(0f, 0f, 0f, 10f), GraphBounds(0f, 0f, 10f, -1f))) {
            assertEquals(rejected(GroupTitleProblem.InvalidFrame), decide(current = state().copy(groupBounds = mapOf("custom" to frame))))
        }
    }

    @Test fun expectedTitleIsExactAndNoopUsesNormalizedProposalOnly() {
        assertEquals(rejected(GroupTitleProblem.Stale), decide(captured = target.copy(expectedTitle = "old")))
        assertEquals(GroupTitleDecision.Unchanged, decide(" Old "))
        val legacy = state().copy(groupTitles = mapOf("custom" to " Old "))
        val captured = target.copy(expectedTitle = " Old ")
        assertEquals(GroupTitleDecision.Accepted(GroupTitleChange(captured, "Old")), decide(" Old ", legacy, captured))
    }

    @Test fun titleRuleRejectsControlsAndCountsSupplementaryCodePoints() {
        for (text in listOf("", "   ", "\nOld", "Old\t", "x\u0000y", "x\u007fy", "x\u0085y", "x\u2028y", "x\u2029y", "😀".repeat(121))) {
            assertEquals(rejected(GroupTitleProblem.InvalidTitle), decide(text), "invalid proposal: $text")
        }
        val title = "😀".repeat(120)
        assertEquals(GroupTitleDecision.Accepted(GroupTitleChange(target, title)), decide(" $title "))
    }

    @Test fun duplicatesAndUnicodeSpellingArePreserved() {
        for (title in listOf("Duplicate", "e\u0301", "É", "old")) {
            assertEquals(GroupTitleDecision.Accepted(GroupTitleChange(target, title)), decide(title))
        }
    }
}
