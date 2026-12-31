package org.evoleq.breed.archive

import org.evoleq.breed.archive.runner.*
import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import org.evoleq.breed.versions.*
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/** Invented files and in-process codecs only. Never pilot()/CLI/cipher/provider/real-data/E2E. */
private class ProvenanceFixture : AutoCloseable {
    val root = Files.createTempDirectory("breed78-invented-provenance-")
    fun dir(name: String): Path = Files.createDirectory(root.resolve(name), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val sources = dir("sources"); val report = dir("report"); val spool = dir("spool")
    val file = sources.resolve("selected.bin")
    val data = "Invented opaque bytes, never a journal replay".toByteArray()
    val age = AgeConfiguration(root.resolve("unused-age"), "v1.4.0", "a".repeat(64), root.resolve("unused-recipients"), "b".repeat(64))
    val rescue = RescueConfiguration(spool, UUID.randomUUID().toString(), true, age)
    val config = InventoryConfiguration(InventoryRequest(listOf(SearchRoot(sources))), root.resolve("destination-NOT-OPENED"), rescue)
    init { Files.write(file, data) }
    fun selected() = SelectedFile(file, data.size.toLong(), sha256(data))
    fun request(version: String? = null) = ProvenanceRequest.legacy(selected(), "selected.bin", version, config)
    override fun close() { root.toFile().deleteRecursively() }
}
private fun refusal(action: () -> Any?): Throwable = requireNotNull(runCatching(action).exceptionOrNull())
private fun boundary(f: ManagedFixture) = ManagedProvenanceBoundary(managedHash(f.profile), f.root.resolve("catalog-NOT-OPENED"),
    f.root.resolve("repository-NOT-OPENED"), f.root.resolve("workspaces-NOT-OPENED"))

private fun opaqueLegacyRequiresNoManagerAndNoHeaderValidation() = ProvenanceFixture().use { f ->
    val request = f.request(); val doc = request.document()
    check(doc.scope == ProvenanceScope.LEGACY_DECLARATION && doc.authority == ProvenanceAuthority.DECLARED_ONLY)
    check(doc.declaredVersion == null && doc.sourceStatus == ProvenanceSource.NOT_APPLICABLE)
    check(ProvenanceReporter().write(request, f.report, true) == ProvenanceResult.PROVENANCE_READY)
    check(ArchiveProvenance.decode(ManagedFiles.read(f.report.resolve("provenance.bin"))).image.sha256 == sha256(f.data))
    check(!Files.exists(f.root.resolve("catalog")) && !Files.exists(f.config.destination))
    check(ProvenanceReporter().write(request, f.report, true) == ProvenanceResult.PROVENANCE_READY)
}
private fun hintsStayUnvalidatedAndUnknownBytesRemainObserved() = ProvenanceFixture().use { f ->
    val journal = f.sources.resolve("mission.bin")
    for (magic in listOf("breed-mission-8", "breed-managed-journal-1", "breed-managed-journal-2", "invented-unknown")) {
        val bytes = ByteArrayOutputStream().also { DataOutputStream(it).use { o -> o.writeUTF(magic) } }.toByteArray()
        Files.write(journal, bytes)
        val report = InventoryScanner().inventory(f.config.request)
        val observed = report.files.single { it.path == journal }
        check(observed.format == magic.takeUnless { it == "invented-unknown" })
        check(report.gaps.any { it.path == journal && it.code == GapCode.JOURNAL_NOT_VALIDATED })
    }
    Files.write(journal, byteArrayOf(127, 127, 0))
    check(InventoryScanner().inventory(f.config.request).files.single { it.path == journal }.format == null)
}
private fun validatedCaptureBindsProducerAndExactSourceDeclaration() = ManagedFixture().use { f ->
    val ready = f.create(); val store = f.archive().store; val reg = store.registration(ready.plan.registration)
    val capture = store.captures(reg).single()
    f.control.setDefault(f.b.id, f.control.default().second)
    val history = ManagedCaptureHistory(f.config, f.control, true)
    val request = history.provenance(reg.id, capture.id, boundary(f), f.a.encode())
    val doc = request.document()
    check(doc.capture?.origin?.release == f.a.id && doc.sourceDeclaration?.declaredSourceCommit == f.a.metadata.sourceCommit)
    check(doc.sourceStatus == ProvenanceSource.DECLARED_IN_BOUND_MANIFEST && doc.capture?.origin?.generation == 1L)
    val missing = history.provenance(reg.id, capture.id, boundary(f)).document()
    check(missing.sourceStatus == ProvenanceSource.SOURCE_UNRESOLVED)
    refusal { history.provenance(reg.id, capture.id, boundary(f), f.b.encode()) }
    refusal { history.provenance(reg.id, capture.id, boundary(f), ByteArray(2_097_153)) }
    val report = f.dir("provenance")
    ProvenanceReporter().write(request, report, true)
    check(ArchiveProvenance.decode(ManagedFiles.read(report.resolve("provenance.bin"))).encode().contentEquals(doc.encode()))
    check(store.captures(reg).size == 1 && f.control.binding(f.mission) == ready)
}
private fun baselinePreservesFourRolesAndSourceIsAlwaysActualProducer() = ManagedFixture().use { f ->
    f.create()
    f.open().use { s -> check(Runner(s.store, Herd(RunnerSpec("invented-A", f.reviewer, reporting { AgentOutput(Command.Propose("Invented")) }))).next() is Tick.Advanced) }
    val root = TransitionRoot(f.dir("transition"), UUID.randomUUID(), true); provisionTransitions(root)
    var config = f.config
    for (target in listOf(f.c.id, f.d.id)) {
        val next = config.copy(stateRoot = f.dir("next-${UUID.randomUUID()}"), installationId = UUID.randomUUID())
        val ns = TransitionNamespace(managedHash(f.profile), boundary(f).catalog, boundary(f).repository, boundary(f).workspaces, null)
        val controller = ManagedTransitionController(f.control, root, ManagedTransitionSource(f.control, f.genesis, InventedDrain(), ns),
            InventedCompatibility(), TransitionOwnerAuthority(null), ManagedTransitionArchive(f.control, config, next, true))
        val p = controller.propose(f.mission, target, UUID.randomUUID())
        controller.apply(p, TransitionOwnerAuthority.grant(TransitionOwnerAuthority.signingBytes(p.template, UUID.randomUUID()), byteArrayOf()))
        val store = ManagedContinuousStore(next, f.control, true).store
        val seed = store.captures(store.registration(p.template.source.plan.registration)).single()
        val doc = ManagedCaptureHistory(next, f.control, true).provenance(seed.registration, seed.id, boundary(f), f.a.encode()).document()
        check(doc.scope == ProvenanceScope.TRANSITION_BASELINE && doc.capture?.origin?.release == f.a.id)
        check(doc.baseline?.fromRelease == p.template.source.release && doc.baseline.checkpointRelease == target && doc.baseline.targetRelease == target)
        check(doc.sourceDeclaration?.manifestSha256 == f.a.id)
        config = next
    }
}
private fun codecRefusesUnknownShapeAndMetadataCannotPromoteAuthority() = ProvenanceFixture().use { f ->
    val bytes = f.request("declared-invented").document().encode()
    check(ArchiveProvenance.decode(bytes).authority == ProvenanceAuthority.DECLARED_ONLY)
    refusal { ArchiveProvenance.decode(bytes + 0) }
    refusal { ArchiveProvenance.decode(ByteArray(65_537)) }
    refusal { ProvenanceRequest.legacy(f.selected(), "/absolute", "declared", f.config) }
    refusal { f.request("x".repeat(1025)) }
    refusal { ProvenanceRequest.legacy(f.selected(), "../bad", null, f.config) }
}
private fun changedSourceAndProtectedOutputRefuseBeforeReportEffects() = ProvenanceFixture().use { f ->
    val request = f.request()
    val inSource = f.sources.resolve("report"); Files.createDirectory(inSource)
    refusal { ProvenanceReporter().write(request, inSource, true) }
    check(Files.list(inSource).use { it.count() } == 0L)
    Files.writeString(f.file, "Invented different bytes")
    refusal { ProvenanceReporter().write(request, f.report, true) }
    check(Files.list(f.report).use { it.count() } == 0L)
}
private fun fullSixtyFourKiBReuseDoesNotCompareOnly4096Bytes() = ProvenanceFixture().use { f ->
    val bytes = ByteArray(65_536) { (it % 127).toByte() }
    publishProvenance(f.report, true, bytes)
    publishProvenance(f.report, true, bytes)
    val wrong = bytes.copyOf().also { it[5000] = 127 }
    check(refusal { publishProvenance(f.report, true, wrong) } is ProvenanceFailure)
    check(ManagedFiles.read(f.report.resolve("provenance.bin")).contentEquals(bytes))
    check(ManagedFiles.names(f.report, 17).toSet() == setOf(".provenance.lock", "provenance.bin"))
}
private fun partialsLastSlotAndCapacityAreRetainedWithoutRandomRetries() {
    for (full in listOf(false, true)) ProvenanceFixture().use { f ->
        repeat(if (full) 8 else 7) { ManagedFiles.write(f.report.resolve("provenance.bin.pending-$it"), "partial-$it".toByteArray()) }
        val bytes = "Invented complete record".toByteArray()
        if (full) {
            check(refusal { publishProvenance(f.report, true, bytes) } is ManagedFailure)
            check(!Files.exists(f.report.resolve("provenance.bin")))
        } else {
            publishProvenance(f.report, true, bytes)
            check(ManagedFiles.read(f.report.resolve("provenance.bin")).contentEquals(bytes))
        }
        repeat(if (full) 8 else 7) { check(String(ManagedFiles.read(f.report.resolve("provenance.bin.pending-$it"))) == "partial-$it") }
        check(ManagedFiles.names(f.report, 17).all { it == ".provenance.lock" || it == "provenance.bin" || it.matches(Regex("provenance.bin.pending-[0-7]")) })
    }
}
private fun matchingPendingAndCanonicalAfterCrashAreForcedBeforeReady() = ProvenanceFixture().use { f ->
    val bytes = ByteArray(6000) { 42 }; val pending = f.report.resolve("provenance.bin.pending-0")
    ManagedFiles.write(pending, bytes)
    refusal { publishProvenance(f.report, true, bytes, checkpoint = { if (it == ProvenanceStep.BEFORE_REUSE_FORCE) error("Invented before force") }) }
    check(Files.exists(pending) && !Files.exists(f.report.resolve("provenance.bin")))
    val steps = mutableListOf<ProvenanceStep>()
    refusal { publishProvenance(f.report, true, bytes, checkpoint = { steps += it; if (it == ProvenanceStep.PUBLISHED) error("Invented lost ACK") }) }
    check(steps.indexOf(ProvenanceStep.AFTER_REUSE_FORCE) < steps.indexOf(ProvenanceStep.PUBLISHED))
    val retry = mutableListOf<ProvenanceStep>()
    publishProvenance(f.report, true, bytes, checkpoint = { retry += it })
    check(retry.indexOf(ProvenanceStep.BEFORE_FINAL_FORCE) < retry.indexOf(ProvenanceStep.READY))
    check(ManagedFiles.read(f.report.resolve("provenance.bin")).contentEquals(bytes))
}
private fun parallelCallsUseOneStableLockAndNoDescriptorOutsideOwner() = ProvenanceFixture().use { f ->
    val locked = CountDownLatch(1); val release = CountDownLatch(1); val error = AtomicReference<Throwable?>()
    val first = thread {
        try { publishProvenance(f.report, true, ByteArray(6000) { 1 }, checkpoint = { if (it == ProvenanceStep.LOCKED) { locked.countDown(); check(release.await(10, TimeUnit.SECONDS)) } }) }
        catch (e: Throwable) { error.set(e) }
    }
    check(locked.await(10, TimeUnit.SECONDS)); val key = ManagedFiles.key(f.report.resolve(".provenance.lock"))
    try {
        val busy = refusal { publishProvenance(f.report, true, ByteArray(6000) { 2 }) }
        check(busy is ManagedFailure && busy.code == ManagedCode.BUSY)
        check(!Files.exists(f.report.resolve("provenance.bin")))
    } finally { release.countDown(); first.join(10_000) }
    check(!first.isAlive && error.get() == null && ManagedFiles.key(f.report.resolve(".provenance.lock")) == key)
    refusal { publishProvenance(f.report, true, ByteArray(6000) { 2 }) }
    publishProvenance(f.report, true, ByteArray(6000) { 1 })
}
private fun aliasesUnknownEntriesOversizeAndLockForceCannotBypassPolicy() {
    for (kind in listOf("alias", "symlink", "unknown", "oversize", "lock")) ProvenanceFixture().use { f ->
        val path = f.report.resolve("provenance.bin.pending-0")
        when (kind) {
            "alias" -> { ManagedFiles.write(path, byteArrayOf(1)); Files.createLink(f.root.resolve("alias"), path) }
            "symlink" -> Files.createSymbolicLink(path, f.file)
            "unknown" -> ManagedFiles.write(f.report.resolve("unknown"), byteArrayOf(1))
            "oversize" -> Files.write(path, ByteArray(65_537))
            else -> {
                val lock = f.report.resolve(".provenance.lock")
                ManagedLocks.exclusive(lock) {
                    refusal { ManagedFiles.forceRecord(lock) }
                    check((refusal { ManagedLocks.acquire(lock) } as ManagedFailure).code == ManagedCode.BUSY)
                }
                return@use
            }
        }
        refusal { publishProvenance(f.report, true, byteArrayOf(1, 2)) }
        check(!Files.exists(f.report.resolve("provenance.bin")))
    }
}
private fun selectionApprovalAndStrictIndexedRestorePreserveOrdinaryEvidence() = ProvenanceFixture().use { f ->
    val request = f.request("declared-example"); ProvenanceReporter().write(request, f.report, true)
    val doc = ManagedFiles.read(f.report.resolve("provenance.bin"))
    val selectedDoc = SelectedFile(f.report.resolve("provenance.bin"), doc.size.toLong(), sha256(doc))
    fun selection(files: List<SelectedFile>) = RescueSelection("invented", "invented", Classification.SYNTHETIC, "Invented fixture",
        "Invented no active writers", true, true, files, emptyList(), f.rescue.spoolId, f.age.recipientsSha256, breedVersion = "declared-example")
    val old = selection(listOf(f.selected())); val extended = selection(listOf(f.selected(), selectedDoc))
    refusal { extended.copy(approvalSha256 = old.digest()).requireApproval() }
    extended.copy(approvalSha256 = extended.digest()).requireApproval()
    refusal { selection(List(129) { n -> f.selected().copy(path = f.sources.resolve("imagined-$n")) }) }
    val packageId = UUID.randomUUID(); val captureId = UUID.randomUUID()
    val approved = extended.copy(approvalSha256 = extended.digest())
    val exportConfig = f.config.copy(request = InventoryRequest(listOf(SearchRoot(f.sources), SearchRoot(f.report))))
    val captured = QuiescentSnapshot(approved, exportConfig).capture()
    val zip = ByteArrayOutputStream().also { encryptedBundle(approved, captured,
        captureId, packageId, f.age, Instant.parse("2026-01-01T00:00:00Z"), it) }.toByteArray()
    val archive = f.dir("archive"); val output = f.dir("restore")
    val archiveId = UUID.randomUUID(); ManagedFiles.write(archive.resolve(".breed-archive-id"), "$archiveId\n".toByteArray())
    val cipher = "Invented cipher placeholder".toByteArray(); ManagedFiles.write(archive.resolve("$packageId.zip.age"), cipher)
    val receipt = SpoolReceipt(packageId, captureId, cipher.size.toLong(), sha256(cipher)); ManagedFiles.write(archive.resolve("$packageId.ready"), receipt.encode())
    val config = RestoreConfiguration(archive, ArchiveKind.DESTINATION, archiveId, output, "indexed-v1", f.age.executable,
        f.age.version, f.age.executableSha256, f.root.resolve("unused-identity"), "c".repeat(64))
    val result = RestoreService(object : Decryption { override fun authenticatedZip(config: RestoreConfiguration, receipt: SpoolReceipt) = zip }).restore(config, packageId)
    check(result.files == 2 && Files.readAllBytes(output.resolve("selected-0001.bin")).contentEquals(doc))
    check(!Files.exists(output.resolve("mission.bin")) && Files.exists(output.resolve("restore.complete")))
}

private fun defaultRollbackPreservesReservedRequestsBindingsAndAbaGuard() = ManagedFixture().use { f ->
    val a = f.create(false); val aBytes = ManagedFiles.read(f.control.runtime(a.plan).resolve("mission.bin"), MANAGED_JOURNAL_BYTES)
    val headA = f.control.default().second
    f.control.setDefault(f.b.id, headA); val headB = f.control.default().second
    val bMission = UUID.randomUUID(); val bGenesis = Cooperation.start("invented-B", listOf(f.human, f.reviewer, f.implementor))
    val bBinding = f.factory(false).create(UUID.randomUUID(), bMission, bGenesis, f.profile, "invented", archiveRequired = false)
    val other = UUID.randomUUID(); val genesis = Cooperation.start("invented-other", listOf(f.human, f.reviewer, f.implementor))
    val reserved = f.control.reserve(UUID.randomUUID(), other, f.profile, ManagedJournal.genesisHash(genesis), { birth, r ->
        ManagedJournal.encode(Snapshot(genesis), genesis, other, birth, ManagedOrigin(other, birth, r, managedHash(f.profile), kind = "BIRTH"))
    }, "OFF")
    f.control.setDefault(f.a.id, headB)
    check(f.control.plan(reserved.request)!!.release == f.b.id && f.control.binding(f.mission) == a && f.control.binding(bMission) == bBinding)
    val nextMission = UUID.randomUUID(); val nextGenesis = Cooperation.start("invented-next", listOf(f.human, f.reviewer, f.implementor))
    val next = f.factory(false).create(UUID.randomUUID(), nextMission, nextGenesis, f.profile, "invented", archiveRequired = false)
    check(next.release == f.a.id)
    check(ManagedFiles.read(f.control.runtime(a.plan).resolve("mission.bin"), MANAGED_JOURNAL_BYTES).contentEquals(aBytes))
    refusal { f.control.setDefault(f.b.id, headA) }; refusal { f.control.setDefault(f.a.id, headB) } // Lost ACK/stale CAS never silently refreshed.
    val after = f.control.default(); check(after.first == f.a.id && after.second != headA)
    repeat(125) { f.control.setDefault(if (it % 2 == 0) f.b.id else f.a.id, f.control.default().second) }
    refusal { f.control.setDefault(f.b.id, f.control.default().second) }
}
private fun reverseSwitchUsesCurrentBJournalAndIncreasesGeneration() = ManagedFixture().use { f ->
    f.factory(false).create(f.request, f.mission, f.genesis, f.profile, "invented", release = f.c.id, archiveRequired = false)
    f.open(false).use { s -> check(Runner(s.store, Herd(RunnerSpec("invented-C", f.reviewer, reporting { AgentOutput(Command.Propose("Invented")) }))).next() is Tick.Advanced) }
    val root = TransitionRoot(f.dir("transition"), UUID.randomUUID(), true); provisionTransitions(root)
    val controller = ManagedTransitionController(f.control, root, ManagedTransitionSource(f.control, f.genesis, InventedDrain(),
        TransitionNamespace(managedHash(f.profile), boundary(f).catalog, boundary(f).repository, boundary(f).workspaces, null)), InventedCompatibility(), TransitionOwnerAuthority(null))
    fun apply(target: String) {
        val p = controller.propose(f.mission, target, UUID.randomUUID())
        controller.apply(p, TransitionOwnerAuthority.grant(TransitionOwnerAuthority.signingBytes(p.template, UUID.randomUUID()), byteArrayOf()))
    }
    apply(f.d.id)
    f.open(false, owner = true).use { s -> val r = Runner(s.store, Herd()); check(r.human(Event(f.genesis.mission, "invented-stop", r.status().state.revision, f.human, Command.Stop("Invented"))) is Transition.Applied) }
    val current = ManagedFiles.read(f.control.runtime(f.control.binding(f.mission)!!.plan).resolve("mission.bin"), MANAGED_JOURNAL_BYTES)
    apply(f.c.id)
    val ready = f.control.binding(f.mission)!!
    check(ready.release == f.c.id && ready.generation == 3L && ManagedFiles.read(f.control.runtime(ready.plan).resolve("mission.bin"), MANAGED_JOURNAL_BYTES).contentEquals(current))
    refusal { controller.propose(f.mission, f.a.id, UUID.randomUUID()) } // Old profile2 is not a switch target.
}

private fun coldConcurrentInitializersAccountOneLockSlot() {
    for (same in listOf(false, true)) ProvenanceFixture().use { f ->
        val barrier = java.util.concurrent.CyclicBarrier(2)
        val failures = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        val writers = (0..1).map { n -> thread {
            try { publishProvenance(f.report, true, ByteArray(5000) { if (same || n == 0) 1 else 2 }, checkpoint = {
                if (it == ProvenanceStep.PREFLIGHT) barrier.await(10, TimeUnit.SECONDS)
            }) } catch (e: Throwable) { failures += e }
        } }
        writers.forEach { it.join(15_000); check(!it.isAlive) }
        check(failures.size <= 1 && failures.all { it is ManagedFailure && it.code == ManagedCode.BUSY || it is ProvenanceFailure && it.code == ProvenanceCode.CONFLICT })
        check(ManagedFiles.names(f.report, 17).toSet() == setOf(".provenance.lock", "provenance.bin"))
        check(ManagedFiles.size(f.report.resolve(".provenance.lock")) == 0L && ManagedFiles.size(f.report.resolve("provenance.bin")) == 5000L)
    }
}
private fun supplementalOriginAndChangedManagedWitnessRemainAccurate() = ManagedFixture().use { f ->
    val ready = f.create(); val registry = f.archive()
    f.open(owner = true).use { session -> session.lease.producer {
        val candidate = session.lease.reserveWrite(); ManagedFiles.write(candidate, "Invented local observation".toByteArray())
        val c = registry.prepare(session.lease, "role-settings.log", null, candidate, session.lease.origin("RECOVERY"), null, "SUPPLEMENTAL")
        ManagedFiles.moveAbsent(candidate, session.lease.runtime.resolve("role-settings.log")); registry.committed(session.lease, c.id)
    } }
    val reg = registry.store.registration(ready.plan.registration)
    val c = registry.store.captures(reg).last()
    val request = ManagedCaptureHistory(f.config, f.control, true).provenance(reg.id, c.id, boundary(f), f.a.encode())
    check(request.document().capture?.origin?.kind == "RECOVERY" && request.document().image.logicalName == "role-settings.log")
    val report = f.dir("provenance")
    Files.writeString(registry.store.payload(c), "Invented corruption after witness")
    refusal { ProvenanceReporter().write(request, report, true) }
    check(ManagedFiles.names(report, 1).isEmpty())
}

private fun jvmApiCannotForgeRequestOrMutateProtectedContext() = ProvenanceFixture().use { f ->
    // Java source sees neither private/synthetic constructors nor the synthetic validated factory.
    check(ProvenanceRequest::class.java.declaredConstructors.all {
        java.lang.reflect.Modifier.isPrivate(it.modifiers) || it.isSynthetic
    })
    val companion = ProvenanceRequest.Companion::class.java
    check(companion.declaredMethods.filter { it.name.startsWith("validatedCapture") }.let { it.isNotEmpty() && it.all { m -> m.isSynthetic } })
    check(ProvenanceRequest::class.java.declaredMethods.filter { it.name.startsWith("getProtected") }.let { it.isNotEmpty() && it.all { m -> m.isSynthetic } })
    val request = f.request()
    (request.protected as MutableList<Path>).clear() // Mutating a returned snapshot cannot erase the retained exclusion.
    val nested = f.sources.resolve("report"); Files.createDirectory(nested)
    check((refusal { ProvenanceReporter().write(request, nested, true) } as ProvenanceFailure).code == ProvenanceCode.UNSAFE_OUTPUT)
    check(Files.list(nested).use { it.count() } == 0L)
}

fun main() {
    val cases = listOf(::opaqueLegacyRequiresNoManagerAndNoHeaderValidation, ::hintsStayUnvalidatedAndUnknownBytesRemainObserved,
        ::validatedCaptureBindsProducerAndExactSourceDeclaration, ::baselinePreservesFourRolesAndSourceIsAlwaysActualProducer,
        ::codecRefusesUnknownShapeAndMetadataCannotPromoteAuthority, ::changedSourceAndProtectedOutputRefuseBeforeReportEffects,
        ::fullSixtyFourKiBReuseDoesNotCompareOnly4096Bytes, ::partialsLastSlotAndCapacityAreRetainedWithoutRandomRetries,
        ::matchingPendingAndCanonicalAfterCrashAreForcedBeforeReady, ::parallelCallsUseOneStableLockAndNoDescriptorOutsideOwner,
        ::aliasesUnknownEntriesOversizeAndLockForceCannotBypassPolicy, ::selectionApprovalAndStrictIndexedRestorePreserveOrdinaryEvidence,
        ::defaultRollbackPreservesReservedRequestsBindingsAndAbaGuard, ::reverseSwitchUsesCurrentBJournalAndIncreasesGeneration,
        ::coldConcurrentInitializersAccountOneLockSlot, ::supplementalOriginAndChangedManagedWitnessRemainAccurate,
        ::jvmApiCannotForgeRequestOrMutateProtectedContext)
    cases.forEach { it(); println("PASS ${it.name}") }
    println("PASS P5 provenance/rollback: ${cases.size} invented in-process groups; no app/provider/cipher/E2E/NAS")
}
