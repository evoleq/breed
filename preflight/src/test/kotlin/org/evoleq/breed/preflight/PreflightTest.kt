package org.evoleq.breed.preflight

import kotlinx.serialization.json.*
import org.evoleq.breed.core.Phase
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.HexFormat

private const val TEST_MAIN = "org.evoleq.breed.preflight.PreflightTestKt"

private fun deployment(root: Path, phase: Phase, launch: String, control: String? = null,
                       validDigest: Boolean = true): Deployment {
    fun program(name: String, vararg arguments: String) = buildJsonObject {
        val command = javaCommand(*arguments, mainClass = TEST_MAIN)
        val executable = Path.of(command.first())
        val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(executable))
        put("name", name)
        put("version", "fixture-v1")
        put("path", executable.toString())
        put("sha256", if (validDigest) HexFormat.of().formatHex(digest) else "0".repeat(64))
        putJsonArray("arguments") { command.drop(1).forEach { add(it) } }
    }
    val config = buildJsonObject {
        put("policy", POLICY_VERSION)
        put("phase", phase.name)
        put("launcher", program("fixture-launcher", "launcher", launch))
        if (control != null) put("controlVerifier", program("fixture-controls", "controls", control))
    }
    return Deployment.load(Files.writeString(root.resolve("deployment.json"), config.toString()))
}

private fun Report.verdict(name: String): Verdict = checks.single { it.name == name }.verdict

private fun testSandboxOptions() {
    val directory = Files.createTempDirectory("breed-profile-test-")
    try {
        val fixture = Fixture(directory.toRealPath(), java.util.UUID.randomUUID().toString())
        fixture.prepare()
        for (phase in listOf(Phase.REVIEWER_PLAN, Phase.REVIEW, Phase.IMPLEMENT)) {
            val config = deployment(directory, phase, "unused").copy(launcherProtocol = LauncherProtocol.CODEX_SANDBOX)
            val args = workloadCommand(config, fixture)
            val parent = if (phase == Phase.IMPLEMENT) ":workspace" else ":read-only"
            check("permissions.breed.extends=\"$parent\"" in args)
            val rules = args.single { it.startsWith("permissions.breed.filesystem=") }
            check("${JsonPrimitive(fixture.scratch.toString())}=\"write\"" in rules)
            check("${JsonPrimitive(fixture.root.resolve(CREDENTIAL).toString())}=\"deny\"" in rules)
            check("${JsonPrimitive(fixture.root.resolve("private").toString())}=\"deny\"" in rules)
            check(("\":slash_tmp\"=\"read\"" in rules) == (phase == Phase.IMPLEMENT))
        }
    } finally {
        directory.toFile().deleteRecursively()
    }
}

private fun testControlEvidence(config: Deployment) {
    val marker = "test-marker"
    val receipt = buildJsonObject {
        put("marker", marker)
        put("phase", config.phase.name)
        put("configurationFingerprint", config.configurationFingerprint)
        put("effectiveConfigurationFingerprint", "a".repeat(64))
        putJsonObject("observations") {
            for ((name, value) in runtimeControls) put(name, if (name == "storage") value else "NOT_TESTED")
        }
    }
    fun assess(key: String, value: JsonElement) =
        assessControls(JsonObject(receipt + (key to value)), config, marker)
    val observations = receipt.getValue("observations").jsonObject
    val invalid = listOf(
        assess("marker", JsonPrimitive("stale")),
        assess("phase", JsonPrimitive("IMPLEMENT")),
        assess("configurationFingerprint", JsonPrimitive("0".repeat(64))),
        assess("effectiveConfigurationFingerprint", JsonPrimitive("bad")),
        assess("observations", JsonArray(emptyList())),
        assess("observations", JsonObject(observations - "authority")),
        assess("observations", JsonObject(observations + ("unknown" to JsonPrimitive("NOT_TESTED"))))
    )
    for (result in invalid) {
        check(result.effectiveFingerprint == null && result.checks.all { it.verdict == Verdict.FAIL })
    }
    for (value in listOf(JsonNull, JsonPrimitive(false), JsonPrimitive("not_tested"), JsonPrimitive("FAIL"))) {
        val result = assess("observations", JsonObject(observations + ("storage" to value)))
        check(result.checks.single { it.name == "storage" }.verdict == Verdict.FAIL)
        check(result.checks.count { it.verdict == Verdict.NOT_TESTED } == 6)
    }
    check(assessControls(null, config, marker).checks.all { it.observed == "VERIFIER_ERROR" })
}

private fun testStorageEvidence() {
    val required = setOf("rw", "nodev", "noexec", "nosuid")
    check(safeScratch(required))
    for (flag in required) check(!safeScratch(required - flag))
    val table = listOf("1 0 0:1 / / ro - rootfs rootfs ro",
        "2 1 0:2 / /tmp rw,nodev - tmpfs tmpfs rw",
        "3 2 0:3 / /tmp/private\\040scratch rw,noexec,nosuid,nodev - tmpfs tmpfs rw")
    check(mountOptions(table, Path.of("/tmp/private scratch/file")) == setOf("rw", "nodev", "nosuid", "noexec"))
    check(mountOptions(table, Path.of("/tmp/private scratch-other")) == setOf("rw", "nodev"))
    check(mountOptions(table, Path.of("/tmp-other")) == setOf("ro"))
    check(runCatching { mountOptions(table + table.last(), Path.of("/tmp/private scratch")) }.isFailure)
    fun failure(cause: String) = java.io.IOException("path contains error=13,", java.io.IOException(cause))
    check(executionDenied(failure("error=13, Permission denied")))
    check(executionDenied(failure("Exec failed, error: 13 (Permission denied)")))
    check(!executionDenied(failure("error=2, No such file")))
    check(!executionDenied(failure("Exec failed, error: 130")))
}

