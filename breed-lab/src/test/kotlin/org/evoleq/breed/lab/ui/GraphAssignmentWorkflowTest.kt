package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GraphAssignmentWorkflowTest {
    @Test fun choiceNamesOnlyExposeIdsForVisibleConflictsAndDeduplicateIdentity() {
        val choices = listOf("b" to "Shared", "a" to "Shared", "c" to "Unique", "a" to "Shared")
        val expected = listOf(AssignmentMenuChoice("a", "Shared · a"),
            AssignmentMenuChoice("b", "Shared · b"), AssignmentMenuChoice("c", "Unique"))
        assertEquals(expected, assignmentMenuChoices(choices))
        assertEquals(expected, assignmentMenuChoices(choices.reversed()))
        assertEquals(listOf(AssignmentMenuChoice("a", "First")),
            assignmentMenuChoices(listOf("a" to "Other", "a" to "First")))
        assertEquals(listOf(AssignmentMenuChoice("a", "Shared")),
            assignmentMenuChoices(listOf("a" to "Shared", "a" to "Shared")))
        assertTrue(assignmentMenuChoices(emptyList()).isEmpty())
    }

    @Test fun bothRoutesRequireRenderedParentAndSeparateContainedChoices() {
        AssignmentRoute.entries.forEach { route ->
            val scenario = AssignmentScenario(route)
            val bounds = mapOf("popup:context" to Rect(10f, 10f, 500f, 300f),
                scenario.actionId to Rect(20f, 50f, 230f, 90f),
                scenario.choiceId to Rect(260f, 50f, 490f, 90f))
            assertTrue(assignmentMenuVisible(GraphHostObservation(bounds = bounds), scenario))
            assertTrue(assignmentMenuVisible(GraphHostObservation(bounds = bounds +
                (scenario.choiceId to Rect(20f, 110f, 230f, 150f))), scenario))
            assertTrue(!assignmentMenuVisible(GraphHostObservation(bounds = bounds - scenario.actionId), scenario))
            assertTrue(!assignmentMenuVisible(GraphHostObservation(bounds = bounds +
                (scenario.choiceId to Rect(20f, 50f, 230f, 90f))), scenario))
            assertTrue(!assignmentMenuVisible(GraphHostObservation(bounds = bounds +
                (scenario.choiceId to Rect(490f, 50f, 600f, 90f))), scenario))
        }
    }

    @Test fun bothDirectionsUseIdenticalCompleteSchemaFourFixtureWithAnEmptyContainedSlot() {
        val initial = assignmentFixture()
        assertEquals(syntheticGeometry.keys, initial.positions.keys)
        assertEquals(initial.positions.keys, initial.memberships.keys)
        val bytesA = encodeGraphLayout(initial)
        val bytesB = encodeGraphLayout(assignmentFixture())
        assertEquals(bytesA, bytesB)
        assertTrue(bytesA.contains("\"schemaVersion\": 4"))
        assertEquals(initial, decodeGraphLayout(bytesA, initial.viewId))
        assertEquals(LayoutMembership.Free, initial.memberships["owner"])
        val frame = initial.groupBounds.getValue("SERVICES")
        val slot = AssignmentScenario(AssignmentRoute.A).expectedPoint
        assertTrue(frame.contains(slot))
        assertTrue(frame.contains(LayoutPoint(slot.x + 180f, slot.y + 66f)))
        initial.positions.filterKeys { it != "owner" }.values.forEach { point ->
            assertTrue(slot.x + 180f <= point.x || point.x + 180f <= slot.x ||
                slot.y + 66f <= point.y || point.y + 66f <= slot.y)
        }
        assertEquals("node:owner", AssignmentScenario(AssignmentRoute.A).entryId)
        assertEquals("group:SERVICES", AssignmentScenario(AssignmentRoute.B).entryId)
    }

    @Test fun membershipAloneAndUnrelatedMovementCannotSatisfyTheOutcome() {
        val scenario = AssignmentScenario(AssignmentRoute.A)
        val initial = assignmentFixture()
        assertFailsWith<IllegalStateException> { verifyAssignment(initial, scenario) }
        val assigned = initial.copy(memberships = initial.memberships + ("owner" to LayoutMembership.Group("SERVICES")))
        assertFailsWith<IllegalStateException> { verifyAssignment(assigned, scenario) }
        val expected = assigned.copy(positions = assigned.positions + ("owner" to scenario.expectedPoint))
        verifyAssignment(expected, scenario)
        verifyAssignment(expected, AssignmentScenario(AssignmentRoute.B))
        assertFailsWith<IllegalStateException> {
            verifyAssignment(expected.copy(positions = expected.positions + ("github" to LayoutPoint(0f, 0f))), scenario)
        }
    }

    @Test fun groupEntryAlsoRejectsStaleTransformedMeasurements() {
        val frame = Rect(620f, 0f, 1220f, 400f)
        val observation = GraphHostObservation(ready = true,
            bounds = mapOf("viewport" to Rect(10f, 100f, 1300f, 1000f),
                "group:SERVICES" to frame.translate(androidx.compose.ui.geometry.Offset(10f, 100f))),
            expectedTargets = mapOf("group:SERVICES" to frame))
        assertEquals(observation.bounds["group:SERVICES"], currentMeasuredTarget(observation, "group:SERVICES"))
        assertNull(currentMeasuredTarget(observation.copy(expectedTargets = mapOf("group:SERVICES" to Rect(0f, 0f, 10f, 10f))), "group:SERVICES"))
        assertNull(currentMeasuredTarget(observation.copy(ready = false), "group:SERVICES"))
    }
}
