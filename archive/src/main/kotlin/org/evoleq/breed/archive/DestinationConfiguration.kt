package org.evoleq.breed.archive

import java.nio.file.Path
import java.util.Properties
import java.util.UUID

data class RetryPolicy(val attempts: Int = 3, val backoffMillis: Long = 250) {
    init { require(attempts in 1..5 && backoffMillis in 0..1000) }
}
data class DestinationConfiguration(val directory: Path, val expectedId: UUID, val retry: RetryPolicy = RetryPolicy()) {
    init { require(directory.isAbsolute && directory == directory.normalize()) }
    companion object {
        internal val keys = setOf("destination.expectedId", "retry.attempts", "retry.backoffMillis")
        internal fun from(p: Properties, directory: Path?): DestinationConfiguration? {
            if (p.stringPropertyNames().none { it in keys }) return null
            require(directory != null)
            val id = canonicalUuid(requireNotNull(p.getProperty("destination.expectedId")))
            val attempts = (p.getProperty("retry.attempts") ?: "3").toInt()
            val backoff = (p.getProperty("retry.backoffMillis") ?: "250").toLong()
            return DestinationConfiguration(directory, id, RetryPolicy(attempts, backoff))
        }
    }
}
