package org.evoleq.breed.archive

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.file.Path
import java.security.MessageDigest
import java.util.Properties

enum class RescueCode {
    INVALID_SELECTION, APPROVAL_REQUIRED, SOURCE_CHANGED, POLICY_BLOCKED, BYTE_LIMIT,
    UNSAFE_SPOOL, ENCRYPTION_FAILED, TOOL_MISMATCH, INTERRUPTED, SPOOL_FAILURE
}
class RescueFailure(val code: RescueCode) : Exception(code.name)

internal fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).hex()
internal fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
internal fun hashValue(value: String): Boolean = value.matches(Regex("[0-9a-f]{64}"))

data class SelectedFile(val path: Path, val bytes: Long, val sha256: String)

/** Local attestations, not a lock or an independently authenticated statement about other writers. */
data class RescueSelection(
    val project: String,
    val mission: String,
    val classification: Classification,
    val classificationReason: String,
    val coordinationReference: String,
    val quiescenceConfirmed: Boolean,
    val contentsApproved: Boolean,
    val files: List<SelectedFile>,
    val gaps: List<String>,
    val spoolId: String,
    val recipientSetSha256: String,
    val host: String = "unknown",
    val breedVersion: String = "unknown",
    val revision: String = "unknown",
    val missionIdentity: String = "unknown",
    val approvalSha256: String? = null,
    val source: Path? = null
) {
    init {
        require(files.isNotEmpty() && files.size <= ArchiveFormat.FILES && gaps.size <= ArchiveFormat.GAPS)
        require(files.all { it.path.isAbsolute && it.path == it.path.normalize() && it.bytes in 0..ArchiveFormat.OBJECT_BYTES && hashValue(it.sha256) })
        require(files.map { it.path }.distinct().size == files.size)
        require(hashValue(recipientSetSha256))
        java.util.UUID.fromString(spoolId)
        require(listOf(project, mission, classificationReason, coordinationReference, host, breedVersion,
            revision, missionIdentity).all { it.isNotBlank() && it.length <= 1024 })
        require(gaps.all { it.isNotBlank() && it.length <= 1024 })
    }

    /** Length-delimited canonical selection; approval changes with metadata, coverage or output recipient set. */
    fun digest(): String = sha256(ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).use { out ->
            listOf("breed-rescue-selection-1", project, mission, classification.name, classificationReason,
                coordinationReference, quiescenceConfirmed.toString(), contentsApproved.toString(), spoolId,
                recipientSetSha256, host, breedVersion, revision, missionIdentity).forEach(out::writeUTF)
            out.writeInt(files.size)
            files.sortedBy { it.path.toString() }.forEach { out.writeUTF(it.path.toString()); out.writeLong(it.bytes); out.writeUTF(it.sha256) }
            out.writeInt(gaps.size)
            gaps.sorted().forEach(out::writeUTF)
        }
    }.toByteArray())

    fun requireApproval() {
        if (!quiescenceConfirmed || !contentsApproved || approvalSha256 != digest())
            throw RescueFailure(RescueCode.APPROVAL_REQUIRED)
    }

    companion object {
        fun load(file: Path): RescueSelection = try {
            from(readLocalSettings(file), file.toAbsolutePath().normalize().parent)
                .copy(source = file.toAbsolutePath().normalize())
        } catch (_: Exception) { throw RescueFailure(RescueCode.INVALID_SELECTION) }

        fun from(p: Properties, directory: Path): RescueSelection = try {
            val known = mutableSetOf("schema", "project", "mission", "classification", "classificationReason",
                "coordination.reference", "quiescenceConfirmed", "contentsApproved", "files", "gaps", "spoolId",
                "recipientSetSha256", "host", "breedVersion", "revision", "missionIdentity", "approvalSha256")
            fun value(key: String) = requireNotNull(p.getProperty(key)?.takeIf(String::isNotBlank))
            require(value("schema") == "1")
            fun bool(key: String) = value(key).toBooleanStrict()
            val count = value("files").toInt().also { require(it in 1..ArchiveFormat.FILES) }
            val gaps = (p.getProperty("gaps") ?: "0").toInt().also { require(it in 0..ArchiveFormat.GAPS) }
            val selected = (1..count).map { i ->
                known += listOf("file.$i.path", "file.$i.bytes", "file.$i.sha256")
                SelectedFile(directory.resolve(value("file.$i.path")).toAbsolutePath().normalize(),
                    value("file.$i.bytes").toLong(), value("file.$i.sha256"))
            }
            val missing = (1..gaps).map { i -> known += "gap.$i"; value("gap.$i") }
            require(p.stringPropertyNames().all { it in known })
            RescueSelection(value("project"), value("mission"), Classification.valueOf(value("classification")),
                value("classificationReason"), value("coordination.reference"), bool("quiescenceConfirmed"),
                bool("contentsApproved"), selected, missing, value("spoolId"), value("recipientSetSha256"),
                p.getProperty("host", "unknown"), p.getProperty("breedVersion", "unknown"),
                p.getProperty("revision", "unknown"), p.getProperty("missionIdentity", "unknown"), p.getProperty("approvalSha256"))
        } catch (_: Exception) { throw RescueFailure(RescueCode.INVALID_SELECTION) }
    }
}
