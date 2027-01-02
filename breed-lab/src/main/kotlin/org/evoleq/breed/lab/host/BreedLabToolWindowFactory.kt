package org.evoleq.breed.lab.host

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intellij.openapi.Disposable
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.ex.ToolWindowManagerListener
import com.intellij.ui.content.Content
import com.intellij.ui.content.ContentManagerEvent
import com.intellij.ui.content.ContentManagerListener
import org.evoleq.breed.lab.ui.ReplayAcquisition
import org.evoleq.breed.lab.LocalMissions
import org.evoleq.breed.lab.ReplaySelection
import org.evoleq.breed.lab.ReplayProjection
import org.evoleq.breed.lab.ui.ReplayPanel
import org.evoleq.breed.lab.ui.MissionBrowser
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text
import org.jetbrains.jewel.ui.component.TextField
import androidx.compose.foundation.text.input.TextFieldState
import com.intellij.ide.util.PropertiesComponent
import org.evoleq.breed.lab.ui.DemoPreviewPanel
import org.evoleq.breed.lab.ui.DemoPanel
import org.jetbrains.jewel.bridge.addComposeTab
import org.jetbrains.jewel.foundation.ExperimentalJewelApi
import java.nio.file.Path

class BreedLabToolWindowFactory : ToolWindowFactory {
    @OptIn(ExperimentalJewelApi::class)
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        ApplicationManager.getApplication().assertIsDispatchThread()
        val application = ApplicationManager.getApplication()
        val basePath = project.basePath
        fun local() = LocalMissions(Path.of(requireNotNull(basePath)))
        var replay by mutableStateOf<LoadedReplay?>(null)
        var replayError by mutableStateOf<String?>(null)
        var selectedEvent by mutableStateOf<ReplaySelection>(ReplaySelection.Latest)
        var reload by mutableStateOf<(() -> Unit)?>(null)
        var externalSource by mutableStateOf<Triple<String, String, String>?>(null)
        val contentManager = toolWindow.contentManager
        var replayContent: Content? = null
        fun replayIsValid() = !project.isDisposed && !contentManager.isDisposed &&
            replayContent?.isValid == true
        val requests = ReplayRequests(::replayIsValid)
        var pending: java.util.concurrent.Future<*>? = null
        val preferences = PropertiesComponent.getInstance(project)

        fun inspect(key: String, sourceLabel: String, load: (LocalMissions) -> ReplayProjection) {
            if (!replayIsValid()) return
            val request = requests.begin(key)
            pending?.cancel(false)
            replay = null
            replayError = "Loading replay…"
            val refresh = requests.refreshAction(request) { inspect(key, sourceLabel, load) }
            reload = refresh
            pending = application.executeOnPooledThread {
                val result = runCatching { load(local()) }
                application.invokeLater {
                    requests.ifCurrent(request) {
                        pending = null
                        result.onSuccess {
                            selectedEvent = when (val saved = preferences.getValue(request.eventPreferenceKey)) {
                                null -> ReplaySelection.Latest
                                "" -> ReplaySelection.Origin
                                else -> ReplaySelection.AcceptedEvent(saved)
                            }
                            replay = LoadedReplay(request, sourceLabel, it, refresh)
                            replayError = null
                        }.onFailure {
                            replayError = reportReplayFailure(it) { failure ->
                                Logger.getInstance(BreedLabToolWindowFactory::class.java)
                                    .warn("Replay acquisition failed", failure)
                            }
                        }
                    }
                }
            }
        }

        fun inspectExternal(source: Triple<String, String, String>) {
            val (folder, projectId, missionId) = source
            inspect("external:${folder.length}:$folder:${projectId.length}:$projectId:$missionId", folder) {
                it.replayExternal(Path.of(folder), Path.of(requireNotNull(basePath)).toRealPath(),
                    projectId, missionId)
            }
        }

