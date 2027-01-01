package org.evoleq.breed.lab.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import org.evoleq.breed.core.Phase
import org.evoleq.breed.lab.LocalMission
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun MissionPanel(missions: List<LocalMission>, message: String?, busy: Boolean,
                          onRefresh: () -> Unit, onApprove: (LocalMission) -> Unit, stale: Boolean = false,
                          scroll: ScrollState = rememberScrollState(),
                          graphAction: ((LocalMission) -> (() -> Unit)?)? = null) {
    MissionPanelContent(
        missions, message, busy, onRefresh, onApprove,
        stale = stale, scroll = scroll, graphAction = graphAction,
        text = { Text(it) },
        button = { label, enabled, action ->
            DefaultButton(onClick = action, enabled = enabled) { Text(label) }
        },
    )
}

@Composable
internal fun MissionPanelContent(
    missions: List<LocalMission>,
    message: String?,
    busy: Boolean,
    onRefresh: () -> Unit,
    onApprove: (LocalMission) -> Unit,
    text: @Composable (String) -> Unit,
    button: @Composable (String, Boolean, () -> Unit) -> Unit,
    statusCard: MissionStatusCard? = null,
    cardColors: MissionCardColors? = null,
    showRefresh: Boolean = true,
    emptyMessage: String = "No missions found in .breed-operator/*/pilot.properties for this project.",
    stale: Boolean = false,
    scroll: ScrollState = rememberScrollState(),
    graphAction: ((LocalMission) -> (() -> Unit)?)? = null,
) {
    Column(
        modifier = Modifier.verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        text("Local missions")
        val statusContent: (@Composable () -> Unit)? = if (message == null) null else { { text(message) } }
        if (showRefresh) RefreshStatus(
            refresh = { button("Refresh", !busy, onRefresh) },
            status = statusContent,
        )
        else message?.let { text(it) }
        if (missions.isEmpty() && !busy) text(emptyMessage)
        missions.forEach { mission ->
            previousCardLabel(stale)?.let { text(it) }
            if (statusCard != null && missions.size == 1 && cardColors != null &&
                mission.phase != null && mission.revision != null && mission.error == null
            ) {
                MissionStatusCard(mission, statusCard, cardColors)
            } else {
                text("Mission: ${mission.id}")
                mission.error?.let { text("Could not load mission: $it") }
                mission.phase?.let { text("Phase: $it") }
                mission.revision?.let { text("Revision: $it") }
                if (mission.error == null) text("Next step: ${mission.next}")
            }
            graphAction?.invoke(mission)?.let { open -> button("Graph", !busy && !stale, open) }
            if (mission.error == null) {
                approvalButton(mission, busy, stale)?.let { approval ->
                    button(approval.label, approval.enabled) { if (approval.enabled) onApprove(mission) }
                }
                text("History")
                if (mission.history.isEmpty()) text("No events yet.")
                mission.history.forEach { text(it) }
            }
        }
    }
}

internal fun previousCardLabel(stale: Boolean): String? =
    if (stale) "Previous catalog data" else null

internal data class MissionApprovalButton(val label: String, val enabled: Boolean)

internal fun approvalButton(mission: LocalMission, busy: Boolean, stale: Boolean): MissionApprovalButton? {
    if (mission.error != null || mission.approvalTarget == null) return null
    val label = if (mission.phase == Phase.INITIAL_GATE) "Approve initial plan" else "Approve plan"
    return MissionApprovalButton(label, !busy && !stale)
}

@Composable
private fun RefreshStatus(refresh: @Composable () -> Unit, status: (@Composable () -> Unit)?) {
    Layout(content = {
        Box { refresh() }
        status?.let { Box { it() } }
    }) { items, constraints ->
        val available = constraints.copy(minWidth = 0, minHeight = 0)
        val button = items.first().measure(available)
        val gap = 8.dp.roundToPx()
        val message = items.getOrNull(1)
        val remaining = constraints.maxWidth - button.width - gap
        val inline = message != null && remaining >= 0 &&
            message.maxIntrinsicWidth(Constraints.Infinity) <= remaining
        val label = message?.measure(if (inline) available.copy(maxWidth = remaining) else available)
        val width = when {
            label == null -> button.width
            inline -> button.width + gap + label.width
            else -> maxOf(button.width, label.width)
        }
        val height = when {
            label == null -> button.height
            inline -> maxOf(button.height, label.height)
            else -> button.height + gap + label.height
        }
        layout(width, height) {
            button.placeRelative(0, if (inline) (height - button.height) / 2 else 0)
            label?.placeRelative(
                if (inline) button.width + gap else 0,
                if (inline) (height - label.height) / 2 else button.height + gap,
            )
        }
    }
}
