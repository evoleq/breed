package org.evoleq.breed.bridge

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.time.Clock
import java.time.Instant

/** The change is not acknowledged. The sender can repeat it. */
internal class StorageFailure(cause: IOException) : IOException("The mailbox could not be saved", cause)

/**
 * Owns the only copy of the mailbox. A change is on disk before it is visible or acknowledged.
 * An unreadable file stops the start, because continuing empty would silently lose handovers.
 */
internal class MailboxStore(directory: Path, private val clock: Clock) : AutoCloseable {
    private val file = directory.resolve("mailbox")
    private val pending = directory.resolve("mailbox.pending")
    private val lock = FileChannel.open(directory.resolve("lock"), CREATE, WRITE)
    private var mailbox: Mailbox

    init {
        try {
            checkNotNull(lock.tryLock()) { "Another server uses this mailbox" }
            mailbox = if (Files.exists(file)) decodeMailbox(Files.readAllBytes(file)) else Mailbox()
            removeExpired()
        } catch (failure: Exception) {
            lock.close()
            throw failure
        }
    }

    @Synchronized
    fun <T> read(query: (Mailbox, Instant) -> T): T = query(mailbox, clock.instant())

    @Synchronized
    fun change(step: (Mailbox, Instant) -> HandoverResult<Mailbox>): HandoverResult<Mailbox> {
        val result = step(mailbox, clock.instant())
        if (result is HandoverResult.Accepted && result.value != mailbox) {
            try { save(result.value) } catch (failure: IOException) { throw StorageFailure(failure) }
        }
        return result
    }

    /** Expired handovers are invisible anyway, so a full disk must not stop the server or its start. */
    fun removeExpired() {
        try {
            change { current, now -> HandoverResult.Accepted(current.without(expiredAt = now)) }
        } catch (_: StorageFailure) {
            System.err.println("Expired handovers could not be removed. Check the free disk space.")
        }
    }

    private fun save(next: Mailbox) {
        FileChannel.open(pending, CREATE, WRITE, TRUNCATE_EXISTING).use {
            val bytes = ByteBuffer.wrap(next.encode())
            while (bytes.hasRemaining()) it.write(bytes)
            it.force(true)
        }
        Files.move(pending, file, ATOMIC_MOVE, REPLACE_EXISTING)
        mailbox = next
        // The new file is in place. Without this the rename itself could be lost in a power failure.
        FileChannel.open(file.parent, READ).use { it.force(true) }
    }

    @Synchronized
    override fun close() = lock.close()
}

private const val formatVersion = 2

internal fun Mailbox.encode(): ByteArray = ByteArrayOutputStream().also { bytes ->
    DataOutputStream(bytes).run {
        writeInt(formatVersion)
        writeInt(handovers.size)
        for (handover in handovers) {
            writeUTF(handover.sender.value)
            writeUTF(handover.reference.value)
            writeBoolean(handover.superseded)
            writeDocument(handover.order.toDocument())
            writeBoolean(handover.report != null)
            handover.report?.let { writeDocument(it.toDocument()) }
        }
    }
}.toByteArray()

internal fun decodeMailbox(bytes: ByteArray): Mailbox = try {
    DataInputStream(ByteArrayInputStream(bytes)).run {
        require(readInt() == formatVersion)
        val handovers = List(readInt().also { require(it in 0..bytes.size) }) {
            val sender = ClientId(readUTF())
            val reference = Reference(readUTF())
            val superseded = readBoolean()
            val order = readOrder(readDocument())
            Handover(sender, reference, order, if (readBoolean()) readReport(readDocument()) else null, superseded)
        }
        require(read() == -1)
        Mailbox(handovers)
    }
} catch (failure: IllegalArgumentException) {
    throw IOException("The mailbox file is damaged", failure)
} catch (failure: IOException) {
    throw IOException("The mailbox file is damaged", failure)
}

private fun DataOutputStream.writeDocument(document: Document) =
    document.encode().let { writeInt(it.size); write(it) }

private fun DataInputStream.readDocument(): ByteArray {
    val size = readInt()
    require(size in 0..available())
    return readNBytes(size)
}
