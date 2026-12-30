package org.evoleq.breed.pilot

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.time.Instant
import org.evoleq.breed.runner.*

/** The strongest permitted choice per provider. Providers are never compared with each other. */
internal class RoleLimit(private val ceilings: Map<Provider, Ceiling>) {
    /** [models] is the owner's order from cheapest to most expensive. */
    class Ceiling(val models: List<String>, val model: String, val effort: String)

    fun check(role: String, choice: AgentChoice) {
        val provider = choice.provider
        val ceiling = requireNotNull(ceilings[provider]) { "Provider ${provider.id} is not permitted for $role" }
        require(choice.model in ceiling.models) { "Model ${choice.model} is not listed in ${provider.id}Models" }
        val effort = requireNotNull(choice.effort) { "Missing pilot setting: ${role}Effort is required by ${role}Limit" }
        val withinModel = ceiling.models.indexOf(choice.model) <= ceiling.models.indexOf(ceiling.model)
        val withinEffort = provider.efforts.indexOf(effort) <= provider.efforts.indexOf(ceiling.effort)
        require(withinModel && withinEffort) {
            "$choice exceeds the $role limit ${AgentChoice(provider, ceiling.model, ceiling.effort)}"
        }
    }

    override fun toString() = ceilings.entries.joinToString { (provider, ceiling) ->
        "${AgentChoice(provider, ceiling.model, ceiling.effort)}"
    }
}

/** A choice the owner names for one turn. It may exceed the role's limit but not the owner's list of models. */
internal fun PilotConfiguration.exception(role: String, text: String): AgentChoice {
    requireNotNull(limit(role)) { "There is no limit for $role" }
    val choice = parseChoice(text)
    require(choice.model in models(choice.provider)) { "Model ${choice.model} is not listed in ${choice.provider.id}Models" }
    return choice
}

/** `provider:model:effort`. A model name may itself contain a colon. */
private fun parseChoice(text: String): AgentChoice {
    val provider = Provider.entries.singleOrNull { it.id == text.substringBefore(':') }
    val effort = text.substringAfterLast(':')
    require(provider != null && effort in provider.efforts) { "Expected provider:model:effort: $text" }
    return AgentChoice(provider, text.substringAfter(':').substringBeforeLast(':', ""), effort)
}

private fun PilotConfiguration.models(provider: Provider): List<String> {
    val models = value("${provider.id}Models").split(',').map(String::trim)
    require(models.all(String::isNotEmpty) && models.distinct() == models) { "Empty or repeated model in ${provider.id}Models" }
    return models
}

/** Reads `<role>Limit=provider:model:effort,...` and the owner's model order for each named provider. */
internal fun PilotConfiguration.limit(role: String): RoleLimit? {
    val key = "${role}Limit"
    val entries = optional(key)?.split(',')?.map(String::trim) ?: return null
    val ceilings = entries.map { entry ->
        val (provider, model, effort) = parseChoice(entry)
        val models = models(provider)
        require(model in models) { "Model in $key is not listed in ${provider.id}Models: $entry" }
        provider to RoleLimit.Ceiling(models, model, checkNotNull(effort))
    }
    require(ceilings.distinctBy { it.first }.size == ceilings.size) { "Repeated provider in $key" }
    return RoleLimit(ceilings.toMap())
}

/** Appends a changed choice to the private runtime directory: time, role, revision, old, new and reason. */
internal fun recordChoice(directory: Path, role: String, revision: Long, choice: AgentChoice, reason: String?, now: Instant,
    capture: LocalFileCapture? = null) {
    if (capture == null) recordChoiceFile(directory, role, revision, choice, reason, now, null)
    else withSupplementalCaptureWriter { recordChoiceFile(directory, role, revision, choice, reason, now, capture) }
}

