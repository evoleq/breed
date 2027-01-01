package org.evoleq.breed.lab.ui

import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Flow

internal enum class GroupCreationProblem { EMPTY_SELECTION, UNKNOWN_NODE, INVALID_NAME, ID_CONFLICT, BUSY, STORAGE_FAILURE, NO_LOCAL_SPACE, INVALID_GEOMETRY }
internal data class PendingGroupCreation(
    val id: String,val title: String,val nodeIds: Set<String>,val requestId: String,
    val positions: Map<String,LayoutPoint>,val groupBounds: Map<String,GraphBounds>,
)
internal fun nextGroupName(titles: Collection<String>): String =
    (1..titles.size+1).map { "Gruppe $it" }.first { it !in titles }

internal fun groupCreationFlow() = Flow<GraphPositionState,GraphPositionAction,GraphPositionCommand> {
    on<GraphPositionAction.CreateGroup> { state,action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        if (state.pendingAssignment != null) return@on Evolve(state)
        val problem=when {
            state.pendingGroupCreation!=null -> GroupCreationProblem.BUSY
            action.nodeIds.isEmpty() -> GroupCreationProblem.EMPTY_SELECTION
            action.nodeIds.any { it !in state.positions } -> GroupCreationProblem.UNKNOWN_NODE
            action.title.isBlank() || action.id.isBlank() || action.requestId.isBlank() -> GroupCreationProblem.INVALID_NAME
            action.id in state.groupBounds || action.id in state.groupTitles -> GroupCreationProblem.ID_CONFLICT
            state.pendingDetaches.isNotEmpty() -> GroupCreationProblem.BUSY
            else -> null
        }
        if(state.pendingGroupCreation!=null) Evolve(state)
        else if(problem!=null) Evolve(state.copy(groupCreationProblem=problem))
        else {
            val group=LayoutGroupSpec(action.id,action.title.trim(),action.nodeIds.sorted())
            val region=graphGroupRegions(listOf(group),state.positions).single()
            val frame=GraphBounds(region.x,region.y,region.width,region.height)
            val obstacles=state.groupBounds.values.toList()+state.positions.filterKeys { it !in action.nodeIds }
                .values.map { GraphBounds(it.x,it.y,180f,66f) }
            if (!frame.finiteGeometry() || obstacles.any { !it.finiteGeometry() })
                return@on Evolve(state.copy(groupCreationProblem=GroupCreationProblem.INVALID_GEOMETRY))
            val translation=localGroupCreationTranslation(frame,obstacles)
                ?: return@on Evolve(state.copy(groupCreationProblem=GroupCreationProblem.NO_LOCAL_SPACE))
            val positions=if(translation==LayoutPoint(0f,0f)) state.positions.toMap() else state.positions+
                action.nodeIds.associateWith { id -> state.positions.getValue(id).let {
                    LayoutPoint(it.x+translation.x,it.y+translation.y)
                } }
            val placed=if(translation==LayoutPoint(0f,0f)) frame else
                frame.copy(x=frame.x+translation.x,y=frame.y+translation.y)
            val creation=PendingGroupCreation(action.id,group.title,action.nodeIds.toSet(),action.requestId,
                positions,state.groupBounds+(action.id to placed))
            Evolve(state.copy(pendingGroupCreation=creation,groupCreationProblem=null,dropProblem=null,assignmentProblem=null),
                GraphPositionCommand.PersistGroupCreation(creation))
        }
    }
    on<GraphPositionAction.GroupCreationWritten> { state,action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        val pending=state.pendingGroupCreation
        if(pending==null || pending.requestId!=action.requestId) Evolve(state)
        else Evolve(state.copy(
            positions=state.positions+pending.positions.filterKeys { it in pending.nodeIds },
            memberships=state.memberships+pending.nodeIds.associateWith { LayoutMembership.Group(pending.id) },
            groupBounds=state.groupBounds+(pending.id to pending.groupBounds.getValue(pending.id)),
            groupTitles=state.groupTitles+(pending.id to pending.title),
            pendingGroupCreation=null,groupCreationProblem=null,dropProblem=null,assignmentProblem=null,
        ))
    }
    on<GraphPositionAction.GroupCreationFailed> { state,action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        Evolve(if(state.pendingGroupCreation?.requestId==action.requestId)
            state.copy(pendingGroupCreation=null,groupCreationProblem=GroupCreationProblem.STORAGE_FAILURE) else state)
    }
}

/** Presentation only; CreateGroup remains the decision and effect boundary. */
internal fun nodeCreationIntent(nodeTitle: String, source: String?, names: Map<String,String>): String {
    val sourceName=source?.let { id -> assignmentMenuChoices(names.toList()).firstOrNull { it.id==id }?.label ?: id } ?: "Ohne Gruppe"
    return "$nodeTitle: $sourceName → neue Gruppe"
}
