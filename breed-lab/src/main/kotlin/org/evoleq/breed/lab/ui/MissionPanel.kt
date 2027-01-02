package org.evoleq.breed.lab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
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
                          display: MissionCatalogDisplayState? = null,
                          disclosureAction: ((LocalMission) -> (() -> Unit)?)? = null,
                          graphAction: ((LocalMission) -> (() -> Unit)?)? = null) {
    MissionPanelContent(
        missions, message, busy, onRefresh, onApprove,
        stale = stale, scroll = scroll, graphAction = graphAction,
        display = display, disclosureAction = disclosureAction,
        text = { Text(it) },
        heading = { Text(it, style = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)) },
        readableText = { Text(it, style = TextStyle(fontSize = 14.sp, lineHeight = 22.sp)) },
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
    display: MissionCatalogDisplayState? = null,
    disclosureAction: ((LocalMission) -> (() -> Unit)?)? = null,
    heading: @Composable (String) -> Unit = text,
    readableText: @Composable (String) -> Unit = text,
) {
    var localDisplay by remember { mutableStateOf(MissionCatalogDisplayState()) }
    val shown = display ?: localDisplay.reconcile(MissionDisplayListing.Success(
        missions.map { MissionDisplayKey(it.config, it.id) })).state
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
        val sourceLabels = missionSourceLabels(missions)
        missions.forEachIndexed { index, mission ->
            val key = MissionDisplayKey(mission.config, mission.id)
            val ambiguous = key !in shown.keys
            val expanded = shown.disclosure(key) == MissionDisclosure.Expanded
            val parts = missionDetailParts(expanded)
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                previousCardLabel(stale)?.let { text(it) }
                heading("Mission: ${mission.id}")
                val metadata = listOfNotNull(mission.phase?.let { "Phase: $it" },
                    mission.revision?.let { "Revision: $it" }).joinToString(" · ")
                if (metadata.isNotEmpty()) text(metadata)
                val source = mission.config.toString()
                text("Project-local source: ${sourceLabels[index]}")
                mission.error?.let { text("Could not load mission: $it") }
                if (ambiguous) text("Ambiguous exact source and mission identity; refresh before acting.")
                if (mission.approvalTarget != null && mission.error == null) {
                    text(if (busy || stale || ambiguous) "Approval unavailable for this observation"
                        else "Approval available · read details")
                } else text("No approval available")
                if (!ambiguous) {
                    val open = graphAction?.invoke(mission)
                    val toggle = if (disclosureAction != null) disclosureAction(mission) else ({
                        localDisplay = shown.apply(MissionDisplayIntent.ToggleDisclosure(key))
                    })
                    RefreshStatus(
                        refresh = {
                            if (open != null) button("Graph", !busy && !stale, open)
                            else if (toggle != null) button(if (expanded) "▾ Details" else "▸ Details",
                                !busy && !stale, toggle)
                        },
                        status = if (open != null && toggle != null) ({
                            button(if (expanded) "▾ Details" else "▸ Details",
                                !busy && !stale, toggle)
                        }) else null,
                    )
                }
                if (expanded) text("Full source: $source")
                parts.forEach { part ->
                    when (part) {
                        MissionDetailPart.Decision -> if (mission.error == null) {
                            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(top = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                heading("Decision")
                                if (statusCard != null && missions.size == 1 && cardColors != null &&
                                    mission.phase != null && mission.revision != null) {
                                    MissionStatusCard(mission, statusCard, cardColors)
                                } else ReadableMissionText(mission.next, readableText)
                            }
                        }
                        MissionDetailPart.Approval -> if (!ambiguous) {
                            approvalButton(mission, busy, stale)?.let { approval ->
                                button(approval.label, approval.enabled) { if (approval.enabled) onApprove(mission) }
                            }
                        }
                        MissionDetailPart.History -> if (mission.error == null) {
                            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(top = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                heading("History")
                                if (mission.history.isEmpty()) text("No events yet.")
                                mission.history.forEach { entry ->
                                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.Gray.copy(alpha = 0.25f)))
                                    ReadableMissionText(entry, readableText)
                                }
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.Gray.copy(alpha = 0.25f)))
        }
    }
}

@Composable
private fun ReadableMissionText(value: String, text: @Composable (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        missionTextParagraphs(value).forEach { text(it) }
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

/** Decision ordering shared by the production disclosure and its headless contract checks. */
internal enum class MissionDetailPart { Decision, Approval, History }
internal fun missionDetailParts(expanded: Boolean): List<MissionDetailPart> = if (expanded) MissionDetailPart.entries else emptyList()

internal fun missionSourceSummary(source: String): String =
    if (source.length <= 96) source else source.take(40) + "…" + source.takeLast(40) + " [" + source.hashCode().toUInt().toString(16) + "]"

/** Plain text paragraphs only; no Markdown interpretation or invented history metadata. */
internal fun missionTextParagraphs(value: String): List<String> = value.split("\n\n")

/** Listing presentation only; exact paths remain identity. */
internal fun missionSourceLabels(missions: List<LocalMission>): List<String> {
    val sources = missions.map { it.config.toString() }
    val labels = sources.map(::missionSourceSummary)
    val collisions = sources.indices.groupBy { labels[it] }.filterValues { indices ->
        indices.map { sources[it] }.distinct().size > 1
    }.keys
    return missions.indices.map { index ->
        if (missions[index].error != null || labels[index] in collisions) sources[index] else labels[index]
    }
}
