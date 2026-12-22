package org.evoleq.breed.lab.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.evoleq.breed.lab.GraphConnection
import org.evoleq.breed.lab.ReplayProjection
import org.evoleq.breed.lab.TransferKind
import org.evoleq.breed.runner.DispatchOutcome
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun ReplayPanel(
    replay: ReplayProjection,
    sourceLabel: String,
    eventId: String?,
    selectEvent: (String?) -> Unit,
) {
    var selected by remember(replay.snapshot.state.mission) { mutableStateOf<Pair<Boolean, String>?>(null) }
    var timeline by remember { mutableStateOf(false) }
    val index = replay.revisionIndex(eventId)
    val frame = replay.revisions[index]
    val edges = replay.edgesThrough(frame.revision)
    val ids = replay.participants.keys.map { it.name } + "Result"
    val nodes = ids.mapIndexed { i, id ->
        val participant = replay.participants.values.firstOrNull { it.role.name == id }
        DemoNode(id, participant?.let { "${it.role} · ${it.id}" } ?: id, (i + .5f) / ids.size, null)
    }
    val connections = edges.map {
        val from = it.transfer.from.name
        val to = it.transfer.to?.name ?: "Result"
        GraphConnection(it.transfer.toString(), from, to, "${it.transfer.kind} ×${it.eventIds.size}")
    }
    fun visit(i: Int) = selectEvent(replay.revisions[i].event?.id ?: "")
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${replay.snapshot.state.mission} · $sourceLabel")
        Text("${frame.phase} · Revision: ${frame.revision} · ${frame.phase.actor ?: "Terminal"}")
        val handoff = replay.revisions.take(index + 1).lastOrNull { step ->
            step.transfers.any { it.kind == TransferKind.HANDOFF }
        }
        Text("Last handoff: ${handoff?.event?.id ?: "—"}")
        frame.question?.let { Text("Pending question: ${it.text}", maxLines = 2) }
        if (frame.blockingFeedbackIds.isNotEmpty()) Text("Blocking feedback: ${frame.blockingFeedbackIds.joinToString()}", maxLines = 1)
        val effects = replay.effectsAt(frame.revision)
        val claim = effects?.claim
        val attempt = effects?.usage?.lastOrNull { it.dispatchId == claim?.id }
        Text(when {
            effects == null -> "Historical effects: unknown"
            claim == null -> "Claim: —"
            attempt?.outcome == DispatchOutcome.STARTED || attempt?.outcome == DispatchOutcome.UNCERTAIN ->
                "Claim: ${attempt.outcome} · Effects unknown"
            else -> "Claim: ${attempt?.outcome ?: "unknown"}"
        }, maxLines = 1)
        effects?.quotaWait?.let { Text("Quota wait: $it", maxLines = 1) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultButton(onClick = { visit(index - 1) }, enabled = index > 0) { Text("Prev") }
            DefaultButton(onClick = { visit(index + 1) }, enabled = index < replay.revisions.lastIndex) { Text("Next") }
            DefaultButton(onClick = { timeline = !timeline }) { Text("Timeline") }
        }
        ComponentGraph(nodes, connections, selected, { selected = it }, Modifier.weight(1f))
        Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
            frame.terminalReason?.let { Text("Outcome reason: $it") }
            frame.question?.let { Text("Pending question: ${it.text}") }
            frame.event?.let {
                Text("${it.id} · ${it.participant.role}")
                Text(it.command.toString())
            }
            claim?.let { Text("Claim: $it") }
            attempt?.let { Text("Dispatch record: $it") }
            effects?.quotaWait?.let { Text("Quota wait: $it") }
            val edge = edges.firstOrNull { selected == (false to it.transfer.toString()) }
            val component = nodes.firstOrNull { selected == (true to it.id) }
            component?.let { Text(it.label) }
            val componentRole = replay.participants.keys.firstOrNull { it.name == component?.id }
            val componentEvents = if (component == null) emptySet() else
                replay.componentEvents(componentRole, frame.revision).mapNotNull { it.event?.id }.toSet()
            for (step in replay.timelineAt(frame.revision)) {
                if (timeline || step.event?.id in edge?.eventIds.orEmpty() || step.event?.id in componentEvents) {
                    DefaultButton(onClick = { visit(step.revision.toInt()) }) {
                        val command = step.event?.command?.javaClass?.simpleName
                        Text(if (command == null) "r${step.revision}" else "r${step.revision} · $command")
                    }
                }
            }
        }
    }
}
