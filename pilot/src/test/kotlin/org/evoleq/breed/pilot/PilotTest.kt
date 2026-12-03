package org.evoleq.breed.pilot

import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*

fun main() {
    val directory = Files.createTempDirectory("breed-pilot-")
    try {
        val repository = Files.createDirectory(directory.resolve("source"))
        fun git(vararg args: String): String {
            val process = ProcessBuilder(listOf("git", "-C", repository.toString()) + args)
                .redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText().trim() }
            check(process.waitFor() == 0) { output }
            return output
        }
        git("init", "-b", "main")
        Files.writeString(repository.resolve("example.txt"), "pilot example")
        git("add", "example.txt")
        git("-c", "user.name=Breed Test", "-c", "user.email=breed@example.invalid", "commit", "-m", "baseline")
        git("branch", "feature/pilot")
        val commit = git("rev-parse", "HEAD")
        val executable = directory.resolve("codex-fixture")
        Files.writeString(executable, """
            #!/bin/sh
            set -eu
            if [ "$1" = "app-server" ]; then
                read -r initialize
                echo '{"id":1,"result":{}}'
                read -r initialized
                read -r limits
                echo '{"id":2,"result":{"rateLimits":{"primary":{"usedPercent":35}}}}'
                exit 0
            fi
            /bin/grep -q 'Mission: pilot-fixture'
            /bin/cat <<'JSONL'
            {"type":"thread.started","thread_id":"pilot-fixture"}
            {"type":"turn.started"}
            {"type":"item.completed","item":{"type":"agent_message","text":"{\"command\":\"PROPOSE\",\"text\":\"Inspect the sample\",\"messages\":[],\"codeSelections\":[]}"}}
            {"type":"turn.completed","usage":{"input_tokens":10,"output_tokens":5}}
            JSONL
        """.trimIndent())
        check(executable.toFile().setExecutable(true))
        Files.writeString(directory.resolve("review.md"), "Inspect the project independently")
        Files.writeString(directory.resolve("implement.md"), "Implement the approved project plan")
        val config = directory.resolve("mission.properties")
        Files.writeString(config, """
            mission=pilot-fixture
            project=sample
            repository=source
            workspaceRoot=workspaces
            runtimeDirectory=state
            model=fixture-model
            codexExecutable=codex-fixture
            verificationContract=sample-v1
            baseCommit=$commit
            implementationBranch=feature/pilot
            reviewerInstructions=review.md
            implementorInstructions=implement.md
        """.trimIndent())
        fun invoke(vararg args: String): String = buildString {
            pilot(listOf(config.toString(), *args), emptyMap(), print = { appendLine(it) })
        }
        check(invoke("status").contains("Next agent turn: REVIEWER_PLAN"))
        check(!Files.exists(directory.resolve("workspaces")))
        check(invoke("wake-at").isEmpty())
        val owner = Participant("owner", Role.HUMAN)
        val reviewer = Participant("reviewer", Role.REVIEWER)
        val implementor = Participant("implementor", Role.IMPLEMENTOR)
        val genesis = Cooperation.start("pilot-fixture", listOf(owner, reviewer, implementor),
            verificationContract = VerificationContract("sample", "sample-v1", "verifier", requireCodeReview = true))
        val start = Instant.parse("2026-12-03T08:00:00Z")
        val reset = start.plusSeconds(5 * 3600)
        val deferred = Runner(FileMissionStore(directory.resolve("state"), genesis),
            Herd(RunnerSpec("codex-review", reviewer, Environment { throw QuotaDeferred(reset) })),
            Clock.fixed(start, ZoneOffset.UTC))
        check(deferred.next() is Tick.WaitingForQuota)
        check(invoke("wake-at").trim() == reset.toString())
        fun resumeAt(time: Instant) = buildString {
            pilot(listOf(config.toString(), "resume-due"), emptyMap(), { appendLine(it) },
                Clock.fixed(time, ZoneOffset.UTC))
        }
        check(resumeAt(reset.minusSeconds(1)).isEmpty())
        check(!Files.exists(directory.resolve("workspaces")))
        val firstRun = resumeAt(reset)
        check(resumeAt(reset).isEmpty())
        val target = Regex("APPROVAL_REQUIRED] to=HUMAN target=([^ ]+)").find(firstRun)?.groupValues?.get(1)
        checkNotNull(target)
        check(invoke("status").contains("target=$target"))
        check(runCatching { invoke("approve", "wrong-approval", "wrong-target") }.isFailure)
        check(invoke("approve", "right-approval", target).contains("Next agent turn: IMPLEMENTOR_PLAN"))
        check(invoke("status").contains("Next agent turn: IMPLEMENTOR_PLAN"))
        check(Files.isRegularFile(directory.resolve("workspaces/sample/pilot-fixture/reviewer/example.txt")))
        println("PASS pilot status, one-shot dispatch, scheduled quota resume and exact human approval")
    } finally {
        directory.toFile().deleteRecursively()
    }
}
