package org.evoleq.breed.lab.ui

import java.nio.file.Files
import kotlin.test.*

class ReviewCorrectionsTest {
    private val flow = graphPositionFlow()
    private fun grouped(): GraphPositionState {
        val f = assignmentFixture(AssignmentCase.MOVE)
        return GraphPositionState(f.positions, f.memberships, groupBounds=f.groupBounds,
            groupTitles=f.groupTitles, assignmentReady=true)
    }
    private fun create() = GraphPositionAction.CreateGroup("new", "New", setOf("owner"), "create")

    @Test fun pendingCreationRejectsAllGeometryAndDetachThenReloadMatchesAcceptedTranslation() {
        val initial=grouped()
        val source=initial.groupBounds.getValue("ROLES")
        val origin=initial.positions.getValue("owner")
        assertTrue(source.contains(origin))
        assertTrue(source.contains(LayoutPoint(origin.x+180f,origin.y+66f)))
        val result=flow.evolve(initial,create())
        val creation=(result.commands.single() as GraphPositionCommand.PersistGroupCreation).creation
        assertNotEquals(initial.positions["owner"],creation.positions["owner"])
        val pending=result.state
        val drag=captureNodeDrag("owner",initial,GraphBounds(248f,272f,180f,66f))
        listOf<GraphPositionAction>(GraphPositionAction.Detach("owner","detach"),
            GraphPositionAction.Move("owner",LayoutPoint(5f,5f)),
            GraphPositionAction.Translate(initial.positions,LayoutPoint(5f,5f),initial.groupBounds),
            GraphPositionAction.Cancel("owner",LayoutPoint(0f,0f)),
            GraphPositionAction.Drop("owner"),GraphPositionAction.DropSet(setOf("owner")),
            GraphPositionAction.FinishNode(drag),GraphPositionAction.Install(emptyMap())).forEach {
            val rejected=flow.evolve(pending,it)
            assertEquals(pending,rejected.state)
            assertTrue(rejected.commands.isEmpty())
        }
        val path=Files.createTempDirectory("creation-conflicts-").resolve("layout.json")
        try {
            Files.writeString(path,encodeGraphLayout(GraphLayout("v",initial.positions,initial.memberships,initial.groupBounds,initial.groupTitles)))
            assertEquals(LayoutWrite.Saved,JsonGraphLayoutStore(path,"v").saveCreatedGroup(creation))
            val accepted=flow.evolve(pending,GraphPositionAction.GroupCreationWritten("create")).state
            val reopened=assertIs<LayoutRead.Loaded>(JsonGraphLayoutStore(path,"v").read()).layout
            assertEquals(accepted.positions,reopened.positions)
            assertEquals(accepted.memberships,reopened.memberships)
            assertEquals(accepted.groupBounds,reopened.groupBounds)
            assertEquals(accepted.groupTitles,reopened.groupTitles)
            assertEquals(initial.positions-"owner",accepted.positions-"owner")
            assertEquals(initial.groupBounds,accepted.groupBounds-"new")
            assertEquals(1,flow.evolve(accepted,GraphPositionAction.Detach("owner","after")).commands.size)
        } finally {
            Files.deleteIfExists(path)
            Files.deleteIfExists(path.resolveSibling("layout.json.lock"))
            Files.deleteIfExists(path.parent)
        }
    }

