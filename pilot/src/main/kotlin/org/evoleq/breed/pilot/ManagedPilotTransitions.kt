package org.evoleq.breed.pilot

import org.evoleq.breed.archive.*
import org.evoleq.breed.runner.*
import org.evoleq.breed.versions.*
import java.util.Base64
import java.util.UUID

/** Explicit local embedding, never called by pilot(), an agent or an automatic update worker.
 * Mandatory host-proof adapters have no affirmative defaults. P0 supplies keys/namespace/config. */
class ManagedPilotTransitions(private val control: ManagedControl) {
    fun controller(mission: UUID, root: TransitionRoot, compatibility: TransitionCompatibility,
        drain: TransitionDrainAuthority, targetCapture: ContinuousConfiguration? = null): ManagedTransitionController {
        val binding = control.binding(mission) ?: throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED)
        val bound = PilotConfiguration.fromManaged(control.profile(binding.plan))
        val original = if (binding.archivePolicy == "OFF") null else
            managedArchiveRoute(ContinuousConfiguration.load(bound.path("managedArchiveConfig")), binding)
        managedRequire((original == null) == (targetCapture == null), ManagedCode.DENIED)
        return ManagedTransitionController(control, root,
            ManagedTransitionSource(control, bound.initialCooperation(), drain, bound.transitionNamespace(binding)),
            compatibility, bound.transitionOwner(), original?.let { ManagedTransitionArchive(control, it, requireNotNull(targetCapture)) })
    }
}

internal fun PilotConfiguration.transitionNamespace(binding: ReadyBinding): TransitionNamespace {
    managedRequire(managedHash(freezeManaged()) == binding.plan.profile, ManagedCode.DENIED)
    val archivePaths = if (binding.archivePolicy == "OFF") emptyList() else {
        val original = ContinuousConfiguration.load(path("managedArchiveConfig"))
        val rescue = requireNotNull(original.archive.rescue)
        listOfNotNull(original.stateRoot, original.source, original.archive.source, original.archive.destination,
            original.archive.delivery?.directory, rescue.spool, rescue.age.executable, rescue.age.recipients)
    }
    return TransitionNamespace(binding.plan.profile, path("managedCatalogRoot"), path("repository"), path("workspaceRoot"), boundHumanKey(),
        sourceFiles + archivePaths + listOf("reviewerInstructions", "implementorInstructions").map(::path) +
            Provider.entries.filter { optional(it.executableKey) != null }.map { path(it.executableKey) })
}
internal fun PilotConfiguration.transitionOwner(): TransitionOwnerAuthority = TransitionOwnerAuthority(boundHumanKey())
private fun PilotConfiguration.boundHumanKey(): ByteArray? {
    val mode = optional("authorityMode")
    if (mode == null) {
        managedRequire(optional("authorityHumanKey") == null && optional("authorityVerifierKey") == null, ManagedCode.DENIED)
        return null
    }
    managedRequire(mode == SignedAuthority.MODE, ManagedCode.DENIED)
    val human = Base64.getDecoder().decode(value("authorityHumanKey"))
    val verifier = Base64.getDecoder().decode(value("authorityVerifierKey"))
    managedRequire(!human.contentEquals(verifier), ManagedCode.DENIED)
    return human
}
