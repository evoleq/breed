package org.evoleq.breed.lab.host

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.intellij.openapi.components.Service
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.PathManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.util.ui.UIUtil
import org.evoleq.breed.lab.ui.*
import java.awt.event.WindowEvent
import java.nio.file.Path
import java.security.MessageDigest
import javax.swing.SwingUtilities

/** Personal layout storage is outside the project checkout and all mission journals. */
internal fun localGraphEditorPath(configDirectory: Path, projectDirectory: String): Path {
    val key = MessageDigest.getInstance("SHA-256").digest(projectDirectory.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    return configDirectory.resolve("breed-lab").resolve("graphs").resolve("$key.json")
}

/** A project owns one normal editor window. Closing drains the existing storage queue. */
@Service(Service.Level.PROJECT)
internal class LocalGraphEditorHost(private val project: Project) : Disposable {
    var error by mutableStateOf<String?>(null)
        private set
    val layoutPath = project.basePath?.let { localGraphEditorPath(PathManager.getConfigDir(), it) }
    private val logger = Logger.getInstance(LocalGraphEditorHost::class.java)
    private val owner = LocalEditorWindowOwner { opened, ended ->
        val path = requireNotNull(layoutPath)
        val dark = UIUtil.isUnderDarcula()
        error = null
        // The accepted Compose application owns its event loop until its window closes.
        Thread({
            try {
                openLocalGraphEditor(
                    mutableStateOf(PreviewRevision(editorStarterRows(), editorStarterGeometry)),
                    settings = LocalGraphEditorSettings(path, titleEditing = true,
                        connections = ConnectionShowcaseMode.MANUAL, dark = dark, productWindow = true,
                        onWindow = { window ->
                            opened(object : LocalEditorWindow {
                                override fun focus() = SwingUtilities.invokeLater {
                                    if (window.isDisplayable) { window.toFront(); window.requestFocus() }
                                }
                                override fun requestClose() = SwingUtilities.invokeLater {
                                    window.dispatchEvent(WindowEvent(window, WindowEvent.WINDOW_CLOSING))
                                }
                            })
                        }),
                )
            } catch (failure: Exception) {
                logger.warn("Local graph editor failed", failure)
                ApplicationManager.getApplication().invokeLater {
                    if (!project.isDisposed) error = "Editor konnte nicht geöffnet werden: ${failure.message ?: failure.javaClass.simpleName}"
                }
            } finally { ended() }
        }, "Breed local graph editor").apply { isDaemon = true }.start()
    }

    fun open() {
        if (project.isDisposed || layoutPath == null) return
        owner.open()
    }
    override fun dispose() = owner.dispose()
}
