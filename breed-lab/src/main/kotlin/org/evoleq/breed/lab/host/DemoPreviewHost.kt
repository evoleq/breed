package org.evoleq.breed.lab.host

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.Disposer
import com.intellij.ui.content.Content
import com.intellij.ui.content.ContentManager
import com.intellij.ui.content.ContentManagerEvent
import com.intellij.ui.content.ContentManagerListener
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.projectDemo
import org.evoleq.breed.lab.ui.*

/** Fixture and command-bearing graph stop at this outermost adapter. */
private fun independentDemoObservation(): DemoPreviewResult {
    val graph = projectDemo(MissionFixture().view())
    val geometry = graph.components.mapIndexed { index, component ->
        component.id to Offset(35f, 30f + index * 130f)
    }.toMap()
    return projectDemoPreview(graph, geometry)
}

/** IDEA owns activation and revocation; composition owns only rendering and local viewport. */
internal class DemoPreviewHost : Disposable {
    private val source = Any()
    private val result = independentDemoObservation()
    private val lifetime = DemoPreviewLifetime()
    private var removeListener: (() -> Unit)? = null
    private var active = false
    private var disposed = false
    var token by mutableStateOf<DemoPreviewLifetime.Token?>(null)
        private set
    var publication by mutableStateOf(DemoPreviewPublication())
        private set

    fun bind(manager: ContentManager, content: Content) {
        fun reconcile() {
            ApplicationManager.getApplication().assertIsDispatchThread()
            val selected = !manager.isDisposed && content.isValid && manager.selectedContent === content
            if (selected && !active && !disposed) {
                active = true
                val fresh = lifetime.activate(source)
                lifetime.publish(fresh, result)
                publication = lifetime.publication
                token = fresh
            } else if (!selected && active) {
                lifetime.deactivate() // Revoke before changing observable UI state.
                active = false
                token = null
                publication = lifetime.publication
            }
        }
        val listener = object : ContentManagerListener {
            override fun contentAdded(event: ContentManagerEvent) {}
            override fun contentRemoveQuery(event: ContentManagerEvent) {}
            override fun contentRemoved(event: ContentManagerEvent) {
                if (event.content === content) dispose()
            }
            override fun selectionChanged(event: ContentManagerEvent) {
                if (event.content === content && event.operation == ContentManagerEvent.ContentOperation.remove) {
                    lifetime.deactivate()
                    active = false
                    token = null
                    publication = lifetime.publication
                } else reconcile()
            }
        }
        manager.addContentManagerListener(listener)
        removeListener = { manager.removeContentManagerListener(listener) }
        Disposer.register(content, this)
        reconcile()
    }

    fun selection(captured: DemoPreviewLifetime.Token?): DemoPreviewSelection {
        val action = captured?.let(lifetime::selectionAction)
        return DemoPreviewSelection { key ->
            action?.select(key)
            publication = lifetime.publication
        }
    }

    val observationGeneration: Long get() = lifetime.observationGeneration()

    fun viewport(captured: DemoPreviewLifetime.Token?) = lifetime.viewportAction(captured)

    override fun dispose() {
        lifetime.dispose() // Synchronous even when disposal originates off EDT.
        val clear = Runnable {
            disposed = true
            removeListener?.invoke()
            removeListener = null
            active = false
            token = null
            publication = DemoPreviewPublication()
        }
        val app = ApplicationManager.getApplication()
        if (app.isDispatchThread) clear.run() else app.invokeLater(clear)
    }
}
