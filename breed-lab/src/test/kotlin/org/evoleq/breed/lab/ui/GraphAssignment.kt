package org.evoleq.breed.lab.ui

import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Flow

internal enum class AssignmentProblem { NOT_READY, BUSY, STALE, UNKNOWN_NODE, UNKNOWN_GROUP, NOT_FREE, INVALID_GEOMETRY, NO_ROOM, INVALID_REQUEST, DUPLICATE_REQUEST, STORAGE_FAILURE }
internal data class AssignmentContext(
    val positions: Map<String, LayoutPoint>, val memberships: Map<String, LayoutMembership>,
    val bounds: Map<String, GraphBounds>, val titles: Map<String, String>,
)
internal fun GraphPositionState.assignmentContext() = AssignmentContext(positions.toMap(), memberships.toMap(), groupBounds.toMap(), groupTitles.toMap())
internal data class PendingAssignment(val node: String, val target: String, val requestId: String,
    val point: LayoutPoint, val context: AssignmentContext)
internal sealed interface AssignmentDecision {
    data class Rejected(val problem: AssignmentProblem) : AssignmentDecision
    data class Accepted(val pending: PendingAssignment) : AssignmentDecision
}

/** Lazy row-major slots; even a very tall, too-narrow frame terminates immediately. */
internal fun assignmentSlots(frame: GraphBounds): Sequence<LayoutPoint> =
    generateSequence(LayoutPoint(frame.x + 24f, frame.y + 52f)) { previous ->
        val nextX = previous.x + 224f
        if (nextX > previous.x && nextX + 180f <= frame.x + frame.width) LayoutPoint(nextX, previous.y)
        else (previous.y + 110f).takeIf { it > previous.y }?.let { LayoutPoint(frame.x + 24f, it) }
    }.takeWhile { it.x + 180f <= frame.x + frame.width && it.y + 66f <= frame.y + frame.height }
        .take(256)

/** Fixed 180x66 footprint; 24/52 insets, 224x110 stride, at most 256 row-major slots.
 * Every other node is an obstacle, regardless of membership. Frames never grow or repack.
 */
internal fun decideAssignment(state: GraphPositionState, action: GraphPositionAction.Assign): AssignmentDecision {
    fun reject(problem: AssignmentProblem) = AssignmentDecision.Rejected(problem)
    if (!state.assignmentReady) return reject(AssignmentProblem.NOT_READY)
    if (state.pendingAssignment != null || state.pendingGroupCreation != null || state.pendingDetaches.isNotEmpty()) return reject(AssignmentProblem.BUSY)
    if (action.requestId.isBlank()) return reject(AssignmentProblem.INVALID_REQUEST)
    if (action.requestId in state.assignmentRequests) return reject(AssignmentProblem.DUPLICATE_REQUEST)
    if (action.expected != state.assignmentContext()) return reject(AssignmentProblem.STALE)
    val current = state.positions[action.node] ?: return reject(AssignmentProblem.UNKNOWN_NODE)
    if (state.memberships[action.node] != LayoutMembership.Free) return reject(AssignmentProblem.NOT_FREE)
    val frame = state.groupBounds[action.target] ?: return reject(AssignmentProblem.UNKNOWN_GROUP)
    if (!frame.finiteGeometry() || state.positions.values.any { !it.x.isFinite() || !it.y.isFinite() ||
            !(it.x + 180f).isFinite() || !(it.y + 66f).isFinite() }) return reject(AssignmentProblem.INVALID_GEOMETRY)
    fun fits(point: LayoutPoint): Boolean = point.x.isFinite() && point.y.isFinite() &&
        point.x >= frame.x + 24f && point.y >= frame.y + 52f &&
        point.x + 180f <= frame.x + frame.width && point.y + 66f <= frame.y + frame.height &&
        state.positions.all { (id, other) -> id == action.node ||
            point.x + 180f <= other.x || other.x + 180f <= point.x ||
            point.y + 66f <= other.y || other.y + 66f <= point.y }
    val point = current.takeIf(::fits) ?: assignmentSlots(frame).firstOrNull(::fits)
    return point?.let { AssignmentDecision.Accepted(PendingAssignment(action.node, action.target, action.requestId, it, state.assignmentContext())) }
        ?: reject(AssignmentProblem.NO_ROOM)
}

/** One shared decision, then one host-owned write, then atomic accepted membership + point. */
internal fun assignmentFlow() = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    on<GraphPositionAction.Assign> { state, action ->
        when (val decision = decideAssignment(state, action)) {
            is AssignmentDecision.Rejected -> Evolve(state.copy(assignmentProblem = decision.problem))
            is AssignmentDecision.Accepted -> Evolve(state.copy(pendingAssignment = decision.pending, assignmentProblem = null,
                assignmentRequests = state.assignmentRequests + action.requestId),
                GraphPositionCommand.PersistAssignment(decision.pending))
        }
    }
    on<GraphPositionAction.AssignmentWritten> { state, action ->
        val pending = state.pendingAssignment
        if (pending == null || pending.requestId != action.requestId) Evolve(state)
        else Evolve(state.copy(positions = state.positions + (pending.node to pending.point),
            memberships = state.memberships + (pending.node to LayoutMembership.Group(pending.target)),
            pendingAssignment = null, assignmentProblem = null))
    }
    on<GraphPositionAction.AssignmentFailed> { state, action ->
        Evolve(if (state.pendingAssignment?.requestId == action.requestId)
            state.copy(pendingAssignment = null, assignmentProblem = AssignmentProblem.STORAGE_FAILURE) else state)
    }
}
