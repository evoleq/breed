package org.evoleq.breed.lab.host

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Resource owner: one monitor orders acquisition, admission and small UI mutations. */
internal class ReplayRequests(private val contentIsValid: () -> Boolean) {
    class Request(val sourceKey: String, val number: Long, val captureId: String)
    class Interaction internal constructor(internal val request: Request?, internal val generation: Long)
    private enum class Activity { Active, Hidden, Disposed }
    private var activity = Activity.Hidden
    private var current: Request? = null
    private var sequence = 0L
    var generation by mutableStateOf(0L)
        private set

    val isActive: Boolean @Synchronized get() = activity == Activity.Active && contentIsValid()

    @Synchronized fun interaction(request: Request? = current): Interaction = Interaction(request, generation)
    @Synchronized fun setActive(active: Boolean) {
        if (activity == Activity.Disposed) return
        val next = if (active) Activity.Active else Activity.Hidden
        if (next != activity) { generation++; activity = next }
    }
    @Synchronized fun dispose() { generation++; activity = Activity.Disposed; current = null }
    @Synchronized fun admitted(token: Interaction?, effect: () -> Unit) {
        if (token != null && token.request === current && token.generation == generation &&
            activity == Activity.Active && contentIsValid()) effect()
    }
    @Synchronized fun nextObservation(token: Interaction?) {
        admitted(token) { generation++ }
    }
    fun action(token: Interaction?, effect: () -> Unit): () -> Unit = { admitted(token, effect) }
    @Synchronized fun begin(sourceKey: String): Request {
        generation++
        return Request(sourceKey, ++sequence, java.util.UUID.randomUUID().toString()).also { current = it }
    }
    @Synchronized fun clear() { generation++; current = null }
    @Synchronized fun ifCurrent(request: Request, effect: () -> Unit) { if (owns(request)) effect() }
    fun refreshAction(request: Request, reload: () -> Unit): () -> Unit = { ifCurrent(request, reload) }
    @Synchronized fun owns(request: Request): Boolean =
        activity != Activity.Disposed && current === request && contentIsValid()
}

internal val ReplayRequests.Request.eventPreferenceKey: String
    get() = if (sourceKey.startsWith("external:")) {
        // Legacy external keys used ambiguous delimiters. Start with a fresh selection.
        "breed.replay.external.event.$sourceKey"
    } else {
        "breed.replay.event.$sourceKey"
    }
