package org.evoleq.breed.lab.ui

import evoleq.toolkit.graph.GraphDecision
import kotlinx.coroutines.CancellationException
import kotlin.test.*

/** Calls the exact receipt owner installed by the gallery, including policy evaluation. */
class GraphTitleReloadTest {
    @Test fun rejectedThrowingAndCancelledRestorationPreserveEntireSession() {
        for (mode in listOf("reject", "throw", "cancel", "accept")) {
            val scope = "ui004-synthetic-process-v1"
            var policyMode = "accept"
            val revision = PreviewRevision(syntheticRows(), syntheticGeometry, {
                when (policyMode) {
                    "reject" -> GraphDecision.Rejected("denied")
                    "throw" -> error("policy failure")
                    "cancel" -> throw CancellationException("policy cancelled")
                    else -> GraphDecision.Accepted
                }
            })
            var titles = observeTitleSource(TitleOwner(),Any(),revision,scope)
            titles = beginTitle(titles,PreviewKey(scope,PreviewKind.Node,"review"),true)
            titles = applyTitle(titles,titles.active!!,"Edited",true,scope).owner
            val edited = titles
            val oldLayout = GraphLayout(scope,mapOf("review" to LayoutPoint(1f,2f)))
            val loaded = oldLayout.copy(positions=mapOf("review" to LayoutPoint(9f,10f)))
            var layout = oldLayout
            val draft = ConnectionDraft("draft",ConnectionEndpoint.Node(scope,"owner"),ConnectionEndpoint.Node(scope,"review"))
            var connections = ConnectionSession(listOf(draft))
            var receipt = GraphReloadState(pending=7)
            var commits = 0
            policyMode=mode
            val failure = runCatching {
                completeTitleReload(receipt,7,GraphReloadCompletion.Success(loaded),titles,scope) { terminal, restored, install ->
                    commits++
                    receipt=terminal
                    if (install != null) {
                        layout=install
                        titles=restored
                        connections=graphConnectionFlow().evolve(connections,ConnectionAction.Reset).state
                    }
                }
            }.exceptionOrNull()
            assertEquals(1,commits,mode)
            assertNull(receipt.pending,mode)
            if (mode == "accept") {
                assertNull(failure)
                assertNull(receipt.problem)
                assertEquals(loaded,layout)
                assertTrue(connections.drafts.isEmpty())
                assertEquals("Reviewer",titles.publication.scene!!.nodes.first { it.id=="review" }.title)
            } else {
                assertSame(edited,titles,mode)
                assertEquals(oldLayout,layout,mode)
                assertEquals(listOf(draft),connections.drafts,mode)
                assertNotNull(receipt.problem,mode)
                when (mode) {
                    "reject" -> assertNull(failure)
                    "throw" -> assertIs<IllegalStateException>(failure)
                    "cancel" -> assertIs<CancellationException>(failure)
                }
            }
            // Obsolete receipts cannot run policy or acquire commit authority again.
            policyMode="throw"
            completeTitleReload(receipt,7,GraphReloadCompletion.Success(loaded),titles,scope) { _,_,_ -> fail("stale commit") }
        }
    }
}
