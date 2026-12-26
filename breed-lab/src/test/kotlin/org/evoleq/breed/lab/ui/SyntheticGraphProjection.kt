package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import evoleq.toolkit.graph.*
import evoleq.toolkit.graph.json.*
import evoleq.toolkit.types.Option

internal enum class PreviewKind { Node, Edge, Label }
internal data class PreviewKey(val graph: String, val kind: PreviewKind, val local: String) {
    fun encoded(): String = "${graph.length}:$graph${kind.name}:$local"
    companion object {
        /** Total parser for external identities; lengths count Kotlin UTF-16 code units. */
        fun parse(id: String): PreviewKeyResult {
            fun malformed() = PreviewKeyResult.Failure(PreviewKeyFailure.Malformed(id))
            val colon = id.indexOf(':')
            if (colon <= 0) return malformed()
            val lengthText = id.substring(0, colon)
            // Accept numeric aliases only far enough to classify them as noncanonical.
            val digits = lengthText.removePrefix("+")
            if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return malformed()
            val length = digits.toIntOrNull() ?: return malformed()
            val start = colon + 1
            if (length > id.length - start) return malformed()
            val end = start + length
            val separator = id.indexOf(':', end)
            if (separator < 0) return malformed()
            val kind = PreviewKind.entries.firstOrNull { it.name == id.substring(end, separator) }
                ?: return malformed()
            val key = PreviewKey(id.substring(start, end), kind, id.substring(separator + 1))
            return if (key.encoded() == id) PreviewKeyResult.Parsed(key)
                else PreviewKeyResult.Failure(PreviewKeyFailure.Noncanonical(id))
        }

        /** Convenience for trusted canonical keys only; external input must use parse. */
        fun decode(id: String): PreviewKey = when (val result = parse(id)) {
            is PreviewKeyResult.Parsed -> result.key
            is PreviewKeyResult.Failure -> error("Expected a trusted canonical preview key: ${result.problem}")
        }
    }
}
internal sealed interface PreviewKeyFailure {
    val identity: String
    data class Malformed(override val identity: String) : PreviewKeyFailure
    data class Noncanonical(override val identity: String) : PreviewKeyFailure
}
internal sealed interface PreviewKeyResult {
    data class Parsed(val key: PreviewKey) : PreviewKeyResult
    data class Failure(val problem: PreviewKeyFailure) : PreviewKeyResult
}

// ToolKit policy reasons carry the typed key error without a string transport adapter.
private sealed interface PreviewReadRejection {
    data class Key(val problem: PreviewKeyFailure) : PreviewReadRejection
    data class Policy(val reason: String) : PreviewReadRejection
}

internal fun previewId(kind: PreviewKind, local: String): String = PreviewKey("ui004-synthetic-process-v1", kind, local).encoded()

/** Immutable content only; references and geometry have separate owners. */
internal sealed interface PreviewContent {
    data class Node(val title: String, val kind: DraftKind, val status: String) : PreviewContent
    data class Edge(val pending: Boolean, val bottom: Boolean) : PreviewContent
    data class Label(val text: String) : PreviewContent
}
internal val syntheticGeometry: Map<String, Offset> = draftNodes.associate { it.id to it.position }
internal fun syntheticRows(): List<TypedElement<String, PreviewContent>> =
    draftNodes.map { TypedElement(previewId(PreviewKind.Node, it.id), value = Option.Some<PreviewContent>(PreviewContent.Node(it.title, it.kind, it.status))) } +
    draftEdges.flatMap { edge -> listOf(
        TypedElement(previewId(PreviewKind.Edge, edge.id), listOf(previewId(PreviewKind.Node, edge.from), previewId(PreviewKind.Node, edge.to)), Option.Some<PreviewContent>(PreviewContent.Edge(edge.pending, edge.bottom))),
        TypedElement(previewId(PreviewKind.Label, edge.id), listOf(previewId(PreviewKind.Edge, edge.id)), Option.Some<PreviewContent>(PreviewContent.Label(edge.label)))
    ) }

