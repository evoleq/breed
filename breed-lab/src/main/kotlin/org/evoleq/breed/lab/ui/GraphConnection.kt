package org.evoleq.breed.lab.ui

import evoleq.toolkit.evolution.Evolution
import evoleq.toolkit.evolution.Flow
import evoleq.toolkit.evolution.IdTransition

internal sealed interface ConnectionEndpoint {
    val scope: String
    val id: String
    data class Node(override val scope: String, override val id: String) : ConnectionEndpoint
    data class Group(override val scope: String, override val id: String) : ConnectionEndpoint
}
internal sealed interface ConnectionCaption {
    data object Anchor : ConnectionCaption
    data object Hidden : ConnectionCaption
    data class Text(val value: String) : ConnectionCaption
}
internal data class ConnectionDraft(val id: String, val source: ConnectionEndpoint, val target: ConnectionEndpoint,
    val caption: ConnectionCaption = ConnectionCaption.Anchor)
internal data class ConnectionGesture(val id: Long, val source: ConnectionEndpoint, val press: LayoutPoint, val current: LayoutPoint)
internal data class ConnectionSession(val drafts: List<ConnectionDraft> = emptyList(), val gesture: ConnectionGesture? = null)
internal fun connectionTarget(scope: String, hit: GraphHit?): ConnectionEndpoint? = when(hit) {
    is GraphHit.Node -> ConnectionEndpoint.Node(scope,hit.id)
    is GraphHit.Group -> ConnectionEndpoint.Group(scope,hit.id)
    else -> null
}
internal fun endpointBounds(endpoint: ConnectionEndpoint, scene: GraphHitScene): GraphBounds? = when(endpoint) {
    is ConnectionEndpoint.Node -> scene.nodes[endpoint.id]
    is ConnectionEndpoint.Group -> scene.groups[endpoint.id]
}
/** Shared hover/release rule. Observed edges never enter the ordered draft-pair check. */
internal fun eligibleConnection(source: ConnectionEndpoint, target: ConnectionEndpoint?, scene: GraphHitScene,
    scope: String, drafts: List<ConnectionDraft>, available: Boolean): ConnectionEndpoint? = target?.takeIf {
    available && source.scope==scope && it.scope==scope && source!=it &&
        endpointBounds(source,scene)!=null && endpointBounds(it,scene)!=null &&
        drafts.none { draft -> draft.source==source && draft.target==it }
}
internal sealed interface ConnectionAction {
    data class Begin(val id: Long, val source: ConnectionEndpoint, val press: LayoutPoint,
        val scene: GraphHitScene, val scope: String, val available: Boolean) : ConnectionAction
    data class Move(val id: Long, val point: LayoutPoint) : ConnectionAction
    data class Release(val id: Long, val draftId: String, val point: LayoutPoint,
        val scene: GraphHitScene, val scope: String, val available: Boolean, val tolerance: Float) : ConnectionAction
    data class Cancel(val id: Long) : ConnectionAction
    data class Caption(val draftId: String, val caption: ConnectionCaption, val available: Boolean) : ConnectionAction
    data object Reset : ConnectionAction
}
/** One command-free ToolKit transition owns consume-and-append; stale callbacks are identities only. */
internal fun graphConnectionFlow() = Flow<ConnectionSession,ConnectionAction,Nothing> {
    on<ConnectionAction.Begin> { state, action ->
        val admitted=state.gesture==null && action.available && action.source.scope==action.scope &&
            endpointBounds(action.source,action.scene)!=null && action.press.x.isFinite() && action.press.y.isFinite()
        Evolution<ConnectionSession,Nothing>(if(admitted) state.copy(gesture=ConnectionGesture(
            action.id,action.source,action.press,action.press)) else state,emptyList())
    }
    on<ConnectionAction.Move> { state, action ->
        val gesture=state.gesture
        Evolution<ConnectionSession,Nothing>(if(gesture!=null && gesture.id==action.id && action.point.x.isFinite() && action.point.y.isFinite())
            state.copy(gesture=gesture.copy(current=action.point)) else state,emptyList())
    }
    on<ConnectionAction.Release> { state, action ->
        val gesture=state.gesture
        val next=if(gesture==null || gesture.id!=action.id) state else {
            val target=if(action.point.x.isFinite() && action.point.y.isFinite()) eligibleConnection(gesture.source,
                connectionTarget(action.scope,graphHitsAt(action.scene,action.point,action.tolerance).firstOrNull()),
                action.scene,action.scope,state.drafts,action.available) else null
            state.copy(gesture=null,drafts=if(target!=null && action.draftId.isNotBlank() && state.drafts.none { it.id==action.draftId })
                state.drafts+ConnectionDraft(action.draftId,gesture.source,target) else state.drafts)
        }
        Evolution<ConnectionSession,Nothing>(next,emptyList())
    }
    on<ConnectionAction.Cancel> { state, action ->
        Evolution<ConnectionSession,Nothing>(if(state.gesture?.id==action.id) state.copy(gesture=null) else state,emptyList())
    }
    on<ConnectionAction.Caption> { state, action ->
        val valid=action.available && state.gesture==null &&
            (action.caption !is ConnectionCaption.Text || action.caption.value.isNotBlank())
        Evolution<ConnectionSession,Nothing>(if(valid) state.copy(drafts=state.drafts.map {
            if(it.id==action.draftId) it.copy(caption=action.caption) else it
        }) else state,emptyList())
    }
    on<ConnectionAction.Reset> { _, _ -> Evolution<ConnectionSession,Nothing>(ConnectionSession(),emptyList()) }
    otherwise(IdTransition())
}
