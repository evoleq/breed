package org.evoleq.breed.pilot

import org.evoleq.breed.archive.*
import org.evoleq.breed.archive.runner.*
import org.evoleq.breed.runner.*
import org.evoleq.breed.versions.*
import java.util.UUID

/** Local Owner interface only. No new MCP tool or implicit conversion of a legacy configuration. */
internal fun managedPilot(args: List<String>, caller: PilotConfiguration, print: (String) -> Unit,
    run: (PilotConfiguration, ManagedMissionSession) -> Unit) {
    val command = args[1]; val request = args.drop(2)
    val roots = ManagedRoots(caller.path("managedControlRoot"), caller.path("managedMissionRoot"),
        UUID.fromString(caller.value("managedControlId")), UUID.fromString(caller.value("managedMissionRootId")),
        caller.value("managedLocalPersistentConfirmed").toBooleanStrict())
    val mission = UUID.fromString(caller.value("managedMissionId"))
    managedRequire(caller.runtimeDirectory == roots.missions.resolve(mission.toString()), ManagedCode.INVALID)
    for (privateRoot in listOf(roots.control, roots.missions)) for (other in listOf(caller.path("managedCatalogRoot"), caller.path("repository"), caller.path("workspaceRoot")))
        managedRequire(!privateRoot.startsWith(other) && !other.startsWith(privateRoot), ManagedCode.UNSAFE)
    val archiveMode = caller.value("managedArchive"); managedRequire(archiveMode in setOf("OFF", "REQUIRED"), ManagedCode.INVALID)
    fun archiveConfiguration() = ContinuousConfiguration.load(caller.path("managedArchiveConfig"))
    if (command == "managed-provision") {
        require(request.isEmpty())
        val config = if (archiveMode == "REQUIRED") archiveConfiguration() else null
        if (config != null) managedRequire(config.missionRoot == roots.missions &&
            listOf(roots.control, roots.missions).none { it.startsWith(config.stateRoot) || config.stateRoot.startsWith(it) }, ManagedCode.UNSAFE)
        ManagedControl.provision(roots)
        config?.let { ManagedContinuousStore.provision(it.stateRoot, it.installationId, it.localPersistentConfirmed) }
        print("PROVISIONED"); return
    }
    val catalog = ReleaseCatalog(caller.path("managedCatalogRoot"), UUID.fromString(caller.value("managedCatalogId")), true)
    val approved = caller.value("managedApprovedReleases").split(',').toSet()
    val control = ManagedControl(roots, CatalogReleaseAuthority(ReleaseService(), catalog, approved))
    if (command == "managed-default") {
        require(request.size == 2); control.setDefault(request[0], request[1].takeUnless { it == "NONE" }); print("DEFAULT_SET"); return
    }
    if (command == "managed-create") {
        require(request.size == 1)
        val archive = if (archiveMode == "REQUIRED") ManagedContinuousStore(archiveConfiguration(), control) else null
        ManagedMissionFactory(control, archive).create(UUID.fromString(request.single()), mission, caller.initialCooperation(),
            caller.freezeManaged(), caller.project, caller.optional("managedRelease"), archiveMode == "REQUIRED")
        print("READY"); return
    }
    val binding = control.binding(mission) ?: run {
        if (command == "status") { print(control.observe(mission)); return }
        throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED)
    }
    val bound = PilotConfiguration.fromManaged(control.profile(binding.plan))
    if (command == "status" || command == "wake-at") {
        require(request.isEmpty()); control.observe(mission)
        val snapshot = ManagedJournal.decode(ManagedFiles.read(control.runtime(binding.plan).resolve("mission.bin"), ManagedJournal.MAX_BYTES),
            bound.initialCooperation(), mission, binding.plan.birth).snapshot
        if (command == "status") print(snapshot.output().render()) else snapshot.quotaWait?.let { print(it.retryAt.toString()) }
        return
    }
    managedRequire(command != "inventory", ManagedCode.UNSUPPORTED)
    val executing = command in setOf("run", "run-read-only", "resume-due", "use-credits-once", "run-once-above-limit", "repeat-handover")
    val config = if (executing) {
        managedRequire(managedHash(caller.freezeManaged()) == binding.plan.profile, ManagedCode.DENIED)
        bound.withChoices(caller)
    } else bound
    val archive = if (binding.plan.archivePolicy == "OFF") null else ManagedContinuousStore(
        ContinuousConfiguration.load(bound.path("managedArchiveConfig")), control)
    val factory = ManagedMissionFactory(control, archive)
    val exception = if (command == "run-once-above-limit") {
        require(request.size == 4 && config.optional("authorityMode") == null && request[0] in setOf("reviewer", "implementor") && request[3].isNotBlank())
        request[0] to config.exception(request[0], request[2])
    } else null
    factory.open(mission, bound.initialCooperation(), if (executing) ManagedAccess.EXECUTE else ManagedAccess.OWNER_RECOVERY,
        if (executing) binding.plan.profile else null) { claim ->
        val role = claim.participant.role.name.lowercase()
        val choice = if (exception?.first == role) {
            require(claim.revision == request[1].toLong()); exception.second
        } else config.agent(role)
        DispatchChoice(choice.provider.id, choice.model, choice.effort ?: "unspecified", config.managedTool(choice.provider),
            config.managedInstruction(role), if (exception != null) "one turn above the limit: ${request[3]}" else config.optional("changeReason").orEmpty(),
            if (exception != null && exception.first == role) "$role:${claim.revision}:${request[3]}" else "NONE")
    }.use { session -> run(config, session) }
}
