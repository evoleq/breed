package org.evoleq.breed.archive

import java.nio.file.Path
import java.util.UUID

enum class ArchiveKind(val marker: String) { SPOOL(".breed-spool-id"), DESTINATION(".breed-archive-id") }
data class RestoreConfiguration(val archive: Path, val kind: ArchiveKind, val archiveId: UUID,
    val output: Path, val layout: String, val executable: Path, val toolVersion: String,
    val executableSha256: String, val identity: Path, val identitySha256: String,
    val timeoutSeconds: Long = 60, val source: Path? = null) {
    init {
        require(listOf(archive, output, executable, identity).all { it.isAbsolute && it == it.normalize() })
        require(layout == "indexed-v1" && toolVersion == "v1.4.0")
        require(hashValue(executableSha256) && hashValue(identitySha256) && timeoutSeconds in 1..120)
    }
    companion object {
        fun load(file: Path): RestoreConfiguration = try {
            val source = file.toAbsolutePath().normalize()
            val p = readLocalSettings(source)
            val known = setOf("schema", "archive.path", "archive.kind", "archive.id", "output.path", "output.layout",
                "age.path", "age.version", "age.sha256", "identity.path", "identity.sha256", "age.timeoutSeconds")
            require(p.stringPropertyNames().all { it in known } && p.getProperty("schema") == "1")
            fun value(key: String) = requireNotNull(p.getProperty(key)?.takeIf(String::isNotBlank))
            fun path(key: String) = source.parent.resolve(value(key)).normalize()
            RestoreConfiguration(path("archive.path"), ArchiveKind.valueOf(value("archive.kind")), canonicalUuid(value("archive.id")),
                path("output.path"), value("output.layout"), path("age.path"), value("age.version"), value("age.sha256"),
                path("identity.path"), value("identity.sha256"), (p.getProperty("age.timeoutSeconds") ?: "60").toLong(), source)
        } catch (_: Exception) { throw TransferFailure(TransferCode.INVALID_CONFIGURATION) }
    }
}
