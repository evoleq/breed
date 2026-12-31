package org.evoleq.breed.lab.ui

/** Window effects stay outside the state monitor; no mission or execution capability. */
internal interface LocalEditorWindow {
    fun focus()
    fun requestClose()
}

internal class LocalEditorWindowOwner(
    private val launch: (opened: (LocalEditorWindow) -> Unit, ended: () -> Unit) -> Unit,
) {
    private sealed interface State {
        data object Idle : State
        data class Opening(val id: Long) : State
        data class Open(val id: Long, val window: LocalEditorWindow) : State
        data object Disposed : State
    }
    private val monitor = Any()
    private var state: State = State.Idle
    private var sequence = 0L

    fun open() {
        val effect: () -> Unit = synchronized(monitor) {
            when (val current = state) {
                State.Disposed, is State.Opening -> ({})
                is State.Open -> ({ current.window.focus() })
                State.Idle -> {
                    val id = ++sequence
                    state = State.Opening(id)
                    ({
                        try { launch({ ready(id, it) }, { ended(id) }) }
                        catch (failure: Exception) { ended(id); throw failure }
                    })
                }
            }
        }
        effect()
    }

    private fun ready(id: Long, window: LocalEditorWindow) {
        val accepted = synchronized(monitor) {
            if (state == State.Opening(id)) { state = State.Open(id, window); true } else false
        }
        if (!accepted) window.requestClose()
    }

    private fun ended(id: Long) = synchronized(monitor) {
        val matches = when (val current = state) {
            is State.Opening -> current.id == id
            is State.Open -> current.id == id
            else -> false
        }
        if (matches) state = State.Idle
    }

    fun dispose() {
        val window = synchronized(monitor) {
            val previous = state
            state = State.Disposed
            (previous as? State.Open)?.window
        }
        window?.requestClose()
    }
}
