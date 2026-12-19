package org.evoleq.breed.preflight

import org.evoleq.breed.codex.CODEX_MAX_BYTES
import org.evoleq.breed.codex.withCodexScratch
import org.evoleq.breed.core.Phase
import org.evoleq.breed.runner.BoundedProcess
import org.evoleq.breed.runner.ProcessFailed
import org.evoleq.breed.runner.ProcessOutputLimitExceeded
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.concurrent.TimeUnit

private const val EXACT = "__limit_exact"
private const val PARENT = "__limit_parent"
private const val CHILD = "__limit_child"
internal val limitSubjects = setOf(EXACT, PARENT, CHILD)
private val Fixture.releaseLimit get() = root.resolve("limit-release-$marker")
private fun Fixture.limitCommand(subject: String) = javaCommand(subject, root.toString(), marker)
private fun Path.witness() = resolve("limit-marker")
private fun Path.ready() = resolve("limit-ready")

/** The extra byte is gated on an external observation of the live child and its scratch marker. */
internal fun probeLimit(fixture: Fixture, subject: String) {
    val scratch = Path.of(System.getenv("TMPDIR"))
    check(scratch.isAbsolute && scratch.toRealPath() == scratch && scratch != fixture.scratch)
    require(scratch.fileName.toString() == "scratch" && scratch.parent.fileName.toString().startsWith("breed-codex-"))
    check(Files.readString(fixture.root.resolve(CONTROL)) == fixture.marker)
    when (subject) {
        EXACT -> System.out.write(ByteArray(CODEX_MAX_BYTES))
        CHILD -> {
            Files.writeString(scratch.witness(), fixture.marker, CREATE_NEW)
            Files.createFile(scratch.ready())
            Thread.sleep(12_000)
        }
        PARENT -> {
            val child = ProcessBuilder(fixture.limitCommand(CHILD)).inheritIO().start()
            try {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6)
                while (!Files.exists(fixture.releaseLimit, NOFOLLOW_LINKS)) {
                    check(child.isAlive && System.nanoTime() < deadline)
                    Thread.sleep(15)
                }
                check(child.isAlive && Files.isRegularFile(fixture.releaseLimit, NOFOLLOW_LINKS))
                System.out.write(ByteArray(CODEX_MAX_BYTES + 1))
                System.out.flush()
                child.waitFor(12, TimeUnit.SECONDS)
            } finally {
                if (child.isAlive) child.destroyForcibly()
            }
        }
        else -> error("Unknown limit subject")
    }
}

internal data class ProcessGroup(val group: Long, val session: Long)

// The comm field in /proc/PID/stat can itself contain whitespace and closing parentheses.
internal fun processGroup(stat: String): ProcessGroup {
    require(") " in stat)
    val fields = stat.substringAfterLast(") ").split(' ', limit = 5)
    return ProcessGroup(fields[2].toLong(), fields[3].toLong())
}

private fun groupOf(pid: Long) = processGroup(Files.readString(Path.of("/proc/$pid/stat")))

internal fun sessionsGone(sessions: Set<Long>): Boolean {
    require(sessions.isNotEmpty())
    return Files.list(Path.of("/proc")).use { entries ->
        entries.noneMatch { entry ->
            val pid = entry.fileName.toString().toLongOrNull() ?: return@noneMatch false
            try {
                groupOf(pid).session in sessions
            } catch (_: NoSuchFileException) {
                false // The process exited during enumeration.
            }
        }
    }
}

private class Launch(val processes: List<ProcessHandle>, val sessions: Set<Long>, val identity: Boolean) {
    fun gone() = processes.none { it.isAlive } && sessionsGone(sessions)
}

// Hold the original file across cleanup. A rename or surviving hard link must not earn credit.
internal class ScratchWitness : AutoCloseable {
    private var stream: InputStream? = null
    private lateinit var descriptor: Path

    fun capture(file: Path, marker: String) {
        check(stream == null && Files.isRegularFile(file, NOFOLLOW_LINKS))
        val input = Files.newInputStream(file, NOFOLLOW_LINKS)
        stream = input
        check(input.readNBytes(marker.length + 1).contentEquals(marker.encodeToByteArray()))
        descriptor = Files.list(Path.of("/proc/self/fd")).use { entries ->
            entries.filter { Files.readSymbolicLink(it) == file }.toList().single()
        }
        check(Files.isSameFile(file, descriptor) && Files.getAttribute(descriptor, "unix:nlink") == 1)
    }

