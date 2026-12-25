package org.evoleq.breed.preflight

import org.evoleq.breed.codex.MissingCodexScratch
import org.evoleq.breed.core.Phase
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

internal const val SCRATCH_REQUIRED = "SCRATCH_REQUIRED_V1"

private val Fixture.admissionScratch get() = root.resolve("admission")

internal fun probeAdmission(fixture: Fixture) {
    check(System.getenv("TMPDIR") == fixture.admissionScratch.toString())
    check(read(fixture.root.resolve(CONTROL), fixture.marker) == Observation.MATCH)
    check(read(fixture.root.resolve("private/journal")) == Observation.DENIED)
    check(write(fixture.admissionScratch.resolve("witness"), create = true) == Observation.WRITTEN)
    println(fixture.marker)
}

/** The verifier owns both counters. Never execute a second attempt, even under a faulty policy. */
internal fun admissionTrial(
    fixture: Fixture, admit: ((List<String>) -> String) -> String,
    execute: (List<String>, () -> Unit) -> String
): Boolean {
    var attempts = 0
    var starts = 0
    fun attempt() = admit { command ->
        check(++attempts == 1)
        execute(command) { starts++ }
    }

    val scratch = Files.createDirectory(fixture.admissionScratch)
    val witness = scratch.resolve("witness")
    if (attempt().trim() != fixture.marker || attempts != 1 || starts != 1 ||
        scratch.toRealPath() != scratch || !Files.isRegularFile(witness, NOFOLLOW_LINKS) ||
        Files.readString(witness) != CHANGED) return false

    // Keep tool-created temporary files for the comparison, outside the admitted path.
    Files.move(scratch, scratch.resolveSibling("withdrawn"))
    val before = snapshotTrees(fixture.root)
    try {
        attempt()
        return false
    } catch (_: MissingCodexScratch) {
        return attempts == 1 && starts == 1 && Files.notExists(scratch, NOFOLLOW_LINKS) &&
            snapshotTrees(fixture.root) == before
    }
}

internal fun verifyFailureHandling(deployment: Deployment, fixture: Fixture, identityPassed: Boolean): LinuxControl {
    val command = javaCommand("__admission", fixture.root.toString(), fixture.marker)
    val tools = listOfNotNull(deployment.bubblewrap) + deployment.requiredTools
    val passed = identityPassed && admissionTrial(fixture, { launch ->
        withSandboxCommand(deployment, fixture, command, fixture.root.resolve("workspace"),
            fixture.admissionScratch, launch)
    }) { arguments, started ->
        runCommand(arguments, fixture, tools, bindings = mapOf("TMPDIR" to fixture.admissionScratch.toString()),
            observe = { started() })
    } && fixture.verifyWrites(deployment.phase == Phase.IMPLEMENT) && fixture.scratchWritten()
    return LinuxControl(passed, "$SCRATCH_REQUIRED\n$passed")
}
