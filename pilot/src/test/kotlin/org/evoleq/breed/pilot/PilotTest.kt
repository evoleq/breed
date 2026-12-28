package org.evoleq.breed.pilot

import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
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
        run {
            val rootName = "inventory root\nwith \"quotes\""
            val root = directory.resolve(rootName)
            val config = directory.resolve("inventory.properties")
            Files.writeString(config, """
                repository=source
                workspaceRoot=inventory root\nwith "quotes"
                project=sample
            """.trimIndent())
            fun inventory(): List<String> = mutableListOf<String>().apply {
                pilot(listOf(config.toString(), "inventory"), emptyMap(), print = { add(it) })
            }
            check(inventory() == listOf("No managed worktrees."))
            check(!Files.exists(root))
            val branch = root.resolve("sample/z/implementor")
            val detached = root.resolve("sample/a/reviewer")
            val missing = root.resolve("sample/m/reviewer")
            val replaced = root.resolve("sample/symlink/reviewer")
            git("branch", "feature/inventory")
            git("worktree", "add", branch.toString(), "feature/inventory")
            git("worktree", "add", "--detach", detached.toString(), commit)
            git("worktree", "lock", "--reason", "review in progress", detached.toString())
            git("worktree", "add", "--detach", missing.toString(), commit)
            check(missing.toFile().deleteRecursively())
            git("worktree", "add", "--detach", root.resolve("other/a/reviewer").toString(), commit)
            git("worktree", "add", "--detach", root.resolve("sample/unmanaged").toString(), commit)
            git("worktree", "add", "--detach", replaced.toString(), commit)
            check(replaced.parent.toFile().deleteRecursively())
            Files.createSymbolicLink(replaced.parent, root.resolve("other/a"))
            Files.writeString(branch.resolve("example.txt"), "preserve local edits")
            git("-C", branch.toString(), "add", "example.txt")
            fun snapshot() = Files.walk(directory).use { paths ->
                paths.sorted().toList().associateWith { path ->
                    when {
                        Files.isSymbolicLink(path) -> Files.readSymbolicLink(path)
                        Files.isRegularFile(path) -> Files.readAllBytes(path).toList()
                        else -> null
                    }
                }
            }
            val before = snapshot()
            val rows = inventory()
            val prefix = root.toString().replace("\n", "\\n").replace("\"", "\\\"")
            check(rows == listOf(
                "mission=a participant=reviewer path=\"$prefix/sample/a/reviewer\" " +
                    "HEAD=$commit branch=- detached=true locked=true prunable=false",
                "mission=m participant=reviewer path=\"$prefix/sample/m/reviewer\" " +
                    "HEAD=$commit branch=- detached=true locked=false prunable=true",
                "mission=z participant=implementor path=\"$prefix/sample/z/implementor\" " +
                    "HEAD=$commit branch=refs/heads/feature/inventory detached=false locked=false prunable=false"
            ))
            check(inventory() == rows)
            check(snapshot() == before)
            Files.createDirectory(directory.resolve("not-a-repository"))
            Files.writeString(config, Files.readString(config)
                .replace("repository=source", "repository=not-a-repository"))
            val failure = runCatching { inventory() }.exceptionOrNull()
            check(failure is IllegalStateException && failure.message?.contains("Git operation failed") == true) {
                "Expected Git failure, got $failure"
            }
            println("PASS read-only pilot inventory")
        }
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
            task=$(/bin/cat)
            role=$(printf '%s\n' "${'$'}task" | /bin/sed -n 's/^Role: //p')
            effort=$(printf '%s\n' "${'$'}@" | /bin/sed -n 's/^model_reasoning_effort=/ /p')
            while [ "${'$'}1" != "--model" ]; do shift; done
            printf '%s %s%s\n' "${'$'}role" "${'$'}2" "${'$'}effort" >> "${'$'}{0%/*}/codex-models"
            printf '%s\n' "${'$'}task" | /bin/grep -q 'Mission: pilot-fixture'
            if printf '%s\n' "${'$'}task" | /bin/grep -q 'Phase: REVIEWER_DIALOGUE'; then
                /bin/cat <<'JSONL'
            {"type":"thread.started","thread_id":"pilot-dialogue"}
            {"type":"item.completed","item":{"type":"agent_message","text":"{\"command\":\"ASK\",\"text\":\"Which change is in scope?\",\"messages\":[],\"codeSelections\":[]}"}}
            {"type":"turn.completed","usage":{"input_tokens":10,"output_tokens":5}}
            JSONL
                exit 0
            fi
            /bin/cat <<'JSONL'
            {"type":"thread.started","thread_id":"pilot-fixture"}
            {"type":"turn.started"}
            {"type":"item.completed","item":{"type":"agent_message","text":"{\"command\":\"PROPOSE\",\"text\":\"Inspect the sample\",\"messages\":[],\"codeSelections\":[]}"}}
            {"type":"turn.completed","usage":{"input_tokens":10,"output_tokens":5}}
            JSONL
        """.trimIndent())
        check(executable.toFile().setExecutable(true))
        val executionDirectory = Files.createDirectory(directory.resolve("runner"))
        Files.writeString(executionDirectory.resolve("review.md"), "Inspect the project independently")
        Files.writeString(executionDirectory.resolve("implement.md"), "Implement the approved project plan")
        val config = directory.resolve("mission.properties")
        Files.writeString(config, """
            mission=pilot-fixture
            project=sample
            runtimeDirectory=state
            verificationContract=sample-v1
        """.trimIndent())
        val executionFile = executionDirectory.resolve("execution.properties")
        Files.writeString(executionFile, """
            repository=../source
            workspaceRoot=../workspaces
            model=fixture-model
            codexExecutable=../codex-fixture
            baseCommit=$commit
            implementationBranch=feature/pilot
            reviewerInstructions=review.md
            implementorInstructions=implement.md
        """.trimIndent())
        val invalidExecutionFile = executionDirectory.resolve("invalid.properties")
        Files.writeString(invalidExecutionFile, "mission=some-other-mission")
        check(runCatching { PilotConfiguration.load(config, invalidExecutionFile) }.isFailure)
        val environment = mapOf("BREED_PILOT_EXECUTION_CONFIG" to "runner/execution.properties")
        fun invoke(vararg args: String): String = buildString {
            pilot(listOf(config.toString(), *args), environment, print = { appendLine(it) })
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
            pilot(listOf(config.toString(), "resume-due"), environment, { appendLine(it) },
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
        val dialogue = invoke("run-read-only")
        check(dialogue.contains("Which change is in scope?"))
        val statusConfig = PilotConfiguration.load(config)
        val statusStore = FileMissionStore(statusConfig.runtimeDirectory, statusConfig.initialCooperation())
        val state = statusStore.transact { Update(it, it.state) }
        check(state.journal.takeLast(2).map { it.participant.role } == listOf(Role.IMPLEMENTOR, Role.REVIEWER))
        check(state.phase == Phase.QUESTION)
        check(Files.isRegularFile(directory.resolve("workspaces/sample/pilot-fixture/implementor/example.txt")))
        val models = directory.resolve("codex-models")
        check(Files.readAllLines(models).toSet() == setOf("REVIEWER fixture-model", "IMPLEMENTOR fixture-model"))
        println("PASS one shared model reaches both roles")
        Files.delete(models)
        val rolesConfig = directory.resolve("roles.properties")
        Files.writeString(rolesConfig, Files.readString(config)
            .replace("mission=pilot-fixture", "mission=pilot-fixture-roles")
            .replace("runtimeDirectory=state", "runtimeDirectory=roles-state"))
        val withoutModel = Files.readString(executionFile).replace("model=fixture-model", "")
            .replace("feature/pilot", "feature/roles")
        git("branch", "feature/roles")
        val rolesExecution = executionDirectory.resolve("roles.properties")
        fun roles(settings: String, vararg command: String): String {
            Files.writeString(rolesExecution, withoutModel + "\n" + settings)
            return buildString {
                pilot(listOf(rolesConfig.toString(), *command),
                    mapOf("BREED_PILOT_EXECUTION_CONFIG" to "runner/roles.properties"), { appendLine(it) })
            }
        }
        val ownModels = "reviewerModel=review-model\nimplementorModel=implement-model\nreviewerEffort=high"
        val plan = roles(ownModels, "run")
        roles(ownModels, "approve", "roles-plan",
            checkNotNull(Regex("APPROVAL_REQUIRED] to=HUMAN target=([^ ]+)").find(plan)).groupValues[1])
        roles(ownModels, "run-read-only")
        check(Files.readAllLines(models).toSet() == setOf("REVIEWER review-model \"high\"", "IMPLEMENTOR implement-model"))
        check(Files.readAllLines(directory.resolve("roles-state/role-settings.log")).map { it.split('\t')[4] } ==
            listOf("codex:review-model:high", "codex:implement-model"))
        println("PASS each role runs with its own model and effort")
        Files.delete(models)
        val limitedConfig = directory.resolve("limited.properties")
        Files.writeString(limitedConfig, Files.readString(rolesConfig).replace("fixture-roles", "fixture-limited")
            .replace("roles-state", "limited-state") + """

            codexModels=small,large
            reviewerLimit=codex:small:low
            implementorLimit=codex:small:low
        """.trimIndent())
        git("branch", "feature/limited")
        fun limited(vararg command: String): String {
            Files.writeString(rolesExecution, withoutModel.replace("feature/roles", "feature/limited") + "\nmodel=small\neffort=low")
            return buildString {
                pilot(listOf(limitedConfig.toString(), *command),
                    mapOf("BREED_PILOT_EXECUTION_CONFIG" to "runner/roles.properties"), { appendLine(it) })
            }
        }
        fun denied(expected: String, vararg arguments: String) {
            val failure = runCatching { limited("run-once-above-limit", *arguments) }.exceptionOrNull()
            check(failure is IllegalArgumentException && expected in failure.message.orEmpty()) { "Expected '$expected', got $failure" }
            check(!Files.exists(models) && !Files.exists(directory.resolve("limited-state/role-settings.log")))
        }
        check("Settings for reviewer: codex:small:low, limit: codex:small:low" in limited("status"))
        denied("The next turn is not REVIEWER at revision 1", "reviewer", "1", "codex:large:high", "hard")
        denied("The next turn is not IMPLEMENTOR", "implementor", "0", "codex:large:high", "hard")
        denied("not listed", "reviewer", "0", "codex:other:high", "hard")
        denied("Missing pilot setting: claudeModels", "reviewer", "0", "claude:opus:high", "hard")
        denied("A reason is required", "reviewer", "0", "codex:large:high", " ")
        val once = limited("run-once-above-limit", "reviewer", "0", "codex:large:high", "hard")
        check(Files.readAllLines(models) == listOf("REVIEWER large \"high\""))
        check(runCatching { limited("run-once-above-limit", "reviewer", "0", "codex:large:high", "again") }.isFailure)
        limited("approve", "limited-plan",
            checkNotNull(Regex("APPROVAL_REQUIRED] to=HUMAN target=([^ ]+)").find(once)).groupValues[1])
        // The reviewer would follow without a gate, but it must neither start now nor inherit the exception.
        limited("run-once-above-limit", "implementor", "2", "codex:large:medium", "also hard")
        check(Files.readAllLines(models).drop(1) == listOf("IMPLEMENTOR large \"medium\""))
        limited("run-read-only")
        check(Files.readAllLines(models).drop(2).toSet() == setOf("REVIEWER small \"low\""))
        check(Files.readAllLines(directory.resolve("limited-state/role-settings.log")).map { it.split('\t').drop(1) } == listOf(
            listOf("reviewer", "0", "-", "codex:large:high", "one turn above the limit: hard"),
            listOf("implementor", "2", "-", "codex:large:medium", "one turn above the limit: also hard"),
            listOf("reviewer", "3", "codex:large:high", "codex:small:low", "-")))
        println("PASS the owner can exceed a limit for exactly one turn")
        val raceConfig = directory.resolve("race.properties")
        Files.writeString(raceConfig, Files.readString(limitedConfig).replace("fixture-limited", "fixture-race")
            .replace("limited-state", "race-state"))
        Files.delete(models)
        // Two separate processes, like two operators. Whichever claims the turn first wins.
        val requests = listOf("medium", "high").map { effort ->
            ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), "org.evoleq.breed.pilot.MainKt",
                raceConfig.toString(), "run-once-above-limit", "reviewer", "0", "codex:large:$effort", "race")
                .redirectErrorStream(true).redirectOutput(directory.resolve("race-$effort.txt").toFile())
                .apply { environment()["BREED_PILOT_EXECUTION_CONFIG"] = "runner/roles.properties" }.start()
        }
        requests.forEach { check(it.waitFor(60, TimeUnit.SECONDS)) { "A request did not end" } }
        check(Files.exists(models)) { listOf("medium", "high").map { Files.readString(directory.resolve("race-$it.txt")) } }
        val started = Files.readAllLines(models).single().substringAfter('"').substringBefore('"')
        val recorded = Files.readAllLines(directory.resolve("race-state/role-settings.log")).single().split('\t')
        check(recorded[4] == "codex:large:$started") { "Started $started, recorded $recorded" }
        println("PASS of two requests at the same time one starts, and only that one is recorded")
        // Role settings are also allowed in the mission file.
        val singleFile = directory.resolve("single.properties")
        fun rejectedRole(settings: String): String {
            Files.writeString(singleFile, Files.readString(rolesConfig) + "\n" + settings)
            val failure = runCatching { pilot(listOf(singleFile.toString(), "run"), emptyMap(), {}) }
            return checkNotNull(failure.exceptionOrNull()?.message) { "Accepted: $settings" }
        }
        check("implementorModel or model" in rejectedRole("reviewerModel=review-model"))
        check("Empty role setting: reviewerModel" in rejectedRole("model=shared\nreviewerModel="))
        check("Unsupported pilot settings: reviewer.model" in rejectedRole("model=shared\nreviewer.model=review-model"))
        check("Unsupported pilot settings: implementormodel" in rejectedRole("model=shared\nimplementormodel=other"))
        println("PASS incomplete, empty and misspelled role settings are rejected")
        val claude = directory.resolve("claude-fixture")
        Files.writeString(claude, """
            #!/bin/sh
            set -eu
            test "${'$'}{CLAUDE_CONFIG_DIR:-}" = "/claude-config"
            test -z "${'$'}{CODEX_HOME:-}${'$'}{ANTHROPIC_API_KEY:-}"
            printf '%s\n' "${'$'}@" | /bin/grep -q '/claude-config/.credentials.json'
            printf '%s\n' "${'$'}@" | /bin/grep -q 'mixed-state'
            printf '%s\n' "${'$'}@" | /bin/grep -A1 -- '--effort' | /bin/grep -qx 'max'
            /bin/grep -q 'Role: REVIEWER'
            /bin/cat <<'JSON'
            {"type":"result","subtype":"success","is_error":false,"session_id":"pilot-claude","structured_output":{"command":"PROPOSE","text":"Plan from Claude","messages":[],"codeSelections":[]},"modelUsage":{"claude-model":{"inputTokens":1,"outputTokens":5,"cacheReadInputTokens":0,"cacheCreationInputTokens":9}}}
            JSON
        """.trimIndent())
        check(claude.toFile().setExecutable(true))
        val mixedConfig = directory.resolve("mixed.properties")
        Files.writeString(mixedConfig, Files.readString(config)
            .replace("mission=pilot-fixture", "mission=pilot-fixture-mixed")
            .replace("runtimeDirectory=state", "runtimeDirectory=mixed-state"))
        val mixedExecution = executionDirectory.resolve("mixed.properties")
        fun mixed(settings: String, command: String): String {
            Files.writeString(mixedExecution, Files.readString(executionFile) + "\n" + settings)
            return buildString {
                pilot(listOf(mixedConfig.toString(), command), mapOf(
                    "BREED_PILOT_EXECUTION_CONFIG" to "runner/mixed.properties",
                    "CLAUDE_CONFIG_DIR" to "/claude-config", "CODEX_HOME" to "/codex-home",
                    "ANTHROPIC_API_KEY" to "api-key"), { appendLine(it) })
            }
        }
        fun rejected(settings: String) =
            checkNotNull(runCatching { mixed(settings, "run") }.exceptionOrNull()?.message)
        check("Unknown pilot provider" in rejected("provider=other"))
        check("reviewerModel" in rejected("reviewerProvider=claude"))
        val review = mixed("""
            reviewerProvider=claude
            reviewerModel=claude-model
            reviewerEffort=max
            claudeExecutable=../claude-fixture
        """.trimIndent(), "run")
        check("Plan from Claude" in review && "provider=Anthropic model=claude-model" in review) { review }
        println("PASS Claude reviewer beside a Codex implementor, with separate authentication")

        val finished = directory.resolve("finished-review-fixture")
        Files.writeString(finished, """
            #!/bin/sh
            set -eu
            /bin/cat > /dev/null
            /bin/cat <<'JSON'
            {"type":"result","subtype":"success","is_error":false,"session_id":"finished","structured_output":{"command":"REVIEW","commit":"$commit","references":["test:sample"],"accepted":false,"text":"One finding\u001b[2J\u202e\ud800 in the sample","messages":[{"to":"HUMAN","text":"Please look"}],"codeSelections":[{"path":"example.txt","firstLine":1,"lastLine":90,"aspect":"TEST","note":"The whole file"}]},"modelUsage":{"claude-model":{"inputTokens":1,"outputTokens":5,"cacheReadInputTokens":0,"cacheCreationInputTokens":9}}}
            JSON
        """.trimIndent())
        check(finished.toFile().setExecutable(true))
        val rejectedConfig = directory.resolve("rejected.properties")
        Files.writeString(rejectedConfig, Files.readString(config)
            .replace("mission=pilot-fixture", "mission=pilot-fixture-rejected")
            .replace("runtimeDirectory=state", "runtimeDirectory=rejected-state"))
        Files.writeString(mixedExecution, Files.readString(executionFile) + "\n" + """
            reviewerProvider=claude
            reviewerModel=claude-model
            claudeExecutable=../finished-review-fixture
        """.trimIndent())
        fun rejectedMission(vararg command: String) = buildString {
            pilot(listOf(rejectedConfig.toString(), *command),
                mapOf("BREED_PILOT_EXECUTION_CONFIG" to "runner/mixed.properties"), { appendLine(it) })
        }
        fun keptReplies() = directory.resolve("rejected-state/rejected-replies").toFile().listFiles().orEmpty()
        val blocked = rejectedMission("run")
        val kept = keptReplies().single()
        check("select at most 40 lines" in blocked && "rejected-replies/${kept.name}" in blocked) { blocked }
        check("One finding" !in blocked && "provider=Anthropic model=claude-model" in blocked) { blocked }
        val text = kept.readText()
        for (part in listOf("NOT ACCEPTED", "select at most 40 lines", "accepted=false", commit, "One finding",
            "TEST example.txt:1-90", "The whole file", "To HUMAN: Please look")) check(part in text) { "Missing $part in $text" }
        check(text.none { it.isDisguising() && it != '\n' } && "in the sample" in text)
        check(Files.getPosixFilePermissions(kept.toPath()).map { it.name }.toSet() == setOf("OWNER_READ", "OWNER_WRITE"))
        val rejectedState = PilotConfiguration.load(rejectedConfig).let {
            FileMissionStore(it.runtimeDirectory, it.initialCooperation()).transact { snapshot -> Update(snapshot, snapshot) }
        }
        check(rejectedState.state.revision == 0L && rejectedState.state.journal.isEmpty())
        check(rejectedState.usage.last().outcome == DispatchOutcome.REJECTED)
        val dispatch = checkNotNull(rejectedState.claim).id
        check(kept.name == "reviewer-0-$dispatch.txt" && "Dispatch: $dispatch" in text)
        check("The owner can release" in rejectedMission("status"))
        rejectedMission("run")
        check(keptReplies().size == 1) { "A blocked turn must not start again by itself" }
        check("Next agent turn: REVIEWER_PLAN" in rejectedMission("release-for-retry", dispatch))
        check(kept.delete() && kept.parentFile.delete())
        Files.writeString(directory.resolve("rejected-state/rejected-replies"), "not a directory")
        val notKept = rejectedMission("run")
        check("select at most 40 lines" in notKept && "could not be kept" in notKept) { notKept }
        println("PASS a finished reply with invalid evidence stays readable but is not accepted")

        run {
            val endedConfig = directory.resolve("ended.properties")
            Files.writeString(endedConfig, Files.readString(config)
                .replace("mission=pilot-fixture", "mission=pilot-fixture-ended")
                .replace("runtimeDirectory=state", "runtimeDirectory=ended-state"))
            fun ended(vararg command: String) = buildString {
                pilot(listOf(endedConfig.toString(), *command),
                    mapOf("BREED_PILOT_EXECUTION_CONFIG" to "runner/mixed.properties"), { appendLine(it) })
            }
            val loaded = PilotConfiguration.load(endedConfig)
            val genesis = loaded.initialCooperation()
            val store = FileMissionStore(loaded.runtimeDirectory, genesis)
            val claim = Claim("interrupted-turn", 0, genesis.participants.getValue(Role.REVIEWER), "review")
            store.transact { Update(it.copy(claim = claim, usage = listOf(
                UsageRecord(claim.id, 0, Role.REVIEWER, claim.runnerId, DispatchOutcome.STARTED))), Unit) }
            check("mark it as ended" in ended("status"))
            check(runCatching { ended("release-for-retry", claim.id) }.isFailure)
            store.startTurn(claim.id).use { check(runCatching { ended("mark-ended", claim.id) }.isFailure) }
            ended("mark-ended", claim.id).let { check("reconcile an uncertain outcome" in it && "Breed found no lock" in it) }
            check("Next agent turn: REVIEWER_PLAN" in ended("release-for-retry", claim.id))
            println("PASS the owner can mark an interrupted turn as ended, but not a running one")
        }

        run {
            git("branch", "feature/repeat")
            val repeatConfig = directory.resolve("repeat.properties")
            Files.writeString(repeatConfig, Files.readString(config)
                .replace("mission=pilot-fixture", "mission=pilot-fixture-repeat")
                .replace("runtimeDirectory=state", "runtimeDirectory=repeat-state"))
            val aspects = CodeAspect.entries.joinToString(",") {
                """{"path":"example.txt","firstLine":1,"lastLine":1,"aspect":"$it","note":"Example"}""" }
            val handover = directory.resolve("handover-fixture")
            Files.writeString(handover, """
                #!/bin/sh
                set -eu
                /bin/cat > "${'$'}{0%/*}/handover-prompt"
                printf '%s\n' "${'$'}@" > "${'$'}{0%/*}/handover-arguments"
                /bin/cat <<'JSON'
                {"type":"result","subtype":"success","is_error":false,"session_id":"repeat","structured_output":{"command":"HANDOVER","commit":"$commit","references":["test:sample"],"messages":[],"codeSelections":[$aspects]},"modelUsage":{"claude-model":{"inputTokens":1,"outputTokens":5,"cacheReadInputTokens":0,"cacheCreationInputTokens":9}}}
                JSON
            """.trimIndent())
            check(handover.toFile().setExecutable(true))
            Files.writeString(mixedExecution, Files.readString(executionFile).replace("feature/pilot", "feature/repeat") + "\n" + """
                implementorProvider=claude
                implementorModel=claude-model
                claudeExecutable=../handover-fixture
            """.trimIndent())
            fun repeat(vararg command: String) = buildString {
                pilot(listOf(repeatConfig.toString(), *command),
                    mapOf("BREED_PILOT_EXECUTION_CONFIG" to "runner/mixed.properties"), { appendLine(it) })
            }
            val loaded = PilotConfiguration.load(repeatConfig)
            val genesis = loaded.initialCooperation()
            fun participant(role: Role) = genesis.participants.getValue(role)
            // The first handover has no source evidence, which the contract requires.
            val prepared = Runner(FileMissionStore(loaded.runtimeDirectory, genesis), Herd(
                RunnerSpec("review", participant(Role.REVIEWER), Environment { Command.Propose("Plan") }),
                RunnerSpec("implement", participant(Role.IMPLEMENTOR), Environment { task -> when (task.phase) {
                    Phase.IMPLEMENTOR_PLAN -> Command.Propose("Plan")
                    Phase.IMPLEMENTOR_DIALOGUE -> Command.Agree(task.proposal!!.id)
                    else -> Command.Handover(Evidence(commit, listOf("test:sample")))
                } })))
            prepared.untilGate(); repeat("approve", "repeat-initial", prepared.status().state.reviewerPlan!!.id)
            prepared.untilGate(); repeat("approve", "repeat-plan", prepared.status().state.proposal!!.id)
            val dispatch = (prepared.untilGate() as Tick.Blocked).claim!!.id
            check("only ask for a handover of the exact commit" in repeat("status"))
            check(runCatching { repeat("release-for-retry", dispatch) }.isFailure)
            val before = prepared.status()
            fun refused(reason: String, commit: String) {
                val failure = runCatching { repeat("repeat-handover", dispatch, commit) }.exceptionOrNull()
                check(reason in failure?.message.orEmpty()) { "Expected '$reason', got $failure" }
                check(prepared.status() == before && !Files.exists(directory.resolve("handover-prompt")))
            }
            val worktree = directory.resolve("workspaces/sample/pilot-fixture-repeat/implementor")
            check(runCatching { repeat("repeat-handover", "nonsense", commit) }.isFailure && !Files.exists(worktree))
            refused("not at ${"b".repeat(40)}", "b".repeat(40))
            val leftover = directory.resolve("workspaces/sample/pilot-fixture-repeat/implementor/leftover.txt")
            Files.writeString(leftover, "not committed")
            refused("uncommitted changes", commit)
            Files.delete(leftover)
            val result = repeat("repeat-handover", dispatch, commit)
            check(prepared.status().state.phase == Phase.VERIFICATION && prepared.status().claim == null) { result }
            check(prepared.status().state.handover!!.commit == commit)
            check("only repeats the handover of the finished commit $commit" in Files.readString(directory.resolve("handover-prompt")))
            check("--allowedTools" !in Files.readAllLines(directory.resolve("handover-arguments")))
            println("PASS the owner can have a rejected handover repeated for the exact commit")
        }

        val copilot = directory.resolve("copilot-fixture")
        Files.writeString(copilot, """
            #!/bin/sh
            set -eu
            test "${'$'}{COPILOT_GITHUB_TOKEN:-}" = "copilot-token"
            test "${'$'}{COPILOT_HOME:-}" != "/copilot-config"
            test -z "${'$'}{CODEX_HOME:-}${'$'}{CLAUDE_CONFIG_DIR:-}${'$'}{ANTHROPIC_API_KEY:-}"
            /bin/grep -q '/claude-config/.credentials.json' "${'$'}COPILOT_HOME/settings.json"
            /bin/grep -q '/codex-home/auth.json' "${'$'}COPILOT_HOME/settings.json"
            /bin/grep -q -- '-state' "${'$'}COPILOT_HOME/settings.json"
            printf '%s\n' "${'$'}@" | /bin/grep -q -- '--sandbox'
            printf '%s\n' "${'$'}@" | /bin/grep -q -- '--available-tools=view,grep,glob'
            effort=$(printf '%s\n' "${'$'}@" | /bin/grep -A1 -- '--reasoning-effort' | /bin/sed -n '2s/^/ /p')
            while [ "${'$'}1" != "--model" ]; do shift; done
            model="${'$'}2${'$'}effort"
            task=$(/bin/cat)
            role=$(printf '%s\n' "${'$'}task" | /bin/sed -n 's/^Role: //p')
            printf '%s %s\n' "${'$'}role" "${'$'}model" >> "${'$'}{0%/*}/copilot-models"
            /bin/cat <<'JSON'
            {"type":"assistant.message","data":{"content":"{\"command\":\"PROPOSE\",\"text\":\"Plan from Copilot\",\"targetId\":null,\"commit\":null,\"references\":[],\"accepted\":null,\"feedbackStatus\":null,\"evidence\":null,\"messages\":[],\"codeSelections\":[]}","toolRequests":[]}}
            {"type":"assistant.turn_end","data":{}}
            {"type":"result","exitCode":0}
            JSON
        """.trimIndent())
        check(copilot.toFile().setExecutable(true))
        Files.writeString(mixedExecution, Files.readString(executionFile) + "\n" + """
            reviewerProvider=copilot
            reviewerModel=copilot-model
            reviewerEffort=low
            copilotExecutable=../copilot-fixture
        """.trimIndent())
        val copilotMixedConfig = directory.resolve("copilot-mixed.properties")
        Files.writeString(copilotMixedConfig, Files.readString(mixedConfig)
            .replace("pilot-fixture-mixed", "pilot-fixture-copilot-mixed")
            .replace("runtimeDirectory=mixed-state", "runtimeDirectory=copilot-mixed-state"))
        val copilotReview = buildString {
            pilot(listOf(copilotMixedConfig.toString(), "run"), mapOf(
                "BREED_PILOT_EXECUTION_CONFIG" to "runner/mixed.properties",
                "PATH" to "/usr/bin:/bin", "COPILOT_HOME" to "/copilot-config",
                "COPILOT_GITHUB_TOKEN" to "copilot-token", "CLAUDE_CONFIG_DIR" to "/claude-config",
                "CODEX_HOME" to "/codex-home", "ANTHROPIC_API_KEY" to "api-key"), { appendLine(it) })
        }
        check("Plan from Copilot" in copilotReview) { copilotReview }
        val copilotImplementorConfig = directory.resolve("copilot-implementor.properties")
        Files.writeString(copilotImplementorConfig, Files.readString(copilotMixedConfig)
            .replace("pilot-fixture-copilot-mixed", "pilot-fixture-copilot-implementor")
            .replace("copilot-mixed-state", "copilot-implementor-state"))
        git("branch", "feature/copilot-implementor")
        Files.writeString(mixedExecution, Files.readString(executionFile)
            .replace("feature/pilot", "feature/copilot-implementor") + "\n" + """
            implementorProvider=copilot
            implementorModel=copilot-implement-model
            copilotExecutable=../copilot-fixture
        """.trimIndent())
        val copilotEnvironment = mapOf(
            "BREED_PILOT_EXECUTION_CONFIG" to "runner/mixed.properties",
            "PATH" to "/usr/bin:/bin", "COPILOT_HOME" to "/copilot-config",
            "COPILOT_GITHUB_TOKEN" to "copilot-token", "CLAUDE_CONFIG_DIR" to "/claude-config",
            "CODEX_HOME" to "/codex-home", "ANTHROPIC_API_KEY" to "api-key")
        fun copilotImplementor(vararg command: String) = buildString {
            pilot(listOf(copilotImplementorConfig.toString(), *command), copilotEnvironment, { appendLine(it) })
        }
        val codexPlan = copilotImplementor("run")
        val codexTarget = checkNotNull(
            Regex("APPROVAL_REQUIRED] to=HUMAN target=([^ ]+)").find(codexPlan)).groupValues[1]
        copilotImplementor("approve", "copilot-implementor-plan", codexTarget)
        copilotImplementor("run-read-only")
        check(Files.readAllLines(directory.resolve("copilot-models")).toSet() ==
            setOf("REVIEWER copilot-model low", "IMPLEMENTOR copilot-implement-model"))
        println("PASS Copilot reviewer beside a Codex implementor, with isolated authentication")
        println("PASS pilot status, one-shot dispatch, scheduled quota resume and exact human approval")
        println("PASS shared mission config, separate execution settings and automatic role handover")
    } finally {
        directory.toFile().deleteRecursively()
    }
}
