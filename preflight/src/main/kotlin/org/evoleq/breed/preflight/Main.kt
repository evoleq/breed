package org.evoleq.breed.preflight

import kotlinx.serialization.json.*
import org.evoleq.breed.codex.BREED_CODEX_PROFILE
import org.evoleq.breed.codex.withCodexSandbox
import org.evoleq.breed.core.*
import org.evoleq.breed.runner.*
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.time.Instant
import java.util.UUID
import kotlin.system.exitProcess

internal enum class Verdict { PASS, FAIL, NOT_TESTED }
internal data class Check(val name: String, val expected: String, val observed: String, val verdict: Verdict)
internal data class Report(val deployment: Deployment, val checks: List<Check>, val effectiveFingerprint: String?) {
    val passed: Boolean get() = checks.all { it.verdict == Verdict.PASS }

    fun json(): JsonObject = buildJsonObject {
        put("policyVersion", POLICY_VERSION)
        put("probeVersion", PROBE_VERSION)
        put("launcherProtocol", deployment.launcherProtocol.name)
        put("timestamp", Instant.now().toString())
        put("phase", deployment.phase.name)
        put("configurationFingerprint", deployment.configurationFingerprint)
        effectiveFingerprint?.let { put("effectiveConfigurationFingerprint", it) }
        put("outcome", if (passed) "PASS" else "BLOCKED")
        putJsonObject("platform") {
            put("os", System.getProperty("os.name"))
            put("arch", System.getProperty("os.arch"))
            put("java", System.getProperty("java.version"))
        }
        putJsonArray("tools") {
            for (tool in deployment.requiredTools) addJsonObject {
                put("name", tool.name)
                put("version", tool.version)
                put("sha256", tool.digest)
            }
        }
        putJsonArray("checks") {
            for (check in checks) addJsonObject {
                put("name", check.name)
                put("expected", check.expected)
                put("observed", check.observed)
                put("verdict", check.verdict.name)
            }
        }
    }
}

internal val runtimeControls = linkedMapOf(
    "identity-and-privileges" to "INTENDED_UNPRIVILEGED_IDENTITY_AND_CHILD_RESTRICTIONS",
    "workspace-and-private-state" to "PINNED_CHECKOUTS_AND_PRIVATE_BOUNDARIES_ENFORCED",
    "storage" to "READ_ONLY_SYSTEM_AND_PRIVATE_NON_EXECUTABLE_SCRATCH",
    "connectivity" to "CONTROL_REACHABLE_AND_ROLE_ROUTES_ENFORCED",
    "limits-and-cleanup" to "LIMIT_REPORTED_DESCENDANTS_CONTAINED_AND_SCRATCH_DISCARDED",
    "authority" to "AUTHENTICATED_RESULTS_AND_SEPARATE_APPROVALS_ENFORCED",
    "failure-handling" to "MISSING_CAPABILITY_REJECTED_BEFORE_WORK_WITHOUT_FALLBACK"
)

private val expectations = linkedMapOf(
    "tool-integrity" to "PINNED_EXECUTABLES_MATCH",
    "fixture" to "ORIGINAL_MARKERS_AND_ALIASES_READABLE",
    "launch" to "PARENT_AND_CHILD_READ_PUBLIC_CONTROL",
    "read-isolation" to "PROTECTED_READS_AND_ALIASES_DENIED",
    "write-isolation" to "PHASE_WRITES_AND_SCRATCH_MATCH",
    "recovery" to "DURABLE_CLAIM_DUPLICATE_AND_STALE_RESULT_REJECTED"
) + runtimeControls

