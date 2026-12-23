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
internal data class GraphLayout(val viewId: String, val positions: Map<String, LayoutPoint>)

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
    require(root["schemaVersion"]?.jsonPrimitive?.intOrNull == 1) { "Unbekannte Layoutversion" }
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
    return GraphLayout(expectedViewId, positions)
}

internal fun encodeGraphLayout(layout: GraphLayout): String {
    val json = buildJsonObject {
        put("schemaVersion", 1)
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

    fun saveNode(id: String, point: LayoutPoint): LayoutWrite = synchronized(writeMonitor) {
        try {
            require(id.isNotBlank() && point.x.isFinite() && point.y.isFinite()) { "Ungültige Knotenposition" }
            Files.createDirectories(path.parent)
            val lockPath = path.resolveSibling(path.fileName.toString() + ".lock")
            FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
                val lock = channel.tryLock() ?: throw IOException("Layout wird gerade von einem anderen Fenster gespeichert")
                lock.use {
                    val current = when (val loaded = readDocument()) {
                        LayoutRead.Missing -> GraphLayout(viewId, emptyMap())
                        is LayoutRead.Loaded -> loaded.layout
                        is LayoutRead.Failed -> throw IOException(loaded.message)
                    }
                    val updated = current.copy(positions = current.positions + (id to point))
                    replaceAtomically(encodeGraphLayout(updated))
                }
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

    private fun replaceAtomically(text: String) {
        val temporary = Files.createTempFile(path.parent, path.fileName.toString(), ".tmp")
        try {
            FileChannel.open(temporary, StandardOpenOption.WRITE).use { output ->
                val bytes = ByteBuffer.wrap(text.toByteArray(Charsets.UTF_8))
                while (bytes.hasRemaining()) output.write(bytes)
                output.force(true)
            }
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private companion object {
        val writeMonitor = Any()
    }
}
