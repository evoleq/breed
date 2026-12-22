package org.evoleq.breed.lab.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.evoleq.breed.core.Role
import org.evoleq.breed.lab.GraphConnection
import org.evoleq.breed.lab.TransferKind
import org.evoleq.breed.lab.ReplayProjection
import org.evoleq.breed.lab.ReplayPosition
import org.evoleq.breed.lab.ReplaySelection
import org.evoleq.breed.runner.DispatchOutcome
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun ReplayPanel(
    replay: ReplayProjection,
    sourceLabel: String,
    selection: ReplaySelection,
    refresh: () -> Unit,
    selectEvent: (ReplaySelection) -> Unit,
) {
    var selected by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var timeline by remember { mutableStateOf(false) }
    val position = when (val resolved = replay.position(selection)) {
        is ReplayPosition.Frame -> resolved
        is ReplayPosition.Invalidated -> {
            Column(Modifier.padding(8.dp)) {
                Text("Saved event is no longer available: ${resolved.event.id}", maxLines = 2)
                DefaultButton(onClick = refresh) { Text("Refresh replay") }
                DefaultButton(onClick = { selectEvent(ReplaySelection.Origin) }) { Text("Go to origin") }
                DefaultButton(onClick = { selectEvent(ReplaySelection.Latest) }) { Text("Go to latest") }
            }
            return
        }
    }
    val index = position.index
    val frame = replay.revisions[index]
    val edges = remember(replay, index) { replay.edgesThrough(frame.revision) }
    val actor = frame.phase.actor
    val responsible = when {
        actor == null -> "Terminal"
        else -> replay.participants[actor]?.id ?: "Unknown ($actor)"
    }
    val labels = buildMap {
        replay.participants.forEach { (role, participant) ->
            put("participant:${participant.id}", "$role · ${participant.id}")
        }
        put("result", "Result")
        put("unknown", "Unknown")
    }
    fun nodeId(role: Role) =
        replay.participants[role]?.let { "participant:${it.id}" } ?: "unknown"
    val current = actor?.let { nodeId(it) } ?: "result"
    val nodes = labels.entries.mapIndexed { i, (id, label) ->
        DemoNode(id, if (id == current) "Current · $label" else label, (i + .5f) / labels.size, null)
    }
    val connections = edges.map {
        val transfer = it.transfer
        val from = nodeId(transfer.from)
        val to = transfer.to?.let { role -> nodeId(role) }
            ?: if (transfer.kind == TransferKind.RESULT) "result" else "unknown"
        GraphConnection(transfer.toString(), from, to,
            "${labels.getValue(from)} → ${labels.getValue(to)} · Observed ${transfer.kind} ×${it.eventIds.size}",
            showEndpoints = false)
    }
    var questionOpen by remember(frame.question) { mutableStateOf(false) }
    val questionAction = remember { FocusRequester() }
    fun visit(i: Int) = selectEvent(replay.revisions[i].event?.let { ReplaySelection.AcceptedEvent(it.id) } ?: ReplaySelection.Origin)
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultButton(modifier = Modifier.testTag("replay-prev"), onClick = { visit(index - 1) }, enabled = index > 0) { Text("Prev") }
            DefaultButton(modifier = Modifier.testTag("replay-next"), onClick = { visit(index + 1) }, enabled = index < replay.revisions.lastIndex) { Text("Next") }
            DefaultButton(modifier = Modifier.testTag("replay-refresh"), onClick = refresh) { Text("Refresh replay") }
        }
        val source = "${replay.snapshot.state.mission} · $sourceLabel"
        Text(source, modifier = Modifier.semantics { contentDescription = source },
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Replay · Read only · ${frame.phase}", Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Revision: ${frame.revision}", maxLines = 1)
        }
        Text(responsible, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val handoff = replay.lastHandoffThrough(position)
        DefaultButton(onClick = { handoff?.let(selectEvent) }, enabled = handoff != null) {
            Text(if (handoff == null) "No preceding handoff" else "Go to last handoff")
        }
        frame.question?.let { question ->
            Text("Pending question: ${question.text}", maxLines = 2, overflow = TextOverflow.Ellipsis)
            DefaultButton(modifier = Modifier.focusRequester(questionAction).testTag("replay-question"),
                onClick = {
                    questionOpen = !questionOpen
                    questionAction.requestFocus()
                }) {
                Text(if (questionOpen) "Hide full question" else "Read full question")
            }
        }
        val effects = replay.effectsAt(frame.revision)
        val claim = effects?.claim
        val attempt = effects?.usage?.lastOrNull { it.dispatchId == claim?.id }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ComponentGraph(nodes, connections, selected, { selected = it }, Modifier.weight(1f))
        }
        // Both views share one height budget so opening the question leaves the graph in place.
        Box(Modifier.fillMaxWidth().height(116.dp)) {
            if (questionOpen) {
                SelectionContainer(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Text(frame.question?.text.orEmpty())
                }
            } else Column(Modifier.fillMaxSize()) {
                DefaultButton(onClick = { timeline = !timeline }) { Text("Timeline") }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    if (effects == null) Text("Historical effects: unknown")
                    if (attempt?.outcome == DispatchOutcome.STARTED || attempt?.outcome == DispatchOutcome.UNCERTAIN) {
                        Text("Claim: ${attempt.outcome} · Effects unknown")
                    }
                    if (frame.blockingFeedbackIds.isNotEmpty()) {
                        Text("Blocking feedback: ${frame.blockingFeedbackIds.joinToString()}")
                    }
                    frame.terminalReason?.let { Text("Outcome reason: $it") }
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
                    val componentRole = replay.participants.keys.firstOrNull { nodeId(it) == component?.id }
                    val componentEvents = when {
                        component == null -> emptyList()
                        componentRole != null -> replay.componentEvents(componentRole, frame.revision)
                        component.id == "result" -> replay.revisions.take(index + 1).filter { step ->
                            step.transfers.any { it.kind == TransferKind.RESULT }
                        }
                        else -> replay.revisions.take(index + 1).filter { step ->
                            step.transfers.any { transfer ->
                                nodeId(transfer.from) == "unknown" ||
                                    (transfer.to?.let { nodeId(it) == "unknown" }
                                        ?: (transfer.kind != TransferKind.RESULT))
                            }
                        }
                    }.mapNotNull { it.event?.id }.toSet()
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
    }
}
