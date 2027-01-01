package org.evoleq.breed.lab.host

/** IDEA content lifetime effects; owner serializes cleanup, later reconciles a vetoed query. */
internal class ContentLifetime(
    private val owner: (() -> Unit) -> Unit,
    private val later: (() -> Unit) -> Unit,
    private val setActive: (Boolean) -> Unit,
    private val revoke: () -> Unit,
    private val cleanup: () -> Unit,
) {
    @Volatile var disposed = false
        private set

    fun removalQuery(reconcile: () -> Unit) {
        setActive(false)
        later(reconcile)
    }

    fun removed() = terminate()
    fun dispose() = terminate()

    /** May run off owner: revoke before any queued listener, cancellation or state mutation. */
    @Synchronized private fun terminate() {
        if (disposed) return
        disposed = true
        revoke()
        owner(cleanup)
    }
}
