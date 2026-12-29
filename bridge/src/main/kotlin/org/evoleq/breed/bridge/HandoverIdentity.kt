package org.evoleq.breed.bridge

import java.nio.file.Files
import java.nio.file.Path
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext

private val participantFile = Regex("([a-z][a-z0-9-]{0,62})\\.(implementor|reviewer)\\.pem")

/**
 * The operator's participants: one public certificate per file, named `<participant>.<role>.pem`.
 * Removing a file and restarting the server blocks that participant alone.
 */
internal class HandoverIdentity private constructor(
    val tls: SSLContext,
    val roster: Roster,
    private val participants: Map<X509Certificate, ClientId>
) {
    fun participant(certificate: X509Certificate): ClientId? = participants[certificate]

    companion object {
        fun load(directory: Path, log: HandoverLog): HandoverIdentity {
            val keys = OwnKeys.load(directory)
            val files = Files.list(directory.resolve("participants")).use { it.toList() }
            require(files.isNotEmpty()) { "At least one participant is required" }
            val entries = files.map { file ->
                val (name, role) = requireNotNull(participantFile.matchEntire(file.fileName.toString())) {
                    "Unexpected participant file"
                }.destructured
                Triple(ClientId(name), HandoverRole.valueOf(role.uppercase()), readCertificate(file))
            }
            // One key must stand for one participant in one role.
            require(entries.map { it.first }.distinct().size == entries.size) { "Duplicate participant" }
            require((entries.map { it.third.publicKey } + keys.certificate.publicKey).distinct().size == entries.size + 1) {
                "Participants and server must use distinct keys"
            }
            return HandoverIdentity(
                keys.context(entries.map { it.third }, log::refused),
                Roster(entries.associate { it.first to it.second }),
                entries.associate { it.third to it.first }
            )
        }
    }
}
