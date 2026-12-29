package org.evoleq.breed.lab.ui

import kotlinx.serialization.json.*
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

internal data class LayoutPoint(val x: Float, val y: Float)
internal sealed interface LayoutMembership {
    data class Group(val id: String) : LayoutMembership
    data object Free : LayoutMembership
}
internal data class GraphLayout(
    val viewId: String,
    val positions: Map<String, LayoutPoint>,
    val memberships: Map<String, LayoutMembership> = emptyMap(),
    val groupBounds: Map<String, GraphBounds> = emptyMap(),
    val groupTitles: Map<String,String> = emptyMap(),
)

internal sealed interface LayoutRead {
    data object Missing : LayoutRead
    data class Loaded(val layout: GraphLayout) : LayoutRead
    data class Failed(val message: String) : LayoutRead
}

internal sealed interface LayoutWrite {
    data object Saved : LayoutWrite
    data class Failed(val message: String) : LayoutWrite
}

internal fun decodeGraphLayout(text: String, expectedViewId: String): GraphLayout {
    val root = Json.parseToJsonElement(text).jsonObject
    val version = root["schemaVersion"]?.jsonPrimitive?.intOrNull
    require(version == 1 || version == 2 || version == 3 || version == 4) { "Unbekannte Layoutversion" }
    require(root["viewId"]?.jsonPrimitive?.content == expectedViewId) { "Layout gehört zu einer anderen Ansicht" }
    require(root["coordinateSpace"]?.jsonPrimitive?.content == "dp") { "Unbekannte Koordinateneinheit" }
    val positions = requireNotNull(root["positions"]) { "Knotenpositionen fehlen" }.jsonObject.mapValues { (id, value) ->
        require(id.isNotBlank()) { "Leere Knoten-ID" }
        val point = value.jsonObject
        fun coordinate(name: String): Float {
            val primitive = requireNotNull(point[name]) { "Koordinate $name fehlt" }.jsonPrimitive
            require(!primitive.isString) { "Koordinate $name ist keine Zahl" }
            val number = requireNotNull(primitive.floatOrNull) { "Ungültige Koordinate $name" }
            require(number.isFinite()) { "Koordinate $name ist nicht endlich" }
            return number
        }
        LayoutPoint(coordinate("x"), coordinate("y"))
    }
    val memberships = if (version == 1) emptyMap() else
        requireNotNull(root["memberships"]) { "Gruppenzuordnung fehlt" }.jsonObject.mapValues { (id, value) ->
            require(id in positions) { "Gruppenzuordnung ohne Knotenposition" }
            val membership = value.jsonObject
            when (membership["kind"]?.jsonPrimitive?.content) {
                "free" -> LayoutMembership.Free
                "group" -> {
                    val group = requireNotNull(membership["groupId"]) { "Gruppen-ID fehlt" }.jsonPrimitive
                    require(group.isString && group.content.isNotBlank()) { "Ungültige Gruppen-ID" }
                    LayoutMembership.Group(group.content)
                }
                else -> throw IllegalArgumentException("Unbekannte Gruppenzuordnung")
            }
        }
    val groupBounds=if(version==1 || version==2) emptyMap() else requireNotNull(root["groupBounds"]) { "Gruppengrenzen fehlen" }
        .jsonObject.mapValues { (id,value) ->
            require(id.isNotBlank()) { "Leere Gruppen-ID" }
            val rect=value.jsonObject
            fun number(name: String): Float {
                val value=requireNotNull(rect[name]) { "Gruppenkoordinate fehlt" }.jsonPrimitive
                require(!value.isString) { "Gruppenkoordinate ist keine Zahl" }
                return requireNotNull(value.floatOrNull)
            }
            GraphBounds(number("x"),number("y"),number("width"),number("height")).also {
                require(it.finiteGeometry()) { "Ungültige Gruppengrenze" }
            }
        }
    val groupTitles=if(version!=4) emptyMap() else requireNotNull(root["groupTitles"]) { "Gruppendefinitionen fehlen" }
        .jsonObject.mapValues { (id,value) ->
            val title=value.jsonPrimitive
            require(id.isNotBlank() && id in groupBounds && title.isString && title.content.isNotBlank()) { "Ungültige Gruppendefinition" }
            title.content
        }
    return GraphLayout(expectedViewId,positions,memberships,groupBounds,groupTitles)
}