    @Test fun anyPendingDetachExcludesSnapshotCreationEvenForAnotherNode() {
        val initial=grouped()
        val detached=flow.evolve(initial,GraphPositionAction.Detach("github","detach"))
        val rejected=flow.evolve(detached.state,create())
        assertTrue(rejected.commands.isEmpty())
        assertNull(rejected.state.pendingGroupCreation)
        assertEquals(initial.positions,rejected.state.positions)
        val accepted=flow.evolve(rejected.state,GraphPositionAction.DetachWritten("github","detach")).state
        val creation=(flow.evolve(accepted,create()).commands.single() as GraphPositionCommand.PersistGroupCreation).creation
        val path=Files.createTempDirectory("detach-before-creation-").resolve("layout.json")
        try {
            Files.writeString(path,encodeGraphLayout(GraphLayout("v",initial.positions,initial.memberships,initial.groupBounds,initial.groupTitles)))
            val command=detached.commands.single() as GraphPositionCommand.PersistDetach
            val store=JsonGraphLayoutStore(path,"v")
            assertEquals(LayoutWrite.Saved,store.saveMembership(command.id,command.point,LayoutMembership.Free,command.positions,command.groupBounds))
            assertEquals(LayoutWrite.Saved,store.saveCreatedGroup(creation))
            val pending=flow.evolve(accepted,create()).state
            val done=flow.evolve(pending,GraphPositionAction.GroupCreationWritten("create")).state
            val reopened=assertIs<LayoutRead.Loaded>(JsonGraphLayoutStore(path,"v").read()).layout
            assertEquals(done.positions,reopened.positions)
            assertEquals(done.memberships,reopened.memberships)
            assertEquals(done.groupBounds,reopened.groupBounds)
            assertEquals(done.groupTitles,reopened.groupTitles)
        } finally {
            Files.deleteIfExists(path)
            Files.deleteIfExists(path.resolveSibling("layout.json.lock"))
            Files.deleteIfExists(path.parent)
        }
    }

    @Test fun currentFeedbackReplacesOldErrorsAndRejectedLayoutIsUnchanged() {
        val initial=grouped()
        val drag=captureNodeDrag("owner",initial,GraphBounds(248f,272f,180f,66f))
        val outside=flow.evolve(initial,GraphPositionAction.Move("owner",LayoutPoint(-1000f,0f))).state
        val dropped=flow.evolve(outside,GraphPositionAction.FinishNode(drag)).state
        assertEquals("Zum Herausbewegen zuerst aus der Gruppe lösen.",graphFeedbackText(dropped,null,"saved"))
        val full=dropped.copy(groupBounds=dropped.groupBounds+("SERVICES" to GraphBounds(620f,0f,1f,1f)))
        val rejected=flow.evolve(full,GraphPositionAction.Assign("owner","SERVICES","full",full.assignmentContext())).state
        assertEquals(full.positions,rejected.positions)
        assertEquals(full.memberships,rejected.memberships)
        assertEquals("Kein freier Platz in dieser Gruppe. Layout bleibt unverändert.",graphFeedbackText(rejected,null,"saved"))
        val detaching=flow.evolve(rejected,GraphPositionAction.Detach("owner","d")).state
        val done=flow.evolve(detaching,GraphPositionAction.DetachWritten("owner","d")).state
        assertEquals("saved",graphFeedbackText(done,null,"saved"))
        val failed=initial.copy(assignmentProblem=AssignmentProblem.STORAGE_FAILURE)
        val moved=flow.evolve(failed,GraphPositionAction.Move("owner",LayoutPoint(1f,0f))).state
        val finished=flow.evolve(moved,GraphPositionAction.FinishNode(drag))
        assertEquals(1,finished.commands.size)
        assertEquals("saved",graphFeedbackText(finished.state,null,"saved"))
    }

    @Test fun reservedCreationLabelAndDuplicateNodeConfirmationKeepStableIdentity() {
        val choices=assignmentMenuChoices(listOf("custom" to "+ Neue Gruppe"),setOf("+ Neue Gruppe"))
        assertEquals("+ Neue Gruppe · custom",choices.single().label)
        val labels=assignmentMenuChoices(listOf("one" to "Same","two" to "Same")).associate { it.id to it.label }
        val initial=grouped()
        for(id in listOf("one","two")) {
            val context=initial.assignmentContext().copy(memberships=mapOf(id to LayoutMembership.Group("ROLES")))
            val request=GraphPositionAction.Assign(id,"SERVICES",id,context)
            assertEquals("Same · $id: Roles → Services",assignmentConfirmationText(request,
                mapOf("ROLES" to "Roles","SERVICES" to "Services"),labels.getValue(id)))
        }
    }
}
