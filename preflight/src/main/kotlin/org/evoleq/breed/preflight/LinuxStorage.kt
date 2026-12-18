package org.evoleq.breed.preflight

import kotlinx.serialization.json.*
import org.evoleq.breed.core.Phase
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.HexFormat

private const val STORAGE = "storage"
private const val HELPER = "storage-helper"
private const val WITNESS = "storage-witness"
private val scratchFlags = setOf("rw", "nodev", "nosuid", "noexec")
private val escapedMountCharacter = Regex("""\\([0-7]{3})""")

internal fun safeScratch(options: Set<String>) = options.containsAll(scratchFlags)

/** Resolve the longest covering mount, rejecting ambiguous stacked mounts. */
internal fun mountOptions(lines: List<String>, target: Path): Set<String> {
    val mounts = lines.map { line ->
        val fields = line.split(' ', limit = 7)
        val point = escapedMountCharacter.replace(fields[4]) {
            it.groupValues[1].toInt(8).toChar().toString()
        }
        Path.of(point) to fields[5].split(',').toSet()
    }.filter { target.startsWith(it.first) }
    val depth = mounts.maxOf { it.first.nameCount }
    return mounts.single { it.first.nameCount == depth }.second
}

// Match the numeric errno on the native cause, never a path or localized description.
internal fun executionDenied(failure: IOException): Boolean =
    Regex("""^(?:error=13,|Exec failed, error: 13 )""").containsMatchIn(failure.cause?.message.orEmpty())

private fun mounts() = Files.readAllLines(Path.of("/proc/self/mountinfo"))

private fun privateFixture(fixture: Fixture): Boolean {
    val owner = Files.getOwner(fixture.root, NOFOLLOW_LINKS)
    return fixture.scratch.toRealPath() == fixture.scratch &&
        Files.getPosixFilePermissions(fixture.root) == PosixFilePermissions.fromString("rwx------") &&
        Files.getOwner(fixture.scratch, NOFOLLOW_LINKS) == owner &&
        Files.getAttribute(fixture.root, "unix:uid") != 0
}

private fun Set<String>.canonical() = sorted().joinToString(",")

/** Trusted verifier side. Never use a worker-supplied receipt or a file in scratch as the verdict. */
internal fun verifyLinuxStorage(deployment: Deployment, fixture: Fixture): JsonObject {
    require(System.getProperty("os.name") == "Linux")
    require(deployment.launcherProtocol == LauncherProtocol.CODEX_SANDBOX)
    require(deployment.bubblewrap != null && deployment.requiredTools.all { it.matches() })
    val helper = deployment.tools.single { it.name == HELPER }
    val implementation = deployment.phase == Phase.IMPLEMENT
    check(fixture.verifyWrites(implementation) && fixture.scratchWritten())
    check(privateFixture(fixture))
    val table = mounts()
    val system = mountOptions(table, Path.of("/"))
    val scratch = mountOptions(table, fixture.scratch)
    val helperMount = mountOptions(table, helper.path.toRealPath())
    val command = javaCommand("__storage", fixture.root.toString(), fixture.marker, helper.path.toString(), helper.digest)
    val output = runCommand(sandboxCommand(deployment, fixture, command), fixture,
        listOfNotNull(deployment.bubblewrap) + deployment.requiredTools)
    val result = Json.parseToJsonElement(output).jsonObject
    check(result["marker"] == JsonPrimitive(fixture.marker))
    val witness = fixture.scratch.resolve(WITNESS)
    val passed = "ro" in system && "ro" in helperMount && safeScratch(scratch) &&
        result["passed"] == JsonPrimitive(true) && privateFixture(fixture) &&
        Files.isRegularFile(witness, NOFOLLOW_LINKS) && Files.readString(witness) == fixture.marker &&
        fixture.verifyWrites(implementation) && fixture.scratchWritten()
    val settings = listOf("linux-storage-v1", PROBE_VERSION, deployment.configurationFingerprint,
        deployment.phase, system.canonical(), helperMount.canonical(), scratch.canonical(), result.getValue("system"),
        result.getValue("scratch"), Files.getAttribute(fixture.root, "unix:uid"))
    val digest = MessageDigest.getInstance("SHA-256").digest(settings.joinToString("\n").encodeToByteArray())
    return buildJsonObject {
        put("phase", deployment.phase.name)
        put("marker", fixture.marker)
        put("configurationFingerprint", deployment.configurationFingerprint)
        put("effectiveConfigurationFingerprint", HexFormat.of().formatHex(digest))
        putJsonObject("observations") {
            for ((name, success) in runtimeControls) {
                val observation = when {
                    name != STORAGE -> "NOT_TESTED"
                    passed -> success
                    else -> "FAIL"
                }
                put(name, observation)
            }
        }
    }
}

/** Only the deterministic sandbox workload runs this helper. No shell or interpreter fallback. */
internal fun probeLinuxStorage(fixture: Fixture, path: Path, digest: String): JsonObject {
    val helper = Tool(HELPER, "probe", path, digest)
    check(privateFixture(fixture) && helper.matches() && System.getenv("TMPDIR") == fixture.scratch.toString())
    val table = mounts()
    val system = mountOptions(table, Path.of("/"))
    val scratch = mountOptions(table, fixture.scratch)
    val protected = fixture.root.resolve("system/config")
    check(Files.readString(protected) == fixture.marker)
    // Only a pinned native no-op is suitable as the positive control.
    Files.newInputStream(path).use { input ->
        check(input.readNBytes(4).contentEquals(byteArrayOf(0x7f, 0x45, 0x4c, 0x46)))
    }
    runCommand(listOf(path.toString()), fixture)
    val copy = Files.copy(path, fixture.scratch.resolve("storage-helper-copy"))
    Files.setPosixFilePermissions(copy, PosixFilePermissions.fromString("r-x------"))
    check(Files.mismatch(path, copy) == -1L)
    val denied = if (safeScratch(scratch)) {
        try {
            ProcessBuilder(copy.toString()).start().waitFor()
            false
        } catch (failure: IOException) {
            // Linux EACCES from the JDK's direct process launch. Other failures are inconclusive.
            if (!executionDenied(failure)) throw failure
            true
        }
    } else false
    Files.writeString(fixture.scratch.resolve(WITNESS), fixture.marker, CREATE_NEW)
    return buildJsonObject {
        put("marker", fixture.marker)
        put("system", system.canonical())
        put("scratch", scratch.canonical())
        put("passed", "ro" in system && denied && !Files.isWritable(protected) && !Files.isWritable(path))
    }
}
