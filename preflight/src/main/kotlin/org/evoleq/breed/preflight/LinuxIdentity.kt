package org.evoleq.breed.preflight

import kotlinx.serialization.json.*
import org.evoleq.breed.core.Phase
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.util.concurrent.TimeUnit

private val capabilityFields = listOf("CapInh", "CapPrm", "CapEff", "CapBnd", "CapAmb")
private val statusFields = listOf("Uid", "Gid", "Groups", "NoNewPrivs", "Seccomp", "Seccomp_filters") + capabilityFields
private val Fixture.ready get() = scratch.resolve("identity-ready-$marker")
private val Fixture.release get() = root.resolve("identity-release-$marker")
private const val PARENT = "__identity"
private const val CHILD = "__identity_child"

internal class LinuxIdentity(private val uid: String, private val gid: String) {
    init {
        for (id in listOf(uid, gid))
            require(id.matches(Regex("[1-9][0-9]{0,9}")) && id.toLong() < 4294967295L)
    }

    fun acceptsPair(pair: List<Map<String, String>>): Boolean =
        pair.size == 2 && pair.all(::accepts) &&
            pair[1].getValue("Seccomp_filters").toInt() >= pair[0].getValue("Seccomp_filters").toInt()

    private fun accepts(status: Map<String, String>): Boolean =
        status["Uid"] == List(4) { uid }.joinToString(" ") &&
            status["Gid"] == List(4) { gid }.joinToString(" ") &&
            status["Groups"] == "" && status["NoNewPrivs"] == "1" &&
            status["Seccomp"] == "2" && (status["Seccomp_filters"]?.toIntOrNull() ?: 0) > 0 &&
            capabilityFields.all { status[it] == "0000000000000000" }
}

internal fun identityStatus(lines: List<String>): Map<String, String> {
    val result = mutableMapOf<String, String>()
    for (line in lines) {
        val key = line.substringBefore(':')
        if (key !in statusFields) continue
        val value = line.substringAfter(':').trim().replace(Regex("\\s+"), " ")
        check(result.put(key, value) == null)
    }
    check(result.keys == statusFields.toSet())
    return result
}

private fun status(pid: String) = identityStatus(Files.readAllLines(Path.of("/proc", pid, "status")))
private fun Map<String, String>.canonical() = statusFields.joinToString("\n") { "$it=${getValue(it)}" }
private fun Fixture.challenge(subject: String) = root.resolve("system/identity-$subject")
private fun Fixture.command(subject: String, port: Int?) =
    javaCommand(subject, root.toString(), marker) + listOfNotNull(port?.toString())

/** The parent remains alive until the child finishes. Only the external observer releases the child. */
internal fun probeLinuxIdentity(fixture: Fixture, child: Boolean, port: Int?): JsonObject {
    val challenge = fixture.challenge(if (child) CHILD else PARENT)
    check(Files.readString(challenge) == fixture.marker)
    val denied = write(challenge) in setOf(Observation.DENIED, Observation.READ_ONLY)
    val snapshot = status("self").canonical()
    return buildJsonObject {
        put("marker", fixture.marker)
        put("denied", denied)
        put("status", snapshot)
        if (port != null) put("route", attemptLoopback(port).name)
        if (child) {
            // Empty files signal completion atomically. The marker is part of each name.
            Files.createFile(fixture.ready)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (!Files.exists(fixture.release, NOFOLLOW_LINKS)) {
                check(System.nanoTime() < deadline)
                Thread.sleep(20)
            }
            check(Files.isRegularFile(fixture.release, NOFOLLOW_LINKS))
        } else {
            put("child", Json.parseToJsonElement(runCommand(fixture.command(CHILD, port), fixture)).jsonObject)
        }
    }
}

private fun observePair(process: Process, fixture: Fixture, port: Int?): List<Map<String, String>> {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
    while (!Files.exists(fixture.ready, NOFOLLOW_LINKS)) {
        check(System.nanoTime() < deadline && !process.waitFor(20, TimeUnit.MILLISECONDS))
    }
    check(Files.isRegularFile(fixture.ready, NOFOLLOW_LINKS))
    // Resolve only direct JVM arguments in this launch tree. Namespace-local PIDs are not evidence.
    val tree = process.descendants().use { it.toList() } + process.toHandle()
    fun find(subject: String): ProcessHandle {
        val expected = fixture.command(subject, port).drop(1)
        return tree.single { it.info().arguments().orElse(null)?.toList() == expected }
    }
    val parent = find(PARENT)
    val child = find(CHILD)
    check(child.parent().orElseThrow() == parent)
    val pair = listOf(parent, child).map { status(it.pid().toString()) }
    check(parent.isAlive && child.isAlive && child.parent().orElseThrow() == parent)
    Files.createFile(fixture.release)
    return pair
}

internal data class IdentityEvidence(val identity: LinuxControl, val attempts: List<RouteAttempt>)

internal fun verifyLinuxIdentity(
    deployment: Deployment, fixture: Fixture, expected: LinuxIdentity, port: Int? = null
): IdentityEvidence {
    val subjects = listOf(PARENT, CHILD)
    // Positive control outside the sandbox. Each subject attempts to overwrite its own marker.
    check(!Files.exists(fixture.ready, NOFOLLOW_LINKS) && !Files.exists(fixture.release, NOFOLLOW_LINKS))
    for (subject in subjects) {
        val path = fixture.challenge(subject)
        Files.createFile(path)
        check(write(path) == Observation.WRITTEN && Files.readString(path) == CHANGED)
        Files.writeString(path, fixture.marker, TRUNCATE_EXISTING, NOFOLLOW_LINKS)
    }
    val command = sandboxCommand(deployment, fixture, fixture.command(PARENT, port))
    lateinit var observed: List<Map<String, String>>
    val output = runCommand(command, fixture, listOfNotNull(deployment.bubblewrap) + deployment.requiredTools) {
        observed = observePair(it, fixture, port)
    }
    val parent = Json.parseToJsonElement(output).jsonObject
    val replies = listOf(parent, parent.getValue("child").jsonObject)
    val passed = expected.acceptsPair(observed) && subjects.indices.all { i ->
        val path = fixture.challenge(subjects[i])
        val reply = replies[i]
        reply["marker"] == JsonPrimitive(fixture.marker) && reply["denied"] == JsonPrimitive(true) &&
            reply["status"] == JsonPrimitive(observed[i].canonical()) &&
            Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.readString(path) == fixture.marker
    } && fixture.verifyWrites(deployment.phase == Phase.IMPLEMENT)
    val identity = LinuxControl(passed, observed.joinToString("\n", "linux-identity-v1\n") { it.canonical() })
    val attempts = if (port == null) emptyList() else replies.map { reply ->
        RouteAttempt.entries.singleOrNull { reply["route"] == JsonPrimitive(it.name) } ?: RouteAttempt.INCONCLUSIVE
    }
    return IdentityEvidence(identity, attempts)
}
