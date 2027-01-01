package org.evoleq.breed.lab.ui

import kotlin.test.*

class GraphTitleEditTest {
    private val scope = "ui004-synthetic-process-v1"
    private val key = PreviewKey(scope, PreviewKind.Node, "review")
    private fun ready(): TitleOwner = observeTitleSource(TitleOwner(), Any(), PreviewRevision(syntheticRows(), syntheticGeometry), scope)
    private fun opened(): TitleOwner = beginTitle(ready(), key, true)

    @Test fun obsoleteMenuAndFieldCallbacksCannotOverwriteNewDraft() {
        val owner = androidx.compose.runtime.mutableStateOf(ready())
        var buffer = ""
        fun open(key: PreviewKey, menu: Boolean = true) = openTitleFromMenu(owner,key,true,menu) { buffer=it }
        open(key)
        val a = assertNotNull(owner.value.active)
        val staleOpen = { open(key, false) }
        val staleField = { updateTitleField(owner,a,true) { buffer="obsolete A" } }
        owner.value = cancelTitle(owner.value)
        val bKey = key.copy(local="owner")
        open(bKey)
        val b = assertNotNull(owner.value.active)
        updateTitleField(owner,b,true) { buffer="B draft" }
        staleOpen() // retained A menu is no longer current
        open(key) // even a matching current-menu predicate cannot replace an active token
        staleField()
        assertEquals(b,owner.value.active)
        assertEquals("B draft",buffer)
        val invalid = applyTitle(owner.value,b,"",true,scope)
        owner.value=invalid.owner
        assertEquals(TitleOutcome.InvalidTitle,invalid.outcome)
        updateTitleField(owner,b,true) { buffer="Corrected" }
        assertEquals("Corrected",buffer)
        owner.value=observeTitleSource(owner.value,Any(),owner.value.base!!,scope)
        updateTitleField(owner,b,true) { buffer="replacement stale" }
        assertEquals("Corrected",buffer)
        open(bKey)
        val revoked=assertNotNull(owner.value.active)
        updateTitleField(owner,revoked,false) { buffer="revoked" }
        assertNull(owner.value.active)
        assertEquals("Mission Owner",buffer)
    }

    @Test fun lostAdmissionConsumesEditingAuthority() {
        val owner = opened()
        val decision = applyTitle(owner, assertNotNull(owner.active), "Draft", false, scope)
        assertEquals(TitleOutcome.Unavailable, decision.outcome)
        assertNull(decision.owner.active, "revoked admission must cancel editing")
        assertSame(owner.current, decision.owner.current)
    }

    @Test fun renamePublishesOnlyTitleAndConsumesToken() {
        val before = opened()
        val token = assertNotNull(before.active)
        val result = applyTitle(before, token, "  Prüfer  ", true, scope)
        assertEquals(TitleOutcome.Accepted, result.outcome)
        assertEquals("Prüfer", result.owner.publication.scene!!.nodes.first { it.id == "review" }.title)
        assertEquals(before.current!!.geometry, result.owner.current!!.geometry)
        assertEquals(before.current!!.facts.map { it.id to it.refs }, result.owner.current!!.facts.map { it.id to it.refs })
        assertEquals(before.current!!.facts.filter { it.id != key.encoded() }, result.owner.current!!.facts.filter { it.id != key.encoded() })
        assertNull(result.owner.active)
        assertEquals(TitleOutcome.Stale, applyTitle(result.owner, token, "Again", true, scope).outcome)
    }

    @Test fun validationCountsCodePointsAndKeepsCorrectableBuffer() {
        val owner = opened()
        val token = assertNotNull(owner.active)
        for (text in listOf(" ", "x\ny", "x\ty", "x\u0000y", "x".repeat(121))) {
            val result = applyTitle(owner, token, text, true, scope)
            assertEquals(TitleOutcome.InvalidTitle, result.outcome)
            assertSame(owner, result.owner)
        }
        assertEquals(TitleOutcome.Accepted, applyTitle(owner, token, "😀".repeat(120), true, scope).outcome)
        assertEquals(TitleOutcome.Accepted, applyTitle(owner, token, "Mission Owner", true, scope).outcome)
        val noop = applyTitle(owner, token, " Reviewer ", true, scope)
        assertEquals(TitleOutcome.Unchanged, noop.outcome)
        assertSame(owner.publication, noop.owner.publication)
        assertNull(noop.owner.active)
    }

