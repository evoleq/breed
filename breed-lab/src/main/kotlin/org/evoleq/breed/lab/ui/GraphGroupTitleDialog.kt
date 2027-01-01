package org.evoleq.breed.lab.ui

/** Group admission seam, sharing the existing title owner and accepted layout authority. */
internal fun beginGroupTitle(owner: TitleOwner, state: GraphPositionState, environment: GroupTitleEnvironment,
    target: GroupTitleTarget, available: Boolean): TitleOwner {
    if (!available || owner.active != null || owner.sourceFailure != null || owner.publication.failure != null ||
        !groupTitleLayoutAvailable(state, environment, target)) return owner
    val token = TitleToken(owner.serial + 1, owner.generation, TitleTarget.Group(target, state.assignmentContext()))
    return owner.copy(serial = token.serial, active = token)
}

private fun groupTitleLayoutAvailable(state: GraphPositionState, environment: GroupTitleEnvironment,
    target: GroupTitleTarget): Boolean = state.assignmentReady && !state.groupTitleBusy() &&
    state.pendingAssignment == null && state.assignmentConfirmation == null && state.pendingGroupCreation == null &&
    state.pendingDetaches.isEmpty() && decideGroupTitle(state, environment.viewId, target, "Title",
        environment.declaredIds, environment.visibleIds, environment.available) !is GroupTitleDecision.Rejected

internal fun groupTitleAvailable(owner: TitleOwner, token: TitleToken, state: GraphPositionState,
    environment: GroupTitleEnvironment, available: Boolean): Boolean {
    val group = token.target as? TitleTarget.Group ?: return false
    return available && owner.active == token && owner.generation == token.generation &&
        owner.sourceFailure == null && owner.publication.failure == null &&
        group.context == state.assignmentContext() && groupTitleLayoutAvailable(state, environment, group.target)
}

/** Shared callback admission observes only an admitted token. Invalid input retains that token;
 * accepted/no-op consumes it before the host may allocate an identity and dispatch a command. */
internal fun groupTitleApplyCallback(owner: androidx.compose.runtime.MutableState<TitleOwner>, token: TitleToken,
    text: String, state: () -> GraphPositionState, environment: () -> GroupTitleEnvironment,
    syncSource: () -> Unit, available: () -> Boolean, completed: (GroupTitleDecision) -> Unit) {
    titleFieldCallback(owner, token, syncSource, {
        groupTitleAvailable(owner.value, token, state(), environment(), available())
    }) {
        val group = token.target as TitleTarget.Group
        val env = environment()
        val decision = decideGroupTitle(state(), env.viewId, group.target, text,
            env.declaredIds, env.visibleIds, env.available)
        if (decision is GroupTitleDecision.Accepted || decision == GroupTitleDecision.Unchanged)
            owner.value = cancelTitle(owner.value)
        completed(decision)
    }
}

internal fun groupTitleOpenCallback(owner: androidx.compose.runtime.MutableState<TitleOwner>,
    state: () -> GraphPositionState, environment: () -> GroupTitleEnvironment, target: GroupTitleTarget,
    generation: Long, syncSource: () -> Unit, available: () -> Boolean, currentMenu: () -> Boolean,
    initialize: (String) -> Unit) {
    if (owner.value.generation != generation || owner.value.active != null ||
        owner.value.sourceFailure != null || owner.value.publication.failure != null || !currentMenu() || !available() ||
        !groupTitleLayoutAvailable(state(), environment(), target)) return
    syncSource()
    if (owner.value.generation != generation || !currentMenu() || !available()) return
    val before = owner.value
    val next = beginGroupTitle(before, state(), environment(), target, available())
    if (next.active == null || next.active == before.active) return
    owner.value = next
    initialize(target.expectedTitle)
}
