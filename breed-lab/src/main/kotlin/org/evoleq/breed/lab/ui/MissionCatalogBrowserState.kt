package org.evoleq.breed.lab.ui

import androidx.compose.runtime.*
import org.evoleq.breed.lab.LocalMission
import org.evoleq.breed.lab.host.MissionCatalog
import org.evoleq.breed.lab.host.MissionGraphHost

/** Immutable display context only. Catalog and graph host retain all execution authority. */
internal data class MissionCatalogBrowserState(
    val generation: Long = -1,
    val display: MissionCatalogDisplayState = MissionCatalogDisplayState(),
    val removed: Set<MissionDisplayKey> = emptySet(),
    val ambiguous: Set<MissionDisplayKey> = emptySet(),
) {
    fun current(catalog: MissionCatalog): MissionCatalogBrowserState {
        if (catalog.busy || catalog.stale || generation == catalog.successfulGeneration) return this
        return reconcile(catalog.successfulGeneration, catalog.cards)
    }

    fun reconcile(successfulGeneration: Long, cards: List<LocalMission>): MissionCatalogBrowserState {
        if (generation == successfulGeneration) return this
        val result = display.reconcile(MissionDisplayListing.Success(
            cards.map { MissionDisplayKey(it.config, it.id) }))
        return MissionCatalogBrowserState(successfulGeneration, result.state, result.removed, result.ambiguous)
    }

    fun apply(intent: MissionDisplayIntent): MissionCatalogBrowserState = copy(display = display.apply(intent))

    fun openAction(catalog: MissionCatalog, host: MissionGraphHost, card: LocalMission,
                   select: (MissionDisplayIntent) -> Unit): (() -> Unit)? {
        val observation = catalog.observe(card) ?: return null
        val key = MissionDisplayKey(card.config, card.id)
        if (key !in display.keys) return null
        val open = host.openAction(card)
        val admitted = host.cardAction {
            if (catalog.current(observation)) {
                select(MissionDisplayIntent.Select(key))
                open()
            }
        }
        return { admitted(card) }
    }

    fun disclosureAction(catalog: MissionCatalog, host: MissionGraphHost, card: LocalMission,
                         update: (MissionDisplayIntent) -> Unit): (() -> Unit)? {
        val observation = catalog.observe(card) ?: return null
        val key = MissionDisplayKey(card.config, card.id)
        if (key !in display.keys) return null
        val admitted = host.cardAction {
            if (catalog.current(observation)) update(MissionDisplayIntent.ToggleDisclosure(key))
        }
        return { admitted(card) }
    }

    fun approvalAction(catalog: MissionCatalog, host: MissionGraphHost): (LocalMission) -> Unit {
        val approve = renderedMissionApproval(catalog, host)
        return { card ->
            if (MissionDisplayKey(card.config, card.id) in display.keys) approve(card)
        }
    }
}

/** Compose display lifetime only; IDE/host lifetime and admission remain with the host. */
@Composable
internal fun rememberMissionCatalogBrowserState(catalog: MissionCatalog, host: MissionGraphHost): MutableState<MissionCatalogBrowserState> {
    val owner = remember(catalog, host) { mutableStateOf(MissionCatalogBrowserState()) }
    DisposableEffect(catalog, host, owner) {
        var active = true
        val unsubscribe = catalog.onSuccessfulListing { generation, cards ->
            if (active) owner.value = owner.value.reconcile(generation, cards)
        }
        onDispose {
            active = false
            unsubscribe()
        }
    }
    return owner
}
