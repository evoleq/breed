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
    acquisition: ReplayAcquisition? = null,
    hostGeneration: Long = 0,
    hostEnabled: Boolean = true,
    admit: (() -> Unit) -> Unit = { it() },
    observationChanged: () -> Unit = {},
    selectEvent: (ReplaySelection) -> Unit,
) {
    var sharedGraph by remember(replay) { mutableStateOf(false) }
    var observation by remember(replay) { mutableStateOf(0L) }
    var selected by remember(replay, selection, sharedGraph) { mutableStateOf<GraphSelection<GraphEndpoint, GraphEdgeId>?>(null) }
    var timeline by remember { mutableStateOf(false) }
    val position = replay.position(selection)
    val framePosition = position as? ReplayPosition.Frame
    val graph = remember(replay, framePosition?.index) {
        framePosition?.let { replay.graphThrough(replay.revisions[it.index].revision) }
    }
    val localCapture = remember(replay, sourceLabel) { java.util.UUID.randomUUID().toString() }
    val acquired = acquisition ?: ReplayAcquisition("showcase", sourceLabel,
        replay.snapshot.state.mission, localCapture, 1, 0)
    val lastPair = remember(acquired.copy(observation = 0)) { arrayOfNulls<ReplayFrameResult.Accepted>(1) }
    val interaction = remember(replay, selection, sharedGraph, acquired, observation, hostGeneration, hostEnabled) {
        val observed = acquired.copy(observation = observation)
        val resolved = resolveReplayFrame(replay, selection, observed)
        val result = if (sharedGraph && resolved is ReplayFrameResolution.Resolved) {
            val frameGraph = replay.graphThrough(replay.revisions[resolved.position.index].revision)
            projectReplayFrame(resolved, replayPresentationGeometry(frameGraph.nodes.map { it.id }, frameGraph.edges.map { it.id }))
        } else ReplayFrameResult.Unavailable(ReplayFrameUnavailable.MissingFrame)
        val revision = (resolved as? ReplayFrameResolution.Resolved)?.let { replay.revisions.getOrNull(it.position.index)?.revision }
        val publication = replayPublication(lastPair[0], observed, revision, result)
        val pair = when (publication) {
            is ReplayPublication.Fresh -> publication.pair.also { lastPair[0] = it }
            is ReplayPublication.Stale -> publication.pair
            is ReplayPublication.Unavailable -> null
        }
        ReplayGraphInteraction(pair, publication, admit, hostEnabled)
    }
    val classicViewportAdmission = remember(interaction) { interaction::apply }
    DisposableEffect(interaction) { onDispose { interaction.revoke() } }
    val navigation = ReplayNavigation(interaction,
        { selected = null; observation++ }, selectEvent, refresh)
    fun navigate(event: ReplaySelection) = navigation.navigate(event)
    fun reload() = navigation.reload()
    if (position is ReplayPosition.Invalidated) {
        Column(Modifier.padding(8.dp)) {
            Text("Saved event is no longer available: ${position.event.id}", maxLines = 2)
            DefaultButton(onClick = navigation::reload) { Text("Refresh replay") }
            DefaultButton(onClick = { navigation.navigate(ReplaySelection.Origin) }) { Text("Go to origin") }
            DefaultButton(onClick = { navigation.navigate(ReplaySelection.Latest) }) { Text("Go to latest") }
        }
        return
    }
    val index = (position as ReplayPosition.Frame).index
    val frame = replay.revisions[index]
    val frameGraph = requireNotNull(graph)
    val actor = frame.phase.actor
    val responsible = when {
        actor == null -> "Terminal"
        else -> replay.participants[actor]?.id ?: "Unknown ($actor)"
    }
    val labels = frameGraph.nodes.associate { it.id to it.label }
    val current = actor?.let(replay::endpoint) ?: GraphEndpoint.Result
    val nodes = frameGraph.nodes.mapIndexed { i, (id, label) ->
        GraphNode(id, if (id == current) "Current · $label" else label, (i + .5f) / frameGraph.nodes.size)
    }
    val connections = frameGraph.edges.map { (id, events) ->
        GraphConnection(id, id.from, id.to,
            "${labels.getValue(id.from)} → ${labels.getValue(id.to)} · Observed ${id.kind} ×${events.size}",
            showEndpoints = false)
    }
    var questionOpen by remember(frame.question) { mutableStateOf(false) }
    val questionAction = remember { FocusRequester() }
    fun visit(i: Int) = navigate(replay.revisions[i].event?.let { ReplaySelection.AcceptedEvent(it.id) } ?: ReplaySelection.Origin)
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultButton(modifier = Modifier.testTag("replay-prev"), onClick = { visit(index - 1) }, enabled = index > 0) { Text("Prev") }
            DefaultButton(modifier = Modifier.testTag("replay-next"), onClick = { visit(index + 1) }, enabled = index < replay.revisions.lastIndex) { Text("Next") }
            DefaultButton(modifier = Modifier.testTag("replay-refresh"), onClick = ::reload) { Text("Refresh replay") }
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
        DefaultButton(onClick = { handoff?.let(::navigate) }, enabled = handoff != null) {
            Text(if (handoff == null) "No preceding handoff" else "Go to last handoff")
        }
        frame.question?.let { question ->
            Text("Pending question: ${question.text}", maxLines = 2, overflow = TextOverflow.Ellipsis)
            DefaultButton(modifier = Modifier.focusRequester(questionAction).testTag("replay-question"),
                onClick = {
                    interaction.apply { questionOpen = !questionOpen; questionAction.requestFocus() }
                }) {
                Text(if (questionOpen) "Hide full question" else "Read full question")
            }
        }
        val effects = replay.effectsAt(frame.revision)
        val claim = effects?.claim
        val attempt = effects?.usage?.lastOrNull { it.dispatchId == claim?.id }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultButton(onClick = {
                interaction.apply {
                    interaction.revoke(); selected = null; observation++; sharedGraph = !sharedGraph; observationChanged()
                }
            }) { Text(if (sharedGraph) "Classic graph" else "Shared graph (opt in)") }
            if (sharedGraph) ReplayGraphSlot(interaction, Modifier.weight(1f))
            else ComponentGraph(nodes, connections, selected, { value -> interaction.apply { selected = value } },
                Modifier.weight(1f), viewportAdmission = classicViewportAdmission)
        }
        // Both views share one height budget so opening the question leaves the graph in place.
        Box(Modifier.fillMaxWidth().height(116.dp)) {
            if (questionOpen) {
                SelectionContainer(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Text(frame.question?.text.orEmpty())
                }
            } else Column(Modifier.fillMaxSize()) {
                DefaultButton(onClick = { interaction.apply { timeline = !timeline } }) { Text("Timeline") }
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
                        is GraphSelection.Edge -> frameGraph.edges.firstOrNull { it.id == selection.id }?.eventIds.orEmpty()
                        is GraphSelection.Node -> frameGraph.edges.filter { it.id.touches(selection.id) }.flatMap { it.eventIds }
                        null -> emptyList()
                    }.toSet()
                    if (selection is GraphSelection.Node) {
                        nodes.firstOrNull { it.id == selection.id }?.let { Text(it.label) }
                    }
                    val sharedRead = interaction.selected?.takeIf { interaction.publication is ReplayPublication.Fresh }?.let { target -> interaction.pair?.let { inspectReplayTarget(it, target) } }
                    if (sharedGraph) {
                        Text("Prefix: r${frame.revision} · Selected: ${interaction.selected ?: "none"}")
                        interaction.selected?.let { target ->
                            val projection = interaction.pair?.projection
                            Text(when (target) {
                                is GraphTarget.Edge -> projection?.edges?.firstOrNull { it.id == target.id }?.label.orEmpty()
                                is GraphTarget.Node -> projection?.nodes?.firstOrNull { it.id == target.id }?.title.orEmpty()
                                else -> ""
                            })
                        }
                    }
                    val sharedIds = (sharedRead as? ReplayInspection.Present)?.events?.mapNotNull { it.event?.id }?.toSet().orEmpty()
                    for (step in replay.timelineAt(frame.revision)) {
                        val event = step.event
                        val actedHere = selection is GraphSelection.Node && selection.id is GraphEndpoint.Role &&
                            event?.participant?.let { replay.endpoint(it.role) } == selection.id
                        if (timeline || (if (sharedGraph) event?.id in sharedIds else event?.id in eventIds || actedHere)) {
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
