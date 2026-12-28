package org.evoleq.breed.pilot

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import org.evoleq.breed.core.Command
import org.evoleq.breed.runner.AgentOutput
import org.evoleq.breed.runner.EvidenceRejected
import org.evoleq.breed.runner.ProcessFailed
import org.evoleq.breed.runner.isDisguising

/** Runs one turn. If its source selection is rejected, the turn still fails, but the operator can read the reply. */
internal fun keepingRejectedReply(directory: Path, role: String, revision: Long, turn: () -> AgentOutput): AgentOutput =
    try { turn() } catch (e: EvidenceRejected) {
        val kept = try {
            val folder = Files.createDirectories(directory.resolve("rejected-replies"))
            val file = Files.createTempFile(folder, "$role-$revision-", ".txt")
            try {
                // Unlike writeString, this replaces invalid characters instead of failing.
                Files.write(file, describe(e.reply, e.message.orEmpty()).toByteArray())
            } catch (failure: IOException) {
                Files.deleteIfExists(file)
                throw failure
            }
            "The reply was not accepted. Read it in rejected-replies/${file.fileName} in runtimeDirectory."
        } catch (failure: IOException) {
            "The reply was not accepted and could not be kept: $failure"
        }
        throw ProcessFailed(e.usage, "${e.message}. $kept")
    }

private fun describe(reply: AgentOutput, reason: String): String {
    val command = reply.command
    val content = when (command) {
        is Command.Review -> "REVIEW of ${command.evidence.commit}, accepted=${command.accepted}\n" +
            "References: ${command.evidence.references}\n\n${command.explanation}"
        is Command.Handover -> "HANDOVER of ${command.evidence.commit}\nReferences: ${command.evidence.references}"
        else -> "$command"
    }
    val selections = reply.codeSelections.joinToString("\n") {
        "${it.aspect} ${it.path}:${it.firstLine}-${it.lastLine}\n  ${it.note}"
    }
    val messages = reply.messages.joinToString("\n") { "To ${it.to}: ${it.text}" }
    return listOf("NOT ACCEPTED. This reply is no review result and changed nothing in the mission.",
        "Reason: $reason", content, "Selected source ranges:\n$selections", "Messages:\n$messages")
        .joinToString("\n\n", postfix = "\n")
        .map { if (it.isDisguising() && it != '\n' && it != '\t') ' ' else it }.joinToString("")
}
