package org.evoleq.breed.pilot

import org.evoleq.breed.versions.*
import org.evoleq.breed.archive.*
import java.nio.file.Files
import java.util.UUID

/** Pure local configuration helpers only: never calls pilot(), launches tools, or opens a real mission. */
private class ManagedConfigurationFixture : AutoCloseable {
    val root = Files.createTempDirectory("breed78-invented-policy-")
    val mission = UUID.randomUUID()
    val file = root.resolve("invented.properties")
    val instructions = root.resolve("instructions")
    val executable = root.resolve("invented-tool-NEVER-EXECUTE")
    val base = linkedMapOf(
        "project" to "invented-project", "mission" to "invented", "verificationContract" to "invented-contract",
        "runtimeDirectory" to root.resolve("missions/$mission").toString(), "repository" to root.resolve("repository-NOT-OPENED").toString(),
        "workspaceRoot" to root.resolve("workspaces-NOT-OPENED").toString(), "baseCommit" to "a".repeat(40), "implementationBranch" to "invented-branch",
        "reviewerInstructions" to instructions.toString(), "implementorInstructions" to instructions.toString(), "codexExecutable" to executable.toString(),
        "provider" to "codex", "model" to "invented-small", "effort" to "low", "codexModels" to "invented-small,invented-large",
        "reviewerLimit" to "codex:invented-large:high", "implementorLimit" to "codex:invented-large:high",
        "managedControlRoot" to root.resolve("control-NOT-OPENED").toString(), "managedMissionRoot" to root.resolve("missions").toString(),
        "managedCatalogRoot" to root.resolve("catalog-NOT-OPENED").toString(), "managedControlId" to UUID.randomUUID().toString(),
        "managedMissionRootId" to UUID.randomUUID().toString(), "managedMissionId" to mission.toString(), "managedCatalogId" to UUID.randomUUID().toString(),
        "managedApprovedReleases" to "a".repeat(64), "managedArchive" to "OFF", "managedLocalPersistentConfirmed" to "true")
    init { Files.writeString(instructions, "Invented instruction bytes, no private text"); Files.writeString(executable, "Invented tool bytes, NEVER EXECUTE") }
    fun load(change: Map<String, String> = emptyMap()): PilotConfiguration {
        Files.writeString(file, (base + change).entries.joinToString("\n") { "${it.key}=${it.value}" })
        return PilotConfiguration.load(file)
    }
    override fun close() { root.toFile().deleteRecursively() }
}
private fun profileFreezesPathsToolsAndInstructionsButNotAllowedDispatchChoice() = ManagedConfigurationFixture().use { f ->
    val original = f.load(); val profile = original.freezeManaged()
    val changed = f.load(mapOf("model" to "invented-large", "effort" to "high", "changeReason" to "Invented within-limit change"))
    check(profile.contentEquals(changed.freezeManaged()))
    val bound = PilotConfiguration.fromManaged(profile).withChoices(changed)
    check(bound.agent("reviewer").model == "invented-large" && bound.agent("implementor").effort == "high")
    check(bound.freezeManaged().contentEquals(profile))
    check(bound.managedTool(Provider.CODEX) == managedHash(Files.readAllBytes(f.executable)))
}
private fun driftedInstructionsBlockNewExecuteFrameButStoredOwnerContextSurvives() = ManagedConfigurationFixture().use { f ->
    val original = f.load().freezeManaged(); val owner = PilotConfiguration.fromManaged(original)
    Files.writeString(f.instructions, "Invented changed instructions")
    check(!f.load().freezeManaged().contentEquals(original))
    check(owner.instructions("reviewerInstructions") == "Invented instruction bytes, no private text")
    check(owner.initialCooperation().mission == "invented")
}
private fun mutableExecutableFailsImmediatelyBeforeUse() = ManagedConfigurationFixture().use { f ->
    val bound = PilotConfiguration.fromManaged(f.load().freezeManaged())
    Files.writeString(f.executable, "Invented tool drift")
    check(runCatching { bound.managedTool(Provider.CODEX) }.isFailure)
}
private fun withinLimitAndUnrestrictedChoicesRetainExistingRules() = ManagedConfigurationFixture().use { f ->
    val bounded = PilotConfiguration.fromManaged(f.load().freezeManaged()).withChoices(f.load(mapOf("model" to "invented-large", "effort" to "high")))
    check(bounded.agent("implementor").model == "invented-large")
    val above = bounded.withChoices(f.load(mapOf("model" to "invented-large", "effort" to "max")))
    check(runCatching { above.agent("implementor") }.isFailure)
    check(above.exception("implementor", "codex:invented-large:max").effort == "max")
    f.base.remove("implementorLimit"); val unrestricted = f.load(mapOf("model" to "invented-large", "effort" to "max"))
    check(PilotConfiguration.fromManaged(unrestricted.freezeManaged()).withChoices(unrestricted).agent("implementor").effort == "max")
}
private fun boundPolicyCannotBeChangedByPerDispatchChoices() = ManagedConfigurationFixture().use { f ->
    val original = f.load(); val bytes = original.freezeManaged()
    val changed = f.load(mapOf("reviewerLimit" to "codex:invented-small:low", "baseCommit" to "b".repeat(40)))
    check(!changed.freezeManaged().contentEquals(bytes))
    val bound = PilotConfiguration.fromManaged(bytes).withChoices(changed)
    check(bound.value("baseCommit") == "a".repeat(40))
    check(bound.limit("reviewer").toString().contains("invented-large"))
}
private fun relativeExecutionPathsAreResolvedBeforeRetainingProfile() = ManagedConfigurationFixture().use { f ->
    val config = f.load(mapOf("reviewerInstructions" to "instructions", "implementorInstructions" to "instructions", "codexExecutable" to "invented-tool-NEVER-EXECUTE"))
    val bound = PilotConfiguration.fromManaged(config.freezeManaged())
    check(bound.path("reviewerInstructions") == f.instructions && bound.path("codexExecutable") == f.executable)
}
private fun managedChoiceProjectionUsesReservedScratchAndExactSelection() = ManagedConfigurationFixture().use { f ->
    val config = f.load(); val profile = config.freezeManaged(); val bound = PilotConfiguration.fromManaged(profile).withChoices(config)
    val roots = ManagedRoots(config.path("managedControlRoot"), config.path("managedMissionRoot"),
        UUID.fromString(config.value("managedControlId")), UUID.fromString(config.value("managedMissionRootId")), true)
    ManagedFiles.mkdir(roots.control); ManagedFiles.mkdir(roots.missions); ManagedControl.provision(roots)
    val components = listOf("core", "workflow", "runner", "reply", "codex", "claude", "copilot", "pilot", "archive", "archive-runner", "versions")
    val manifest = ReleaseManifest(ReleaseMetadata("a".repeat(40), "invented", ReleaseOs.LINUX, ReleaseArch.AMD64),
        listOf(ReleaseFile("bin/pilot", 1, "a".repeat(64), true), ReleaseFile("bin/pilot.bat", 1, "b".repeat(64), false)) +
            components.map { ReleaseFile("lib/$it-0.1.jar", 1, "c".repeat(64), false) }, ReleaseProfile.MANAGED_LOCAL)
    val control = ManagedControl(roots, ManagedReleaseAuthority { _, _ -> manifest })
    control.setDefault(manifest.id, null)
    val factory = org.evoleq.breed.archive.runner.ManagedMissionFactory(control)
    factory.create(UUID.randomUUID(), f.mission, bound.initialCooperation(), profile, "invented", archiveRequired = false)
    factory.open(f.mission, bound.initialCooperation(), ManagedAccess.EXECUTE, managedHash(profile)) {
        org.evoleq.breed.runner.DispatchChoice("codex", "invented-small", "low", bound.managedTool(Provider.CODEX), bound.managedInstruction("reviewer"))
    }.use { session ->
        val reviewer = bound.initialCooperation().participants.getValue(org.evoleq.breed.core.Role.REVIEWER)
        val runner = org.evoleq.breed.runner.Runner(session.store, org.evoleq.breed.runner.Herd(
            org.evoleq.breed.runner.RunnerSpec("invented", reviewer, org.evoleq.breed.runner.reporting { task ->
                val choice = config.agent("reviewer")
                check(runCatching { recordManagedChoice(session, "reviewer", task.revision,
                    choice.copy(model = "invented-wrong"), null, java.time.Instant.EPOCH) }.isFailure)
                recordManagedChoice(session, "reviewer", task.revision, choice, null, java.time.Instant.EPOCH)
                check(Files.readString(session.lease.runtime.resolve("role-settings.log")).contains("invented-small"))
                check(ManagedFiles.names(control.scratch(session.lease.plan), 256).any { it.startsWith("write-") })
                org.evoleq.breed.runner.AgentOutput(org.evoleq.breed.core.Command.Propose("Invented plan"))
            })))
        check(runner.next() is org.evoleq.breed.runner.Tick.Advanced)
    }
}

