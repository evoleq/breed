package org.evoleq.breed.lab.ui

import androidx.compose.runtime.Composable
import org.jetbrains.jewel.ui.component.Text

/** Paired, ordered evidence shared by Mission and Replay; no navigation or execution authority. */
@Composable
internal fun ReplayTargetEvidence(interaction: ReplayGraphInteraction) {
    val pair = interaction.pair ?: return
    val target = interaction.selected
    Text("Prefix: r${pair.key.revision} · Selected: ${target ?: "none"}")
    if (interaction.publication !is ReplayPublication.Fresh) {
        Text("Evidence stale · inspection disabled")
        return
    }
    val inspection = target?.let { inspectReplayTarget(pair, it) } as? ReplayInspection.Present
    if (inspection == null) {
        Text("Select a node, edge or label; Tab focuses graph targets.")
        return
    }
    Text(when (target) {
        is GraphTarget.Node -> pair.projection.nodes.firstOrNull { it.id == target.id }?.title.orEmpty()
        is GraphTarget.Edge -> pair.projection.edges.firstOrNull { it.id == target.id }?.label.orEmpty()
        else -> ""
    })
    Text("Contributing events: ${inspection.events.size}")
    inspection.events.forEach { step ->
        val event = step.event
        Text("r${step.revision} · ${event?.id.orEmpty()} · ${event?.participant?.role} · ${event?.participant?.id.orEmpty()}")
        event?.let { Text(it.command.toString()) }
    }
}
