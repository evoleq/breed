package org.evoleq.breed.archive

import org.evoleq.breed.versions.*
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Path
import java.util.UUID

/** Evidence bytes only. Parsing this document never grants a capture, export or execution capability. */
enum class ProvenanceScope { LEGACY_DECLARATION, MANAGED_CAPTURE, TRANSITION_BASELINE }
enum class ProvenanceAuthority { DECLARED_ONLY, VALIDATED_IMMUTABLE_CAPTURE }
enum class ProvenanceSource { NOT_APPLICABLE, SOURCE_UNRESOLVED, DECLARED_IN_BOUND_MANIFEST }
data class ProvenanceImage(val logicalName: String, val bytes: Long, val sha256: String) {
    init {
        provenanceText(logicalName, 200)
        require(!logicalName.startsWith('/') && ':' !in logicalName && '\\' !in logicalName &&
            logicalName.split('/').none { it.isBlank() || it in setOf(".", "..") })
        require(bytes in 0..ArchiveFormat.OBJECT_BYTES && hashValue(sha256))
    }
}
data class ProvenanceCapture(val rootId: UUID, val registration: UUID, val capture: UUID,
    val origin: ManagedOrigin, val recordSha256: String, val descriptorSha256: String) {
    init { require(hashValue(recordSha256) && hashValue(descriptorSha256)) }
}
data class ProvenanceSourceDeclaration(val manifestSha256: String, val declaredSourceCommit: String) {
    init { require(hashValue(manifestSha256) && declaredSourceCommit.matches(Regex("[0-9a-f]{40}|[0-9a-f]{64}"))) }
}

class ArchiveProvenance private constructor(val image: ProvenanceImage, val declaredVersion: String?,
    val capture: ProvenanceCapture?, val sourceDeclaration: ProvenanceSourceDeclaration?, val baseline: CaptureBaseline?) {
    val scope = if (capture == null) ProvenanceScope.LEGACY_DECLARATION else if (baseline == null) ProvenanceScope.MANAGED_CAPTURE else ProvenanceScope.TRANSITION_BASELINE
    val authority = if (capture == null) ProvenanceAuthority.DECLARED_ONLY else ProvenanceAuthority.VALIDATED_IMMUTABLE_CAPTURE
    val sourceStatus = if (capture == null) ProvenanceSource.NOT_APPLICABLE else if (sourceDeclaration == null) ProvenanceSource.SOURCE_UNRESOLVED else ProvenanceSource.DECLARED_IN_BOUND_MANIFEST
    init {
        declaredVersion?.let { provenanceText(it) }
        require(capture != null || sourceDeclaration == null && baseline == null)
        require(capture == null || declaredVersion == null)
        sourceDeclaration?.let { require(it.manifestSha256 == capture!!.origin.release) }
        baseline?.let { b ->
            val c = requireNotNull(capture)
            require(listOf(b.template, b.fromReady, b.fromRelease, b.payloadOrigin, b.checkpointRelease, b.targetRelease).all(::hashValue))
            require(b.fromGeneration in 1..8 && b.targetGeneration == b.fromGeneration + 1 && c.origin.generation <= b.fromGeneration)
            require(b.payloadOrigin == managedHash(c.origin.encode()) && b.checkpointRelease == b.targetRelease && b.selectionHash == c.origin.selection)
            require(b.selectionId == "NONE" && b.selectionHash == "NONE" && b.selectionReady == "NONE" ||
                b.selectionId.matches(Regex("[A-Za-z0-9-]{1,128}")) && hashValue(b.selectionHash) && hashValue(b.selectionReady))
        }
    }
    fun encode(): ByteArray = ManagedFiles.encode(MAGIC, LIMIT) { o ->
        o.writeUTF(scope.name); o.writeUTF(authority.name); o.writeUTF(sourceStatus.name)
        o.writeUTF(image.logicalName); o.writeLong(image.bytes); o.writeUTF(image.sha256)
        o.optional(declaredVersion)
        if (capture != null) {
            listOf(capture.rootId, capture.registration, capture.capture).forEach { o.writeUTF(it.toString()) }
            val origin = capture.origin
            listOf(origin.mission.toString(), origin.birth.toString(), origin.release, origin.profile).forEach(o::writeUTF)
            o.writeLong(origin.generation); o.writeUTF(origin.kind); o.optional(origin.selection.takeUnless { it == "NONE" }); o.writeUTF(managedHash(origin.encode()))
            o.writeUTF(capture.recordSha256); o.writeUTF(capture.descriptorSha256)
            o.optional(sourceDeclaration?.manifestSha256); o.optional(sourceDeclaration?.declaredSourceCommit)
        }
        if (baseline != null) {
            listOf(baseline.transition.toString(), baseline.template, baseline.fromReady, baseline.fromRelease).forEach(o::writeUTF)
            o.writeLong(baseline.fromGeneration); o.writeUTF(baseline.checkpointRelease); o.writeUTF(baseline.targetRelease); o.writeLong(baseline.targetGeneration)
            o.optional(baseline.selectionId.takeUnless { it == "NONE" }); o.optional(baseline.selectionReady.takeUnless { it == "NONE" })
        }
    }
    companion object {
        const val MAGIC = "breed-archive-provenance-1"
        const val LIMIT = 65_536
        internal fun legacy(image: ProvenanceImage, declaredVersion: String?) = ArchiveProvenance(image, declaredVersion, null, null, null)
        internal fun captured(image: ProvenanceImage, capture: ProvenanceCapture, baseline: CaptureBaseline?, manifest: ByteArray?): ArchiveProvenance {
            val declaration = manifest?.let {
                require(it.size <= 2_097_152) // Before copying or parsing caller-owned input.
                val frozen = it.copyOf(); val parsed = ReleaseManifest.parse(frozen)
                require(parsed.id == capture.origin.release)
                ProvenanceSourceDeclaration(parsed.id, parsed.metadata.sourceCommit)
            }
            return ArchiveProvenance(image, null, capture, declaration, baseline)
        }
        fun decode(bytes: ByteArray): ArchiveProvenance = ManagedFiles.decode(bytes, MAGIC, LIMIT) { i ->
            val scope = ProvenanceScope.valueOf(i.text()); val authority = ProvenanceAuthority.valueOf(i.text()); val status = ProvenanceSource.valueOf(i.text())
            val image = ProvenanceImage(i.text(), i.readLong(), i.text()); val declared = i.optional()
            var capture: ProvenanceCapture? = null; var source: ProvenanceSourceDeclaration? = null; var baseline: CaptureBaseline? = null
            if (scope != ProvenanceScope.LEGACY_DECLARATION) {
                val root = i.uuid(); val registration = i.uuid(); val id = i.uuid()
                val origin = ManagedOrigin(i.uuid(), i.uuid(), i.text(), i.text(), i.readLong(), i.text(), i.optional() ?: "NONE")
                require(i.text() == managedHash(origin.encode()))
                capture = ProvenanceCapture(root, registration, id, origin, i.text(), i.text())
                val manifest = i.optional(); val commit = i.optional()
                require((manifest == null) == (commit == null))
                source = manifest?.let { ProvenanceSourceDeclaration(it, requireNotNull(commit)) }
            }
            if (scope == ProvenanceScope.TRANSITION_BASELINE) {
                val c = requireNotNull(capture)
                baseline = CaptureBaseline(i.uuid(), i.text(), i.text(), i.text(), i.readLong(), managedHash(c.origin.encode()),
                    i.text(), i.text(), i.readLong(), i.optional() ?: "NONE", c.origin.selection, i.optional() ?: "NONE")
            }
            ArchiveProvenance(image, declared, capture, source, baseline).also {
                require(it.scope == scope && it.authority == authority && it.sourceStatus == status)
            }
        }.also { require(it.encode().contentEquals(bytes)) }
    }
}
private fun provenanceText(value: String, chars: Int = 1024) {
    require(value.isNotBlank() && value.length <= chars && value.toByteArray(Charsets.UTF_8).size <= 1024)
}
private fun DataOutputStream.optional(value: String?) { writeBoolean(value != null); if (value != null) writeUTF(value) }
private fun DataInputStream.text(): String = readUTF().also { provenanceText(it) }
private fun DataInputStream.optional(): String? = if (readBoolean()) text() else null
private fun DataInputStream.uuid(): UUID = text().let { UUID.fromString(it).also { id -> require(id.toString() == it) } }

