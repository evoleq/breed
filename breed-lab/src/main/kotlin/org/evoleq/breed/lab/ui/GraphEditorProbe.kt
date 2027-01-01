package org.evoleq.breed.lab.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.awt.Window
import java.nio.file.Path

internal data class AssignmentTrace(val requestId: String? = null, val intents: Int = 0,
    val writes: Int = 0, val receiptId: String? = null, val saved: Boolean = false)

internal data class GraphEditorObservation(
    val ready: Boolean = false,
    val contextNode: String? = null,
    val detailNode: String? = null,
    val graphHasFocus: Boolean = false,
    val bounds: Map<String, Rect> = emptyMap(),
    val expectedOwnerBounds: Rect? = null,
    val contextGroup: String? = null,
    val expectedTargets: Map<String, Rect> = emptyMap(),
    val acceptedLayout: GraphLayout? = null,
    val groupCounts: Map<String, Int> = emptyMap(),
    val assignmentTrace: AssignmentTrace = AssignmentTrace(),
    val density: Float = 1f,
    val confirmation: GraphPositionAction.Assign? = null,
    val assignmentProblem: AssignmentProblem? = null,
    val confirmationText: String? = null,
    val creationName: String? = null,
    val creationIntent: String? = null,
    val feedbackText: String = "",
    val connections: ConnectionSession = ConnectionSession(),
    val connectionReloads: Int = 0,
    val connectionReloadProblem: String? = null,
    val layoutWriteAttempts: Int = 0,
    val graphClicks: Int = 0,
    val contextOpen: Boolean = false,
    val titleToken: TitleToken? = null,
    val nodeTitles: Map<String, String> = emptyMap(),
    val titleBuffer: String? = null,
    val titleError: String? = null,
    val groupTitles: Map<String, String> = emptyMap(),
    val pendingGroupTitle: PendingGroupTitle? = null,
)

/** Optional measurement port. Product editing needs no driver, timer or proof files. */
internal interface GraphEditorProbe {
    val layoutPath: Path
    val widthDp: Int
    val connectionScope: String
    val connectionMode: ConnectionShowcaseMode?
    val connectionFixture: GraphEditorTemplate?
    var connectionScene: GraphHitScene?
    val connectionGuidance: String
    val connectionCursor: Offset?
    var graphHasFocus: Boolean
    val observation: GraphEditorObservation
    @Composable fun observe(value: GraphEditorObservation)
    fun measured(id: String): Modifier
    fun recordConnectionState(session: ConnectionSession, writeAttempts: Int)
    fun verifyConnectionFixture()
    fun start(window: Window, close: () -> Unit): () -> Unit
}