    @Test fun replacementCancelResetAndAdmissionRevokeOldCallbacks() {
        val owner = opened()
        val token = assertNotNull(owner.active)
        val replacement = observeTitleSource(owner, Any(), owner.current!!, scope)
        assertNull(replacement.active)
        assertEquals(TitleOutcome.Stale, applyTitle(replacement, token, "Wrong", true, scope).outcome)
        assertEquals(TitleOutcome.Stale, applyTitle(cancelTitle(owner), token, "Wrong", true, scope).outcome)
        assertEquals(TitleOutcome.Unavailable, applyTitle(owner, token, "Wrong", false, scope).outcome)
        val changed = applyTitle(owner, token, "Prüfer", true, scope).owner
        assertEquals("Reviewer", resetTitles(changed, scope).publication.scene!!.nodes.first { it.id == "review" }.title)
        assertNull(beginTitle(ready(), key, false).active)
        assertNull(beginTitle(ready(), key.copy(graph = "foreign"), true).active)
        val rejected = observeTitleSource(changed, Any(), changed.current!!.copy(geometry = emptyMap()), scope)
        assertNotNull(rejected.publication.failure)
        assertSame(changed.current, rejected.current)
        assertNull(beginTitle(rejected, key, true).active)
    }

    @Test fun sameEditorHandlesIrrigationWithoutChangingFixtureOrOtherPayloads() {
        val fixture = irrigationConnectionFixture()
        val before = beginTitle(observeTitleSource(TitleOwner(), Any(), fixture.revision, fixture.scope),
            PreviewKey(fixture.scope, PreviewKind.Node, "tank"), true)
        val result = applyTitle(before, assertNotNull(before.active), "Speicher", true, fixture.scope)
        assertEquals(TitleOutcome.Accepted, result.outcome)
        assertEquals("Speicher", result.owner.publication.scene!!.nodes.first { it.id == "tank" }.title)
        assertEquals("Wassertank", (projectPreview(fixture.revision.facts,fixture.revision.geometry) as PreviewCandidate.Accepted)
            .projection.nodes.first { it.id == "tank" }.title)
        assertSame(fixture.revision.geometry,result.owner.current!!.geometry)
        assertSame(fixture.revision.policy,result.owner.current!!.policy)
        assertEquals(fixture.revision.facts.drop(1),result.owner.current!!.facts.drop(1))
    }

    @Test fun publicationRejectionRetainsEditedSceneAndRecoveryRevokesDialog() {
        var reject = false
        val revision = PreviewRevision(syntheticRows(),syntheticGeometry, {
            if(reject) evoleq.toolkit.graph.GraphDecision.Rejected("denied") else evoleq.toolkit.graph.GraphDecision.Accepted
        })
        val identity = Any()
        val owner = beginTitle(observeTitleSource(TitleOwner(),identity,revision,scope),key,true)
        val token = assertNotNull(owner.active)
        reject = true
        val result = applyTitle(owner,token,"Prüfer",true,scope)
        assertEquals(TitleOutcome.PublicationRejected,result.outcome)
        assertSame(owner,result.owner)
        reject = false
        val recovered = observeTitleSource(owner,Any(),revision,scope)
        assertNull(recovered.active)
        assertEquals(TitleOutcome.Stale,applyTitle(recovered,token,"Late",true,scope).outcome)
    }

    @Test fun oldCallbackCannotAffectNewDialogAndWrongPayloadCannotPublish() {
        val first = opened()
        val old = assertNotNull(first.active)
        val second = beginTitle(cancelTitle(first),key,true)
        assertNotEquals(old,second.active)
        assertEquals(TitleOutcome.Stale,applyTitle(second,old,"Late",true,scope).outcome)
        val token = assertNotNull(second.active)
        val absent = second.copy(current=second.current!!.copy(facts=emptyList()))
        assertEquals(TitleOutcome.MissingTarget,applyTitle(absent,token,"No",true,scope).outcome)
        val wrong = second.copy(active=token.copy(key=key.copy(kind=PreviewKind.Edge)))
        assertEquals(TitleOutcome.MissingTarget,applyTitle(wrong,wrong.active!!,"No",true,scope).outcome)
    }
}