        val catalog = MissionCatalog(
            hasProject = basePath != null,
            read = { local().list() },
            approve = { local().approve(it) },
            background = { work -> application.executeOnPooledThread { work() } },
            publish = { update -> application.invokeLater { if (!project.isDisposed) update() } },
        )
        var missionContent: Content? = null
        val missionHost = MissionGraphHost(catalog,
            contentIsValid = { !project.isDisposed && !contentManager.isDisposed && missionContent?.isValid == true },
            capture = { local().replayLocal(it) },
            background = { work ->
                val future = application.executeOnPooledThread { work() }
                val cancel: () -> Unit = { future.cancel(false); Unit }
                cancel
            },
            publish = { update -> application.invokeLater { if (!project.isDisposed) update() } },
        )
        val beforeMission = contentManager.contents
        toolWindow.addComposeTab("Mission") {
            MissionBrowser(catalog, missionHost)
        }
        missionContent = contentManager.contents.singleOrNull { candidate -> beforeMission.none { it === candidate } }
        missionContent?.let { content ->
            bindContentLifetime(project, toolWindow, content, missionHost::setActive,
                missionHost::revokeDisposal, missionHost::cleanupDisposed)
        } ?: missionHost.dispose()
        val editor = project.getService(LocalGraphEditorHost::class.java)
        toolWindow.addComposeTab("Editor") {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Lokaler Graph Editor")
                Text("Knoten, Gruppen und Verbindungen bearbeiten. Missionsdaten bleiben schreibgeschützt.")
                DefaultButton(onClick = editor::open, enabled = basePath != null) { Text("Editor öffnen / anzeigen") }
                Text("Öffnet den akzeptierten Editor in einem eigenen Fenster. Layout und Gruppentitel werden lokal gespeichert.")
                Text("Neue Verbindung und Knotentitel gelten derzeit für die geöffnete Sitzung.")
                editor.layoutPath?.let { Text("Layout: $it") }
                editor.error?.let { Text(it) }
            }
        }
        toolWindow.addComposeTab("Synthetic Demo") { DemoPanel() }
        val demoPreview = DemoPreviewHost()
        val beforePreview = contentManager.contents
        toolWindow.addComposeTab("Demo Preview (read only)") {
            val captured = demoPreview.token
            // Selection and pan recompositions must not replace/revoke the active capability.
            val viewport = remember(captured, demoPreview.observationGeneration) { demoPreview.viewport(captured) }
            DemoPreviewPanel(demoPreview.publication, demoPreview.selection(captured), viewport)
        }
        val previewContent = contentManager.contents.singleOrNull { candidate ->
            beforePreview.none { it === candidate }
        }
        if (previewContent != null) demoPreview.bind(contentManager, previewContent)
        else demoPreview.dispose()
        val externalFolder = TextFieldState()
        val externalProject = TextFieldState()
        val externalMission = TextFieldState()
        val priorContents = contentManager.contents
        toolWindow.addComposeTab("Replay") {
            val hostGeneration = requests.generation
            val sourceAdmission = requests.interaction()
            fun sourceAction(effect: () -> Unit) = requests.action(sourceAdmission, effect)
            Column(Modifier.fillMaxSize().padding(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DefaultButton(onClick = sourceAction {
                        if (!replayIsValid()) return@sourceAction
                        requests.clear()
                        pending?.cancel(false)
                        pending = null
                        reload = null
                        replay = null
                        replayError = null
                        catalog.refresh()
                    }) { Text("Sources") }
                    val retry = reload
                    if (replay == null && retry != null) {
                        DefaultButton(onClick = sourceAction(retry)) { Text("Refresh") }
                    }
                }
                replayError?.let { Text(it) }
                val current = replay
                if (current != null) {
                    val admission = requests.interaction(current.request)
                    key(current.request) {
                        ReplayPanel(current.projection, current.sourceLabel, selectedEvent, current.refresh,
                            acquisition = ReplayAcquisition("authorized", current.request.sourceKey,
                                current.projection.snapshot.state.mission, current.request.captureId, current.request.number, 0),
                            hostGeneration = hostGeneration,
                            hostEnabled = requests.isActive,
                            admit = { effect -> requests.admitted(admission, effect) },
                            observationChanged = { requests.nextObservation(admission) }) { event ->
                            requests.admitted(admission) {
                                selectedEvent = event
                                val saved = when (event) {
                                    ReplaySelection.Latest -> null
                                    ReplaySelection.Origin -> ""
                                    is ReplaySelection.AcceptedEvent -> event.id
                                }
                                preferences.setValue(current.request.eventPreferenceKey, saved)
                                requests.nextObservation(admission)
                            }
                        }
                    }
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (card in catalog.cards) {
                            DefaultButton(onClick = sourceAction {
                                inspect("local:${card.config}:${card.id}", card.config.toString()) { it.replayLocal(card) }
                            }, enabled = card.error == null) { Text(card.id) }
                            card.error?.let { Text(it) }
                        }
                        externalSource?.let { source ->
                            DefaultButton(onClick = sourceAction { inspectExternal(source) }) {
                                Text("${source.third} (external)")
                            }
                        }
                        Text("External source folder")
                        TextField(state = externalFolder)
                        Text("Authorized project identity")
                        TextField(state = externalProject)
                        Text("Expected mission identity")
                        TextField(state = externalMission)
                        DefaultButton(onClick = sourceAction {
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
        replayContent = contentManager.contents.singleOrNull { content ->
            priorContents.none { it === content }
        }
        val content = replayContent
        if (content == null) {
            replayError = "Replay unavailable: could not identify the Replay tab."
        } else {
            bindContentLifetime(project, toolWindow, content, requests::setActive, requests::dispose) {
                pending?.cancel(false)
                pending = null
            }
        }
        catalog.refresh()
    }

    /** Shared content listener seam. Visibility revokes input; only removal/disposal revokes ownership. */
    private fun bindContentLifetime(
        project: Project, toolWindow: ToolWindow, content: Content,
        setActive: (Boolean) -> Unit, revoke: () -> Unit, cleanup: () -> Unit,
    ) {
        val application = ApplicationManager.getApplication()
        val manager = toolWindow.contentManager
        lateinit var lifetime: ContentLifetime
        fun reconcile() {
            setActive(!lifetime.disposed && !project.isDisposed && !manager.isDisposed && content.isValid &&
                manager.selectedContent === content && toolWindow.isVisible)
        }
        val listener = object : ContentManagerListener {
            override fun contentAdded(event: ContentManagerEvent) {}
            override fun contentRemoveQuery(event: ContentManagerEvent) {
                if (event.content === content) {
                    lifetime.removalQuery(::reconcile)
                }
            }
            override fun contentRemoved(event: ContentManagerEvent) {
                if (event.content === content) lifetime.removed()
            }
            override fun selectionChanged(event: ContentManagerEvent) {
                if (event.content === content && event.operation == ContentManagerEvent.ContentOperation.remove)
                    setActive(false)
                else reconcile()
            }
        }
        manager.addContentManagerListener(listener)
        val connection = project.messageBus.connect(content)
        connection.subscribe(ToolWindowManagerListener.TOPIC, object : ToolWindowManagerListener {
            override fun stateChanged(toolWindowManager: ToolWindowManager) { reconcile() }
        })
        lifetime = ContentLifetime(
            owner = { clear ->
                if (application.isDispatchThread) clear() else application.invokeLater { clear() }
            },
            later = { update -> application.invokeLater { update() } },
            setActive = setActive,
            revoke = revoke,
            cleanup = {
                manager.removeContentManagerListener(listener)
                connection.disconnect()
                cleanup()
            },
        )
        reconcile()
        Disposer.register(content, Disposable { lifetime.dispose() })
    }

    private data class LoadedReplay(
        val request: ReplayRequests.Request,
        val sourceLabel: String,
        val projection: ReplayProjection,
        val refresh: () -> Unit,
    )
}