private fun activeArchiveRoutePreservesSemanticConfigAndFrozenProfile() = ManagedConfigurationFixture().use { f ->
    val profile = f.load().freezeManaged()
    val root = f.root.resolve("new-route"); ManagedFiles.mkdir(root)
    val id = UUID.randomUUID()
    ManagedFiles.write(root.resolve(".breed-continuous-id"), "breed-managed-capture-root-2:$id\n".toByteArray())
    val rescue = RescueConfiguration(f.root.resolve("spool-NOT-OPENED"), UUID.randomUUID().toString(), true,
        AgeConfiguration(f.executable, "v1.4.0", "c".repeat(64), f.root.resolve("recipients-NOT-OPENED"), "d".repeat(64)))
    val original = ContinuousConfiguration(f.root.resolve("old-route-NOT-OPENED"), UUID.randomUUID(), f.root.resolve("missions"),
        InventoryConfiguration(InventoryRequest(listOf(SearchRoot(f.root.resolve("missions")))), f.root.resolve("local-archive-NOT-OPENED"), rescue),
        true, Classification.SYNTHETIC, "Invented configuration")
    val p = BirthPlan(UUID.randomUUID(), f.mission, UUID.randomUUID(), UUID.randomUUID(), "a".repeat(64), managedHash(profile),
        "b".repeat(64), "c".repeat(64), 1, "d".repeat(64), "explicit", List(8) { UUID.randomUUID() })
    val binding = ReadyBinding(p, UUID.randomUUID(), UUID.randomUUID(), "e".repeat(64), "1:1", "1:2", "1:3",
        ManagedActivation(f.root.resolve("transition-NOT-OPENED"), UUID.randomUUID(), UUID.randomUUID(), 2,
            "f".repeat(64), "a".repeat(64), "b".repeat(64), "c".repeat(64), "d".repeat(64), root.toString()))
    val effective = managedArchiveRoute(original, binding)
    check(effective.copy(stateRoot = original.stateRoot, installationId = original.installationId) == original)
    check(effective.installationId == id && effective.archive.destination == original.archive.destination)
    check(PilotConfiguration.fromManaged(profile).freezeManaged().contentEquals(profile))
    Files.writeString(root.resolve(".breed-continuous-id"), "breed-managed-capture-root-1:$id\n")
    check(runCatching { managedArchiveRoute(original, binding) }.isFailure)
}


