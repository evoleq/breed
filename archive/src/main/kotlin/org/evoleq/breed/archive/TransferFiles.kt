package org.evoleq.breed.archive

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.*
import java.security.MessageDigest
import java.util.UUID

enum class TransferCode { INVALID_CONFIGURATION, OFFLINE, BUSY, CONFLICT, FOREIGN_RESERVATION,
    INTEGRITY_FAILURE, RECOVERY_REQUIRED, UNSAFE_PATH, INVALID_ARCHIVE, BUDGET, DECRYPTION_FAILED, INTERRUPTED }
class TransferFailure(val code: TransferCode) : Exception(code.name)
internal fun transferRequire(condition: Boolean, code: TransferCode) { if (!condition) throw TransferFailure(code) }
internal fun canonicalUuid(text: String): UUID = UUID.fromString(text).also { require(it.toString() == text) }

internal fun parseReceipt(bytes: ByteArray, expected: UUID): SpoolReceipt = try {
    val lines = bytes.toString(Charsets.US_ASCII).split('\n')
    require(lines.size == 7 && lines[0] == "breed-archive-ready-1" && lines[5] == "END" && lines[6].isEmpty())
    val receipt = SpoolReceipt(canonicalUuid(lines[1].removePrefix("packageId=")),
        canonicalUuid(lines[2].removePrefix("captureId=")), lines[3].removePrefix("bytes=").toLong(),
        lines[4].removePrefix("sha256="))
    require(receipt.packageId == expected && receipt.bytes in 1..ArchiveFormat.CIPHER_BYTES && hashValue(receipt.sha256))
    require(receipt.encode().contentEquals(bytes))
    receipt
} catch (_: Exception) { throw TransferFailure(TransferCode.INTEGRITY_FAILURE) }

internal fun readReceipt(directory: Path, id: UUID): SpoolReceipt = parseReceipt(
    readRegular(directory.resolve("$id.ready"), 1024, 1024).prefix, id)

/** Borrow a bounded regular source through retained directory handles; no pathname-based content open. */
internal fun <T> readChannel(path: Path, limit: Long, action: (FileChannel) -> T): T = secureDirectory(path.parent) { dir ->
    val before = regularAttributes(dir, path.fileName)
    transferRequire(before.size() <= limit, TransferCode.BUDGET)
    val result = dir.newByteChannel(path.fileName, setOf(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)).use { channel ->
        val file = channel as? FileChannel ?: throw TransferFailure(TransferCode.UNSAFE_PATH)
        transferRequire(file.size() == before.size(), TransferCode.INTEGRITY_FAILURE)
        action(file)
    }
    transferRequire(sameFile(before, regularAttributes(dir, path.fileName)), TransferCode.INTEGRITY_FAILURE)
    result
}

internal fun hashChannel(channel: FileChannel, limit: Long): Pair<Long, String> {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteBuffer.allocate(8192)
    var count = 0L
    while (true) {
        buffer.clear()
        val n = channel.read(buffer)
        if (n < 0) break
        count += n
        transferRequire(count <= limit, TransferCode.BUDGET)
        digest.update(buffer.array(), 0, n)
    }
    return count to digest.digest().hex()
}

internal fun verifyCipher(directory: Path, receipt: SpoolReceipt) {
    val observed = readRegular(directory.resolve("${receipt.packageId}.zip.age"), ArchiveFormat.CIPHER_BYTES, 0).observation
    transferRequire(observed.bytes == receipt.bytes && observed.sha256 == receipt.sha256, TransferCode.INTEGRITY_FAILURE)
}

internal fun writeBytes(dir: SecureDirectoryStream<Path>, filename: Path, bytes: ByteArray) {
    createPrivateFile(dir, filename).use { file ->
        val buffer = ByteBuffer.wrap(bytes)
        while (buffer.hasRemaining()) file.write(buffer)
        file.force(true)
    }
}

/** Synced pending file + create-only hardlink. Keep pending files, including after uncertain outcomes. */
internal fun publishBytes(directory: Path, name: String, bytes: ByteArray): Unit = privateLocalDirectory(directory) { dir ->
    val final = directory.resolve(name)
    if (existsRegular(final)) {
        transferRequire(readRegular(final, 4096, 4096).prefix.contentEquals(bytes), TransferCode.CONFLICT)
        return@privateLocalDirectory
    }
    val pending = directory.resolve("$name.${UUID.randomUUID()}.pending")
    writeBytes(dir, pending.fileName, bytes)
    try { Files.createLink(final, pending) } catch (_: FileAlreadyExistsException) {
        transferRequire(readRegular(final, 4096, 4096).prefix.contentEquals(bytes), TransferCode.CONFLICT)
    }
    Unit
}

internal fun existsRegular(path: Path): Boolean = try {
    secureDirectory(path.parent) { regularAttributes(it, path.fileName) }; true
} catch (error: InventoryFailure) { if (error.code == GapCode.MISSING) false else throw error }
