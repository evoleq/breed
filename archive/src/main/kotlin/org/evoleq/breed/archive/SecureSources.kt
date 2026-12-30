package org.evoleq.breed.archive

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.file.*
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest

internal fun fixedFailure(error: Exception): InventoryFailure = when (error) {
    is InventoryFailure -> error
    is NoSuchFileException -> InventoryFailure(GapCode.MISSING)
    is AccessDeniedException -> InventoryFailure(GapCode.UNREADABLE)
    else -> InventoryFailure(GapCode.UNSAFE_PATH)
}

/** All ancestors are opened relative to held directory handles, including the authorized root. */
internal fun <T> secureDirectory(path: Path, action: (SecureDirectoryStream<Path>) -> T): T {
    val absolute = path.toAbsolutePath().normalize()
    try {
        Files.newDirectoryStream(absolute.root).use { root ->
            if (root !is SecureDirectoryStream<Path>) throw InventoryFailure(GapCode.SAFE_ACCESS_UNAVAILABLE)
            fun descend(dir: SecureDirectoryStream<Path>, index: Int): T {
                if (index == absolute.nameCount) return action(dir)
                val name = absolute.getName(index)
                val view = dir.getFileAttributeView(name, BasicFileAttributeView::class.java, NOFOLLOW_LINKS)
                val before = view.readAttributes()
                if (!before.isDirectory || before.isSymbolicLink || before.isOther)
                    throw InventoryFailure(GapCode.UNSAFE_PATH)
                val key = before.fileKey() ?: throw InventoryFailure(GapCode.SAFE_ACCESS_UNAVAILABLE)
                val result = dir.newDirectoryStream(name, NOFOLLOW_LINKS).use { child ->
                    val opened = child.getFileAttributeView(BasicFileAttributeView::class.java).readAttributes()
                    if (opened.fileKey() != key) throw InventoryFailure(GapCode.CHANGED)
                    descend(child, index + 1)
                }
                if (view.readAttributes().fileKey() != key) throw InventoryFailure(GapCode.CHANGED)
                return result
            }
            return descend(root, 0)
        }
    } catch (error: Exception) {
        // A composed local effect already carries a fixed, non-sensitive domain code.
        if (error is RescueFailure) throw error
        throw fixedFailure(error)
    }
}

internal fun regularAttributes(dir: SecureDirectoryStream<Path>, name: Path): BasicFileAttributes {
    val attrs = dir.getFileAttributeView(name, BasicFileAttributeView::class.java, NOFOLLOW_LINKS).readAttributes()
    if (!attrs.isRegularFile || attrs.isSymbolicLink || attrs.isOther)
        throw InventoryFailure(GapCode.NOT_REGULAR)
    if (attrs.fileKey() == null) throw InventoryFailure(GapCode.SAFE_ACCESS_UNAVAILABLE)
    return attrs
}

internal fun sameFile(a: BasicFileAttributes, b: BasicFileAttributes): Boolean =
    a.fileKey() == b.fileKey() && a.size() == b.size() && a.lastModifiedTime() == b.lastModifiedTime()

internal data class ReadFile(val observation: FileObservation, val prefix: ByteArray)

/** Bounded hashing; prefix is retained only for properties/header parsing, never for a raw report. */
internal fun readRegular(
    path: Path, maxBytes: Long, retain: Int,
    charge: (Int) -> Unit = {}, beforeOpen: (Path) -> Unit = {},
    consume: (ByteArray, Int) -> Unit = { _, _ -> }
): ReadFile = secureDirectory(path.parent) { dir ->
    val name = path.fileName
    val before = regularAttributes(dir, name)
    if (before.size() > maxBytes) throw InventoryFailure(GapCode.BYTE_LIMIT)
    beforeOpen(path)
    val digest = MessageDigest.getInstance("SHA-256")
    val prefix = ByteArrayOutputStream()
    var count = 0L
    dir.newByteChannel(name, setOf(StandardOpenOption.READ, NOFOLLOW_LINKS)).use { channel ->
        val buffer = ByteBuffer.allocate(8192)
        while (true) {
            buffer.clear()
            // Read at most one byte past the budget to detect growth.
            buffer.limit(minOf(buffer.capacity().toLong(), maxBytes - count + 1).toInt())
            val n = channel.read(buffer)
            if (n < 0) break
            charge(n)
            count += n
            if (count > maxBytes) throw InventoryFailure(GapCode.BYTE_LIMIT)
            val bytes = buffer.array()
            digest.update(bytes, 0, n)
            consume(bytes, n)
            prefix.write(bytes, 0, minOf(n, retain - prefix.size()))
        }
        if (channel.size() != count) throw InventoryFailure(GapCode.CHANGED)
    }
    val after = regularAttributes(dir, name)
    if (!sameFile(before, after) || count != before.size()) throw InventoryFailure(GapCode.CHANGED)
    ReadFile(FileObservation(path, count, digest.digest().joinToString("") { "%02x".format(it) }), prefix.toByteArray())
}

/** Explicit local configuration read, not mission discovery and never a source write. */
fun readLocalSettings(path: Path): java.util.Properties {
    val normalized = path.toAbsolutePath().normalize()
    val file = readRegular(normalized, 65_536, 65_536)
    return try { java.util.Properties().apply { file.prefix.inputStream().reader(Charsets.UTF_8).use(::load) } }
    catch (_: Exception) { throw InventoryFailure(GapCode.INVALID_CONFIGURATION) }
}
