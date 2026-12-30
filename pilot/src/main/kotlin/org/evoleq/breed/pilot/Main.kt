package org.evoleq.breed.pilot

import org.evoleq.breed.claude.ClaudeEnvironment
import org.evoleq.breed.codex.CodexEnvironment
import org.evoleq.breed.copilot.CopilotEnvironment
import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import org.evoleq.breed.archive.runner.openArchivedMission
import org.evoleq.breed.archive.runner.ManagedMissionSession
import org.evoleq.breed.archive.runner.ArchivedMission
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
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

private val roles = listOf("reviewer", "implementor")

/** Only these commands can start an agent. All others also work while the agent settings are refused. */
internal val startingCommands = setOf("run", "run-read-only", "resume-due", "use-credits-once", "run-once-above-limit",
    "repeat-handover")

/** Local operator interface. The deploying project owns access to the config and mission directory. */
internal fun pilot(args: List<String>, hostEnvironment: Map<String, String>, print: (String) -> Unit,
                   clock: Clock = Clock.systemUTC()) {
    require(args.size >= 2) {
        "Usage: pilot CONFIG inventory|status|run|run-read-only|wake-at|resume-due|use-credits-once|run-once-above-limit|mark-ended|release-for-retry|repeat-handover|approve|close|answer|feedback|disposition|verification|stop [arguments]"
    }
    val executionFile = hostEnvironment["BREED_PILOT_EXECUTION_CONFIG"]?.takeIf(String::isNotBlank)?.let(Path::of)
    val config = PilotConfiguration.load(Path.of(args.first()), executionFile)
    if (config.managed) {
        managedPilot(args, config, print) { bound, session ->
            configuredPilot(args, hostEnvironment, print, clock, bound, executionFile, session)
        }
        return
    }
    configuredPilot(args, hostEnvironment, print, clock, config, executionFile, null)
}

