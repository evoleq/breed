package org.evoleq.breed.lab.ui

import java.nio.file.Files
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlin.test.*

class GraphGroupTitleHostQueueTest {
    @Test fun realQueueDrainsAcceptedWriteAndDeliversMatchingReceipt() = runBlocking {
        val path = Files.createTempDirectory("host-title").resolve("view.json")
        val layout = GraphLayout("view", mapOf("n" to LayoutPoint(2f,3f)),
            mapOf("n" to LayoutMembership.Group("custom")),
            mapOf("custom" to GraphBounds(0f,0f,300f,200f)), mapOf("custom" to "Old"))
        Files.writeString(path, encodeGraphLayout(layout))
        val store = JsonGraphLayoutStore(path,"view")
        val env = GroupTitleEnvironment("view", emptySet(),setOf("custom"))
        var state = GraphPositionState(layout.positions,layout.memberships,groupBounds=layout.groupBounds,
            groupTitles=layout.groupTitles,assignmentReady=true)
        val intent = GroupTitleIntent(GroupTitleRequestId("host:1"),
            GroupTitleChange(GroupTitleTarget("view","custom","Old"),"New"),state.assignmentContext())
        state=state.copy(pendingGroupTitle=PendingGroupTitle(intent))
        val queue=Channel<GroupTitleIntent>(Channel.UNLIMITED)
        var accounting=1
        var receipts=0
        assertTrue(queue.trySend(intent).isSuccess)
        queue.close()
        for (accepted in queue) executeGroupTitleWrite(accepted,
            { store.renameGroupTitle(accepted,emptySet()) }, { true },
            { receipts++; state=graphPositionFlow(env).evolve(state,it.receipt()).state }, { accounting-- })
        assertEquals(0,accounting)
        assertEquals(1,receipts)
        assertEquals("New",assertIs<LayoutRead.Loaded>(store.read()).layout.groupTitles["custom"])
        assertEquals("New",state.groupTitles["custom"])
        assertNull(state.pendingGroupTitle)
    }

