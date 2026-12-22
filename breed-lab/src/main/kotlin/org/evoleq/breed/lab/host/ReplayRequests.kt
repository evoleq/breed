package org.evoleq.breed.lab.host

/** Owned by the IDE thread. Each load owns its completion and rendered callbacks. */
internal class ReplayRequests(private val contentIsValid: () -> Boolean) {
    class Request(val sourceKey: String)

    private var current: Request? = null

    fun begin(sourceKey: String): Request = Request(sourceKey).also { current = it }

    fun clear() {
        current = null
    }

    fun ifCurrent(request: Request, effect: () -> Unit) {
        if (owns(request)) effect()
    }

    /** Reload begins the next request synchronously on the IDE thread. */
    fun refreshAction(request: Request, reload: () -> Unit): () -> Unit =
        { ifCurrent(request, reload) }

    fun owns(request: Request): Boolean = current === request && contentIsValid()
}

internal val ReplayRequests.Request.eventPreferenceKey: String
    get() = if (sourceKey.startsWith("external:")) {
        // Legacy external keys used ambiguous delimiters. Start with a fresh selection.
        "breed.replay.external.event.$sourceKey"
    } else {
        "breed.replay.event.$sourceKey"
    }
