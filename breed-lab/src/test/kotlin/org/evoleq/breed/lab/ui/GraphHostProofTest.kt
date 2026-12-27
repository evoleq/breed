package org.evoleq.breed.lab.ui

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import androidx.compose.ui.geometry.Rect

class GraphHostProofTest {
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
            composition.setContent { proof.observe(ready && !fitting, context, selected.takeIf { details }) }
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
