package org.evoleq.breed.lab.host

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intellij.openapi.diagnostic.ControlFlowException
import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Flow
import org.evoleq.breed.lab.LocalMission
import org.evoleq.breed.lab.ReplayProjection
import org.evoleq.breed.lab.ui.*
import java.util.concurrent.CancellationException

internal sealed interface MissionGraphState {
    data object Cards : MissionGraphState
    data object CatalogChanged : MissionGraphState
    data class CatalogInvalidated(val selection: MissionGraphSelection, val capturedRevision: Long?) : MissionGraphState
    data class Loading(val selection: MissionGraphSelection) : MissionGraphState
    data class Captured(val result: MissionGraphResult, val selection: MissionGraphSelection? = null,
        val capturedRevision: Long? = null) : MissionGraphState
    data class Unavailable(val selection: MissionGraphSelection, val message: String) : MissionGraphState
}

private sealed interface MissionGraphEvent {
    data class Start(val selection: MissionGraphSelection) : MissionGraphEvent
    data class Complete(val result: MissionGraphResult, val selection: MissionGraphSelection,
        val capturedRevision: Long? = null) : MissionGraphEvent
    data class Failed(val selection: MissionGraphSelection, val message: String) : MissionGraphEvent
    data class Reset(val state: MissionGraphState) : MissionGraphEvent
}
private data class CaptureMissionGraph(val selection: MissionGraphSelection)

/** Pure ordered evolution: Loading is published before its sole capture command is interpreted. */
private fun missionGraphFlow() = Flow<MissionGraphState, MissionGraphEvent, CaptureMissionGraph> {
    on<MissionGraphEvent.Start> { _, event ->
        Evolve(MissionGraphState.Loading(event.selection), CaptureMissionGraph(event.selection))
    }
    on<MissionGraphEvent.Complete> { _, event ->
        val revision = event.capturedRevision ?: when (val result = event.result) {
            is MissionGraphResult.Ready -> result.publication.pair.key.revision
            is MissionGraphResult.Conflict -> result.capturedRevision
            is MissionGraphResult.ProjectionFailed -> result.capturedRevision
            is MissionGraphResult.Unavailable -> null
        }
        Evolve(MissionGraphState.Captured(event.result, event.selection, revision))
    }
    on<MissionGraphEvent.Failed> { _, event -> Evolve(MissionGraphState.Unavailable(event.selection, event.message)) }
    on<MissionGraphEvent.Reset> { _, event -> Evolve(event.state) }
}

/** Owner-thread controller. Only the adapter supplies source reads, worker and owner-thread queues.
 * Hidden acquisition ownership is deliberately independent of active callback admission.
 * There is no approval, execution, persistence or alternate source-reading capability here.
 */
