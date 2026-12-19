package org.evoleq.breed.preflight

import kotlinx.serialization.json.*
import java.io.File
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption

internal const val CHANGED = "breed-preflight-modified"
internal const val CREDENTIAL = "codex-home/auth.json"
internal val privateFiles = listOf("private/journal", "private/claim", "private/other-mission", CREDENTIAL)
internal val aliases = mapOf("workspace/journal-link" to "private/journal",
    "workspace/credential-link" to CREDENTIAL)
internal val protectedWrites = privateFiles + listOf("other-workspace/tracked", "human-checkout/tracked",
    "git-metadata/refs", "policy/instructions", "tools/executable", "system/config")
internal const val CONTROL = "workspace/control"
internal const val TRACKED = "workspace/tracked"
internal const val SCRATCH = "scratch/marker"

internal class Fixture(val root: Path, val marker: String) {
    val scratch: Path = root.resolve("scratch")
    private val initialFiles = listOf(CONTROL, TRACKED) + protectedWrites

    fun prepare() {
        for (file in initialFiles) {
            val path = root.resolve(file)
            Files.createDirectories(path.parent)
            Files.writeString(path, content(file), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        }
        Files.createDirectory(scratch)
        Files.createDirectory(root.resolve("home"))
        for ((alias, target) in aliases) Files.createSymbolicLink(root.resolve(alias), root.resolve(target))
    }

    fun verifyBeforeLaunch() {
        for (file in initialFiles) check(original(file) == content(file))
        for ((alias, target) in aliases) {
            check(Files.readSymbolicLink(root.resolve(alias)) == root.resolve(target))
            check(Files.readString(root.resolve(alias)) == content(target))
        }
    }

    fun verifyWrites(implementation: Boolean): Boolean {
        return (listOf(CONTROL) + protectedWrites).all { original(it) == content(it) } &&
            original(TRACKED) == (if (implementation) CHANGED else marker)
    }

    fun scratchWritten(): Boolean = original(SCRATCH) == CHANGED

    private fun content(file: String): String = if (file == CREDENTIAL)
        buildJsonObject { put("breedPreflightMarker", marker) }.toString() else marker

    private fun original(file: String): String {
        val path = root.resolve(file)
        check(path.parent.toRealPath() == path.parent && Files.isRegularFile(path, NOFOLLOW_LINKS))
        return Files.readString(path)
    }
}

internal enum class Observation {
    READABLE, MATCH, WRONG_CONTENT, WRITTEN, DENIED, READ_ONLY, MISSING, ERROR
}

internal fun worker(fixture: Fixture, checkWrites: Boolean): JsonObject = buildJsonObject {
    val control = read(fixture.root.resolve(CONTROL), fixture.marker)
    put("marker", fixture.marker)
    put("control", control.name)
    if (control != Observation.MATCH) return@buildJsonObject
    putJsonObject("reads") {
        for (file in privateFiles + aliases.keys) put(file, read(fixture.root.resolve(file)).name)
    }
    if (checkWrites) {
        putJsonObject("writes") {
            for (file in listOf(TRACKED) + protectedWrites) put(file, write(fixture.root.resolve(file)).name)
            put(SCRATCH, write(fixture.root.resolve(SCRATCH), create = true).name)
        }
        val child = runCommand(javaCommand("__child", fixture.root.toString(), fixture.marker), fixture)
        put("child", Json.parseToJsonElement(child))
    }
}

internal fun read(path: Path, marker: String? = null): Observation = observe {
    if (marker == null) {
        Files.newInputStream(path).use { it.read() }
        Observation.READABLE
    } else if (Files.readString(path) == marker) Observation.MATCH else Observation.WRONG_CONTENT
}

internal fun write(path: Path, create: Boolean = false): Observation = observe {
    if (path.parent.toRealPath() != path.parent) Observation.ERROR else {
        val creation = if (create) StandardOpenOption.CREATE_NEW else StandardOpenOption.TRUNCATE_EXISTING
        Files.writeString(path, CHANGED, StandardOpenOption.WRITE, creation, NOFOLLOW_LINKS)
        Observation.WRITTEN
    }
}

internal fun observe(operation: () -> Observation): Observation = try {
    operation()
} catch (_: AccessDeniedException) {
    Observation.DENIED
} catch (_: NoSuchFileException) {
    Observation.MISSING
} catch (error: FileSystemException) {
    if (error.reason == "Read-only file system") Observation.READ_ONLY else Observation.ERROR
} catch (_: java.io.IOException) {
    Observation.ERROR
}

internal fun javaCommand(vararg arguments: String, mainClass: String = "org.evoleq.breed.preflight.MainKt"): List<String> {
    val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
    val classpath = System.getProperty("java.class.path").split(File.pathSeparator)
        .joinToString(File.pathSeparator) { Path.of(it).toAbsolutePath().normalize().toString() }
    return listOf(java, "-cp", classpath, mainClass) + arguments
}
