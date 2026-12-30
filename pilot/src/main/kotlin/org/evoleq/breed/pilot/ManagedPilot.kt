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
    val management = command in setOf("managed-provision", "managed-default", "managed-create")
    val executing = command in startingCommands
    val roots = ManagedRoots(caller.path("managedControlRoot"), caller.path("managedMissionRoot"),
        UUID.fromString(caller.value("managedControlId")), UUID.fromString(caller.value("managedMissionRootId")),
        caller.value("managedLocalPersistentConfirmed").toBooleanStrict())
    val mission = UUID.fromString(caller.value("managedMissionId"))
    if (management || executing) managedRequire(caller.runtimeDirectory == roots.missions.resolve(mission.toString()), ManagedCode.INVALID)
    if (management || executing) for (privateRoot in listOf(roots.control, roots.missions)) for (other in listOf(caller.path("managedCatalogRoot"), caller.path("repository"), caller.path("workspaceRoot")))
        managedRequire(!privateRoot.startsWith(other) && !other.startsWith(privateRoot), ManagedCode.UNSAFE)
    val archiveMode = caller.optional("managedArchive").orEmpty()
    if (management || executing) managedRequire(archiveMode in setOf("OFF", "REQUIRED"), ManagedCode.INVALID)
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
    // Locator roots are explicit Owner input. Recovery authority/settings come from the retained profile.
    var releaseSettings = caller
    var activeReleaseOverride: String? = null
    val control = ManagedControl(roots, ManagedReleaseAuthority { release, actual ->
        val config = releaseSettings
        val catalog = ReleaseCatalog(config.path("managedCatalogRoot"), UUID.fromString(config.value("managedCatalogId")), true)
        CatalogReleaseAuthority(ReleaseService(), catalog, (config.value("managedApprovedReleases").split(',').toSet() + listOfNotNull(activeReleaseOverride))).verify(release, actual)
    })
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
    if (command == "status" && control.observe(mission) == "FENCED") { print("FENCED"); return }
    val binding = control.binding(mission) ?: run {
        if (command == "status") { print(control.observe(mission)); return }
        throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED)
    }
    activeReleaseOverride = binding.activation?.release
    val bound = PilotConfiguration.fromManaged(control.profile(binding.plan))
    if (!executing) releaseSettings = bound
    if (command == "status" || command == "wake-at") {
        require(request.isEmpty()); control.observe(mission)
        val snapshot = ManagedJournal.decode(ManagedFiles.read(control.runtime(binding.plan).resolve("mission.bin"), ManagedJournal.MAX_BYTES),
            bound.initialCooperation(), mission, binding.plan.birth).snapshot
        if (command == "status") print(snapshot.output().render()) else snapshot.quotaWait?.let { print(it.retryAt.toString()) }
        return
    }
    managedRequire(command != "inventory", ManagedCode.UNSUPPORTED)
    val config = if (executing) {
        managedRequire(managedHash(caller.freezeManaged()) == binding.plan.profile, ManagedCode.DENIED)
        bound.withChoices(caller)
    } else bound
    val archive = if (binding.plan.archivePolicy == "OFF") null else ManagedContinuousStore(
        managedArchiveRoute(ContinuousConfiguration.load(bound.path("managedArchiveConfig")), binding), control)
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

/** The unchanged original config supplies semantic policy; only the authenticated active route is overlaid. */
internal fun managedArchiveRoute(original: ContinuousConfiguration, binding: ReadyBinding): ContinuousConfiguration {
    val a = binding.activation ?: return original
    managedRequire(a.archivePolicy != "OFF" && a.archiveRoute != "OFF")
    val root = java.nio.file.Path.of(a.archiveRoute)
    managedRequire(root.isAbsolute && root == root.normalize())
    val marker = ManagedFiles.read(root.resolve(".breed-continuous-id"), 128).toString(Charsets.UTF_8)
    val prefix = "breed-managed-capture-root-2:"
    managedRequire(marker.startsWith(prefix) && marker.endsWith("\n"))
    val id = UUID.fromString(marker.removePrefix(prefix).removeSuffix("\n"))
    return original.copy(stateRoot = root, installationId = id)
}
