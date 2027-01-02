package org.evoleq.breed.lab.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.evoleq.breed.lab.host.MissionCatalog
import org.evoleq.breed.lab.host.MissionGraphHost
import org.evoleq.breed.lab.host.MissionGraphState
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

/** Rendered card capability; catalog retains approval authorization and execution. */
internal fun renderedMissionApproval(catalog: MissionCatalog, host: MissionGraphHost): (org.evoleq.breed.lab.LocalMission) -> Unit =
    host.cardAction(catalog.approvalAction())

/** Both IDE and standalone embed this production entry. The host remains the effect/admission owner. */
@Composable
internal fun MissionBrowser(catalog: MissionCatalog, host: MissionGraphHost) {
    // Kept above the detail branch: Back restores the same card/history scroll context.
    val cardsScroll = rememberScrollState()
    var context by remember(catalog, host) { mutableStateOf(MissionCatalogBrowserState()) }
    val previousContext = context
    // Render the reconciled view immediately; persist only after successful composition.
    val currentContext = previousContext.current(catalog)
    SideEffect {
        // A guarded event may already have advanced the owner value. Never roll it back.
        if (context === previousContext && currentContext !== previousContext) context = currentContext
    }
    val generation = host.interactionGeneration
    val state = host.state
    if (state == MissionGraphState.Cards) {
        val displayMessage = listOfNotNull(
            catalog.message,
            currentContext.removed.takeIf { it.isNotEmpty() }?.let {
                "Previous mission context is no longer listed: " + it.joinToString { key -> "${key.missionId} (${key.config})" }
            },
            currentContext.ambiguous.takeIf { it.isNotEmpty() }?.let {
                "Ambiguous mission sources; refresh before acting: " + it.joinToString { key -> "${key.missionId} (${key.config})" }
            },
        ).joinToString("\n").ifEmpty { null }
        MissionPanel(catalog.cards, displayMessage, catalog.busy, host.action(catalog::refresh),
            currentContext.approvalAction(catalog, host), catalog.stale, cardsScroll) { card ->
            currentContext.openAction(catalog, host, card) { intent ->
                context = context.current(catalog).apply(intent)
            }
        }
        return
    }
    val view = missionGraphView(state)
    val interaction = remember(state, generation, host.isActive) {
        val publication = view.publication
        val pair = when (publication) {
            is ReplayPublication.Fresh -> publication.pair
            is ReplayPublication.Stale -> publication.pair
            else -> null
        }
        ReplayGraphInteraction(pair, publication, admit = { effect ->
            // Owner-thread UI callbacks retain the rendered generation, including focus/viewport work.
            if (host.interactionGeneration == generation) host.action(effect)()
        }, hostEnabled = host.isActive)
    }
    DisposableEffect(interaction) { onDispose { interaction.revoke() } }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DefaultButton(onClick = host.backAction()) { Text("Back to missions") }
            DefaultButton(onClick = host.refreshAction(), enabled = view.canRefresh && host.isActive) { Text("Refresh graph") }
        }
        Text("Mission Graph · Read only")
        Text(view.status)
        interaction.pair?.let { pair ->
            Text("Captured r${pair.key.revision} · capture ${pair.key.acquisition.captureId}")
            ReplayGraphSlot(interaction, Modifier.fillMaxWidth().weight(1f))
            Column(Modifier.fillMaxWidth().height(190.dp).verticalScroll(rememberScrollState())) {
                ReplayTargetEvidence(interaction)
            }
        }
    }
}