internal fun encodeGraphLayout(layout: GraphLayout): String {
    val json = buildJsonObject {
        put("schemaVersion", 4)
        put("viewId", layout.viewId)
        put("coordinateSpace", "dp")
        putJsonObject("positions") {
            for ((id, point) in layout.positions.toSortedMap()) {
                putJsonObject(id) {
                    put("x", point.x)
                    put("y", point.y)
                }
            }
        }
        putJsonObject("groupTitles") {
            for((id,title) in layout.groupTitles.toSortedMap()) put(id,title)
        }
        putJsonObject("groupBounds") {
            for((id,bounds) in layout.groupBounds.toSortedMap()) putJsonObject(id) {
                put("x",bounds.x);put("y",bounds.y);put("width",bounds.width);put("height",bounds.height)
            }
        }
        putJsonObject("memberships") {
            for ((id, membership) in layout.memberships.toSortedMap()) {
                putJsonObject(id) {
                    when (membership) {
                        LayoutMembership.Free -> put("kind", "free")
                        is LayoutMembership.Group -> {
                            put("kind", "group")
                            put("groupId", membership.id)
                        }
                    }
                }
            }
        }
    }
    return Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), json) + "\n"
}

internal fun restoreLayout(defaults: Map<String, LayoutPoint>, saved: GraphLayout): Map<String, LayoutPoint> =
    defaults + saved.positions.filterKeys { it in defaults }

/** Local view-state effects. The monitor covers JVM callers; the file lock covers other processes. */
internal class JsonGraphLayoutStore(path: Path, val viewId: String) {
    val path: Path = path.toAbsolutePath().normalize()

    fun read(): LayoutRead = try {
        readDocument()
    } catch (error: IOException) {
        LayoutRead.Failed(error.message ?: "Layout kann nicht gelesen werden")
    } catch (error: IllegalArgumentException) {
        LayoutRead.Failed(error.message ?: "Ungültiges Layout")
    }

    private fun readDocument(): LayoutRead =
        if (Files.notExists(path)) LayoutRead.Missing
        else LayoutRead.Loaded(decodeGraphLayout(Files.readString(path), viewId))

    /** Synchronous effect: return/throw settles the write before explicit recovery may start.
     * Only the title JSON member changes. No UI positions are accepted at this boundary. */
    fun renameGroupTitle(intent: GroupTitleIntent, declaredIds: Set<String>,
        fault: (GroupTitleWritePhase) -> Unit = {}): GroupTitleWriteResult = synchronized(writeMonitor) {
        var phase = GroupTitleWritePhase.BeforeMove
        fun result() = GroupTitleWriteResult(intent, if (phase == GroupTitleWritePhase.BeforeMove)
            GroupTitleOutcome.DefiniteFailure else GroupTitleOutcome.Uncertain)
        try {
            require(intent.change.target.viewId == viewId)
            require(intent.requestId.value.isNotBlank())
            withLayoutLock {
                val root = Json.parseToJsonElement(Files.readString(path)).jsonObject
                val patched = patchGroupTitle(root, viewId, intent.change, declaredIds)
                replaceAtomically(patched.toString()) { next ->
                    phase = next
                    fault(next)
                }
            }
            GroupTitleWriteResult(intent, GroupTitleOutcome.Saved)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            // Carry the settled observation through control flow; never report non-write after move.
            throw GroupTitleWriteCancelled(result(), cancelled)
        } catch (failure: Exception) {
            result()
        }
    }

    /** Caller must first settle the accepted writer and deliver its uncertain receipt.
     * This read takes the identical monitor and sibling lock; it never creates a document. */
    fun readGroupTitleRecovery(settled: GroupTitleWriteResult): GroupTitleFreshRead = synchronized(writeMonitor) {
        val intent = settled.intent
        val loaded = try {
            require(settled.outcome == GroupTitleOutcome.Uncertain)
            require(intent.change.target.viewId == viewId)
            withLayoutLock { readDocument() }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            LayoutRead.Failed(failure.message ?: "Layout kann nicht gelesen werden")
        }
        GroupTitleFreshRead(intent, loaded)
    }