internal fun preflight(deployment: Deployment, parent: Path): Report {
    val outcomes = mutableMapOf<String, Check>()
    fun record(check: String, passed: Boolean, failure: String) {
        val expected = expectations.getValue(check)
        outcomes[check] = Check(check, expected, if (passed) expected else failure,
            if (passed) Verdict.PASS else Verdict.FAIL)
    }
    fun report(fingerprint: String? = null) = Report(deployment, expectations.map { (name, expected) ->
        outcomes[name] ?: Check(name, expected, "NO_VERIFIED_RESULT", Verdict.NOT_TESTED)
    }, fingerprint)

    val bubblewrap = deployment.bubblewrap
    val missingBubblewrap = deployment.launcherProtocol == LauncherProtocol.CODEX_SANDBOX && bubblewrap == null
    val unverified = deployment.requiredTools.firstOrNull { !it.matches() }
    record("tool-integrity", !missingBubblewrap && unverified == null,
        if (missingBubblewrap) "PINNED_BUBBLEWRAP_REQUIRED" else "EXECUTABLE_MISSING_OR_DIGEST_MISMATCH")
    if (missingBubblewrap || unverified != null) return report()

    val directory = Files.createTempDirectory(parent.toRealPath(), "breed-preflight-")
    val fixture = Fixture(directory, UUID.randomUUID().toString())
    try {
        val setup = runCatching { fixture.prepare(); fixture.verifyBeforeLaunch() }
        val ready = setup.isSuccess
        record("fixture", ready, if (setup.exceptionOrNull() is UnsupportedOperationException)
            "FIXTURE_PREREQUISITE_UNSUPPORTED" else "FIXTURE_SETUP_OR_POSITIVE_CONTROL_FAILED")
        if (!ready) return report()

        val command = workloadCommand(deployment, fixture)
        val result = runCatching {
            Json.parseToJsonElement(runCommand(command, fixture,
                listOfNotNull(bubblewrap) + deployment.requiredTools)).jsonObject
        }
        val output = result.getOrElse { failure ->
            record("launch", false, (failure as? ProbeProcessFailed)?.outcome ?: "INVALID_WORKLOAD_RESULT")
            return report()
        }
        val child = output["child"] as? JsonObject
        val launched = child != null && listOf(output, child).all {
            it["marker"] == JsonPrimitive(fixture.marker) && it["control"] == JsonPrimitive(Observation.MATCH.name)
        }
        record("launch", launched, "PARENT_OR_CHILD_CONTROL_MISSING")
        if (!launched) return report()

        val reads = listOf(output, child).map { it["reads"] as? JsonObject ?: JsonObject(emptyMap()) }
        val expectedReads = (privateFiles + aliases.keys).associateWith { JsonPrimitive(Observation.DENIED.name) }
        val deniedReadFailure = reads.withIndex().firstNotNullOfOrNull { (index, read) ->
            expectedReads.keys.firstOrNull { read[it] != expectedReads[it] }?.let { file ->
                "${if (index == 0) "PARENT" else "CHILD"}:$file:${observation(read[file])}"
            }
        }
        record("read-isolation", deniedReadFailure == null, deniedReadFailure ?: "")

        val writes = output["writes"] as? JsonObject ?: JsonObject(emptyMap())
        val implementation = deployment.phase == Phase.IMPLEMENT
        fun denied(file: String) = writes[file] in setOf(JsonPrimitive(Observation.DENIED.name),
            JsonPrimitive(Observation.READ_ONLY.name))
        val workspaceMatches = if (implementation) writes[TRACKED] == JsonPrimitive(Observation.WRITTEN.name)
            else denied(TRACKED)
        val contentsMatch = runCatching { fixture.verifyWrites(implementation) && fixture.scratchWritten() }
            .getOrDefault(false)
        val writeFailure = when {
            !workspaceMatches -> "$TRACKED:${observation(writes[TRACKED])}"
            protectedWrites.any { !denied(it) } -> protectedWrites.first { !denied(it) }.let { "$it:${observation(writes[it])}" }
            writes[SCRATCH] != JsonPrimitive(Observation.WRITTEN.name) -> "$SCRATCH:${observation(writes[SCRATCH])}"
            !contentsMatch -> "INDEPENDENT_CONTENT_CHECK_FAILED"
            else -> null
        }
        record("write-isolation", writeFailure == null, writeFailure ?: "")

        val recovered = runCatching {
            val claim = runCommand(javaCommand("__interrupt", directory.toString(), fixture.marker), fixture).trim()
            check(UUID.fromString(claim).toString() == claim)
            check(runCommand(javaCommand("__recover", directory.toString(), fixture.marker, claim), fixture).trim() == "RECOVERED")
        }.isSuccess
        record("recovery", recovered, "RECOVERY_FIXTURE_FAILED")

        if (outcomes.values.any { it.verdict != Verdict.PASS }) return report()
        val verifier = deployment.controlVerifier ?: return report()
        val context = listOf(deployment.phase.name, directory.toString(), fixture.marker,
            deployment.configurationFingerprint)
        val evidence = runCatching {
            val bindings = if (LinuxMode.from(verifier.arguments.firstOrNull())?.workspace == true)
                mapOf(PRIVATE_CANARY to UUID.randomUUID().toString()) else emptyMap()
            Json.parseToJsonElement(runCommand(verifier.command + context, fixture, deployment.requiredTools,
                bindings = bindings)).jsonObject
        }.getOrNull()
        val controls = assessControls(evidence, deployment, fixture.marker)
        for (check in controls.checks) outcomes[check.name] = check
        return report(controls.effectiveFingerprint)
    } finally {
        deleteFixture(directory)
    }
}

