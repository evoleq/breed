package org.evoleq.breed.lab.ui

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import androidx.compose.ui.geometry.Rect

class GraphHostProofTest {
    @Test fun ordinaryRouteAReloadReadsLegitimateSaveWithoutConnectionMode() {
        val directory = Files.createTempDirectory("breed-ui004-host-")
        val path = directory.resolve("layout.json")
        val fixture = assignmentFixture()
        val original = encodeGraphLayout(fixture)
        try {
            Files.writeString(path, original)
            val proof = GraphHostProof(path, original, AssignmentScenario(AssignmentRoute.A), manual = true,
                connectionMode = null)
            val store = JsonGraphLayoutStore(path, fixture.viewId)
            val saved = LayoutPoint(225f, 400f)
            assertEquals(LayoutWrite.Saved, store.saveNode("owner", saved))
            assertTrue(Files.readString(path) != original)
            assertTrue(Files.exists(path.resolveSibling("layout.json.lock")))
            assertEquals(LayoutRead.Loaded(fixture.copy(positions = fixture.positions + ("owner" to saved))),
                readOrdinaryHostReload(proof, store))
        } finally {
            Files.deleteIfExists(path)
            Files.deleteIfExists(path.resolveSibling("layout.json.lock"))
            Files.delete(directory)
        }
    }

    @Test fun ordinaryReloadBoundaryRetainsProtectedFixtureAndLockPolicy() {
        val directory = Files.createTempDirectory("breed-ui004-host-")
        val path = directory.resolve("layout.json")
        val lock = path.resolveSibling("layout.json.lock")
        val fixture = assignmentFixture()
        val original = encodeGraphLayout(fixture)
        val store = JsonGraphLayoutStore(path, fixture.viewId)
        try {
            for (mode in listOf(ConnectionShowcaseMode.UNATTENDED, ConnectionShowcaseMode.GUIDED)) {
                Files.writeString(path, original)
                val proof = GraphHostProof(path, original, connectionMode = mode)
                assertEquals(LayoutRead.Loaded(fixture), readOrdinaryHostReload(proof, store))
                Files.writeString(lock, "")
                assertFailsWith<IllegalStateException> { readOrdinaryHostReload(proof, store) }
                Files.delete(lock)
                Files.writeString(path, encodeGraphLayout(fixture.copy(
                    positions = fixture.positions + ("owner" to LayoutPoint(225f, 400f)))))
                assertFailsWith<IllegalStateException> { readOrdinaryHostReload(proof, store) }
            }
        } finally {
            Files.deleteIfExists(lock)
            Files.deleteIfExists(path)
            Files.delete(directory)
        }
    }

    @Test fun ordinaryReloadBoundaryAllowsManualConnectionSaveAndNullProof() {
        val directory = Files.createTempDirectory("breed-ui004-host-")
        val path = directory.resolve("layout.json")
        val fixture = irrigationConnectionFixture()
        val original = encodeGraphLayout(fixture.layout)
        val store = JsonGraphLayoutStore(path, fixture.scope)
        try {
            Files.writeString(path, original)
            val proof = GraphHostProof(path, original, connectionMode = ConnectionShowcaseMode.MANUAL)
            val saved = LayoutPoint(225f, 400f)
            assertEquals(LayoutWrite.Saved, store.saveNode("tank", saved))
            val expected = LayoutRead.Loaded(fixture.layout.copy(
                positions = fixture.layout.positions + ("tank" to saved)))
            assertEquals(expected, readOrdinaryHostReload(proof, store))
            assertEquals(expected, readOrdinaryHostReload(null, store))
            proof.recordConnectionState(ConnectionSession(), 0)
            val active = ConnectionSession(gesture = ConnectionGesture(1,
                ConnectionEndpoint.Node(fixture.scope, "tank"), saved, saved))
            proof.recordConnectionState(active, 0)
            assertFailsWith<IllegalStateException> { proof.recordConnectionState(ConnectionSession(), 1) }
            assertFailsWith<IllegalStateException> { readOrdinaryHostReload(proof, store) }
        } finally {
            Files.deleteIfExists(path.resolveSibling("layout.json.lock"))
            Files.deleteIfExists(path)
            Files.delete(directory)
        }
    }

