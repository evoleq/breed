package org.evoleq.breed.bridge

import java.net.InetAddress
import java.time.Instant

internal data class WorkstationStatus(
    val client: ClientId,
    val observedAt: Instant,
    val hostname: String,
    val os: String,
    val java: String,
)

internal fun localWorkstationStatus(client: ClientId, now: Instant): WorkstationStatus =
    WorkstationStatus(
        client = client,
        observedAt = now,
        hostname = InetAddress.getLocalHost().hostName,
        os = listOfNotNull(System.getProperty("os.name"), System.getProperty("os.version")).joinToString(" "),
        java = System.getProperty("java.version") ?: "unknown",
    )