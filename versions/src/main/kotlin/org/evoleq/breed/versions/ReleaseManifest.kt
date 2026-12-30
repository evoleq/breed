package org.evoleq.breed.versions

import java.security.MessageDigest
import java.util.Locale

enum class ReleaseCode { INVALID_INPUT, UNSUPPORTED, UNSAFE_PATH, CHANGED, BUDGET, CONFLICT, BUSY, INTEGRITY, PUBLICATION_UNCERTAIN, INTERRUPTED, IO }
class ReleaseFailure(val code: ReleaseCode) : IllegalStateException("Release: ${code.name}")
internal fun demand(condition: Boolean, code: ReleaseCode) { if (!condition) throw ReleaseFailure(code) }
internal fun <T> guarded(action: () -> T): T = try { action() } catch (e: Exception) {
    if (e is InterruptedException) Thread.currentThread().interrupt()
    throw if (e is ReleaseFailure) e else ReleaseFailure(ReleaseCode.IO)
}
internal fun interrupted() { demand(!Thread.currentThread().isInterrupted, ReleaseCode.INTERRUPTED) }
internal fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).hex()
internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
internal fun isHash(value: String) = value.matches(Regex("[0-9a-f]{64}"))

/** Hard format ceilings; a caller may lower them, never turn a local import into an unbounded copy. */
data class ReleaseLimits(val files: Int = 4096, val fileBytes: Long = 268_435_456,
    val totalBytes: Long = 1_073_741_824, val storedBytes: Long = 4_294_967_296, val rootEntries: Int = 256) {
    init { require(files in 1..4096 && fileBytes in 1..268_435_456 && totalBytes in 1..1_073_741_824 &&
        storedBytes in 1..17_179_869_184 && rootEntries in 1..1024) }
}

enum class ReleaseOs { LINUX, WINDOWS }
enum class ReleaseArch { AMD64, ARM64 }
/** Capabilities are producer declarations, NOT tested journal compatibility or managed-admission grants. */
data class ReleaseMetadata(val sourceCommit: String, val label: String, val os: ReleaseOs, val arch: ReleaseArch) {
    init {
        require(sourceCommit.matches(Regex("[0-9a-f]{40}|[0-9a-f]{64}")))
        require(label.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")))
    }
}
data class ReleaseFile(val path: String, val bytes: Long, val sha256: String, val executable: Boolean)

internal const val MANIFEST = ".breed-release-manifest"
internal const val READY = ".breed-release-ready"
internal const val MANIFEST_LIMIT = 2_097_152
internal val pilotComponents = setOf("core", "workflow", "runner", "reply", "codex", "claude", "copilot", "pilot", "archive", "archive-runner")

/** Deliberately portable namespace for Gradle bin/lib output; no filesystem-specific aliases. */
internal fun portablePath(path: String) {
    demand(path.length in 1..240 && path.split('/').size <= 8, ReleaseCode.UNSAFE_PATH)
    val reserved = Regex("(?i)CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]")
    for (part in path.split('/')) {
        demand(part.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,119}")) && !part.endsWith('.') &&
            !reserved.matches(part.substringBefore('.')), ReleaseCode.UNSAFE_PATH)
    }
}
internal fun payloadPath(path: String): Boolean = path in setOf("bin/pilot", "bin/pilot.bat") ||
    (path.startsWith("lib/") && path.count { it == '/' } == 1 && path.endsWith(".jar"))

/** Canonical ASCII, exact parser, no self-hash field. ID is SHA-256 of these entire manifest bytes. */
enum class ReleaseProfile { LEGACY, MANAGED_LOCAL, MANAGED_SWITCH }

