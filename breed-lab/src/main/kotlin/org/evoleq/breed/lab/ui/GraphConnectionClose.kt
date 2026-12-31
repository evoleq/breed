package org.evoleq.breed.lab.ui

/** Host callbacks retain ownership of popup state and the command-free connection flow. */
internal fun closeConnectionContext(dismiss: () -> Unit, reset: () -> Unit) {
    dismiss()
    reset()
}

internal data class ConnectionMenuOwner(val draft: ConnectionDraft? = null, val observed: DraftEdge? = null)
internal fun connectionMenuOwner(id: String, drafts: List<ConnectionDraft>, edges: List<DraftEdge>): ConnectionMenuOwner? {
    val draft = drafts.firstOrNull { "connection:${it.id}" == id }
    return if (draft != null) ConnectionMenuOwner(draft = draft)
    else if (id.startsWith("connection:")) null
    else edges.firstOrNull { it.id == id }?.let { ConnectionMenuOwner(observed = it) }
}