    @Test fun manualConnectionsAllowPriorSavePersistentLockAndNextGesture() {
        val directory = Files.createTempDirectory("breed-ui004-host-")
        val path = directory.resolve("layout.json")
        val fixture = irrigationConnectionFixture()
        val original = encodeGraphLayout(fixture.layout)
        try {
            Files.writeString(path, original)
            val saved = LayoutPoint(225f, 400f)
            assertEquals(LayoutWrite.Saved, JsonGraphLayoutStore(path, fixture.scope).saveNode("tank", saved))
            assertTrue(Files.exists(path.resolveSibling("layout.json.lock")))
            assertTrue(Files.readString(path) != original)
            val proof = GraphHostProof(path, original, connectionMode = ConnectionShowcaseMode.MANUAL)
            proof.recordConnectionState(ConnectionSession(), 1)
            proof.verifyConnectionFixture()
            val source = ConnectionEndpoint.Node(fixture.scope, "tank")
            val target = ConnectionEndpoint.Group(fixture.scope, "PLANTS")
            val flow = graphConnectionFlow()
            val scene = connectionFixtureHitScene(fixture)
            val begun = flow.evolve(ConnectionSession(), ConnectionAction.Begin(1, source,
                saved, scene, fixture.scope, true)).state
            proof.recordConnectionState(begun, 1)
            val accepted = flow.evolve(begun, ConnectionAction.Release(1, "draft-1",
                LayoutPoint(600f, 55f), scene, fixture.scope, true, 1f)).state
            assertEquals(listOf(ConnectionDraft("draft-1", source, target)), accepted.drafts)
            proof.recordConnectionState(accepted, 1)
            proof.verifyConnectionFixture()
            // A valid unrelated save between gestures establishes a new command baseline.
            assertEquals(LayoutWrite.Saved, JsonGraphLayoutStore(path, fixture.scope).saveNode("tank", saved))
            proof.recordConnectionState(accepted, 2)
            val next = flow.evolve(accepted, ConnectionAction.Begin(2, source,
                saved, scene, fixture.scope, true)).state
            proof.recordConnectionState(next, 2)
            val cancelled = flow.evolve(next, ConnectionAction.Cancel(2)).state
            assertEquals(accepted, cancelled)
            proof.recordConnectionState(cancelled, 2) // Escape, then Reset/close.
            proof.recordConnectionState(flow.evolve(cancelled, ConnectionAction.Reset).state, 2)
            proof.verifyConnectionFixture()
            val loaded = JsonGraphLayoutStore(path, fixture.scope).read() as LayoutRead.Loaded
            assertEquals(saved, loaded.layout.positions["tank"])
        } finally {
            Files.deleteIfExists(path)
            Files.deleteIfExists(path.resolveSibling("layout.json.lock"))
            Files.delete(directory)
        }
    }

    @Test fun connectionWriteIsRejectedAtReleaseAndSameFrameCloseWithoutComposition() {
        val source = ConnectionEndpoint.Node("test", "source")
        val active = ConnectionSession(gesture = ConnectionGesture(1, source,
            LayoutPoint(0f, 0f), LayoutPoint(10f, 10f)))
        for (next in listOf(active, ConnectionSession())) {
            val proof = GraphHostProof(Path.of("unused-layout.json"), "unused",
                connectionMode = ConnectionShowcaseMode.MANUAL)
            proof.recordConnectionState(ConnectionSession(), 3)
            proof.recordConnectionState(active, 3)
            assertFailsWith<IllegalStateException> { proof.recordConnectionState(next, 4) }
            assertFailsWith<IllegalStateException> { proof.verifyConnectionFixture() }
        }
    }

