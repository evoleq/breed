package org.evoleq.breed.runner

import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Evidence

/** Same readable rejected observation for legacy and managed local sinks; never an accepted event. */
fun describeRejectedReply(claim: Claim, reply: AgentOutput, reason: String): String {
    fun Evidence.text() = "of $commit\nReferences: $references"
    val command = reply.command
    val (content, evidence) = when (command) {
        is Command.Review -> "REVIEW ${command.evidence.text()}\naccepted=${command.accepted}\n\n${command.explanation}" to
            command.evidence
        is Command.Handover -> "HANDOVER ${command.evidence.text()}" to command.evidence
        else -> "$command" to null
    }
    // Selections are still raw if reading the source failed, and otherwise already part of the evidence.
    val selections = (reply.codeSelections + evidence?.code.orEmpty().map { it.selection }).joinToString("\n") {
        "${it.aspect} ${it.path}:${it.firstLine}-${it.lastLine}\n  ${it.note}"
    }
    val messages = reply.messages.joinToString("\n") { "To ${it.to}: ${it.text}" }
    return listOf("NOT ACCEPTED. This reply is no review result and changed nothing in the mission.",
        "Dispatch: ${claim.id}\nReason: $reason", content, "Selected source ranges:\n$selections", "Messages:\n$messages")
        .joinToString("\n\n", postfix = "\n")
        .map { if (it.isDisguising() && it != '\n' && it != '\t') ' ' else it }.joinToString("")
}