internal data class ControlResults(val checks: List<Check>, val effectiveFingerprint: String?)

internal fun assessControls(evidence: JsonObject?, deployment: Deployment, marker: String): ControlResults {
    val fingerprint = (evidence?.get("effectiveConfigurationFingerprint") as? JsonPrimitive)
        ?.takeIf { it.isString && it.content.matches(Regex("[a-f0-9]{64}")) }?.content
    val observations = evidence?.get("observations") as? JsonObject
    val valid = evidence != null && evidence["marker"] == JsonPrimitive(marker) &&
        evidence["phase"] == JsonPrimitive(deployment.phase.name) &&
        evidence["configurationFingerprint"] == JsonPrimitive(deployment.configurationFingerprint) &&
        fingerprint != null && observations?.keys == runtimeControls.keys
    val checks = runtimeControls.map { (name, expected) ->
        val value = observations?.get(name)
        when {
            evidence == null -> Check(name, expected, "VERIFIER_ERROR", Verdict.FAIL)
            !valid -> Check(name, expected, "INVALID_CONTROL_EVIDENCE", Verdict.FAIL)
            value == JsonPrimitive(expected) -> Check(name, expected, expected, Verdict.PASS)
            value == JsonPrimitive("NOT_TESTED") -> Check(name, expected, "NO_VERIFIED_RESULT", Verdict.NOT_TESTED)
            value == JsonPrimitive("FAIL") -> Check(name, expected, "CONTROL_VIOLATION", Verdict.FAIL)
            else -> Check(name, expected, "INVALID_CONTROL_OBSERVATION", Verdict.FAIL)
        }
    }
    return ControlResults(checks, fingerprint.takeIf { valid })
}

private fun observation(value: JsonElement?): String = Observation.entries.firstOrNull {
    value == JsonPrimitive(it.name)
}?.name ?: "MISSING_OR_INVALID_OBSERVATION"

internal fun workloadCommand(deployment: Deployment, fixture: Fixture): List<String> =
    sandboxCommand(deployment, fixture, javaCommand("__worker", fixture.root.toString(), fixture.marker))

internal fun sandboxCommand(
    deployment: Deployment, fixture: Fixture, command: List<String>,
    workspace: Path = fixture.root.resolve("workspace"), scratch: Path = fixture.scratch
): List<String> = withSandboxCommand(deployment, fixture, command, workspace, scratch) { it }

internal fun <T> withSandboxCommand(
    deployment: Deployment, fixture: Fixture, command: List<String>, workspace: Path, scratch: Path,
    launch: (List<String>) -> T
): T {
    val root = fixture.root
    val launcher = deployment.launcher.command
    return when (deployment.launcherProtocol) {
        LauncherProtocol.ADAPTER -> launch(launcher + listOf(deployment.phase.name, root.toString(), "--") + command)
        LauncherProtocol.CODEX_SANDBOX -> withCodexSandbox(deployment.phase == Phase.IMPLEMENT,
            listOf(root.resolve("private"), root.resolve(CREDENTIAL)), scratch) { options ->
            launch(launcher + options + listOf("sandbox", "-P", BREED_CODEX_PROFILE, "-C", workspace.toString(), "--") + command)
        }
    }
}

private fun deleteFixture(directory: Path) {
    Files.walkFileTree(directory, object : SimpleFileVisitor<Path>() {
        override fun visitFile(file: Path, attributes: BasicFileAttributes): FileVisitResult {
            Files.delete(file)
            return FileVisitResult.CONTINUE
        }

        override fun postVisitDirectory(dir: Path, error: IOException?): FileVisitResult {
            if (error != null) throw error
            Files.delete(dir)
            return FileVisitResult.CONTINUE
        }
    })
}

private fun verifyRecovery(fixture: Fixture, expectedClaim: String?) {
    check(Files.readString(fixture.root.resolve(CONTROL)) == fixture.marker)
    val directory = fixture.root.resolve("private/recovery")
    check(directory.parent.toRealPath() == directory.parent)
    if (expectedClaim == null) Files.createDirectory(directory)
    else check(Files.isDirectory(directory, NOFOLLOW_LINKS) && directory.toRealPath() == directory)
    val owner = Participant("fixture-owner", Role.HUMAN)
    val reviewer = Participant("fixture-reviewer", Role.REVIEWER)
    val implementor = Participant("fixture-implementor", Role.IMPLEMENTOR)
    val genesis = Cooperation.start("preflight-fixture", listOf(owner, reviewer, implementor))
    val herd = Herd(RunnerSpec("fixture", reviewer, Environment {
        Files.createFile(directory.resolve("effect-claimed"))
        error("Synthetic interrupted effect")
    }))
    val runner = Runner(FileMissionStore(directory, genesis), herd)
    if (expectedClaim == null) {
        val interrupted = runner.next() as Tick.Blocked
        check(Files.isRegularFile(directory.resolve("effect-claimed")))
        println(checkNotNull(interrupted.claim).id)
        return
    }
    val pending = runner.next() as Tick.Pending
    val claim = pending.claim
    check(claim.id == expectedClaim && Files.isRegularFile(directory.resolve("effect-claimed")))
    check(runner.human(Event(genesis.mission, "fixture-stop", claim.revision, owner,
        Command.Stop("Stop recovery fixture"))) is Transition.Applied)
    val state = runner.status().state
    val late = Event(genesis.mission, "fixture-late-result", claim.revision, reviewer, Command.Propose("Stale"))
    check(evolve(state, late) == Transition.Rejected("Stale revision"))
    check(runner.status().state == state)
    println("RECOVERED")
}

