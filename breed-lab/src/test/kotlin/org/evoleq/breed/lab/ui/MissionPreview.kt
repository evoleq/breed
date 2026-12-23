package org.evoleq.breed.lab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.evoleq.breed.core.Phase
import org.evoleq.breed.lab.LocalMission
import java.nio.file.Path

fun main(args: Array<String>) {
    require(args.isEmpty() || args.toList() == listOf("--status-only"))
    val statusOnly = args.isNotEmpty()
    val loader = Thread.currentThread().contextClassLoader
    listOf(
        "org.evoleq.breed.lab.ui.MissionPanelKt",
        "androidx.compose.ui.awt.ComposeWindow",
        "org.jetbrains.skiko.SkiaLayer",
    ).forEach { name ->
        val type = Class.forName(name, false, loader)
        println("$name -> ${type.protectionDomain.codeSource?.location}")
    }

    val missions = listOf(
        LocalMission(
            id = "UI preview",
            config = Path.of("synthetic", "pilot.properties"),
            phase = Phase.INITIAL_GATE,
            revision = 1,
            next = "Mission owner reviews the initial plan",
        )
    )
    application {
        val windowState = rememberWindowState(width = 720.dp, height = 480.dp)
        var selected by remember { mutableStateOf(0) }
        var choosing by remember { mutableStateOf(false) }
        var narrow by remember { mutableStateOf(false) }
        val example = galleryExamples[selected]
        fun select(index: Int) {
            selected = index
            choosing = false
            println("Synthetic gallery ${index + 1}/${galleryExamples.size}: ${galleryExamples[index].title}")
        }
        Window(
            onCloseRequest = ::exitApplication,
            state = windowState,
            title = "MissionPanel · Synthetic data",
            onPreviewKeyEvent = { event ->
                if (!statusOnly && event.key == Key.F8 && event.type == KeyEventType.KeyUp) {
                    select(nextGalleryIndex(selected))
                    true
                } else false
            },
        ) {
            var refreshCount by remember { mutableStateOf(0) }
            Column(Modifier.fillMaxSize().background(Color(0xFFF4F7FB))) {
                if (!statusOnly) {
                    Column(
                        Modifier.fillMaxWidth().background(Color(0xFFE7EFF8)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicText(
                            "Synthetic data · ${selected + 1}/${galleryExamples.size} · F8 next",
                            style = TextStyle(color = Color(0xFF17263B), fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PreviewButton(if (choosing) "Back" else "Examples", true) { choosing = !choosing }
                            PreviewButton(if (narrow) "Wide" else "Narrow", true) {
                                narrow = !narrow
                                windowState.size = DpSize(if (narrow) 250.dp else 720.dp, 480.dp)
                            }
                        }
                    }
                }
                if (choosing) {
                    GalleryChooser(selected, ::select)
                } else {
                    key(selected) {
                        MissionPanelContent(
                            missions = if (statusOnly) missions else listOf(missions.single().copy(phase = example.phase)),
                            statusCard = if (statusOnly) null else example.card(),
                            cardColors = MissionCardColors(
                                surface = Color.White,
                                border = Color(0xFFD4DFEC),
                                text = Color(0xFF17263B),
                                secondary = Color(0xFF43556E),
                                accentSurface = Color(0xFFEDF4FC),
                            ),
                            message = "Synthetic data · Refresh intents: $refreshCount",
                            busy = refreshCount > 0,
                            onRefresh = {
                                refreshCount++
                                println("Synthetic refresh intent $refreshCount")
                            },
                            onApprove = { println("Synthetic approval intent for ${it.id}") },
                            text = { BasicText(it, style = TextStyle(color = Color(0xFF17263B), fontSize = 15.sp)) },
                            button = { label, enabled, action -> PreviewButton(label, enabled, action) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryChooser(selected: Int, onSelect: (Int) -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        galleryExamples.forEachIndexed { index, example ->
            if (index == 0 || galleryExamples[index - 1].variant == null && example.variant != null) {
                BasicText(
                    if (index == 0) "Mission phases" else "Additional cases",
                    style = TextStyle(color = Color(0xFF17263B), fontSize = 15.sp, fontWeight = FontWeight.Bold),
                )
            }
            PreviewButton(example.title + if (index == selected) " (selected)" else "", true) {
                onSelect(index)
            }
        }
    }
}

@Composable
private fun PreviewButton(label: String, enabled: Boolean, action: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    val fill = if (enabled) Color(0xFF164C86) else Color(0xFFDCE4EF)
    Box(
        Modifier.background(fill, shape)
            .border(2.dp, if (focused) Color(0xFFB05B00) else Color.Transparent, shape)
            .clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClick = action)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        BasicText(label, style = TextStyle(color = if (enabled) Color.White else Color(0xFF39495E), fontSize = 15.sp))
    }
}
