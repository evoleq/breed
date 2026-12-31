package org.evoleq.breed.lab.ui

import org.evoleq.breed.lab.ReplaySelection

/** Callback composition shared by recovery and ordinary frame navigation. */
internal class ReplayNavigation(
    private val interaction: ReplayGraphInteraction,
    private val beforeTransition: () -> Unit,
    private val selectEvent: (ReplaySelection) -> Unit,
    private val refresh: () -> Unit,
) {
    fun navigate(event: ReplaySelection) {
        interaction.apply {
            interaction.revoke(); beforeTransition(); selectEvent(event)
        }
    }
    fun reload() {
        interaction.apply {
            interaction.revoke(); beforeTransition(); refresh()
        }
    }
}
