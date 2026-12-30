package org.evoleq.breed.archive

import java.nio.file.Path
import java.util.UUID

enum class ContinuousCode { CONFIGURATION, BUSY, CAPACITY, CONFLICT, RECOVERY_REQUIRED, POLICY_BLOCKED, IO }
class ContinuousFailure(val code: ContinuousCode) : IllegalStateException("Continuous archive: ${code.name}")
internal fun continuousRequire(value: Boolean, code: ContinuousCode) { if (!value) throw ContinuousFailure(code) }
internal fun <T> continuousGuard(action: () -> T): T = try { action() } catch (error: Exception) {
    if (error is InterruptedException) Thread.currentThread().interrupt()
    throw if (error is ContinuousFailure) error else ContinuousFailure(ContinuousCode.IO)
}

data class ContinuousLimits(val maxRegistrations: Int = 128, val maxCaptures: Int = 4096,
    val maxCapturesPerMission: Int = 1024, val maxStoredBytes: Long = 1_073_741_824,
    val maxSnapshotBytes: Long = ArchiveFormat.OBJECT_BYTES, val maxArchiveAttempts: Int = 3,
    val maxSpoolBytes: Long = 1_073_741_824) {
    init {
        require(maxRegistrations in 1..128 && maxCaptures in 1..4096 && maxCapturesPerMission in 1..1024)
        require(maxStoredBytes in 1..17_179_869_184 && maxSnapshotBytes in 1..ArchiveFormat.OBJECT_BYTES)
        require(maxArchiveAttempts in 1..5 && maxSpoolBytes in 1024..17_179_869_184)
    }
}

/** Explicit machine-local configuration. No discovery, environment defaults or destination activation. */
data class ContinuousConfiguration(val stateRoot: Path, val installationId: UUID, val missionRoot: Path,
    val archive: InventoryConfiguration, val localPersistentConfirmed: Boolean,
    val classification: Classification, val classificationReason: String, val breedVersion: String = "unknown",
    val limits: ContinuousLimits = ContinuousLimits(), val source: Path? = null) {
    init {
        require(listOf(stateRoot, missionRoot).all { it.isAbsolute && it == it.normalize() })
        require(classificationReason.isNotBlank() && classificationReason.length <= 1024 && breedVersion.length in 1..1024)
        require(archive.rescue != null)
    }
    fun policyHash(): String {
        val rescue = requireNotNull(archive.rescue)
        return sha256(binaryDocument("breed-continuous-policy-1") { out ->
            listOf(installationId.toString(), stateRoot.toString(), missionRoot.toString(), classification.name,
                classificationReason, rescue.spool.toString(), rescue.spoolId, rescue.age.executable.toString(),
                rescue.age.version, rescue.age.executableSha256, rescue.age.recipients.toString(), rescue.age.recipientsSha256,
                rescue.limits.toString())
                .forEach(out::writeUTF)
        })
    }
    companion object {
        fun load(file: Path): ContinuousConfiguration = continuousGuard {
            val path = file.toAbsolutePath().normalize()
            val p = readLocalSettings(path)
            val known = setOf("schema", "stateRoot", "installationId", "missionRoot", "archiveConfig",
                "localPersistentConfirmed", "classification", "classificationReason", "breedVersion",
                "maxRegistrations", "maxCaptures", "maxCapturesPerMission", "maxStoredBytes", "maxSnapshotBytes", "maxArchiveAttempts", "maxSpoolBytes")
            continuousRequire(p.stringPropertyNames().all { it in known } && p.getProperty("schema") == "1", ContinuousCode.CONFIGURATION)
            fun value(key: String) = requireNotNull(p.getProperty(key)?.takeIf(String::isNotBlank))
            fun child(key: String) = path.parent.resolve(value(key)).normalize()
            fun number(key: String, default: Long) = (p.getProperty(key) ?: default.toString()).toLong()
            fun count(key: String, default: Int, max: Int): Int = number(key, default.toLong()).also { require(it in 1..max) }.toInt()
            ContinuousConfiguration(child("stateRoot"), canonicalUuid(value("installationId")), child("missionRoot"),
                InventoryConfiguration.load(child("archiveConfig")), value("localPersistentConfirmed").toBooleanStrict(),
                Classification.valueOf(value("classification")), value("classificationReason"), p.getProperty("breedVersion", "unknown"),
                ContinuousLimits(count("maxRegistrations", 128, 128), count("maxCaptures", 4096, 4096),
                    count("maxCapturesPerMission", 1024, 1024), number("maxStoredBytes", 1_073_741_824),
                    number("maxSnapshotBytes", ArchiveFormat.OBJECT_BYTES), count("maxArchiveAttempts", 3, 5), number("maxSpoolBytes", 1_073_741_824)), path)
        }
    }
}
