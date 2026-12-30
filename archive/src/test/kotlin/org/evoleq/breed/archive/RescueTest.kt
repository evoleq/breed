package org.evoleq.breed.archive

import java.io.*
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties
import java.util.UUID
import java.util.zip.ZipInputStream

/** All files and metadata are invented here. The fake cipher tests workflow only, never encryption. */
private class RescueFixture : AutoCloseable {
    val root: Path = Files.createTempDirectory("breed77-synthetic-rescue-")
    val source: Path = Files.createDirectory(root.resolve("source"))
    val spool: Path = Files.createDirectory(root.resolve("spool"),
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val spoolId = UUID.randomUUID().toString()
    val evidence: Path = source.resolve("review.txt").also { Files.writeString(it, "Invented reviewed evidence") }
    val bin: Path = source.resolve("mission.bin").also {
        val bytes = ByteArrayOutputStream().also { out -> DataOutputStream(out).use { d ->
            d.writeUTF("breed-mission-8"); d.writeUTF("Invented opaque journal; not semantically valid")
        } }.toByteArray()
        Files.write(it, bytes)
    }
    val age = AgeConfiguration(root.resolve("age-not-invoked"), "v1.4.0", "a".repeat(64),
        root.resolve("recipients-not-opened"), "b".repeat(64), 1)
    val settings = RescueConfiguration(spool, spoolId, true, age)
    val config = InventoryConfiguration(InventoryRequest(listOf(SearchRoot(source))), root.resolve("destination-not-opened"), settings)
    val plaintext = object : Encryption {
        override fun encrypt(plaintext: (OutputStream) -> Unit, ciphertext: OutputStream, maxBytes: Long) { plaintext(ciphertext) }
    }
    init { Files.writeString(spool.resolve(".breed-spool-id"), spoolId) }
    fun selected(path: Path) = SelectedFile(path, Files.size(path), sha256(Files.readAllBytes(path)))
    fun selection(files: List<SelectedFile> = listOf(selected(bin), selected(evidence))) = RescueSelection(
        "invented-project", "invented-mission", Classification.SYNTHETIC, "Invented fixture, owner reviewed",
        "Synthetic writers held quiescent for the entire call", true, true, files,
        listOf("Only invented selected evidence; no original host"), spoolId, age.recipientsSha256,
        host = "invented-host", breedVersion = "unknown", revision = "unknown")
    fun approved(selection: RescueSelection = selection()) = selection.copy(approvalSha256 = selection.digest())
    fun service(cipher: Encryption = plaintext, beforeReady: () -> Unit = {}) = RescueService({ cipher }, true, beforeReady)
    fun ready(): List<Path> = Files.list(spool).use { s -> s.filter { it.toString().endsWith(".ready") }.toList() }
    fun entries(receipt: SpoolReceipt): Map<String, ByteArray> {
        val result = linkedMapOf<String, ByteArray>()
        ZipInputStream(Files.newInputStream(spool.resolve("${receipt.packageId}.zip.age"))).use { zip ->
            while (true) { val entry = zip.nextEntry ?: break; result[entry.name] = zip.readAllBytes() }
        }
        return result
    }
    override fun close() { root.toFile().deleteRecursively() }
}

private fun fails(code: RescueCode, action: () -> Any?) {
    val failure = runCatching(action).exceptionOrNull()
    check(failure is RescueFailure && failure.code == code) { "Expected $code, observed ${(failure as? RescueFailure)?.code}" }
}

private fun snapshotManifestAndOpaqueReceiptPreserveSelectedBytes() = RescueFixture().use { f ->
    val selection = f.approved()
    val before = Files.readAllBytes(f.bin)
    val receipt = f.service().rescue(f.config, selection)
    val entries = f.entries(receipt)
    val manifest = Properties().apply { load(entries.getValue("manifest.properties").inputStream()) }
    check(manifest.getProperty("schema") == "breed-archive-manifest-1")
    check(manifest.getProperty("captureId") == receipt.captureId.toString())
    check(manifest.getProperty("packageId") == receipt.packageId.toString())
    check(manifest.getProperty("project") == "invented-project")
    check(manifest.getProperty("coverage") == "selected-files-only")
    check(manifest.getProperty("journalValidation") == "not-performed")
    check(manifest.getProperty("declaredRevision") == "unknown")
    selection.files.forEach { check(entries.getValue("objects/${it.sha256}").contentEquals(Files.readAllBytes(it.path))) }
    check(before.contentEquals(Files.readAllBytes(f.bin)) && !Files.exists(f.source.resolve("mission.lock")))
    check(!Files.exists(f.config.destination))
    val marker = Files.readString(f.ready().single())
    check("invented" !in marker && f.source.toString() !in marker && "END\n" in marker)
    check(Files.getPosixFilePermissions(f.ready().single()) == PosixFilePermissions.fromString("rw-------"))
}

private fun approvalBindsWholeSelectionAndCoverage() = RescueFixture().use { f ->
    val approved = f.approved()
    val altered = listOf(approved.copy(files = approved.files.dropLast(1)), approved.copy(gaps = emptyList()),
        approved.copy(classification = Classification.UNKNOWN), approved.copy(contentsApproved = false),
        approved.copy(quiescenceConfirmed = false), approved.copy(revision = "invented-new-revision"),
        approved.copy(recipientSetSha256 = "c".repeat(64)), approved.copy(spoolId = UUID.randomUUID().toString()))
    fails(RescueCode.APPROVAL_REQUIRED) { f.service().rescue(f.config, f.selection()) }
    altered.forEach { selection -> fails(RescueCode.APPROVAL_REQUIRED) { f.service().rescue(f.config, selection) } }
    check(f.ready().isEmpty())
}

private fun changedMissingOrLinkedSourceProducesNoReady() = RescueFixture().use { f ->
    val approved = f.approved()
    Files.writeString(f.evidence, "Invented changed content")
    fails(RescueCode.SOURCE_CHANGED) { f.service().rescue(f.config, approved) }
    Files.delete(f.evidence)
    fails(RescueCode.SOURCE_CHANGED) { f.service().rescue(f.config, approved) }
    Files.createSymbolicLink(f.evidence, f.bin)
    fails(RescueCode.SOURCE_CHANGED) { f.service().rescue(f.config, approved) }
    check(f.ready().isEmpty())
}

private fun neutralFilenameSecretAndRawConfigurationAreBlocked() = RescueFixture().use { f ->
    Files.writeString(f.evidence, "Invented note\napi_key=FAKE_NEVER_VALID_KEY\n")
    fails(RescueCode.POLICY_BLOCKED) { f.service().rescue(f.config, f.approved()) }
    Files.write(f.evidence, byteArrayOf(0, 1, 0) + "AGE-SECRET-KEY-PQ-1FAKE".toByteArray())
    fails(RescueCode.POLICY_BLOCKED) { f.service().rescue(f.config, f.approved()) }
    val raw = f.source.resolve("pilot.properties").also { Files.writeString(it, "mission=invented") }
    fails(RescueCode.POLICY_BLOCKED) { f.service().rescue(f.config, f.approved(f.selection(listOf(f.selected(raw))))) }
    check(f.ready().isEmpty())
}

private fun declaredMetadataIsAlsoPolicyChecked() = RescueFixture().use { f ->
    val selection = f.selection().copy(gaps = listOf("api_key=FAKE_NEVER_VALID_KEY"))
    fails(RescueCode.POLICY_BLOCKED) { f.service().rescue(f.config, f.approved(selection)) }
    check(f.ready().isEmpty())
}

private fun sameContentDedupePreservesBothSourcesAndRepeatedRescue() = RescueFixture().use { f ->
    val copy = f.source.resolve("historical.bin").also { Files.copy(f.bin, it) }
    val selection = f.approved(f.selection(listOf(f.selected(f.bin), f.selected(copy))))
    val first = f.service().rescue(f.config, selection)
    val second = f.service().rescue(f.config, selection)
    val files = f.entries(first)
    check(files.keys.count { it.startsWith("objects/") } == 1)
    val manifest = Properties().apply { load(files.getValue("manifest.properties").inputStream()) }
    check(manifest.getProperty("files") == "2")
    check(manifest.getProperty("file.0.source") != manifest.getProperty("file.1.source"))
    check(first.packageId != second.packageId && first.captureId != second.captureId && f.ready().size == 2)
}

private fun resourceLimitsRejectBeforeReadingAndCiphertextIsBounded() = RescueFixture().use { f ->
    val settings = f.settings.copy(limits = RescueLimits(maxTotalBytes = 1))
    fails(RescueCode.BYTE_LIMIT) { f.service().rescue(f.config.copy(rescue = settings), f.approved()) }
    val tooLarge = object : Encryption {
        override fun encrypt(plaintext: (OutputStream) -> Unit, ciphertext: OutputStream, maxBytes: Long) { ciphertext.write(ByteArray(2048)) }
    }
    val smallOutput = f.settings.copy(limits = RescueLimits(maxCiphertextBytes = 1024))
    fails(RescueCode.BYTE_LIMIT) { f.service(tooLarge).rescue(f.config.copy(rescue = smallOutput), f.approved()) }
    check(f.ready().isEmpty())
}

private fun failedEncryptionPreservesIncompleteFileWithoutReady() = RescueFixture().use { f ->
    val failing = object : Encryption {
        override fun encrypt(plaintext: (OutputStream) -> Unit, ciphertext: OutputStream, maxBytes: Long) {
            ciphertext.write("invented-incomplete-ciphertext".toByteArray())
            throw RescueFailure(RescueCode.ENCRYPTION_FAILED)
        }
    }
    fails(RescueCode.ENCRYPTION_FAILED) { f.service(failing).rescue(f.config, f.approved()) }
    check(f.ready().isEmpty())
    check(Files.list(f.spool).use { files -> files.anyMatch { it.toString().endsWith(".zip.age") } })
}

private fun postCaptureChangeAndMarkerMismatchNeverProduceReady() = RescueFixture().use { f ->
    val approved = f.approved()
    fails(RescueCode.SOURCE_CHANGED) { f.service(beforeReady = {
        Files.writeString(f.evidence, "Invented concurrent change")
    }).rescue(f.config, approved) }
    Files.writeString(f.spool.resolve(".breed-spool-id"), UUID.randomUUID().toString())
    fails(RescueCode.UNSAFE_SPOOL) { f.service().rescue(f.config, f.approved()) }
    check(f.ready().isEmpty())
}

private fun ciphertextCorruptionBeforeReadinessIsDetected() = RescueFixture().use { f ->
    fails(RescueCode.SPOOL_FAILURE) { f.service(beforeReady = {
        val file = Files.list(f.spool).use { files -> files.filter { it.toString().endsWith(".zip.age") }.findFirst().orElseThrow() }
        Files.writeString(file, "invented-corrupted-ciphertext")
    }).rescue(f.config, f.approved()) }
    check(f.ready().isEmpty())
}

private fun receiptCollisionNeverOverwritesAnExistingFile() = RescueFixture().use { f ->
    var existing: Path? = null
    fails(RescueCode.SPOOL_FAILURE) { f.service(beforeReady = {
        val cipher = Files.list(f.spool).use { files -> files.filter { it.toString().endsWith(".zip.age") }.findFirst().orElseThrow() }
        existing = f.spool.resolve(cipher.fileName.toString().removeSuffix(".zip.age") + ".ready")
        Files.writeString(existing, "Invented preexisting receipt, never overwrite")
    }).rescue(f.config, f.approved()) }
    check(Files.readString(existing) == "Invented preexisting receipt, never overwrite")
}

private fun productionSpoolRejectsTemporaryStorageAndCancellation() = RescueFixture().use { f ->
    fails(RescueCode.UNSAFE_SPOOL) { RescueService().rescue(f.config, f.approved()) }
    try {
        Thread.currentThread().interrupt()
        fails(RescueCode.INTERRUPTED) { f.service().rescue(f.config, f.approved()) }
    } finally { Thread.interrupted() }
    check(f.ready().isEmpty())
}

private fun spoolAndSourcesMustBeSeparatePrivateAndOwnerConfirmed() = RescueFixture().use { f ->
    fails(RescueCode.UNSAFE_SPOOL) {
        f.service().rescue(f.config.copy(rescue = f.settings.copy(localPersistentConfirmed = false)), f.approved())
    }
    fails(RescueCode.UNSAFE_SPOOL) {
        f.service().rescue(f.config.copy(rescue = f.settings.copy(spool = f.source)), f.approved())
    }
    fails(RescueCode.UNSAFE_SPOOL) {
        f.service().rescue(f.config.copy(destination = f.spool), f.approved())
    }
    Files.setPosixFilePermissions(f.spool, PosixFilePermissions.fromString("rwxr-xr-x"))
    fails(RescueCode.SPOOL_FAILURE) { f.service().rescue(f.config, f.approved()) }
    check(f.ready().isEmpty())
}

private fun selectionParserAndLocalDigestUseNoSourceRead() = RescueFixture().use { f ->
    val p = Properties().apply {
        setProperty("schema", "1"); setProperty("project", "invented"); setProperty("mission", "invented")
        setProperty("classification", "SYNTHETIC"); setProperty("classificationReason", "Invented fixture")
        setProperty("coordination.reference", "Synthetic scope quiescent"); setProperty("quiescenceConfirmed", "true")
        setProperty("contentsApproved", "true"); setProperty("spoolId", f.spoolId)
        setProperty("recipientSetSha256", f.age.recipientsSha256); setProperty("files", "1")
        setProperty("file.1.path", "source/missing.bin"); setProperty("file.1.bytes", "1"); setProperty("file.1.sha256", "d".repeat(64))
    }
    val selection = RescueSelection.from(p, f.root)
    val report = Files.createDirectory(f.root.resolve("digest-report"),
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    writeApprovalDigest(report, selection, f.config.request)
    check(Files.readString(report.resolve("selection.sha256")).trim() == selection.digest())
    check(!Files.exists(selection.files.single().path))
    check(runCatching { writeApprovalDigest(report, selection, f.config.request) }.isFailure)
    p.setProperty("unexpected", "invented")
    fails(RescueCode.INVALID_SELECTION) { RescueSelection.from(p, f.root) }
}

private fun expandedUnicodeProvenanceCannotPublishAnUnrestorableManifest() = RescueFixture().use { f ->
    var parent = f.source
    repeat(16) { i -> parent = Files.createDirectory(parent.resolve("$i-" + "ä".repeat(90))) }
    val selected = (0 until 128).map { i ->
        val file = parent.resolve("evidence-$i.bin")
        Files.write(file, byteArrayOf(7))
        f.selected(file)
    }
    // Short relative selection names fit config limits; resolved paths expand under Properties escaping.
    val selection = f.approved(f.selection(selected))
    fails(RescueCode.BYTE_LIMIT) { f.service().rescue(f.config, selection) }
    check(f.ready().isEmpty())
}

fun main() {
    val checks = listOf(::snapshotManifestAndOpaqueReceiptPreserveSelectedBytes, ::approvalBindsWholeSelectionAndCoverage,
        ::changedMissingOrLinkedSourceProducesNoReady, ::neutralFilenameSecretAndRawConfigurationAreBlocked,
        ::declaredMetadataIsAlsoPolicyChecked, ::sameContentDedupePreservesBothSourcesAndRepeatedRescue,
        ::resourceLimitsRejectBeforeReadingAndCiphertextIsBounded, ::failedEncryptionPreservesIncompleteFileWithoutReady,
        ::postCaptureChangeAndMarkerMismatchNeverProduceReady, ::spoolAndSourcesMustBeSeparatePrivateAndOwnerConfirmed,
        ::ciphertextCorruptionBeforeReadinessIsDetected, ::receiptCollisionNeverOverwritesAnExistingFile,
        ::productionSpoolRejectsTemporaryStorageAndCancellation, ::selectionParserAndLocalDigestUseNoSourceRead,
        ::expandedUnicodeProvenanceCannotPublishAnUnrestorableManifest)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS rescue: ${checks.size} focused synthetic scenarios; fake cipher tests workflow only")
}
