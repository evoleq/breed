package org.evoleq.breed.bridge

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.time.DateTimeException
import java.time.Instant

/** Named single-line fields, a blank line, then free text. Used on the wire and on disk. */
internal class Document(val fields: Map<String, String>, val text: String = "") {
    fun encode(): ByteArray =
        (fields.entries.joinToString("") { "${it.key}: ${it.value}\n" } + "\n" + text).toByteArray()

    companion object {
        /** Requires exactly the expected fields in order. Every defect is an IllegalArgumentException. */
        fun decode(bytes: ByteArray, vararg expected: String): Document {
            val content = try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: CharacterCodingException) {
                throw IllegalArgumentException("Not UTF-8")
            }
            val end = content.indexOf("\n\n")
            require(end >= 0) { "Fields must end with a blank line" }
            val fields = content.substring(0, end).split('\n').map { line ->
                val name = line.substringBefore(": ", "")
                require(name.isNotEmpty()) { "Invalid field" }
                name to line.substringAfter(": ")
            }
            require(fields.map { it.first } == expected.toList()) { "Expected fields: ${expected.joinToString()}" }
            return Document(fields.toMap(), content.substring(end + 2))
        }
    }

    fun value(name: String) = fields.getValue(name)
}

internal fun ReviewOrder.toDocument() = Document(mapOf(
    "order" to id.value, "reviewer" to reviewer.value, "repository" to pullRequest.repository,
    "pull-request" to pullRequest.number.toString(), "commit" to commit.value, "expires-at" to expiresAt.toString()
), assignment)

internal fun readOrder(bytes: ByteArray): ReviewOrder =
    with(Document.decode(bytes, "order", "reviewer", "repository", "pull-request", "commit", "expires-at")) {
        val number = requireNotNull(value("pull-request").toIntOrNull()) { "Invalid pull request number" }
        ReviewOrder(OrderId(value("order")), ClientId(value("reviewer")), PullRequest(value("repository"), number),
            Commit(value("commit")), text, instant(value("expires-at")))
    }

internal fun FollowUp.toDocument() = Document(mapOf(
    "order" to id.value, "previous" to previous.value, "commit" to commit.value, "expires-at" to expiresAt.toString()
), assignment)

internal fun readFollowUp(bytes: ByteArray): FollowUp =
    with(Document.decode(bytes, "order", "previous", "commit", "expires-at")) {
        FollowUp(OrderId(value("order")), OrderId(value("previous")), Commit(value("commit")), text, instant(value("expires-at")))
    }

/** What the reviewer sees: the order together with the reference its report must name. */
internal fun OpenOrder.toDocument() = order.toDocument().let {
    Document(mapOf("reference" to reference.value) + it.fields, it.text)
}

internal fun ReviewReport.toDocument() = Document(
    mapOf("reference" to reference.value, "commit" to commit.value, "outcome" to outcome.name), findings
)

internal fun readReport(bytes: ByteArray): ReviewReport =
    with(Document.decode(bytes, "reference", "commit", "outcome")) {
        val outcome = requireNotNull(ReviewOutcome.entries.find { it.name == value("outcome") }) { "Invalid outcome" }
        ReviewReport(Reference(value("reference")), Commit(value("commit")), outcome, text)
    }

private fun instant(text: String): Instant = try {
    Instant.parse(text)
} catch (_: DateTimeException) {
    throw IllegalArgumentException("Invalid time")
}
