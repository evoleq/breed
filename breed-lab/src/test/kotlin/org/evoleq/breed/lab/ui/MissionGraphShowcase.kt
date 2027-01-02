package org.evoleq.breed.lab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import org.evoleq.breed.core.Phase
import org.evoleq.breed.lab.LocalMission
import org.evoleq.breed.lab.host.MissionCatalog
import org.evoleq.breed.lab.host.MissionGraphHost
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.intui.standalone.theme.IntUiTheme
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text
import java.nio.file.Path
import java.util.Locale

/** Synthetic input is decoded once before rendering; all UI uses the production catalog/host/browser. */
private class MissionGraphShowcaseFixture {
    val recorded = recordedReplayShowcase()
    private val replay = recorded.replay
    var scenario by mutableStateOf("Matching")
        private set
    private val card = LocalMission(replay.snapshot.state.mission, Path.of("synthetic/source-a/pilot.properties"),
        replay.snapshot.state.phase, replay.snapshot.state.revision, "Synthetic inspection decision\n\nInspect the captured mission graph before returning to the catalog. This showcase has no live mission effects.\n\nInspection checklist\n\n• Compare the captured revision with the summary.\n• Return with Back and confirm independent disclosure.\n• Refresh explicitly to obtain the current observation.",
        history = listOf("Synthetic recorded conversation · 58 events", "History stays in Replay"))
    var approvals by mutableStateOf(0)
        private set
    private val longDecision = """
        Synthetic owner decision

        Review the proposed project-local catalog presentation. Approval here only increments the harmless showcase counter; it does not operate a live mission.

        Scope and evidence

        • Find the intended mission using its identity and source.
        • Open its complete decision before choosing approval.
        • Inspect Graph, return, and confirm disclosure remains independent.

        Remaining choice

        Compare narrow and wide layouts in both themes. The owner decides whether the summaries are compact enough and the decision is comfortable to read.
    """.trimIndent()
    val catalog = MissionCatalog(true, {
        listOf(if (scenario == "Conflict") card.copy(revision = card.revision!! - 1) else card,
            card.copy(config = Path.of("synthetic/source-b/pilot.properties")),
            card.copy(id = "UI006 approval simulation", config = Path.of("synthetic/approval/pilot.properties"),
                phase = Phase.INITIAL_GATE, next = longDecision, approvalTarget = "simulation-only",
                history = (1..10).map { index ->
                    "Synthetic history entry $index\n\nThe catalog presentation was inspected using project-local sample missions. The recorded choice was to preserve exact source identity and keep approval after the complete decision.\n\nObservations\n\n• Summary discovery and disclosure were considered separately.\n• Graph navigation uses the existing production browser.\n\n" + "This extended synthetic context exercises wrapping for a long paragraph without inserting artificial line breaks. ".repeat(14)
                }),
            card.copy(id = "UI006 long mission", config = Path.of("synthetic/long/pilot.properties"), next = longDecision))
    }, { approvals++; "SIMULATION only: recorded approval $approvals; no Runner or live authority" }, { it() }, { it() })
    val host = MissionGraphHost(catalog, { true }, {
        if (scenario == "Unavailable") replay.copy(revisions = emptyList()) else replay
    }, { work -> work(); {} }, { it() })
    init { host.setActive(true); reload("Matching") }
    fun reload(value: String) {
        scenario = value
        catalog.refresh()
        println("Reload: $value · catalog refreshed · production Graph/Back/Refresh callbacks")
    }
}

fun main() {
    Locale.setDefault(Locale.ROOT)
    val fixture = MissionGraphShowcaseFixture()
    println("UI006 compact/disclosure · production Browser/Panel · approval is a harmless simulation recorder")
    println("Mission Graph Showcase · synthetic ${fixture.recorded.sha256}")
    println("Workflow: cards → Graph → click node/edge/label or Tab to inspect → Back → Refresh.")
    println("Conflict: Back → Matching/Reload catalog → Graph. Unavailable: MissingFrame, no invented missing-file failure.")
    println("Real mouse and keyboard only; no automated cursor or static screenshot simulation.")
    application {
        val window = rememberWindowState(width = 1000.dp, height = 760.dp)
        var dark by remember { mutableStateOf(false) }
        var narrow by remember { mutableStateOf(false) }
        Window(onCloseRequest = ::exitApplication, state = window, title = "UI006 · compact missions · synthetic simulation") {
            IntUiTheme(isDark = dark) {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    Column(Modifier.fillMaxSize().background(JewelTheme.globalColors.panelBackground)) {
                        Text("UI006 · Synthetic simulation · ${fixture.scenario} · recorded approvals: ${fixture.approvals}")
                        Text("Cards → Graph → node/edge/label/Tab → Back → Refresh")
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            DefaultButton(onClick = { dark = !dark }) { Text(if (dark) "Light" else "Dark") }
                            DefaultButton(onClick = {
                                narrow = !narrow
                                window.size = DpSize(if (narrow) 420.dp else 1000.dp, 760.dp)
                            }) { Text(if (narrow) "Wide 1000" else "Narrow 420") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            DefaultButton(onClick = { fixture.reload("Matching") }) { Text("Reload catalog") }
                            DefaultButton(onClick = { fixture.reload("Conflict") }) { Text("Conflict") }
                            DefaultButton(onClick = { fixture.reload("Unavailable") }) { Text("Unavailable") }
                        }
                        Box(Modifier.weight(1f)) { MissionBrowser(fixture.catalog, fixture.host) }
                    }
                }
            }
        }
        DisposableEffect(fixture) { onDispose { fixture.host.dispose() } }
    }
}
