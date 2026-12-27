package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GraphAssignmentWorkflowTest {
    @Test fun creationUsesFreeFixtureAndActualNewGroupChoice() {
        for (case in listOf(AssignmentCase.CREATE, AssignmentCase.CREATE_CANCEL)) {
            assertEquals(case, assignmentCase(case.name))
            assertEquals(assignmentFixture(), assignmentFixture(case))
            assertEquals("choice:group:new", AssignmentScenario(AssignmentRoute.A, case).choiceId)
        }
        val initial=assignmentFixture()
        val scenario=AssignmentScenario(AssignmentRoute.A, AssignmentCase.CREATE)
        assertFailsWith<IllegalStateException> { verifyAssignment(initial,scenario) }
        val bounds=GraphBounds(0f,409f,228f,142f)
        val created=initial.copy(positions=initial.positions+("owner" to LayoutPoint(24f,461f)),memberships=initial.memberships+("owner" to LayoutMembership.Group("fresh")),
            groupBounds=initial.groupBounds+("fresh" to bounds),groupTitles=mapOf("fresh" to "Gruppe 1"))
        verifyAssignment(created,scenario)
        assertFailsWith<IllegalStateException> { verifyAssignment(created.copy(positions=initial.positions,
            groupBounds=initial.groupBounds+("fresh" to GraphBounds(0f,398f,228f,142f))),scenario) }
        verifyAssignment(initial,AssignmentScenario(AssignmentRoute.A,AssignmentCase.CREATE_CANCEL))
        assertFailsWith<IllegalStateException> { verifyAssignment(created.copy(positions=created.positions+
            ("owner" to LayoutPoint(0f,0f))),scenario) }
    }

    @Test fun creationEditorRequiresNameIntentAndSeparateButtonsInsidePopup() {
        val bounds=mapOf("editor:create" to Rect(20f,20f,470f,300f),
            "editor:name" to Rect(30f,40f,460f,80f),"editor:intent" to Rect(30f,90f,460f,150f),
            "editor:accept" to Rect(30f,160f,190f,200f),"editor:cancel" to Rect(30f,210f,190f,250f))
        assertTrue(creationEditorVisible(GraphHostObservation(bounds=bounds)))
        bounds.keys.forEach { missing -> assertTrue(!creationEditorVisible(GraphHostObservation(bounds=bounds-missing))) }
        assertTrue(!creationEditorVisible(GraphHostObservation(bounds=bounds+
            ("editor:cancel" to bounds.getValue("editor:accept")))))
        assertEquals("Mission Owner: Rollen & Human Gates → neue Gruppe",nodeCreationIntent("Mission Owner","ROLES",
            mapOf("ROLES" to "Rollen & Human Gates")))
        assertEquals("Mission Owner: Ohne Gruppe → neue Gruppe",nodeCreationIntent("Mission Owner",null,emptyMap()))
    }

    @Test fun transferCasesShareGroupedFixtureAndKeepFreeDefault() {
        assertEquals(AssignmentCase.FREE, assignmentCase(null))
        listOf(AssignmentCase.MOVE, AssignmentCase.CANCEL, AssignmentCase.FULL).forEach { case ->
            val fixture=assignmentFixture(case)
            assertEquals(LayoutPoint(248f,272f),fixture.positions["owner"])
            assertEquals(LayoutMembership.Group("ROLES"),fixture.memberships["owner"])
            AssignmentRoute.entries.forEach { route ->
                val scenario=AssignmentScenario(route,case=case)
                verifyAssignment(if(case==AssignmentCase.MOVE) fixture.copy(
                    positions=fixture.positions+("owner" to scenario.expectedPoint),
                    memberships=fixture.memberships+("owner" to LayoutMembership.Group("SERVICES"))) else fixture,scenario)
            }
        }
    }

    @Test fun confirmationRequiresBothSeparateLiveControlsAndNames() {
        val bounds=mapOf("confirmation:move" to Rect(20f,20f,470f,220f),
            "confirmation:names" to Rect(30f,30f,460f,80f),
            "confirmation:accept" to Rect(30f,90f,170f,130f),
            "confirmation:cancel" to Rect(30f,140f,170f,180f))
        assertTrue(assignmentConfirmationVisible(GraphHostObservation(bounds=bounds)))
        bounds.keys.forEach { missing ->
            assertTrue(!assignmentConfirmationVisible(GraphHostObservation(bounds=bounds-missing)))
        }
        assertTrue(!assignmentConfirmationVisible(GraphHostObservation(bounds=bounds+
            ("confirmation:cancel" to bounds.getValue("confirmation:accept")))))
        val full=assignmentFixture(AssignmentCase.FULL)
        val state=GraphPositionState(full.positions,full.memberships,groupBounds=full.groupBounds,assignmentReady=true)
        assertEquals(AssignmentDecision.Rejected(AssignmentProblem.NO_ROOM),decideAssignment(state,
            GraphPositionAction.Assign("owner","SERVICES","full",state.assignmentContext())))
        val frame=full.groupBounds.getValue("SERVICES")
        full.memberships.filterValues { it==LayoutMembership.Group("SERVICES") }.keys.forEach { id ->
            val point=full.positions.getValue(id)
            assertTrue(frame.contains(point) && frame.contains(LayoutPoint(point.x+180f,point.y+66f)))
        }
    }

    @Test fun confirmationNamesIncludeStableIdsOnlyWhenTitlesCollide() {
        val layout=assignmentFixture(AssignmentCase.MOVE)
        val request=GraphPositionAction.Assign("owner","SERVICES","move",AssignmentContext(
            layout.positions,layout.memberships,layout.groupBounds,layout.groupTitles))
        assertEquals("Mission Owner: Rollen & Human Gates → Services & MCPs",assignmentConfirmationText(request,
            mapOf("ROLES" to "Rollen & Human Gates","SERVICES" to "Services & MCPs"),"Mission Owner"))
        assertEquals("Mission Owner: Shared · ROLES → Shared · SERVICES",assignmentConfirmationText(request,
            mapOf("ROLES" to "Shared","SERVICES" to "Shared"),"Mission Owner"))
    }

    @Test fun compactHeaderRequiresMeasuredLegibleTextAndControls() {
        val bounds = mapOf("viewport" to Rect(20f, 200f, 480f, 900f),
            "header" to Rect(20f, 20f, 480f, 110f),
            "header:title" to Rect(20f, 20f, 480f, 86f),
            "header:status" to Rect(20f, 90f, 200f, 107f),
            "toolbar:controls" to Rect(20f, 122f, 240f, 160f),
            "toolbar:status" to Rect(20f, 166f, 480f, 183f))
        val observed = GraphHostObservation(bounds=bounds)
        assertTrue(assignmentHeaderVisible(observed))
        assertTrue(!assignmentHeaderVisible(observed.copy(bounds=bounds - "header:status")))
        assertTrue(!assignmentHeaderVisible(observed.copy(bounds=bounds +
            ("header:status" to Rect(460f, 20f, 480f, 400f)))))
        assertTrue(!assignmentHeaderVisible(observed.copy(bounds=bounds +
            ("toolbar:status" to Rect(460f, 166f, 480f, 800f)))))
    }

    @Test fun compactGroupHitScalesInsideHeaderAndRejectsConstrainedGeometry() {
        val zoom = .36977f
        val viewport = Rect(20f, 200f, 480f, 900f)
        val logical = Rect(620f*zoom+12f*zoom, 12f*zoom, 1232f*zoom, 412f*zoom)
        val frame = logical.translate(viewport.topLeft)
        val observed = GraphHostObservation(ready=true,
            bounds=mapOf("viewport" to viewport, "group:SERVICES" to frame),
            expectedTargets=mapOf("group:SERVICES" to logical))
        assertEquals(frame, currentMeasuredTarget(observed, "group:SERVICES"))
        assertNull(currentMeasuredTarget(observed.copy(bounds=observed.bounds +
            ("group:SERVICES" to Rect(frame.left, frame.top, 423.8f, frame.bottom))), "group:SERVICES"))
        val click = assignmentEntryClickBounds(frame, AssignmentScenario(AssignmentRoute.B))
        assertTrue(click.left >= frame.left && click.right <= frame.right)
        assertTrue(click.top >= frame.top && click.bottom < frame.top+52f*zoom)
        assertEquals(1320, graphHostWidthDp(null))
        assertEquals(500, graphHostWidthDp("500"))
        assertFailsWith<IllegalStateException> { graphHostWidthDp("460") }
    }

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