internal data class PreviewProjection(val snapshot: Snapshot, val nodes: List<DraftNode>, val edges: List<DraftEdge>) {
    private val graph = snapshot.elements().firstOrNull()?.let { PreviewKey.decode(it.id).graph }

    fun labelTarget(local: String): GraphTarget.Edge {
        val owner = snapshot[PreviewKey(checkNotNull(graph), PreviewKind.Label, local).encoded()]!!.single()
        return GraphTarget.Edge(PreviewKey.decode(owner).local)
    }
}
internal sealed interface PreviewCandidate {
    data class Accepted(val projection: PreviewProjection) : PreviewCandidate
    data class InvalidKey(val problem: PreviewKeyFailure) : PreviewCandidate
    data class Invalid(val problem: GraphProblem) : PreviewCandidate
    data class Rejected(val reason: String) : PreviewCandidate
    data class Unavailable(val identity: String) : PreviewCandidate
}

/** Breed endpoint and label interpretation, after ToolKit has established global closure. */
internal fun previewPolicy(facts: List<TypedElement<String, PreviewContent>>): SnapshotPolicy<String> = policy@{ snapshot ->
    // Derive roles from the same captured rows, only after duplicate identities were rejected.
    val roles = facts.associate { it.id to PreviewKey.decode(it.id) }
    val graph = roles.values.firstOrNull()?.graph
    val foreign = roles.entries.firstOrNull { it.value.graph != graph }
    if (foreign != null) return@policy GraphDecision.Rejected(foreign.key)
    val invalid = snapshot.elements().firstOrNull { row ->
        val key = roles.getValue(row.id)
        invalidPreviewRefs(row, key, roles)
    }
    if (invalid == null) GraphDecision.Accepted else GraphDecision.Rejected(invalid.id)
}

private sealed interface ProjectedPreviewRow {
    data class Node(val value: DraftNode) : ProjectedPreviewRow
    data class Edge(val value: DraftEdge) : ProjectedPreviewRow
}

private fun previewReadPolicy(selectedPolicy: SnapshotPolicy<String>?): SnapshotPolicy<PreviewReadRejection> = validation@{ snapshot ->
        val captured = snapshot.elements().map { TypedElement<String, PreviewContent>(it.id, it.refs) }
        val mandatoryPolicy = previewPolicy(captured)
        // ToolKit invokes policy only after structural validation, including ref closure.
        when (val problem = previewIdentityFailure(snapshot)) {
            is PreviewIdentityFailure.Key -> return@validation GraphDecision.Rejected(PreviewReadRejection.Key(problem.problem))
            is PreviewIdentityFailure.Scope -> return@validation GraphDecision.Rejected(PreviewReadRejection.Policy(problem.identity))
            null -> Unit
        }
        // Optional host policy can narrow acceptance, never bypass keys or graph scope.
        val decision = when (val mandatory = mandatoryPolicy(snapshot)) {
            is GraphDecision.Rejected -> mandatory
            GraphDecision.Accepted -> selectedPolicy?.invoke(snapshot) ?: GraphDecision.Accepted
        }
        when (decision) {
            is GraphDecision.Rejected -> GraphDecision.Rejected(PreviewReadRejection.Policy(decision.reason))
            GraphDecision.Accepted -> GraphDecision.Accepted
        }
    }

/** No catches: policy exceptions, cancellation and platform control flow propagate unchanged.
 * No storage, command sink or execution authority crosses this pure boundary.
 */
