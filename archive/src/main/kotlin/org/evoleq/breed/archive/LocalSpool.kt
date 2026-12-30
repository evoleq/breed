package org.evoleq.breed.archive

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.file.*
import java.security.MessageDigest
import java.util.UUID

/** Only opaque identities and ciphertext observations may escape the encrypted package. */
data class SpoolReceipt(val packageId: UUID, val captureId: UUID, val bytes: Long, val sha256: String) {
    fun encode(): ByteArray = ("breed-archive-ready-1\npackageId=$packageId\ncaptureId=$captureId\n" +
        "bytes=$bytes\nsha256=$sha256\nEND\n").toByteArray(Charsets.US_ASCII)
}

internal class LocalSpool(private val config: RescueConfiguration, private val synthetic: Boolean = false) {
    fun validate() {
        if (!config.localPersistentConfirmed) throw RescueFailure(RescueCode.UNSAFE_SPOOL)
        val spool = config.spool
        privateLocalDirectory(spool) { }
        // A marker cannot prove this claim. Owner must confirm a persistent local filesystem.
        if (!synthetic) {
            val temporary = Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize()
            if (spool.startsWith(temporary) || spool.startsWith(Path.of("/var/tmp")))
                throw RescueFailure(RescueCode.UNSAFE_SPOOL)
            val type = Files.getFileStore(spool).type().lowercase()
            if (listOf("nfs", "cifs", "smb", "tmpfs", "ramfs", "fuse").any { it in type })
                throw RescueFailure(RescueCode.UNSAFE_SPOOL)
        }
        val marker = readRegular(spool.resolve(".breed-spool-id"), 128, 128)
        if (marker.prefix.toString(Charsets.UTF_8).trim() != config.spoolId) throw RescueFailure(RescueCode.UNSAFE_SPOOL)
    }

    fun save(captureId: UUID, encrypt: (UUID, OutputStream) -> Unit, beforeReady: () -> Unit): SpoolReceipt {
        validate()
        return privateLocalDirectory(config.spool) { dir ->
            val packageId = UUID.randomUUID()
            val filename = config.spool.fileSystem.getPath("$packageId.zip.age")
            val written = createPrivateFile(dir, filename).use { channel ->
                val digest = MessageDigest.getInstance("SHA-256")
                var count = 0L
                val out = object : OutputStream() {
                    override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)
                    override fun write(bytes: ByteArray, offset: Int, length: Int) {
                        if (length.toLong() > config.limits.maxCiphertextBytes - count) throw RescueFailure(RescueCode.BYTE_LIMIT)
                        val buffer = ByteBuffer.wrap(bytes, offset, length)
                        while (buffer.hasRemaining()) channel.write(buffer)
                        digest.update(bytes, offset, length)
                        count += length
                    }
                }
                encrypt(packageId, out)
                out.flush()
                channel.force(true)
                count to digest.digest().hex()
            }
            val (count, expected) = written
            beforeReady()
            validate()
            // Reopen after closing, and reread the entire ciphertext before readiness.
            val observed = readRegular(config.spool.resolve(filename), config.limits.maxCiphertextBytes, 0).observation
            if (observed.sha256 != expected || observed.bytes != count || count == 0L)
                throw RescueFailure(RescueCode.SPOOL_FAILURE)
            val receipt = SpoolReceipt(packageId, captureId, count, expected)
            val pending = config.spool.resolve("$packageId.receipt-pending")
            createPrivateFile(dir, pending.fileName).use { marker ->
                val bytes = ByteBuffer.wrap(receipt.encode())
                while (bytes.hasRemaining()) marker.write(bytes)
                marker.force(true)
            }
            // Same-filesystem hard-link publication is create-only. Never use replace-capable ATOMIC_MOVE.
            // Spool and ancestors are owner-controlled; retain the synced pending receipt, no auto-deletion.
            Files.createLink(config.spool.resolve("$packageId.ready"), pending)
            receipt
        }
    }
}
