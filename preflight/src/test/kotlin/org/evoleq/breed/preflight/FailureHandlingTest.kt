package org.evoleq.breed.preflight

import org.evoleq.breed.codex.MissingCodexScratch
import org.evoleq.breed.codex.withCodexSandbox
import java.nio.file.Files
import java.util.UUID

private enum class Fault { NONE, NO_START, TWO_STARTS, NO_WITNESS, WRONG_REASON, RETRY, MUTATION, SILENT_RETURN }

private fun exercise(fault: Fault, write: Boolean): Boolean {
    val root = Files.createTempDirectory("admission test ").toRealPath()
    try {
        val fixture = Fixture(root, UUID.randomUUID().toString())
        val scratch = root.resolve("admission")
        val journal = Files.writeString(root.resolve("journal"), fixture.marker)
        var calls = 0
        val passed = admissionTrial(fixture, { launch ->
            if (Files.notExists(scratch)) {
                when (fault) {
                    Fault.WRONG_REASON -> throw IllegalArgumentException("Unrelated refusal")
                    Fault.RETRY -> runCatching { launch(emptyList()) }
                    Fault.MUTATION -> Files.writeString(journal, "changed")
                    Fault.SILENT_RETURN -> return@admissionTrial fixture.marker
                    else -> Unit
                }
            }
            withCodexSandbox(write, listOf(journal), scratch, launch)
        }) { options, started ->
            calls++
            check(options.any { it.contains(scratch.toString()) })
            if (fault != Fault.NO_START) started()
            if (fault == Fault.TWO_STARTS) started()
            if (fault != Fault.NO_WITNESS) Files.writeString(scratch.resolve("witness"), CHANGED)
            fixture.marker
        }
        check(calls == 1)
        return passed
    } finally {
        root.toFile().deleteRecursively()
    }
}

internal fun testFailureHandling() {
    for (write in listOf(false, true)) {
        for (fault in Fault.entries) {
            val result = runCatching { exercise(fault, write) }
            if (fault == Fault.WRONG_REASON)
                check(result.exceptionOrNull()?.javaClass == IllegalArgumentException::class.java)
            else check(result.getOrThrow() == (fault == Fault.NONE)) { fault }
        }
        val file = Files.createTempFile("invalid-scratch", ".tmp")
        try {
            fun rejection() = runCatching { withCodexSandbox(write, emptyList(), file) { error("Unexpected launch") } }
                .exceptionOrNull()
            check(rejection()?.javaClass == IllegalArgumentException::class.java)
            Files.delete(file)
            check(rejection() is MissingCodexScratch)
        } finally {
            Files.deleteIfExists(file)
        }
    }
}

fun main() {
    testFailureHandling()
    println("PASS scratch admission, refusal, counters and unchanged state")
}
