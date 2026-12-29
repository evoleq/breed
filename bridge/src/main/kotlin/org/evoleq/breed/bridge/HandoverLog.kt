package org.evoleq.breed.bridge

import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.HexFormat

private const val refusalsPerPeriod = 10
private val period = Duration.ofMinutes(1)

/**
 * One line per request: time, participant, action and outcome. Never texts, identifiers or keys.
 * Senders without a participant are limited, so that a stranger cannot fill the disk.
 */
internal class HandoverLog(private val clock: Clock, private val write: (String) -> Unit) {
    private var periodStart = Instant.MIN
    private var refusals = 0

    @Synchronized
    fun answered(participant: ClientId, action: String, outcome: String) = line("${participant.value} $action $outcome")

    /** The fingerprint identifies the certificate. Its name is chosen by the stranger and therefore left out. */
    @Synchronized
    fun refused(certificate: X509Certificate?) {
        val now = clock.instant()
        if (periodStart == Instant.MIN || now >= periodStart + period) {
            if (refusals > refusalsPerPeriod) line("- refused ${refusals - refusalsPerPeriod} more")
            periodStart = now
            refusals = 0
        }
        if (++refusals <= refusalsPerPeriod) line("- refused UNKNOWN_CERTIFICATE ${certificate?.fingerprint() ?: "none"}")
    }

    private fun line(text: String) = write("${clock.instant()} $text")
}

private fun X509Certificate.fingerprint() =
    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(encoded))
