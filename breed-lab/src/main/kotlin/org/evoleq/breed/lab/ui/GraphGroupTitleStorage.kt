package org.evoleq.breed.lab.ui

import kotlinx.serialization.json.*

internal enum class GroupTitleWritePhase { BeforeMove, MoveStarted, AfterMove }
internal data class GroupTitleWriteResult(val intent: GroupTitleIntent, val outcome: GroupTitleOutcome) {
    fun receipt() = GraphPositionAction.GroupTitleCompleted(intent, outcome)
}
/** Cancellation remains cancellation; the IO owner must deliver this correlated receipt in cleanup. */
internal class GroupTitleWriteCancelled(val result: GroupTitleWriteResult, cause: kotlinx.coroutines.CancellationException) :
    kotlinx.coroutines.CancellationException("Group title write cancelled") {
    init { initCause(cause) }
}
internal data class GroupTitleFreshRead(val intent: GroupTitleIntent, val read: LayoutRead)
internal enum class GroupTitleObservation { Blocked, OldTitle, RequestedTitle, Conflict }
internal data class GroupTitleRecovery(val state: GraphPositionState, val observation: GroupTitleObservation)

/** Decoder owns document validity; title validation owns proposed input. Unknown JSON survives. */
internal fun patchGroupTitle(root: JsonObject, scope: String, change: GroupTitleChange,
    declaredIds: Set<String>): JsonObject {
    require(root["schemaVersion"]?.jsonPrimitive?.intOrNull == 4)
    require(change.target.viewId == scope && change.target.groupId !in declaredIds)
    val layout = decodeGraphLayout(root.toString(), scope)
    val id = change.target.groupId
    require(layout.groupTitles[id] == change.target.expectedTitle && id in layout.groupBounds)
    require(normalizedGraphTitle(change.title) == change.title)
    val titles = root.getValue("groupTitles").jsonObject
    return JsonObject(root + ("groupTitles" to JsonObject(titles + (id to JsonPrimitive(change.title)))))
}

/** Explicit recovery consumes a settled uncertain intent and a fresh locked read; no IO here.
 * Complete-layout validation and the existing Install transition remain the publication authority.
 * Old/new observations describe disk now, never prove the original write succeeded. A third title
 * requires broader host conflict policy, so it leaves accepted state and uncertainty untouched. */
internal fun recoverGroupTitle(state: GraphPositionState, fresh: GroupTitleFreshRead,
    environment: GroupTitleEnvironment): GroupTitleRecovery {
    fun blocked() = GroupTitleRecovery(state, GroupTitleObservation.Blocked)
    val pending = state.pendingGroupTitle ?: return blocked()
    if (!pending.uncertain || pending.intent != fresh.intent ||
        pending.intent.context != state.assignmentContext()) return blocked()
    val intent = pending.intent
    if (intent.change.target.viewId != environment.viewId || !environment.available) return blocked()
    val layout = (fresh.read as? LayoutRead.Loaded)?.layout ?: return blocked()
    if (!validReloadLayout(layout, environment.viewId, state.positions.keys, environment.declaredIds) ||
        layout.groupTitles.keys.any { it in environment.declaredIds }) return blocked()
    val title = layout.groupTitles[intent.change.target.groupId] ?: return blocked()
    val observed = when (title) {
        intent.change.target.expectedTitle -> GroupTitleObservation.OldTitle
        intent.change.title -> GroupTitleObservation.RequestedTitle
        else -> return GroupTitleRecovery(state, GroupTitleObservation.Conflict)
    }
    val released = state.copy(pendingGroupTitle = null,
        completedGroupTitleRequests = state.completedGroupTitleRequests + intent.requestId)
    val installed = installGraphPositionLayout(released, GraphPositionAction.Install(
        layout.positions, layout.memberships, layout.groupBounds, layout.groupTitles)) ?: return blocked()
    return GroupTitleRecovery(installed, observed)
}
