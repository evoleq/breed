package org.evoleq.breed.archive.runner

import org.evoleq.breed.archive.*
import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties
import java.util.UUID

private val human = Participant("synthetic-owner", Role.HUMAN)
private val reviewer = Participant("synthetic-reviewer", Role.REVIEWER)
private val implementor = Participant("synthetic-implementor", Role.IMPLEMENTOR)
private fun genesis() = Cooperation.start("invented", listOf(human, reviewer, implementor))
/** Production path checks, but only freshly invented fixtures below an explicit test root. */
private class Fixture : AutoCloseable {
    val base = Path.of(System.getProperty("breed.continuous.testRoot"))
    val root = Files.createTempDirectory(Files.createDirectories(base), "breed77-invented-")
    fun dir(name: String) = Files.createDirectory(root.resolve(name), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val state = dir("state"); val missions = dir("missions"); val spool = dir("spool")
    val runtime = missions.resolve("new")
    val configuration = root.resolve("continuous.properties")
    val archiveConfig = root.resolve("archive.properties")
    val install = UUID.randomUUID(); val spoolId = UUID.randomUUID()
    fun properties(path: Path, fields: Map<String, String>) = Files.newBufferedWriter(path).use { writer -> Properties().apply { putAll(fields) }.store(writer, "Synthetic fixture only") }
    init {
        Files.writeString(state.resolve(".breed-continuous-id"), "$install\n")
        Files.writeString(spool.resolve(".breed-spool-id"), "$spoolId\n")
        properties(archiveConfig, mapOf("schema" to "1", "roots" to "1", "root.1.path" to missions.toString(),
            "spool.path" to spool.toString(), "spool.id" to spoolId.toString(), "spool.localPersistentConfirmed" to "true",
            "age.path" to root.resolve("age-not-invoked").toString(), "age.version" to "v1.4.0", "age.sha256" to "a".repeat(64),
            "age.recipients" to root.resolve("recipients-not-opened").toString(), "age.recipients.sha256" to "b".repeat(64),
            "destination.path" to root.resolve("destination-not-opened").toString()))
        properties(configuration, mapOf("schema" to "1", "stateRoot" to state.toString(), "installationId" to install.toString(),
            "missionRoot" to missions.toString(), "archiveConfig" to archiveConfig.toString(), "localPersistentConfirmed" to "true",
            "classification" to "SYNTHETIC", "classificationReason" to "Invented reviewed fixtures"))
    }
    fun open() = openArchivedMission(runtime, genesis(), "invented-project", configuration)
    fun registry() = ContinuousStore(ContinuousConfiguration.load(configuration))
    override fun close() { root.toFile().deleteRecursively() }
}
private fun optedInJournalIncludesClaimsUsageAndTerminal() = Fixture().use { f ->
    val opened = f.open(); val store = opened.store
    store.transact { Update(it, Unit) }
    store.transact { Update(it.copy(claim = Claim("invented-claim", 0, reviewer, "invented-runner")), Unit) }
    store.transact { Update(it.copy(usage = listOf(UsageRecord("invented-claim", 0, Role.REVIEWER, "invented-runner", DispatchOutcome.STARTED))), Unit) }
    store.transact {
        val state = (evolve(it.state, Event("invented", "invented-stop", 0, human, Command.Stop("Synthetic stop"))) as Transition.Applied).state
        Update(it.copy(state = state), Unit)
    }
    val registry = f.registry(); val reg = requireNotNull(registry.lookup(f.runtime)); val captures = registry.captures(reg)
    check(captures.size == 4 && captures.take(3).all { it.revision == 0L })
    check(captures.all { registry.state(it) == CaptureState.COMMITTED })
    check(f.open().store.transact { Update(it, it) }.state.phase == Phase.HALTED)
    check(registry.captures(reg).size == 4)
    check(opened.protectedPaths.containsAll(listOf(f.state, f.spool, f.archiveConfig)))
    check(!Files.exists(f.root.resolve("destination-not-opened")))
}
private fun legacyRuntimeAndDisabledIntegrationKeepOriginalBytes() = Fixture().use { f ->
    Files.createDirectory(f.runtime)
    val baseline = FileMissionStore(f.runtime, genesis()); baseline.transact { Update(it, Unit) }
    val bytes = Files.readAllBytes(f.runtime.resolve("mission.bin"))
    val opened = f.open()
    check(opened.capture == null && opened.notice?.contains("coverage gap") == true)
    opened.store.transact { Update(it, Unit) }
    check(bytes.contentEquals(Files.readAllBytes(f.runtime.resolve("mission.bin"))))
    check(f.registry().lookup(f.runtime) == null && !Files.exists(f.runtime.resolve(".breed-capture-required")))
    val off = f.missions.resolve("off")
    val unconfigured = openArchivedMission(off, genesis(), "invented-project", null)
    check(unconfigured.capture == null && unconfigured.notice == null)
    check(FileMissionStore::class.java.getConstructor(Path::class.java, Cooperation::class.java) != null)
}
private fun authoritativeRegistryAndMarkerPreventDowngrade() = Fixture().use { f ->
    val opened = f.open(); opened.store.transact { Update(it, Unit) }
    check(runCatching { FileMissionStore(f.runtime, genesis()) }.isFailure)
    Files.delete(f.runtime.resolve(".breed-capture-required"))
    check(runCatching { f.open() }.exceptionOrNull() is CaptureRecoveryRequired)
    check(f.registry().lookup(f.runtime) != null)
}
private fun brokenGlobalConfigNeverFallsBackToLegacy() = Fixture().use { f ->
    Files.createDirectory(f.runtime)
    Files.writeString(f.configuration, "schema=broken\n")
    check(runCatching { f.open() }.exceptionOrNull() is CaptureRecoveryRequired)
    check(!Files.exists(f.runtime.resolve("mission.bin")))
}
private fun prepareFailureLeavesJournalUnchangedAndConfirmationFailureRecovers() = Fixture().use { f ->
    val hooked = f.open(); val underlying = requireNotNull(hooked.capture)
    var failPrepare = false; var failConfirm = false
    val hook = object : LocalFileCapture {
        override fun recover(name: String, currentSha256: String?) = underlying.recover(name, currentSha256)
        override fun prepare(name: String, beforeSha256: String?, candidate: Path, revision: Long?, phase: String?): CaptureToken {
            if (failPrepare) error("invented failure before publication")
            return underlying.prepare(name, beforeSha256, candidate, revision, phase)
        }
        override fun committed(token: CaptureToken) { if (failConfirm) error("invented failure after publication"); underlying.committed(token) }
    }
    val store = FileMissionStore(f.runtime, genesis(), hook)
    store.transact { Update(it, Unit) }
    val original = Files.readAllBytes(f.runtime.resolve("mission.bin"))
    failPrepare = true
    check(runCatching { store.transact { Update(it.copy(claim = Claim("first", 0, reviewer, "invented")), Unit) } }.exceptionOrNull() is CapturePreparationFailed)
    check(original.contentEquals(Files.readAllBytes(f.runtime.resolve("mission.bin"))))
    failPrepare = false; failConfirm = true
    check(runCatching { store.transact { Update(it.copy(claim = Claim("second", 0, reviewer, "invented")), Unit) } }.exceptionOrNull() is CaptureConfirmationRequired)
    failConfirm = false
    val snapshot = f.open().store.transact { Update(it, it) }
    check(snapshot.claim?.id == "second")
    val registry = f.registry(); val captures = registry.captures(requireNotNull(registry.lookup(f.runtime)))
    check(captures.size == 2 && captures.all { registry.state(it) == CaptureState.COMMITTED })
}
private fun missingRejectedLockWithPublishedEvidenceBlocksReopen() = Fixture().use { f ->
    f.open()
    val registry = f.registry(); val reg = requireNotNull(registry.lookup(f.runtime))
    val folder = Files.createDirectory(f.runtime.resolve("rejected-replies"))
    val candidate = f.root.resolve("invented-evidence.txt"); Files.writeString(candidate, "Invented rejected reply")
    val record = registry.prepare(reg, "rejected-replies/one.txt", null, candidate)
    Files.copy(candidate, folder.resolve("one.txt"))
    check(runCatching { f.open() }.exceptionOrNull() is CaptureRecoveryRequired)
    check(registry.state(record) == CaptureState.PREPARED)
}
private fun supplementalPendingReconcilesUnderItsWriterLock() = Fixture().use { f ->
    f.open()
    val registry = f.registry(); val reg = requireNotNull(registry.lookup(f.runtime))
    val log = f.runtime.resolve("role-settings.log"); Files.writeString(log, "")
    val candidate = f.root.resolve("invented-log.txt"); Files.writeString(candidate, "Invented row\n")
    val record = registry.prepare(reg, "role-settings.log", localBytesHash(byteArrayOf()), candidate)
    Files.copy(candidate, log, StandardCopyOption.REPLACE_EXISTING)
    f.open()
    check(registry.state(record) == CaptureState.COMMITTED)
}
/** Direct codec/transaction contract only: no Runner loop, pilot, environment or application. */
private fun completedJournalTransitionIsCaptured() = Fixture().use { f ->
    val store = f.open().store
    fun persist(actor: Participant, command: (Cooperation) -> Command) = store.transact { snapshot ->
        val state = snapshot.state
        val next = (evolve(state, Event(state.mission, "invented-${state.revision}", state.revision, actor, command(state))) as Transition.Applied).state
        Update(snapshot.copy(state = next), next)
    }
    persist(reviewer) { Command.Propose("Invented independent plan") }
    persist(human) { Command.Approve(requireNotNull(it.reviewerPlan).id) }
    persist(implementor) { Command.Propose("Invented implementation plan") }
    persist(reviewer) { Command.Propose("Invented joint plan") }
    persist(implementor) { Command.Agree(requireNotNull(it.proposal).id) }
    persist(human) { Command.Approve(requireNotNull(it.proposal).id) }
    val evidence = Evidence("a".repeat(40), listOf("synthetic-component-check"))
    persist(implementor) { Command.Handover(evidence) }
    persist(reviewer) { Command.Review(evidence, true, "Invented accepted review") }
    check(persist(human) { Command.Approve(requireNotNull(it.review).id) }.phase == Phase.DONE)
    val registry = f.registry(); val records = registry.captures(requireNotNull(registry.lookup(f.runtime)))
    check(records.size == 9 && records.last().phase == "DONE" && records.all { registry.state(it) == CaptureState.COMMITTED })
}

fun main() {
    val checks = listOf(::optedInJournalIncludesClaimsUsageAndTerminal, ::legacyRuntimeAndDisabledIntegrationKeepOriginalBytes,
        ::authoritativeRegistryAndMarkerPreventDowngrade, ::brokenGlobalConfigNeverFallsBackToLegacy,
        ::prepareFailureLeavesJournalUnchangedAndConfirmationFailureRecovers, ::missingRejectedLockWithPublishedEvidenceBlocksReopen,
        ::supplementalPendingReconcilesUnderItsWriterLock, ::completedJournalTransitionIsCaptured)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS archive-runner: ${checks.size} synthetic adapter scenarios; no role or application started")
}
