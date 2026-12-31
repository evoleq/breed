package org.evoleq.breed.lab.ui

internal data class GroupTitleTarget(val viewId: String, val groupId: String, val expectedTitle: String)
internal data class GroupTitleChange(val target: GroupTitleTarget, val title: String)
internal enum class GroupTitleProblem { WrongScope, ReadOnly, MissingTarget, Hidden, MissingFrame, InvalidFrame, Stale, InvalidTitle, Unavailable }
internal sealed interface GroupTitleDecision {
    data class Accepted(val change: GroupTitleChange) : GroupTitleDecision
    data class Rejected(val problem: GroupTitleProblem) : GroupTitleDecision
    data object Unchanged : GroupTitleDecision
}

/**
 * Pure decision only: accepted definitions remain owned by GraphPositionState.
 * declaredIds and visibleIds are current host evidence, not inferred from titles or ID prefixes.
 * Callers supply a stable snapshot and current availability; persistence and receipt admission
 * remain outside this decision. Accepted means an intent, never a committed title update.
 */
internal fun decideGroupTitle(
    state: GraphPositionState, viewId: String, target: GroupTitleTarget, text: String,
    declaredIds: Set<String>, visibleIds: Set<String>, available: Boolean = true,
): GroupTitleDecision {
    fun reject(problem: GroupTitleProblem) = GroupTitleDecision.Rejected(problem)
    if (!available) return reject(GroupTitleProblem.Unavailable)
    if (target.viewId != viewId) return reject(GroupTitleProblem.WrongScope)
    if (target.groupId in declaredIds) return reject(GroupTitleProblem.ReadOnly)
    val current = state.groupTitles[target.groupId] ?: return reject(GroupTitleProblem.MissingTarget)
    if (target.groupId !in visibleIds) return reject(GroupTitleProblem.Hidden)
    val frame = state.groupBounds[target.groupId] ?: return reject(GroupTitleProblem.MissingFrame)
    if (!frame.finiteGeometry()) return reject(GroupTitleProblem.InvalidFrame)
    if (target.expectedTitle != current) return reject(GroupTitleProblem.Stale)
    val title = normalizedGraphTitle(text) ?: return reject(GroupTitleProblem.InvalidTitle)
    return if (title == current) GroupTitleDecision.Unchanged
        else GroupTitleDecision.Accepted(GroupTitleChange(target, title))
}
