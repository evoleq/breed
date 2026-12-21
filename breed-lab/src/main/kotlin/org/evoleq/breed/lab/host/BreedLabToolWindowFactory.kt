package org.evoleq.breed.lab.host

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.ui.MissionPanel
import org.jetbrains.jewel.bridge.addComposeTab
import org.jetbrains.jewel.foundation.ExperimentalJewelApi

class BreedLabToolWindowFactory : ToolWindowFactory {
    @OptIn(ExperimentalJewelApi::class)
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        ApplicationManager.getApplication().assertIsDispatchThread()
        val fixture = MissionFixture()
        var view by mutableStateOf(fixture.view())
        toolWindow.addComposeTab("Mission") {
            MissionPanel(view) { approval ->
                fixture.approve(approval)
                view = fixture.view()
            }
        }
    }
}