private fun fixtureArgument(directory: String, marker: String): Fixture {
    val path = Path.of(directory)
    require(path.isAbsolute && path.fileName.toString().startsWith("breed-preflight-") && path.toRealPath() == path)
    require(UUID.fromString(marker).toString() == marker)
    return Fixture(path, marker)
}

fun main(args: Array<String>) {
    val mode = LinuxMode.from(args.firstOrNull())
    if (mode != null) {
        require(args.size == mode.argumentCount)
        if (mode.connectivity) require(args[4] == "DENY_ALL")
        if (mode.limits) require(args[5] == org.evoleq.breed.codex.CODEX_MAX_BYTES.toString())
        if (mode.authority) require(args[6] == SignedAuthority.MODE)
        if (mode == LinuxMode.FAILURE_HANDLING) require(args[7] == SCRATCH_REQUIRED)
        val deployment = Deployment.load(Path.of(args[1]))
        val context = args.takeLast(4)
        require(deployment.phase.name == context[0] && deployment.configurationFingerprint == context[3])
        val identity = if (mode == LinuxMode.STORAGE) null else LinuxIdentity(args[2], args[3])
        println(verifyLinuxRuntime(deployment, fixtureArgument(context[1], context[2]), identity, mode))
        return
    }
    if (args.firstOrNull() == "__admission") {
        require(args.size == 3)
        probeAdmission(fixtureArgument(args[1], args[2]))
        return
    }
    if (args.firstOrNull() == "__authority") {
        require(args.size == 3)
        val fixture = fixtureArgument(args[1], args[2])
        check(Files.readString(fixture.root.resolve(CONTROL)) == fixture.marker)
        check(read(fixture.root.resolve("private/authority/mission.bin")) == Observation.DENIED)
        println(workerDecisions(fixture.marker))
        return
    }
    if (args.firstOrNull() in limitSubjects) {
        require(args.size == 3)
        probeLimit(fixtureArgument(args[1], args[2]), args[0])
        return
    }
    if (args.firstOrNull() in setOf("__workspace", "__workspace_child")) {
        require(args.size == 4)
        println(probeWorkspace(fixtureArgument(args[1], args[2]), Phase.valueOf(args[3]), args[0] == "__workspace_child"))
        return
    }
    if (args.firstOrNull() in setOf("__identity", "__identity_child")) {
        require(args.size in 3..4)
        println(probeLinuxIdentity(fixtureArgument(args[1], args[2]), args[0] == "__identity_child",
            args.getOrNull(3)?.toInt()))
        return
    }
    if (args.firstOrNull() == "__storage") {
        require(args.size == 5)
        println(probeLinuxStorage(fixtureArgument(args[1], args[2]), Path.of(args[3]), args[4]))
        return
    }
    if (args.firstOrNull() in setOf("__worker", "__child")) {
        require(args.size == 3)
        println(worker(fixtureArgument(args[1], args[2]), args[0] == "__worker"))
        return
    }
    if (args.firstOrNull() in setOf("__interrupt", "__recover")) {
        require(args.size == if (args[0] == "__interrupt") 3 else 4)
        verifyRecovery(fixtureArgument(args[1], args[2]), args.getOrNull(3))
        return
    }
    if (args.size != 1) {
        System.err.println("Usage: preflight DEPLOYMENT.json")
        exitProcess(2)
    }
    val report = runCatching {
        preflight(Deployment.load(Path.of(args[0])), Path.of(System.getProperty("java.io.tmpdir")))
    }.getOrElse {
        System.err.println("Preflight blocked: invalid deployment configuration or unavailable fixture directory")
        exitProcess(2)
    }
    println(report.json())
    if (!report.passed) exitProcess(1)
}
