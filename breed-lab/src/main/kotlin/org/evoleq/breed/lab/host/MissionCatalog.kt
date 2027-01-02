package org.evoleq.breed.lab.host

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.evoleq.breed.lab.LocalMission

/** Owner-thread state. Background work publishes its result back through the host. */
internal class MissionCatalog(
    private val hasProject: Boolean,
    private val read: () -> List<LocalMission>,
    private val approve: (LocalMission) -> String,
    private val background: (() -> Unit) -> Unit,
    private val publish: (() -> Unit) -> Unit,
) {
    var cards by mutableStateOf(emptyList<LocalMission>())
        private set
    private var readError by mutableStateOf<String?>(null)
    private var approvalNotice by mutableStateOf<String?>(null)
    private var generation by mutableStateOf(0L)
    val stale: Boolean get() = readError != null
    val message: String?
        get() = listOfNotNull(approvalNotice, readError).joinToString("\n").ifEmpty { null }

    var busy by mutableStateOf(false)
        private set

    class Observation internal constructor(val card: LocalMission, val generation: Long)
    val successfulGeneration: Long get() = generation
    private val loadListeners = mutableSetOf<() -> Unit>()
    fun observe(card: LocalMission): Observation? =
        if (!busy && !stale && cards.any { it === card } && card.error == null &&
            card.id.isNotBlank() && card.revision != null && card.revision >= 0)
            Observation(card, generation) else null
    fun current(observation: Observation): Boolean =
        observation.generation == generation && observe(observation.card) != null
    fun onLoadStart(listener: () -> Unit): () -> Unit {
        loadListeners += listener
        return { loadListeners -= listener }
    }

    private val successListeners = mutableSetOf<(Long, List<LocalMission>) -> Unit>()

    /** Owner-thread delivery of each success, plus the latest success on subscription.
     * Failed reads publish no event. The subscriber owns the returned cleanup. */
    fun onSuccessfulListing(listener: (Long, List<LocalMission>) -> Unit): () -> Unit {
        successListeners += listener
        if (generation > 0) listener(generation, cards)
        return { successListeners -= listener }
    }

    fun refresh() = load()

    fun approvalAction(): (LocalMission) -> Unit {
        val renderedGeneration = generation
        return { card ->
            if (!busy && !stale && generation == renderedGeneration &&
                cards.any { it === card } && card.error == null && card.approvalTarget != null
            ) {
                load(card)
            }
        }
    }

    private fun load(card: LocalMission? = null) {
        if (busy) return
        if (!hasProject) {
            readError = "Open a local project to inspect Breed missions."
            return
        }
        busy = true
        // Busy revokes observations before listeners clear pending graph ownership.
        loadListeners.toList().forEach { it() }
        background {
            val outcome = card?.let {
                runCatching { approve(it) }.getOrElse { failure ->
                    "Approval outcome unknown: ${failure.message ?: failure.javaClass.simpleName}"
                }
            }
            val listing = runCatching { read() }
            publish {
                if (outcome != null) approvalNotice = outcome
                listing.onSuccess {
                    cards = it
                    generation++
                    readError = null
                    successListeners.toList().forEach { listener -> listener(generation, cards) }
                }.onFailure {
                    readError = "Could not read local missions: ${it.message ?: it.javaClass.simpleName}"
                }
                busy = false
            }
        }
    }
}
