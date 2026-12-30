package org.evoleq.breed.archive

import java.io.ByteArrayOutputStream
import java.nio.file.*
import java.time.Instant
import java.util.Properties
import java.util.UUID
import java.util.zip.ZipInputStream

data class RestoreResult(val packageId: UUID, val files: Int, val bytes: Long, val declaredRevision: String, val gaps: Int)
private data class RestoreFile(val source: String, val objectName: String, val bytes: Long, val hash: String)
private fun indexedName(index: Int): String = "selected-%04d.bin".format(java.util.Locale.ROOT, index)

/** Extract only generated indexed names, never provenance paths, links, archived permissions or executables. */
class RestoreService internal constructor(private val decrypt: Decryption, private val afterFile: (Int) -> Unit = {}) {
    constructor() : this(AgeDecryption())

    fun restore(config: RestoreConfiguration, packageId: UUID): RestoreResult {
        try {
            if (Thread.currentThread().isInterrupted) throw TransferFailure(TransferCode.INTERRUPTED)
            val protected = listOfNotNull(config.archive, config.executable, config.identity, config.source)
            transferRequire(protected.none { config.output.startsWith(it) || it.startsWith(config.output) }, TransferCode.UNSAFE_PATH)
            privateLocalDirectory(config.output) { dir -> transferRequire(!dir.iterator().hasNext(), TransferCode.UNSAFE_PATH) }
            privateLocalDirectory(config.archive) { }
            val marker = readRegular(config.archive.resolve(config.kind.marker), 128, 128).prefix
            transferRequire(marker.toString(Charsets.UTF_8).trim() == config.archiveId.toString(), TransferCode.CONFLICT)
            val receipt = readReceipt(config.archive, packageId)
            verifyCipher(config.archive, receipt)
            val zip = decrypt.authenticatedZip(config, receipt)
            val names = validateZipEnvelope(zip)
            val objects = linkedMapOf<String, ByteArray>()
            var total = 0L
            ZipInputStream(zip.inputStream()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    transferRequire(entry.name in names && entry.name !in objects && !entry.isDirectory, TransferCode.INVALID_ARCHIVE)
                    val limit = if (entry.name == "manifest.properties") ArchiveFormat.MANIFEST_BYTES.toLong() else ArchiveFormat.OBJECT_BYTES
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        transferRequire(out.size().toLong() + n <= limit && total <= ArchiveFormat.INFLATED_BYTES, TransferCode.BUDGET)
                        out.write(buffer, 0, n)
                    }
                    objects[entry.name] = out.toByteArray()
                }
            }
            transferRequire(objects.keys == names, TransferCode.INVALID_ARCHIVE)
            val manifestBytes = objects.getValue("manifest.properties")
            val manifest = strictManifest(manifestBytes)
            val selected = validateManifest(manifest, receipt, objects)
            val result = RestoreResult(packageId, selected.size, selected.sumOf { it.bytes },
                manifest.getProperty("declaredRevision"), manifest.getProperty("gaps").toInt())
            // All authentication/structure/content checks precede the first output file.
            privateLocalDirectory(config.output) { directory ->
                transferRequire(!directory.iterator().hasNext(), TransferCode.UNSAFE_PATH)
                selected.forEachIndexed { i, file ->
                    if (Thread.currentThread().isInterrupted) throw TransferFailure(TransferCode.INTERRUPTED)
                    writeBytes(directory, config.output.fileSystem.getPath(indexedName(i)), objects.getValue(file.objectName))
                    afterFile(i)
                }
                writeBytes(directory, config.output.fileSystem.getPath("manifest.properties"), manifestBytes)
                val index = Properties().apply {
                    setProperty("layout", "indexed-v1"); setProperty("coverage", "selected-files-only")
                    setProperty("journalValidation", "not-performed"); setProperty("declaredRevision", result.declaredRevision)
                    setProperty("gaps", result.gaps.toString())
                    selected.forEachIndexed { i, file ->
                        setProperty("file.$i.output", indexedName(i))
                        setProperty("file.$i.originalSource", file.source)
                        setProperty("file.$i.sha256", file.hash)
                    }
                }
                val indexBytes = ByteArrayOutputStream().also { index.store(it, "Private indexed restore; no original runtime tree reconstructed") }.toByteArray()
                writeBytes(directory, config.output.fileSystem.getPath("restore-index.properties"), indexBytes)
                selected.forEachIndexed { i, file ->
                    val observed = readRegular(config.output.resolve(indexedName(i)), file.bytes, 0).observation
                    transferRequire(observed.bytes == file.bytes && observed.sha256 == file.hash, TransferCode.INTEGRITY_FAILURE)
                }
                if (Thread.currentThread().isInterrupted) throw TransferFailure(TransferCode.INTERRUPTED)
                val completion = "breed-restore-complete-1\npackageId=$packageId\nfiles=${result.files}\nbytes=${result.bytes}\n" +
                    "manifestSha256=${sha256(manifestBytes)}\nindexSha256=${sha256(indexBytes)}\nEND\n"
                publishBytes(config.output, "restore.complete", completion.toByteArray(Charsets.US_ASCII))
            }
            return result
        } catch (error: Exception) {
            if (error is InterruptedException) Thread.currentThread().interrupt()
            throw if (error is TransferFailure) error else TransferFailure(TransferCode.INVALID_ARCHIVE)
        }
    }

    private fun strictManifest(bytes: ByteArray): Properties {
        val properties = object : Properties() {
            override fun put(key: Any, value: Any): Any? {
                transferRequire(!containsKey(key) && size < ArchiveFormat.MANIFEST_FIELDS, TransferCode.INVALID_ARCHIVE)
                return super.put(key, value)
            }
        }
        properties.load(bytes.inputStream())
        return properties
    }

    private fun validateManifest(p: Properties, receipt: SpoolReceipt, objects: Map<String, ByteArray>): List<RestoreFile> {
        fun value(key: String) = requireNotNull(p.getProperty(key)?.takeIf { it.isNotBlank() && it.length <= ArchiveFormat.METADATA_CHARS })
        transferRequire(value("schema") == "breed-archive-manifest-1" && value("coverage") == "selected-files-only", TransferCode.INVALID_ARCHIVE)
        transferRequire(canonicalUuid(value("packageId")) == receipt.packageId && canonicalUuid(value("captureId")) == receipt.captureId,
            TransferCode.INTEGRITY_FAILURE)
        transferRequire(value("journalValidation") == "not-performed" && value("encryption") == "age-v1", TransferCode.INVALID_ARCHIVE)
        transferRequire(value("encryptionToolVersion") == "v1.4.0" && value("coordination") == "owner-attested-not-independently-verified",
            TransferCode.INVALID_ARCHIVE)
        transferRequire(value("contentReview") == "owner-approved-plus-known-pattern-check-not-proof-of-secret-absence", TransferCode.INVALID_ARCHIVE)
        val known = mutableSetOf("schema", "captureId", "packageId", "capturedAt", "project", "mission", "missionIdentity",
            "host", "breedVersion", "declaredRevision", "journalValidation", "classification", "classificationReason", "coverage",
            "coordination", "coordinationReference", "contentReview", "selectionSha256", "recipientSetSha256", "encryption",
            "encryptionToolVersion", "encryptionToolSha256", "files", "gaps")
        known.forEach { value(it) }
        Instant.parse(value("capturedAt")); Classification.valueOf(value("classification"))
        listOf("selectionSha256", "recipientSetSha256", "encryptionToolSha256").forEach {
            transferRequire(hashValue(value(it)), TransferCode.INVALID_ARCHIVE)
        }
        val count = value("files").toInt().also { transferRequire(it in 1..ArchiveFormat.FILES, TransferCode.BUDGET) }
        val gaps = value("gaps").toInt().also { transferRequire(it in 0..ArchiveFormat.GAPS, TransferCode.BUDGET) }
        (0 until gaps).forEach { i -> known += "gap.$i"; value("gap.$i") }
        val files = (0 until count).map { i ->
            known += listOf("file.$i.source", "file.$i.bytes", "file.$i.sha256", "file.$i.object")
            val source = value("file.$i.source")
            val size = value("file.$i.bytes").toLong()
            val hash = value("file.$i.sha256")
            val name = value("file.$i.object")
            transferRequire(size in 0..ArchiveFormat.OBJECT_BYTES && hashValue(hash) && name == "objects/$hash", TransferCode.INVALID_ARCHIVE)
            val bytes = objects[name] ?: throw TransferFailure(TransferCode.INVALID_ARCHIVE)
            transferRequire(bytes.size.toLong() == size && sha256(bytes) == hash, TransferCode.INTEGRITY_FAILURE)
            RestoreFile(source, name, size, hash)
        }
        transferRequire(p.stringPropertyNames() == known && files.sumOf { it.bytes } <= ArchiveFormat.SELECTED_BYTES, TransferCode.INVALID_ARCHIVE)
        transferRequire(files.map { it.source }.distinct().size == files.size &&
            objects.keys == files.map { it.objectName }.toSet() + "manifest.properties", TransferCode.INVALID_ARCHIVE)
        return files
    }
}
