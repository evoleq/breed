package org.evoleq.breed.lab.ui

import evoleq.toolkit.graph.TypedElement
import evoleq.toolkit.types.Option

/** One atomic read pair; stale pairs are drawable but never inspectable. */
internal data class DemoPreviewPublication(
    val pair: DemoPreviewResult.Accepted? = null,
    val stale: Boolean = false,
    val selection: GraphTarget? = null,
)

/** Reuse the canonical projection validator, including its failure ordering. */
private fun drawableDemo(pair: DemoPreviewResult.Accepted): Boolean {
    val projection = pair.projection
    if (projection.nodes.isEmpty() || projection.nodes.any { !it.position.x.isFinite() || !it.position.y.isFinite() }) return false
    val identities = previewIdentities(projection.snapshot) as? PreviewIdentities.Parsed ?: return false
    if (identities.roles.values.any { it.graph != DEMO_PREVIEW_SCOPE }) return false
    if (projection.nodes.map { it.id }.distinct().size != projection.nodes.size ||
        projection.edges.map { it.id }.distinct().size != projection.edges.size) return false
    val nodes = projection.nodes.associateBy { it.id }
    val edges = projection.edges.associateBy { it.id }
    val rows = projection.snapshot.elements().map { row ->
        val key = identities.roles.getValue(row.id)
        val content: PreviewContent = when (key.kind) {
            PreviewKind.Node -> nodes[key.local]?.let { PreviewContent.Node(it.title, it.kind, it.status) } ?: return false
            PreviewKind.Edge -> edges[key.local]?.let { PreviewContent.Edge(it.pending, it.bottom) } ?: return false
            PreviewKind.Label -> edges[key.local]?.let { PreviewContent.Label(it.label) } ?: return false
        }
        TypedElement(row.id, row.refs, Option.Some(content))
    }
    val checked = projectPreview(rows, nodes.mapValues { it.value.position }) as? PreviewCandidate.Accepted ?: return false
    if (checked.projection.nodes != projection.nodes || checked.projection.edges != projection.edges) return false
    val evidence = pair.evidence
    if (evidence.participants.map { it.componentId }.toSet() != nodes.keys ||
        evidence.participants.size != nodes.size || evidence.edges.size != edges.size) return false
    if (evidence.edges.map { it.id }.toSet() != edges.keys) return false
    if (evidence.edges.any { read -> edges[read.id]?.let {
        it.from != read.from || it.to != read.to || it.pending != (read.event is DemoEventRead.Pending)
    } != false }) return false
    val next = evidence.next
    return next == null || evidence.participants.singleOrNull { it.componentId == next.componentId }?.participant == next.participant
}

internal fun admitDemoPreview(previous: DemoPreviewPublication, result: DemoPreviewResult): DemoPreviewPublication =
    when {
        result is DemoPreviewResult.Accepted && drawableDemo(result) -> DemoPreviewPublication(result)
        previous.pair != null -> DemoPreviewPublication(previous.pair, stale = true)
        else -> DemoPreviewPublication()
    }

/** Effect-boundary owner. Synchronization revokes admission before off-EDT cleanup is scheduled. */
internal class DemoPreviewLifetime {
    internal class Token internal constructor(internal val source: Any, internal val generation: Long)
    private var generation = 0L
    private var observation = 0L
    private var current: Token? = null
    private var disposed = false
    @get:Synchronized
    var publication = DemoPreviewPublication()
        private set
    @Synchronized fun activate(source: Any): Token = replace(source)
    @Synchronized fun replace(source: Any): Token {
        current = null
        publication = DemoPreviewPublication()
        val token = Token(source, ++generation)
        if (!disposed) current = token
        return token
    }
    @Synchronized fun publish(token: Token, result: DemoPreviewResult): Boolean {
        if (!admits(token)) return false
        ++observation
        publication = admitDemoPreview(publication, result)
        return true
    }
    @Synchronized fun select(token: Token, key: PreviewKey?): Boolean {
        if (!admits(token) || publication.stale) return false
        val pair = publication.pair ?: return false
        if (key != null && key.graph != DEMO_PREVIEW_SCOPE) return false
        val target = when (key?.kind) {
            null -> null
            PreviewKind.Node -> if (pair.projection.nodes.any { it.id == key.local }) GraphTarget.Node(key.local) else return false
            PreviewKind.Edge -> if (pair.projection.edges.any { it.id == key.local }) GraphTarget.Edge(key.local) else return false
            PreviewKind.Label -> {
                val id = key.encoded()
                if (pair.projection.snapshot.elements().none { it.id == id }) return false
                pair.projection.labelTarget(key.local)
            }
        }
        publication = publication.copy(selection = target)
        return true
    }
    /** Pointer and focus closures bind an observation as well as a source session. */
    @Synchronized fun selectionAction(token: Token): DemoPreviewSelection {
        val captured = observation
        return DemoPreviewSelection { key -> selectObserved(token, captured, key) }
    }
    @Synchronized private fun selectObserved(token: Token, captured: Long, key: PreviewKey?) {
        if (observation == captured) select(token, key)
    }
    @Synchronized fun observationGeneration(): Long = observation
    @Synchronized fun viewportAction(token: Token?): DemoPreviewViewport {
        val captured = observation
        return DemoPreviewViewport { change -> viewportObserved(token, captured, change) }
    }
    @Synchronized private fun viewportObserved(token: Token?, captured: Long, change: () -> Unit) {
        // Admission and mutation share the disposal lock: no check-then-dispose race.
        if (token != null && admits(token) && observation == captured) change()
    }
    private fun admits(token: Token) = !disposed && current === token &&
        current?.source === token.source && current?.generation == token.generation
    @Synchronized fun deactivate() {
        current = null
        ++generation
        publication = DemoPreviewPublication()
    }
    @Synchronized fun dispose() { deactivate(); disposed = true }
}