/** A data-file witness has no catalog/store/process/lock capability. */
internal data class ProvenanceWitness(val path: Path, val bytes: Long, val sha256: String) {
    fun validate() {
        val observed = readRegular(path, bytes, 0).observation
        if (observed.bytes != bytes || observed.sha256 != sha256) throw ProvenanceFailure(ProvenanceCode.SOURCE_CHANGED)
    }
}

/** Frozen local input, created only by an explicit legacy selection or the validated history adapter. */
class ProvenanceRequest private constructor(document: ArchiveProvenance, protectedPaths: List<Path>, witnesses: List<ProvenanceWitness>) {
    private val encoded = document.encode()
    private val protectedPaths = protectedPaths.toList().also { require(it.all { p -> p.isAbsolute && p == p.normalize() }) }
    @get:JvmSynthetic internal val protected: List<Path> get() = protectedPaths.toList()
    private val inputs = witnesses.toList()
    fun document(): ArchiveProvenance = ArchiveProvenance.decode(encoded.copyOf())
    internal fun bytes() = encoded.copyOf()
    internal fun recheck() = inputs.forEach { it.validate() }
    companion object {
        @JvmSynthetic
        internal fun validatedCapture(document: ArchiveProvenance, protected: List<Path>, witnesses: List<ProvenanceWitness>) =
            ProvenanceRequest(document, protected, witnesses)
        /** Does not open a control/catalog, parse a journal or infer an active version. */
        fun legacy(selected: SelectedFile, logicalName: String, declaredVersion: String?, config: InventoryConfiguration,
            additionalProtected: List<Path> = emptyList()): ProvenanceRequest {
            val roots = config.request.roots.map { it.path.toAbsolutePath().normalize() }
            require(roots.any { selected.path.startsWith(it) } && selected.bytes <= ArchiveFormat.OBJECT_BYTES)
            RescuePolicy.checkPath(selected.path)
            require(!selected.path.fileName.toString().endsWith(".lock", ignoreCase = true)) // Never open another live lock inode as source data.
            val witness = ProvenanceWitness(selected.path, selected.bytes, selected.sha256); witness.validate()
            val rescue = config.rescue
            val protected = roots + listOfNotNull(selected.path, config.source, config.destination, config.delivery?.directory,
                rescue?.spool, rescue?.age?.executable, rescue?.age?.recipients) + additionalProtected
            return ProvenanceRequest(ArchiveProvenance.legacy(ProvenanceImage(logicalName, selected.bytes, selected.sha256), declaredVersion), protected, listOf(witness))
        }
    }
}

/** Trusted managed embedding derives these required locators from retained P0, never caller defaults. */
class ManagedProvenanceBoundary(val profile: String, val catalog: Path, val repository: Path, val workspaces: Path,
    additional: List<Path> = emptyList()) {
    internal val paths = (listOf(catalog, repository, workspaces) + additional).toList()
    init { require(hashValue(profile) && paths.all { it.isAbsolute && it == it.normalize() }) }
}