private fun transitionOwnerAndNamespaceAreExtractedOnlyFromRetainedProfile() = ManagedConfigurationFixture().use { f ->
    val human = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val verifier = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    val b64 = java.util.Base64.getEncoder()
    val bytes = f.load(mapOf("authorityMode" to org.evoleq.breed.runner.SignedAuthority.MODE,
        "authorityHumanKey" to b64.encodeToString(human.public.encoded), "authorityVerifierKey" to b64.encodeToString(verifier.public.encoded))).freezeManaged()
    val bound = PilotConfiguration.fromManaged(bytes)
    val p = BirthPlan(UUID.randomUUID(), f.mission, UUID.randomUUID(), UUID.randomUUID(), "a".repeat(64), managedHash(bytes),
        "b".repeat(64), "c".repeat(64), 1, "OFF", "explicit", List(8) { UUID.randomUUID() })
    val binding = ReadyBinding(p, UUID.randomUUID(), UUID.randomUUID(), "OFF", "1:1", "1:2", "1:3")
    val namespace = bound.transitionNamespace(binding)
    check(namespace.repository == bound.path("repository") && namespace.ownerKey()!!.contentEquals(human.public.encoded))
    bound.transitionOwner().requirePolicy(human.public.encoded)
    check(runCatching { TransitionOwnerAuthority(null).requirePolicy(namespace.ownerKey()) }.isFailure)
    check(runCatching { bound.transitionOwner().requirePolicy(verifier.public.encoded) }.isFailure)
    f.load(mapOf("authorityHumanKey" to b64.encodeToString(verifier.public.encoded)))
    bound.transitionOwner().requirePolicy(human.public.encoded)
}