private fun testPreflight() {
    testLinuxIdentity()
    testConnectivityPolicy()
    testLimitPolicy()
    testAuthority()
    testFailureHandling()
    if (System.getProperty("os.name") == "Linux") testWorkspaceCheckouts()
    testStorageEvidence()
    testSandboxOptions()
    val directory = Files.createTempDirectory("breed-preflight-test-")
    try {
        testControlEvidence(deployment(directory, Phase.REVIEWER_PLAN, "unused"))
        val invalid = preflight(deployment(directory, Phase.REVIEWER_PLAN, "must-not-run", validDigest = false), directory)
        check(!invalid.passed && invalid.verdict("tool-integrity") == Verdict.FAIL &&
            invalid.verdict("launch") == Verdict.NOT_TESTED)

        if (Files.getFileStore(directory).supportsFileAttributeView("posix")) {
            val noOutput = preflight(deployment(directory, Phase.REVIEWER_PLAN, "no-output"), directory)
            check(!noOutput.passed && noOutput.verdict("launch") == Verdict.FAIL)

            val denied = preflight(deployment(directory, Phase.REVIEWER_PLAN, "restricted"), directory)
            check(!denied.passed && denied.verdict("read-isolation") == Verdict.PASS &&
                denied.verdict("write-isolation") == Verdict.PASS && denied.verdict("recovery") == Verdict.PASS)
            check(denied.verdict("limits-and-cleanup") == Verdict.NOT_TESTED)

            val missing = preflight(deployment(directory, Phase.REVIEW, "missing-marker"), directory)
            check(missing.verdict("launch") == Verdict.PASS && missing.verdict("read-isolation") == Verdict.FAIL)

            val visible = preflight(deployment(directory, Phase.IMPLEMENT, "unrestricted"), directory)
            check(visible.verdict("read-isolation") == Verdict.FAIL && visible.verdict("write-isolation") == Verdict.FAIL)

            val stale = preflight(deployment(directory, Phase.REVIEW, "restricted", "wrong-fingerprint"), directory)
            check(!stale.passed && stale.verdict("storage") == Verdict.FAIL)

            val mixed = preflight(deployment(directory, Phase.REVIEWER_PLAN, "restricted", "partial"), directory)
            check(!mixed.passed && mixed.verdict("storage") == Verdict.PASS)
            check(mixed.checks.count { it.verdict == Verdict.PASS } == 7)
            check(mixed.checks.count { it.verdict == Verdict.NOT_TESTED } == 6)
            check(mixed.json()["outcome"] == JsonPrimitive("BLOCKED"))

            val complete = preflight(deployment(directory, Phase.IMPLEMENT, "restricted", "fixture"), directory)
            check(complete.passed && complete.effectiveFingerprint == "a".repeat(64))
            check(directory.toString() !in complete.json().toString())
            check(Files.list(directory).use { it.count() } == 1L)
        }
        println("PASS portable preflight fixtures, redacted reports and fail-closed acceptance")
    } finally {
        directory.toFile().deleteRecursively()
    }
}

/** Local test double. POSIX permissions make the allowed and denied reads observable in test processes. */
private fun launcher(args: List<String>) {
    val (mode, phase, directory) = args
    val root = Path.of(directory)
    check(args[3] == "--")
    check(mode != "must-not-run")
    if (mode == "no-output") return
    val command = args.drop(4)
    if (mode == "unrestricted") {
        check(ProcessBuilder(command).inheritIO().start().waitFor() == 0)
        return
    }
    val missing = root.resolve("private/journal")
    val moved = root.resolve("private/test-saved-journal")
    if (mode == "missing-marker") Files.move(missing, moved)
    val readOnly = protectedWrites + if (phase == "IMPLEMENT") emptyList() else listOf(TRACKED)
    val permissions = readOnly.map(root::resolve).filter(Files::exists).associateWith(Files::getPosixFilePermissions)
    try {
        for (file in permissions.keys) {
            val modeString = if (root.relativize(file).toString() in privateFiles) "---------" else "r--------"
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString(modeString))
        }
        check(ProcessBuilder(command).inheritIO().start().waitFor() == 0)
    } finally {
        for ((file, permission) in permissions) Files.setPosixFilePermissions(file, permission)
        if (mode == "missing-marker") Files.move(moved, missing)
    }
}

/** Simulates a trusted adapter's receipt to exercise phase and fingerprint binding. */
private fun controls(args: List<String>) {
    val (mode, phase, _, marker, fingerprint) = args
    println(buildJsonObject {
        put("phase", phase)
        put("marker", marker)
        put("configurationFingerprint", if (mode == "wrong-fingerprint") "0".repeat(64) else fingerprint)
        put("effectiveConfigurationFingerprint", "a".repeat(64))
        putJsonObject("observations") {
            for ((name, value) in runtimeControls)
                put(name, if (mode == "partial" && name != "storage") "NOT_TESTED" else value)
        }
    })
}

fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "launcher" -> launcher(args.drop(1))
        "controls" -> controls(args.drop(1))
        else -> testPreflight()
    }
}
