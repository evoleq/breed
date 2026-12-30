package org.evoleq.breed.archive

import java.nio.file.Path
import java.util.Properties

/** Schema v1. The optional destination is a declaration only; inventory never opens it. */
data class InventoryConfiguration(val request: InventoryRequest, val destination: Path?,
    val rescue: RescueConfiguration? = null, val source: Path? = null,
    val delivery: DestinationConfiguration? = null) {
    companion object {
        fun load(file: Path): InventoryConfiguration = from(readLocalSettings(file), file.toAbsolutePath().parent)
            .copy(source = file.toAbsolutePath().normalize())

        fun from(settings: Properties, directory: Path): InventoryConfiguration = try {
            val base = directory.toAbsolutePath().normalize()
            val known = mutableSetOf("schema", "roots", "maxDepth", "maxEntries", "maxFileBytes",
                "maxTotalBytes", "maxConfigBytes", "configurationNames", "evidenceNames", "destination.path")
            known += RescueConfiguration.keys
            known += DestinationConfiguration.keys
            fun required(key: String) = requireNotNull(settings.getProperty(key)?.takeIf(String::isNotBlank))
            fun number(key: String, default: Long) = settings.getProperty(key)?.toLong() ?: default
            require(required("schema") == "1")
            val count = required("roots").toInt()
            require(count in 1..100)
            val roots = (1..count).map { i ->
                val prefix = "root.$i"
                known += listOf("$prefix.path", "$prefix.priority", "$prefix.classification", "$prefix.reason")
                val classification = settings.getProperty("$prefix.classification")?.let(Classification::valueOf)
                    ?: Classification.UNKNOWN
                val reason = settings.getProperty("$prefix.reason")
                require(classification == Classification.UNKNOWN || !reason.isNullOrBlank())
                val priority = number("$prefix.priority", 0)
                require(priority in 0..100)
                SearchRoot(base.resolve(required("$prefix.path")).normalize(), priority.toInt(), classification,
                    reason ?: "No operator classification")
            }
            require(settings.stringPropertyNames().all { it in known })
            val depth = number("maxDepth", 12)
            val entries = number("maxEntries", 10_000)
            val configBytes = number("maxConfigBytes", 65_536)
            require(depth in 0..64 && entries in 1..1_000_000 && configBytes in 1..1_048_576)
            fun names(key: String, default: Set<String>) = settings.getProperty(key)?.let {
                require(it.isNotBlank())
                it.split(',').map(String::trim).toSet()
            } ?: default
            InventoryConfiguration(InventoryRequest(roots,
                names("configurationNames", setOf("pilot.properties")), names("evidenceNames", emptySet()),
                InventoryLimits(depth.toInt(), entries.toInt(), number("maxFileBytes", 67_108_864),
                    number("maxTotalBytes", 268_435_456), configBytes.toInt())),
                settings.getProperty("destination.path")?.let { require(it.isNotBlank()); base.resolve(it).normalize() },
                RescueConfiguration.from(settings, base), delivery = DestinationConfiguration.from(settings,
                    settings.getProperty("destination.path")?.let { base.resolve(it).normalize() }))
        } catch (_: Exception) { throw InventoryFailure(GapCode.INVALID_CONFIGURATION) }
    }
}
