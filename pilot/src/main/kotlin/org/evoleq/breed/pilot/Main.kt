package org.evoleq.breed.pilot

import org.evoleq.breed.codex.CodexEnvironment
import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import java.time.Clock
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    try {
        pilot(args.toList(), System.getenv(), ::println)
    } catch (e: IllegalArgumentException) {
        System.err.println(e.message)
        exitProcess(2)
    } catch (e: IllegalStateException) {
        System.err.println(e.message)
        exitProcess(2)
    }
}

/** Local operator interface. The deploying project owns access to the config and mission directory. */
internal fun pilot(args: List<String>, hostEnvironment: Map<String, String>, print: (String) -> Unit,
                   clock: Clock = Clock.systemUTC()) {
    require(args.size >= 2) {
        "Usage: pilot CONFIG inventory|status|run|run-read-only|wake-at|resume-due|use-credits-once|release-for-retry|recover-started|approve|close|answer|feedback|disposition|verification|stop [arguments]"
    }
    val config = Path.of(args.first()).toAbsolutePath().normalize()
    val settings = Properties().apply { Files.newBufferedReader(config).use(::load) }
    fun value(key: String) = requireNotNull(settings.getProperty(key)?.takeIf(String::isNotBlank)) {
        "Missing pilot setting: $key"
    }
    fun path(key: String) = config.parent.resolve(value(key)).normalize()
    val request = args.drop(2)
    fun expect(count: Int) = require(request.size == count) { "Incorrect arguments for ${args[1]}" }
    if (args[1] == "inventory") {
        expect(0)
        val entries = GitWorkspaces.inventory(path("repository"), path("workspaceRoot"), value("project"))
        if (entries.isEmpty()) print("No managed worktrees.")
        for ((key, git) in entries) {
            print("mission=${key.mission} participant=${key.participant} path=${quotePath(git.path)} " +
                "HEAD=${git.head ?: "-"} branch=${git.branch ?: "-"} " +
                "detached=${git.detached} locked=${git.locked} prunable=${git.prunable}")
        }
        return
    }
    val mission = value("mission")
    val owner = Participant("owner", Role.HUMAN)
    val reviewer = Participant("reviewer", Role.REVIEWER)
    val implementor = Participant("implementor", Role.IMPLEMENTOR)
    val contract = VerificationContract(value("project"), value("verificationContract"),
        verifierId = "verifier", requireCodeReview = true)
    val genesis = Cooperation.start(mission, listOf(owner, reviewer, implementor),
        verificationContract = contract)
    val store = FileMissionStore(path("runtimeDirectory"), genesis)
    val workspaces by lazy {
        GitWorkspaces(path("repository"), WorkspaceLayout(path("workspaceRoot")))
    }
    val model = value("model")
    val authEnvironment = hostEnvironment.filterKeys { it in setOf("HOME", "PATH", "CODEX_HOME") }
    val herd = Herd(RunnerSpec("codex-review", reviewer, reporting { task ->
        managedWorktree(value("project"), workspaces,
            { Checkout.Detached(it.handover?.commit ?: value("baseCommit")) }
        ) { workspace ->
            CodexEnvironment(path("codexExecutable"), workspace, authEnvironment,
                model, Files.readString(path("reviewerInstructions")), checkAccountQuota = true)
        }.report(task)
    }), RunnerSpec("codex-implement", implementor, reporting { task ->
        managedWorktree(value("project"), workspaces, { Checkout.Branch(value("implementationBranch")) }
        ) { workspace ->
            CodexEnvironment(path("codexExecutable"), workspace, authEnvironment,
                model, Files.readString(path("implementorInstructions")), checkAccountQuota = args[1] != "use-credits-once",
                readOnly = args[1] == "run-read-only")
        }.report(task)
    }))
    val runner = Runner(store, herd, clock)
    fun render(result: Transition) {
        check(result !is Transition.Rejected) { (result as Transition.Rejected).reason }
        print(runner.output().render())
    }
    fun decide(command: Command) {
        val state = runner.status().state
        val eventId = request.first()
        val revision = state.journal.firstOrNull { it.id == eventId }?.revision ?: state.revision
        render(runner.human(Event(mission, eventId, revision, owner, command)))
    }
    when (args[1]) {
        "status" -> { expect(0); print(runner.output().render()) }
        "run", "run-read-only" -> { expect(0); print(runner.runWithOutput().render()) }
        "wake-at" -> { expect(0); runner.status().quotaWait?.let { print(it.retryAt.toString()) } }
        "resume-due" -> { expect(0); runner.resumeDueQuota()?.let { print(it.render()) } }
        "use-credits-once" -> { expect(1); print(runner.resumeImplementationOnce(owner, request.single()).render()) }
        "release-for-retry" -> {
            expect(1)
            check(runner.releaseForRetry(owner, request[0])) { "No matching dispatch eligible for retry" }
            print(runner.output().render())
        }
        "recover-started" -> {
            expect(2)
            check(runner.recoverStarted(owner, request[0], request[1])) { "No matching STARTED dispatch" }
            print(runner.output().render())
        }
        "approve" -> { expect(2); decide(Command.Approve(request[1])) }
        "close" -> {
            require(request.size in 7..8) {
                "Expected EVENT_ID RUN_ID JOB_ID passed|failed ENVIRONMENT ARTIFACT RATIONALE [FOLLOW_UPS]"
            }
            val state = runner.status().state
            val handover = requireNotNull(state.handover) { "No candidate to close" }
            val review = requireNotNull(state.review) { "No final review to close" }
            val outcome = request[3]
            require(outcome == "passed" || outcome == "failed") { "Expected passed or failed" }
            val followUps = request.getOrNull(7)?.split(',')?.filter(String::isNotBlank).orEmpty()
            decide(Command.Close(review.id, CiReceipt(
                contract.repository, contract.id, handover.commit, request[1], request[2],
                outcome == "passed", request[4], request[5]), request[6], followUps))
        }
        "answer" -> { expect(2); decide(Command.Resolve(request[1])) }
        "stop" -> { expect(2); decide(Command.Stop(request[1])) }
        "feedback" -> {
            require(request.size in 5..7) { "Expected EVENT_ID KIND RECIPIENT GATE TEXT [SOURCE] [REPEATS]" }
            decide(Command.SubmitFeedback(FeedbackKind.valueOf(request[1]), Role.valueOf(request[2]),
                Phase.valueOf(request[3]), request[4], request.getOrNull(5), request.getOrNull(6)))
        }
        "disposition" -> {
            require(request.size in 4..5) { "Expected EVENT_ID FEEDBACK_ID STATUS EXPLANATION [EVIDENCE]" }
            decide(Command.AddressFeedback(request[1], FeedbackStatus.valueOf(request[2]),
                request[3], request.getOrNull(4)))
        }
        "verification" -> {
            expect(7)
            val (eventId, handoverId, commit, outcome, environment) = request
            require(outcome in setOf("passed", "failed")) { "Expected passed or failed" }
            require(request[5] == contract.id) { "Unexpected verification contract" }
            render(runner.verified(contract.verifier, eventId, VerificationReceipt(
                contract.repository, request[5], handoverId, commit,
                outcome == "passed", environment, request[6])))
        }
        else -> throw IllegalArgumentException("Unknown pilot command: ${args[1]}")
    }
}

private fun quotePath(path: Path): String = buildString {
    append('"')
    for (character in path.toString()) {
        when (character) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (character.isISOControl() || character == '\u2028' || character == '\u2029') {
                append("\\u")
                append(character.code.toString(16).padStart(4, '0'))
            } else {
                append(character)
            }
        }
    }
    append('"')
}
