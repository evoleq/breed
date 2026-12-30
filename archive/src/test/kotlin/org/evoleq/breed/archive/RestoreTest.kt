package org.evoleq.breed.archive

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Fake authenticated input, not a rescue/deliver/restore E2E pipeline. All bytes originate here. */
private class RestoreFixture : AutoCloseable {
    val root: Path = Files.createTempDirectory("breed77-synthetic-restore-")
    fun privateDir(name: String): Path = Files.createDirectory(root.resolve(name),
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
    val archive = privateDir("archive")
    val output = privateDir("output")
    val archiveId = UUID.randomUUID()
    val packageId = UUID.randomUUID()
    val captureId = UUID.randomUUID()
    val bytes = "Invented original journal bytes, no semantic claim".toByteArray()
    val objectName = "objects/${sha256(bytes)}"
    val config = RestoreConfiguration(archive, ArchiveKind.DESTINATION, archiveId, output, "indexed-v1",
        root.resolve("unused-age"), "v1.4.0", "a".repeat(64), root.resolve("unused-identity"), "b".repeat(64))
    init {
        Files.writeString(archive.resolve(".breed-archive-id"), archiveId.toString())
        val cipher = "Invented ciphertext placeholder; fake decryptor only".toByteArray()
        Files.write(archive.resolve("$packageId.zip.age"), cipher)
        Files.write(archive.resolve("$packageId.ready"), SpoolReceipt(packageId, captureId, cipher.size.toLong(), sha256(cipher)).encode())
    }
    fun manifest(): Properties = Properties().apply {
        setProperty("schema", "breed-archive-manifest-1"); setProperty("packageId", packageId.toString())
        setProperty("captureId", captureId.toString()); setProperty("capturedAt", "2026-01-01T00:00:00Z")
        setProperty("project", "invented"); setProperty("mission", "invented"); setProperty("missionIdentity", "unknown")
        setProperty("host", "invented-offline-host"); setProperty("breedVersion", "unknown")
        setProperty("declaredRevision", "invented-declared-7"); setProperty("journalValidation", "not-performed")
        setProperty("classification", "SYNTHETIC"); setProperty("classificationReason", "Invented fixture")
        setProperty("coverage", "selected-files-only"); setProperty("coordination", "owner-attested-not-independently-verified")
        setProperty("coordinationReference", "Invented no active writers")
        setProperty("contentReview", "owner-approved-plus-known-pattern-check-not-proof-of-secret-absence")
        setProperty("selectionSha256", "c".repeat(64)); setProperty("recipientSetSha256", "d".repeat(64))
        setProperty("encryption", "age-v1"); setProperty("encryptionToolVersion", "v1.4.0")
        setProperty("encryptionToolSha256", "e".repeat(64)); setProperty("files", "1"); setProperty("gaps", "1")
        setProperty("gap.0", "Invented selected-only coverage gap")
        setProperty("file.0.source", "/invented/unavailable-original-host/runtime/mission.bin")
        setProperty("file.0.bytes", bytes.size.toString()); setProperty("file.0.sha256", sha256(bytes))
        setProperty("file.0.object", objectName)
    }
    fun zip(p: Properties = manifest(), extras: Map<String, ByteArray> = emptyMap(), manifestSuffix: String = ""): ByteArray {
        val data = ByteArrayOutputStream().also { p.store(it, "Synthetic manifest") }.toByteArray() + manifestSuffix.toByteArray()
        return packageZip(linkedMapOf("manifest.properties" to data, objectName to bytes) + extras)
    }
    fun service(zip: ByteArray) = RestoreService(object : Decryption {
        override fun authenticatedZip(config: RestoreConfiguration, receipt: SpoolReceipt) = zip
    })
    fun emptyOutput() = Files.list(output).use { it.count() } == 0L
    override fun close() { root.toFile().deleteRecursively() }
}

private fun packageZip(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { output ->
    ZipOutputStream(output).use { zip -> entries.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() } }
}.toByteArray()

private fun rejectWithoutOutput(f: RestoreFixture, zip: ByteArray) {
    check(runCatching { f.service(zip).restore(f.config, f.packageId) }.exceptionOrNull() is TransferFailure)
    check(f.emptyOutput())
}

private fun indexedRestorePreservesBytesProvenanceAndDeclaredGaps() = RestoreFixture().use { f ->
    val result = f.service(f.zip()).restore(f.config, f.packageId)
    check(result.files == 1 && result.bytes == f.bytes.size.toLong() && result.declaredRevision == "invented-declared-7" && result.gaps == 1)
    val file = f.output.resolve("selected-0000.bin")
    check(Files.readAllBytes(file).contentEquals(f.bytes) && !Files.isSymbolicLink(file))
    check(Files.getPosixFilePermissions(file) == PosixFilePermissions.fromString("rw-------"))
    val index = Properties().apply { Files.newInputStream(f.output.resolve("restore-index.properties")).use(::load) }
    check(index.getProperty("file.0.originalSource") == "/invented/unavailable-original-host/runtime/mission.bin")
    check(index.getProperty("coverage") == "selected-files-only")
    check(Files.exists(f.output.resolve("restore.complete")))
    check(runCatching { f.service(f.zip()).restore(f.config, f.packageId) }.isFailure)
}

private fun originalSourceNamesAreMetadataNeverDestinations() = RestoreFixture().use { f ->
    val manifest = f.manifest().apply { setProperty("file.0.source", "C:\\NUL:secret\\..\\alias. ") }
    f.service(f.zip(manifest)).restore(f.config, f.packageId)
    check(Files.exists(f.output.resolve("selected-0000.bin")))
    check(Files.list(f.output).use { it.noneMatch { path -> ':' in path.fileName.toString() } })
}

private fun namespaceTraversalDeviceAndCaseAliasesAreRejected() = RestoreFixture().use { f ->
    for (name in listOf("../escape", "/absolute", "C:relative", "NUL", "objects/../escape", "objects/AA", "Manifest.properties", "objects/key:stream")) {
        rejectWithoutOutput(f, f.zip(extras = mapOf(name to byteArrayOf(1))))
    }
}

private fun symlinkMetadataAndUnsupportedZipProfilesAreRejected() = RestoreFixture().use { f ->
    val link = f.zip()
    val directory = (0 until link.size - 4).first { ByteBuffer.wrap(link, it, 4).order(ByteOrder.LITTLE_ENDIAN).int == 0x02014b50 }
    ByteBuffer.wrap(link).order(ByteOrder.LITTLE_ENDIAN).putInt(directory + 38, 0xa000 shl 16)
    rejectWithoutOutput(f, link)
    val trailing = f.zip() + byteArrayOf(1)
    rejectWithoutOutput(f, trailing)
    val multidisk = f.zip()
    ByteBuffer.wrap(multidisk).order(ByteOrder.LITTLE_ENDIAN).putShort(multidisk.size - 22 + 4, 1.toShort())
    rejectWithoutOutput(f, multidisk)
}

private fun missingExtraObjectsAndManifestHashContradictionsFail() = RestoreFixture().use { f ->
    val badHash = f.manifest().apply { setProperty("file.0.bytes", "1") }
    rejectWithoutOutput(f, f.zip(badHash))
    rejectWithoutOutput(f, packageZip(mapOf("manifest.properties" to byteArrayOf(1))))
    rejectWithoutOutput(f, f.zip(extras = mapOf("objects/${"f".repeat(64)}" to byteArrayOf(2))))
    val wrongIdentity = f.manifest().apply { setProperty("packageId", UUID.randomUUID().toString()) }
    rejectWithoutOutput(f, f.zip(wrongIdentity))
}

private fun duplicateManifestKeysAndInflationBudgetsFail() = RestoreFixture().use { f ->
    rejectWithoutOutput(f, f.zip(manifestSuffix = "\nfiles=1\n"))
    val tooLarge = ByteArray(16_777_217)
    rejectWithoutOutput(f, packageZip(mapOf("manifest.properties" to byteArrayOf(1), f.objectName to tooLarge)))
}

private fun duplicateZipNamesAreRejectedBeforeInflation() = RestoreFixture().use { f ->
    val other = "objects/${"f".repeat(64)}"
    val zip = f.zip(extras = mapOf(other to byteArrayOf(2)))
    val original = other.toByteArray(); val replacement = f.objectName.toByteArray()
    var changed = 0
    var i = 0
    while (i <= zip.size - original.size) {
        if (zip.copyOfRange(i, i + original.size).contentEquals(original)) {
            replacement.copyInto(zip, i); changed++; i += original.size
        } else i++
    }
    check(changed == 2)
    rejectWithoutOutput(f, zip)
}

private fun generatedNamesDoNotDependOnMachineLocale() = RestoreFixture().use { f ->
    val previous = java.util.Locale.getDefault()
    try {
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar"))
        f.service(f.zip()).restore(f.config, f.packageId)
        check(Files.exists(f.output.resolve("selected-0000.bin")))
    } finally { java.util.Locale.setDefault(previous) }
}

private fun archiveCorruptionOrFailedAuthenticationNeverExtracts() = RestoreFixture().use { f ->
    val fail = RestoreService(object : Decryption {
        override fun authenticatedZip(config: RestoreConfiguration, receipt: SpoolReceipt): ByteArray =
            throw TransferFailure(TransferCode.DECRYPTION_FAILED)
    })
    check(runCatching { fail.restore(f.config, f.packageId) }.exceptionOrNull() is TransferFailure)
    check(f.emptyOutput())
    Files.writeString(f.archive.resolve("${f.packageId}.zip.age"), "invented corruption")
    check(runCatching { f.service(f.zip()).restore(f.config, f.packageId) }.exceptionOrNull() is TransferFailure)
    check(f.emptyOutput())
}

private fun nonemptyOverlappingAndLinkedOutputsFail() = RestoreFixture().use { f ->
    val service = f.service(f.zip())
    check(runCatching { service.restore(f.config.copy(output = f.archive), f.packageId) }.isFailure)
    val alias = Files.createSymbolicLink(f.root.resolve("output-alias"), f.output)
    check(runCatching { service.restore(f.config.copy(output = alias), f.packageId) }.isFailure)
    Files.writeString(f.output.resolve("preserve.txt"), "invented prior content")
    check(runCatching { service.restore(f.config, f.packageId) }.isFailure)
    check(Files.readString(f.output.resolve("preserve.txt")) == "invented prior content" && !Files.exists(f.output.resolve("restore.complete")))
}

private fun interruptedExtractionPreservesPrivatePartialFilesWithoutCompletion() = RestoreFixture().use { f ->
    val zip = f.zip()
    val service = RestoreService(object : Decryption {
        override fun authenticatedZip(config: RestoreConfiguration, receipt: SpoolReceipt) = zip
    }, { throw TransferFailure(TransferCode.INTERRUPTED) })
    check(runCatching { service.restore(f.config, f.packageId) }.exceptionOrNull() is TransferFailure)
    val partial = f.output.resolve("selected-0000.bin")
    check(Files.readAllBytes(partial).contentEquals(f.bytes) && !Files.exists(f.output.resolve("restore.complete")))
    check(runCatching { f.service(zip).restore(f.config, f.packageId) }.isFailure)
    check(Files.readAllBytes(partial).contentEquals(f.bytes))
}

fun main() {
    val checks = listOf(::indexedRestorePreservesBytesProvenanceAndDeclaredGaps, ::originalSourceNamesAreMetadataNeverDestinations,
        ::namespaceTraversalDeviceAndCaseAliasesAreRejected, ::symlinkMetadataAndUnsupportedZipProfilesAreRejected,
        ::missingExtraObjectsAndManifestHashContradictionsFail, ::duplicateManifestKeysAndInflationBudgetsFail,
        ::archiveCorruptionOrFailedAuthenticationNeverExtracts, ::nonemptyOverlappingAndLinkedOutputsFail,
        ::interruptedExtractionPreservesPrivatePartialFilesWithoutCompletion, ::duplicateZipNamesAreRejectedBeforeInflation,
        ::generatedNamesDoNotDependOnMachineLocale)
    checks.forEach { it(); println("PASS ${it.name}") }
    println("PASS restore: ${checks.size} focused synthetic scenarios; fake authenticated bytes only")
}