internal class MissionGraphHost(
    private val catalog: MissionCatalog,
    contentIsValid: () -> Boolean,
    private val capture: (LocalMission) -> ReplayProjection,
    private val background: (() -> Unit) -> (() -> Unit),
    private val publish: (() -> Unit) -> Unit,
) {
    private val requests = ReplayRequests(contentIsValid)
    private val flow = missionGraphFlow()
    private var cancel: (() -> Unit)? = null
    private var observed: MissionCatalog.Observation? = null
    private data class Blocked(val observation: MissionCatalog.Observation, val conflict: MissionGraphResult.Conflict)
    private val conflicts = mutableListOf<Blocked>()
    @Volatile private var disposalRequested = false
    private var cleanedUp = false
    private val detach = catalog.onLoadStart {
        if (disposalRequested) return@onLoadStart
        val invalidated = when (val previous = state) {
            is MissionGraphState.Loading -> MissionGraphState.CatalogInvalidated(previous.selection, null)
            is MissionGraphState.Unavailable -> MissionGraphState.CatalogInvalidated(previous.selection, null)
            is MissionGraphState.Captured -> previous.selection?.let {
                MissionGraphState.CatalogInvalidated(it, previous.capturedRevision)
            } ?: MissionGraphState.CatalogChanged
            MissionGraphState.Cards -> MissionGraphState.Cards
            is MissionGraphState.CatalogInvalidated -> previous
            else -> MissionGraphState.CatalogChanged
        }
        clearOwnership()
        evolve(MissionGraphEvent.Reset(invalidated))
    }
    var state by mutableStateOf<MissionGraphState>(MissionGraphState.Cards)
        private set
    val interactionGeneration: Long get() = requests.generation
    val isActive: Boolean get() = requests.isActive

    fun setActive(active: Boolean) = requests.setActive(active)

    /** Captures BOTH the rendered catalog observation and current active admission. */
    fun openAction(card: LocalMission): () -> Unit {
        val observation = catalog.observe(card)
        return requests.action(requests.interaction()) {
            if (observation != null && catalog.current(observation)) start(observation)
        }
    }
    fun refreshAction(): () -> Unit {
        val observation = observed
        return action { if (observation != null && catalog.current(observation)) start(observation) }
    }
    fun backAction(): () -> Unit = action {
        clearOwnership() // Revocation precedes restoring the cards; no catalog read.
        evolve(MissionGraphEvent.Reset(MissionGraphState.Cards))
    }
    fun action(effect: () -> Unit): () -> Unit = requests.action(requests.interaction(), effect)

    /** Captures the rendered Cards admission; catalog capabilities keep their own checks. */
    fun cardAction(effect: (LocalMission) -> Unit): (LocalMission) -> Unit {
        val token = requests.interaction()
        val renderedState = state
        return { card ->
            requests.admitted(token) {
                if (renderedState == MissionGraphState.Cards && state == renderedState) effect(card)
            }
        }
    }

    private fun clearOwnership() {
        requests.clear()
        observed = null
        val previous = cancel
        cancel = null
        previous?.invoke()
    }
    private fun start(observation: MissionCatalog.Observation) {
        clearOwnership()
        observed = observation
        val card = observation.card
        val selection = MissionGraphSelection("local", card.config.toString(), card.id,
            requireNotNull(card.revision), observation.generation)
        // Identity membership, not source equality alone, scopes retained conflicts.
        conflicts.removeAll { it.observation.generation < observation.generation }
        val blocked = conflicts.firstOrNull {
            it.observation.card === card && it.observation.generation == observation.generation
        }
        if (blocked != null) {
            evolve(MissionGraphEvent.Complete(MissionGraphResult.Unavailable(MissionGraphFailure.CatalogRefreshRequired),
                selection, blocked.conflict.capturedRevision))
            return
        }
        val request = requests.begin("local:${selection.sourceId}:${selection.mission}")
        evolve(MissionGraphEvent.Start(selection)) { command ->
            val acquisition = ReplayAcquisition(selection.sourceNamespace, selection.sourceId,
                selection.mission, request.captureId, request.number, selection.catalogObservation)
            cancel = background {
                val outcome = try {
                    Result.success(missionGraph(command.selection, acquisition, capture(card)))
                } catch (failure: Exception) {
                    // IDEA and coroutine cancellation must retain their platform control flow.
                    if (failure is ControlFlowException || failure is CancellationException) throw failure
                    Result.failure(failure)
                }
                publish {
                    requests.ifCurrent(request) {
                        if (observed === observation && catalog.current(observation)) {
                            cancel = null
                            outcome.onSuccess { result ->
                                if (result is MissionGraphResult.Conflict) conflicts += Blocked(observation, result)
                                evolve(MissionGraphEvent.Complete(result, selection))
                            }.onFailure { failure ->
                                evolve(MissionGraphEvent.Failed(selection,
                                    "Mission graph unavailable: ${failure.message ?: failure.javaClass.simpleName}"))
                            }
                        }
                    }
                }
            }
        }
    }
    private fun evolve(event: MissionGraphEvent, effect: (CaptureMissionGraph) -> Unit = {}) = synchronized(requests) {
        if (disposalRequested) return@synchronized
        val next = flow.evolve(state, event)
        state = next.state
        next.commands.forEach(effect)
    }
    /** May run off owner: only the request monitor and admission flag are touched. */
    fun revokeDisposal() = synchronized(requests) {
        if (!disposalRequested) {
            disposalRequested = true
            requests.dispose()
        }
    }

    /** Owner queue only, serialized with catalog notification and capture publication. */
    fun cleanupDisposed() {
        revokeDisposal()
        if (cleanedUp) return
        cleanedUp = true
        observed = null
        val previous = cancel
        cancel = null
        previous?.invoke()
        detach()
        conflicts.clear()
        state = MissionGraphState.Cards
    }

    fun dispose() {
        revokeDisposal()
        publish { cleanupDisposed() }
    }
}
