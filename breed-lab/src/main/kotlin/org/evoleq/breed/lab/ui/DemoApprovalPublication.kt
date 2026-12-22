package org.evoleq.breed.lab.ui

import com.intellij.openapi.diagnostic.ControlFlowException
import com.intellij.openapi.diagnostic.Logger
import java.util.concurrent.CancellationException
import org.evoleq.breed.lab.Approval
import org.evoleq.breed.lab.ApprovalEffect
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
    val (_, effects) = fixture.approve(ApprovalRequested(approval, eventId))
    return interpretPublication(effects.iterator(), { publish(projectDemo(fixture.view())) })
}

private enum class Publication {
    NotRequested, Published, Refreshed, RefreshFailed
}

private tailrec fun interpretPublication(
    effects: Iterator<ApprovalEffect>,
    publish: () -> Unit,
    publication: Publication = Publication.NotRequested
): String {
    check(effects.hasNext()) { "Approval did not describe feedback" }
    when (val effect = effects.next()) {
        is ApprovalEffect.Commit -> error("Commit belongs to the fixture")
        ApprovalEffect.Publish -> {
            check(publication == Publication.NotRequested) { "Approval described multiple publications" }
            return interpretPublication(effects, publish, publishWithRecovery(publish))
        }
        is ApprovalEffect.Feedback -> {
            check(!effects.hasNext()) { "Approval feedback must be last" }
            return when (publication) {
                Publication.NotRequested, Publication.Published -> effect.message
                Publication.Refreshed -> "Demo approval recorded after refreshing the graph"
                Publication.RefreshFailed -> "Demo approval recorded, but the graph could not be refreshed"
            }
        }
    }
}

private fun publishWithRecovery(publish: () -> Unit): Publication {
    if (attemptPublication(publish).isSuccess) return Publication.Published
    return attemptPublication(publish).fold(
        onSuccess = { Publication.Refreshed },
        onFailure = { refreshFailure ->
            Logger.getInstance("org.evoleq.breed.lab.ui.DemoPanel")
                .warn("Demo approval was committed, but graph refresh failed", refreshFailure)
            Publication.RefreshFailed
        }
    )
}

private fun attemptPublication(publish: () -> Unit): Result<Unit> = try {
    Result.success(publish())
} catch (failure: Exception) {
    if (failure is CancellationException || failure is ControlFlowException) throw failure
    Result.failure(failure)
}
