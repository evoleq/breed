package org.evoleq.breed.lab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import org.evoleq.breed.core.*
import org.evoleq.breed.lab.*
import org.evoleq.breed.runner.*
import org.jetbrains.jewel.intui.standalone.theme.IntUiTheme
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Locale

internal data class RecordedReplayShowcase(val replay: ReplayProjection, val sha256: String)

/** Real journal codec, deterministic commands, no private data and no execution dispatcher. */
internal fun recordedReplayShowcase(): RecordedReplayShowcase {
    val human = Participant("synthetic-owner", Role.HUMAN)
    val reviewer = Participant("synthetic-reviewer", Role.REVIEWER)
    val genesis = Cooperation.start("replay-showcase-v1", listOf(human, reviewer,
        Participant("synthetic-implementor", Role.IMPLEMENTOR)), turnLimit = 64)
    var state = genesis
    fun accept(id: String, actor: Participant, command: Command) {
        val transition = evolve(state, Event(genesis.mission, id, state.revision, actor, command))
        check(transition is Transition.Applied) { "Synthetic event $id rejected at r${state.revision}: $transition" }
        state = transition.state
    }
    repeat(28) { i ->
        accept("ask-$i", reviewer, Command.Ask("Synthetic question $i"))
        accept("answer-$i", human, Command.Resolve("Synthetic answer $i"))
    }
    accept("long-question", reviewer, Command.Ask("Which recorded prefix supports this decision? ".repeat(40)))
    accept("later-answer", human, Command.Resolve("Visible only at revision 58"))
    val directory = Files.createTempDirectory("breed-replay-showcase-")
    try {
        FileMissionStore(directory, genesis).transact { Update(Snapshot(state), Unit) }
        val bytes = Files.readAllBytes(directory.resolve("mission.bin"))
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return RecordedReplayShowcase(bytes.inputStream().use { projectReplay(it, genesis) }, hash)
    } finally {
        Files.walk(directory).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
    }
}

fun main() {
    Locale.setDefault(Locale.ROOT)
    val fixture = recordedReplayShowcase()
    println("Replay Showcase · stage=fixture-decoded · mode=Classic · SHA-256 ${fixture.sha256} · initial r57")
    println("Replay Showcase · synthetic journal SHA-256 ${fixture.sha256} · initial r57 · density/fontScale 1/1 · Locale.ROOT")
    println("Production ReplayPanel: Classic default; opt in using Shared graph. Refresh resets r57. No execution actions.")
    application {
        val window = rememberWindowState(width = 1000.dp, height = 760.dp)
        var selection by remember { mutableStateOf<ReplaySelection>(ReplaySelection.AcceptedEvent("long-question")) }
        var dark by remember { mutableStateOf(false) }
        var narrow by remember { mutableStateOf(false) }
        var reset by remember { mutableStateOf(0) }
        Window(onCloseRequest = ::exitApplication, state = window, title = "Replay · recorded synthetic comparison") {
            IntUiTheme(isDark = dark) {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    // Showcase owns the outer drawing surface; ReplayPanel remains the production entry.
                    Column(Modifier.fillMaxSize().background(JewelTheme.globalColors.panelBackground)) {
                        Text("Synthetic only · SHA-256 ${fixture.sha256}")
                        DefaultButton(onClick = {
                            narrow = !narrow
                            window.size = DpSize(if (narrow) 420.dp else 1000.dp, 760.dp)
                            println("Viewport: ${if (narrow) "narrow 420" else "wide 1000"} ×760; frame preserved")
                        }) { Text(if (narrow) "Wide" else "Narrow") }
                        DefaultButton(onClick = {
                            dark = !dark
                            println("Theme: ${if (dark) "dark" else "light"}; frame preserved")
                        }) { Text(if (dark) "Light theme" else "Dark theme") }
                        Box(Modifier.weight(1f)) {
                            key(reset) {
                                ReplayPanel(fixture.replay, "synthetic:${fixture.sha256}", selection, {
                                    println("Refresh/reset: restoring r57 and Classic default")
                                    reset++; selection = ReplaySelection.AcceptedEvent("long-question")
                                }) { selection = it; println("Selected frame: $it") }
                            }
                        }
                    }
                }
            }
        }
    }
}
