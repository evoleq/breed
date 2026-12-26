package org.evoleq.breed.pilot

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.time.Instant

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

/** Reads `<role>Limit=provider:model:effort,...` and the owner's model order for each named provider. */
internal fun PilotConfiguration.limit(role: String): RoleLimit? {
    val key = "${role}Limit"
    val entries = optional(key)?.split(',')?.map(String::trim) ?: return null
    val ceilings = entries.map { entry ->
        val name = entry.substringBefore(':')
        val provider = requireNotNull(Provider.entries.singleOrNull { it.id == name }) { "Unknown provider in $key: $entry" }
        // A model name may itself contain a colon.
        val model = entry.substringAfter(':', "").substringBeforeLast(':', "")
        val effort = entry.substringAfterLast(':')
        require(effort in provider.efforts) { "Expected provider:model:effort in $key: $entry" }
        val models = value("${provider.id}Models").split(',').map(String::trim)
        require(models.all(String::isNotEmpty) && models.distinct() == models) { "Empty or repeated model in ${provider.id}Models" }
        require(model in models) { "Model in $key is not listed in ${provider.id}Models: $entry" }
        provider to RoleLimit.Ceiling(models, model, effort)
    }
    require(ceilings.distinctBy { it.first }.size == ceilings.size) { "Repeated provider in $key" }
    return RoleLimit(ceilings.toMap())
}

/** Appends a changed choice to the private runtime directory: time, role, revision, old, new and reason. */
internal fun recordChoice(directory: Path, role: String, revision: Long, choice: AgentChoice, reason: String?, now: Instant) {
    Files.createDirectories(directory)
    FileChannel.open(directory.resolve("role-settings.log"), CREATE, READ, WRITE).use { file ->
        file.lock().use {
            val content = ByteBuffer.allocate(Math.toIntExact(file.size()))
            while (content.hasRemaining() && file.read(content) >= 0) Unit
            val known = content.flip().let { Charsets.UTF_8.decode(it) }.lines().map { it.split('\t') }.filter { it.size == 6 }
            val previous = known.lastOrNull { it[1] == role }?.get(4) ?: "-"
            val next = field("$choice")
            if (next == previous) return
            val record = listOf(now.toString(), role, "$revision", previous, next, field(reason ?: "-"))
            val added = ByteBuffer.wrap(record.joinToString("\t", postfix = "\n").toByteArray())
            file.position(file.size())
            while (added.hasRemaining()) file.write(added)
            file.force(true)
        }
    }
}

/** Keeps one record on one line. */
private fun field(text: String) = text.map { if (it.isISOControl()) ' ' else it }.joinToString("")