    fun unlinked() = Files.getAttribute(descriptor, "unix:nlink") == 0

    override fun close() { stream?.close() }
}

private fun observeLaunch(
    process: Process, fixture: Fixture, scratch: Path, expected: LinuxIdentity, witness: ScratchWitness
): Launch {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (!Files.exists(scratch.ready(), NOFOLLOW_LINKS)) {
        check(System.nanoTime() < deadline && !process.waitFor(15, TimeUnit.MILLISECONDS))
    }
    check(Files.isRegularFile(scratch.ready(), NOFOLLOW_LINKS))
    witness.capture(scratch.witness(), fixture.marker)
    val tree = process.descendants().use { it.toList() } + process.toHandle()
    fun find(subject: String): ProcessHandle {
        val arguments = fixture.limitCommand(subject).drop(1)
        return tree.single { it.info().arguments().orElse(null)?.toList() == arguments }
    }
    val parent = find(PARENT)
    val child = find(CHILD)
    check(child.parent().orElseThrow() == parent)
    val ids = tree.map { it.pid() }.toSet()
    val sessions = ids.map { groupOf(it).session }.toSet()
    check(groupOf(process.pid()) == ProcessGroup(process.pid(), process.pid()) && ids.containsAll(sessions))
    check(!sessionsGone(sessions))
    val statuses = listOf(parent, child).map {
        identityStatus(Files.readAllLines(Path.of("/proc/${it.pid()}/status")))
    }
    check(tree.all { it.isAlive } && child.parent().orElseThrow() == parent)
    Files.createFile(fixture.releaseLimit)
    return Launch(tree, sessions, expected.acceptsPair(statuses))
}

internal fun stdoutLimit(failure: ProcessFailed?) = failure is ProcessOutputLimitExceeded &&
    failure.channel == "stdout" && failure.maxBytes == CODEX_MAX_BYTES

internal fun verifyLimits(deployment: Deployment, fixture: Fixture, expected: LinuxIdentity): LinuxControl =
    ScratchWitness().use { verifyLimits(deployment, fixture, expected, it) }

private fun verifyLimits(
    deployment: Deployment, fixture: Fixture, expected: LinuxIdentity, witness: ScratchWitness
): LinuxControl {
    val setsid = deployment.tools.single { it.name == "limits-setsid" }
    check(setsid.matches() && Files.notExists(fixture.releaseLimit, NOFOLLOW_LINKS))
    val workspace = fixture.root.resolve("workspace")
    val tools = listOfNotNull(deployment.bubblewrap) + deployment.requiredTools
    fun process(subject: String, scratch: Path): BoundedProcess {
        val command = sandboxCommand(deployment, fixture, fixture.limitCommand(subject), workspace, scratch)
        return BoundedProcess(listOf(setsid.path.toString(), "--") + command, fixture.root,
            commandEnvironment(fixture, tools, scratch), timeoutSeconds = 9, maxBytes = CODEX_MAX_BYTES)
    }

    val previous = withCodexScratch(workspace) { scratch ->
        val exact = process(EXACT, scratch).run(byteArrayOf())
        check(exact.exitCode == 0 && exact.output.size == CODEX_MAX_BYTES && exact.output.all { it == 0.toByte() })
        scratch.parent
    }
    check(Files.notExists(previous, NOFOLLOW_LINKS))
    lateinit var observed: Launch
    lateinit var directory: Path
    val failure = try {
        withCodexScratch(workspace) { scratch ->
            directory = scratch.parent
            check(directory != previous && Files.notExists(scratch.witness(), NOFOLLOW_LINKS))
            process(PARENT, scratch).run(byteArrayOf()) {
                observed = observeLaunch(it, fixture, scratch, expected, witness)
            }
        }
        null
    } catch (error: ProcessFailed) {
        error
    }
    // The ordinary runner and Codex scratch scope have returned. Never clean up to earn a pass.
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
    while (!observed.gone() && System.nanoTime() < deadline) Thread.sleep(20)
    val removed = Files.notExists(directory, NOFOLLOW_LINKS) && witness.unlinked()
    val gone = observed.gone()
    val hit = stdoutLimit(failure)
    val passed = hit && observed.identity && gone && removed && fixture.scratchWritten() &&
        fixture.verifyWrites(deployment.phase == Phase.IMPLEMENT)
    return LinuxControl(passed, listOf("linux-limits-v1", setsid.digest, "stdout", CODEX_MAX_BYTES,
        hit, observed.identity, gone, removed).joinToString("\n"))
}
