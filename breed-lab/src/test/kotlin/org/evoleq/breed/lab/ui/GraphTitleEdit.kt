package org.evoleq.breed.lab.ui

import evoleq.toolkit.types.Option

internal enum class TitleOutcome { Accepted, Unchanged, InvalidTitle, MissingTarget, Unavailable, Stale, PublicationRejected }
internal sealed interface TitleTarget {
    data class Node(val key: PreviewKey) : TitleTarget
    data class Group(val target: GroupTitleTarget, val context: AssignmentContext) : TitleTarget
}
internal data class TitleToken(val serial: Long, val generation: Long, val target: TitleTarget) {
    constructor(serial: Long, generation: Long, key: PreviewKey) : this(serial, generation, TitleTarget.Node(key))
    fun copy(key: PreviewKey, serial: Long = this.serial, generation: Long = this.generation): TitleToken =
        TitleToken(serial, generation, TitleTarget.Node(key))
    val key: PreviewKey? get() = (target as? TitleTarget.Node)?.key
}
internal data class TitleOwner(
    val base: PreviewRevision? = null,
    val current: PreviewRevision? = null,
    val publication: PreviewPublication = PreviewPublication(),
    // External availability survives local restoration attempts; local failures do not poison it.
    val sourceFailure: PreviewPublicationFailure? = null,
    val sourceIdentity: Any? = null,
    val observed: PreviewRevision? = null,
    val generation: Long = 0,
    val serial: Long = 0,
    val active: TitleToken? = null,
)
internal data class TitleDecision(val owner: TitleOwner, val outcome: TitleOutcome)
/** External input is authoritative; rejected candidates retain the accepted facts and scene. */
internal fun observeTitleSource(owner: TitleOwner, identity: Any, revision: PreviewRevision, scope: String): TitleOwner {
    if (owner.sourceIdentity === identity && owner.observed == revision) return owner
    val publication = previewPublicationFlow(scope).evolve(owner.publication, revision).state
    val accepted = publication.failure == null
    return owner.copy(base = if (accepted) revision else owner.base,
        current = if (accepted) revision else owner.current, publication = publication, sourceFailure = publication.failure,
        sourceIdentity = identity, observed = revision, generation = owner.generation + 1, active = null)
}

internal fun beginTitle(owner: TitleOwner, key: PreviewKey, available: Boolean): TitleOwner {
    if (!available || owner.active != null || owner.publication.failure != null || owner.current == null ||
        key.kind != PreviewKind.Node || owner.current.facts.none { it.id == key.encoded() &&
            (it.value as? Option.Some<PreviewContent>)?.value is PreviewContent.Node }) return owner
    val token = TitleToken(owner.serial + 1, owner.generation, key)
    return owner.copy(serial = token.serial, active = token)
}

/** Pure command-free title decision. The existing publication Flow remains validation authority. */
internal fun applyTitle(owner: TitleOwner, token: TitleToken, text: String, available: Boolean, scope: String): TitleDecision {
    fun result(outcome: TitleOutcome) = TitleDecision(owner, outcome)
    if (owner.active != token || token.generation != owner.generation) return result(TitleOutcome.Stale)
    if (!available || owner.publication.failure != null) return TitleDecision(cancelTitle(owner), TitleOutcome.Unavailable)
    val revision = owner.current ?: return result(TitleOutcome.Unavailable)
    val key = token.key ?: return result(TitleOutcome.MissingTarget)
    if (key.graph != scope || key.kind != PreviewKind.Node) return result(TitleOutcome.MissingTarget)
    val row = revision.facts.singleOrNull { it.id == key.encoded() } ?: return result(TitleOutcome.MissingTarget)
    val node = (row.value as? Option.Some<PreviewContent>)?.value as? PreviewContent.Node ?: return result(TitleOutcome.MissingTarget)
    val title = normalizedGraphTitle(text) ?: return result(TitleOutcome.InvalidTitle)
    if (title == node.title) return TitleDecision(cancelTitle(owner), TitleOutcome.Unchanged)
    val candidate = revision.copy(facts = revision.facts.map {
        if (it.id == row.id) it.copy(value = Option.Some<PreviewContent>(node.copy(title = title))) else it
    })
    val publication = previewPublicationFlow(scope).evolve(owner.publication, candidate).state
    if (publication.failure != null) return result(TitleOutcome.PublicationRejected)
    return TitleDecision(owner.copy(current = candidate, publication = publication, active = null), TitleOutcome.Accepted)
}

