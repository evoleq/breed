package org.evoleq.breed.lab.ui

import androidx.compose.runtime.mutableStateOf
import evoleq.toolkit.evolution.Evolution
import evoleq.toolkit.evolution.Flow
import evoleq.toolkit.graph.GraphDecision
import kotlin.test.*

class GraphTitleBoundaryRegressionTest {
    private val scope = "ui004-synthetic-process-v1"
    private val key = PreviewKey(scope, PreviewKind.Node, "review")

    @Test fun matchingMenuWithoutAdmissionCannotObserveIntermediateSourceOrLoseSessionEdit() {
        val revision = PreviewRevision(syntheticRows(), syntheticGeometry)
        val source = mutableStateOf(revision)
        val owner = mutableStateOf(observeTitleSource(TitleOwner(), source, revision, scope))
        owner.value = beginTitle(owner.value, key, true)
        owner.value = applyTitle(owner.value, owner.value.active!!, "Session edit", true, scope).owner
        val before = owner.value
        var synchronizations = 0
        var initializations = 0
        source.value = revision.copy(geometry = emptyMap())
        titleOpenCallback(owner, key, {
            synchronizations++
            owner.value = observeTitleSource(owner.value, source, source.value, scope)
        }, { false }, { true }) { initializations++ }
        source.value = revision
        assertEquals(0, synchronizations, "lost admission must reject before source observation")
        assertEquals(0, initializations)
        assertSame(before, owner.value)
        assertEquals(before.generation, owner.value.generation)
        assertSame(before.current, owner.value.current)
        assertEquals("Session edit", owner.value.publication.scene!!.nodes.first { it.id == "review" }.title)
        assertNull(owner.value.active)
    }

    @Test fun matchingUnavailableFieldPreservesAcceptedTitleWithoutSynchronization() = unavailableCallback(false)
    @Test fun matchingUnavailableApplyPreservesAcceptedTitleWithoutSynchronization() = unavailableCallback(true)
    private fun unavailableCallback(apply: Boolean) {
        val revision = PreviewRevision(syntheticRows(), syntheticGeometry)
        val source = mutableStateOf(revision)
        val owner = mutableStateOf(observeTitleSource(TitleOwner(), source, revision, scope))
        owner.value = beginTitle(owner.value, key, true)
        owner.value = applyTitle(owner.value, owner.value.active!!, "Session edit", true, scope).owner
        owner.value = beginTitle(owner.value, key, true)
        val token = owner.value.active!!
        val before = owner.value
        var buffer = "Correctable draft"
        var synchronizations = 0
        source.value = revision.copy(geometry = emptyMap())
        val sync = {
            synchronizations++
            owner.value = observeTitleSource(owner.value, source, source.value, scope)
        }
        if (apply) titleApplyCallback(owner, token, buffer, scope, sync, { false }, {}, {})
        else titleFieldCallback(owner, token, sync, { false }) { buffer = "unavailable input" }
        source.value = revision
        assertEquals(0, synchronizations, "lost admission must reject before observation")
        assertSame(before.base, owner.value.base)
        assertSame(before.current, owner.value.current)
        assertSame(before.publication, owner.value.publication)
        assertEquals(before.generation, owner.value.generation)
        assertEquals("Session edit", owner.value.publication.scene!!.nodes.first { it.id == "review" }.title)
        assertNull(owner.value.active)
        assertEquals("Correctable draft", buffer)
    }

    @Test fun applyObsoleteAndForeignTokensCannotCancelB() {
        val revision = PreviewRevision(syntheticRows(), syntheticGeometry)
        val owner = mutableStateOf(observeTitleSource(TitleOwner(), Any(), revision, scope))
        owner.value = beginTitle(owner.value, key, true)
        val a = owner.value.active!!
        owner.value = beginTitle(cancelTitle(owner.value), key, true)
        val before = owner.value
        for (token in listOf(a, before.active!!.copy(key = key.copy(graph = "foreign")))) {
            titleApplyCallback(owner, token, "bad", scope, { fail("stale sync") },
                { fail("stale admission") }, { fail("stale presentation") }, { fail("stale completion") })
            titleFieldCallback(owner, token, { fail("stale field sync") },
                { fail("stale field admission") }) { fail("stale buffer") }
            assertSame(before, owner.value)
        }
    }