internal fun projectPreview(
    facts: List<TypedElement<String, PreviewContent>>,
    geometry: Map<String, Offset>,
    selectedPolicy: SnapshotPolicy<String>? = null,
): PreviewCandidate {
    val captured = facts.map { it.copy(refs = it.refs.toList()) }
    val policy = previewReadPolicy(selectedPolicy)
    val validated = createValidatedSnapshot(captured.map { Element(it.id, it.refs) }, policy)
    val snapshot = when (validated) {
        is ValidatedGraphResult.InvalidStructure -> return PreviewCandidate.Invalid(validated.problem)
        is ValidatedGraphResult.Rejected -> return when (val reason = validated.reason) {
            is PreviewReadRejection.Key -> PreviewCandidate.InvalidKey(reason.problem)
            is PreviewReadRejection.Policy -> PreviewCandidate.Rejected(reason.reason)
        }
        is ValidatedGraphResult.Success -> validated.value
    }
    val payloads = captured.mapNotNull { row -> when (val value = row.value) {
        Option.None -> null
        is Option.Some -> row.id to value.value
    } }.toMap()
    return projectBoundPreview(snapshot, payloads, geometry)
}

/** Shared rendering step; callers establish structure and current host acceptance before attachment. */
private fun projectBoundPreview(
    snapshot: Snapshot,
    payloads: Map<String, PreviewContent>,
    geometry: Map<String, Offset>,
): PreviewCandidate {
    val attached = when (val result = snapshot.withPayloads(payloads)) {
        is GraphResult.Failure -> return PreviewCandidate.Invalid(result.problem)
        is GraphResult.Success -> result.value
    }
    val content = attached.payloads()
    val projected = attached.snapshot.elements().mapNotNull { row ->
        val key = PreviewKey.decode(row.id)
        when (key.kind) {
            PreviewKind.Node -> {
                val value = content[row.id] as? PreviewContent.Node ?: return PreviewCandidate.Unavailable(row.id)
                val point = geometry[key.local] ?: return PreviewCandidate.Unavailable(row.id)
                ProjectedPreviewRow.Node(DraftNode(key.local, value.title, value.kind, value.status, point))
            }
            PreviewKind.Edge -> {
                val value = content[row.id] as? PreviewContent.Edge ?: return PreviewCandidate.Unavailable(row.id)
                val labelId = PreviewKey(key.graph, PreviewKind.Label, key.local).encoded()
                val label = content[labelId] as? PreviewContent.Label ?: return PreviewCandidate.Unavailable(labelId)
                // The endpoints come exclusively from the validated ordered references.
                ProjectedPreviewRow.Edge(previewDraftEdge(key, row.refs, value, label))
            }
            PreviewKind.Label -> {
                if (content[row.id] !is PreviewContent.Label) return PreviewCandidate.Unavailable(row.id)
                null
            }
        }
    }
    val nodes = projected.mapNotNull { (it as? ProjectedPreviewRow.Node)?.value }
    val edges = projected.mapNotNull { (it as? ProjectedPreviewRow.Edge)?.value }
    return PreviewCandidate.Accepted(PreviewProjection(snapshot, nodes, edges))
}

/** Atomic publication choice: unsuccessful candidates cannot replace the last good scene. */
internal fun retainPreview(previous: PreviewProjection?, candidate: PreviewCandidate): PreviewProjection? =
    when (candidate) {
        is PreviewCandidate.Accepted -> candidate.projection
        else -> previous
    }


internal sealed interface PreviewBindingFailure {
    data class Unknown(val identity: String) : PreviewBindingFailure
    data class Missing(val identity: String) : PreviewBindingFailure
    data class WrongKind(val identity: String, val expected: PreviewKind) : PreviewBindingFailure
}

internal sealed interface PreviewInterchangeResult {
    data class Success(val projection: PreviewProjection) : PreviewInterchangeResult
    data class DocumentFailure(val problem: GraphJsonProblem) : PreviewInterchangeResult
    data class ProjectionFailure(val candidate: PreviewCandidate) : PreviewInterchangeResult
    data class BindingFailure(val problem: PreviewBindingFailure) : PreviewInterchangeResult
}

/** Export only an accepted candidate's structure. No content or geometry enters the codec. */
internal fun PreviewCandidate.Accepted.encodePreviewGraphJson(): String = projection.snapshot.encodeGraphJson()

/**
 * In-memory composition: strict ToolKit decode -> current mandatory/host validation -> exact typed
 * bindings -> existing projection with external geometry. No fixture references, I/O or catches.
 * Acceptance is checked anew on every import; the wire carries no policy authority.
 */