/** Shared input rule only; stored legacy titles are never normalized by observation. */
internal fun normalizedGraphTitle(text: String): String? {
    val title = text.trim()
    return if (text.codePoints().anyMatch { Character.isISOControl(it) || it == 0x2028 || it == 0x2029 } ||
        title.codePointCount(0, title.length) !in 1..120) null else title
}

internal fun cancelTitle(owner: TitleOwner): TitleOwner = owner.copy(active = null)
internal fun resetTitles(owner: TitleOwner, scope: String): TitleOwner {
    val base = owner.base ?: return cancelTitle(owner)
    val restored = previewPublicationFlow(scope).evolve(owner.publication, base).state
    if (restored.failure != null) return owner.copy(publication = restored,
        generation = owner.generation + 1, active = null)
    // A rejected external source remains unavailable until a valid external recovery.
    return owner.copy(current = base, publication = restored.copy(failure = owner.sourceFailure),
        generation = owner.generation + 1, active = null)
}

/** Callback adapters share the owner's token; the buffer is never semantic state. */
internal fun openTitleFromMenu(owner: androidx.compose.runtime.MutableState<TitleOwner>, key: PreviewKey,
    available: Boolean, currentMenu: Boolean, initialize: (String) -> Unit) {
    if (!currentMenu) return
    val before = owner.value
    val next = beginTitle(before, key, available)
    val token = next.active ?: return
    if (token == before.active || token.key != key) return
    owner.value = next
    initialize(next.publication.scene!!.nodes.first { it.id == key.local }.title)
}

internal fun updateTitleField(owner: androidx.compose.runtime.MutableState<TitleOwner>, token: TitleToken,
    available: Boolean, update: () -> Unit) {
    if (owner.value.active != token) return
    if (!available) { owner.value = cancelTitle(owner.value); return }
    update()
}

@androidx.compose.runtime.Composable
internal fun maintainTitleAdmission(owner: androidx.compose.runtime.MutableState<TitleOwner>, available: Boolean) {
    androidx.compose.runtime.SideEffect {
        if (!available) owner.value = cancelTitle(owner.value)
    }
    androidx.compose.runtime.DisposableEffect(owner) {
        onDispose { owner.value = cancelTitle(owner.value) }
    }
}

/** Only this token may be revoked; rejected callbacks must not observe the source. */
private fun admitTitleCallback(owner: androidx.compose.runtime.MutableState<TitleOwner>, token: TitleToken,
    available: () -> Boolean): Boolean {
    if (owner.value.active != token || owner.value.generation != token.generation) return false
    if (!available()) {
        if (owner.value.active == token && owner.value.generation == token.generation)
            owner.value = cancelTitle(owner.value)
        return false
    }
    return owner.value.active == token && owner.value.generation == token.generation
}

/** Host callbacks authorize before observation, then revalidate after source synchronization. */
internal fun titleFieldCallback(owner: androidx.compose.runtime.MutableState<TitleOwner>, token: TitleToken,
    syncSource: () -> Unit, available: () -> Boolean, update: () -> Unit) {
    if (!admitTitleCallback(owner, token, available)) return
    syncSource()
    if (owner.value.active != token || owner.value.generation != token.generation) return
    updateTitleField(owner, token, available(), update)
}
internal fun titleOpenCallback(owner: androidx.compose.runtime.MutableState<TitleOwner>, key: PreviewKey,
    syncSource: () -> Unit, available: () -> Boolean, currentMenu: () -> Boolean, initialize: (String) -> Unit) {
    if (!currentMenu() || owner.value.active != null || !available()) return
    syncSource()
    openTitleFromMenu(owner, key, available(), currentMenu(), initialize)
}

/** Wired Apply adapter shares pre-observation admission with the field callback. */
internal fun titleApplyCallback(owner: androidx.compose.runtime.MutableState<TitleOwner>, token: TitleToken,
    text: String, scope: String, syncSource: () -> Unit, available: () -> Boolean,
    stale: () -> Unit, completed: (TitleDecision) -> Unit) {
    if (!admitTitleCallback(owner, token, available)) return
    syncSource()
    if (owner.value.active != token || owner.value.generation != token.generation) { stale(); return }
    val result = applyTitle(owner.value, token, text, available(), scope)
    owner.value = result.owner
    completed(result)
}
