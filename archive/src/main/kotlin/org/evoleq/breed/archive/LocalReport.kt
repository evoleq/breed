package org.evoleq.breed.archive

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.*
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.time.Instant
import java.util.Properties

/** Local metadata only. Never includes raw properties, journal content, or exception messages. */
fun inventoryProperties(report: InventoryReport, request: InventoryRequest): Properties = Properties().apply {
    fun put(key: String, value: Any?) { setProperty(key, value?.toString() ?: "unknown") }
    put("schema", 1)
    put("operation", "inventory-dry-run")
    put("createdAt", Instant.now())
    put("consistentSnapshot", false)
    put("secretReview", "not-performed")
    put("journalValidation", "not-performed")
    put("breedVersion", "unknown")
    put("host", "not-collected")
    put("visitedEntries", report.visitedEntries)
    put("readBytes", report.readBytes)
    put("roots", request.roots.size)
    request.roots.forEachIndexed { i, root ->
        put("root.$i.path", root.path.toAbsolutePath().normalize())
        put("root.$i.priority", root.priority)
        put("root.$i.classification", root.classification)
        put("root.$i.reason", root.reason)
    }
    put("missions", report.missions.size)
    report.missions.forEachIndexed { i, mission ->
        put("mission.$i.source", mission.source)
        put("mission.$i.root", mission.root.path)
        put("mission.$i.project", mission.project)
        put("mission.$i.mission", mission.mission)
        put("mission.$i.runtime", mission.runtime)
        put("mission.$i.classification", mission.root.classification)
        put("mission.$i.classificationReason", mission.root.reason)
        put("mission.$i.activity", "unknown")
        put("mission.$i.revision", "unknown")
        put("mission.$i.journalHash", mission.journal?.sha256)
    }
    put("files", report.files.size)
    report.files.forEachIndexed { i, file ->
        put("file.$i.path", file.path)
        put("file.$i.bytes", file.bytes)
        put("file.$i.sha256", file.sha256)
        put("file.$i.formatHint", file.format)
    }
    put("gaps", report.gaps.size)
    report.gaps.forEachIndexed { i, gap -> put("gap.$i.path", gap.path); put("gap.$i.code", gap.code) }
    put("duplicateGroups", report.duplicateContents().size)
    report.duplicateContents().entries.forEachIndexed { i, (hash, copies) ->
        put("duplicate.$i.sha256", hash)
        put("duplicate.$i.sources", copies.size)
        copies.forEachIndexed { n, copy -> put("duplicate.$i.source.$n", copy.path) }
    }
}

/** Existing, owner-only report directory; never creates parents, changes sources, or overwrites. */
private fun <T> privateReportDirectory(
    directory: Path, request: InventoryRequest, action: (SecureDirectoryStream<Path>) -> T
): T {
    val target = directory.toAbsolutePath().normalize()
    if (request.roots.any {
        val source = it.path.toAbsolutePath().normalize()
        target.startsWith(source) || source.startsWith(target)
    }) throw InventoryFailure(GapCode.UNSAFE_PATH)
    return secureDirectory(target) { dir ->
        val view = dir.getFileAttributeView(PosixFileAttributeView::class.java)
            ?: throw InventoryFailure(GapCode.SAFE_ACCESS_UNAVAILABLE)
        val attrs = view.readAttributes()
        val owner = target.fileSystem.userPrincipalLookupService.lookupPrincipalByName(System.getProperty("user.name"))
        if (attrs.owner() != owner || attrs.permissions().any { it.name.startsWith("GROUP_") || it.name.startsWith("OTHERS_") })
            throw InventoryFailure(GapCode.UNSAFE_PATH)
        action(dir)
    }
}

/** Validate the output capability before any mission source is opened. */
fun validateLocalReport(directory: Path, request: InventoryRequest) {
    privateReportDirectory(directory, request) { dir ->
        for (name in listOf("inventory.properties", "inventory.complete")) {
            val view = dir.getFileAttributeView(directory.fileSystem.getPath(name),
                java.nio.file.attribute.BasicFileAttributeView::class.java, LinkOption.NOFOLLOW_LINKS)
            try { view.readAttributes(); throw InventoryFailure(GapCode.UNSAFE_PATH) }
            catch (_: NoSuchFileException) { /* Fresh report names only. */ }
        }
    }
}

fun writeLocalReport(directory: Path, report: InventoryReport, request: InventoryRequest) {
    privateReportDirectory(directory, request) { dir ->
        val bytes = ByteArrayOutputStream().also {
            inventoryProperties(report, request).store(it, "Private local inventory. Do not send to AI systems.")
        }.toByteArray()
        fun create(name: String, contents: ByteArray) {
            dir.newByteChannel(directory.fileSystem.getPath(name),
                setOf(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS),
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))).use { channel ->
                val buffer = ByteBuffer.wrap(contents)
                while (buffer.hasRemaining()) channel.write(buffer)
                (channel as? FileChannel)?.force(true)
                    ?: throw InventoryFailure(GapCode.SAFE_ACCESS_UNAVAILABLE)
            }
        }
        create("inventory.properties", bytes)
        val checksum = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        create("inventory.complete", "$checksum\n".toByteArray(Charsets.US_ASCII))
    }
}
