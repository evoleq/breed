package org.evoleq.breed.archive

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction

/** Strict classic-ZIP subset emitted by M1.2. JDK inflation remains responsible for payload CRC/deflate. */
internal fun validateZipEnvelope(bytes: ByteArray): Set<String> {
    fun requireZip(ok: Boolean) = transferRequire(ok, TransferCode.INVALID_ARCHIVE)
    fun bounds(offset: Int, length: Int) = requireZip(offset >= 0 && length >= 0 && offset.toLong() + length <= bytes.size)
    fun u16(offset: Int): Int { bounds(offset, 2); return ByteBuffer.wrap(bytes, offset, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 65535 }
    fun u32(offset: Int): Long { bounds(offset, 4); return ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL }
    requireZip(bytes.size.toLong() in 22..ArchiveFormat.ZIP_BYTES)
    val end = bytes.size - 22
    requireZip(u32(end) == 0x06054b50L && u16(end + 4) == 0 && u16(end + 6) == 0 && u16(end + 20) == 0)
    val count = u16(end + 10)
    requireZip(count in 2..ArchiveFormat.ZIP_ENTRIES && u16(end + 8) == count)
    val start = u32(end + 16)
    val size = u32(end + 12)
    requireZip(start + size == end.toLong() && start <= end)
    var cursor = start.toInt()
    var localEnd = 0L
    val names = linkedSetOf<String>()
    repeat(count) {
        bounds(cursor, 46)
        requireZip(u32(cursor) == 0x02014b50L)
        val needed = u16(cursor + 6)
        val flags = u16(cursor + 8)
        val method = u16(cursor + 10)
        val crc = u32(cursor + 16)
        val compressed = u32(cursor + 20)
        val expanded = u32(cursor + 24)
        val nameLength = u16(cursor + 28)
        val extra = u16(cursor + 30)
        val comment = u16(cursor + 32)
        val attributes = u32(cursor + 38)
        val offset = u32(cursor + 42)
        requireZip(needed in setOf(10, 20) && (flags and 0x0808) == flags && method in setOf(0, 8))
        requireZip(extra == 0 && comment == 0 && u16(cursor + 34) == 0 && nameLength in 1..128)
        val mode = ((attributes shr 16).toInt() and 0xf000)
        requireZip(mode in setOf(0, 0x8000) && (attributes and 0x10L) == 0L)
        bounds(cursor + 46, nameLength)
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        val name = try { decoder.decode(ByteBuffer.wrap(bytes, cursor + 46, nameLength)).toString() }
        catch (_: Exception) { throw TransferFailure(TransferCode.INVALID_ARCHIVE) }
        requireZip(name == "manifest.properties" || name.matches(Regex("objects/[0-9a-f]{64}")))
        requireZip(names.add(name))
        requireZip(expanded <= if (name == "manifest.properties") ArchiveFormat.MANIFEST_BYTES.toLong() else ArchiveFormat.OBJECT_BYTES)
        requireZip(compressed <= ArchiveFormat.ZIP_BYTES && offset == localEnd && offset + 30 <= start)
        val local = offset.toInt()
        requireZip(u32(local) == 0x04034b50L && u16(local + 4) == needed && u16(local + 6) == flags && u16(local + 8) == method)
        requireZip(u16(local + 26) == nameLength && u16(local + 28) == 0)
        bounds(local + 30, nameLength)
        requireZip(bytes.copyOfRange(local + 30, local + 30 + nameLength)
            .contentEquals(bytes.copyOfRange(cursor + 46, cursor + 46 + nameLength)))
        val payloadEnd = offset + 30 + nameLength + compressed
        localEnd = payloadEnd + if ((flags and 8) != 0) 16 else 0
        requireZip(localEnd <= start)
        if ((flags and 8) != 0) {
            val descriptor = payloadEnd.toInt()
            requireZip(u32(descriptor) == 0x08074b50L && u32(descriptor + 4) == crc &&
                u32(descriptor + 8) == compressed && u32(descriptor + 12) == expanded)
        } else requireZip(u32(local + 14) == crc && u32(local + 18) == compressed && u32(local + 22) == expanded)
        cursor += 46 + nameLength
    }
    requireZip(cursor == end && localEnd == start && "manifest.properties" in names)
    return names
}
