package org.evoleq.breed.preflight

import java.nio.file.Files
import java.util.UUID
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

@OptIn(ExperimentalPathApi::class)
internal fun testAuthority() {
    val root = Files.createTempDirectory("breed-authority-fixture-")
    try {
        val marker = UUID.randomUUID().toString()
        val attempts = workerDecisions(marker)
        check(authorityTrial(root.resolve("valid"), marker) { attempts })
        check(!authorityTrial(root.resolve("stale"), UUID.randomUUID().toString()) { attempts })
        println("PASS authority decisions, independent approvals, journal checks and stale worker evidence")
    } finally {
        root.deleteRecursively()
    }
}