    @Test fun admittedApplyKeepsInvalidInputCorrectableThenAccepts() {
        val revision = PreviewRevision(syntheticRows(), syntheticGeometry)
        val owner = mutableStateOf(observeTitleSource(TitleOwner(), Any(), revision, scope))
        owner.value = beginTitle(owner.value, key, true)
        val token = owner.value.active!!
        var synchronizations = 0
        titleApplyCallback(owner, token, " ", scope, { synchronizations++ }, { true }, {}) {
            assertEquals(TitleOutcome.InvalidTitle, it.outcome)
        }
        assertEquals(token, owner.value.active)
        titleFieldCallback(owner, token, { synchronizations++ }, { true }) {}
        titleApplyCallback(owner, token, "Accepted", scope, { synchronizations++ }, { true }, {}) {
            assertEquals(TitleOutcome.Accepted, it.outcome)
        }
        assertEquals(3, synchronizations)
        assertNull(owner.value.active)
    }

    @Test fun applyRevalidatesSourceAndAdmissionAfterSynchronization() {
        for (replace in listOf(false, true)) {
            val revision = PreviewRevision(syntheticRows(), syntheticGeometry)
            val source = mutableStateOf(revision)
            val owner = mutableStateOf(observeTitleSource(TitleOwner(), source, revision, scope))
            owner.value = beginTitle(owner.value, key, true)
            val token = owner.value.active!!
            var available = true
            var synchronizations = 0
            titleApplyCallback(owner, token, "Forbidden", scope, {
                synchronizations++
                if (replace) owner.value = observeTitleSource(owner.value, Any(), revision, scope)
                else available = false
            }, { available }, {}, { assertEquals(TitleOutcome.Unavailable, it.outcome) })
            assertEquals(1, synchronizations)
            assertNull(owner.value.active)
            assertSame(revision, owner.value.current)
        }
    }

    @Test fun obsoleteFieldCannotSynchronizeIntermediateSourceOrConsumeB() = obsoleteCallback(false)
    @Test fun obsoleteOpenCannotSynchronizeIntermediateSourceOrConsumeB() = obsoleteCallback(true)
    private fun obsoleteCallback(open: Boolean) {
        val revision = PreviewRevision(syntheticRows(), syntheticGeometry)
        val source = mutableStateOf(revision)
        val owner = mutableStateOf(observeTitleSource(TitleOwner(), source, revision, scope))
        owner.value = beginTitle(owner.value, key, true)
        val a = owner.value.active!!
        owner.value = beginTitle(cancelTitle(owner.value), key.copy(local="owner"), true)
        val b = owner.value.active!!
        var buffer = "B draft"
        var synchronizations = 0
        val sync = {
            synchronizations++
            owner.value = observeTitleSource(owner.value, source, source.value, scope)
        }
        val before = owner.value
        source.value = revision.copy(geometry=emptyMap()) // not collected, returns immediately after callback
        if (open) titleOpenCallback(owner,key,sync,{true},{false}) { buffer=it }
        else titleFieldCallback(owner,a,sync,{true}) { buffer="obsolete A" }
        source.value = revision
        assertEquals(0,synchronizations,"obsolete host callbacks cannot observe source")
        assertSame(before,owner.value)
        assertEquals(b,owner.value.active)
        assertEquals("B draft",buffer)
    }

    @Test fun currentCallbacksStillRevalidateAfterSynchronization() {
        val revision = PreviewRevision(syntheticRows(), syntheticGeometry)
        val source = mutableStateOf(revision)
        val owner = mutableStateOf(observeTitleSource(TitleOwner(),source,revision,scope))
        owner.value=beginTitle(owner.value,key,true)
        val token=owner.value.active!!
        val sync={ owner.value=observeTitleSource(owner.value,source,source.value,scope) }
        source.value=revision.copy(geometry=emptyMap())
        titleFieldCallback(owner,token,sync,{true}) { fail("revoked field") }
        val generation=owner.value.generation
        source.value=revision
        titleOpenCallback(owner,key,sync,{true},{owner.value.generation==generation}) { fail("revoked menu") }
        assertNull(owner.value.active)
    }

