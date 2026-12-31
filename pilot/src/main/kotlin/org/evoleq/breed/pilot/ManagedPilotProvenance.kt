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
        val original = ContinuousConfiguration.load(bound.path("managedArchiveConfig"))
        val allowed = listOf(original.stateRoot) + managedCaptureLineagePaths(control, binding)
        require(historicalConfig.stateRoot in allowed)
        val history = ManagedCaptureHistory(historicalConfig, control)
        val boundary = ManagedProvenanceBoundary(binding.plan.profile, namespace.catalog, namespace.repository, namespace.workspaces,
            bound.provenanceProtectedPaths(original))
        return history.provenance(registration, capture, boundary, originalProducerManifest).also {
            require(it.document().capture?.origin?.mission == mission)
        }
    }
}

/** Preserve original P0 locators even where a historical generation has only a partial config seal. */
internal fun PilotConfiguration.provenanceProtectedPaths(original: ContinuousConfiguration): List<java.nio.file.Path> {
    val rescue = requireNotNull(original.archive.rescue)
    return sourceFiles + listOf("reviewerInstructions", "implementorInstructions").map(::path) +
        Provider.entries.filter { optional(it.executableKey) != null }.map { path(it.executableKey) } +
        listOfNotNull(original.stateRoot, original.missionRoot, original.source, original.archive.source,
            original.archive.destination, original.archive.delivery?.directory, rescue.spool, rescue.age.executable, rescue.age.recipients)
}
