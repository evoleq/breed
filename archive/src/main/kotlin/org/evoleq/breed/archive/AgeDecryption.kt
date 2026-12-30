package org.evoleq.breed.archive

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.PosixFileAttributeView

internal interface Decryption { fun authenticatedZip(config: RestoreConfiguration, receipt: SpoolReceipt): ByteArray }

/** No output bytes become an extraction input until the complete authenticated age process succeeds. */
internal class AgeDecryption : Decryption {
    override fun authenticatedZip(config: RestoreConfiguration, receipt: SpoolReceipt): ByteArray {
        try {
            secureDirectory(config.identity.parent) { dir ->
                regularAttributes(dir, config.identity.fileName)
                val view = dir.getFileAttributeView(config.identity.fileName, PosixFileAttributeView::class.java, NOFOLLOW_LINKS)
                    ?: throw TransferFailure(TransferCode.UNSAFE_PATH)
                val attrs = view.readAttributes()
                val owner = config.identity.fileSystem.userPrincipalLookupService.lookupPrincipalByName(System.getProperty("user.name"))
                transferRequire(attrs.owner() == owner && attrs.permissions().none {
                    it.name.startsWith("GROUP_") || it.name.startsWith("OTHERS_")
                }, TransferCode.UNSAFE_PATH)
            }
            val identity = readRegular(config.identity, 65_536, 65_536)
            transferRequire(identity.observation.sha256 == config.identitySha256, TransferCode.DECRYPTION_FAILED)
            val keys = identity.prefix.toString(Charsets.UTF_8).lineSequence().map(String::trim)
                .filter { it.isNotEmpty() && !it.startsWith('#') }.toList()
            val native = Regex("AGE-SECRET-KEY-PQ-1[023456789ACDEFGHJKLMNPQRSTUVWXYZ]{58}")
            transferRequire(keys.size in 1..16 && keys.all { native.matches(it) }, TransferCode.DECRYPTION_FAILED)
            val tool = PinnedAgeTool(config.executable, config.toolVersion, config.executableSha256, config.timeoutSeconds)
            tool.verifyVersion()
            tool.verifyExecutable()
            val output = ByteArrayOutputStream()
            readChannel(config.archive.resolve("${receipt.packageId}.zip.age"), receipt.bytes) { source ->
                tool.process(listOf("--decrypt", "--identity", config.identity.toString()), { stdin: OutputStream ->
                    val buffer = ByteBuffer.allocate(8192)
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    var count = 0L
                    while (true) {
                        buffer.clear()
                        val n = source.read(buffer)
                        if (n < 0) break
                        count += n
                        transferRequire(count <= receipt.bytes, TransferCode.BUDGET)
                        digest.update(buffer.array(), 0, n)
                        stdin.write(buffer.array(), 0, n)
                    }
                    transferRequire(count == receipt.bytes && digest.digest().hex() == receipt.sha256, TransferCode.INTEGRITY_FAILURE)
                }, output, ArchiveFormat.ZIP_BYTES)
            }
            // The identity path/tool and ancestors are owner-controlled; no plugin or passphrase mode.
            return output.toByteArray()
        } catch (error: Exception) {
            if (error is InterruptedException) Thread.currentThread().interrupt()
            throw if (error is TransferFailure) error else TransferFailure(TransferCode.DECRYPTION_FAILED)
        }
    }
}
