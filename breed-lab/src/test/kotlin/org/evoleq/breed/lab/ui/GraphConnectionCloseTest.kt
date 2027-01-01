package org.evoleq.breed.lab.ui

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.*

class GraphConnectionCloseTest {
    @Test fun closeDismissesMenuAndCaptionBeforeResetWhileOrdinarySaveDrains() = runBlocking {
        for (editing in listOf(false, true)) {
            val directory = Files.createTempDirectory("breed-close-")
            val path = directory.resolve("layout.json")
            try {
                val source = ConnectionEndpoint.Node("test", "node")
                val draft = ConnectionDraft("draft", source, ConnectionEndpoint.Group("test", "group"))
                val flow = graphConnectionFlow()
                var session = ConnectionSession(listOf(draft))
                var context: String? = "connection:draft"
                var captionEditing = editing
                var captionText = if (editing) "unsaved" else ""
                val position = graphPositionFlow().evolve(GraphPositionState(mapOf("node" to LayoutPoint(2f, 3f))),
                    GraphPositionAction.Drop("node"))
                val queue = Channel<GraphPositionCommand>(Channel.UNLIMITED)
                position.commands.forEach { queue.send(it) }
                var writes = 0
                closeConnectionContext(dismiss = {
                    context = null; captionEditing = false; captionText = ""
                }, reset = {
                    assertNull(context, "popup must be dismissed before its draft is removed")
                    assertFalse(captionEditing)
                    assertEquals("", captionText)
                    val reset = flow.evolve(session, ConnectionAction.Reset)
                    assertTrue(reset.commands.isEmpty(), "connections must not write")
                    session = reset.state
                })
                queue.close()
                assertTrue(session.drafts.isEmpty())
                assertEquals(1, position.commands.size)
                for (command in queue) {
                    val save = command as GraphPositionCommand.PersistNode
                    assertEquals(LayoutWrite.Saved, JsonGraphLayoutStore(path, "test").saveNode(save.id, save.point))
                    writes++
                }
                assertEquals(1, writes)
                assertEquals(LayoutPoint(2f, 3f), (JsonGraphLayoutStore(path, "test").read() as LayoutRead.Loaded).layout.positions["node"])
            } finally {
                Files.deleteIfExists(path); Files.deleteIfExists(path.resolveSibling("layout.json.lock")); Files.delete(directory)
            }
        }
    }

    @Test fun vanishedDraftNeverResolvesAsObservedAndMissingTargetsAreSafe() {
        val observed = DraftEdge("observed", "a", "b", "handoff")
        assertNull(connectionMenuOwner("connection:gone", emptyList(), listOf(observed)))
        assertNull(connectionMenuOwner("missing", emptyList(), listOf(observed)))
        assertNull(connectionMenuOwner("connection:gone", emptyList(), listOf(observed.copy(id = "connection:gone"))))
        assertEquals(ConnectionMenuOwner(observed = observed), connectionMenuOwner("observed", emptyList(), listOf(observed)))
        val draft = ConnectionDraft("live", ConnectionEndpoint.Node("test", "a"), ConnectionEndpoint.Node("test", "b"))
        assertEquals(ConnectionMenuOwner(draft = draft), connectionMenuOwner("connection:live", listOf(draft), listOf(observed)))
    }
}
