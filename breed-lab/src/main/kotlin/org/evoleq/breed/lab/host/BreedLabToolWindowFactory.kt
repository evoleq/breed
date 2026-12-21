package org.evoleq.breed.lab.host

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import org.evoleq.breed.lab.LocalMission
import org.evoleq.breed.lab.LocalMissions
import org.evoleq.breed.lab.ui.MissionPanel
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
        val local = project.basePath?.let { runCatching { LocalMissions(Path.of(it)) }.getOrNull() }

        fun run(action: () -> String?) {
            if (busy) return
            if (local == null) { message = "Open a local project to inspect Breed missions."; return }
            busy = true
            application.executeOnPooledThread {
                val result = runCatching { action() to local.list() }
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
            MissionPanel(missions, message, busy, { run { null } }, { card -> run { local!!.approve(card) } })
        }
        toolWindow.addComposeTab("Synthetic Demo") { DemoPanel() }
        run { null }
    }
}
