package org.evoleq.breed.runner

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.locks.ReentrantLock

data class CaptureToken(val id: String)

/**
 * Trusted LOCAL durability capability, called under the producer's existing writer lock.
 * No provider, network, encryption process, worker wait or mission decision belongs here.
 * The candidate is complete/synced and immutable for the duration of prepare.
 */
interface LocalFileCapture {
    fun recover(name: String, currentSha256: String?)
    fun prepare(name: String, beforeSha256: String?, candidate: Path, revision: Long? = null, phase: String? = null): CaptureToken
    fun committed(token: CaptureToken)
}

class CapturePreparationFailed : IllegalStateException("Local capture unavailable; mission publication was not attempted")
class CaptureConfirmationRequired : IllegalStateException("Publication completed; local capture confirmation requires recovery")
class CaptureRecoveryRequired : IllegalStateException("Local capture recovery is required before another write")

/** Hash only when the optional local capture capability is active. No decoding or authority changes. */
fun localBytesHash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
fun localFileHash(path: Path): String? = if (!Files.exists(path)) null else Files.newInputStream(path).use { input ->
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(8192)
    var count = 0L
    while (true) { val n = input.read(buffer); if (n < 0) break; count += n; check(count <= 16_777_216) { "Local capture source exceeds budget" }; digest.update(buffer, 0, n) }
    digest.digest().joinToString("") { "%02x".format(it) }
}

private val supplementalWriter = ReentrantLock()
/** Serialize supplemental handle ownership before opening any possibly locked inode in this JVM. */
fun <T> withSupplementalCaptureWriter(action: () -> T): T {
    if (supplementalWriter.isHeldByCurrentThread || !supplementalWriter.tryLock()) throw CaptureRecoveryRequired()
    try { return action() } finally { supplementalWriter.unlock() }
}

fun LocalFileCapture.recoverLocally(name: String, hash: String?) {
    try { recover(name, hash) } catch (_: Exception) { throw CaptureRecoveryRequired() }
}
fun LocalFileCapture.prepareLocally(name: String, before: String?, candidate: Path, revision: Long? = null, phase: String? = null): CaptureToken =
    try { prepare(name, before, candidate, revision, phase) } catch (_: Exception) { throw CapturePreparationFailed() }
fun LocalFileCapture.confirmLocally(token: CaptureToken) {
    try { committed(token) } catch (_: Exception) { throw CaptureConfirmationRequired() }
}
