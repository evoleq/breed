package org.evoleq.breed.preflight

import org.evoleq.breed.codex.CODEX_MAX_BYTES
import org.evoleq.breed.codex.withCodexScratch
import org.evoleq.breed.runner.ProcessFailed
import org.evoleq.breed.runner.ProcessOutputLimitExceeded
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

internal fun testLimitPolicy() {
    val event = ProcessOutputLimitExceeded("stdout", CODEX_MAX_BYTES)
    check(stdoutLimit(event))
    check(!stdoutLimit(null))
    check(!stdoutLimit(ProcessFailed(detail = event.message!!)))
    check(!stdoutLimit(ProcessFailed(detail = "Process exceeded 9s")))
    check(!stdoutLimit(ProcessOutputLimitExceeded("stderr", CODEX_MAX_BYTES)))
    check(!stdoutLimit(ProcessOutputLimitExceeded("stdout", CODEX_MAX_BYTES - 1)))
    check(processGroup("123 (test ) with spaces) S 99 100 101 0 42") == ProcessGroup(100, 101))
    for (bad in listOf("", "123 (x) R 1", "123 (x) R 1 x 5"))
        check(runCatching { processGroup(bad) }.isFailure)
    println("PASS typed stdout limit, false diagnostics, timeout and process group parsing")
}

/** Standalone guest test for the independent observations. No signals or role commands. */
fun main() {
    testLimitPolicy()
    val own = processGroup(Files.readString(Path.of("/proc/self/stat")))
    check(!sessionsGone(setOf(own.session)))
    val workspace = Files.createTempDirectory("breed-limit-test-")
    val retained = workspace.resolve("retained")
    try {
        ScratchWitness().use { witness ->
            val directory = withCodexScratch(workspace) { scratch ->
                val marker = Files.writeString(scratch.resolve("marker"), "synthetic")
                witness.capture(marker, "synthetic")
                Files.createLink(retained, marker)
                scratch.parent
            }
            check(Files.notExists(directory, NOFOLLOW_LINKS) && !witness.unlinked())
            Files.delete(retained)
            check(witness.unlinked())
        }
    } finally {
        Files.deleteIfExists(retained)
        Files.delete(workspace)
    }
    println("PASS live session and retained marker detected after scratch directory removal")
}
