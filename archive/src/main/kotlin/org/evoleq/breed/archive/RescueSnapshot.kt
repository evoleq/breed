package org.evoleq.breed.archive

import java.io.OutputStream
import java.time.Instant
import java.util.Properties
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal data class CapturedFile(val selected: SelectedFile, val content: ByteArray)

/** Requires genuine owner coordination. Re-reading is a change detector, not a substitute for it. */
internal class QuiescentSnapshot(private val selection: RescueSelection, private val config: InventoryConfiguration) {
    private val rescue = requireNotNull(config.rescue)

    fun capture(): List<CapturedFile> {
        selection.requireApproval()
        val limits = rescue.limits
        if (selection.files.size > limits.maxFiles || selection.files.any { it.bytes > limits.maxFileBytes } ||
            selection.files.sumOf { it.bytes } > limits.maxTotalBytes) throw RescueFailure(RescueCode.BYTE_LIMIT)
        val roots = config.request.roots.map { it.path.toAbsolutePath().normalize() }
        return selection.files.map { selected ->
            if (roots.none { selected.path.startsWith(it) }) throw RescueFailure(RescueCode.POLICY_BLOCKED)
            RescuePolicy.checkPath(selected.path)
            val read = checkedRead(selected, selected.bytes.toInt())
            RescuePolicy.checkContent(read.prefix)
            CapturedFile(selected, read.prefix)
        }
    }

    fun revalidate() { selection.files.forEach { checkedRead(it, 0) } }

    private fun checkedRead(selected: SelectedFile, retain: Int): ReadFile = try {
        val file = readRegular(selected.path, selected.bytes, retain)
        if (file.observation.sha256 != selected.sha256 || file.observation.bytes != selected.bytes)
            throw RescueFailure(RescueCode.SOURCE_CHANGED)
        file
    } catch (error: Exception) {
        throw if (error is RescueFailure) error else RescueFailure(RescueCode.SOURCE_CHANGED)
    }
}

internal fun encryptedBundle(
    selection: RescueSelection, files: List<CapturedFile>, captureId: UUID, packageId: UUID,
    age: AgeConfiguration, capturedAt: Instant, output: OutputStream
) {
    val manifest = Properties().apply {
        setProperty("schema", "breed-archive-manifest-1")
        setProperty("captureId", captureId.toString())
        setProperty("packageId", packageId.toString())
        setProperty("capturedAt", capturedAt.toString())
        setProperty("project", selection.project); setProperty("mission", selection.mission)
        setProperty("missionIdentity", selection.missionIdentity)
        setProperty("host", selection.host); setProperty("breedVersion", selection.breedVersion)
        setProperty("declaredRevision", selection.revision); setProperty("journalValidation", "not-performed")
        setProperty("classification", selection.classification.name)
        setProperty("classificationReason", selection.classificationReason)
        setProperty("coverage", "selected-files-only")
        setProperty("coordination", "owner-attested-not-independently-verified")
        setProperty("coordinationReference", selection.coordinationReference)
        setProperty("contentReview", "owner-approved-plus-known-pattern-check-not-proof-of-secret-absence")
        setProperty("selectionSha256", selection.digest())
        setProperty("recipientSetSha256", selection.recipientSetSha256)
        setProperty("encryption", "age-v1"); setProperty("encryptionToolVersion", age.version)
        setProperty("encryptionToolSha256", age.executableSha256)
        setProperty("files", files.size.toString()); setProperty("gaps", selection.gaps.size.toString())
        selection.gaps.forEachIndexed { i, gap -> setProperty("gap.$i", gap) }
        files.forEachIndexed { i, file ->
            setProperty("file.$i.source", file.selected.path.toString())
            setProperty("file.$i.bytes", file.selected.bytes.toString())
            setProperty("file.$i.sha256", file.selected.sha256)
            setProperty("file.$i.object", "objects/${file.selected.sha256}")
        }
    }
    val metadata = ArchiveFormat.manifestBytes(manifest)
    // Check decoded values because Properties escaping can conceal separators from deny-patterns.
    manifest.stringPropertyNames().forEach { RescuePolicy.checkContent(manifest.getProperty(it).toByteArray(Charsets.UTF_8)) }
    RescuePolicy.checkContent(metadata)
    ZipOutputStream(BoundedArchiveOutput(output, ArchiveFormat.ZIP_BYTES)).use { zip ->
        zip.putNextEntry(ZipEntry("manifest.properties")); zip.write(metadata); zip.closeEntry()
        files.distinctBy { it.selected.sha256 }.forEach { file ->
            zip.putNextEntry(ZipEntry("objects/${file.selected.sha256}"))
            zip.write(file.content); zip.closeEntry()
        }
    }
}

/** Composition root for M1 rescue. There is deliberately no runner or archive-destination operation. */
class RescueService internal constructor(
    private val encryption: (AgeConfiguration) -> Encryption,
    private val syntheticSpool: Boolean = false,
    private val beforeReady: () -> Unit = {}
) {
    constructor() : this({ AgeEncryption(it) })

    fun rescue(configuration: InventoryConfiguration, selection: RescueSelection): SpoolReceipt =
        rescueIdentified(configuration, selection, UUID.randomUUID(), UUID.randomUUID())

    internal fun rescueIdentified(configuration: InventoryConfiguration, selection: RescueSelection, captureId: UUID, packageId: UUID): SpoolReceipt {
        try {
            if (Thread.currentThread().isInterrupted) throw RescueFailure(RescueCode.INTERRUPTED)
            val settings = configuration.rescue ?: throw RescueFailure(RescueCode.INVALID_SELECTION)
            selection.requireApproval()
            if (selection.spoolId != settings.spoolId || selection.recipientSetSha256 != settings.age.recipientsSha256)
                throw RescueFailure(RescueCode.APPROVAL_REQUIRED)
            val protected = configuration.request.roots.map { it.path.toAbsolutePath().normalize() } +
                listOfNotNull(configuration.destination, configuration.source, selection.source,
                    settings.age.executable, settings.age.recipients) + selection.files.map { it.path }
            if (protected.any { settings.spool.startsWith(it) || it.startsWith(settings.spool) })
                throw RescueFailure(RescueCode.UNSAFE_SPOOL)
            val controlFiles = listOfNotNull(configuration.source, selection.source, settings.age.executable, settings.age.recipients)
            if (selection.files.any { it.path in controlFiles }) throw RescueFailure(RescueCode.POLICY_BLOCKED)
            val spool = LocalSpool(settings, syntheticSpool)
            spool.validate()
            val snapshot = QuiescentSnapshot(selection, configuration)
            val captured = snapshot.capture()
            val time = Instant.now()
            return spool.save(captureId, { bundleId, output ->
                encryption(settings.age).encrypt({ plain -> encryptedBundle(selection, captured, captureId, bundleId,
                    settings.age, time, plain) }, output, settings.limits.maxCiphertextBytes)
            }, {
                beforeReady()
                if (Thread.currentThread().isInterrupted) throw RescueFailure(RescueCode.INTERRUPTED)
                snapshot.revalidate()
            }, packageId)
        } catch (error: Exception) {
            if (error is InterruptedException) Thread.currentThread().interrupt()
            throw if (error is RescueFailure) error else RescueFailure(RescueCode.SPOOL_FAILURE)
        }
    }
}