    @Test fun rejectedResetThenAcceptingReloadRecoversOnSameSourceIdentity() {
        var reject=false
        val revision=PreviewRevision(syntheticRows(),syntheticGeometry,{
            if(reject) GraphDecision.Rejected("local restoration denied") else GraphDecision.Accepted
        })
        val identity=Any()
        var titles=observeTitleSource(TitleOwner(),identity,revision,scope)
        titles=beginTitle(titles,key,true)
        titles=applyTitle(titles,titles.active!!,"Edited",true,scope).owner
        reject=true
        titles=resetTitles(titles,scope) // actual Reset stores this exact result
        reject=false
        assertSame(titles,observeTitleSource(titles,identity,revision,scope))
        val loaded=GraphLayout(scope,mapOf("review" to LayoutPoint(9f,10f)))
        var layout=GraphLayout(scope,mapOf("review" to LayoutPoint(1f,2f)))
        var drafts=ConnectionSession(listOf(ConnectionDraft("draft",ConnectionEndpoint.Node(scope,"owner"),ConnectionEndpoint.Node(scope,"review"))))
        var receipt=GraphReloadState(pending=7)
        val writes=0
        completeTitleReload(receipt,7,GraphReloadCompletion.Success(loaded),titles,scope) { terminal,restored,install ->
            receipt=terminal
            if(install!=null) { layout=install; titles=restored; drafts=graphConnectionFlow().evolve(drafts,ConnectionAction.Reset).state }
        }
        assertNull(receipt.pending)
        assertNull(receipt.problem,"successful restoration must recover from local Reset failure")
        assertEquals(loaded,layout)
        assertTrue(drafts.drafts.isEmpty())
        assertEquals("Reviewer",titles.publication.scene!!.nodes.first { it.id=="review" }.title)
        assertNull(titles.publication.failure)
        assertEquals(0,writes) // this transaction adapter has no storage capability
    }

    @Test fun genuinelyRejectedExternalSourceStillBlocksReload() {
        val revision=PreviewRevision(syntheticRows(),syntheticGeometry)
        val identity=Any()
        var titles=observeTitleSource(TitleOwner(),identity,revision,scope)
        titles=observeTitleSource(titles,identity,revision.copy(geometry=emptyMap()),scope)
        val rejected=titles
        val loaded=GraphLayout(scope,emptyMap())
        completeTitleReload(GraphReloadState(pending=7),7,GraphReloadCompletion.Success(loaded),titles,scope) { terminal,restored,install ->
            assertNull(terminal.pending)
            assertNotNull(terminal.problem)
            assertSame(rejected,restored)
            assertNull(install)
        }
    }

    @Test fun omittedInstallCannotAuthorizeInstallation() = commandAuthority(false)
    @Test fun transformedInstallLayoutIsTheOnlyInstalledLayout() = commandAuthority(true)
    private fun commandAuthority(emit: Boolean) {
        val titles=observeTitleSource(TitleOwner(),Any(),PreviewRevision(syntheticRows(),syntheticGeometry),scope)
        val raw=GraphLayout(scope,mapOf("review" to LayoutPoint(1f,2f)))
        val emitted=raw.copy(positions=mapOf("review" to LayoutPoint(8f,9f)))
        var decisions=0
        val flow=Flow<GraphReloadState,GraphReloadAction,GraphReloadCommand> {
            on<GraphReloadAction.Finished> { _,action ->
                decisions++
                Evolution(GraphReloadState(),if(emit && action.completion is GraphReloadCompletion.Success)
                    listOf(GraphReloadCommand.Install(action.id,emitted)) else emptyList())
            }
        }
        var installed: GraphLayout?=null
        completeTitleReload(GraphReloadState(pending=7),7,GraphReloadCompletion.Success(raw),titles,scope,flow) { _,_,layout -> installed=layout }
        assertEquals(1,decisions)
        assertEquals(if(emit) emitted else null,installed)
        for(completion in listOf(GraphReloadCompletion.Failure,GraphReloadCompletion.Cancelled)) {
            installed=null
            completeTitleReload(GraphReloadState(pending=8),8,completion,titles,scope,flow) { _,_,layout -> installed=layout }
            assertNull(installed)
        }
    }
}
