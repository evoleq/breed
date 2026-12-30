package org.evoleq.breed.archive

import org.evoleq.breed.archive.runner.*
import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import org.evoleq.breed.versions.*
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Invented in-process component contracts only. No pilot(), CLI, installed release, provider or delivery. */
internal class ManagedFixture(val limits: ManagedLimits = ManagedLimits(), val captures: ContinuousLimits = ContinuousLimits()) : AutoCloseable {
    val root = Files.createTempDirectory("breed78-invented-managed-")
    fun dir(name: String): Path = Files.createDirectory(root.resolve(name), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val missions = dir("missions"); val controls = dir("control"); val outbox = dir("outbox"); val spool = dir("spool")
    val roots = ManagedRoots(controls, missions, UUID.randomUUID(), UUID.randomUUID(), true)
    val mission = UUID.randomUUID(); val request = UUID.randomUUID()
    val human = Participant("invented-owner", Role.HUMAN)
    val reviewer = Participant("invented-reviewer", Role.REVIEWER)
    val implementor = Participant("invented-implementor", Role.IMPLEMENTOR)
    val genesis = Cooperation.start("invented-mission", listOf(human, reviewer, implementor))
    val profile = "Invented immutable profile; no private data".toByteArray()
    val a = manifest("invented-A"); val b = manifest("invented-B")
    val c = manifest("invented-C", ReleaseProfile.MANAGED_SWITCH); val d = manifest("invented-D", ReleaseProfile.MANAGED_SWITCH)
    val verified = mutableListOf<Pair<String, Boolean>>()
    var deny = false
    var denyExecuting = false
    val control: ManagedControl
    val config: ContinuousConfiguration
    init {
        ManagedControl.provision(roots)
        // Explicit fake authority exercises consumers; it is NOT artifact/execution identity evidence.
        control = ManagedControl(roots, ManagedReleaseAuthority { id, executing ->
            check(!deny); verified += id to executing
            managedRequire(!executing || !denyExecuting, ManagedCode.DENIED)
            listOf(a, b, c, d).single { it.id == id }
        }, limits)
        control.setDefault(a.id, null)
        val id = UUID.randomUUID()
        ManagedContinuousStore.provision(outbox, id, true)
        val age = AgeConfiguration(root.resolve("cipher-NOT-INVOKED"), "v1.4.0", "a".repeat(64), root.resolve("recipients-NOT-OPENED"), "b".repeat(64))
        val inventory = InventoryConfiguration(InventoryRequest(listOf(SearchRoot(missions))), root.resolve("destination-NOT-OPENED"),
            RescueConfiguration(spool, UUID.randomUUID().toString(), true, age))
        config = ContinuousConfiguration(outbox, id, missions, inventory, true, Classification.SYNTHETIC, "Entirely invented fixtures", "wrong-global-version", captures)
    }
    fun archive(hook: (String) -> Unit = {}) = ManagedContinuousStore(config, control, true, hook)
    fun factory(required: Boolean = true, birth: (ManagedBirthStep) -> Unit = {}, capture: (String) -> Unit = {}) =
        ManagedMissionFactory(control, if (required) archive(capture) else null, birth)
    fun create(required: Boolean = true, birth: (ManagedBirthStep) -> Unit = {}, capture: (String) -> Unit = {}) =
        factory(required, birth, capture).create(request, mission, genesis, profile, "invented-project", archiveRequired = required)
    fun choice(model: String = "invented-small") = DispatchChoice("invented-provider", model, "low", "c".repeat(64), "d".repeat(64))
    fun open(required: Boolean = true, owner: Boolean = false, choose: (Claim) -> DispatchChoice = { choice() }) =
        factory(required).open(mission, genesis, if (owner) ManagedAccess.OWNER_RECOVERY else ManagedAccess.EXECUTE,
            if (owner) null else managedHash(profile), choose)
    fun manifest(label: String, profile: ReleaseProfile = ReleaseProfile.MANAGED_LOCAL): ReleaseManifest {
        val components = listOf("core", "workflow", "runner", "reply", "codex", "claude", "copilot", "pilot", "archive", "archive-runner", "versions")
        val files = listOf(ReleaseFile("bin/pilot", 1, "a".repeat(64), true), ReleaseFile("bin/pilot.bat", 1, "b".repeat(64), false)) +
            components.map { ReleaseFile("lib/$it-0.1.jar", 1, "c".repeat(64), false) }
        return ReleaseManifest(ReleaseMetadata("a".repeat(40), label, ReleaseOs.LINUX, ReleaseArch.AMD64), files, profile)
    }
    override fun close() { root.toFile().deleteRecursively() }
}
private fun failure(action: () -> Any?): Throwable = requireNotNull(runCatching(action).exceptionOrNull()) { "Expected refusal" }

private fun fullEnvelopeAndVerifiedInitialCapturePrecedeOnlyReady() = ManagedFixture().use { f ->
    val observed = mutableListOf<ManagedBirthStep>()
    val initialRegistry = f.archive()
    val ready = f.create(birth = { step ->
        observed += step
        val p = f.control.plan(f.request)!!
        if (step < ManagedBirthStep.READY) check(f.control.binding(f.mission) == null)
        if (step == ManagedBirthStep.RUNTIME_PUBLISHED) {
            check(Files.size(f.control.runtime(p).resolve("mission.bin")) > 0)
            failure { FileMissionStore(f.control.runtime(p), f.genesis) }
            check(f.control.observe(f.mission) == "BOOTSTRAP_PENDING")
        }
        if (step == ManagedBirthStep.INITIAL_CONFIRMED) {
            val registry = initialRegistry; val reg = registry.store.registration(p.registration)
            val initial = registry.store.captures(reg).single()
            check(initial.origin?.release == f.a.id && initial.breedVersion != "wrong-global-version")
            check(ContinuousWorker(registry.store).status(reg).single().archival == "BOOTSTRAP_PENDING")
            failure { ContinuousWorker(registry.store).plan(reg, initial.id) }
        }
    })
    check(observed.last() == ManagedBirthStep.READY && ready.plan.release == f.a.id)
    val registry = f.archive(); registry.validateReady(ready)
    val reg = registry.store.registration(ready.plan.registration); val initial = registry.store.captures(reg).single()
    check(registry.store.state(initial) == CaptureState.COMMITTED)
    check(ManagedFiles.read(registry.store.payload(initial), MANAGED_OBJECT_BYTES).contentEquals(ManagedFiles.read(f.control.runtime(ready.plan).resolve("mission.bin"), MANAGED_OBJECT_BYTES)))
    check(!Files.exists(f.root.resolve("destination-NOT-OPENED")))
}
private fun everyBirthDurableEdgeResumesSameRequestWithoutDefaultReselection() {
    for (edge in ManagedBirthStep.entries) ManagedFixture().use { f ->
        var hit = false
        failure { f.create(birth = { if (it == edge && !hit) { hit = true; error("Invented interruption") } }) }
        check(hit)
        val before = f.control.plan(f.request)!!
        f.control.setDefault(f.b.id, f.control.default().second)
        val result = f.create()
        check(result.plan == before && result.plan.release == f.a.id)
        check(f.archive().store.captures(f.archive().store.registration(before.registration)).size == 1)
    }
}
private fun eachCaptureSubedgeResumesOneInitialCapture() {
    for (edge in listOf("RESERVED", "BLOB", "DESCRIPTOR", "PREPARED", "COMMITTED")) ManagedFixture().use { f ->
        var hit = false
        failure { f.create(capture = { if (it == edge && !hit) { hit = true; error("Invented capture interruption") } }) }
        check(hit && f.control.binding(f.mission) == null)
        val p = f.control.plan(f.request)!!
        val ready = f.create(); check(ready.plan == p)
        val registry = f.archive(); val initial = registry.store.captures(registry.store.registration(p.registration)).single()
        check(registry.store.state(initial) == CaptureState.COMMITTED)
    }
}
private fun partialInitialBlobRetainedAndReservedSequenceNeverReused() = ManagedFixture().use { f ->
    var interrupted = false
    failure { f.create(capture = { if (it == "RESERVED" && !interrupted) { interrupted = true; error("Invented") } }) }
    val plan = f.control.plan(f.request)!!
    val failed = f.outbox.resolve("blobs/${plan.captureAttempts.first()}.bin")
    ManagedFiles.write(failed, "partial invented bytes".toByteArray())
    val ready = f.create(); val registry = f.archive()
    val capture = registry.store.captures(registry.store.registration(plan.registration)).single()
    check(capture.sequence == 2L && capture.id != plan.captureAttempts.first())
    check(Files.readString(failed) == "partial invented bytes")
    check(ready.initialCapture == managedHash(registry.store.encode(capture)))
}
private fun partialDescriptorBeforePreparedIsRetainedAndAbandoned() = ManagedFixture().use { f ->
    failure { f.create(capture = { if (it == "BLOB") error("Invented") }) }
    val p = f.control.plan(f.request)!!
    val bad = f.outbox.resolve("captures/${p.captureAttempts.first()}.txt")
    ManagedFiles.write(bad, "partial".toByteArray())
    f.create()
    check(Files.readString(bad) == "partial")
    check(f.archive().store.captures(f.archive().store.registration(p.registration)).single().sequence == 2L)
}
private fun canonicalPreparedCorruptionBlocksWithoutNewCaptureOrReady() = ManagedFixture().use { f ->
    failure { f.create(capture = { if (it == "PREPARED") error("Invented") }) }
    val p = f.control.plan(f.request)!!; val registry = f.archive(); val reg = registry.store.registration(p.registration)
    val c = registry.store.captures(reg).single()
    Files.write(registry.store.payload(c), "invented corruption".toByteArray())
    failure { f.create() }
    check(f.control.binding(f.mission) == null && registry.store.captures(reg).size == 1)
}
private fun existingRuntimeAndWrongRequestNeverAdoptedOrOverwritten() = ManagedFixture().use { f ->
    val occupied = f.missions.resolve(f.mission.toString()); Files.createDirectory(occupied); Files.writeString(occupied.resolve("foreign"), "invented")
    failure { f.create() }
    check(Files.readString(occupied.resolve("foreign")) == "invented" && f.control.plan(f.request) == null)
}
private fun oneStableStageAndLockSurvivePartialPayloadAndPublication() = ManagedFixture().use { f ->
    failure { f.create(birth = { if (it == ManagedBirthStep.STAGE) error("Invented") }) }
    val p = f.control.plan(f.request)!!; val inode = ManagedFiles.key(f.control.stage(p).resolve("mission.lock"))
    ManagedFiles.write(f.control.scratch(p).resolve("mission.bin.pending-0"), "partial".toByteArray())
    f.create()
    check(ManagedFiles.key(f.control.runtime(p).resolve("mission.lock")) == inode)
    check(Files.readString(f.control.scratch(p).resolve("mission.bin.pending-0")) == "partial")
    check(!Files.exists(f.control.stage(p)))
}
private fun archiveOffIsExplicitAndRequiredNeverDowngrades() {
    ManagedFixture().use { f -> val b = f.create(false); check(b.initialCapture == "OFF" && b.plan.archivePolicy == "OFF"); f.open(false).use { it.store.transact { s -> Update(s, Unit) } } }
    ManagedFixture().use { f ->
        failure { f.create(birth = { if (it == ManagedBirthStep.RUNTIME_PUBLISHED) error("Invented") }) }
        failure { f.create(false) }; check(f.control.binding(f.mission) == null)
    }
}
private fun unknownHeaderRejectsOldPureDecoderAndMissingManagedRootCannotInitialize() = ManagedFixture().use { f ->
    val ready = f.create(); val runtime = f.control.runtime(ready.plan)
    failure { decodeMissionSnapshot(Files.newInputStream(runtime.resolve("mission.bin")), f.genesis) }
    Files.delete(runtime.resolve("mission.bin")); failure { f.open() }; failure { FileMissionStore(runtime, f.genesis) }
    check(!Files.exists(runtime.resolve("mission.bin")))
    val other = f.missions.resolve(UUID.randomUUID().toString()); failure { FileMissionStore(other, f.genesis) }; check(!Files.exists(other))
}
private fun newRootFloorRejectsLegacyAllocatorBeforeWrites() = ManagedFixture().use { f ->
    failure { ContinuousStore(f.config, true) }
    check(ManagedFiles.names(f.outbox, 1) == listOf(".breed-continuous-id"))
}
private fun selectionAndClaimAreOneCapturedEnvelopeBeforeFakeEffect() = ManagedFixture().use { f ->
    val ready = f.create(); var effects = 0
    f.open().use { s ->
        val runner = Runner(s.store, Herd(RunnerSpec("invented", f.reviewer, reporting { task ->
            effects++
            val current = ManagedJournal.decode(ManagedFiles.read(s.lease.runtime.resolve("mission.bin"), ManagedJournal.MAX_BYTES), f.genesis, f.mission, ready.plan.birth)
            check(current.snapshot.claim != null && current.snapshot.usage.single().outcome == DispatchOutcome.STARTED)
            check(s.context.currentChoice("REVIEWER", task.revision).model == "invented-small")
            val registry = f.archive(); val captures = registry.store.captures(registry.store.registration(ready.plan.registration))
            check(captures.last().origin?.selection == current.selectionHash && registry.store.state(captures.last()) == CaptureState.COMMITTED)
            AgentOutput(Command.Propose("Invented independent plan"))
        })))
        check(runner.next() is Tick.Advanced && effects == 1)
        check(runner.status().claim == null)
    }
    check(f.create().plan == ready.plan) // Lost birth acknowledgement AFTER legitimate journal changes never resets H0.
}
private fun ownerStopReachesShortLockDuringFakeProviderAndStaleCallbacksRefuse() = ManagedFixture().use { f ->
    f.create(); val session = f.open(); val active = session.store
    val runner = Runner(active, Herd(RunnerSpec("invented", f.reviewer, reporting {
        f.open(owner = true).use { owner ->
            val stop = Runner(owner.store, Herd())
            check(stop.human(Event(f.genesis.mission, "invented-stop", 0, f.human, Command.Stop("Invented Owner stop"))) is Transition.Applied)
        }
        AgentOutput(Command.Propose("Invented late plan"))
    })))
    check(runner.next() is Tick.Revoked)
    session.close(); failure { active.transact { Update(it, Unit) } }
}
private fun failedClaimConfirmationNeverRunsFakeEffectOrRetriesIt() = ManagedFixture().use { f ->
    val ready = f.create(); var effects = 0
    // Component interposition exercises real store order, not a provider process.
    val lease = f.control.lease(f.mission, ManagedAccess.EXECUTE, managedHash(f.profile))
    val ctx = ManagedStoreContext(lease, { f.choice() })
    val registry = f.archive()
    val capture = object : LocalFileCapture {
        override fun recover(name: String, currentSha256: String?) = registry.recover(lease, name, currentSha256)
        override fun prepare(name: String, beforeSha256: String?, candidate: Path, revision: Long?, phase: String?) =
            CaptureToken(registry.prepare(lease, name, beforeSha256, candidate, ctx.origin(name), revision, phase).id.toString())
        override fun committed(token: CaptureToken) { error("Invented lost confirmation") }
    }
    val runner = Runner(FileMissionStore(lease.runtime, f.genesis, capture, ctx), Herd(RunnerSpec("invented", f.reviewer, reporting {
        effects++; AgentOutput(Command.Propose("Never reached"))
    })))
    failure { runner.next() }; check(effects == 0); lease.close()
    f.open().use { s -> val r = Runner(s.store, Herd()); check(r.status().claim != null); check(r.next() is Tick.Pending) }
    check(f.control.binding(f.mission) == ready)
}
private fun rejectedReportIsBoundBeforeOutcomeAndBlocksAnotherSharedCaller() = ManagedFixture().use { f ->
    f.create(); f.open().use { s ->
        val runner = Runner(s.store, Herd(RunnerSpec("invented", f.reviewer, reporting { AgentOutput(Command.Agree("invented-invalid"),
            messages = listOf(Message(Role.IMPLEMENTOR, "Invented retained message")),
            codeSelections = listOf(CodeSelection("Example.kt", 1, 2, CodeAspect.entries.first(), "Invented selection"))) })))
        check(runner.next() is Tick.Blocked)
        f.open().use { other -> failure { other.store.transact { Update(it, Unit) } } }
        val required = ManagedFiles.names(f.control.home(f.mission).resolve("supplemental"), 10).single { it.endsWith(".required") }
        val id = required.removeSuffix(".required")
        failure { s.context.completeRejected(id, null) }
        check(!Files.exists(f.control.home(f.mission).resolve("supplemental/$id.done")))
        check(!Files.exists(s.lease.runtime.resolve("rejected-replies/$id.txt")))
        s.context.completeRejected(id, s.capture)
        val text = Files.readString(s.lease.runtime.resolve("rejected-replies/$id.txt"))
        check(listOf("NOT ACCEPTED.", "Reason:", "invented-invalid", "Invented retained message", "Example.kt:1-2").all { it in text })
        val registry = f.archive().store; val report = registry.captures(registry.registration(s.lease.plan.registration)).single { it.name == "rejected-replies/$id.txt" }
        check(report.after == managedHash(text.toByteArray()) && registry.state(report) == CaptureState.COMMITTED)
        f.open().use { other -> check(other.store.transact { Update(it, it) }.claim?.id == id) }
    }
}
private fun selectionQuotaDoesNotConsumeEmergencyOwnerStopBudget() = ManagedFixture(ManagedLimits(selections = 1, writes = 2)).use { f ->
    f.create(false)
    f.open(false).use { s ->
        val r = Runner(s.store, Herd(RunnerSpec("invented", f.reviewer, reporting { AgentOutput(Command.Propose("Invented")) })))
        check(r.next() is Tick.Advanced)
        failure { s.lease.producer { s.lease.selection("second", "invented".toByteArray()) } }
    }
    f.open(false, owner = true).use { s ->
        check(Runner(s.store, Herd()).human(Event(f.genesis.mission, "stop", 1, f.human, Command.Stop("Synthetic stop"))) is Transition.Applied)
    }
}
private fun leaseRefcountDoesNotDropAnotherHolderOrAllowExclusiveBirth() = ManagedFixture().use { f ->
    val b = f.create(false); val a = f.open(false); val second = f.open(false)
    a.close(); second.lease.validate()
    failure { f.control.exclusiveBirth(b.plan) { error("Must not enter") } }
    second.close(); f.control.exclusiveBirth(b.plan) { b }
}
private fun rootAndSnapshotBudgetFailBeforeBirthOrPublication() {
    check(runCatching { ManagedLimits(controlBytes = 1) }.isFailure)
    ManagedFixture(ManagedLimits(controlBytes = 1_048_576)).use { f -> failure { f.create() }; check(f.control.plan(f.request) == null && !Files.exists(f.missions.resolve(f.mission.toString()))) }
    ManagedFixture(captures = ContinuousLimits(maxStoredBytes = 1)).use { f -> failure { f.create() }; check(f.control.binding(f.mission) == null && !Files.exists(f.missions.resolve(f.mission.toString()))) }
}
private fun orphanSelectionCannotClaimSuccessOrStartAnEffect() = ManagedFixture(ManagedLimits(selections = 1)).use { f ->
    f.create(false); var effects = 0
    f.open(false).use { session ->
        val broken = object : MissionStore by session.store { override fun startTurn(dispatchId: String): AutoCloseable = error("Invented turnlock failure after S") }
        val runner = Runner(broken, Herd(RunnerSpec("invented", f.reviewer, reporting { effects++; AgentOutput(Command.Propose("Never reached")) })))
        failure { runner.next() }; check(effects == 0 && runner.status().claim == null)
        check(ManagedFiles.names(f.control.home(f.mission).resolve("selections"), 10).single().endsWith(".selection"))
        failure { runner.next() }; check(effects == 0)
    }
}
private fun preparedButUnpublishedClaimReconcilesWithoutEffect() = ManagedFixture().use { f ->
    val birth = f.create(); var effects = 0
    val lease = f.control.lease(f.mission, ManagedAccess.EXECUTE, managedHash(f.profile))
    val context = ManagedStoreContext(lease, { f.choice() })
    val archive = f.archive()
    val capture = object : LocalFileCapture {
        override fun recover(name: String, currentSha256: String?) = archive.recover(lease, name, currentSha256)
        override fun prepare(name: String, beforeSha256: String?, candidate: Path, revision: Long?, phase: String?): CaptureToken {
            archive.prepare(lease, name, beforeSha256, candidate, context.origin(name), revision, phase)
            error("Invented failure after Prepared before journal publish")
        }
        override fun committed(token: CaptureToken) = error("Must not confirm")
    }
    val store = FileMissionStore(lease.runtime, f.genesis, capture, context)
    val r = Runner(store, Herd(RunnerSpec("invented", f.reviewer, reporting { effects++; AgentOutput(Command.Propose("Never reached")) })))
    failure { r.next() }; check(effects == 0); lease.close()
    f.open().use { session -> check(Runner(session.store, Herd()).status().claim == null) }
    val records = archive.store.captures(archive.store.registration(birth.plan.registration))
    check(records.size == 2 && archive.store.state(records.last()) == CaptureState.NOT_COMMITTED)
}
private fun parallelPinnedMissionsKeepActualOriginsAcrossDefaultChange() = ManagedFixture().use { f ->
    val a = f.create(); val before = ManagedFiles.read(f.control.runtime(a.plan).resolve("mission.bin"), ManagedJournal.MAX_BYTES)
    f.control.setDefault(f.b.id, f.control.default().second)
    val m = UUID.randomUUID(); val q = UUID.randomUUID()
    val g = Cooperation.start("invented-second", listOf(f.human, f.reviewer, f.implementor))
    val b = f.factory().create(q, m, g, f.profile, "invented-project", archiveRequired = true)
    check(b.plan.release == f.b.id && f.control.binding(f.mission) == a)
    check(ManagedFiles.read(f.control.runtime(a.plan).resolve("mission.bin"), ManagedJournal.MAX_BYTES).contentEquals(before))
    f.open().use { session ->
        val r = Runner(session.store, Herd(RunnerSpec("invented-A", f.reviewer, reporting { AgentOutput(Command.Propose("Invented A")) })))
        check(r.next() is Tick.Advanced)
    }
    f.factory().open(m, g, ManagedAccess.EXECUTE, managedHash(f.profile)) { f.choice("invented-other") }.use { session ->
        val r = Runner(session.store, Herd(RunnerSpec("invented-B", f.reviewer, reporting { AgentOutput(Command.Propose("Invented B")) })))
        check(r.next() is Tick.Advanced)
    }
    val registry = f.archive().store
    val ac = registry.captures(registry.registration(a.plan.registration)); val bc = registry.captures(registry.registration(b.plan.registration))
    check(ac.all { it.origin?.release == f.a.id } && bc.all { it.origin?.release == f.b.id })
    check((ac + bc).map { it.sequence }.distinct().size == ac.size + bc.size)
}
private fun birthRejectsUnattestedExecutingImageBeforeMissionEffects() = ManagedFixture().use { f ->
    f.denyExecuting = true
    failure { f.create() }
    check(f.control.plan(f.request) == null && !Files.exists(f.control.home(f.mission)) && !Files.exists(f.missions.resolve(f.mission.toString())))
    check(ManagedFiles.names(f.outbox.resolve("enrollments"), 1).isEmpty())
    f.denyExecuting = false; val b = f.create()
    check(f.verified.any { it == b.plan.release to true })
    f.denyExecuting = true; failure { f.create() }
}
private fun replacedOrMissingStableLocksNeverGetRecreatedOrReadmitted() {
    for (name in listOf("admission.lock", "producer.lock", "mission.lock")) ManagedFixture().use { f ->
        val b = f.create(false); val s = f.open(false)
        val path = if (name == "mission.lock") f.control.runtime(b.plan).resolve(name) else f.control.home(f.mission).resolve(name)
        Files.move(path, path.resolveSibling("retained-$name"))
        failure { s.lease.validate() }; failure { f.open(false) }; failure { f.create(false) }
        check(!Files.exists(path))
        ManagedFiles.write(path, byteArrayOf())
        failure { s.lease.validate() }; failure { f.open(false) }; failure { f.create(false) }
        s.close()
    }
}
private fun sameJvmSharedReuseChecksHeldLockIdentityWithoutAnotherDescriptor() = ManagedFixture().use { f ->
    val path = f.controls.resolve("invented-shared.lock")
    val first = ManagedLocks.acquire(path, true)
    Files.move(path, path.resolveSibling("retained-shared.lock")); ManagedFiles.write(path, byteArrayOf())
    failure { ManagedLocks.acquire(path, true) }
    first.close()
}
private fun offRejectedRecoveryStillUsesReadableExactTextWithoutCapture() = ManagedFixture().use { f ->
    f.create(false)
    f.open(false).use { s ->
        val r = Runner(s.store, Herd(RunnerSpec("invented", f.reviewer, reporting { AgentOutput(Command.Agree("invented-invalid")) })), rejectedReplies = s.rejectedReplies)
        check(r.next() is Tick.Blocked)
        val snapshot = r.status(); val id = snapshot.claim!!.id
        check(Files.readString(s.lease.runtime.resolve("rejected-replies/$id.txt")).startsWith("NOT ACCEPTED."))
    }
}
private fun orphanCanonicalRequestsAndPartialRequestsConsumeBirthQuota() = ManagedFixture(ManagedLimits(births = 1)).use { f ->
    // Invented interruption between canonical plan publication and reservation: retain the authentic plan only.
    failure { f.create(false, birth = { if (it == ManagedBirthStep.RESERVED) error("Invented interruption") }) }
    val p = f.control.plan(f.request)!!
    f.control.home(p.mission).toFile().deleteRecursively() // test-owned fault injection only
    val other = UUID.randomUUID()
    failure { f.factory(false).create(UUID.randomUUID(), other, f.genesis, f.profile, "invented", archiveRequired = false) }
    check(!Files.exists(f.control.home(other)) && !Files.exists(f.missions.resolve(other.toString())))
    check(f.control.plan(f.request) == p)
}
private fun missingRuntimeCaptureMarkerCannotDowngradeDirectManagedStore() = ManagedFixture().use { f ->
    f.create(); f.open().use { session ->
        val target = session.lease.runtime.resolve("mission.bin")
        val before = ManagedFiles.read(target, ManagedJournal.MAX_BYTES)
        Files.delete(session.lease.runtime.resolve(".breed-capture-required"))
        val context = ManagedStoreContext(session.lease, { f.choice() })
        failure { FileMissionStore(session.lease.runtime, f.genesis, null, context) }
        // Mutation helpers are not a supported embedding API: Kotlin internal + Java synthetic.
        val hidden = ManagedStoreContext::class.java.declaredMethods.filter { java.lang.reflect.Modifier.isPublic(it.modifiers) && it.name.substringBefore('$') in
            setOf("read", "write", "prepareClaim", "prepareRejected", "checkPending") }
        check(hidden.isNotEmpty() && hidden.all { it.isSynthetic })
        check(ManagedFiles.read(target, ManagedJournal.MAX_BYTES).contentEquals(before))
        check(ManagedFiles.names(f.control.home(f.mission).resolve("writes"), 1).isEmpty())
    }
}
private fun incompleteRequestBytesConsumeQuotaAndCannotBeReinterpreted() = ManagedFixture(ManagedLimits(births = 1)).use { f ->
    val partial = f.controls.resolve("requests/${f.request}.plan.pending-0")
    ManagedFiles.write(partial, "partial invented intent".toByteArray())
    failure { f.create(false) }
    failure { f.factory(false).create(UUID.randomUUID(), UUID.randomUUID(), f.genesis, f.profile, "invented", archiveRequired = false) }
    check(f.control.plan(f.request) == null && Files.readString(partial) == "partial invented intent")
    check(ManagedFiles.names(f.controls.resolve("requests"), 2) == listOf(partial.fileName.toString()))
}
private fun prematurelyClosedSessionKeepsAdmissionUntilRunningTurnEnds() = ManagedFixture().use { f ->
    val b = f.create(false); val session = f.open(false)
    val r = Runner(session.store, Herd(RunnerSpec("invented", f.reviewer, reporting {
        session.close()
        failure { f.control.exclusiveBirth(b.plan) { b } }
        failure { session.store.transact { Update(it, Unit) } }
        AgentOutput(Command.Propose("Invented late callback"))
    })))
    failure { r.next() }
    f.control.exclusiveBirth(b.plan) { b }
    f.open(false, owner = true).use { owner -> check(Runner(owner.store, Herd()).status().claim != null) }
}
private fun wrongGenesisIsRefusedBeforeTurnOrRejectedSourceCanBeCreated() = ManagedFixture().use { f ->
    f.create(); f.open().use { session ->
        val wrong = Cooperation.start("invented-wrong-genesis", listOf(f.human, f.reviewer, f.implementor))
        val context = ManagedStoreContext(session.lease, { f.choice() })
        val runtime = session.lease.runtime
        val before = ManagedFiles.read(runtime.resolve("mission.bin"), ManagedJournal.MAX_BYTES)
        failure { FileMissionStore(runtime, wrong, session.capture, context).startTurn("invented-no-turn") }
        failure { FileMissionStore(runtime, wrong, session.capture, context).prepareRejected(
            Claim("invented-no-source", 0, f.reviewer, "invented"), AgentOutput(Command.Agree("invented-invalid")), "Invented reason") }
        check(!Files.exists(runtime.resolve("turn-invented-no-turn.lock")))
        check(ManagedFiles.names(f.control.home(f.mission).resolve("writes"), 1).isEmpty())
        check(ManagedFiles.names(f.control.home(f.mission).resolve("selections"), 1).isEmpty())
        check(ManagedFiles.names(f.control.home(f.mission).resolve("supplemental"), 1).isEmpty())
        check(ManagedFiles.read(runtime.resolve("mission.bin"), ManagedJournal.MAX_BYTES).contentEquals(before))
        check(session.store.transact { Update(it, it) }.state == f.genesis)
    }
}
fun main() {
    val checks = listOf(::fullEnvelopeAndVerifiedInitialCapturePrecedeOnlyReady,
        ::everyBirthDurableEdgeResumesSameRequestWithoutDefaultReselection, ::eachCaptureSubedgeResumesOneInitialCapture,
        ::partialInitialBlobRetainedAndReservedSequenceNeverReused, ::partialDescriptorBeforePreparedIsRetainedAndAbandoned,
        ::canonicalPreparedCorruptionBlocksWithoutNewCaptureOrReady, ::existingRuntimeAndWrongRequestNeverAdoptedOrOverwritten,
        ::oneStableStageAndLockSurvivePartialPayloadAndPublication, ::archiveOffIsExplicitAndRequiredNeverDowngrades,
        ::unknownHeaderRejectsOldPureDecoderAndMissingManagedRootCannotInitialize, ::newRootFloorRejectsLegacyAllocatorBeforeWrites,
        ::selectionAndClaimAreOneCapturedEnvelopeBeforeFakeEffect, ::ownerStopReachesShortLockDuringFakeProviderAndStaleCallbacksRefuse,
        ::failedClaimConfirmationNeverRunsFakeEffectOrRetriesIt, ::rejectedReportIsBoundBeforeOutcomeAndBlocksAnotherSharedCaller,
        ::selectionQuotaDoesNotConsumeEmergencyOwnerStopBudget, ::leaseRefcountDoesNotDropAnotherHolderOrAllowExclusiveBirth,
        ::rootAndSnapshotBudgetFailBeforeBirthOrPublication, ::orphanSelectionCannotClaimSuccessOrStartAnEffect,
        ::preparedButUnpublishedClaimReconcilesWithoutEffect, ::parallelPinnedMissionsKeepActualOriginsAcrossDefaultChange, ::birthRejectsUnattestedExecutingImageBeforeMissionEffects,
        ::replacedOrMissingStableLocksNeverGetRecreatedOrReadmitted, ::sameJvmSharedReuseChecksHeldLockIdentityWithoutAnotherDescriptor,
        ::offRejectedRecoveryStillUsesReadableExactTextWithoutCapture, ::orphanCanonicalRequestsAndPartialRequestsConsumeBirthQuota, ::missingRuntimeCaptureMarkerCannotDowngradeDirectManagedStore,
        ::incompleteRequestBytesConsumeQuotaAndCannotBeReinterpreted, ::prematurelyClosedSessionKeepsAdmissionUntilRunningTurnEnds, ::wrongGenesisIsRefusedBeforeTurnOrRejectedSourceCanBeCreated)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS managed archive: ${checks.size} invented in-process component scenarios; no CLI/provider/E2E/NAS")
}
