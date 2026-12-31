package org.evoleq.breed.versions

import java.io.*
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.PosixFilePermissions

/** Managed records are local/private observations. They never authorize a provider by themselves. */
enum class ManagedCode { UNSUPPORTED, INVALID, UNSAFE, CONFLICT, BUSY, CAPACITY, RECOVERY_REQUIRED, STALE, DENIED }
class ManagedFailure(val code: ManagedCode) : IllegalStateException("Managed mission: ${code.name}")
fun managedRequire(value: Boolean, code: ManagedCode = ManagedCode.RECOVERY_REQUIRED) { if (!value) throw ManagedFailure(code) }
fun managedHash(bytes: ByteArray): String = digest(bytes)
const val MANAGED_OBJECT_BYTES = 16_777_216
const val MANAGED_RECORD_BYTES = 65_536
const val MANAGED_JOURNAL_BYTES = 1_048_576
const val MANAGED_PROFILE_BYTES = 524_288

/** Reuses P1's retained no-follow directory traversal. No host discovery or recursive inventory. */
object ManagedFiles {
    fun magic(bytes: ByteArray): String = try { DataInputStream(bytes.inputStream()).readUTF() }
        catch (_: Exception) { throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED) }
    /** Caller holds the stable admission/producer/journal exclusions. No unlocked replace-as-CAS. */
    internal fun compareReplace(path: Path, expected: String, bytes: ByteArray, stageName: String, scratch: Path = path.parent) {
        managedRequire(managedHash(read(path)) == expected, ManagedCode.STALE)
        for (slot in 0 until 8) {
            val pending = scratch.resolve("$stageName.pending-$slot")
            if (exists(pending)) { if (!read(pending).contentEquals(bytes)) continue } else write(pending, bytes)
            managedRequire(read(pending).contentEquals(bytes) && managedHash(read(path)) == expected, ManagedCode.STALE)
            replace(pending, path)
            managedRequire(read(path).contentEquals(bytes)); return
        }
        throw ManagedFailure(ManagedCode.CAPACITY)
    }
    fun host() = LocalReleaseFiles.requireHost()
    fun exists(path: Path): Boolean = LocalReleaseFiles.exists(path)
    fun directory(path: Path) = LocalReleaseFiles.privateDirectory(path)
    fun mkdir(path: Path) {
        if (!exists(path)) LocalReleaseFiles.createDirectory(path)
        directory(path)
    }
    fun names(path: Path, limit: Int): List<String> = LocalReleaseFiles.directory(path) { dir ->
        val result = mutableListOf<String>()
        for (p in dir) { managedRequire(result.size < limit, ManagedCode.CAPACITY); result += p.fileName.toString() }
        result
    }
    fun size(path: Path): Long = LocalReleaseFiles.regularMetadata(path).size()
    fun key(path: Path): Any = LocalReleaseFiles.regularMetadata(path).fileKey()
    /** Linux durable lock identity; metadata access never opens/closes the locked inode. */
    fun lockIdentity(path: Path): String {
        managedRequire(LocalReleaseFiles.permissions(path) == PosixFilePermissions.fromString("rw-------"), ManagedCode.UNSAFE)
        val before = LocalReleaseFiles.regularMetadata(path)
        val unix = Files.readAttributes(path, "unix:dev,ino", LinkOption.NOFOLLOW_LINKS)
        managedRequire(LocalReleaseFiles.regularMetadata(path).fileKey() == before.fileKey())
        return "${(unix.getValue("dev") as Number).toLong()}:${(unix.getValue("ino") as Number).toLong()}"
    }
    fun read(path: Path, max: Int = MANAGED_RECORD_BYTES): ByteArray {
        managedRequire(LocalReleaseFiles.permissions(path) == PosixFilePermissions.fromString("rw-------"), ManagedCode.UNSAFE)
        return LocalReleaseFiles.bytes(path, max)
    }
    /** Explicit external instruction/tool input. Bounded/no-follow/single-link, never used for owned control records. */
    fun source(path: Path, max: Int): ByteArray = LocalReleaseFiles.bytes(path, max)
    fun write(path: Path, bytes: ByteArray) {
        managedRequire(bytes.size <= MANAGED_OBJECT_BYTES, ManagedCode.CAPACITY)
        LocalReleaseFiles.write(path, bytes)
    }
    /** Caller owns this private data-file namespace. Never use on a held lock inode. */
    fun forceRecord(path: Path, max: Int = MANAGED_RECORD_BYTES) {
        managedRequire(max in 1..MANAGED_RECORD_BYTES, ManagedCode.CAPACITY)
        managedRequire(LocalReleaseFiles.permissions(path) == PosixFilePermissions.fromString("rw-------"), ManagedCode.UNSAFE)
        val before = LocalReleaseFiles.regularMetadata(path)
        managedRequire(before.size() in 1..max.toLong(), ManagedCode.CAPACITY)
        LocalReleaseFiles.directory(path.parent) { dir ->
            managedRequire(LocalReleaseFiles.attrs(dir, path.fileName).fileKey() == before.fileKey(), ManagedCode.STALE)
            (dir.newByteChannel(path.fileName, setOf(StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) as FileChannel).use {
                managedRequire(it.size() == before.size(), ManagedCode.STALE)
                it.force(true)
            }
        }
        val after = LocalReleaseFiles.regularMetadata(path)
        managedRequire(after.fileKey() == before.fileKey() && after.size() == before.size() &&
            after.lastModifiedTime() == before.lastModifiedTime(), ManagedCode.STALE)
        read(path, max) // Full bounded readback, not a prefix or force receipt inferred from existence.
    }
    /** Stable private lockfile is created once and never replaced/deleted. */
    fun lockFile(path: Path): FileChannel = LocalReleaseFiles.directory(path.parent) { dir ->
        try { LocalReleaseFiles.createFile(dir, path.fileName) } catch (_: FileAlreadyExistsException) {
            LocalReleaseFiles.regularMetadata(path)
            managedRequire(LocalReleaseFiles.permissions(path) == PosixFilePermissions.fromString("rw-------"), ManagedCode.UNSAFE)
            dir.newByteChannel(path.fileName, setOf(StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) as FileChannel
        }
    }
    /** Caller owns private namespace exclusion; SDS.move itself may replace. */
    fun moveAbsent(source: Path, target: Path) {
        managedRequire(!exists(target), ManagedCode.CONFLICT)
        LocalReleaseFiles.directory(source.parent) { from -> LocalReleaseFiles.directory(target.parent) { to ->
            from.move(source.fileName, to, target.fileName)
        } }
    }
    fun replace(source: Path, target: Path) {
        LocalReleaseFiles.directory(source.parent) { from -> LocalReleaseFiles.directory(target.parent) { to ->
            from.move(source.fileName, to, target.fileName)
        } }
    }
    /** Bounded scratch slots retain failed writes; only a complete synced file may acquire its canonical name. */
    fun publish(path: Path, bytes: ByteArray, max: Int = MANAGED_RECORD_BYTES, scratch: Path = path.parent) {
        managedRequire(bytes.size <= max && max <= MANAGED_OBJECT_BYTES, ManagedCode.CAPACITY)
        if (exists(path)) { managedRequire(read(path, max).contentEquals(bytes)); return }
        for (slot in 0 until 8) {
            val pending = scratch.resolve("${path.fileName}.pending-$slot")
            if (exists(pending)) {
                val known = read(pending, max)
                if (!known.contentEquals(bytes)) continue
            } else write(pending, bytes)
            managedRequire(read(pending, max).contentEquals(bytes))
            // No aliases survive promotion, preserving P1 single-link readers. Stable owner lock + absence check.
            moveAbsent(pending, path)
            managedRequire(read(path, max).contentEquals(bytes))
            return
        }
        throw ManagedFailure(ManagedCode.CAPACITY)
    }
    fun encode(magic: String, max: Int = MANAGED_RECORD_BYTES, body: (DataOutputStream) -> Unit): ByteArray {
        val buffer = object : ByteArrayOutputStream() {
            override fun write(b: Int) { managedRequire(count < max, ManagedCode.CAPACITY); super.write(b) }
            override fun write(b: ByteArray, off: Int, len: Int) {
                managedRequire(len <= max - count, ManagedCode.CAPACITY); super.write(b, off, len)
            }
        }
        DataOutputStream(buffer).use { it.writeUTF(magic); body(it) }
        return buffer.toByteArray()
    }
    fun <T> decode(bytes: ByteArray, magic: String, max: Int = MANAGED_RECORD_BYTES, body: (DataInputStream) -> T): T {
        managedRequire(bytes.size <= max, ManagedCode.CAPACITY)
        return try { DataInputStream(bytes.inputStream()).use {
            managedRequire(it.readUTF() == magic); val value = body(it); managedRequire(it.read() == -1); value
        } } catch (e: ManagedFailure) { throw e } catch (_: Exception) { throw ManagedFailure(ManagedCode.RECOVERY_REQUIRED) }
    }
    fun localRoot(path: Path, confirmed: Boolean) {
        host(); managedRequire(confirmed, ManagedCode.UNSAFE); directory(path)
        val type = Files.getFileStore(path).type().lowercase(java.util.Locale.ROOT)
        managedRequire(listOf("nfs", "cifs", "smb", "fuse", "tmpfs", "ramfs").none { it in type }, ManagedCode.UNSUPPORTED)
    }
}

/** One OS descriptor per live inode in this JVM, including concurrent shared admission users. */
object ManagedLocks {
    private data class Entry(val channel: FileChannel, val lock: FileLock, val shared: Boolean, val identity: String, var refs: Int)
    private val entries = mutableMapOf<Path, Entry>()
    fun acquire(path: Path, shared: Boolean = false): AutoCloseable = synchronized(entries) {
        val old = entries[path]
        if (old != null) {
            managedRequire(ManagedFiles.lockIdentity(path) == old.identity, ManagedCode.STALE)
            managedRequire(shared && old.shared, ManagedCode.BUSY)
            old.refs++
        } else {
            val channel = ManagedFiles.lockFile(path)
            try {
                val lock = try { channel.tryLock(0, Long.MAX_VALUE, shared) } catch (_: OverlappingFileLockException) { null }
                managedRequire(lock != null, ManagedCode.BUSY)
                managedRequire(lock!!.isShared == shared, ManagedCode.UNSUPPORTED)
                entries[path] = Entry(channel, lock, shared, ManagedFiles.lockIdentity(path), 1)
            } catch (e: Throwable) { channel.close(); throw e }
        }
        var open = true
        AutoCloseable { synchronized(entries) {
            if (open) { open = false; val e = entries.getValue(path)
                if (--e.refs == 0) { entries.remove(path); e.lock.release(); e.channel.close() }
            }
        } }
    }
    fun <T> exclusive(path: Path, action: () -> T): T = acquire(path).use { action() }
    fun <T> file(path: Path, action: (FileChannel) -> T): T = acquire(path).use {
        val channel = synchronized(entries) { entries.getValue(path).channel }
        action(channel)
    }
}

internal fun DataInputStream.boundedBytes(max: Int): ByteArray {
    val n = readInt(); managedRequire(n in 1..max && n <= available())
    return ByteArray(n).also(::readFully)
}
internal fun DataOutputStream.bytes(value: ByteArray) { writeInt(value.size); write(value) }