private fun provenanceEmbeddingProtectsOriginalLocatorsAndRejectsForeignHistoryBeforeOpening() = ManagedConfigurationFixture().use { f ->
    val archiveFile = f.root.resolve("archive.properties")
    val continuousFile = f.root.resolve("continuous.properties")
    val id = UUID.randomUUID(); val spoolId = UUID.randomUUID()
    Files.writeString(archiveFile, listOf("schema=1", "roots=1", "root.1.path=missions",
        "destination.path=original-destination-NOT-OPENED", "spool.path=original-spool-NOT-OPENED", "spool.id=$spoolId",
        "spool.localPersistentConfirmed=true", "age.path=original-age-NOT-EXECUTED", "age.version=v1.4.0",
        "age.sha256=${"a".repeat(64)}", "age.recipients=original-recipients-NOT-OPENED", "age.recipients.sha256=${"b".repeat(64)}").joinToString("\n"))
    Files.writeString(continuousFile, listOf("schema=1", "stateRoot=original-capture-NOT-OPENED", "installationId=$id",
        "missionRoot=missions", "archiveConfig=archive.properties", "localPersistentConfirmed=true",
        "classification=SYNTHETIC", "classificationReason=Invented").joinToString("\n"))
    val config = f.load(mapOf("managedArchiveConfig" to continuousFile.toString()))
    val profile = config.freezeManaged(); val bound = PilotConfiguration.fromManaged(profile)
    val original = ContinuousConfiguration.load(continuousFile)
    val protected = bound.provenanceProtectedPaths(original)
    val rescue = requireNotNull(original.archive.rescue)
    check(protected.containsAll(listOf(continuousFile, archiveFile, original.stateRoot, original.missionRoot,
        requireNotNull(original.archive.destination), rescue.spool, rescue.age.executable, rescue.age.recipients,
        f.file, f.instructions, f.executable)))
    val foreign = original.copy(stateRoot = f.root.resolve("foreign-history-NOT-OPENED"),
        archive = original.archive.copy(destination = f.root.resolve("substituted-destination-NOT-OPENED")))
    // The production helper uses this same original-locator projector, independently of supplied history.
    val roots = ManagedRoots(config.path("managedControlRoot"), config.path("managedMissionRoot"),
        UUID.fromString(config.value("managedControlId")), UUID.fromString(config.value("managedMissionRootId")), true)
    ManagedFiles.mkdir(roots.control); ManagedFiles.mkdir(roots.missions); ManagedControl.provision(roots)
    val components = listOf("core", "workflow", "runner", "reply", "codex", "claude", "copilot", "pilot", "archive", "archive-runner", "versions")
    val manifest = ReleaseManifest(ReleaseMetadata("a".repeat(40), "invented", ReleaseOs.LINUX, ReleaseArch.AMD64),
        listOf(ReleaseFile("bin/pilot", 1, "a".repeat(64), true), ReleaseFile("bin/pilot.bat", 1, "b".repeat(64), false)) +
            components.map { ReleaseFile("lib/$it-0.1.jar", 1, "c".repeat(64), false) }, ReleaseProfile.MANAGED_LOCAL)
    val control = ManagedControl(roots, ManagedReleaseAuthority { _, _ -> manifest }); control.setDefault(manifest.id, null)
    org.evoleq.breed.archive.runner.ManagedMissionFactory(control).create(UUID.randomUUID(), f.mission,
        bound.initialCooperation(), profile, "invented", archiveRequired = false)
    val failure = runCatching { ManagedPilotProvenance(control).request(foreign, f.mission, UUID.randomUUID(), UUID.randomUUID()) }.exceptionOrNull()
    check(failure is IllegalArgumentException) // Membership is rejected before a history-store I/O failure.
    check(!Files.exists(foreign.stateRoot) && !Files.exists(original.stateRoot) && !Files.exists(original.archive.destination))
}

fun main() {
    val checks = listOf(::profileFreezesPathsToolsAndInstructionsButNotAllowedDispatchChoice,
        ::driftedInstructionsBlockNewExecuteFrameButStoredOwnerContextSurvives, ::mutableExecutableFailsImmediatelyBeforeUse,
        ::withinLimitAndUnrestrictedChoicesRetainExistingRules, ::boundPolicyCannotBeChangedByPerDispatchChoices,
        ::relativeExecutionPathsAreResolvedBeforeRetainingProfile, ::managedChoiceProjectionUsesReservedScratchAndExactSelection, ::activeArchiveRoutePreservesSemanticConfigAndFrozenProfile, ::transitionOwnerAndNamespaceAreExtractedOnlyFromRetainedProfile,
        ::provenanceEmbeddingProtectsOriginalLocatorsAndRejectsForeignHistoryBeforeOpening)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS managed pilot configuration: ${checks.size} invented helper scenarios; no pilot()/provider/E2E")
}