private fun recordChoiceFile(directory: Path, role: String, revision: Long, choice: AgentChoice, reason: String?, now: Instant,
    capture: LocalFileCapture?) {
    Files.createDirectories(directory)
    FileChannel.open(directory.resolve("role-settings.log"), CREATE, READ, WRITE).use { file ->
        file.lock().use {
            if (capture != null && file.size() > 16_777_216) throw CapturePreparationFailed()
            val content = ByteBuffer.allocate(Math.toIntExact(file.size()))
            while (content.hasRemaining() && file.read(content) >= 0) Unit
            val before = if (capture != null) localBytesHash(content.array()) else null
            if (capture != null) capture.recoverLocally("role-settings.log", before)
            val known = content.flip().let { Charsets.UTF_8.decode(it) }.lines().map { it.split('\t') }.filter { it.size == 6 }
            val previous = known.lastOrNull { it[1] == role }?.get(4) ?: "-"
            val next = field("$choice")
            if (next == previous) return
            val record = listOf(now.toString(), role, "$revision", previous, next, field(reason ?: "-"))
            val added = ByteBuffer.wrap(record.joinToString("\t", postfix = "\n").toByteArray())
            val candidate = if (capture != null) Files.createTempFile(directory, "capture-role-", ".tmp") else null
            try {
                val token = if (capture != null && candidate != null) {
                    java.io.FileOutputStream(candidate.toFile()).use { out ->
                        out.write(content.array()); out.write(added.array()); out.fd.sync()
                    }
                    capture.prepareLocally("role-settings.log", before, candidate, revision, "SUPPLEMENTAL")
                } else null
                file.position(file.size())
                while (added.hasRemaining()) file.write(added)
                file.force(true)
                if (token != null) capture?.confirmLocally(token)
            } finally { if (candidate != null) Files.deleteIfExists(candidate) }
        }
    }
}

/** Keeps one record on one line. */
private fun field(text: String) = text.map { if (it.isISOControl()) ' ' else it }.joinToString("")

/** Managed projection: every candidate is reserved/retained; never reopen the held log inode. */
internal fun recordManagedChoice(session: org.evoleq.breed.archive.runner.ManagedMissionSession, role: String,
    revision: Long, choice: AgentChoice, reason: String?, now: Instant) = session.lease.producer {
    val lease = session.lease
    val frozen = session.context.currentChoice(role.uppercase(), revision)
    org.evoleq.breed.versions.managedRequire(frozen.provider == choice.provider.id && frozen.model == choice.model &&
        frozen.effort == (choice.effort ?: "unspecified"))
    // Reserve BEFORE the first log/lock/candidate entry. A no-op remains conservatively charged.
    val candidate = lease.reserveWrite()
    org.evoleq.breed.versions.ManagedLocks.file(lease.runtime.resolve("role-settings.log")) { channel ->
        val max = ManagedJournal.MAX_BYTES
        org.evoleq.breed.versions.managedRequire(channel.size() in 0..max.toLong())
        val previousBytes = ByteBuffer.allocate(channel.size().toInt()); channel.position(0)
        while (previousBytes.hasRemaining()) check(channel.read(previousBytes) >= 0)
        val raw = previousBytes.array()
        org.evoleq.breed.versions.managedRequire(raw.count { it == '\n'.code.toByte() } <= 1024)
        val before = localBytesHash(raw)
        session.capture?.recoverLocally("role-settings.log", before)
        val known = raw.toString(Charsets.UTF_8).lines().map { it.split('\t') }.filter { it.size == 6 }
        val previous = known.lastOrNull { it[1] == role }?.get(4) ?: "-"
        val next = field("$choice")
        if (previous == next) return@file
        val added = listOf(now.toString(), role, revision.toString(), previous, next, field(reason ?: "-"))
            .joinToString("\t", postfix = "\n").toByteArray()
        org.evoleq.breed.versions.managedRequire(added.size <= max - raw.size)
        org.evoleq.breed.versions.ManagedFiles.write(candidate, raw + added)
        val token = session.capture?.prepareLocally("role-settings.log", before, candidate, revision, "SUPPLEMENTAL")
        channel.position(raw.size.toLong())
        val buffer = ByteBuffer.wrap(added); while (buffer.hasRemaining()) channel.write(buffer)
        channel.force(true)
        if (token != null) checkNotNull(session.capture).confirmLocally(token)
    }
}