class ReleaseManifest(val metadata: ReleaseMetadata, providedFiles: List<ReleaseFile>,
    val profile: ReleaseProfile = ReleaseProfile.LEGACY) {
    val files: List<ReleaseFile> = java.util.Collections.unmodifiableList(providedFiles.toList())
    init {
        demand(files.size in 1..4096, ReleaseCode.BUDGET)
        files.forEach {
            portablePath(it.path)
            demand(payloadPath(it.path) && it.bytes in 0..268_435_456 && isHash(it.sha256), ReleaseCode.INVALID_INPUT)
            demand(it.executable == (it.path == "bin/pilot"), ReleaseCode.INVALID_INPUT)
        }
        val keys = files.map { it.path.lowercase(Locale.ROOT) }
        demand(keys.distinct().size == keys.size && files.sumOf { it.bytes } <= 1_073_741_824, ReleaseCode.INVALID_INPUT)
        demand(files.any { it.path == "bin/pilot" } && files.any { it.path == "bin/pilot.bat" }, ReleaseCode.INVALID_INPUT)
        // Manifest profile covers the known pilot project closure; all other Gradle runtime jars are hashed too.
        for (component in pilotComponents + if (profile != ReleaseProfile.LEGACY) setOf("versions") else emptySet()) demand(files.count {
            it.path.matches(Regex("lib/${Regex.escape(component)}-[0-9][A-Za-z0-9._-]*\\.jar"))
        } == 1, ReleaseCode.INVALID_INPUT)
    }
    fun encode(): ByteArray = buildString {
        append("breed-release-manifest-${profile.ordinal + 1}\n")
        append("producer=${if (profile == ReleaseProfile.LEGACY) "gradle-install-dist-pilot-v1" else if (profile == ReleaseProfile.MANAGED_LOCAL) "gradle-install-dist-pilot-managed-v1" else "gradle-install-dist-pilot-switch-v1"}\nsource=${metadata.sourceCommit}\nlabel=${metadata.label}\n")
        append("os=${metadata.os}\narch=${metadata.arch}\njava=21\n")
        if (profile == ReleaseProfile.LEGACY)
            append("admission=legacy-unmanaged\nreader=breed-mission-1,2,3,4,5,6,7,8\nwriter=breed-mission-8\n")
        else if (profile == ReleaseProfile.MANAGED_LOCAL) append("admission=managed-admission-v1,managed-envelope-v1,managed-capture-root-v1\nreader=breed-managed-journal-1\nwriter=breed-managed-journal-1\n")
        else append("admission=managed-admission-v2,managed-envelope-v2,managed-capture-root-v2,sterile-probe-v1,archive-history-v1\nreader=breed-managed-journal-1,2\nwriter=breed-managed-journal-1,2\n")
        append("entrypoints=bin/pilot,bin/pilot.bat\nfiles=${files.size}\n")
        files.sortedBy { it.path }.forEach { append("${it.path}\t${it.bytes}\t${it.sha256}\t${if(it.executable) 1 else 0}\n") }
        append("END\n")
    }.toByteArray(Charsets.US_ASCII).also { demand(it.size <= MANIFEST_LIMIT, ReleaseCode.BUDGET) }
    val id: String get() = digest(encode())
    companion object {
        fun parse(bytes: ByteArray): ReleaseManifest = guarded {
            demand(bytes.size <= MANIFEST_LIMIT && bytes.all { it.toInt() in 0..127 }, ReleaseCode.INVALID_INPUT)
            val lines = bytes.toString(Charsets.US_ASCII).split('\n')
            demand(lines.size >= 15 && lines[0] in setOf("breed-release-manifest-1", "breed-release-manifest-2", "breed-release-manifest-3"), ReleaseCode.INVALID_INPUT)
            fun at(index: Int, prefix: String): String {
                demand(lines[index].startsWith(prefix), ReleaseCode.INVALID_INPUT)
                return lines[index].removePrefix(prefix)
            }
            val metadata = ReleaseMetadata(at(2,"source="), at(3,"label="), ReleaseOs.valueOf(at(4,"os=")), ReleaseArch.valueOf(at(5,"arch=")))
            val count = at(11,"files=").toInt()
            demand(count in 1..4096 && lines.size == count + 14, ReleaseCode.INVALID_INPUT)
            val files = (12 until 12+count).map { index ->
                val fields = lines[index].split('\t'); demand(fields.size == 4, ReleaseCode.INVALID_INPUT)
                demand(fields[3] in setOf("0","1"), ReleaseCode.INVALID_INPUT)
                ReleaseFile(fields[0], fields[1].toLong(), fields[2], fields[3] == "1")
            }
            val result = ReleaseManifest(metadata, files, ReleaseProfile.entries[lines[0].last().digitToInt() - 1])
            demand(result.encode().contentEquals(bytes), ReleaseCode.INVALID_INPUT)
            result
        }
    }
}
