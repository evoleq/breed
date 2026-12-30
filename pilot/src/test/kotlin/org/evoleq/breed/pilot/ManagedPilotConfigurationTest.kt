package org.evoleq.breed.pilot

import org.evoleq.breed.versions.*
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
fun main() {
    val checks = listOf(::profileFreezesPathsToolsAndInstructionsButNotAllowedDispatchChoice,
        ::driftedInstructionsBlockNewExecuteFrameButStoredOwnerContextSurvives, ::mutableExecutableFailsImmediatelyBeforeUse,
        ::withinLimitAndUnrestrictedChoicesRetainExistingRules, ::boundPolicyCannotBeChangedByPerDispatchChoices,
        ::relativeExecutionPathsAreResolvedBeforeRetainingProfile, ::managedChoiceProjectionUsesReservedScratchAndExactSelection)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS managed pilot configuration: ${checks.size} invented helper scenarios; no pilot()/provider/E2E")
}