internal fun importPreviewGraphJson(
    wire: String,
    bindings: Map<String, PreviewContent>,
    geometry: Map<String, Offset>,
    selectedPolicy: SnapshotPolicy<String>? = null,
): PreviewInterchangeResult {
    val snapshot = when (val decoded = decodeValidatedGraphJson(wire, previewReadPolicy(selectedPolicy))) {
        is ValidatedGraphJsonResult.Failure -> return PreviewInterchangeResult.DocumentFailure(decoded.problem)
        is ValidatedGraphJsonResult.Rejected -> return PreviewInterchangeResult.ProjectionFailure(when (val reason = decoded.reason) {
            is PreviewReadRejection.Key -> PreviewCandidate.InvalidKey(reason.problem)
            is PreviewReadRejection.Policy -> PreviewCandidate.Rejected(reason.reason)
        })
        is ValidatedGraphJsonResult.Success -> decoded.value
    }
    val content = bindings.toMap()
    val unknown = content.keys.firstOrNull { snapshot[it] == null }
    if (unknown != null) return PreviewInterchangeResult.BindingFailure(PreviewBindingFailure.Unknown(unknown))
    for (row in snapshot.elements()) {
        val value = content[row.id]
            ?: return PreviewInterchangeResult.BindingFailure(PreviewBindingFailure.Missing(row.id))
        val kind = PreviewKey.decode(row.id).kind
        val matches = previewContentMatches(kind, value)
        if (!matches) return PreviewInterchangeResult.BindingFailure(PreviewBindingFailure.WrongKind(row.id, kind))
    }
    return when (val candidate = projectBoundPreview(snapshot, content, geometry)) {
        is PreviewCandidate.Accepted -> PreviewInterchangeResult.Success(candidate.projection)
        else -> PreviewInterchangeResult.ProjectionFailure(candidate)
    }
}


/** Global identity evidence is shared by strict publication/import and local inspection. */
internal sealed interface PreviewIdentityFailure {
    data class Key(val problem: PreviewKeyFailure) : PreviewIdentityFailure
    data class Scope(val identity: String, val expected: String, val actual: String) : PreviewIdentityFailure
}

private fun previewIdentityFailure(snapshot: Snapshot): PreviewIdentityFailure? {
    val keys = snapshot.elements().map { row ->
        when (val parsed = PreviewKey.parse(row.id)) {
            is PreviewKeyResult.Failure -> return PreviewIdentityFailure.Key(parsed.problem)
            is PreviewKeyResult.Parsed -> row.id to parsed.key
        }
    }
    val graph = keys.firstOrNull()?.second?.graph ?: return null
    val foreign = keys.firstOrNull { it.second.graph != graph } ?: return null
    return PreviewIdentityFailure.Scope(foreign.first, graph, foreign.second.graph)
}

private fun invalidPreviewRefs(row: Element, key: PreviewKey, roles: Map<String, PreviewKey>): Boolean =
    when (key.kind) {
        PreviewKind.Node -> row.refs.isNotEmpty()
        PreviewKind.Edge -> row.refs.size != 2 || row.refs.any {
            val endpoint = roles.getValue(it)
            endpoint.kind != PreviewKind.Node || endpoint.graph != key.graph
        }
        PreviewKind.Label -> row.refs != listOf(PreviewKey(key.graph, PreviewKind.Edge, key.local).encoded())
    }

private fun previewContentMatches(kind: PreviewKind, value: PreviewContent): Boolean = when (kind) {
    PreviewKind.Node -> value is PreviewContent.Node
    PreviewKind.Edge -> value is PreviewContent.Edge
    PreviewKind.Label -> value is PreviewContent.Label
}

private fun previewDraftEdge(key: PreviewKey, refs: List<String>, value: PreviewContent.Edge, label: PreviewContent.Label) =
    DraftEdge(key.local, PreviewKey.decode(refs[0]).local, PreviewKey.decode(refs[1]).local, label.text, value.pending, value.bottom)