    private fun <T> withLayoutLock(block: () -> T): T {
        val lockPath = path.resolveSibling(path.fileName.toString() + ".lock")
        return FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
            val lock = channel.tryLock() ?: throw IOException("Layout wird gerade von einem anderen Fenster gespeichert")
            lock.use { block() }
        }
    }

    fun saveNode(id: String, point: LayoutPoint): LayoutWrite = saveNodes(mapOf(id to point))

    fun saveNodes(positions: Map<String, LayoutPoint>, groupBounds: Map<String, GraphBounds> = emptyMap()): LayoutWrite =
        updateNodes(positions, emptyMap(),groupBounds)

    fun saveMembership(id: String, point: LayoutPoint, membership: LayoutMembership,
        positions: Map<String,LayoutPoint> = emptyMap(),groupBounds: Map<String,GraphBounds> = emptyMap()): LayoutWrite =
        updateNodes(positions+(id to point),mapOf(id to membership),groupBounds)

    fun saveCreatedGroup(creation: PendingGroupCreation): LayoutWrite = updateNodes(
        creation.positions,creation.nodeIds.associateWith { LayoutMembership.Group(creation.id) },
        creation.groupBounds,mapOf(creation.id to creation.title),
    )

    private fun updateNodes(positions: Map<String, LayoutPoint>, memberships: Map<String, LayoutMembership>,
        groupBounds: Map<String,GraphBounds>,groupTitles: Map<String,String> = emptyMap()): LayoutWrite =
        synchronized(writeMonitor) {
        try {
            require(positions.isNotEmpty() && positions.all { (id, point) -> id.isNotBlank() && point.x.isFinite() && point.y.isFinite() }) { "Ungültige Knotenposition" }
            require(memberships.all { (id, membership) -> id in positions && (membership !is LayoutMembership.Group || membership.id.isNotBlank()) }) { "Ungültige Gruppen-ID" }
            require(groupBounds.all { (id,bounds) -> id.isNotBlank() && bounds.finiteGeometry() }) { "Ungültige Gruppengrenze" }
            require(groupTitles.all { (id,title) -> id.isNotBlank() && title.isNotBlank() && id in groupBounds }) { "Ungültige Gruppendefinition" }
            Files.createDirectories(path.parent)
            withLayoutLock {
                    val current = when (val loaded = readDocument()) {
                        LayoutRead.Missing -> GraphLayout(viewId, emptyMap())
                        is LayoutRead.Loaded -> loaded.layout
                        is LayoutRead.Failed -> throw IOException(loaded.message)
                    }
                    require(groupTitles.keys.none { it in current.groupTitles || it in current.groupBounds }) { "Gruppen-ID bereits vergeben" }
                    val updated = current.copy(
                        positions = current.positions + positions,
                        memberships = current.memberships + memberships,
                        groupBounds = current.groupBounds + groupBounds,
                        groupTitles = current.groupTitles + groupTitles,
                    )
                    replaceAtomically(encodeGraphLayout(updated))
            }
            LayoutWrite.Saved
        } catch (error: OverlappingFileLockException) {
            LayoutWrite.Failed("Layout wird gerade von einem anderen Fenster gespeichert")
        } catch (error: IOException) {
            LayoutWrite.Failed(error.message ?: "Layout konnte nicht gespeichert werden")
        } catch (error: IllegalArgumentException) {
            LayoutWrite.Failed(error.message ?: "Ungültiges Layout")
        }
    }

    private fun replaceAtomically(text: String, phase: (GroupTitleWritePhase) -> Unit = {}) {
        val temporary = Files.createTempFile(path.parent, path.fileName.toString(), ".tmp")
        var primaryFailure: Throwable? = null
        try {
            FileChannel.open(temporary, StandardOpenOption.WRITE).use { output ->
                val bytes = ByteBuffer.wrap(text.toByteArray(Charsets.UTF_8))
                while (bytes.hasRemaining()) output.write(bytes)
                output.force(true)
            }
            phase(GroupTitleWritePhase.BeforeMove)
            phase(GroupTitleWritePhase.MoveStarted)
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            phase(GroupTitleWritePhase.AfterMove)
        } catch (failure: Throwable) {
            primaryFailure = failure
            throw failure
        } finally {
            try {
                Files.deleteIfExists(temporary)
            } catch (cleanup: Throwable) {
                val primary = primaryFailure
                if (primary == null) throw cleanup else primary.addSuppressed(cleanup)
            }
        }
    }

    private companion object {
        val writeMonitor = Any()
    }
}
