package org.evoleq.breed.lab.ui

import com.intellij.openapi.diagnostic.ControlFlowException
import com.intellij.openapi.diagnostic.Logger
import java.util.concurrent.CancellationException
import org.evoleq.breed.lab.Approval
import org.evoleq.breed.core.Transition
import org.evoleq.breed.lab.ApprovalRequested
import org.evoleq.breed.lab.DemoGraph
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.projectDemo

internal fun publishDemoApproval(
    fixture: MissionFixture,
    approval: Approval,
    eventId: String,
    publish: (DemoGraph) -> Unit
): String {
    return when (val decision = fixture.approve(ApprovalRequested(approval, eventId))) {
        is Transition.Applied -> publishWithRecovery { publish(projectDemo(fixture.view())) }
        is Transition.Duplicate -> "Demo approval already delivered"
        is Transition.Rejected -> "Demo approval rejected: ${decision.reason}"
    }
}

private fun publishWithRecovery(replaceGraph: () -> Unit): String {
    if (attemptPublication(replaceGraph).isSuccess) return "Demo approval recorded"
    return attemptPublication(replaceGraph).fold(
        onSuccess = { "Demo approval recorded after refreshing the graph" },
        onFailure = { refreshFailure ->
            Logger.getInstance("org.evoleq.breed.lab.ui.DemoPanel")
                .warn("Demo approval was committed, but graph refresh failed", refreshFailure)
            "Demo approval recorded, but the graph could not be refreshed"
        }
    )
}

private fun attemptPublication(publish: () -> Unit): Result<Unit> = try {
    Result.success(publish())
} catch (failure: Exception) {
    if (failure is CancellationException || failure is ControlFlowException) throw failure
    Result.failure(failure)
}
