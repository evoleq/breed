package org.evoleq.breed.lab.ui

import kotlin.test.*

/** A green gallery is insufficient: this entry must exist in the shipped main source set. */
class LocalGraphEditorDeliveryTest {
    @Test fun acceptedEditorHasAProductionEntry() {
        val entry = runCatching { Class.forName("org.evoleq.breed.lab.ui.GraphEditorKt") }.getOrNull()
        assertNotNull(entry, "The accepted editor must be available to the installed plugin")
        assertTrue(entry.declaredMethods.any { it.name == "openLocalGraphEditor" })
        // IntelliJ's plugin classloader deliberately exposes no CodeSource.
        // inspect-zip.py verifies production packaging and excludes gallery drivers.
    }
    @Test fun editorLifetimeIsOwnedByThePluginProjectService() {
        val service = org.evoleq.breed.lab.host.LocalGraphEditorHost::class.java
            .getAnnotation(com.intellij.openapi.components.Service::class.java)
        assertNotNull(service, "Plugin unload must dispose the editor independently of project closure")
        assertTrue(com.intellij.openapi.components.Service.Level.PROJECT in service.value)
    }
}
