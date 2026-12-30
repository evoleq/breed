package org.evoleq.breed.archive.runner

import org.evoleq.breed.archive.*
import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.runner.*
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.UUID

/** Integration data only; no snapshot bytes, policy decisions, worker or network capabilities enter Runner. */
data class ArchivedMission(val store: FileMissionStore, val capture: LocalFileCapture?, val protectedPaths: List<Path>, val notice: String?)

fun openArchivedMission(runtime: Path, genesis: Cooperation, project: String,
    configuration: Path?): ArchivedMission {
    val directory = runtime.toAbsolutePath().normalize()
    refuseManagedRuntime(directory)
    if (configuration == null) {
        return ArchivedMission(FileMissionStore(directory, genesis), null, emptyList(), null)
    }
    try {
        val config = ContinuousConfiguration.load(configuration)
        val registry = ContinuousStore(config)
        // Registry authority is consulted even when the runtime marker was lost.
        val known = registry.lookup(directory)
        if (known == null && Files.exists(directory, NOFOLLOW_LINKS)) {
            check(!Files.exists(directory.resolve(".breed-capture-required"), NOFOLLOW_LINKS)) { "Capture registry recovery required" }
            return ArchivedMission(FileMissionStore(directory, genesis), null, emptyList(),
                "Continuous capture coverage gap: pre-existing unregistered runtime remains unchanged")
        }
        val reg = registry.enrollNew(directory, project, genesis.mission)
        registry.validateEnrollment(reg)
        val pendingSupplemental = registry.captures(reg).filter { registry.state(it) == CaptureState.PREPARED && it.name != "mission.bin" }.map { it.name }.distinct()
        if (pendingSupplemental.isNotEmpty()) withSupplementalCaptureWriter {
            for (name in pendingSupplemental) {
                check(name == "role-settings.log" || name.matches(Regex("rejected-replies/[A-Za-z0-9._-]+"))) { "Unknown supplemental recovery provider" }
                val source = directory.resolve(name)
                val lockPath = if (name == "role-settings.log") source else directory.resolve(".rejected-capture.lock")
                if (!Files.exists(lockPath, NOFOLLOW_LINKS)) {
                    check(name == "role-settings.log" || !Files.exists(source, NOFOLLOW_LINKS))
                    registry.recover(reg, name, null)
                }
                else java.nio.channels.FileChannel.open(lockPath, java.nio.file.StandardOpenOption.READ,
                    java.nio.file.StandardOpenOption.WRITE, NOFOLLOW_LINKS).use { channel ->
                    val lock = channel.tryLock() ?: throw CaptureRecoveryRequired()
                    lock.use {
                        val observed = if (name == "role-settings.log") {
                            check(channel.size() <= 16_777_216)
                            val bytes = java.nio.ByteBuffer.allocate(channel.size().toInt())
                            while (bytes.hasRemaining()) check(channel.read(bytes) >= 0)
                            localBytesHash(bytes.array())
                        } else registry.observe(reg, name)
                        registry.recover(reg, name, observed)
                    }
                }
            }
        }
        val capture = object : LocalFileCapture {
            override fun recover(name: String, currentSha256: String?) = registry.recover(reg, name, currentSha256)
            override fun prepare(name: String, beforeSha256: String?, candidate: Path, revision: Long?, phase: String?): CaptureToken =
                CaptureToken(registry.prepare(reg, name, beforeSha256, candidate, revision, phase).id.toString())
            override fun committed(token: CaptureToken) {
                val id = UUID.fromString(token.id)
                registry.committed(reg, registry.captures(reg).single { it.id == id })
            }
        }
        val rescue = requireNotNull(config.archive.rescue)
        val protected = listOfNotNull(configuration.toAbsolutePath().normalize(), directory, config.missionRoot, config.stateRoot, config.archive.source,
            rescue.spool, rescue.age.recipients, rescue.age.executable, config.archive.destination, config.archive.delivery?.directory)
        return ArchivedMission(FileMissionStore(directory, genesis, capture), capture, protected, null)
    } catch (_: Exception) {
        throw CaptureRecoveryRequired()
    }
}