private fun configuredPilot(args: List<String>, hostEnvironment: Map<String, String>, print: (String) -> Unit,
    clock: Clock, config: PilotConfiguration, executionFile: Path?, managedSession: ManagedMissionSession?) {
    val request = args.drop(2)
    fun expect(count: Int) = require(request.size == count) { "Incorrect arguments for ${args[1]}" }
    if (args[1] == "inventory") {
        expect(0)
        val entries = GitWorkspaces.inventory(config.path("repository"), config.path("workspaceRoot"), config.project)
        if (entries.isEmpty()) print("No managed worktrees.")
        for ((key, git) in entries) {
            print("mission=${key.mission} participant=${key.participant} path=${quotePath(git.path)} " +
                "HEAD=${git.head ?: "-"} branch=${git.branch ?: "-"} " +
                "detached=${git.detached} locked=${git.locked} prunable=${git.prunable}")
        }
        return
    }
    val genesis = config.initialCooperation()
    val mission = genesis.mission
    val owner = genesis.participants.getValue(Role.HUMAN)
    val reviewer = genesis.participants.getValue(Role.REVIEWER)
    val implementor = genesis.participants.getValue(Role.IMPLEMENTOR)
    val contract = checkNotNull(genesis.verificationContract)
    val archiveConfig = hostEnvironment["BREED_ARCHIVE_CONTINUOUS_CONFIG"]?.takeIf(String::isNotBlank)?.let(Path::of)
    val archive = if (managedSession == null) openArchivedMission(config.runtimeDirectory, genesis, config.project, archiveConfig)
        else ArchivedMission(managedSession.store, managedSession.capture,
            managedSession.protectedPaths + config.sourceFiles + config.path("managedCatalogRoot"), null)
    archive.notice?.let(print)
    val store = archive.store
    val authority = config.authority(store, contract)
    val workspaces by lazy {
        GitWorkspaces(config.path("repository"), WorkspaceLayout(config.path("workspaceRoot")))
    }
    val configured = if (args[1] in startingCommands) roles.associateWith(config::agent) else emptyMap()
    // ROLE REVISION PROVIDER:MODEL:EFFORT REASON
    val exception = if (args[1] != "run-once-above-limit") null else {
        expect(4)
        require(authority == null) { "run-once-above-limit is not available with signed decisions" }
        require(request[0] in roles) { "Expected reviewer or implementor" }
        require(request[3].isNotBlank()) { "A reason is required" }
        request[0] to config.exception(request[0], request[2])
    }
    val agents = configured + listOfNotNull(exception)
    val reviewerAgent by lazy { agents.getValue("reviewer") }
    val implementorAgent by lazy { agents.getValue("implementor") }
    val reason = if (exception == null) config.optional("changeReason") else "one turn above the limit: ${request[3]}"
    // Called inside a claimed turn, so a request that lost the race leaves no record.
    fun record(role: String, revision: Long) = try {
        if (managedSession == null) recordChoice(config.runtimeDirectory, role, revision, agents.getValue(role), reason, clock.instant(), archive.capture)
        else {
            val agent = agents.getValue(role)
            val frozen = managedSession.context.currentChoice(role.uppercase(), revision)
            check(frozen.provider == agent.provider.id && frozen.model == agent.model && frozen.effort == (agent.effort ?: "unspecified"))
            check(frozen.executable == config.managedTool(agent.provider) && frozen.instructions == config.managedInstruction(role))
            recordManagedChoice(managedSession, role, revision, agent, reason, clock.instant())
        }
    } catch (e: IOException) {
        if (archive.capture != null) throw CaptureRecoveryRequired()
        throw ProcessFailed(detail = "No agent was started, role-settings.log failed: $e")
    }
    fun environment(agent: AgentChoice, workspace: Path, instructions: String,
                    checkAccountQuota: Boolean = true, readOnly: Boolean = false): Environment {
        val authentication = hostEnvironment.filterKeys { it in agent.provider.environmentKeys }
        val protectedPaths = (if (reviewerAgent.provider == Provider.COPILOT ||
            implementorAgent.provider == Provider.COPILOT) {
            listOf(config.runtimeDirectory) + Provider.entries.mapNotNull { it.credentials(hostEnvironment) }
        } else if (executionFile == null) emptyList()
            else listOfNotNull(config.runtimeDirectory, agent.provider.credentials(authentication))) + archive.protectedPaths
        val executable = config.path(agent.provider.executableKey)
        val text = config.instructions(instructions)
        if (managedSession != null) config.managedTool(agent.provider)
        return when (agent.provider) {
            Provider.CODEX -> CodexEnvironment(executable, workspace, authentication, agent.model, text,
                checkAccountQuota = checkAccountQuota, readOnly = readOnly, protectedPaths = protectedPaths,
                effort = agent.effort)
            // Claude Code offers no quota query without a model turn.
            Provider.CLAUDE -> ClaudeEnvironment(executable, workspace, authentication, agent.model, text,
                readOnly = readOnly, protectedPaths = protectedPaths, effort = agent.effort)
            Provider.COPILOT -> CopilotEnvironment(executable, workspace, config.path("repository"), authentication,
                agent.model, text, readOnly = readOnly, protectedPaths = protectedPaths, effort = agent.effort)
        }
    }
    val herd = if (agents.isEmpty()) Herd() else Herd(RunnerSpec("${reviewerAgent.provider.id}-review", reviewer, reporting { task ->
        record("reviewer", task.revision)
        managedWorktree(config.project, workspaces,
            { Checkout.Detached(it.handover?.commit ?: config.value("baseCommit")) }
        ) { workspace -> environment(reviewerAgent, workspace, "reviewerInstructions") }.report(task)
    }), RunnerSpec("${implementorAgent.provider.id}-implement", implementor, reporting { task ->
        record("implementor", task.revision)
        managedWorktree(config.project, workspaces, { Checkout.Branch(config.value("implementationBranch")) }
        ) { workspace ->
            environment(implementorAgent, workspace, "implementorInstructions",
                checkAccountQuota = args[1] != "use-credits-once", readOnly = args[1] == "run-read-only")
        }.report(task)
    }))
    val runner = Runner(store, herd, clock, managedSession?.rejectedReplies ?: RejectedReplyFiles(config.runtimeDirectory, archive.capture))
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
    fun signed(participant: Participant, command: Command) {
        val (revision, phase, signature) = request.takeLast(3)
        val event = Event(mission, request.first(), revision.toLong(), participant, command)
        render(checkNotNull(authority).submit(Phase.valueOf(phase), event, java.util.Base64.getDecoder().decode(signature)))
    }
    when (args[1]) {
        "status" -> {
            expect(0)
            print(runner.output().render())
            for (role in roles) print("Settings for $role: " + try {
                "${config.agent(role)}, limit: ${config.limit(role) ?: "none"}"
            } catch (e: IllegalArgumentException) {
                "refused, no agent can start. ${e.message}"
            })
        }
        "run", "run-read-only" -> { expect(0); print(runner.runWithOutput().render()) }
        "wake-at" -> { expect(0); runner.status().quotaWait?.let { print(it.retryAt.toString()) } }
        "resume-due" -> { expect(0); runner.resumeDueQuota()?.let { print(it.render()) } }
        "use-credits-once" -> { expect(1); print(runner.resumeImplementationOnce(owner, request.single()).render()) }
        "run-once-above-limit" -> {
            print(runner.runOnce(owner, Role.valueOf(request[0].uppercase()), request[1].toLong()).render())
        }
        "mark-ended" -> {
            expect(1)
            if (!runner.markEnded(owner, request[0])) print("Warning: Breed found no lock for this turn and could not check it. " +
                "A turn started by an older version may still be running. Make sure it has ended before you continue.")
            print(runner.output().render())
        }
        "release-for-retry" -> {
            expect(1)
            check(runner.releaseForRetry(owner, request[0])) { "No matching dispatch eligible for retry. See status for the permitted action" }
            print(runner.output().render())
        }
        "repeat-handover" -> {
            expect(2)
            print(runner.repeatHandover(owner, request[0], request[1]) {
                // Before the turn is claimed, so a wrong commit or leftover changes alter nothing.
                workspaces.acquireFinished(WorkspaceKey(config.project, mission, implementor.id),
                    Checkout.Branch(config.value("implementationBranch")), request[1])
            }.render())
        }
        "approve" -> {
            expect(if (authority == null) 2 else 5)
            val approval = Command.Approve(request[1])
            if (authority == null) decide(approval) else signed(owner, approval)
        }
        "close" -> {
            val fields = if (authority == null) request else request.dropLast(3)
            require(fields.size in 7..8) {
                "Expected EVENT_ID RUN_ID JOB_ID passed|failed ENVIRONMENT ARTIFACT RATIONALE [FOLLOW_UPS]"
            }
            val state = runner.status().state
            val handover = requireNotNull(state.handover) { "No candidate to close" }
            val review = requireNotNull(state.review) { "No final review to close" }
            val outcome = request[3]
            require(outcome == "passed" || outcome == "failed") { "Expected passed or failed" }
            val followUps = fields.getOrNull(7)?.split(',')?.filter(String::isNotBlank).orEmpty()
            val closure = Command.Close(review.id, CiReceipt(
                contract.repository, contract.id, handover.commit, request[1], request[2],
                outcome == "passed", request[4], request[5]), request[6], followUps)
            if (authority == null) decide(closure) else signed(owner, closure)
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
            expect(if (authority == null) 7 else 10)
            val (eventId, handoverId, commit, outcome, environment) = request
            require(outcome in setOf("passed", "failed")) { "Expected passed or failed" }
            require(request[5] == contract.id) { "Unexpected verification contract" }
            val receipt = VerificationReceipt(contract.repository, request[5], handoverId, commit,
                outcome == "passed", environment, request[6])
            if (authority == null) render(runner.verified(contract.verifier, eventId, receipt))
            else signed(contract.verifier, Command.Verify(receipt))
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
