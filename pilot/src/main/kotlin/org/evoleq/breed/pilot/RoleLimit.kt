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

/** Appends every changed choice to the private runtime directory: time, role, old, new and reason. */
internal fun recordChoices(directory: Path, choices: Map<String, AgentChoice>, reason: String?, now: Instant) {
    Files.createDirectories(directory)
    FileChannel.open(directory.resolve("role-settings.log"), CREATE, READ, WRITE).use { file ->
        file.lock().use {
            val content = ByteBuffer.allocate(Math.toIntExact(file.size()))
            while (content.hasRemaining() && file.read(content) >= 0) Unit
            val known = content.flip().let { Charsets.UTF_8.decode(it) }.lines().map { it.split('\t') }.filter { it.size == 5 }
            val changes = choices.mapNotNull { (role, choice) ->
                val previous = known.lastOrNull { it[1] == role }?.get(3) ?: "-"
                listOf(now.toString(), role, previous, field("$choice"), field(reason ?: "-"))
                    .takeIf { it[3] != previous }?.joinToString("\t", postfix = "\n")
            }
            val added = ByteBuffer.wrap(changes.joinToString("").toByteArray())
            file.position(file.size())
            while (added.hasRemaining()) file.write(added)
            file.force(true)
        }
    }
}

/** Keeps one record on one line. */
private fun field(text: String) = text.map { if (it.isISOControl()) ' ' else it }.joinToString("")
