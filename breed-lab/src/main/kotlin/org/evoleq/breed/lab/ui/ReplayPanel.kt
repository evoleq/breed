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
import org.evoleq.breed.lab.GraphConnection
import org.evoleq.breed.lab.GraphEndpoint
import org.evoleq.breed.lab.GraphEdgeId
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
    var selected by remember { mutableStateOf<GraphSelection<GraphEndpoint, GraphEdgeId>?>(null) }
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
    val graph = remember(replay, index) { replay.graphThrough(frame.revision) }
    val actor = frame.phase.actor
    val responsible = when {
        actor == null -> "Terminal"
        else -> replay.participants[actor]?.id ?: "Unknown ($actor)"
    }
    val labels = graph.nodes.associate { it.id to it.label }
    val current = actor?.let(replay::endpoint) ?: GraphEndpoint.Result
    val nodes = graph.nodes.mapIndexed { i, (id, label) ->
        GraphNode(id, if (id == current) "Current · $label" else label, (i + .5f) / graph.nodes.size)
    }
    val connections = graph.edges.map { (id, events) ->
        GraphConnection(id, id.from, id.to,
            "${labels.getValue(id.from)} → ${labels.getValue(id.to)} · Observed ${id.kind} ×${events.size}",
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
                    val selection = selected
                    val eventIds = when (selection) {
                        is GraphSelection.Edge -> graph.edges.firstOrNull { it.id == selection.id }?.eventIds.orEmpty()
                        is GraphSelection.Node -> graph.edges.filter { it.id.touches(selection.id) }.flatMap { it.eventIds }
                        null -> emptyList()
                    }.toSet()
                    if (selection is GraphSelection.Node) {
                        nodes.firstOrNull { it.id == selection.id }?.let { Text(it.label) }
                    }
                    for (step in replay.timelineAt(frame.revision)) {
                        val event = step.event
                        val actedHere = selection is GraphSelection.Node && selection.id is GraphEndpoint.Role &&
                            event?.participant?.let { replay.endpoint(it.role) } == selection.id
                        if (timeline || event?.id in eventIds || actedHere) {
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
