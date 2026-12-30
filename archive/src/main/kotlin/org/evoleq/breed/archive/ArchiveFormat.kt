package org.evoleq.breed.archive

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Properties

/** Shared producer/consumer v1 format budgets; readiness must never exceed the supported restore profile. */
internal object ArchiveFormat {
    const val FILES = 128
    const val GAPS = 128
    const val OBJECT_BYTES = 16_777_216L
    const val SELECTED_BYTES = 33_554_432L
    const val CIPHER_BYTES = 67_108_864L
    const val MANIFEST_BYTES = 1_048_576
    const val ZIP_BYTES = 41_943_040L
    const val METADATA_CHARS = 8192
    const val MANIFEST_FIELDS = 1000
    const val ZIP_ENTRIES = FILES + 1
    const val INFLATED_BYTES = SELECTED_BYTES + MANIFEST_BYTES

    fun manifestBytes(properties: Properties): ByteArray {
        if (properties.size > MANIFEST_FIELDS || properties.stringPropertyNames().any {
            properties.getProperty(it).length > METADATA_CHARS
        }) throw RescueFailure(RescueCode.BYTE_LIMIT)
        val bytes = ByteArrayOutputStream()
        properties.store(BoundedArchiveOutput(bytes, MANIFEST_BYTES.toLong()), "Breed Archive manifest v1")
        return bytes.toByteArray()
    }
}

internal class BoundedArchiveOutput(private val target: OutputStream, private val limit: Long) : OutputStream() {
    private var bytes = 0L
    override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)
    override fun write(data: ByteArray, offset: Int, length: Int) {
        if (length.toLong() > limit - bytes) throw RescueFailure(RescueCode.BYTE_LIMIT)
        target.write(data, offset, length)
        bytes += length
    }
    override fun flush() = target.flush()
    override fun close() = target.close()
}
