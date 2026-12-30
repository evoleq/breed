package org.evoleq.breed.archive

import java.nio.file.Path
import java.util.Properties

data class RescueLimits(val maxFiles: Int = ArchiveFormat.FILES, val maxFileBytes: Long = ArchiveFormat.OBJECT_BYTES,
    val maxTotalBytes: Long = ArchiveFormat.SELECTED_BYTES, val maxCiphertextBytes: Long = ArchiveFormat.CIPHER_BYTES) {
    init {
        require(maxFiles in 1..ArchiveFormat.FILES && maxFileBytes in 1..ArchiveFormat.OBJECT_BYTES && maxTotalBytes in 1..ArchiveFormat.SELECTED_BYTES)
        require(maxCiphertextBytes in 1024..ArchiveFormat.CIPHER_BYTES)
    }
}

data class AgeConfiguration(val executable: Path, val version: String, val executableSha256: String,
    val recipients: Path, val recipientsSha256: String, val timeoutSeconds: Long = 60) {
    init {
        require(executable.isAbsolute && recipients.isAbsolute && version == "v1.4.0")
        require(hashValue(executableSha256) && hashValue(recipientsSha256) && timeoutSeconds in 1..120)
    }
}

data class RescueConfiguration(val spool: Path, val spoolId: String, val localPersistentConfirmed: Boolean,
    val age: AgeConfiguration, val limits: RescueLimits = RescueLimits()) {
    init { require(spool.isAbsolute); java.util.UUID.fromString(spoolId) }
    companion object {
        internal val keys = setOf("spool.path", "spool.id", "spool.localPersistentConfirmed", "age.path",
            "age.version", "age.sha256", "age.recipients", "age.recipients.sha256", "age.timeoutSeconds",
            "rescue.maxFiles", "rescue.maxFileBytes", "rescue.maxTotalBytes", "rescue.maxCiphertextBytes")
        internal fun from(p: Properties, base: Path): RescueConfiguration? {
            if (p.stringPropertyNames().none { it in keys }) return null
            fun value(key: String) = requireNotNull(p.getProperty(key)?.takeIf(String::isNotBlank))
            fun number(key: String, default: Long) = p.getProperty(key)?.toLong() ?: default
            val count = number("rescue.maxFiles", ArchiveFormat.FILES.toLong()).also { require(it in 1..ArchiveFormat.FILES) }
            return RescueConfiguration(base.resolve(value("spool.path")).normalize(), value("spool.id"),
                value("spool.localPersistentConfirmed").toBooleanStrict(),
                AgeConfiguration(base.resolve(value("age.path")).normalize(), value("age.version"), value("age.sha256"),
                    base.resolve(value("age.recipients")).normalize(), value("age.recipients.sha256"), number("age.timeoutSeconds", 60)),
                RescueLimits(count.toInt(), number("rescue.maxFileBytes", ArchiveFormat.OBJECT_BYTES),
                    number("rescue.maxTotalBytes", ArchiveFormat.SELECTED_BYTES), number("rescue.maxCiphertextBytes", ArchiveFormat.CIPHER_BYTES)))
        }
    }
}
