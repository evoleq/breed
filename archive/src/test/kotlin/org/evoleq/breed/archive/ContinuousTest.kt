package org.evoleq.breed.archive

import java.io.OutputStream
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Invented fixtures only; fake cipher checks orchestration, not cryptographic security. */
private class ContinuousFixture(val limits: ContinuousLimits = ContinuousLimits()) : AutoCloseable {
    val root = Files.createTempDirectory("breed77-synthetic-continuous-")
    fun dir(name: String): Path = Files.createDirectory(root.resolve(name), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val state = dir("state")
    val missions = dir("missions")
    val spool = dir("spool")
    val install = UUID.randomUUID()
    val spoolId = UUID.randomUUID().toString()
    val age = AgeConfiguration(root.resolve("age-not-invoked"), "v1.4.0", "a".repeat(64), root.resolve("recipients-not-opened"), "b".repeat(64))
    val archive = InventoryConfiguration(InventoryRequest(listOf(SearchRoot(missions))), root.resolve("destination-not-opened"), RescueConfiguration(spool, spoolId, true, age))
    val config = ContinuousConfiguration(state, install, missions, archive, true, Classification.SYNTHETIC, "Invented reviewed fixtures", "synthetic-build", limits)
    init { Files.writeString(state.resolve(".breed-continuous-id"), "$install\n"); Files.writeString(spool.resolve(".breed-spool-id"), spoolId) }
    val store = ContinuousStore(config, true)
    val reg = store.enrollNew(missions.resolve("new"), "invented-project", "invented-mission")
    val candidate = root.resolve("candidate.bin")
    fun prepare(text: String = "invented journal", before: String? = null, name: String = "mission.bin", revision: Long = 1): QueuedCapture {
        Files.writeString(candidate, text)
        return store.prepare(reg, name, before, candidate, revision, "IMPLEMENT")
    }
    fun committed(text: String = "invented journal"): QueuedCapture = prepare(text).also { store.committed(reg, it) }
    fun service(encrypt: Encryption = plain, afterReady: () -> Unit = {}) = ContinuousWorker(store, RescueService({ encrypt }, true), afterReady)
    val plain = object : Encryption { override fun encrypt(plaintext: (OutputStream) -> Unit, ciphertext: OutputStream, maxBytes: Long) = plaintext(ciphertext) }
    override fun close() { root.toFile().deleteRecursively() }
}
private fun blocked(code: ContinuousCode, action: () -> Any?) {
    val error = runCatching(action).exceptionOrNull()
    check(error is ContinuousFailure && error.code == code) { "Expected $code; observed ${(error as? ContinuousFailure)?.code}" }
}
private fun newEnrollmentStableIdentityAndNoAdoption() = ContinuousFixture().use { f ->
    check(f.store.lookup(f.reg.runtime) == f.reg && f.store.registration(f.reg.id) == f.reg)
    check(f.store.enrollNew(f.reg.runtime, f.reg.project, f.reg.mission) == f.reg)
    val legacy = f.dir("missions/legacy")
    blocked(ContinuousCode.CONFLICT) { f.store.enrollNew(legacy, "invented", "legacy") }
    check(Files.list(legacy).use { it.count() } == 0L)
    Files.delete(f.reg.runtime.resolve(".breed-capture-required"))
    check(f.store.lookup(f.reg.runtime) == f.reg)
    blocked(ContinuousCode.RECOVERY_REQUIRED) { f.store.validateEnrollment(f.reg) }
}
private fun halfEnrollmentRecoversWithoutLegacyFallback() = ContinuousFixture().use { f ->
    val completed = Files.list(f.state.resolve("enrollments")).use { it.filter { p -> p.toString().endsWith(".enrolled") }.findFirst().orElseThrow() }
    Files.delete(completed)
    check(f.store.enrollNew(f.reg.runtime, f.reg.project, f.reg.mission) == f.reg)
    check(Files.exists(completed))
}
private fun bytesSurviveBeforeAndAfterPublicationRecovery() = ContinuousFixture().use { f ->
    val first = f.prepare()
    check(f.store.state(first) == CaptureState.PREPARED)
    f.store.recover(f.reg, "mission.bin", null)
    check(f.store.state(first) == CaptureState.NOT_COMMITTED)
    val retry = f.prepare("invented retry")
    f.store.recover(f.reg, "mission.bin", retry.after)
    check(f.store.state(retry) == CaptureState.COMMITTED)
    f.store.recover(f.reg, "mission.bin", retry.after)
    check(Files.readString(f.store.payload(first)) == "invented journal")
    check(f.store.captures(f.reg).map { it.sequence } == listOf(1L, 2L))
}
private fun ambiguousRecoveryBlocksAndPreservesBothImages() = ContinuousFixture().use { f ->
    val first = f.prepare()
    blocked(ContinuousCode.RECOVERY_REQUIRED) { f.store.recover(f.reg, "mission.bin", "c".repeat(64)) }
    check(f.store.state(first) == CaptureState.AMBIGUOUS)
    blocked(ContinuousCode.RECOVERY_REQUIRED) { f.prepare("next") }
    check(Files.exists(f.store.payload(first)))
}
private fun sameRevisionTransitionsAreNotCollapsed() = ContinuousFixture().use { f ->
    val first = f.committed()
    val claim = f.prepare("invented claim", first.after, revision = 1)
    f.store.committed(f.reg, claim)
    val usage = f.prepare("invented usage", claim.after, revision = 1)
    f.store.committed(f.reg, usage)
    check(f.store.captures(f.reg).size == 3 && first.revision == usage.revision)
    blocked(ContinuousCode.RECOVERY_REQUIRED) { f.store.recover(f.reg, "mission.bin", first.after) }
}
private fun noChangeStillAnchorsAgainstExternalDrift() = ContinuousFixture().use { f ->
    val empty = sha256(byteArrayOf())
    val record = f.prepare("", empty, "role-settings.log")
    check(f.store.state(record) == CaptureState.NO_CHANGE)
    f.store.recover(f.reg, "role-settings.log", empty)
    blocked(ContinuousCode.RECOVERY_REQUIRED) { f.store.recover(f.reg, "role-settings.log", "e".repeat(64)) }
    blocked(ContinuousCode.RECOVERY_REQUIRED) { f.prepare("foreign plus row", "e".repeat(64), "role-settings.log") }
}
private fun globalAndPerMissionQuotasFailBeforePublication() {
    ContinuousFixture(ContinuousLimits(maxCapturesPerMission = 1)).use { f ->
        val first = f.committed()
        blocked(ContinuousCode.CAPACITY) { f.prepare("next", first.after) }
        check(f.store.captures(f.reg).size == 1)
    }
    ContinuousFixture(ContinuousLimits(maxCaptures = 1)).use { f ->
        f.committed()
        val second = f.store.enrollNew(f.missions.resolve("second"), "invented", "second")
        blocked(ContinuousCode.CAPACITY) { f.store.prepare(second, "mission.bin", null, f.candidate) }
    }
    ContinuousFixture(ContinuousLimits(maxStoredBytes = 8192)).use { f ->
        blocked(ContinuousCode.CAPACITY) { f.prepare() }
        check(f.store.captures(f.reg).isEmpty())
    }
}
private fun captureLockIsNonblockingAndDoesNotRunEncryption() = ContinuousFixture().use { f ->
    val acquired = CountDownLatch(1); val release = CountDownLatch(1)
    val holder = thread { f.store.locked { acquired.countDown(); check(release.await(5, TimeUnit.SECONDS)) } }
    check(acquired.await(5, TimeUnit.SECONDS))
    try { blocked(ContinuousCode.BUSY) { f.prepare() } } finally { release.countDown(); holder.join() }
    check(!Files.exists(f.archive.destination))
}
private fun workerRequiresExactApprovalAndDoesNotDeliver() = ContinuousFixture().use { f ->
    val item = f.committed(); val worker = f.service()
    check(worker.status(f.reg).single().archival == "POLICY_BLOCKED")
    blocked(ContinuousCode.POLICY_BLOCKED) { worker.archive(f.reg, item.id, "c".repeat(64)) }
    val plan = worker.plan(f.reg, item.id)
    check(plan.missionIdentity == f.reg.id.toString() && plan.revision == "1")
    val receipt = worker.archive(f.reg, item.id, plan.digest())
    check(receipt.captureId == item.id && worker.status(f.reg).single().archival == "LOCAL_READY")
    check(worker.archive(f.reg, item.id, plan.digest()) == receipt)
    check(!Files.exists(f.archive.destination))
}
private fun workerCrashAfterReadyReusesFullVerifiedPackage() = ContinuousFixture().use { f ->
    val item = f.committed(); val digest = f.service().plan(f.reg, item.id).digest()
    blocked(ContinuousCode.IO) { f.service(afterReady = { error("invented interruption") }).archive(f.reg, item.id, digest) }
    val ready = Files.list(f.spool).use { it.filter { p -> p.toString().endsWith(".ready") }.findFirst().orElseThrow() }
    val receipt = f.service().archive(f.reg, item.id, digest)
    check(ready.fileName.toString() == "${receipt.packageId}.ready")
    check(Files.list(f.spool).use { it.filter { p -> p.toString().endsWith(".zip.age") }.count() } == 1L)
    Files.writeString(f.spool.resolve("${receipt.packageId}.zip.age"), "invented corrupt cipher")
    blocked(ContinuousCode.IO) { f.service().archive(f.reg, item.id, digest) }
}
private fun workerFailureRetainsPartialAndBoundsAttempts() = ContinuousFixture(ContinuousLimits(maxArchiveAttempts = 2)).use { f ->
    val item = f.committed(); val digest = f.service().plan(f.reg, item.id).digest()
    val broken = object : Encryption { override fun encrypt(plaintext: (OutputStream) -> Unit, ciphertext: OutputStream, maxBytes: Long) {
        ciphertext.write("invented partial".toByteArray()); throw RescueFailure(RescueCode.ENCRYPTION_FAILED)
    } }
    repeat(2) { blocked(ContinuousCode.IO) { f.service(broken).archive(f.reg, item.id, digest) } }
    blocked(ContinuousCode.CAPACITY) { f.service().archive(f.reg, item.id, digest) }
    check(Files.list(f.spool).use { it.filter { p -> p.toString().endsWith(".zip.age") }.count() } == 2L)
}
private fun workerNeverOwnsCaptureLockDuringEncryption() = ContinuousFixture().use { f ->
    val first = f.committed()
    val cipher = object : Encryption { override fun encrypt(plaintext: (OutputStream) -> Unit, ciphertext: OutputStream, maxBytes: Long) {
        val second = f.prepare("invented subsequent journal", first.after)
        f.store.committed(f.reg, second)
        plaintext(ciphertext)
    } }
    val worker = f.service(cipher)
    worker.archive(f.reg, first.id, worker.plan(f.reg, first.id).digest())
    check(f.store.captures(f.reg).size == 2)
}
private fun workerDetectsImageChangesAndSecretContent() {
    ContinuousFixture().use { f ->
        val item = f.committed(); val worker = f.service(); val digest = worker.plan(f.reg, item.id).digest()
        Files.writeString(f.store.payload(item), "invented changed bytes")
        blocked(ContinuousCode.IO) { worker.archive(f.reg, item.id, digest) }
    }
    ContinuousFixture().use { f ->
        val item = f.committed("api_key=FAKE_NEVER_VALID_KEY")
        blocked(ContinuousCode.IO) { f.service().archive(f.reg, item.id, f.service().plan(f.reg, item.id).digest()) }
        check(Files.list(f.spool).use { it.noneMatch { p -> p.toString().endsWith(".ready") } })
    }
}
private fun workerSpoolBoundRejectsBeforeAnyAttempt() = ContinuousFixture(ContinuousLimits(maxSpoolBytes = 1024)).use { f ->
    val item = f.committed(); val worker = f.service()
    blocked(ContinuousCode.CAPACITY) { worker.archive(f.reg, item.id, worker.plan(f.reg, item.id).digest()) }
    check(Files.list(f.state.resolve("worker")).use { it.count() } == 0L)
}
private fun policyChangeAndSymlinkCannotAdoptCapture() = ContinuousFixture().use { f ->
    val changed = ContinuousStore(f.config.copy(classificationReason = "invented changed classification"), true)
    blocked(ContinuousCode.CONFLICT) { changed.lookup(f.reg.runtime) }
    Files.writeString(f.candidate, "invented")
    val link = f.root.resolve("linked.bin"); Files.createSymbolicLink(link, f.candidate)
    blocked(ContinuousCode.IO) { f.store.prepare(f.reg, "mission.bin", null, link) }
    check(f.store.captures(f.reg).isEmpty())
}
private fun productionProfileRejectsTemporaryAndUnconfirmedState() = ContinuousFixture().use { f ->
    blocked(ContinuousCode.CONFIGURATION) { ContinuousStore(f.config) }
    blocked(ContinuousCode.CONFIGURATION) { ContinuousStore(f.config.copy(localPersistentConfirmed = false), true) }
    check(!Files.exists(f.archive.destination))
}
private fun notCommittedAttemptStillAnchorsAbsence() = ContinuousFixture().use { f ->
    val attempt = f.prepare()
    f.store.recover(f.reg, "mission.bin", null)
    check(f.store.state(attempt) == CaptureState.NOT_COMMITTED)
    blocked(ContinuousCode.RECOVERY_REQUIRED) { f.store.recover(f.reg, "mission.bin", "f".repeat(64)) }
}
private fun offlineDeliveryRemainsSeparateAndReportsLocalAcknowledgment() = ContinuousFixture().use { f ->
    val item = f.committed()
    val target = DestinationConfiguration(f.root.resolve("destination-not-opened"), UUID.randomUUID())
    val store = ContinuousStore(f.config.copy(archive = f.archive.copy(delivery = target)), true)
    var calls = 0
    val worker = ContinuousWorker(store, RescueService({ f.plain }, true), delivery = { _, id ->
        calls++
        // A delivery callback can acquire the local capture lock; the worker does not hold it.
        f.store.recover(f.reg, "mission.bin", item.after)
        DeliveryResult(id, DeliveryState.OFFLINE, 1)
    })
    val receipt = worker.archive(f.reg, item.id, worker.plan(f.reg, item.id).digest())
    check(worker.status(f.reg).single().attempts == 1)
    check(calls == 0 && worker.deliver(f.reg, item.id).state == DeliveryState.OFFLINE && calls == 1)
    check(worker.status(f.reg).single().archival == "LOCAL_READY")
    Files.write(f.spool.resolve("${target.expectedId}.${receipt.packageId}.delivered"), receipt.encode())
    check(worker.status(f.reg).single().archival == "DELIVERED_LOCAL_ACK")
    check(!Files.exists(target.directory))
}

private fun readyRecoveryRevalidatesActualSpoolIdentity() = ContinuousFixture().use { f ->
    val item = f.committed(); val worker = f.service(); val digest = worker.plan(f.reg, item.id).digest()
    worker.archive(f.reg, item.id, digest)
    Files.writeString(f.spool.resolve(".breed-spool-id"), UUID.randomUUID().toString())
    blocked(ContinuousCode.IO) { worker.archive(f.reg, item.id, digest) }
    blocked(ContinuousCode.IO) { worker.status(f.reg) }
    Files.delete(f.spool.resolve(".breed-spool-id"))
    blocked(ContinuousCode.IO) { worker.archive(f.reg, item.id, digest) }
}

private fun configuredMissionRootRejectsRemoteFilesystemProfiles() = ContinuousFixture().use { f ->
    for (profile in listOf("nfs", "nfs4", "CIFS", "smb3", "fuse.sshfs")) {
        blocked(ContinuousCode.CONFIGURATION) {
            ContinuousStore(f.config, true) { path -> if (path == f.missions) profile else "ext4" }
        }
    }
    // Temporary local operative roots remain allowed; only the separate outbox must be persistent.
    check(ContinuousStore(f.config, true) { "ext4" }.lookup(f.reg.runtime) == f.reg)
}

private fun archiveCapabilitiesCannotOverlapOperativeOrOutboxRoots() = ContinuousFixture().use { f ->
    // M1 inventory roots may differ from the new M2 mission root; that must not weaken separation.
    val unrelated = f.archive.copy(request = InventoryRequest(listOf(SearchRoot(f.root.resolve("unrelated-not-opened")))))
    for (target in listOf(f.missions.resolve("archive-not-opened"), f.missions, f.root)) {
        blocked(ContinuousCode.CONFIGURATION) {
            ContinuousStore(f.config.copy(archive = unrelated.copy(destination = target)), true)
        }
        blocked(ContinuousCode.CONFIGURATION) {
            ContinuousStore(f.config.copy(archive = unrelated.copy(rescue = requireNotNull(unrelated.rescue).copy(spool = target))), true)
        }
        // Public API actual delivery capability can differ from a separate/null declaration.
        for (declared in listOf(null, unrelated.destination)) blocked(ContinuousCode.CONFIGURATION) {
            ContinuousStore(f.config.copy(archive = unrelated.copy(destination = declared,
                delivery = DestinationConfiguration(target, UUID.randomUUID()))), true)
        }
    }
    blocked(ContinuousCode.CONFIGURATION) {
        ContinuousStore(f.config.copy(archive = unrelated.copy(delivery = DestinationConfiguration(f.state.resolve("target-not-opened"), UUID.randomUUID()))), true)
    }
    // Normalize aliases supplied through the composable public API before comparing boundaries.
    blocked(ContinuousCode.CONFIGURATION) {
        ContinuousStore(f.config.copy(archive = unrelated.copy(destination = f.root.resolve("unused/../missions/archive-not-opened"))), true)
    }
    check(ContinuousStore(f.config.copy(archive = unrelated), true).lookup(f.reg.runtime) == f.reg)
    check(!Files.exists(f.missions.resolve("archive-not-opened")) && !Files.exists(f.state.resolve("target-not-opened")))
}

fun main() {
    val checks = listOf(::newEnrollmentStableIdentityAndNoAdoption, ::halfEnrollmentRecoversWithoutLegacyFallback,
        ::bytesSurviveBeforeAndAfterPublicationRecovery, ::ambiguousRecoveryBlocksAndPreservesBothImages,
        ::sameRevisionTransitionsAreNotCollapsed, ::noChangeStillAnchorsAgainstExternalDrift,
        ::globalAndPerMissionQuotasFailBeforePublication, ::captureLockIsNonblockingAndDoesNotRunEncryption,
        ::workerRequiresExactApprovalAndDoesNotDeliver, ::workerCrashAfterReadyReusesFullVerifiedPackage,
        ::workerFailureRetainsPartialAndBoundsAttempts, ::workerNeverOwnsCaptureLockDuringEncryption,
        ::workerDetectsImageChangesAndSecretContent, ::workerSpoolBoundRejectsBeforeAnyAttempt,
        ::policyChangeAndSymlinkCannotAdoptCapture, ::productionProfileRejectsTemporaryAndUnconfirmedState, ::notCommittedAttemptStillAnchorsAbsence,
        ::offlineDeliveryRemainsSeparateAndReportsLocalAcknowledgment, ::readyRecoveryRevalidatesActualSpoolIdentity, ::configuredMissionRootRejectsRemoteFilesystemProfiles, ::archiveCapabilitiesCannotOverlapOperativeOrOutboxRoots)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS continuous: ${checks.size} synthetic component scenarios; no E2E, NAS or live data")
}
