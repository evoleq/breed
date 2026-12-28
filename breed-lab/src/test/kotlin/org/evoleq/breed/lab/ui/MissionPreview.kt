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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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
    if (args.toList() == listOf("--graph-hit-measurement")) {
        measureConnectionHits()
        return
    }
    if ("--graph-host-proof" in args) {
        require(System.getenv("BREED_GRAPH_DESIGN") != null) { "Host proof requires BREED_GRAPH_DESIGN" }
        require(args.toList() == listOf("--graph-host-proof")) { "Host proof accepts no other launch flags" }
        runGraphHostProof()
        return
    }
    if (System.getenv("BREED_GRAPH_DESIGN") != null) {
        if ("--xvfb" in args) runXvfbPreview(false) else graphDesignPreview()
        return
    }
    val launch = previewLaunch(args.toList())
    if (launch.xvfb) return runXvfbPreview(launch.statusOnly)
    val statusOnly = launch.statusOnly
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
        var chooser by remember { mutableStateOf<Chooser?>(null) }
        var narrow by remember { mutableStateOf(false) }
        var viewer by remember { mutableStateOf(GalleryViewer.OWNER) }
        var dark by remember { mutableStateOf(false) }
        var condition by remember { mutableStateOf(PanelCondition.NORMAL) }
        var refreshCount by remember { mutableStateOf(0) }
        var resetCount by remember { mutableStateOf(0) }
        val palette = if (dark) darkPalette else lightPalette
        val example = galleryExamples[selected]
        fun switchViewer() {
            viewer = if (viewer == GalleryViewer.OWNER) GalleryViewer.OBSERVER else GalleryViewer.OWNER
        }
        fun select(index: Int) {
            selected = index
            chooser = null
            println("Synthetic gallery ${index + 1}/${galleryExamples.size}: ${galleryExamples[index].title}")
        }
        fun selectCondition(value: PanelCondition) {
            condition = value
            refreshCount = 0
            chooser = null
        }
        fun resize(compact: Boolean) {
            narrow = compact
            windowState.size = DpSize(if (compact) 250.dp else 720.dp, 480.dp)
        }
        Window(
            onCloseRequest = {
                println(PREVIEW_CLOSE_REQUEST)
                exitApplication()
            },
            state = windowState,
            title = "MissionPanel · Synthetic data",
            onPreviewKeyEvent = { event ->
                if (event.type != KeyEventType.KeyUp) false else when (event.key) {
                    Key.F7 -> if (statusOnly) false else {
                        switchViewer()
                        true
                    }
                    Key.F8 -> if (statusOnly) false else {
                        select(nextGalleryIndex(selected))
                        true
                    }
                    Key.F9 -> {
                        dark = !dark
                        true
                    }
                    Key.F10 -> if (statusOnly) false else {
                        selectCondition(condition.next())
                        true
                    }
                    Key.F11 -> {
                        select(0)
                        selectCondition(PanelCondition.NORMAL)
                        viewer = GalleryViewer.OWNER
                        dark = false
                        resize(false)
                        resetCount++
                        true
                    }
                    else -> false
                }
            },
        ) {
            CompositionLocalProvider(LocalPreviewPalette provides palette) {
                Column(Modifier.fillMaxSize().background(palette.background)) {
                    if (!statusOnly) {
                        Column(
                            Modifier.fillMaxWidth().background(palette.toolbar).padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PreviewText("Synthetic data · ${selected + 1}/${galleryExamples.size} · F8 next", 13)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PreviewButton(if (chooser == Chooser.EXAMPLES) "Back" else "Examples", true) {
                                    chooser = if (chooser == Chooser.EXAMPLES) null else Chooser.EXAMPLES
                                }
                                PreviewButton(if (narrow) "Wide" else "Narrow", true) { resize(!narrow) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PreviewButton(if (chooser == Chooser.CONDITIONS) "Back" else "Conditions", true) {
                                    chooser = if (chooser == Chooser.CONDITIONS) null else Chooser.CONDITIONS
                                }
                                ThemeButton(dark) { dark = !dark }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                PreviewButton(if (viewer == GalleryViewer.OWNER) "Owner · F7" else "Observer · F7",
                                    enabled = true, action = ::switchViewer)
                                PreviewText(condition.label, 13)
                            }
                        }
                    }
                    when (chooser) {
                        Chooser.EXAMPLES -> GalleryChooser(selected, ::select)
                        Chooser.CONDITIONS -> Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PanelCondition.entries.forEach { option ->
                                PreviewButton(option.label, true, selected = option == condition) {
                                    selectCondition(option)
                                }
                            }
                        }
                        null -> key(selected, condition, resetCount) {
                            val panel = previewPanel(missions.single(), example, condition, refreshCount, statusOnly, dark = dark, viewer = viewer)
                            // Keep the decision cue above the scrolling details in the narrow gallery.
                            if (showPinnedPlanBadge(narrow, example, condition) && panel.card != null) {
                                BasicText(
                                    panel.card.badge,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                        .background(panel.card.badgeFill, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = TextStyle(color = panel.card.badgeInk, fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold),
                                )
                            }
                            MissionPanelContent(
                                missions = panel.missions,
                                statusCard = panel.card,
                                cardColors = panel.card?.let { card ->
                                    palette.card.copy(
                                        accentSurface = lerp(
                                            palette.card.surface, card.badgeFill, 0.42f,
                                        ),
                                    )
                                } ?: palette.card,
                                message = panel.status,
                                busy = panel.busy,
                                onRefresh = {
                                    refreshCount++
                                    println("Synthetic refresh intent $refreshCount")
                                },
                                onApprove = {},
                                text = { PreviewText(it) },
                                button = { label, enabled, action -> PreviewButton(label, enabled, compact = false, action = action) },
                                showRefresh = panel.showRefresh,
                                emptyMessage = "No synthetic missions.",
                            )
                            if (statusOnly) Box(Modifier.padding(horizontal = 16.dp)) {
                                ThemeButton(dark) { dark = !dark }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun showPinnedPlanBadge(narrow: Boolean, example: GalleryExample, condition: PanelCondition): Boolean =
    narrow && example.phase == Phase.PLAN_GATE && example.variant == null && condition == PanelCondition.NORMAL

// Outer stroke separates focus from the toolbar; inner stroke separates it from the button.
internal val previewFocusOuter = Color(0xFF17263B)

private enum class Chooser { EXAMPLES, CONDITIONS }

internal data class PreviewPalette(
    val background: Color,
    val toolbar: Color,
    val card: MissionCardColors,
    val button: Color,
    val disabled: Color,
    val disabledText: Color,
    val focus: Color,
)

internal val lightPalette = PreviewPalette(
    Color(0xFFF4F7FB), Color(0xFFE7EFF8),
    MissionCardColors(Color.White, Color(0xFFD4DFEC), Color(0xFF17263B), Color(0xFF43556E), Color(0xFFEDF4FC)),
    Color(0xFF164C86), Color(0xFFDCE4EF), Color(0xFF39495E), Color(0xFFFFD166),
)

internal val darkPalette = PreviewPalette(
    Color(0xFF101722), Color(0xFF1A2534),
    MissionCardColors(Color(0xFF1A2534), Color(0xFF60728A), Color(0xFFF0F5FF), Color(0xFFBFCEE1), Color(0xFF293C54)),
    Color(0xFF345D95), Color(0xFF303C4D), Color(0xFFBFCBDA), Color(0xFFFFD166),
)

private val LocalPreviewPalette = staticCompositionLocalOf { lightPalette }

@Composable
private fun PreviewText(label: String, size: Int = 15) {
    BasicText(label, style = TextStyle(color = LocalPreviewPalette.current.card.text, fontSize = size.sp))
}

@Composable
private fun ThemeButton(dark: Boolean, action: () -> Unit) {
    PreviewButton(if (dark) "Theme: Dark" else "Theme: Light", true, action = action)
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
                    style = TextStyle(color = LocalPreviewPalette.current.card.text, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                )
            }
            PreviewButton(example.title + if (index == selected) " (selected)" else "", true) {
                onSelect(index)
            }
        }
    }
}

@Composable
private fun PreviewButton(label: String, enabled: Boolean, selected: Boolean? = null, compact: Boolean = true, action: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    val palette = LocalPreviewPalette.current
    val fill = if (enabled) palette.button else palette.disabled
    Box(
        Modifier.background(fill, shape)
            // Border modifiers draw after their content: the first border draws last.
            // Paint the 2 dp edge over the 4 dp band, leaving its inner 2 dp visible.
            .border(2.dp, if (focused) { if (palette == lightPalette) previewFocusOuter else palette.focus } else Color.Transparent, shape)
            .border(4.dp, if (focused) palette.focus else Color.Transparent, shape)
            .clickable(interactionSource = interactions, indication = null, enabled = enabled, role = Role.Button, onClick = action)
            .semantics { if (selected != null) this.selected = selected }
            .padding(horizontal = if (compact) 10.dp else 16.dp, vertical = if (compact) 8.dp else 10.dp)
    ) {
        BasicText(label + if (selected == true) " (selected)" else "",
            style = TextStyle(color = if (enabled) Color.White else palette.disabledText, fontSize = 15.sp))
    }
}
