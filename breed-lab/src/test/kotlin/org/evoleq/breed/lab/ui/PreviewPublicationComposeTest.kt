package org.evoleq.breed.lab.ui

import androidx.compose.runtime.*
import evoleq.toolkit.graph.GraphDecision
import evoleq.toolkit.types.Option
import kotlinx.coroutines.*
import kotlin.test.*

/** Exercises the same observable Compose boundary used by graphDesignPreview. No window or IO. */
class PreviewPublicationComposeTest {
    @Test fun synchronousObservationMustRecoverWhenSourceReturnsBeforeCollectorRuns() = runBlocking {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + clock)
        val runner = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertTopDown(index: Int, instance: Unit) = Unit
            override fun insertBottomUp(index: Int, instance: Unit) = Unit
            override fun remove(index: Int, count: Int) = Unit
            override fun move(from: Int, to: Int, count: Int) = Unit
            override fun onClear() = Unit
        }, recomposer)
        val scope = "ui004-synthetic-process-v1"
        val a = PreviewRevision(syntheticRows(), syntheticGeometry)
        var source: MutableState<PreviewRevision> = mutableStateOf(a)
        val binding = mutableStateOf<State<PreviewRevision>>(source, referentialEqualityPolicy())
        lateinit var owner: MutableState<TitleOwner>
        val admitted = mutableStateOf(true)
        suspend fun pump() {
            repeat(30) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                clock.sendFrame(System.nanoTime())
                yield()
            }
        }
        try {
            composition.setContent {
                owner = rememberTitleOwner(binding.value, scope)
                maintainTitleAdmission(owner, admitted.value)
            }
            pump()
            assertEquals(a, owner.value.current)
            for (b in listOf(a.copy(geometry = emptyMap()), a.copy(facts = a.facts.map { row ->
                val node = (row.value as? Option.Some<PreviewContent>)?.value as? PreviewContent.Node
                if (node != null) row.copy(value = Option.Some<PreviewContent>(node.copy(title = "Intermediate"))) else row
            }))) {
                // Same synchronous observation as Apply, without allowing the collector to run.
                source.value = b
                owner.value = observeTitleSource(owner.value, source, source.value, scope)
                source.value = a
                pump()
                assertEquals(a, owner.value.observed, "collector must reconcile with synchronous observation")
                assertEquals(a, owner.value.current)
                assertNull(owner.value.publication.failure)
            }
            val previousGeneration = owner.value.generation
            source = mutableStateOf(a)
            binding.value = source
            pump()
            assertSame(source, owner.value.sourceIdentity)
            assertTrue(owner.value.generation > previousGeneration)
            val key = PreviewKey(scope, PreviewKind.Node, "review")
            owner.value = beginTitle(owner.value,key,true)
            admitted.value = false
            pump()
            assertNull(owner.value.active, "lost admission cancels without Apply")
            admitted.value = true
            pump()
            owner.value = beginTitle(owner.value,key,true)
            assertNotNull(owner.value.active)
            composition.dispose()
            assertNull(owner.value.active, "disposal revokes retained callbacks")
        } finally {
            composition.dispose()
            recomposer.cancel()
            runner.cancelAndJoin()
        }
    }

    @Test fun successiveRevisionsRetainRecoverAndDoNotProjectOnInteractionRecomposition() = runBlocking {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + clock)
        val runner = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertTopDown(index: Int, instance: Unit) = Unit
            override fun insertBottomUp(index: Int, instance: Unit) = Unit
            override fun remove(index: Int, count: Int) = Unit
            override fun move(from: Int, to: Int, count: Int) = Unit
            override fun onClear() = Unit
        }, recomposer)
        var projections = 0
        val policy: evoleq.toolkit.graph.SnapshotPolicy<String> = {
            projections++
            GraphDecision.Accepted
        }
        val source = mutableStateOf(PreviewRevision(syntheticRows(), emptyMap(), policy))
        val interaction = mutableStateOf(0)
        var observed = PreviewPublication()
        var observedInteraction = -1
        suspend fun awaitObservation(predicate: () -> Boolean) = withTimeout(5_000) {
            while (!predicate()) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                clock.sendFrame(System.nanoTime())
                yield()
            }
        }
        try {
            composition.setContent {
                val publication = rememberPreviewPublication(source).value
                val tick = interaction.value
                SideEffect { observed = publication; observedInteraction = tick }
            }
            awaitObservation { observed.failure != null }
            assertNull(observed.scene)
            source.value = PreviewRevision(syntheticRows(), syntheticGeometry, policy)
            awaitObservation { observed.scene != null }
            val good = observed.scene
            val beforeDrag = projections
            interaction.value++
            awaitObservation { observedInteraction == 1 }
            assertEquals(beforeDrag, projections)
            source.value = source.value.copy(geometry = emptyMap())
            awaitObservation { observed.failure != null }
            assertSame(good, observed.scene)
            source.value = PreviewRevision(syntheticRows().map { row ->
                if (row.id == previewId(PreviewKind.Label, "rules"))
                    row.copy(value = Option.Some<PreviewContent>(PreviewContent.Label("Recovered"))) else row
            }, syntheticGeometry, policy)
            awaitObservation { observed.scene?.edges?.any { it.label == "Recovered" } == true }
            assertNull(observed.failure)
        } finally {
            composition.dispose()
            recomposer.cancel()
            runner.cancelAndJoin()
        }
    }
}