    private fun fixture(): Triple<JsonGraphLayoutStore, GraphPositionState, GroupTitleIntent> {
        val path=Files.createTempDirectory("queue-recovery").resolve("view.json")
        val layout=GraphLayout("view",mapOf("n" to LayoutPoint(2f,3f)),
            mapOf("n" to LayoutMembership.Group("custom")),
            mapOf("custom" to GraphBounds(0f,0f,300f,200f)),mapOf("custom" to "Old"))
        Files.writeString(path,encodeGraphLayout(layout))
        val state=GraphPositionState(layout.positions,layout.memberships,groupBounds=layout.groupBounds,
            groupTitles=layout.groupTitles,assignmentReady=true)
        val intent=GroupTitleIntent(GroupTitleRequestId("owner:1"),
            GroupTitleChange(GroupTitleTarget("view","custom","Old"),"New"),state.assignmentContext())
        return Triple(JsonGraphLayoutStore(path,"view"),state,intent)
    }
    @Test fun queueRefusalBalancesExactlyAndNeverInvokesWriter() {
        val (_,state,intent)=fixture()
        val queue=Channel<GraphPositionCommand>(Channel.UNLIMITED)
        queue.close()
        var accounting=0
        assertFalse(enqueueGraphLayout(queue,GraphPositionCommand.PersistGroupTitle(intent)) { accounting+=it })
        assertEquals(0,accounting)
        val pending=state.copy(pendingGroupTitle=PendingGroupTitle(intent))
        val result=graphPositionFlow().evolve(pending,
            GroupTitleWriteResult(intent,GroupTitleOutcome.DefiniteFailure).receipt()).state
        assertNull(result.pendingGroupTitle)
        assertEquals(state.groupTitles,result.groupTitles)
    }
    @Test fun disposedOwnerCannotPublishButSettlementStillOccurs() = runBlocking {
        val (store,_,intent)=fixture()
        var settlements=0
        executeGroupTitleWrite(intent,{ store.renameGroupTitle(intent,emptySet()) },{ false },
            { fail("disposed publication") },{ settlements++ })
        assertEquals(1,settlements)
        assertEquals("New",assertIs<LayoutRead.Loaded>(store.read()).layout.groupTitles["custom"])
    }
    @Test fun cancellationBeforeAndAfterActualMoveSettlesOnceAndPropagates() = runBlocking {
        for (phase in listOf(GroupTitleWritePhase.BeforeMove,GroupTitleWritePhase.AfterMove)) {
            val (store,_,intent)=fixture()
            var receipt: GroupTitleWriteResult?=null
            var settlements=0
            assertFailsWith<GroupTitleWriteCancelled> {
                executeGroupTitleWrite(intent,{ store.renameGroupTitle(intent,emptySet()) {
                    if(it==phase) throw CancellationException("cancel at $phase")
                } },{ true },{ receipt=it },{ settlements++ })
            }
            assertEquals(1,settlements)
            assertEquals(intent,receipt!!.intent)
            assertEquals(if(phase==GroupTitleWritePhase.BeforeMove) GroupTitleOutcome.DefiniteFailure
                else GroupTitleOutcome.Uncertain,receipt!!.outcome)
        }
    }
    @Test fun cancellationAfterBlockingIoBeforeResumeRetainsObservedReceipt() = runBlocking {
        val (store,_,intent)=fixture()
        var receipt: GroupTitleWriteResult?=null
        var settlements=0
        lateinit var job: Job
        job=launch(start=CoroutineStart.LAZY) {
            executeGroupTitleWrite(intent,{
                val result=store.renameGroupTitle(intent,emptySet())
                job.cancel(CancellationException("after IO before resume"))
                result
            },{ true },{ receipt=it },{ settlements++ })
        }
        job.start()
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(1,settlements)
        assertEquals(GroupTitleWriteResult(intent,GroupTitleOutcome.Saved),receipt)
    }
    @Test fun writerSettlementPrecedesExplicitRecoveryAndOrdinarySaveInSameChannel() = runBlocking {
        val (store,state,intent)=fixture()
        val env=GroupTitleEnvironment("view",emptySet(),setOf("custom"))
        var current=state.copy(pendingGroupTitle=PendingGroupTitle(intent))
        val entered=CompletableDeferred<Unit>()
        val release=CompletableDeferred<Unit>()
        val queue=Channel<GraphPositionCommand>(Channel.UNLIMITED)
        val events=mutableListOf<String>()
        var accounting=0
        assertTrue(enqueueGraphLayout(queue,GraphPositionCommand.PersistGroupTitle(intent)) { accounting+=it })
        val consumer=launch {
            for(command in queue) when(command) {
                is GraphPositionCommand.PersistGroupTitle -> executeGroupTitleWrite(intent,{
                    store.renameGroupTitle(intent,emptySet()) {
                        if(it==GroupTitleWritePhase.AfterMove) {
                            entered.complete(Unit)
                            runBlocking { release.await() }
                            throw java.io.IOException("lost acknowledgement")
                        }
                    }
                },{ true },{
                    events.add("receipt")
                    current=graphPositionFlow(env).evolve(current,it.receipt()).state
                },{ accounting-- })
                is GraphPositionCommand.RecoverGroupTitle -> {
                    events.add("read")
                    val fresh=withContext(Dispatchers.IO) { store.readGroupTitleRecovery(
                        GroupTitleWriteResult(command.intent,GroupTitleOutcome.Uncertain)) }
                    val loaded=assertIs<LayoutRead.Loaded>(fresh.read).layout
                    assertNull(prepareGroupTitleHostRecovery(current,fresh,loaded.copy(viewId="other"),env))
                    assertNull(prepareGroupTitleHostRecovery(current,fresh.copy(intent=intent.copy(requestId=GroupTitleRequestId("stale"))),loaded,env))
                    current=assertNotNull(prepareGroupTitleHostRecovery(current,fresh,loaded,env))
                    accounting--
                }
                is GraphPositionCommand.PersistNode -> {
                    assertEquals(LayoutWrite.Saved,withContext(Dispatchers.IO) { store.saveNode(command.id,command.point) })
                    events.add("save")
                    accounting--
                }
                else -> fail("unexpected command")
            }
        }
        entered.await()
        assertTrue(enqueueGraphLayout(queue,GraphPositionCommand.RecoverGroupTitle(7,intent)) { accounting+=it })
        assertTrue(enqueueGraphLayout(queue,GraphPositionCommand.PersistNode("n",LayoutPoint(5f,6f))) { accounting+=it })
        queue.close()
        release.complete(Unit)
        consumer.join()
        assertEquals(listOf("receipt","read","save"),events)
        assertEquals(0,accounting)
        assertNull(current.pendingGroupTitle)
        assertEquals("New",current.groupTitles["custom"])
        val disk=assertIs<LayoutRead.Loaded>(store.read()).layout
        assertEquals("New",disk.groupTitles["custom"])
        assertEquals(LayoutPoint(5f,6f),disk.positions["n"])
    }
}