    @Test fun automatedConnectionProofStillRejectsChangedFixtureAndLock() {
        val directory = Files.createTempDirectory("breed-ui004-host-")
        val path = directory.resolve("layout.json")
        val lock = path.resolveSibling("layout.json.lock")
        try {
            for (mode in listOf(ConnectionShowcaseMode.UNATTENDED, ConnectionShowcaseMode.GUIDED)) {
                Files.writeString(path, "original")
                val proof = GraphHostProof(path, "original", connectionMode = mode)
                proof.verifyConnectionFixture()
                Files.writeString(lock, "")
                assertFailsWith<IllegalStateException> { proof.verifyConnectionFixture() }
                Files.delete(lock)
                Files.writeString(path, "changed")
                assertFailsWith<IllegalStateException> { proof.verifyConnectionFixture() }
            }
        } finally {
            Files.deleteIfExists(lock)
            Files.deleteIfExists(path)
            Files.delete(directory)
        }
    }

    @Test fun onlyMeasuredGeometryMatchingTheCurrentTransformCanSupplyTheClick() {
        val viewport = Rect(0f, 200f, 1200f, 900f)
        val beforeFit = Rect(552f, 318f, 732f, 384f)
        val afterFit = Rect(652.5f, 332.7f, 876.7f, 414.9f)
        val current = GraphHostObservation(ready = true,
            bounds = mapOf("viewport" to viewport, "node:owner" to beforeFit),
            expectedOwnerBounds = Rect(652.5f, 132.7f, 876.7f, 214.9f))
        assertNull(currentMeasuredOwnerBounds(current))
        assertEquals(afterFit, currentMeasuredOwnerBounds(current.copy(
            bounds = current.bounds + ("node:owner" to afterFit))))
        assertNull(currentMeasuredOwnerBounds(current.copy(ready = false)))
        assertNull(currentMeasuredOwnerBounds(current.copy(bounds = emptyMap())))
    }

    /** No window or IO: successive state changes must reach the actual proof publisher. */
    @Test fun compositionPublishesReadinessContextDetailsAndFocusChanges() = runBlocking {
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
        val proof = GraphHostProof(Path.of("unused-layout.json"), "unused")
        var ready by mutableStateOf(false)
        var fitting by mutableStateOf(true)
        var context by mutableStateOf<String?>(null)
        var selected by mutableStateOf<String?>("owner")
        var details by mutableStateOf(false)
        suspend fun awaitObservation(expected: GraphHostObservation) = withTimeout(5_000) {
            while (proof.observation != expected) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                clock.sendFrame(System.nanoTime())
                yield()
            }
        }
        try {
            composition.setContent { proof.observe(GraphEditorObservation(ready = ready && !fitting, contextNode = context, detailNode = selected.takeIf { details })) }
            ready = true
            awaitObservation(GraphHostObservation())
            fitting = false
            awaitObservation(GraphHostObservation(ready = true))
            context = "owner"
            awaitObservation(GraphHostObservation(ready = true, contextNode = "owner"))
            context = null
            details = true
            proof.graphHasFocus = true
            awaitObservation(GraphHostObservation(ready = true, detailNode = "owner", graphHasFocus = true))
            selected = "reviewer"
            awaitObservation(GraphHostObservation(ready = true, detailNode = "reviewer", graphHasFocus = true))
            details = false
            proof.graphHasFocus = false
            awaitObservation(GraphHostObservation(ready = true))
        } finally {
            composition.dispose()
            recomposer.cancel()
            runner.cancelAndJoin()
        }
    }

    @Test fun missingOrUnisolatedPathIsRejectedBeforeMount() {
        assertFailsWith<IllegalArgumentException> { graphHostProofPath(null, null) }
        assertFailsWith<IllegalArgumentException> { graphHostProofPath("/home/user", "/home/user/layout.json") }
    }

    @Test fun onlyAnEmptyExplicitTemporaryDirectoryIsAccepted() {
        val directory = Files.createTempDirectory("breed-ui004-host-")
        val layout = directory.resolve("layout.json")
        try {
            assertEquals(layout.toAbsolutePath().normalize(), graphHostProofPath(directory.toString(), layout.toString()))
            assertFailsWith<IllegalArgumentException> {
                graphHostProofPath(directory.toString(), directory.resolve("other.json").toString())
            }
            Files.writeString(layout, "existing material must never be overwritten")
            assertFailsWith<IllegalArgumentException> {
                graphHostProofPath(directory.toString(), layout.toString())
            }
        } finally {
            Files.deleteIfExists(layout)
            Files.delete(directory)
        }
    }
}
