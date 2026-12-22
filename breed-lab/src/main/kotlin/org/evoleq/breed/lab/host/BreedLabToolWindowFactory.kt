package org.evoleq.breed.lab.host

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import org.evoleq.breed.lab.LocalMission
import org.evoleq.breed.lab.LocalMissions
import org.evoleq.breed.lab.ReplayProjection
import org.evoleq.breed.lab.ui.ReplayPanel
import org.evoleq.breed.lab.ui.MissionPanel
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text
import org.jetbrains.jewel.ui.component.TextField
import androidx.compose.foundation.text.input.TextFieldState
import com.intellij.ide.util.PropertiesComponent
import org.evoleq.breed.lab.ui.DemoPanel
import org.jetbrains.jewel.bridge.addComposeTab
import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import java.nio.file.Path

class BreedLabToolWindowFactory : ToolWindowFactory {
    @OptIn(ExperimentalJewelApi::class)
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        ApplicationManager.getApplication().assertIsDispatchThread()
        val application = ApplicationManager.getApplication()
        var missions by mutableStateOf(emptyList<LocalMission>())
        var message by mutableStateOf<String?>(null)
        var busy by mutableStateOf(false)
        val basePath = project.basePath
        fun local() = LocalMissions(Path.of(requireNotNull(basePath)))
        var replay by mutableStateOf<ReplayProjection?>(null)
        var replayError by mutableStateOf<String?>(null)
        var selectedEvent by mutableStateOf<String?>(null)
        var reload by mutableStateOf<(() -> Unit)?>(null)
        var externalSource by mutableStateOf<Triple<String, String, String>?>(null)
        var generation = 0L
        var eventKey = ""
        val preferences = PropertiesComponent.getInstance(project)

        fun inspect(key: String, load: (LocalMissions) -> ReplayProjection) {
            val request = ++generation
            replay = null
            replayError = "Loading replay…"
            reload = { inspect(key, load) }
            application.executeOnPooledThread {
                val result = runCatching { load(local()) }
                application.invokeLater {
                    if (!project.isDisposed && request == generation) {
                        result.onSuccess {
                            eventKey = "breed.replay.event.$key"
                            selectedEvent = preferences.getValue(eventKey)
                            replay = it
                            replayError = null
                        }.onFailure { replayError = "Replay unavailable: ${it.message}" }
                    }
                }
            }
        }

        fun inspectExternal(source: Triple<String, String, String>) {
            val (folder, projectId, missionId) = source
            inspect("external:$folder:$projectId:$missionId") {
                it.replayExternal(Path.of(folder), Path.of(requireNotNull(basePath)).toRealPath(),
                    projectId, missionId)
            }
        }

        fun run(action: () -> String?) {
            if (busy) return
            if (basePath == null) { message = "Open a local project to inspect Breed missions."; return }
            busy = true
            application.executeOnPooledThread {
                val result = runCatching { action() to local().list() }
                application.invokeLater {
                    if (!project.isDisposed) {
                        result.onSuccess { (notice, cards) -> missions = cards; message = notice }
                            .onFailure { message = "Could not read local missions: ${it.message ?: it.javaClass.simpleName}" }
                        busy = false
                    }
                }
            }
        }
        toolWindow.addComposeTab("Mission") {
            MissionPanel(missions, message, busy, { run { null } }, { card -> run { local().approve(card) } })
        }
        toolWindow.addComposeTab("Synthetic Demo") { DemoPanel() }
        val externalFolder = TextFieldState()
        val externalProject = TextFieldState()
        val externalMission = TextFieldState()
        toolWindow.addComposeTab("Replay") {
            Column(Modifier.fillMaxSize().padding(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DefaultButton(onClick = {
                        generation++
                        reload = null
                        replay = null
                        replayError = null
                        run { null }
                    }) { Text("Sources") }
                    DefaultButton(onClick = { reload?.invoke() }, enabled = reload != null) { Text("Refresh replay") }
                }
                replayError?.let { Text(it) }
                val current = replay
                if (current != null) {
                    ReplayPanel(current, selectedEvent) {
                        selectedEvent = it
                        preferences.setValue(eventKey, it)
                    }
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (card in missions) {
                            DefaultButton(onClick = {
                                inspect("local:${card.config}:${card.id}") { it.replayLocal(card) }
                            }, enabled = card.error == null) { Text(card.id) }
                            card.error?.let { Text(it) }
                        }
                        externalSource?.let { source ->
                            DefaultButton(onClick = { inspectExternal(source) }) {
                                Text("${source.third} (external)")
                            }
                        }
                        Text("External source folder")
                        TextField(state = externalFolder)
                        Text("Authorized project identity")
                        TextField(state = externalProject)
                        Text("Expected mission identity")
                        TextField(state = externalMission)
                        DefaultButton(onClick = {
                            val source = Triple(externalFolder.text.toString(),
                                externalProject.text.toString(), externalMission.text.toString())
                            externalSource = source
                            inspectExternal(source)
                        }, enabled = externalFolder.text.isNotBlank() && externalProject.text.isNotBlank() && externalMission.text.isNotBlank()) {
                            Text("Authorize and inspect")
                        }
                    }
                }
            }
        }
        run { null }
    }
}