internal sealed interface PreviewEdgeRead {
    data class Success(val key: PreviewKey, val edge: DraftEdge) : PreviewEdgeRead
    data class InvalidStructure(val problem: GraphProblem) : PreviewEdgeRead
    data class InvalidIdentity(val problem: PreviewIdentityFailure) : PreviewEdgeRead
    data class ForeignSelection(val key: PreviewKey, val graph: String) : PreviewEdgeRead
    data class WrongSelectionKind(val key: PreviewKey) : PreviewEdgeRead
    data class Missing(val key: PreviewKey) : PreviewEdgeRead
    data class InvalidReferences(val key: PreviewKey) : PreviewEdgeRead
    data class InvalidPayload(val problem: PreviewBindingFailure) : PreviewEdgeRead
}

/**
 * Pure observation: global ToolKit closure and canonical single scope precede selection.
 * Domain validation is limited to the edge, its ordered endpoints and same-local owning label.
 * No geometry, publication, host authorization or execution capability participates.
 */
internal fun readPreviewEdge(facts: List<TypedElement<String, PreviewContent>>, key: PreviewKey): PreviewEdgeRead {
    val captured = facts.map { it.copy(refs = it.refs.toList()) }
    // ToolKit alone owns duplicate and dangling-reference detection, including disconnected rows.
    val validated = createValidatedSnapshot(captured.map { Element(it.id, it.refs) }, previewIdentityPolicy())
    val snapshot = when (validated) {
        is ValidatedGraphResult.InvalidStructure -> return PreviewEdgeRead.InvalidStructure(validated.problem)
        is ValidatedGraphResult.Rejected -> return PreviewEdgeRead.InvalidIdentity(validated.reason)
        is ValidatedGraphResult.Success -> validated.value
    }
    val elements = snapshot.elements().associateBy { it.id }
    val roles = elements.mapValues { PreviewKey.decode(it.key) }
    val graph = roles.values.firstOrNull()?.graph
    if (graph != null && key.graph != graph) return PreviewEdgeRead.ForeignSelection(key, graph)
    if (key.kind != PreviewKind.Edge) return PreviewEdgeRead.WrongSelectionKind(key)
    val edge = elements[key.encoded()] ?: return PreviewEdgeRead.Missing(key)
    if (invalidPreviewRefs(edge, key, roles)) return PreviewEdgeRead.InvalidReferences(key)
    val labelKey = key.copy(kind = PreviewKind.Label)
    val label = elements[labelKey.encoded()] ?: return PreviewEdgeRead.Missing(labelKey)
    val localRows = listOf(edge) + edge.refs.map { elements.getValue(it) } + label
    val payloads = captured.associateBy { it.id }
    for (row in localRows) {
        val rowKey = roles.getValue(row.id)
        if (invalidPreviewRefs(row, rowKey, roles)) return PreviewEdgeRead.InvalidReferences(rowKey)
        val value = when (val presence = payloads.getValue(row.id).value) {
            Option.None -> return PreviewEdgeRead.InvalidPayload(PreviewBindingFailure.Missing(row.id))
            is Option.Some -> presence.value
        }
        if (!previewContentMatches(rowKey.kind, value))
            return PreviewEdgeRead.InvalidPayload(PreviewBindingFailure.WrongKind(row.id, rowKey.kind))
    }
    val value = (payloads.getValue(edge.id).value as Option.Some<PreviewContent>).value as PreviewContent.Edge
    val text = (payloads.getValue(label.id).value as Option.Some<PreviewContent>).value as PreviewContent.Label
    return PreviewEdgeRead.Success(key, previewDraftEdge(key, edge.refs, value, text))
}

private fun previewIdentityPolicy(): SnapshotPolicy<PreviewIdentityFailure> = { snapshot ->
    when (val problem = previewIdentityFailure(snapshot)) {
        null -> GraphDecision.Accepted
        else -> GraphDecision.Rejected(problem)
    }
}
