package org.evoleq.breed.lab.ui

import java.nio.file.Files
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.io.IOException
import kotlinx.serialization.json.*
import kotlin.test.*

class GraphGroupTitleStorageTest {
    private val dir = Files.createTempDirectory("title-storage")
    private val path = dir.resolve("view.json")
    private val env = GroupTitleEnvironment("view", emptySet(), setOf("custom"))
    private val layout = GraphLayout("view", mapOf("n" to LayoutPoint(2f, 3f)),
        mapOf("n" to LayoutMembership.Group("custom")),
        mapOf("custom" to GraphBounds(0f,0f,300f,200f), "other" to GraphBounds(400f,0f,300f,200f)),
        mapOf("custom" to "Old", "other" to "Other"))
    private val state = GraphPositionState(layout.positions, layout.memberships, groupBounds=layout.groupBounds,
        groupTitles=layout.groupTitles, assignmentReady=true)
    private val intent = GroupTitleIntent(GroupTitleRequestId("r"),
        GroupTitleChange(GroupTitleTarget("view", "custom", "Old"), "New"), state.assignmentContext())
    private val store = JsonGraphLayoutStore(path, "view")
    private fun seed(): JsonObject {
        val root = Json.parseToJsonElement(encodeGraphLayout(layout)).jsonObject
        val extended = JsonObject(root + ("extension" to buildJsonObject { put("opaque", "keep"); put("count", 9) }))
        Files.writeString(path, extended.toString())
        return extended
    }
    private fun settled(i: GroupTitleIntent = intent) = store.renameGroupTitle(i,emptySet()) {
        if(it==GroupTitleWritePhase.MoveStarted) throw IOException("move may start")
    }
    private fun uncertain() = state.copy(pendingGroupTitle=PendingGroupTitle(intent, true))
    @Test fun titleOnlyPreservesEntireJsonAndFreshStore() {
        val before = seed()
        assertEquals(GroupTitleOutcome.Saved, store.renameGroupTitle(intent, emptySet()).outcome)
        val expected = JsonObject(before + ("groupTitles" to JsonObject(before.getValue("groupTitles").jsonObject + ("custom" to JsonPrimitive("New")))))
        assertEquals(expected, Json.parseToJsonElement(Files.readString(path)))
        assertEquals(layout.copy(groupTitles=layout.groupTitles+("custom" to "New")),
            assertIs<LayoutRead.Loaded>(JsonGraphLayoutStore(path,"view").read()).layout)
    }
    @Test fun rejectedDocumentsAndDefinitionsNeverReplace() {
        val valid = seed().toString()
        val documents = listOf(valid.replace("\"Old\"", "\"Third\""), valid.replace("\"view\"", "\"foreign\""),
            valid.replace("\"schemaVersion\":4", "\"schemaVersion\":3"), "{broken",
            encodeGraphLayout(layout.copy(groupTitles=mapOf("other" to "Other"))),
            // Deliberately corrupt document: valid fixtures elsewhere have every custom frame.
            encodeGraphLayout(layout.copy(groupBounds=layout.groupBounds - "custom")))
        for (text in documents) {
            Files.writeString(path,text)
            assertEquals(GroupTitleOutcome.DefiniteFailure, store.renameGroupTitle(intent,emptySet()).outcome)
            assertEquals(text, Files.readString(path))
        }
        Files.delete(path)
        assertEquals(GroupTitleOutcome.DefiniteFailure, store.renameGroupTitle(intent,emptySet()).outcome)
        assertFalse(Files.exists(path))
        seed()
        assertEquals(GroupTitleOutcome.DefiniteFailure,store.renameGroupTitle(intent,setOf("custom")).outcome)
        assertEquals(GroupTitleOutcome.DefiniteFailure,store.renameGroupTitle(intent.copy(change=intent.change.copy(title="bad\n")),emptySet()).outcome)
    }
    @Test fun lockRefusalAndPreMoveFailureAreDefiniteAndLeaveNoTemp() {
        val before=seed().toString()
        FileChannel.open(dir.resolve("view.json.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE).use { channel ->
            channel.lock().use { assertEquals(GroupTitleOutcome.DefiniteFailure,store.renameGroupTitle(intent,emptySet()).outcome) }
        }
        assertEquals(GroupTitleOutcome.DefiniteFailure,store.renameGroupTitle(intent,emptySet()) {
            if(it==GroupTitleWritePhase.BeforeMove) throw IOException("before")
        }.outcome)
        assertEquals(before,Files.readString(path))
        Files.list(dir).use { files -> assertFalse(files.anyMatch { it.toString().endsWith(".tmp") }) }
    }
    @Test fun actualMoveUncertaintyRequiresExplicitFreshReadAndCorrelatedInstall() {
        seed()
        val written=store.renameGroupTitle(intent,emptySet()) { if(it==GroupTitleWritePhase.AfterMove) throw IOException("ack") }
        assertEquals(GroupTitleOutcome.Uncertain,written.outcome)
        val pending=state.copy(pendingGroupTitle=PendingGroupTitle(intent))
        val uncertain=graphPositionFlow(env).evolve(pending,written.receipt()).state
        assertEquals(uncertain(),uncertain)
        assertEquals("Old",uncertain.groupTitles["custom"])
        assertEquals(uncertain,graphPositionFlow(env).evolve(uncertain,GraphPositionAction.Install(emptyMap())).state)
        val fresh=store.readGroupTitleRecovery(written)
        val recovered=recoverGroupTitle(uncertain,fresh,env)
        assertEquals(GroupTitleObservation.RequestedTitle,recovered.observation)
        assertNull(recovered.state.pendingGroupTitle)
        assertEquals("New",recovered.state.groupTitles["custom"])
        assertTrue(intent.requestId in recovered.state.completedGroupTitleRequests)
        assertEquals(layout.positions,recovered.state.positions)
    }
    @Test fun cancellationPreservesControlFlowAndCorrelatedPhase() {
        for (phase in listOf(GroupTitleWritePhase.BeforeMove,GroupTitleWritePhase.AfterMove)) {
            seed()
            val cancelled=assertFailsWith<GroupTitleWriteCancelled> {
                store.renameGroupTitle(intent,emptySet()) { if(it==phase) throw kotlinx.coroutines.CancellationException("cancel") }
            }
            assertIs<kotlinx.coroutines.CancellationException>(cancelled.cause)
            assertEquals(if(phase==GroupTitleWritePhase.BeforeMove) GroupTitleOutcome.DefiniteFailure else GroupTitleOutcome.Uncertain,
                cancelled.result.outcome)
            assertEquals(if(phase==GroupTitleWritePhase.BeforeMove) "Old" else "New",
                assertIs<LayoutRead.Loaded>(store.read()).layout.groupTitles["custom"])
            Files.list(dir).use { files -> assertFalse(files.anyMatch { it.toString().endsWith(".tmp") }) }
        }
    }
    @Test fun recoveryReadRefusesBusyLockAndDefiniteResults() {
        seed()
        val settlement=settled()
        FileChannel.open(dir.resolve("view.json.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE).use { channel ->
            channel.lock().use { assertIs<LayoutRead.Failed>(store.readGroupTitleRecovery(settlement).read) }
        }
        assertIs<LayoutRead.Failed>(store.readGroupTitleRecovery(settlement.copy(outcome=GroupTitleOutcome.DefiniteFailure)).read)
        assertIs<LayoutRead.Failed>(store.readGroupTitleRecovery(settlement.copy(outcome=GroupTitleOutcome.Saved)).read)
    }
    @Test fun explicitRecoveryDistinguishesOldConflictAndRetainsUncertaintyOnBadReads() {
        seed()
        val settlement=settled()
        assertEquals(GroupTitleOutcome.Uncertain,settlement.outcome)
        val old=recoverGroupTitle(uncertain(),store.readGroupTitleRecovery(settlement),env)
        assertEquals(GroupTitleObservation.OldTitle,old.observation)
        assertNull(old.state.pendingGroupTitle)
        Files.writeString(path,encodeGraphLayout(layout.copy(groupTitles=layout.groupTitles+("custom" to "Third"))))
        val conflict=recoverGroupTitle(uncertain(),store.readGroupTitleRecovery(settlement),env)
        assertEquals(GroupTitleObservation.Conflict,conflict.observation)
        assertEquals(uncertain(),conflict.state)
        assertEquals(uncertain(),graphPositionFlow(env).evolve(uncertain(),GraphPositionAction.Move("n",LayoutPoint(1f,1f))).state)
        val reads=listOf(LayoutRead.Missing,LayoutRead.Failed("read"),LayoutRead.Loaded(layout.copy(positions=emptyMap())),
            LayoutRead.Loaded(layout.copy(viewId="foreign")))
        for(read in reads) assertEquals(uncertain(),recoverGroupTitle(uncertain(),GroupTitleFreshRead(intent,read),env).state)
        seed()
        val stale=store.readGroupTitleRecovery(settlement.copy(intent=intent.copy(requestId=GroupTitleRequestId("stale"))))
        assertEquals(uncertain(),recoverGroupTitle(uncertain(),stale,env).state)
        assertEquals(state,recoverGroupTitle(state,store.readGroupTitleRecovery(settlement),env).state)
        Files.writeString(path,"{bad")
        assertIs<LayoutRead.Failed>(store.readGroupTitleRecovery(settlement).read)
    }
    @Test fun acceptedOldAndRequestedRecoveryRetiresHostReloadPrompt() {
        for (requested in listOf(false, true)) {
            seed()
            val result = store.renameGroupTitle(intent, emptySet()) {
                if (it == (if (requested) GroupTitleWritePhase.AfterMove else GroupTitleWritePhase.MoveStarted))
                    throw IOException("uncertain")
            }
            val fresh = store.readGroupTitleRecovery(result)
            var installed = uncertain()
            var storage = "Speicherstatus unklar · explizit Reload verwenden"
            var rename: String? = storage
            val scope = "ui004-synthetic-process-v1"
            val titles = observeTitleSource(TitleOwner(), Any(), PreviewRevision(syntheticRows(), syntheticGeometry), scope)
            completeTitleReload(GraphReloadState(pending = 7), 7,
                GraphReloadCompletion.Success(assertIs<LayoutRead.Loaded>(fresh.read).layout), titles, scope) { _, _, layout ->
                val positions = layout?.let { prepareGroupTitleHostRecovery(installed, fresh, it, env) }
                if (positions != null) {
                    installed = positions
                    publishInstalledLayoutFeedback { s, r -> storage = s; rename = r }
                }
            }
            assertNull(installed.pendingGroupTitle)
            assertFalse(installed.groupTitleBusy())
            assertEquals(if (requested) "New" else "Old", installed.groupTitles["custom"])
            assertEquals("Layout abgeglichen", hostGraphFeedback(installed, null, storage, rename))
        }
    }

    @Test fun unsuccessfulReloadsKeepUncertaintyAndFeedback() {
        seed()
        val fresh = store.readGroupTitleRecovery(settled())
        val loaded = assertIs<LayoutRead.Loaded>(fresh.read).layout
        val scope = "ui004-synthetic-process-v1"
        val titles = observeTitleSource(TitleOwner(), Any(), PreviewRevision(syntheticRows(), syntheticGeometry), scope)
        for (mode in listOf("failed", "cancelled", "stale", "omitted", "invalid")) {
            val before = uncertain()
            var installed = before
            val message = "Speicherstatus unklar · explizit Reload verwenden"
            var storage = message
            var rename: String? = message
            var publications = 0
            val completion = when (mode) {
                "failed" -> GraphReloadCompletion.Failure
                "cancelled" -> GraphReloadCompletion.Cancelled
                "invalid" -> GraphReloadCompletion.Success(loaded.copy(positions = emptyMap()))
                else -> GraphReloadCompletion.Success(loaded)
            }
            val flow = if (mode == "omitted")
                evoleq.toolkit.evolution.Flow<GraphReloadState, GraphReloadAction, GraphReloadCommand> {
                    on<GraphReloadAction.Finished> { _, _ ->
                        evoleq.toolkit.evolution.Evolution(GraphReloadState(), emptyList())
                    }
                } else graphReloadFlow()
            completeTitleReload(GraphReloadState(pending = 7), if (mode == "stale") 8 else 7,
                completion, titles, scope, flow) { _, _, layout ->
                val positions = layout?.let { prepareGroupTitleHostRecovery(installed, fresh, it, env) }
                if (positions != null) {
                    installed = positions
                    publishInstalledLayoutFeedback { s, r -> storage = s; rename = r; publications++ }
                }
            }
            assertSame(before, installed, mode)
            assertTrue(installed.groupTitleBusy(), mode)
            assertEquals(0, publications, mode)
            assertEquals(message, storage, mode)
            assertEquals(message, rename, mode)
            assertEquals(message, hostGraphFeedback(installed, null, storage, rename), mode)
        }
    }

    @Test fun ordinaryAcceptedReloadPublishesReconciledFeedback() {
        val scope = "ui004-synthetic-process-v1"
        val titles = observeTitleSource(TitleOwner(), Any(), PreviewRevision(syntheticRows(), syntheticGeometry), scope)
        var installed = state
        var storage = "Speicherstatus unklar · explizit Reload verwenden"
        var rename: String? = storage
        completeTitleReload(GraphReloadState(pending = 9), 9, GraphReloadCompletion.Success(layout), titles, scope) { _, _, emitted ->
            val positions = emitted?.let { installGraphPositionLayout(installed,
                GraphPositionAction.Install(it.positions, it.memberships, it.groupBounds, it.groupTitles)) }
            if (positions != null) {
                installed = positions
                publishInstalledLayoutFeedback { s, r -> storage = s; rename = r }
            }
        }
        assertFalse(installed.groupTitleBusy())
        assertNull(rename)
        assertEquals("Layout abgeglichen", hostGraphFeedback(installed, null, storage, rename))
    }

    @Test fun manualRouteAWithoutConnectionsHasRecoveryForAdmittedRename() {
        val scenario = AssignmentScenario(AssignmentRoute.A, AssignmentCase.CREATE)
        assertTrue(scenario.createsGroup)
        assertFalse(connectionInputEnabled(null))
        val base = assignmentFixture(scenario.case)
        val oldTitle = nextGroupName(base.groupTitles.values)
        val created = base.copy(
            positions = base.positions + ("owner" to LayoutPoint(24f, 461f)),
            memberships = base.memberships + ("owner" to LayoutMembership.Group("custom")),
            groupBounds = base.groupBounds + ("custom" to GraphBounds(0f, 409f, 228f, 142f)),
            groupTitles = mapOf("custom" to oldTitle))
        verifyAssignment(created, scenario)
        val before = GraphPositionState(created.positions, created.memberships,
            groupBounds = created.groupBounds, groupTitles = created.groupTitles, assignmentReady = true)
        val environment = GroupTitleEnvironment(created.viewId, setOf("ROLES", "SERVICES", "RESOURCES"), setOf("custom"))
        val flow = graphPositionFlow(environment)
        val accepted = flow.evolve(before, GraphPositionAction.RenameGroup(GroupTitleRequestId("manual"),
            GroupTitleTarget(created.viewId, "custom", oldTitle), "New", before.assignmentContext()))
        val command = assertIs<GraphPositionCommand.PersistGroupTitle>(accepted.commands.single())
        val manualStore = JsonGraphLayoutStore(dir.resolve("manual.json"), created.viewId)
        Files.writeString(dir.resolve("manual.json"), encodeGraphLayout(created))
        val result = manualStore.renameGroupTitle(command.intent, environment.declaredIds) {
            if (it == GroupTitleWritePhase.AfterMove) throw IOException("lost acknowledgement")
        }
        val blocked = flow.evolve(accepted.state, result.receipt()).state
        assertTrue(blocked.pendingGroupTitle!!.uncertain)
        assertEquals(oldTitle, blocked.groupTitles["custom"])
        assertTrue(hostReloadVisible(connectionInputEnabled(null), titleEnabled = true),
            "Admitted manual rename requires a visible recovery control without connection presentation")
        val request = graphReloadFlow().evolve(GraphReloadState(), GraphReloadAction.Request(41, GraphReloadAdmission.Ready))
        assertIs<GraphReloadCommand.Read>(request.commands.single())
        val fresh = manualStore.readGroupTitleRecovery(result)
        val titles = observeTitleSource(TitleOwner(), Any(), PreviewRevision(syntheticRows(), syntheticGeometry), created.viewId)
        var installed = blocked
        completeTitleReload(request.state, 41,
            GraphReloadCompletion.Success(assertIs<LayoutRead.Loaded>(fresh.read).layout), titles, created.viewId) { _, _, layout ->
            layout?.let { prepareGroupTitleHostRecovery(installed, fresh, it, environment) }?.let { installed = it }
        }
        assertNull(installed.pendingGroupTitle)
        assertEquals("New", installed.groupTitles["custom"])
        assertEquals(before.positions, installed.positions)
        assertEquals(before.memberships, installed.memberships)
    }

    @Test fun reloadProjectionPreservesConnectionModesAndUngatedHost() {
        assertFalse(hostReloadVisible(connectionInputEnabled(null), titleEnabled = false))
        assertTrue(hostReloadVisible(connectionInputEnabled(null), titleEnabled = true))
        for (mode in ConnectionShowcaseMode.entries) {
            assertTrue(connectionInputEnabled(mode))
            for (titles in listOf(false, true))
                assertTrue(hostReloadVisible(connectionInputEnabled(mode), titles))
        }
    }

}
