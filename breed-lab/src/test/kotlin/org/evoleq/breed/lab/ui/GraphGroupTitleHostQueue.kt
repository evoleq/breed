package org.evoleq.breed.lab.ui

import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicReference

/** Revoked on disposal, not on normal close: accepted writes may drain while closing. */
internal class GroupTitleHostLifetime { var valid = true }

/** Optional proof entry; no editor or second command owner. Revoked with the mounted host. */
internal class GroupTitleHostEntry {
    internal var submit: ((GraphPositionAction.RenameGroup) -> Unit)? = null
    internal var requestReload: (() -> Unit)? = null
    fun reload() { requestReload?.invoke() }
    fun rename(action: GraphPositionAction.RenameGroup) { submit?.invoke(action) }
}

/** The existing queue invokes this once per accepted write. IO records its observation before
 * dispatcher resumption: prompt cancellation cannot erase a result already returned by blocking IO.
 * Cleanup runs on the caller dispatcher, propagates cancellation and never authorizes a dead host. */
internal suspend fun executeGroupTitleWrite(
    intent: GroupTitleIntent,
    write: () -> GroupTitleWriteResult,
    ownerValid: () -> Boolean,
    deliver: (GroupTitleWriteResult) -> Unit,
    settled: () -> Unit,
) {
    val observed = AtomicReference<GroupTitleWriteResult?>()
    try {
        withContext(Dispatchers.IO) {
            try { observed.set(write()) }
            catch (cancelled: GroupTitleWriteCancelled) {
                observed.set(cancelled.result)
                throw cancelled
            }
        }
    } finally {
        withContext(NonCancellable) {
            try {
                if (ownerValid()) deliver(observed.get()
                    ?: GroupTitleWriteResult(intent, GroupTitleOutcome.Uncertain))
            } finally { settled() }
        }
    }
}

internal class GroupTitleHostAdmission { var available: () -> Boolean = { false } }

/** Balance acceptance at the existing channel boundary, including definite refusal. */
internal fun enqueueGraphLayout(queue: kotlinx.coroutines.channels.Channel<GraphPositionCommand>,
    command: GraphPositionCommand, account: (Int) -> Unit): Boolean {
    account(1)
    val accepted = queue.trySend(command).isSuccess
    if (!accepted) account(-1)
    return accepted
}

/** Called only for an emitted matching Reload Install. A transformed read has no authority. */
internal fun prepareGroupTitleHostRecovery(state: GraphPositionState, fresh: GroupTitleFreshRead,
    emittedLayout: GraphLayout, environment: GroupTitleEnvironment): GraphPositionState? {
    if (fresh.read != LayoutRead.Loaded(emittedLayout)) return null
    val recovered = recoverGroupTitle(state, fresh, environment)
    return recovered.state.takeIf { it.pendingGroupTitle == null &&
        recovered.observation in setOf(GroupTitleObservation.OldTitle, GroupTitleObservation.RequestedTitle) }
}

/** Wired RenameGroup prelude; Flow remains the final mutation authority. */
internal fun admitGroupTitleHostRequest(
    action: GraphPositionAction.RenameGroup,
    state: () -> GraphPositionState,
    environment: () -> GroupTitleEnvironment,
    available: () -> Boolean,
    syncSource: () -> Unit,
): Boolean {
    fun current(): Boolean = currentGroupTitleRequest(state(), action) &&
        action.target.viewId == environment().viewId
    if (!available() || !current()) return false
    syncSource()
    return available() && current()
}
