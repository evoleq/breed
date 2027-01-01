package org.evoleq.breed.lab.ui

import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.concurrent.Executors
import kotlin.test.*

class GraphLayoutStoreTest {
    private val directory = Files.createTempDirectory("breed-layout-test")
    private val path = directory.resolve("layouts/view.json")
    private val store = JsonGraphLayoutStore(path, "mission-004")
    private fun loaded(): GraphLayout = assertIs<LayoutRead.Loaded>(store.read()).layout

    @Test fun droppedNodeSurvivesFreshStoreAndKeepsStableIdentity() {
        assertEquals(LayoutRead.Missing, store.read())
        assertEquals(LayoutWrite.Saved, store.saveNode("review/é", LayoutPoint(-31.25f, 90.5f)))
        val reopened = JsonGraphLayoutStore(path, "mission-004")
        assertEquals(mapOf("review/é" to LayoutPoint(-31.25f, 90.5f)), assertIs<LayoutRead.Loaded>(reopened.read()).layout.positions)
        assertTrue(Files.readString(path).contains("\"schemaVersion\""))
    }

    @Test fun partialGraphUpdatesPreserveOtherSavedNodesAndNewNodesUseDefaults() {
        assertEquals(LayoutWrite.Saved, store.saveNode("removed-for-this-view", LayoutPoint(2f, 3f)))
        assertEquals(LayoutWrite.Saved, store.saveNode("owner", LayoutPoint(80f, 40f)))
        val defaults = mapOf("owner" to LayoutPoint(0f,0f), "new-resource" to LayoutPoint(200f,50f))
        val restored = restoreLayout(defaults, loaded())
        assertEquals(LayoutPoint(80f,40f), restored.getValue("owner"))
        assertEquals(LayoutPoint(200f,50f), restored.getValue("new-resource"))
        assertEquals(defaults.keys, restored.keys)
        assertEquals(LayoutWrite.Saved, store.saveNode("new-resource", LayoutPoint(250f,55f)))
        assertTrue("removed-for-this-view" in loaded().positions)
    }

    @Test fun corruptUnsupportedOrForeignLayoutIsPreservedUntilCorrected() {
        Files.createDirectories(path.parent)
        val invalid = listOf(
            "{unfinished",
            """{"schemaVersion":5,"viewId":"mission-004","coordinateSpace":"dp","positions":{}}""",
            """{"schemaVersion":1,"viewId":"other","coordinateSpace":"dp","positions":{}}""",
            """{"schemaVersion":1,"viewId":"mission-004","coordinateSpace":"px","positions":{}}""",
            """{"schemaVersion":1,"viewId":"mission-004","coordinateSpace":"dp","positions":{"a":{"x":"NaN","y":0}}}"""
        )
        for (text in invalid) {
            Files.writeString(path, text)
            assertIs<LayoutRead.Failed>(store.read(), text)
            assertIs<LayoutWrite.Failed>(store.saveNode("owner", LayoutPoint(1f,2f)), text)
            assertEquals(text, Files.readString(path))
        }
        Files.delete(path)
        assertEquals(LayoutWrite.Saved, store.saveNode("owner", LayoutPoint(1f,2f)))
    }

    @Test fun nonFiniteCoordinatesCannotReplaceValidLayout() {
        assertEquals(LayoutWrite.Saved, store.saveNode("owner", LayoutPoint(1f,2f)))
        val before = Files.readString(path)
        assertIs<LayoutWrite.Failed>(store.saveNode("owner", LayoutPoint(Float.POSITIVE_INFINITY, 2f)))
        assertEquals(before, Files.readString(path))
    }

    @Test fun simultaneousStoresRetainAllNodeDrops() {
        val executor = Executors.newFixedThreadPool(4)
        try {
            val updates = (1..16).map { n ->
                executor.submit<LayoutWrite> {
                    JsonGraphLayoutStore(path, "mission-004").saveNode("node-$n", LayoutPoint(n.toFloat(), n*2f))
                }
            }
            updates.forEach { assertEquals(LayoutWrite.Saved, it.get()) }
            assertEquals((1..16).map { "node-$it" }.toSet(), loaded().positions.keys)
        } finally { executor.shutdownNow() }
    }

    @Test fun busyLockAndUnusableParentReturnFailureWithoutTruncation() {
        assertEquals(LayoutWrite.Saved, store.saveNode("owner", LayoutPoint(3f,4f)))
        val before = Files.readString(path)
        val lockPath = path.resolveSibling(path.fileName.toString()+".lock")
        FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
            channel.lock().use {
                assertIs<LayoutWrite.Failed>(store.saveNode("owner", LayoutPoint(20f,30f)))
            }
        }
        assertEquals(before, Files.readString(path))
        val parentFile = directory.resolve("file")
        Files.writeString(parentFile, "preserve")
        assertIs<LayoutWrite.Failed>(JsonGraphLayoutStore(parentFile.resolve("layout.json"), "mission-004").saveNode("a", LayoutPoint(1f,2f)))
        assertEquals("preserve", Files.readString(parentFile))
    }
}
