package org.evoleq.breed.pilot

import org.evoleq.breed.archive.*
import org.evoleq.breed.versions.*
import java.util.UUID

/** Explicit Owner-local projection. No CLI/MCP/model transport, export or runtime mutation. */
class ManagedPilotProvenance(private val control: ManagedControl) {
    fun request(mission: UUID, registration: UUID, capture: UUID, originalProducerManifest: ByteArray? = null): ProvenanceRequest {
        val binding = requireNotNull(control.binding(mission))
        val bound = PilotConfiguration.fromManaged(control.profile(binding.plan))
        val original = ContinuousConfiguration.load(bound.path("managedArchiveConfig"))
        // Caller chooses the historical capture root explicitly through the overload below.
        return request(original, mission, registration, capture, originalProducerManifest)
    }
    fun request(historicalConfig: ContinuousConfiguration, mission: UUID, registration: UUID, capture: UUID,
        originalProducerManifest: ByteArray? = null): ProvenanceRequest {
        val binding = requireNotNull(control.binding(mission))
        val bound = PilotConfiguration.fromManaged(control.profile(binding.plan))
        val namespace = bound.transitionNamespace(binding)
        val allowed = listOf(ContinuousConfiguration.load(bound.path("managedArchiveConfig")).stateRoot) + managedCaptureLineagePaths(control, binding)
        require(historicalConfig.stateRoot in allowed)
        val history = ManagedCaptureHistory(historicalConfig, control)
        val boundary = ManagedProvenanceBoundary(binding.plan.profile, namespace.catalog, namespace.repository, namespace.workspaces,
            bound.sourceFiles + listOf("reviewerInstructions", "implementorInstructions").map(bound::path) +
                Provider.entries.filter { bound.optional(it.executableKey) != null }.map { bound.path(it.executableKey) })
        return history.provenance(registration, capture, boundary, originalProducerManifest).also {
            require(it.document().capture?.origin?.mission == mission)
        }
    }
}
