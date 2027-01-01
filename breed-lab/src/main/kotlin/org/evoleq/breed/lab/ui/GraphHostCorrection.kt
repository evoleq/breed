package org.evoleq.breed.lab.ui

/** Called only at the host publication boundary; null means no accepted install. */
internal fun selectionAfterGroupInstall(selection: GraphTarget?, installed: GraphPositionState?, visibleIds: Set<String>): GraphTarget? =
    if (installed != null && selection is GraphTarget.Group && selection.id !in visibleIds) null else selection

internal fun visibleGroupContext(target: GraphTarget, visibleIds: Set<String>): GraphTarget =
    if (target is GraphTarget.Group && target.id !in visibleIds) GraphTarget.Background else target

/** The host uses this projection for both rendering and proof observation. */
internal fun hostGraphFeedback(state: GraphPositionState, boundary: NodeDropProblem?, storage: String, rename: String?): String =
    if (state.groupTitleBusy()) {
        if (state.pendingGroupTitle?.uncertain == true) "Speicherstatus unklar · explizit Reload verwenden"
        else "Gruppentitel wird gespeichert …"
    } else if (boundary != null)
        graphFeedbackText(state, boundary, storage)
    else rename ?: graphFeedbackText(state, boundary, storage)

internal data class AdmittedGroupTitleReceipt(val intent: GroupTitleIntent, val outcome: GroupTitleOutcome)

/** A matching pending identity alone is insufficient: dispatch must have accepted its transition. */
internal fun admittedGroupTitleReceipt(before: GraphPositionState, after: GraphPositionState,
    action: GraphPositionAction.GroupTitleCompleted): AdmittedGroupTitleReceipt? {
    val expected = groupTitleStateAfterReceipt(before, action) ?: return null
    return if (after == expected && after != before) AdmittedGroupTitleReceipt(action.intent, action.outcome) else null
}

internal fun renameFeedbackAfterAction(message: String?, before: GraphPositionState, after: GraphPositionState, action: GraphPositionAction): String? =
    when {
        before.groupTitleBusy() || after.groupTitleBusy() -> message
        action is GraphPositionAction.GroupTitleCompleted -> message
        action is GraphPositionAction.RenameGroup -> message
        action is GraphPositionAction.Install -> if (before === after) message else null
        else -> null // A later position/assignment/creation operation owns feedback, even if rejected.
    }

/** Assignment callback admission, before reading the expected layout or performing effects. */
internal fun <T : Any> assignmentMenuAdmitted(origin: T, current: T?, capturedTarget: GraphTarget,
    visibleIds: Set<String>): Boolean =
    origin === current && (capturedTarget !is GraphTarget.Group || capturedTarget.id in visibleIds)

/** Feedback publication runs only inside the host's accepted Install transaction. */
internal fun publishInstalledLayoutFeedback(publish: (String, String?) -> Unit) {
    publish("Layout abgeglichen", null)
}

/** Feedback of one matching Reload receipt, published inside the host's receipt transaction.
 * Connection presentation shows a problem in its own row; other hosts have only the shared feedback line.
 * There the problem takes both channels, like a finished rename, so renameFeedbackAfterAction retires it
 * on the next operation. A saving or uncertain rename keeps its messages.
 */
internal fun publishReloadFeedback(receipt: GraphReloadState, state: GraphPositionState, installed: Boolean,
    connectionEnabled: Boolean, publish: (String, String?) -> Unit) {
    val problem = receipt.problem
    if (installed) publishInstalledLayoutFeedback(publish)
    else if (problem != null && !connectionEnabled && !state.groupTitleBusy()) publish(problem, problem)
}

/** Toolbar capability projection only; requestReload retains execution admission. */
internal fun hostReloadVisible(connectionEnabled: Boolean, titleEnabled: Boolean): Boolean = connectionEnabled || titleEnabled
