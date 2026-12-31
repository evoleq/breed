package org.evoleq.breed.lab.ui

import org.evoleq.breed.lab.ReplaySelection
import kotlin.test.*

class ReplayNavigationTest {
    @Test fun retainedRecoveryActionsCannotNavigateOrRefreshAfterRecovery() {
        val interaction = ReplayGraphInteraction(null)
        val events = mutableListOf<ReplaySelection>()
        var refreshes = 0
        var transitions = 0
        lateinit var callbacks: ReplayNavigation
        callbacks = ReplayNavigation(interaction, { transitions++ }, { event ->
            events += event
            // Reentrant delivery during the external callback must already be revoked.
            if (events.size == 1) callbacks.navigate(ReplaySelection.Latest)
        }, { refreshes++ })
        callbacks.navigate(ReplaySelection.Origin)
        callbacks.navigate(ReplaySelection.Latest)
        callbacks.reload()
        assertEquals(listOf<ReplaySelection>(ReplaySelection.Origin), events)
        assertEquals(1, transitions)
        assertEquals(0, refreshes)
        val nextFrame = ReplayNavigation(ReplayGraphInteraction(null), { transitions++ }, { events += it }, { refreshes++ })
        val anotherEvent = ReplaySelection.AcceptedEvent("ask-0")
        nextFrame.navigate(anotherEvent)
        callbacks.navigate(ReplaySelection.Latest)
        callbacks.reload()
        assertEquals(listOf<ReplaySelection>(ReplaySelection.Origin, anotherEvent), events)
        assertEquals(2, transitions)
        assertEquals(0, refreshes)

    }

    @Test fun replacementAndDisposalRevokeRecoveryCallbacks() {
        for (boundary in listOf("replacement", "disposal")) {
            val interaction = ReplayGraphInteraction(null)
            var effects = 0
            val callbacks = ReplayNavigation(interaction, { effects++ }, { effects++ }, { effects++ })
            interaction.revoke() // Composition replacement and disposal share this boundary.
            callbacks.navigate(ReplaySelection.Latest)
            callbacks.reload()
            assertEquals(0, effects, boundary)
        }
    }

    @Test fun refreshRevokesBeforeExternalCallback() {
        val interaction = ReplayGraphInteraction(null)
        var effects = 0
        lateinit var callbacks: ReplayNavigation
        callbacks = ReplayNavigation(interaction, {}, { effects++ }, {
            effects++
            callbacks.navigate(ReplaySelection.Latest)
        })
        callbacks.reload()
        callbacks.reload()
        assertEquals(1, effects)
    }
}
