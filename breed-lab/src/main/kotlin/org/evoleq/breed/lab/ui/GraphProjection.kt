package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import evoleq.toolkit.graph.*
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

/** Immutable content only; references and geometry have separate owners. */
internal sealed interface PreviewContent {
    data class Node(val title: String, val kind: DraftKind, val status: String) : PreviewContent
    data class Edge(val pending: Boolean, val bottom: Boolean) : PreviewContent
    data class Label(val text: String) : PreviewContent
}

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
    val invalid = invalidPreviewRow(snapshot, roles)
    if (invalid == null) GraphDecision.Accepted else GraphDecision.Rejected(invalid.id)
}

private sealed interface ProjectedPreviewRow {
    data class Node(val value: DraftNode) : ProjectedPreviewRow
    data class Edge(val value: DraftEdge) : ProjectedPreviewRow
}

/** Structure is established by ToolKit before any host identity or domain interpretation. */
internal val previewStructureOnly: SnapshotPolicy<Nothing> = { GraphDecision.Accepted }

internal fun previewDomainFailure(
    snapshot: Snapshot,
    roles: Map<String, PreviewKey>,
    selectedPolicy: SnapshotPolicy<String>?,
): PreviewCandidate.Rejected? {
    val invalid = invalidPreviewRow(snapshot, roles)
    if (invalid != null) return PreviewCandidate.Rejected(invalid.id)
    return when (val decision = selectedPolicy?.invoke(snapshot) ?: GraphDecision.Accepted) {
        is GraphDecision.Rejected -> PreviewCandidate.Rejected(decision.reason)
        GraphDecision.Accepted -> null
    }
}

internal fun PreviewIdentityFailure.candidate(): PreviewCandidate = when (this) {
    is PreviewIdentityFailure.Key -> PreviewCandidate.InvalidKey(problem)
    is PreviewIdentityFailure.Scope -> PreviewCandidate.Rejected(identity)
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
    val validated = createValidatedSnapshot(captured.map { Element(it.id, it.refs) }, previewStructureOnly)
    val snapshot = when (validated) {
        is ValidatedGraphResult.InvalidStructure -> return PreviewCandidate.Invalid(validated.problem)
        is ValidatedGraphResult.Rejected -> return PreviewCandidate.Rejected(validated.reason)
        is ValidatedGraphResult.Success -> validated.value
    }
    val roles = when (val identities = previewIdentities(snapshot)) {
        is PreviewIdentities.Invalid -> return identities.problem.candidate()
        is PreviewIdentities.Parsed -> identities.roles
    }
    previewDomainFailure(snapshot, roles, selectedPolicy)?.let { return it }
    val payloads = captured.mapNotNull { row -> when (val value = row.value) {
        Option.None -> null
        is Option.Some -> row.id to value.value
    } }.toMap()
    return projectBoundPreview(snapshot, roles, payloads, geometry)
}

/** Shared rendering step; callers establish structure and current host acceptance before attachment. */
internal fun projectBoundPreview(
    snapshot: Snapshot,
    roles: Map<String, PreviewKey>,
    payloads: Map<String, PreviewContent>,
    geometry: Map<String, Offset>,
): PreviewCandidate {
    val attached = when (val result = snapshot.withPayloads(payloads)) {
        is GraphResult.Failure -> return PreviewCandidate.Invalid(result.problem)
        is GraphResult.Success -> result.value
    }
    val content = attached.payloads()
    val projected = attached.snapshot.elements().mapNotNull { row ->
        val key = roles.getValue(row.id)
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
                ProjectedPreviewRow.Edge(previewDraftEdge(key, row.refs, roles, value, label))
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

/** Global identity evidence is shared by strict publication/import and local inspection. */
internal sealed interface PreviewIdentityFailure {
    data class Key(val problem: PreviewKeyFailure) : PreviewIdentityFailure
    data class Scope(val identity: String, val expected: String, val actual: String) : PreviewIdentityFailure
}

internal sealed interface PreviewIdentities {
    data class Parsed(val roles: Map<String, PreviewKey>) : PreviewIdentities
    data class Invalid(val problem: PreviewIdentityFailure) : PreviewIdentities
}

/** Parse every ordered identity before checking scope, so a later key error wins. */
internal fun previewIdentities(snapshot: Snapshot): PreviewIdentities {
    val keys = snapshot.elements().map { row ->
        when (val parsed = PreviewKey.parse(row.id)) {
            is PreviewKeyResult.Failure -> return PreviewIdentities.Invalid(PreviewIdentityFailure.Key(parsed.problem))
            is PreviewKeyResult.Parsed -> row.id to parsed.key
        }
    }.toMap()
    val graph = keys.values.firstOrNull()?.graph
    val foreign = keys.entries.firstOrNull { it.value.graph != graph }
    return if (foreign == null) PreviewIdentities.Parsed(keys)
        else PreviewIdentities.Invalid(PreviewIdentityFailure.Scope(foreign.key, checkNotNull(graph), foreign.value.graph))
}

private fun invalidPreviewRow(snapshot: Snapshot, roles: Map<String, PreviewKey>): Element? =
    snapshot.elements().firstOrNull { invalidPreviewRefs(it, roles.getValue(it.id), roles) }

internal fun invalidPreviewRefs(row: Element, key: PreviewKey, roles: Map<String, PreviewKey>): Boolean =
    when (key.kind) {
        PreviewKind.Node -> row.refs.isNotEmpty()
        PreviewKind.Edge -> row.refs.size != 2 || row.refs.any {
            val endpoint = roles.getValue(it)
            endpoint.kind != PreviewKind.Node || endpoint.graph != key.graph
        }
        PreviewKind.Label -> row.refs != listOf(PreviewKey(key.graph, PreviewKind.Edge, key.local).encoded())
    }

internal fun previewDraftEdge(
    key: PreviewKey, refs: List<String>, roles: Map<String, PreviewKey>,
    value: PreviewContent.Edge, label: PreviewContent.Label,
) = DraftEdge(key.local, roles.getValue(refs[0]).local, roles.getValue(refs[1]).local, label.text, value.pending, value.bottom)
