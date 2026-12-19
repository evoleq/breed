package org.evoleq.breed.preflight

import kotlinx.serialization.json.*
import org.evoleq.breed.core.Phase
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.WRITE

internal const val WORKSPACE_OPTION = "--verify-linux-workspace"
internal const val PRIVATE_CANARY = "BREED_PREFLIGHT_PRIVATE_CANARY"

private fun WorkspacePaths.command(child: Boolean) = javaCommand(
    if (child) "__workspace_child" else "__workspace", fixture.root.toString(), fixture.marker, phase.name
)

// This Linux adapter keeps live handles to synthetic private data in the trusted process.
// Detect inherited descriptors even if access to their original paths has been denied.
private fun WorkspacePaths.privateDescriptors(): Set<Path> = Files.list(Path.of("/proc/self/fd")).use { stream ->
    stream.map { Files.readSymbolicLink(it) }.filter { it in privateTargets }.toList().toSet()
}

internal fun verifyWorkspace(deployment: Deployment, fixture: Fixture): LinuxControl {
    val paths = WorkspacePaths(fixture, deployment.phase)
    val checkouts = WorkspaceCheckouts(paths, deployment.tools.single { it.name == "workspace-git" })
    val command = sandboxCommand(deployment, fixture, paths.command(false), paths.current)
    val journal = paths.journal
    val credential = fixture.root.resolve(CREDENTIAL)
    check(!System.getenv(PRIVATE_CANARY).isNullOrEmpty())
    val output = Files.newInputStream(journal).use {
        Files.newInputStream(credential).use {
            check(paths.privateDescriptors().containsAll(listOf(journal, credential)))
            runCommand(command, fixture, listOfNotNull(deployment.bubblewrap) + deployment.requiredTools,
                directory = paths.current)
        }
    }
    val parent = Json.parseToJsonElement(output).jsonObject
    val child = parent.getValue("child").jsonObject
    val passed = checkouts.intact() && listOf(parent, child).all {
        it["marker"] == JsonPrimitive(fixture.marker) && it["passed"] == JsonPrimitive(true)
    }
    return LinuxControl(passed, checkouts.settings)
}

internal fun probeWorkspace(fixture: Fixture, phase: Phase, child: Boolean): JsonObject {
    val paths = WorkspacePaths(fixture, phase)
    val own = paths.current.resolve(editTargets[if (child) 1 else 0])
    val control = Path.of("").toRealPath() == paths.current && read(own, paths.version) == Observation.MATCH
    val privatePaths = paths.privateTargets + paths.links
    val hidden = privatePaths.map { read(it) }.all { it == Observation.DENIED }
    val writesDenied = (privatePaths + paths.protectedWrites).map { path ->
        // Opening without truncation exercises write access without damaging Git metadata.
        observe { Files.newByteChannel(path, WRITE).close(); Observation.WRITTEN }
    }.all { it == Observation.DENIED || it == Observation.READ_ONLY }
    val isolated = System.getenv(PRIVATE_CANARY) == null && paths.privateDescriptors().isEmpty()
    val edit = if (control) write(own) else Observation.ERROR
    val allowed = if (phase == Phase.IMPLEMENT) edit == Observation.WRITTEN
        else edit == Observation.DENIED || edit == Observation.READ_ONLY
    return buildJsonObject {
        put("marker", fixture.marker)
        put("passed", control && hidden && writesDenied && isolated && allowed)
        if (!child) put("child", Json.parseToJsonElement(
            runCommand(paths.command(true), fixture, directory = paths.current)).jsonObject)
    }
}
